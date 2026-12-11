package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "vietchat_prefs")
private const val API_KEY_PREFIX = "api_key_"

data class AppSettings(
    val signedInUserId: String? = null,
    val explicitlySignedOut: Boolean = false,
    val darkMode: Boolean = false,
    val autoSpeakTts: Boolean = false,
    val ttsSpeed: Float = 1.0f,
    val userApiKeys: Map<String, String> = emptyMap()
)

class SessionPreferences(private val context: Context) {
    private object Keys {
        val SIGNED_IN_USER_ID = stringPreferencesKey("signed_in_user_id")
        val EXPLICITLY_SIGNED_OUT = booleanPreferencesKey("explicitly_signed_out")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val AUTO_SPEAK_TTS = booleanPreferencesKey("auto_speak_tts")
        val TTS_SPEED = floatPreferencesKey("tts_speed")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val keysMap = mutableMapOf<String, String>()
        prefs.asMap().forEach { (prefKey, value) ->
            val name = prefKey.name
            if (name.startsWith(API_KEY_PREFIX) && value is String && value.isNotBlank()) {
                keysMap[name.removePrefix(API_KEY_PREFIX)] = value
            }
        }
        AppSettings(
            signedInUserId = prefs[Keys.SIGNED_IN_USER_ID],
            explicitlySignedOut = prefs[Keys.EXPLICITLY_SIGNED_OUT] ?: false,
            darkMode = prefs[Keys.DARK_MODE] ?: false,
            autoSpeakTts = prefs[Keys.AUTO_SPEAK_TTS] ?: false,
            ttsSpeed = prefs[Keys.TTS_SPEED] ?: 1.0f,
            userApiKeys = keysMap
        )
    }

    suspend fun setSignedInUserId(userId: String?, signedOutExplicitly: Boolean = false) {
        context.dataStore.edit { prefs ->
            if (userId == null) {
                prefs.remove(Keys.SIGNED_IN_USER_ID)
                prefs[Keys.EXPLICITLY_SIGNED_OUT] = signedOutExplicitly
            } else {
                prefs[Keys.SIGNED_IN_USER_ID] = userId
                prefs[Keys.EXPLICITLY_SIGNED_OUT] = false
            }
        }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setAutoSpeakTts(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SPEAK_TTS] = enabled }
    }

    suspend fun setTtsSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.TTS_SPEED] = speed.coerceIn(0.6f, 1.8f) }
    }

    suspend fun saveApiKey(slotKey: String, apiKey: String) {
        val prefKey = stringPreferencesKey("$API_KEY_PREFIX${slotKey.trim()}")
        val trimmed = apiKey.trim()
        context.dataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(prefKey)
            } else {
                prefs[prefKey] = trimmed
            }
        }
    }

    suspend fun getAllApiKeysSnapshot(): Map<String, String> = settingsFlow.first().userApiKeys
}
