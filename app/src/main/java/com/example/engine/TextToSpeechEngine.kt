package com.example.engine

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

class TextToSpeechEngine(context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var speechRate = 1.0f
    private var pitch = 1.0f
    private var pendingCallback: (() -> Unit)? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isPtBrAvailable = MutableStateFlow(false)
    val isPtBrAvailable: StateFlow<Boolean> = _isPtBrAvailable.asStateFlow()

    init {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao inicializar TextToSpeech", e)
        }
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.e(TAG, "Falha na inicialização do TTS: status=$status")
            _isReady.value = false
            return
        }

        val engine = tts ?: return
        val ptBr = Locale("pt", "BR")
        val ptBrResult = engine.setLanguage(ptBr)
        val hasPtBr = ptBrResult != TextToSpeech.LANG_MISSING_DATA &&
            ptBrResult != TextToSpeech.LANG_NOT_SUPPORTED

        if (!hasPtBr) {
            // Tenta português genérico antes de manter padrão do sistema
            val ptResult = engine.setLanguage(Locale("pt"))
            _isPtBrAvailable.value = ptResult != TextToSpeech.LANG_MISSING_DATA &&
                ptResult != TextToSpeech.LANG_NOT_SUPPORTED
        } else {
            _isPtBrAvailable.value = true
            // Seleciona voz pt-BR local se disponível (menor latência no UniTV V10)
            try {
                val preferredVoice = engine.voices
                    ?.filter { it.locale.language.equals("pt", ignoreCase = true) }
                    ?.sortedByDescending { voice ->
                        var score = 0
                        if (voice.locale.country.equals("BR", ignoreCase = true)) score += 4
                        if (!voice.isNetworkConnectionRequired) score += 2
                        score
                    }
                    ?.firstOrNull()
                if (preferredVoice != null) {
                    engine.voice = preferredVoice
                }
            } catch (e: Exception) {
                Log.w(TAG, "Não foi possível selecionar voz pt-BR específica", e)
            }
        }

        engine.setSpeechRate(speechRate)
        engine.setPitch(pitch)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _isSpeaking.value = true
            }

            override fun onDone(utteranceId: String?) {
                _isSpeaking.value = false
                val callback = pendingCallback
                pendingCallback = null
                callback?.invoke()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _isSpeaking.value = false
                val callback = pendingCallback
                pendingCallback = null
                callback?.invoke()
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _isSpeaking.value = false
                val callback = pendingCallback
                pendingCallback = null
                callback?.invoke()
            }
        })

        isInitialized = true
        _isReady.value = true
    }

    fun updateVoiceParams(rate: Float, voicePitch: Float) {
        speechRate = rate.coerceIn(0.6f, 1.8f)
        pitch = voicePitch.coerceIn(0.7f, 1.5f)
        if (isInitialized) {
            tts?.setSpeechRate(speechRate)
            tts?.setPitch(pitch)
        }
    }

    fun speak(text: String, onComplete: (() -> Unit)? = null) {
        val cleaned = text.trim()
        if (!isInitialized || cleaned.isEmpty()) {
            onComplete?.invoke()
            return
        }
        pendingCallback = onComplete
        val utteranceId = UUID.randomUUID().toString()
        val result = tts?.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            _isSpeaking.value = false
            val cb = pendingCallback
            pendingCallback = null
            cb?.invoke()
        }
    }

    fun stop() {
        pendingCallback = null
        if (isInitialized) {
            tts?.stop()
        }
        _isSpeaking.value = false
    }

    fun release() {
        stop()
        try {
            tts?.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "Erro ao encerrar TTS", e)
        }
        tts = null
        isInitialized = false
        _isReady.value = false
    }

    companion object {
        private const val TAG = "VozTvTTS"
    }
}
