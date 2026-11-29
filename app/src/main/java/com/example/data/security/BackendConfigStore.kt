package com.example.data.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File

private val Context.backendConfigDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ai_council_backend_config"
)

/**
 * Stores ONLY the non-secret HTTPS Backend Proxy URL.
 * Zero provider API keys are stored, embedded, or encrypted on the Android client.
 */
class BackendConfigStore(private val context: Context) {

    companion object {
        const val DEFAULT_BACKEND_HTTPS_URL = "https://ai-council-4.onrender.com"

        private val KEY_BACKEND_HTTPS_URL = stringPreferencesKey("backend_https_url")
        private val KEY_USER_CLEARED_DEFAULT = booleanPreferencesKey("user_cleared_default_backend")

        fun isValidHttpsUrl(rawUrl: String): Boolean {
            val trimmed = rawUrl.trim()
            if (!trimmed.startsWith("https://", ignoreCase = true)) return false
            val hostPart = trimmed.removePrefix("https://").removePrefix("HTTPS://")
            return hostPart.isNotBlank() && !hostPart.contains(" ") && hostPart.contains(".")
        }

        fun normalizeUrl(rawUrl: String): String =
            rawUrl.trim().trimEnd('/')
    }

    init {
        // Ensure no legacy client-side key store file remains on disk
        runCatching {
            val legacyFile = File(context.filesDir, "datastore/ai_council_encrypted_keys.preferences_pb")
            if (legacyFile.exists()) {
                legacyFile.delete()
            }
        }
    }

    private fun resolveUrl(prefs: Preferences): String {
        if (prefs[KEY_USER_CLEARED_DEFAULT] == true) return ""
        return prefs[KEY_BACKEND_HTTPS_URL]?.takeIf { it.isNotBlank() } ?: DEFAULT_BACKEND_HTTPS_URL
    }

    val backendUrlFlow: Flow<String> = context.backendConfigDataStore.data.map { prefs ->
        resolveUrl(prefs)
    }

    suspend fun getBackendUrl(): String =
        resolveUrl(context.backendConfigDataStore.data.first())

    suspend fun saveBackendUrl(rawUrl: String): Boolean {
        val normalized = normalizeUrl(rawUrl)
        if (!isValidHttpsUrl(normalized)) return false
        context.backendConfigDataStore.edit { prefs ->
            prefs[KEY_BACKEND_HTTPS_URL] = normalized
            prefs[KEY_USER_CLEARED_DEFAULT] = false
        }
        return true
    }

    suspend fun clearBackendUrl() {
        context.backendConfigDataStore.edit { prefs ->
            prefs.remove(KEY_BACKEND_HTTPS_URL)
            prefs[KEY_USER_CLEARED_DEFAULT] = true
        }
    }

    suspend fun resetToDefaultBackendUrl() {
        context.backendConfigDataStore.edit { prefs ->
            prefs.remove(KEY_BACKEND_HTTPS_URL)
            prefs.remove(KEY_USER_CLEARED_DEFAULT)
        }
    }
}
