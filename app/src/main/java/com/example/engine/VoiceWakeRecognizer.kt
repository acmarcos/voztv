package com.example.engine

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Normalizer

/**
 * Reconhecedor de voz contínuo de baixo consumo para Android 10 (UniTV V10 / 2GB RAM).
 * Alterna entre escuta de ativação ("Oi assistente") e captura ativa do comando,
 * sempre executando na thread principal exigida pelo SpeechRecognizer.
 */
class VoiceWakeRecognizer(
    private val context: Context,
    private val onWakeWordOnly: () -> Unit,
    private val onCommandRecognized: (String) -> Unit,
    private val onPartialText: (String) -> Unit,
    private val onModeChanged: (Mode) -> Unit,
    private val onErrorMessage: (String) -> Unit
) {

    enum class Mode {
        IDLE,
        WAKE_LISTENING,
        ACTIVE_LISTENING
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isForegroundActive = false
    private var wakeEnabled = true
    private var isPausedForTts = false
    private var wakePhraseNormalized = "oi assistente"
    private var currentMode: Mode = Mode.IDLE
    private var isListeningSessionActive = false
    private var consecutiveErrors = 0
    private var activeTimeoutRunnable: Runnable? = null
    private var restartRunnable: Runnable? = null

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    val isAvailable: Boolean
        get() = try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (_: Exception) {
            false
        }

    private val recognizerIntent: Intent by lazy {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
    }

    fun setWakePhrase(phrase: String) {
        wakePhraseNormalized = normalize(phrase).ifBlank { "oi assistente" }
    }

    fun setWakeEnabled(enabled: Boolean) {
        mainHandler.post {
            wakeEnabled = enabled
            if (!enabled && currentMode == Mode.WAKE_LISTENING) {
                stopAllInternal(Mode.IDLE)
            } else if (enabled && isForegroundActive && !isPausedForTts && currentMode == Mode.IDLE) {
                startWakeListeningInternal()
            }
        }
    }

    fun setForegroundActive(active: Boolean) {
        mainHandler.post {
            // O callback de permissão também pode atualizar o foreground. Ignorar
            // estados repetidos evita cancelar e reabrir o microfone sem necessidade.
            if (isForegroundActive == active) return@post
            isForegroundActive = active
            if (!active) {
                stopAllInternal(Mode.IDLE)
            } else {
                // Ao sair de primeiro plano o TTS é interrompido e o callback de retomada é
                // descartado; sem este reset a escuta nunca mais voltava após abrir outro app.
                isPausedForTts = false
                if (wakeEnabled && isAvailable) {
                    startWakeListeningInternal()
                }
            }
        }
    }

    fun pauseForTts() {
        mainHandler.post {
            isPausedForTts = true
            cancelScheduledCallbacks()
            cancelCurrentSession()
            _rmsLevel.value = 0f
        }
    }

    fun resumeAfterTts(listenForCommandNow: Boolean = false) {
        mainHandler.post {
            isPausedForTts = false
            if (!isForegroundActive || !isAvailable) return@post
            if (listenForCommandNow) {
                startActiveListeningInternal()
            } else if (wakeEnabled) {
                startWakeListeningInternal()
            } else {
                setMode(Mode.IDLE)
            }
        }
    }

    fun startActiveCommandNow() {
        mainHandler.post {
            if (!isAvailable) {
                onErrorMessage("Reconhecimento de voz não encontrado neste dispositivo.")
                return@post
            }
            isPausedForTts = false
            playChime()
            startActiveListeningInternal()
        }
    }

    fun stopActiveAndReset() {
        mainHandler.post {
            cancelScheduledCallbacks()
            cancelCurrentSession()
            _rmsLevel.value = 0f
            if (wakeEnabled && isForegroundActive && !isPausedForTts && isAvailable) {
                scheduleRestart(DELAY_NORMAL_RESTART_MS, Mode.WAKE_LISTENING)
            } else {
                setMode(Mode.IDLE)
            }
        }
    }

    fun release() {
        mainHandler.post {
            isForegroundActive = false
            cancelScheduledCallbacks()
            destroyRecognizer()
            _rmsLevel.value = 0f
            setMode(Mode.IDLE)
        }
    }

    private fun startWakeListeningInternal() {
        if (!isForegroundActive || !wakeEnabled || isPausedForTts || !isAvailable) return
        // ON_RESUME e a confirmação da permissão podem chegar quase juntos. Não
        // reinicie uma sessão que já está ouvindo (isso causa ERROR_RECOGNIZER_BUSY).
        if (currentMode == Mode.WAKE_LISTENING && isListeningSessionActive) return
        setMode(Mode.WAKE_LISTENING)
        beginListeningSession()
    }

    private fun startActiveListeningInternal() {
        if (!isAvailable) return
        if (currentMode == Mode.ACTIVE_LISTENING && isListeningSessionActive) return
        setMode(Mode.ACTIVE_LISTENING)
        onPartialText("")
        if (isListeningSessionActive) {
            // Troca da escuta da palavra-chave para a captura do comando: encerra
            // a sessão antiga e aguarda o serviço liberar o microfone antes de abrir
            // a nova, em vez de chamar startListening duas vezes em sequência.
            cancelCurrentSession()
            scheduleActiveTimeout()
            scheduleRestart(DELAY_SESSION_SWITCH_MS, Mode.ACTIVE_LISTENING)
            return
        }
        scheduleActiveTimeout()
        beginListeningSession()
    }

    private fun beginListeningSession() {
        cancelScheduledCallbacks()
        if (currentMode == Mode.ACTIVE_LISTENING) scheduleActiveTimeout()
        // SpeechRecognizer não aceita startListening enquanto a sessão anterior
        // ainda está ativa. Os pontos de entrada acima são idempotentes; aqui
        // também protegemos contra chamadas duplicadas no mesmo ciclo de UI.
        if (isListeningSessionActive) return
        try {
            val sr = ensureRecognizer()
            isListeningSessionActive = true
            sr.startListening(recognizerIntent)
        } catch (e: Exception) {
            isListeningSessionActive = false
            Log.e(TAG, "Erro ao iniciar escuta", e)
            // Um reconhecedor que falhou ao iniciar pode permanecer ocupado.
            destroyRecognizer()
            scheduleRestart(DELAY_ERROR_BASE_MS, currentMode)
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        recognizer?.let { return it }
        val sr = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        sr.setRecognitionListener(listener)
        recognizer = sr
        return sr
    }

    private fun cancelCurrentSession() {
        try {
            if (isListeningSessionActive) {
                recognizer?.cancel()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Erro ao cancelar sessão de voz", e)
        } finally {
            isListeningSessionActive = false
        }
    }

    private fun stopAllInternal(targetMode: Mode) {
        cancelScheduledCallbacks()
        destroyRecognizer()
        _rmsLevel.value = 0f
        setMode(targetMode)
    }

    private fun destroyRecognizer() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "Erro ao destruir SpeechRecognizer", e)
        } finally {
            recognizer = null
            isListeningSessionActive = false
        }
    }

    private fun setMode(mode: Mode) {
        currentMode = mode
        onModeChanged(mode)
    }

    private fun scheduleActiveTimeout() {
        activeTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            if (currentMode == Mode.ACTIVE_LISTENING) {
                onPartialText("")
                // O timeout precisa encerrar a captura ativa antes de voltar à
                // palavra de ativação; apenas trocar o modo deixava a sessão antiga
                // ocupando o microfone e bloqueava o próximo startListening.
                cancelCurrentSession()
                if (wakeEnabled && isForegroundActive && !isPausedForTts) {
                    scheduleRestart(DELAY_NORMAL_RESTART_MS, Mode.WAKE_LISTENING)
                } else {
                    stopAllInternal(Mode.IDLE)
                }
            }
        }
        activeTimeoutRunnable = runnable
        mainHandler.postDelayed(runnable, ACTIVE_COMMAND_TIMEOUT_MS)
    }

    private fun scheduleRestart(delayMs: Long, desiredMode: Mode) {
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        if (!isForegroundActive || isPausedForTts || !isAvailable) return
        if (desiredMode == Mode.WAKE_LISTENING && !wakeEnabled) {
            setMode(Mode.IDLE)
            return
        }
        val runnable = Runnable {
            if (!isForegroundActive || isPausedForTts) return@Runnable
            if (desiredMode == Mode.ACTIVE_LISTENING) {
                startActiveListeningInternal()
            } else if (wakeEnabled) {
                startWakeListeningInternal()
            }
        }
        restartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelScheduledCallbacks() {
        activeTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        activeTimeoutRunnable = null
        restartRunnable = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            consecutiveErrors = 0
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            // Normaliza dB (-2..10) para escala suave 0..1 para o anel luminoso
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            _rmsLevel.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            // A sessão só termina em onResults/onError. Marcar como inativa aqui
            // permite que outro evento de lifecycle inicie uma segunda captura
            // antes de o serviço entregar o resultado final.
            _rmsLevel.value = 0f
        }

        override fun onError(error: Int) {
            isListeningSessionActive = false
            _rmsLevel.value = 0f

            if (isPausedForTts || !isForegroundActive) return

            val delayMs = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    consecutiveErrors = 0
                    DELAY_NORMAL_RESTART_MS
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    destroyRecognizer()
                    consecutiveErrors++
                    DELAY_BUSY_RETRY_MS
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    onErrorMessage("Permissão de microfone necessária para ouvir comandos.")
                    setMode(Mode.IDLE)
                    return
                }
                else -> {
                    consecutiveErrors++
                    (DELAY_ERROR_BASE_MS * consecutiveErrors.coerceAtMost(4))
                }
            }

            if (currentMode == Mode.ACTIVE_LISTENING &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
                // Volta suavemente para escuta de ativação após silêncio no comando ativo
                onPartialText("")
                if (wakeEnabled) {
                    scheduleRestart(DELAY_NORMAL_RESTART_MS, Mode.WAKE_LISTENING)
                } else {
                    setMode(Mode.IDLE)
                }
                return
            }

            when {
                currentMode == Mode.ACTIVE_LISTENING -> {
                    scheduleRestart(delayMs, Mode.ACTIVE_LISTENING)
                }
                wakeEnabled -> scheduleRestart(delayMs, Mode.WAKE_LISTENING)
                else -> setMode(Mode.IDLE)
            }
        }

        override fun onResults(results: Bundle?) {
            isListeningSessionActive = false
            _rmsLevel.value = 0f
            consecutiveErrors = 0

            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val bestText = matches?.firstOrNull()?.trim().orEmpty()
            if (bestText.isEmpty()) {
                handleEmptyOrContinue()
                return
            }

            when (currentMode) {
                Mode.ACTIVE_LISTENING -> {
                    cancelScheduledCallbacks()
                    onPartialText(bestText)
                    onCommandRecognized(stripLeadingWakePhrase(bestText))
                }
                Mode.WAKE_LISTENING -> {
                    val matched = extractAfterWakePhrase(matches.orEmpty())
                    if (matched != null) {
                        cancelScheduledCallbacks()
                        if (matched.isBlank()) {
                            playChime()
                            onWakeWordOnly()
                        } else {
                            playChime()
                            onCommandRecognized(matched)
                        }
                    } else if (wakeEnabled && isForegroundActive && !isPausedForTts) {
                        scheduleRestart(DELAY_NORMAL_RESTART_MS, Mode.WAKE_LISTENING)
                    }
                }
                Mode.IDLE -> Unit
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isEmpty()) return

            if (currentMode == Mode.ACTIVE_LISTENING) {
                onPartialText(partial)
            } else if (currentMode == Mode.WAKE_LISTENING) {
                val extracted = extractAfterWakePhrase(listOf(partial))
                if (extracted != null && extracted.isBlank()) {
                    // Feedback visual imediato ao ouvir a frase de ativação
                    onPartialText("“$partial”")
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun handleEmptyOrContinue() {
        if (currentMode == Mode.ACTIVE_LISTENING && !wakeEnabled) {
            setMode(Mode.IDLE)
        } else if (wakeEnabled && isForegroundActive && !isPausedForTts) {
            scheduleRestart(DELAY_NORMAL_RESTART_MS, Mode.WAKE_LISTENING)
        }
    }

    private fun extractAfterWakePhrase(candidates: List<String>): String? {
        val phrases = listOf(
            wakePhraseNormalized,
            "oi assistente",
            "ola assistente",
            "ok assistente",
            "ei assistente",
            "oi voztv",
            "ok voztv"
        ).distinct()

        for (candidate in candidates) {
            val normalizedCandidate = normalize(candidate)
            for (phrase in phrases) {
                val idx = normalizedCandidate.indexOf(phrase)
                if (idx >= 0) {
                    // Encontra o restante do comando mantendo a pontuação/acentos originais quando possível
                    val afterIndex = idx + phrase.length
                    val normalizedTail = normalizedCandidate.substring(afterIndex).trim(' ', ',', '.', '!', '?')
                    if (normalizedTail.isEmpty()) return ""
                    // Tenta devolver trecho equivalente da string original
                    val wordsBefore = normalizedCandidate.substring(0, afterIndex)
                        .trim().split("\\s+".toRegex()).count { it.isNotBlank() }
                    val originalWords = candidate.trim().split("\\s+".toRegex())
                    return if (originalWords.size > wordsBefore) {
                        originalWords.drop(wordsBefore).joinToString(" ").trim(' ', ',', '.', '!', '?')
                    } else {
                        normalizedTail
                    }
                }
            }
        }
        return null
    }

    private fun stripLeadingWakePhrase(text: String): String {
        val extracted = extractAfterWakePhrase(listOf(text))
        return if (!extracted.isNullOrBlank()) extracted else text
    }

    private fun playChime() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 110)
            mainHandler.postDelayed({
                try {
                    tg.release()
                } catch (_: Exception) {
                }
            }, 220)
        } catch (e: Exception) {
            Log.w(TAG, "Som de ativação indisponível", e)
        }
    }

    private fun normalize(input: String): String {
        val noMarks = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        return noMarks.lowercase().replace("[^a-z0-9\\s]".toRegex(), " ")
            .replace("\\s+".toRegex(), " ")
            .trim()
    }

    companion object {
        private const val TAG = "VozTvWake"
        private const val DELAY_NORMAL_RESTART_MS = 450L
        private const val DELAY_BUSY_RETRY_MS = 1400L
        private const val DELAY_SESSION_SWITCH_MS = 350L
        private const val DELAY_ERROR_BASE_MS = 1100L
        private const val ACTIVE_COMMAND_TIMEOUT_MS = 10_000L
    }
}
