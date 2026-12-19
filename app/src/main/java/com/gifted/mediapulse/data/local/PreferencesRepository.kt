package com.gifted.mediapulse.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "pulsewave_prefs")

enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

data class AppSettings(
    val apiBaseUrl: String = DEFAULT_BASE_URL,
    val useDirectStreamBuffer: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://mcow.gifted.eu.cc/"
    }
}

class PreferencesRepository(private val context: Context) {
    private val keyBaseUrl = stringPreferencesKey("api_base_url")
    private val keyStreamBuffer = booleanPreferencesKey("use_direct_stream_buffer")
    private val keyThemeMode = stringPreferencesKey("theme_mode")
    private val keyDismissedUpdateVersion = stringPreferencesKey("dismissed_update_version")

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val rawUrl = prefs[keyBaseUrl] ?: AppSettings.DEFAULT_BASE_URL
        val migrated = if (rawUrl.contains("api.mcow.gifted.eu.cc", ignoreCase = true)) {
            AppSettings.DEFAULT_BASE_URL
        } else {
            rawUrl
        }
        val themeStr = prefs[keyThemeMode] ?: AppThemeMode.SYSTEM.name
        val themeMode = runCatching { AppThemeMode.valueOf(themeStr) }.getOrDefault(AppThemeMode.SYSTEM)
        AppSettings(
            apiBaseUrl = normalizeBaseUrl(migrated),
            useDirectStreamBuffer = prefs[keyStreamBuffer] ?: false,
            themeMode = themeMode,
        )
    }

    val dismissedUpdateVersionFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[keyDismissedUpdateVersion]
    }

    suspend fun setDismissedUpdateVersion(versionKey: String?) {
        context.dataStore.edit { prefs ->
            if (versionKey.isNullOrBlank()) {
                prefs.remove(keyDismissedUpdateVersion)
            } else {
                prefs[keyDismissedUpdateVersion] = versionKey
            }
        }
    }

    suspend fun updateBaseUrl(url: String) {
        val normalized = normalizeBaseUrl(url)
        context.dataStore.edit { prefs ->
            prefs[keyBaseUrl] = normalized
        }
    }

    suspend fun setUseDirectStreamBuffer(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[keyStreamBuffer] = enabled
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[keyThemeMode] = mode.name
        }
    }

    suspend fun resetDefaults() {
        context.dataStore.edit { prefs ->
            prefs[keyBaseUrl] = AppSettings.DEFAULT_BASE_URL
            prefs[keyStreamBuffer] = false
            prefs[keyThemeMode] = AppThemeMode.SYSTEM.name
        }
    }

    companion object {
        fun normalizeBaseUrl(raw: String): String {
            var cleaned = raw.trim()
            if (cleaned.startsWith("htps://", ignoreCase = true)) {
                cleaned = "https://" + cleaned.substring(7)
            } else if (!cleaned.startsWith("http://", ignoreCase = true) &&
                !cleaned.startsWith("https://", ignoreCase = true)
            ) {
                cleaned = "https://$cleaned"
            }
            if (!cleaned.endsWith("/")) {
                cleaned += "/"
            }
            return cleaned
        }
    }
}
