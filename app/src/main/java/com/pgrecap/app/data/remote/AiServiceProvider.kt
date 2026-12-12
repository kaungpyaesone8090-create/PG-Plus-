package com.pgrecap.app.data.remote

import com.pgrecap.app.data.settings.ServerSettings
import com.pgrecap.app.data.settings.SettingsRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/**
 * Returns the right AiService for the current settings:
 * - no server URL  -> NotConnectedAiService (honest failure)
 * - server URL set -> RemoteAiService (cached until settings change)
 */
class AiServiceProvider(
    private val settingsRepository: SettingsRepository,
    private val json: Json
) {
    private val mutex = Mutex()
    private var cached: Pair<ServerSettings, RemoteAiService>? = null

    suspend fun current(): AiService = mutex.withLock {
        val settings = settingsRepository.current()
        if (!settings.isConfigured) return@withLock NotConnectedAiService()
        cached?.let { (s, service) -> if (s == settings) return@withLock service }
        try {
            RemoteAiService.create(settings, json).also { cached = settings to it }
        } catch (e: IllegalArgumentException) {
            NotConnectedAiService("Server URL is not valid: ${settings.serverUrl}")
        }
    }
}
