package com.pgrecap.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "pg_recap_settings")

data class ServerSettings(
    val serverUrl: String = "",
    val apiKey: String = ""
) {
    val isConfigured: Boolean get() = serverUrl.isNotBlank()
}

/**
 * Stores the AI server address and API key on the device.
 * Note: stored unencrypted in app-private storage — fine for an MVP,
 * move to EncryptedSharedPreferences / Keystore before production.
 */
class SettingsRepository(private val context: Context) {

    private val serverUrlKey = stringPreferencesKey("server_url")
    private val apiKeyKey = stringPreferencesKey("api_key")

    val settings: Flow<ServerSettings> = context.settingsDataStore.data.map { prefs ->
        ServerSettings(
            serverUrl = prefs[serverUrlKey].orEmpty(),
            apiKey = prefs[apiKeyKey].orEmpty()
        )
    }

    suspend fun current(): ServerSettings = settings.first()

    suspend fun save(serverUrl: String, apiKey: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[serverUrlKey] = serverUrl.trim()
            prefs[apiKeyKey] = apiKey.trim()
        }
    }
}
