package com.pgrecap.app.ui.project

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.pgrecap.app.data.project.VideoProject
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.BackendNotice
import com.pgrecap.app.ui.components.ErrorNotice
import com.pgrecap.app.ui.components.GlowButton
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.GlowIcon
import com.pgrecap.app.ui.components.PgScaffold
import com.pgrecap.app.ui.components.SecondaryButton
import com.pgrecap.app.ui.components.SectionTitle
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgSuccess
import com.pgrecap.app.ui.theme.PgSurfaceHigh
import com.pgrecap.app.util.formatBytes
import com.pgrecap.app.util.formatDuration
import com.pgrecap.app.work.UploadUiState

@Composable
fun ProjectScreen(
    projectId: String,
    onBack: () -> Unit,
    onOpenSubtitles: () -> Unit,
    onOpenStyle: () -> Unit,
    onOpenTranslate: () -> Unit,
    onOpenVoice: () -> Unit
) {
    val container = appContainer()
    val context = LocalContext.current
    val vm: ProjectViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                ProjectViewModel(
                    projectId,
                    container.projectRepository,
                    container.settingsRepository,
                    container.uploadScheduler,
                    container.aiServiceProvider,
                    container.subtitleRepository,
                    context.cacheDir
                )
            }
        }
    )
    val project by vm.project.collectAsStateWithLifecycle()
    val serverConfigured by vm.serverConfigured.collectAsStateWithLifecycle()
    val upload by vm.upload.collectAsStateWithLifecycle()
    val subtitleStage by vm.subtitleStage.collectAsStateWithLifecycle()
    val subtitleProgress by vm.subtitleProgress.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { vm.startUpload() }

    PgScaffold(
        title = project?.title ?: "Project",
        onBack = onBack,
        snackbarHostState = snackbar
    ) { padding ->
        val current = project
        if (current == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Loading project…", color = PgMuted)
            }
            return@PgScaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            VideoPreview(current)
            Text(
                "${formatDuration(current.durationMs)} · ${formatBytes(current.sizeBytes)}" +
                    if (current.width > 0) " · ${current.width}×${current.height}" else "",
                color = PgMuted,
                style = MaterialTheme.typography.bodySmall
            )

            SectionTitle("Edit")
            ActionRow(Icons.Filled.Subtitles, "Burmese subtitles", "Edit, import & export .srt", onOpenSubtitles)
            ActionRow(
                Icons.Filled.Crop,
                "Frame and subtitle style",
                "Aspect ratio, zoom, background, subtitle look",
                onOpenStyle
            )
            ActionRow(Icons.Filled.Translate, "Translate EN → မြန်မာ", "AI translation", onOpenTranslate)
            ActionRow(Icons.Filled.RecordVoiceOver, "Burmese AI voice", "Choose a voice & generate", onOpenVoice)

            SectionTitle("Send to AI server")
            GlowCard(Modifier.fillMaxWidth(), glow = false) {
                Text(
                    "The video is uploaded in 8 MB pieces in the background, so long videos keep uploading " +
                        "if you leave the app and can resume after a network drop.",
                    style = MaterialTheme.typography.bodySmall,
                    color = PgMuted
                )
                if (!serverConfigured) {
                    BackendNotice("AI server not connected. Add the server URL in Settings to enable upload.")
                }
                when (val state = upload) {
                    UploadUiState.Idle -> Unit
                    UploadUiState.Waiting -> Text("Waiting for network…", color = PgMuted)
                    is UploadUiState.Running -> {
                        LinearProgressIndicator(
                            progress = { state.progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = PgPurple,
                            trackColor = PgSurfaceHigh
                        )
                        Text("Uploading… ${(state.progress * 100).toInt()}%", color = PgMuted)
                    }
                    is UploadUiState.Done -> {
                        Text("Uploaded ✓", color = PgSuccess)
                        Text(
                            "Now the server can listen to this video's audio and write the subtitles.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PgMuted
                        )
                        GlowButton(
                            text = if (subtitleStage != null) "Working…" else "Make subtitles from the audio",
                            icon = Icons.Filled.Subtitles,
                            enabled = subtitleStage == null && state.uploadId.isNotBlank(),
                            onClick = { vm.generateSubtitles(state.uploadId) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        subtitleStage?.let { stage ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    Modifier.size(18.dp), color = PgPurple, strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(stage, color = PgMuted, style = MaterialTheme.typography.bodySmall)
                            }
                            if (subtitleProgress > 0f) {
                                LinearProgressIndicator(
                                    progress = { subtitleProgress },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = PgPurple,
                                    trackColor = PgSurfaceHigh
                                )
                            }
                        }
                    }
                    is UploadUiState.Failed -> ErrorNotice(state.message, Modifier.fillMaxWidth())
                }
                val busy = upload is UploadUiState.Running || upload is UploadUiState.Waiting
                if (busy) {
                    SecondaryButton("Cancel upload", onClick = vm::cancelUpload, modifier = Modifier.fillMaxWidth())
                } else {
                    GlowButton(
                        text = "Upload video to AI server",
                        icon = Icons.Filled.CloudUpload,
                        enabled = serverConfigured,
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                vm.startUpload()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoPreview(project: VideoProject) {
    val context = LocalContext.current
    val player = remember(project.videoUri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(project.videoUri))
            prepare()
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    val ratio = if (project.width > 0 && project.height > 0) {
        (project.width.toFloat() / project.height).coerceIn(0.5f, 2.4f)
    } else 16f / 9f
    AndroidView(
        factory = { ctx -> PlayerView(ctx).apply { this.player = player } },
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black)
    )
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    GlowCard(Modifier.fillMaxWidth(), glow = false, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlowIcon(icon, size = 40)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PgMuted)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null, tint = PgMuted)
        }
    }
}
