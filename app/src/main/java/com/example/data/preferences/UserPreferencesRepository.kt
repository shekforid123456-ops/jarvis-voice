package com.example.data.preferences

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

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_prefs")

data class JarvisPreferences(
    val languageCode: String = "bn-BD",
    val askBeforeActing: Boolean = true,
    val autoFollowUpMic: Boolean = true,
    val speakReplies: Boolean = true,
    val wakeWordEnabled: Boolean = true,
    val alwaysOnBackground: Boolean = true,
    val announceNotifications: Boolean = true,
    val voiceName: String = "Charon",
    val speechSpeed: Float = 1.0f
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val ASK_BEFORE_ACTING = booleanPreferencesKey("ask_before_acting")
        val AUTO_FOLLOW_UP_MIC = booleanPreferencesKey("auto_follow_up_mic")
        val SPEAK_REPLIES = booleanPreferencesKey("speak_replies")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val ALWAYS_ON_BACKGROUND = booleanPreferencesKey("always_on_background")
        val ANNOUNCE_NOTIFICATIONS = booleanPreferencesKey("announce_notifications")
        val VOICE_NAME = stringPreferencesKey("voice_name")
        val SPEECH_SPEED = floatPreferencesKey("speech_speed")
    }

    val preferencesFlow: Flow<JarvisPreferences> = context.dataStore.data.map { prefs ->
        JarvisPreferences(
            languageCode = prefs[Keys.LANGUAGE_CODE] ?: "bn-BD",
            askBeforeActing = prefs[Keys.ASK_BEFORE_ACTING] ?: true,
            autoFollowUpMic = prefs[Keys.AUTO_FOLLOW_UP_MIC] ?: true,
            speakReplies = prefs[Keys.SPEAK_REPLIES] ?: true,
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: true,
            alwaysOnBackground = prefs[Keys.ALWAYS_ON_BACKGROUND] ?: true,
            announceNotifications = prefs[Keys.ANNOUNCE_NOTIFICATIONS] ?: true,
            voiceName = prefs[Keys.VOICE_NAME] ?: "Charon",
            speechSpeed = (prefs[Keys.SPEECH_SPEED] ?: 1.0f).coerceIn(0.8f, 1.3f)
        )
    }

    suspend fun setLanguageCode(code: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LANGUAGE_CODE] = code
        }
    }

    suspend fun setAskBeforeActing(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ASK_BEFORE_ACTING] = enabled
        }
    }

    suspend fun setAutoFollowUpMic(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUTO_FOLLOW_UP_MIC] = enabled
        }
    }

    suspend fun setSpeakReplies(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SPEAK_REPLIES] = enabled
        }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WAKE_WORD_ENABLED] = enabled
        }
    }

    suspend fun setAlwaysOnBackground(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ALWAYS_ON_BACKGROUND] = enabled
        }
    }

    suspend fun setAnnounceNotifications(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ANNOUNCE_NOTIFICATIONS] = enabled
        }
    }

    suspend fun setVoiceName(voiceName: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.VOICE_NAME] = voiceName
        }
    }

    suspend fun setSpeechSpeed(speed: Float) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SPEECH_SPEED] = speed.coerceIn(0.8f, 1.3f)
        }
    }
}
