package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.dataStore by preferencesDataStore(name = "vietchat_prefs")
private const val API_KEY_PREFIX = "api_key_"

data class AppSettings(
    val signedInUserId: String? = null,
    val explicitlySignedOut: Boolean = false,
    val themeMode: String = "system",
    val autoSpeakTts: Boolean = false,
    val ttsSpeed: Float = 1.0f,
    val userApiKeys: Map<String, String> = emptyMap(),
    val pinnedConversationIds: Set<String> = emptySet(),
    val archivedConversationIds: Set<String> = emptySet()
)

class SessionPreferences(private val context: Context) {
    private object Keys {
        val SIGNED_IN_USER_ID = stringPreferencesKey("signed_in_user_id")
        val EXPLICITLY_SIGNED_OUT = booleanPreferencesKey("explicitly_signed_out")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val AUTO_SPEAK_TTS = booleanPreferencesKey("auto_speak_tts")
        val TTS_SPEED = floatPreferencesKey("tts_speed")
        val PINNED_CONVERSATIONS = stringSetPreferencesKey("pinned_conversation_ids")
        val ARCHIVED_CONVERSATIONS = stringSetPreferencesKey("archived_conversation_ids")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val keysMap = mutableMapOf<String, String>()
        prefs.asMap().forEach { (prefKey, value) ->
            val name = prefKey.name
            if (name.startsWith(API_KEY_PREFIX) && value is String && value.isNotBlank()) {
                runCatching { ApiKeyCipher.decrypt(value) }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { keysMap[name.removePrefix(API_KEY_PREFIX)] = it }
            }
        }
        val savedThemeMode = prefs[Keys.THEME_MODE]
        val resolvedThemeMode = when {
            savedThemeMode != null -> savedThemeMode
            prefs[Keys.DARK_MODE] == true -> "dark"
            prefs[Keys.DARK_MODE] == false -> "light"
            else -> "system"
        }
        AppSettings(
            signedInUserId = prefs[Keys.SIGNED_IN_USER_ID],
            explicitlySignedOut = prefs[Keys.EXPLICITLY_SIGNED_OUT] ?: false,
            themeMode = resolvedThemeMode,
            autoSpeakTts = prefs[Keys.AUTO_SPEAK_TTS] ?: false,
            ttsSpeed = prefs[Keys.TTS_SPEED] ?: 1.0f,
            userApiKeys = keysMap,
            pinnedConversationIds = prefs[Keys.PINNED_CONVERSATIONS] ?: emptySet(),
            archivedConversationIds = prefs[Keys.ARCHIVED_CONVERSATIONS] ?: emptySet()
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

    suspend fun setThemeMode(mode: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode
        }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        setThemeMode(if (enabled) "dark" else "light")
    }

    suspend fun setAutoSpeakTts(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SPEAK_TTS] = enabled }
    }

    suspend fun setTtsSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.TTS_SPEED] = speed.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setConversationPinned(id: String, pinned: Boolean) {
        context.dataStore.edit { prefs ->
            val ids = prefs[Keys.PINNED_CONVERSATIONS].orEmpty().toMutableSet()
            if (pinned) ids.add(id) else ids.remove(id)
            prefs[Keys.PINNED_CONVERSATIONS] = ids
        }
    }

    suspend fun setConversationArchived(id: String, archived: Boolean) {
        context.dataStore.edit { prefs ->
            val ids = prefs[Keys.ARCHIVED_CONVERSATIONS].orEmpty().toMutableSet()
            if (archived) ids.add(id) else ids.remove(id)
            prefs[Keys.ARCHIVED_CONVERSATIONS] = ids
        }
    }

    suspend fun saveApiKey(slotKey: String, apiKey: String) {
        val prefKey = stringPreferencesKey("$API_KEY_PREFIX${slotKey.trim()}")
        val trimmed = apiKey.trim()
        context.dataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(prefKey)
            } else {
                prefs[prefKey] = ApiKeyCipher.encrypt(trimmed)
            }
        }
    }

    suspend fun getAllApiKeysSnapshot(): Map<String, String> {
        val prefs = context.dataStore.data.first()
        val legacyKeys = prefs.asMap().mapNotNull { (key, value) ->
            if (key.name.startsWith(API_KEY_PREFIX) && value is String && value.isNotBlank() && !value.startsWith(ApiKeyCipher.PREFIX)) {
                key.name.removePrefix(API_KEY_PREFIX) to value
            } else null
        }
        // Upgrade existing plaintext entries in place the first time keys are read.
        legacyKeys.forEach { (slot, key) -> saveApiKey(slot, key) }
        return settingsFlow.first().userApiKeys
    }
}

private object ApiKeyCipher {
    const val PREFIX = "enc:v1:"
    private const val KEY_ALIAS = "vietchat_api_key_v1"
    private const val ANDROID_KEY_STORE = "AndroidKeyStore"

    fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = cipher.iv + encrypted
        return PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decrypt(value: String): String {
        if (!value.startsWith(PREFIX)) return value // legacy value; migrated on the next snapshot read
        val combined = Base64.decode(value.removePrefix(PREFIX), Base64.NO_WRAP)
        require(combined.size > 12) { "Encrypted API key is truncated." }
        val iv = combined.copyOfRange(0, 12)
        val encrypted = combined.copyOfRange(12, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance("AES", ANDROID_KEY_STORE)
        generator.init(
            android.security.keystore.KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}
