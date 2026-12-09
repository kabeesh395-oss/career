package com.example.careerpilot.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

class UserPreferencesManager(private val context: Context) {

    init {
        // Migrate previously stored plaintext Gemini keys to Android Keystore-backed AES-GCM.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                val stored = context.dataStore.data.first()[CUSTOM_GEMINI_API_KEY].orEmpty()
                if (stored.isNotBlank() && !ApiKeyCipher.isEncrypted(stored)) {
                    val encrypted = ApiKeyCipher.encrypt(stored)
                    context.dataStore.edit { prefs ->
                        if (prefs[CUSTOM_GEMINI_API_KEY] == stored) prefs[CUSTOM_GEMINI_API_KEY] = encrypted
                    }
                }
            }
        }
    }

    companion object {
        val DARK_MODE_ENABLED = booleanPreferencesKey("dark_mode_enabled")
        val TARGET_ROLE = stringPreferencesKey("target_role")
        val OFFLINE_MODE = booleanPreferencesKey("offline_mode")
        val LAST_SYNC_TIMESTAMP = longPreferencesKey("last_sync_timestamp")
        val AUTO_SYNC_ENABLED = booleanPreferencesKey("auto_sync_enabled")
        val CUSTOM_GEMINI_API_KEY = stringPreferencesKey("custom_gemini_api_key")
    }

    val customGeminiApiKey: Flow<String> = context.dataStore.data.map { prefs ->
        val stored = prefs[CUSTOM_GEMINI_API_KEY].orEmpty()
        runCatching { ApiKeyCipher.decrypt(stored) }.getOrDefault("")
    }

    val isDarkMode: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[DARK_MODE_ENABLED] ?: true
    }

    val targetRole: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[TARGET_ROLE] ?: ""
    }

    val isOfflineMode: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[OFFLINE_MODE] ?: false
    }

    val lastSyncTimestamp: Flow<Long> = context.dataStore.data.map { prefs ->
        prefs[LAST_SYNC_TIMESTAMP] ?: 0L
    }

    val isAutoSyncEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[AUTO_SYNC_ENABLED] ?: true
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[DARK_MODE_ENABLED] = enabled
        }
    }

    suspend fun setTargetRole(role: String) {
        context.dataStore.edit { prefs ->
            prefs[TARGET_ROLE] = role
        }
    }

    suspend fun setOfflineMode(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[OFFLINE_MODE] = enabled
        }
    }

    suspend fun updateLastSyncTimestamp(timestamp: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            prefs[LAST_SYNC_TIMESTAMP] = timestamp
        }
    }

    suspend fun setAutoSyncEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[AUTO_SYNC_ENABLED] = enabled
        }
    }

    suspend fun setCustomGeminiApiKey(apiKey: String) {
        val normalized = apiKey.trim()
        val stored = if (normalized.isBlank()) "" else ApiKeyCipher.encrypt(normalized)
        context.dataStore.edit { prefs ->
            prefs[CUSTOM_GEMINI_API_KEY] = stored
        }
    }
}
