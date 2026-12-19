package com.example.engine

import androidx.compose.ui.graphics.ImageBitmap

enum class AppTab {
    ASSISTANT,
    APPS,
    HISTORY,
    SETTINGS
}

enum class CommandCategory {
    APP,
    YOUTUBE,
    CONTROL,
    INFO,
    AI_DEMO,
    ERROR
}

sealed interface AssistantStatus {
    data object Idle : AssistantStatus
    data object PermissionNeeded : AssistantStatus
    data object Unavailable : AssistantStatus
    data object WakeListening : AssistantStatus
    data class ActiveListening(val partialText: String = "") : AssistantStatus
    data class Processing(val query: String) : AssistantStatus
    data class Speaking(val responseText: String, val isAiDemo: Boolean = false) : AssistantStatus
}

data class InstalledAppInfo(
    val label: String,
    val packageName: String,
    val isTvOptimized: Boolean,
    val iconBitmap: ImageBitmap? = null
)

data class DeviceHardwareInfo(
    val model: String,
    val androidVersion: String,
    val primaryAbi: String,
    val totalRamMb: Long,
    val availableRamMb: Long
)

data class HistoryEntry(
    val id: Long,
    val timestamp: String,
    val userText: String,
    val assistantText: String,
    val category: CommandCategory,
    val isAiDemo: Boolean = false
)

sealed interface CommandOutcome {
    data class AppOpened(val appLabel: String, val packageName: String, val reply: String) : CommandOutcome
    data class YouTubeOpened(val query: String, val reply: String) : CommandOutcome
    data class SystemControl(val reply: String) : CommandOutcome
    data class LocalInfo(val reply: String) : CommandOutcome
    data class AiAnswer(val reply: String, val isDemo: Boolean) : CommandOutcome
    data class NotFound(val reply: String) : CommandOutcome
}
