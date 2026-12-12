package com.pgrecap.app.di

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.pgrecap.app.PGRecapApp
import com.pgrecap.app.data.project.ProjectRepository
import com.pgrecap.app.data.remote.AiServiceProvider
import com.pgrecap.app.data.settings.SettingsRepository
import com.pgrecap.app.data.style.StyleRepository
import com.pgrecap.app.data.subtitle.SubtitleRepository
import com.pgrecap.app.data.video.VideoMetadataReader
import com.pgrecap.app.work.UploadScheduler
import kotlinx.serialization.json.Json

/**
 * Simple manual dependency container. Kept framework-free so the project
 * stays easy to build; can be swapped for Hilt later if the app grows.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    val settingsRepository = SettingsRepository(appContext)
    val projectRepository = ProjectRepository(appContext, json)
    val subtitleRepository = SubtitleRepository(appContext, json)
    val styleRepository = StyleRepository(appContext, json)
    val videoMetadataReader = VideoMetadataReader(appContext)
    val aiServiceProvider = AiServiceProvider(settingsRepository, json)
    val uploadScheduler = UploadScheduler(appContext)
}

@Composable
fun appContainer(): AppContainer =
    (LocalContext.current.applicationContext as PGRecapApp).container
