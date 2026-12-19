package com.example.engine

import android.media.AudioManager
import android.view.KeyEvent
import com.example.data.AiRepository
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CommandRouter(
    private val tvControl: TvControlEngine,
    private val aiRepository: AiRepository
) {

    suspend fun route(
        rawCommand: String,
        installedApps: List<InstalledAppInfo>
    ): CommandOutcome {
        val original = rawCommand.trim()
        if (original.isEmpty()) {
            return CommandOutcome.NotFound("Não consegui entender o comando. Tente novamente.")
        }

        val norm = normalize(original)

        // 1. Configurações / Wi-Fi / Tela inicial
        when {
            "wi fi" in norm || "wifi" in norm -> {
                val ok = tvControl.openSystemSettings(wifiOnly = true)
                return if (ok) {
                    CommandOutcome.SystemControl("Abrindo configurações de Wi-Fi.")
                } else {
                    CommandOutcome.NotFound("Não foi possível abrir o Wi-Fi.")
                }
            }
            norm in listOf("configuracoes", "abrir configuracoes", "ajustes", "abrir ajustes") -> {
                val ok = tvControl.openSystemSettings(wifiOnly = false)
                return if (ok) {
                    CommandOutcome.SystemControl("Abrindo configurações do sistema.")
                } else {
                    CommandOutcome.NotFound("Não foi possível abrir as configurações.")
                }
            }
            norm in listOf("inicio", "tela inicial", "ir para inicio", "ir para o inicio", "home", "voltar para inicio", "voltar pro inicio") -> {
                val ok = tvControl.openHome()
                return if (ok) {
                    CommandOutcome.SystemControl("Voltando para a tela inicial.")
                } else {
                    CommandOutcome.NotFound("Não foi possível ir para a tela inicial.")
                }
            }
        }

        // 2. Controle de volume
        Regex("volume (?:em |no |para )?(\\d{1,3})").find(norm)?.let { match ->
            val pct = match.groupValues[1].toIntOrNull() ?: 50
            return CommandOutcome.SystemControl(tvControl.setVolumePercent(pct))
        }
        when {
            containsAny(norm, "volume maximo", "som no maximo", "tudo alto") ->
                return CommandOutcome.SystemControl(tvControl.setVolumePercent(100))
            containsAny(norm, "tirar do mudo", "desmutar", "reativar som", "ativar som", "ligar som") ->
                return CommandOutcome.SystemControl(tvControl.adjustVolume(AudioManager.ADJUST_UNMUTE, 1))
            containsAny(norm, "mudo", "silenciar", "mutar", "sem som", "cortar o som") ->
                return CommandOutcome.SystemControl(tvControl.adjustVolume(AudioManager.ADJUST_MUTE, 1))
            containsAny(norm, "aumentar volume", "aumenta o volume", "sobe o som", "subir volume", "mais alto", "volume mais", "aumentar o som") ->
                return CommandOutcome.SystemControl(tvControl.adjustVolume(AudioManager.ADJUST_RAISE, 2))
            containsAny(norm, "diminuir volume", "diminui o volume", "abaixar volume", "abaixa o som", "baixar o som", "mais baixo", "volume menos") ->
                return CommandOutcome.SystemControl(tvControl.adjustVolume(AudioManager.ADJUST_LOWER, 2))
        }

        // 3. Controles de mídia
        when {
            containsAny(norm, "pausar", "pause", "parar musica", "parar video", "continuar musica", "despausar", "retomar", "dar play") -> {
                val ok = tvControl.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                return CommandOutcome.SystemControl(
                    if (ok) "Comando de pausar ou tocar enviado." else "Não foi possível controlar a reprodução."
                )
            }
            containsAny(norm, "proxima musica", "proximo video", "proxima faixa", "pular musica", "avancar musica") -> {
                val ok = tvControl.sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                return CommandOutcome.SystemControl(
                    if (ok) "Avançando para a próxima faixa." else "Não foi possível avançar."
                )
            }
            containsAny(norm, "musica anterior", "faixa anterior", "voltar musica", "video anterior") -> {
                val ok = tvControl.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                return CommandOutcome.SystemControl(
                    if (ok) "Voltando para a faixa anterior." else "Não foi possível voltar."
                )
            }
        }

        // 4. Música / Vídeo no YouTube
        extractYouTubeQuery(original, norm)?.let { query ->
            val ok = tvControl.openYouTubeQuery(query)
            return if (ok) {
                CommandOutcome.YouTubeOpened(
                    query = query,
                    reply = "Buscando \"$query\" no YouTube."
                )
            } else {
                CommandOutcome.NotFound("Não encontrei o YouTube nem navegador para tocar \"$query\".")
            }
        }

        // 5. Abrir aplicativo instalado
        extractAppQuery(norm)?.let { appName ->
            val match = tvControl.findBestAppMatch(appName, installedApps)
            if (match != null) {
                val ok = tvControl.launchApp(match.packageName)
                return if (ok) {
                    CommandOutcome.AppOpened(
                        appLabel = match.label,
                        packageName = match.packageName,
                        reply = "Abrindo ${match.label}."
                    )
                } else {
                    CommandOutcome.NotFound("Encontrei ${match.label}, mas não consegui abrir.")
                }
            }
            return CommandOutcome.NotFound("Não encontrei o aplicativo \"$appName\" instalado no aparelho.")
        }

        // 6. Informações locais em tempo real
        val localePtBr = Locale("pt", "BR")
        when {
            containsAny(norm, "que horas sao", "que hora e", "me diga as horas", "horas") && norm.length <= 24 -> {
                val timeStr = SimpleDateFormat("HH:mm", localePtBr).format(Date())
                return CommandOutcome.LocalInfo("Agora são $timeStr.")
            }
            containsAny(norm, "que dia e hoje", "qual a data", "data de hoje", "dia de hoje") -> {
                val dateStr = SimpleDateFormat("EEEE, d 'de' MMMM 'de' yyyy", localePtBr).format(Date())
                return CommandOutcome.LocalInfo("Hoje é $dateStr.")
            }
            containsAny(norm, "memoria", "sistema", "status do aparelho", "sobre o receptor") || Regex("\\bram\\b").containsMatchIn(norm) -> {
                val hw = tvControl.getHardwareInfo()
                return CommandOutcome.LocalInfo(
                    "Dispositivo ${hw.model}, ${hw.androidVersion}, arquitetura ${hw.primaryAbi}. Memória livre: ${hw.availableRamMb} MB de ${hw.totalRamMb} MB."
                )
            }
        }

        // 7. Perguntas gerais -> AiRepository (modo demonstração (sem chave de IA configurada))
        val aiResult = aiRepository.answerQuestion(original)
        return CommandOutcome.AiAnswer(
            reply = aiResult.text,
            isDemo = aiResult.isPlaceholder
        )
    }

    private fun extractYouTubeQuery(original: String, norm: String): String? {
        val prefixes = listOf(
            "tocar musica ", "toca musica ", "tocar a musica ", "toca a musica ",
            "tocar ", "toca ", "reproduzir ", "colocar musica ", "coloca musica ",
            "colocar no youtube ", "abrir no youtube ", "buscar no youtube ",
            "pesquisar no youtube ", "procurar no youtube ", "quero ouvir ",
            "ouvir ", "musica ", "video de ", "videos de ", "clipe de ", "clipe "
        )

        var candidate = original.trim()
        var matched = false
        for (prefix in prefixes) {
            if (norm.startsWith(prefix)) {
                val wordsToDrop = prefix.trim().split(" ").size
                val originalWords = candidate.split("\\s+".toRegex())
                candidate = if (originalWords.size > wordsToDrop) {
                    originalWords.drop(wordsToDrop).joinToString(" ")
                } else {
                    norm.removePrefix(prefix)
                }
                matched = true
                break
            }
        }

        if (!matched && ("no youtube" in norm || "na youtube" in norm)) {
            candidate = candidate
                .replace(Regex("(?i)\\b(no|na)\\s+youtube\\b"), "")
                .replace(Regex("(?i)^(abrir|abre|buscar|pesquisar|tocar|toca|colocar|coloca)\\s+"), "")
            matched = true
        }

        if (!matched) return null

        val cleaned = candidate
            .replace(Regex("(?i)\\b(no|na)\\s+youtube\\b"), "")
            .replace(Regex("(?i)\\s+por favor$"), "")
            .trim(' ', ',', '.', '!', '?')

        return cleaned.ifBlank { null }
    }

    private fun extractAppQuery(norm: String): String? {
        val prefixes = listOf(
            "abrir o aplicativo ", "abrir aplicativo ", "abrir o app ", "abrir app ",
            "abre o aplicativo ", "abre aplicativo ", "abre o app ", "abre app ",
            "abrir o ", "abrir a ", "abrir ", "abre o ", "abre a ", "abre ",
            "iniciar o ", "iniciar a ", "iniciar ", "executar ", "entrar no ", "entrar na ",
            "ir para o ", "ir para a ", "ir para "
        )
        for (prefix in prefixes) {
            if (norm.startsWith(prefix)) {
                val target = norm.removePrefix(prefix)
                    .replace(Regex("\\s+por favor$"), "")
                    .trim()
                if (target.isNotEmpty()) return target
            }
        }
        return null
    }

    private fun containsAny(text: String, vararg phrases: String): Boolean {
        return phrases.any { text.contains(it) }
    }

    private fun normalize(input: String): String {
        val noMarks = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        return noMarks.lowercase().replace("[^a-z0-9\\s]".toRegex(), " ")
            .replace("\\s+".toRegex(), " ")
            .trim()
    }
}
