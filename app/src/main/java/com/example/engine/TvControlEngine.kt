package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.text.Normalizer

/**
 * Controlador real do receptor UniTV V10 (Android 10 / armv7a):
 * descobre e abre apps instalados, busca/toca músicas no YouTube,
 * controla volume/mídia e lê informações reais de hardware/RAM.
 */
class TvControlEngine(private val context: Context) {

    private val pm: PackageManager = context.packageManager
    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    suspend fun loadInstalledApps(includeIcons: Boolean = true): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val tvPackages = mutableSetOf<String>()
            val discovered = linkedMapOf<String, InstalledAppInfo>()

            val leanbackIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            }
            val leanbackActivities = try {
                pm.queryIntentActivities(leanbackIntent, 0)
            } catch (e: Exception) {
                Log.w(TAG, "Erro ao consultar apps TV Leanback", e)
                emptyList()
            }
            for (resolve in leanbackActivities) {
                val pkg = resolve.activityInfo?.packageName ?: continue
                if (pkg == context.packageName) continue
                tvPackages.add(pkg)
                val label = resolve.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                val icon = if (includeIcons) safeLoadIcon(resolve.activityInfo.loadIcon(pm)) else null
                discovered[pkg] = InstalledAppInfo(
                    label = label,
                    packageName = pkg,
                    isTvOptimized = true,
                    iconBitmap = icon
                )
            }

            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val launcherActivities = try {
                pm.queryIntentActivities(launcherIntent, 0)
            } catch (e: Exception) {
                Log.w(TAG, "Erro ao consultar apps launcher", e)
                emptyList()
            }
            for (resolve in launcherActivities) {
                val pkg = resolve.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || discovered.containsKey(pkg)) continue
                val label = resolve.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                val icon = if (includeIcons) safeLoadIcon(resolve.activityInfo.loadIcon(pm)) else null
                discovered[pkg] = InstalledAppInfo(
                    label = label,
                    packageName = pkg,
                    isTvOptimized = tvPackages.contains(pkg),
                    iconBitmap = icon
                )
            }

            discovered.values.sortedWith(
                compareByDescending<InstalledAppInfo> { priorityScore(it.label, it.packageName) }
                    .thenBy { normalize(it.label) }
            )
        }

    fun findBestAppMatch(query: String, apps: List<InstalledAppInfo>): InstalledAppInfo? {
        val cleaned = cleanAppQuery(query)
        if (cleaned.isEmpty()) return null

        // Checa apelidos populares de TV Box (UniTV, YouTube, Netflix, Loja, etc.)
        val aliasCandidates = APP_ALIASES.entries
            .firstOrNull { (alias, _) ->
                cleaned == alias || cleaned.split(" ").contains(alias) ||
                    (alias.length > 3 && cleaned.contains(alias))
            }
            ?.value
            .orEmpty()

        for (candidate in aliasCandidates) {
            apps.firstOrNull {
                normalize(it.label).contains(candidate) || it.packageName.lowercase().contains(candidate)
            }?.let { return it }
        }

        // Busca exata por nome
        apps.firstOrNull { normalize(it.label) == cleaned }?.let { return it }
        // Começa com o termo
        apps.firstOrNull { normalize(it.label).startsWith(cleaned) }?.let { return it }
        // Contém no nome ou no package
        apps.firstOrNull { normalize(it.label).contains(cleaned) }?.let { return it }
        apps.firstOrNull { it.packageName.lowercase().contains(cleaned.replace(" ", "")) }?.let { return it }

        // Busca por palavras em comum
        val words = cleaned.split(" ").filter { it.length >= 3 }
        if (words.isNotEmpty()) {
            return apps.maxByOrNull { app ->
                val normLabel = normalize(app.label)
                words.count { word -> normLabel.contains(word) }
            }?.takeIf { app ->
                val normLabel = normalize(app.label)
                words.any { word -> normLabel.contains(word) }
            }
        }
        return null
    }

    fun launchApp(packageName: String): Boolean {
        return try {
            val intent = pm.getLeanbackLaunchIntentForPackage(packageName)
                ?: pm.getLaunchIntentForPackage(packageName)
                ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Falha ao abrir pacote $packageName", e)
            false
        }
    }

    fun openYouTubeQuery(query: String): Boolean {
        val cleaned = query.trim()
        val encoded = try {
            URLEncoder.encode(cleaned, "UTF-8")
        } catch (_: Exception) {
            cleaned.replace(" ", "+")
        }

        // 1. Tenta YouTube TV / SmartTube / YouTube padrão por busca nativa
        val ytPackages = listOf(
            "com.google.android.youtube.tv",
            "com.teamsmart.videomanager.tv",
            "com.liskovsoft.smarttubetv.beta",
            "com.liskovsoft.smarttubetv",
            "com.google.android.youtube"
        )
        for (pkg in ytPackages) {
            if (!isPackageInstalled(pkg)) continue
            val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage(pkg)
                putExtra("query", cleaned)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(searchIntent)) return true

            val viewIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/results?search_query=$encoded")
            ).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(viewIntent)) return true
        }

        // 2. Fallback para qualquer app de música/vídeo ou navegador
        val mediaSearch = Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").apply {
            putExtra("query", cleaned)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(mediaSearch)) return true

        val browserIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/results?search_query=$encoded")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStartActivity(browserIntent)
    }

    fun adjustVolume(direction: Int, steps: Int = 2): String {
        val am = audioManager ?: return "Controle de áudio indisponível."
        return try {
            repeat(steps.coerceIn(1, 5)) {
                am.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    direction,
                    AudioManager.FLAG_SHOW_UI
                )
            }
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val pct = (current * 100) / max
            when (direction) {
                AudioManager.ADJUST_RAISE -> "Volume aumentado para $pct%."
                AudioManager.ADJUST_LOWER -> "Volume reduzido para $pct%."
                AudioManager.ADJUST_MUTE -> "Áudio colocado no mudo."
                AudioManager.ADJUST_UNMUTE -> "Mudo desativado. Volume em $pct%."
                AudioManager.ADJUST_TOGGLE_MUTE -> {
                    val muted = am.isStreamMute(AudioManager.STREAM_MUSIC)
                    if (muted) "Áudio colocado no mudo." else "Som reativado em $pct%."
                }
                else -> "Volume ajustado para $pct%."
            }
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao ajustar volume", e)
            "Não foi possível ajustar o volume neste aparelho."
        }
    }

    fun setVolumePercent(percent: Int): String {
        val am = audioManager ?: return "Controle de áudio indisponível."
        return try {
            val clamped = percent.coerceIn(0, 100)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = ((clamped / 100f) * max).toInt()
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            "Volume definido para $clamped%."
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao definir volume", e)
            "Não foi possível definir o volume."
        }
    }

    fun getVolumePercent(): Int {
        val am = audioManager ?: return 0
        return try {
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            (current * 100) / max
        } catch (_: Exception) {
            0
        }
    }

    fun sendMediaKey(keyCode: Int): Boolean {
        val am = audioManager ?: return false
        return try {
            val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
            val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
            am.dispatchMediaKeyEvent(down)
            am.dispatchMediaKeyEvent(up)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao enviar tecla de mídia $keyCode", e)
            false
        }
    }

    fun openHome(): Boolean {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStartActivity(home)
    }

    fun openSystemSettings(wifiOnly: Boolean = false): Boolean {
        val action = if (wifiOnly) Settings.ACTION_WIFI_SETTINGS else Settings.ACTION_SETTINGS
        return tryStartActivity(Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }

    fun getHardwareInfo(): DeviceHardwareInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalMb = memInfo.totalMem / (1024L * 1024L)
        val availMb = memInfo.availMem / (1024L * 1024L)
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "armeabi-v7a"
        val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        return DeviceHardwareInfo(
            model = model,
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            primaryAbi = abi,
            totalRamMb = totalMb,
            availableRamMb = availMb
        )
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return try {
            pm.getPackageInfo(pkg, 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun tryStartActivity(intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun safeLoadIcon(drawable: Drawable?): androidx.compose.ui.graphics.ImageBitmap? {
        drawable ?: return null
        return try {
            val sizePx = 72
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            bmp.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    private fun priorityScore(label: String, packageName: String): Int {
        val n = normalize(label)
        val p = packageName.lowercase()
        return when {
            "unitv" in n || "unitv" in p -> 100
            "youtube" in n -> 95
            "netflix" in n -> 90
            "prime" in n || "amazon" in p -> 85
            "globoplay" in n -> 82
            "disney" in n -> 80
            "spotify" in n -> 78
            "max" == n || "hbo" in n -> 75
            "smarttube" in n -> 72
            "configur" in n || "settings" in p -> 60
            "play store" in n || "vending" in p -> 55
            "chrome" in n -> 50
            else -> 0
        }
    }

    private fun cleanAppQuery(raw: String): String {
        return normalize(raw)
            .replace(Regex("^(o|a|os|as|no|na|app|aplicativo|programa|canal|meu|minha)\\s+"), "")
            .replace(Regex("\\s+(no unitv|na tv|no receptor)$"), "")
            .trim()
    }

    private fun normalize(input: String): String {
        val noMarks = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        return noMarks.lowercase().replace("[^a-z0-9\\s]".toRegex(), " ")
            .replace("\\s+".toRegex(), " ")
            .trim()
    }

    companion object {
        private const val TAG = "VozTvControl"
        private val APP_ALIASES = mapOf(
            "unitv" to listOf("unitv", "uni tv", "tvexpress"),
            "uni tv" to listOf("unitv", "uni tv"),
            "tv" to listOf("unitv", "live tv", "iptv", "canais"),
            "youtube" to listOf("youtube", "smarttube"),
            "musica" to listOf("spotify", "youtube music", "youtube"),
            "netflix" to listOf("netflix"),
            "prime" to listOf("prime video", "amazon"),
            "amazon" to listOf("prime video", "amazon"),
            "globo" to listOf("globoplay"),
            "disney" to listOf("disney"),
            "loja" to listOf("play store", "vending"),
            "playstore" to listOf("play store", "vending"),
            "navegador" to listOf("chrome", "browser", "firefox"),
            "internet" to listOf("chrome", "browser")
        )
    }
}
