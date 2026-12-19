package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "voztv_settings")

data class AssistantPreferences(
    val wakeListeningEnabled: Boolean = true,
    val wakePhrase: String = "oi assistente",
    val ttsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val keepScreenOn: Boolean = true
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val WAKE_LISTENING = booleanPreferencesKey("wake_listening_enabled")
        val WAKE_PHRASE = stringPreferencesKey("wake_phrase")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val TTS_RATE = floatPreferencesKey("tts_speech_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
    }

    val preferences: Flow<AssistantPreferences> = context.settingsDataStore.data.map { prefs ->
        AssistantPreferences(
            wakeListeningEnabled = prefs[Keys.WAKE_LISTENING] ?: true,
            wakePhrase = prefs[Keys.WAKE_PHRASE]?.ifBlank { "oi assistente" } ?: "oi assistente",
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            ttsSpeechRate = prefs[Keys.TTS_RATE] ?: 1.0f,
            ttsPitch = prefs[Keys.TTS_PITCH] ?: 1.0f,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true
        )
    }

    suspend fun setWakeListeningEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.WAKE_LISTENING] = enabled }
    }

    suspend fun setWakePhrase(phrase: String) {
        val cleaned = phrase.trim().lowercase().ifBlank { "oi assistente" }
        context.settingsDataStore.edit { it[Keys.WAKE_PHRASE] = cleaned }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun setTtsSpeechRate(rate: Float) {
        context.settingsDataStore.edit { it[Keys.TTS_RATE] = rate.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setTtsPitch(pitch: Float) {
        context.settingsDataStore.edit { it[Keys.TTS_PITCH] = pitch.coerceIn(0.7f, 1.5f) }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }
}
