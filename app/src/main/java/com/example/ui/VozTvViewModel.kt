package com.example.ui

import android.app.Application
import android.media.AudioManager
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiRepository
import com.example.data.AssistantPreferences
import com.example.data.PlaceholderAiRepository
import com.example.data.SettingsDataStore
import com.example.engine.AppTab
import com.example.engine.AssistantStatus
import com.example.engine.CommandCategory
import com.example.engine.CommandOutcome
import com.example.engine.CommandRouter
import com.example.engine.DeviceHardwareInfo
import com.example.engine.HistoryEntry
import com.example.engine.InstalledAppInfo
import com.example.engine.TextToSpeechEngine
import com.example.engine.TvControlEngine
import com.example.engine.VoiceWakeRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MainUiState(
    val currentTab: AppTab = AppTab.ASSISTANT,
    val status: AssistantStatus = AssistantStatus.Idle,
    val hasMicPermission: Boolean = false,
    val isSpeechAvailable: Boolean = true,
    val rmsLevel: Float = 0f,
    val lastUserCommand: String = "",
    val lastResponse: String = "",
    val lastResponseCategory: CommandCategory? = null,
    val lastResponseIsAiDemo: Boolean = false,
    val errorBanner: String? = null,
    val preferences: AssistantPreferences = AssistantPreferences(),
    val isTtsReady: Boolean = false,
    val isPtBrVoiceAvailable: Boolean = false,
    val isSpeaking: Boolean = false,
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
    val appSearchQuery: String = "",
    val history: List<HistoryEntry> = emptyList(),
    val hardwareInfo: DeviceHardwareInfo? = null,
    val currentVolumePercent: Int = 50
)

class VozTvViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SettingsDataStore(application)
    private val ttsEngine = TextToSpeechEngine(application)
    private val tvControl = TvControlEngine(application)
    private val aiRepository: AiRepository = PlaceholderAiRepository()
    private val commandRouter = CommandRouter(tvControl, aiRepository)

    private val wakeRecognizer = VoiceWakeRecognizer(
        context = application,
        onWakeWordOnly = ::handleWakeWordTriggered,
        onCommandRecognized = ::processCommand,
        onPartialText = ::handlePartialText,
        onModeChanged = ::handleRecognizerModeChanged,
        onErrorMessage = ::handleVoiceError
    )

    private val _uiState = MutableStateFlow(
        MainUiState(
            isSpeechAvailable = wakeRecognizer.isAvailable,
            hardwareInfo = tvControl.getHardwareInfo(),
            currentVolumePercent = tvControl.getVolumePercent()
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var isAppInForeground = false
    private var nextHistoryId = 1L

    init {
        observePreferences()
        observeVoiceStreams()
        refreshInstalledApps()
    }

    private fun observePreferences() {
        viewModelScope.launch {
            settingsStore.preferences.collect { prefs ->
                _uiState.update { it.copy(preferences = prefs) }
                ttsEngine.updateVoiceParams(prefs.ttsSpeechRate, prefs.ttsPitch)
                wakeRecognizer.setWakePhrase(prefs.wakePhrase)
                val shouldWake = prefs.wakeListeningEnabled && _uiState.value.hasMicPermission
                wakeRecognizer.setWakeEnabled(shouldWake)
            }
        }
    }

    private fun observeVoiceStreams() {
        viewModelScope.launch {
            wakeRecognizer.rmsLevel.collect { level ->
                _uiState.update { it.copy(rmsLevel = level) }
            }
        }
        viewModelScope.launch {
            ttsEngine.isReady.collect { ready ->
                _uiState.update { it.copy(isTtsReady = ready) }
            }
        }
        viewModelScope.launch {
            ttsEngine.isPtBrAvailable.collect { available ->
                _uiState.update { it.copy(isPtBrVoiceAvailable = available) }
            }
        }
        viewModelScope.launch {
            ttsEngine.isSpeaking.collect { speaking ->
                _uiState.update { state ->
                    val nextStatus = if (!speaking && state.status is AssistantStatus.Speaking) {
                        resolveIdleOrWakeStatus(state)
                    } else {
                        state.status
                    }
                    state.copy(isSpeaking = speaking, status = nextStatus)
                }
            }
        }
    }

    fun onMicPermissionResult(granted: Boolean) {
        _uiState.update { state ->
            val nextStatus = when {
                !granted -> AssistantStatus.PermissionNeeded
                !state.isSpeechAvailable -> AssistantStatus.Unavailable
                state.preferences.wakeListeningEnabled && isAppInForeground -> AssistantStatus.WakeListening
                else -> AssistantStatus.Idle
            }
            state.copy(
                hasMicPermission = granted,
                status = nextStatus,
                errorBanner = if (granted) null else state.errorBanner
            )
        }
        wakeRecognizer.setWakeEnabled(granted && _uiState.value.preferences.wakeListeningEnabled)
        if (granted && isAppInForeground) {
            wakeRecognizer.setForegroundActive(true)
        }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        isAppInForeground = inForeground
        val state = _uiState.value
        wakeRecognizer.setForegroundActive(inForeground && state.hasMicPermission)
        if (inForeground) {
            refreshHardwareInfo()
            _uiState.update {
                it.copy(currentVolumePercent = tvControl.getVolumePercent())
            }
        } else {
            ttsEngine.stop()
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(currentTab = tab) }
        if (tab == AppTab.APPS && _uiState.value.installedApps.isEmpty()) {
            refreshInstalledApps()
        } else if (tab == AppTab.SETTINGS) {
            refreshHardwareInfo()
        }
    }

    fun onOrbClicked() {
        val state = _uiState.value
        if (state.isSpeaking) {
            stopSpeaking()
            return
        }
        if (!state.hasMicPermission) {
            _uiState.update { it.copy(status = AssistantStatus.PermissionNeeded) }
            return
        }
        if (!state.isSpeechAvailable) {
            _uiState.update {
                it.copy(
                    status = AssistantStatus.Unavailable,
                    errorBanner = "Serviço de voz não disponível neste dispositivo. Use o campo de texto abaixo."
                )
            }
            return
        }
        when (state.status) {
            is AssistantStatus.ActiveListening -> wakeRecognizer.stopActiveAndReset()
            else -> {
                _uiState.update { it.copy(errorBanner = null) }
                wakeRecognizer.startActiveCommandNow()
            }
        }
    }

    fun stopSpeaking() {
        ttsEngine.stop()
        wakeRecognizer.resumeAfterTts(listenForCommandNow = false)
        _uiState.update { state ->
            state.copy(status = resolveIdleOrWakeStatus(state))
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun processCommand(rawText: String) {
        val cleaned = rawText.trim()
        if (cleaned.isEmpty()) {
            wakeRecognizer.resumeAfterTts(listenForCommandNow = false)
            return
        }

        wakeRecognizer.pauseForTts()
        _uiState.update {
            it.copy(
                lastUserCommand = cleaned,
                status = AssistantStatus.Processing(cleaned),
                errorBanner = null
            )
        }

        viewModelScope.launch {
            val apps = _uiState.value.installedApps
            val outcome = commandRouter.route(cleaned, apps)
            val (reply, category, isDemo) = when (outcome) {
                is CommandOutcome.AppOpened -> Triple(outcome.reply, CommandCategory.APP, false)
                is CommandOutcome.YouTubeOpened -> Triple(outcome.reply, CommandCategory.YOUTUBE, false)
                is CommandOutcome.SystemControl -> Triple(outcome.reply, CommandCategory.CONTROL, false)
                is CommandOutcome.LocalInfo -> Triple(outcome.reply, CommandCategory.INFO, false)
                is CommandOutcome.AiAnswer -> Triple(
                    outcome.reply,
                    if (outcome.isDemo) CommandCategory.AI_DEMO else CommandCategory.INFO,
                    outcome.isDemo
                )
                is CommandOutcome.NotFound -> Triple(outcome.reply, CommandCategory.ERROR, false)
            }

            appendHistory(
                userText = cleaned,
                assistantText = reply,
                category = category,
                isAiDemo = isDemo
            )

            _uiState.update {
                it.copy(
                    lastResponse = reply,
                    lastResponseCategory = category,
                    lastResponseIsAiDemo = isDemo,
                    currentVolumePercent = tvControl.getVolumePercent()
                )
            }

            speakIfEnabled(reply, isDemo, listenAfter = false)
        }
    }

    fun launchInstalledApp(app: InstalledAppInfo) {
        val ok = tvControl.launchApp(app.packageName)
        val reply = if (ok) "Abrindo ${app.label}." else "Não foi possível abrir ${app.label}."
        appendHistory(
            userText = "Abrir ${app.label}",
            assistantText = reply,
            category = if (ok) CommandCategory.APP else CommandCategory.ERROR,
            isAiDemo = false
        )
        _uiState.update {
            it.copy(
                lastUserCommand = "Abrir ${app.label}",
                lastResponse = reply,
                lastResponseCategory = if (ok) CommandCategory.APP else CommandCategory.ERROR,
                lastResponseIsAiDemo = false
            )
        }
        speakIfEnabled(reply, isAiDemo = false, listenAfter = false)
    }

    fun adjustVolumeQuick(direction: Int) {
        val reply = tvControl.adjustVolume(direction, steps = 2)
        val label = when (direction) {
            AudioManager.ADJUST_RAISE -> "Aumentar volume"
            AudioManager.ADJUST_LOWER -> "Diminuir volume"
            else -> "Alternar mudo"
        }
        appendHistory(label, reply, CommandCategory.CONTROL, false)
        _uiState.update {
            it.copy(
                lastUserCommand = label,
                lastResponse = reply,
                lastResponseCategory = CommandCategory.CONTROL,
                lastResponseIsAiDemo = false,
                currentVolumePercent = tvControl.getVolumePercent()
            )
        }
        speakIfEnabled(reply, isAiDemo = false, listenAfter = false)
    }

    fun togglePlayPauseQuick() {
        val ok = tvControl.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        val reply = if (ok) "Comando de reprodução enviado." else "Não foi possível controlar a mídia."
        appendHistory("Pausar / Tocar", reply, CommandCategory.CONTROL, false)
        _uiState.update {
            it.copy(
                lastUserCommand = "Pausar / Tocar",
                lastResponse = reply,
                lastResponseCategory = CommandCategory.CONTROL,
                lastResponseIsAiDemo = false
            )
        }
    }

    fun goHomeQuick() {
        tvControl.openHome()
    }

    fun speakLastResponse() {
        val text = _uiState.value.lastResponse
        if (text.isNotBlank()) {
            wakeRecognizer.pauseForTts()
            _uiState.update {
                it.copy(status = AssistantStatus.Speaking(text, it.lastResponseIsAiDemo))
            }
            ttsEngine.speak(text) {
                wakeRecognizer.resumeAfterTts(listenForCommandNow = false)
            }
        }
    }

    fun testPortugueseVoice() {
        val sample = "Olá! Eu sou o VozTV, seu assistente de voz em português para controlar o receptor UniTV V10."
        wakeRecognizer.pauseForTts()
        _uiState.update { it.copy(status = AssistantStatus.Speaking(sample, false)) }
        ttsEngine.speak(sample) {
            wakeRecognizer.resumeAfterTts(listenForCommandNow = false)
        }
    }

    fun updateAppSearchQuery(query: String) {
        _uiState.update { it.copy(appSearchQuery = query) }
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val apps = tvControl.loadInstalledApps(includeIcons = true)
            _uiState.update { it.copy(installedApps = apps, isLoadingApps = false) }
        }
    }

    fun refreshHardwareInfo() {
        _uiState.update { it.copy(hardwareInfo = tvControl.getHardwareInfo()) }
    }

    fun clearHistory() {
        _uiState.update { it.copy(history = emptyList()) }
    }

    fun setWakeListeningEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setWakeListeningEnabled(enabled) }
    }

    fun setWakePhrase(phrase: String) {
        viewModelScope.launch { settingsStore.setWakePhrase(phrase) }
    }

    fun setTtsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setTtsEnabled(enabled) }
    }

    fun setTtsSpeechRate(rate: Float) {
        viewModelScope.launch { settingsStore.setTtsSpeechRate(rate) }
    }

    fun setTtsPitch(pitch: Float) {
        viewModelScope.launch { settingsStore.setTtsPitch(pitch) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setKeepScreenOn(enabled) }
    }

    private fun handleWakeWordTriggered() {
        val greeting = "Pois não?"
        wakeRecognizer.pauseForTts()
        if (_uiState.value.preferences.ttsEnabled && _uiState.value.isTtsReady) {
            _uiState.update { it.copy(status = AssistantStatus.Speaking(greeting, false)) }
            ttsEngine.speak(greeting) {
                wakeRecognizer.resumeAfterTts(listenForCommandNow = true)
            }
        } else {
            wakeRecognizer.resumeAfterTts(listenForCommandNow = true)
        }
    }

    private fun handlePartialText(partial: String) {
        _uiState.update { state ->
            if (state.status is AssistantStatus.ActiveListening) {
                state.copy(status = AssistantStatus.ActiveListening(partial))
            } else {
                state
            }
        }
    }

    private fun handleRecognizerModeChanged(mode: VoiceWakeRecognizer.Mode) {
        _uiState.update { state ->
            if (state.status is AssistantStatus.Processing || state.status is AssistantStatus.Speaking) {
                return@update state
            }
            val nextStatus = when {
                !state.hasMicPermission -> AssistantStatus.PermissionNeeded
                !state.isSpeechAvailable -> AssistantStatus.Unavailable
                mode == VoiceWakeRecognizer.Mode.ACTIVE_LISTENING -> AssistantStatus.ActiveListening("")
                mode == VoiceWakeRecognizer.Mode.WAKE_LISTENING -> AssistantStatus.WakeListening
                else -> AssistantStatus.Idle
            }
            state.copy(status = nextStatus)
        }
    }

    private fun handleVoiceError(message: String) {
        _uiState.update { it.copy(errorBanner = message) }
    }

    private fun speakIfEnabled(text: String, isAiDemo: Boolean, listenAfter: Boolean) {
        if (_uiState.value.preferences.ttsEnabled && _uiState.value.isTtsReady) {
            _uiState.update { it.copy(status = AssistantStatus.Speaking(text, isAiDemo)) }
            ttsEngine.speak(text) {
                wakeRecognizer.resumeAfterTts(listenForCommandNow = listenAfter)
            }
        } else {
            wakeRecognizer.resumeAfterTts(listenForCommandNow = listenAfter)
            _uiState.update { state ->
                state.copy(status = resolveIdleOrWakeStatus(state))
            }
        }
    }

    private fun resolveIdleOrWakeStatus(state: MainUiState): AssistantStatus {
        return when {
            !state.hasMicPermission -> AssistantStatus.PermissionNeeded
            !state.isSpeechAvailable -> AssistantStatus.Unavailable
            state.preferences.wakeListeningEnabled && isAppInForeground -> AssistantStatus.WakeListening
            else -> AssistantStatus.Idle
        }
    }

    private fun appendHistory(
        userText: String,
        assistantText: String,
        category: CommandCategory,
        isAiDemo: Boolean
    ) {
        val time = SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date())
        val entry = HistoryEntry(
            id = nextHistoryId++,
            timestamp = time,
            userText = userText,
            assistantText = assistantText,
            category = category,
            isAiDemo = isAiDemo
        )
        _uiState.update { state ->
            // Limita a 30 registros para manter consumo mínimo em 2GB RAM
            state.copy(history = (listOf(entry) + state.history).take(30))
        }
    }

    override fun onCleared() {
        super.onCleared()
        wakeRecognizer.release()
        ttsEngine.release()
    }
}
