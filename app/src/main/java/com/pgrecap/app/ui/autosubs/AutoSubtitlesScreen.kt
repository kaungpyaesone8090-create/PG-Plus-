package com.pgrecap.app.ui.autosubs

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.BackendNotice
import com.pgrecap.app.ui.components.ChipTone
import com.pgrecap.app.ui.components.ErrorNotice
import com.pgrecap.app.ui.components.GlowButton
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.GlowIcon
import com.pgrecap.app.ui.components.SectionTitle
import com.pgrecap.app.ui.components.StatusChip
import com.pgrecap.app.ui.theme.GlowTitleStyle
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgPurpleBright
import com.pgrecap.app.util.formatDuration

@Composable
fun AutoSubtitlesScreen(onOpenProject: (String) -> Unit) {
    val container = appContainer()
    val context = LocalContext.current
    val vm: AutoSubtitlesViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                AutoSubtitlesViewModel(
                    container.aiServiceProvider,
                    container.projectRepository,
                    container.subtitleRepository,
                    container.videoMetadataReader
                )
            }
        }
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vm.importOwnFile(uri, onOpenProject)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                "Auto Subtitles",
                style = GlowTitleStyle.copy(color = PgPurpleBright, shadow = Shadow(PgPurple, blurRadius = 20f))
            )

            // 1. Paste a link
            GlowCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlowIcon(Icons.Filled.ClosedCaption, size = 44)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("YouTube link", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Reads the video's public details only",
                            style = MaterialTheme.typography.bodySmall,
                            color = PgMuted
                        )
                    }
                }
                OutlinedTextField(
                    value = state.url,
                    onValueChange = vm::onUrl,
                    placeholder = { Text("https://www.youtube.com/watch?v=…") },
                    singleLine = true,
                    isError = state.url.isNotBlank() && !state.urlLooksValid,
                    supportingText = {
                        if (state.url.isNotBlank() && !state.urlLooksValid) {
                            Text("Not a YouTube video link")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                GlowButton(
                    text = if (state.checking) "Checking…" else "Check video",
                    icon = Icons.Filled.Search,
                    enabled = state.urlLooksValid && !state.checking,
                    onClick = vm::check,
                    modifier = Modifier.fillMaxWidth()
                )
                state.error?.let { ErrorNotice(it, Modifier.fillMaxWidth()) }
            }

            // 2. What YouTube says about it
            state.info?.let { info ->
                SectionTitle("Video")
                GlowCard(Modifier.fillMaxWidth(), glow = false) {
                    info.thumbnailUrl?.let { url ->
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                    Text(info.title ?: "(no title)", fontWeight = FontWeight.SemiBold)
                    info.author?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = PgMuted)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusChip(
                            info.durationMs?.let { formatDuration(it) } ?: "duration unknown",
                            if (info.durationMs != null) ChipTone.Ok else ChipTone.Off
                        )
                        StatusChip(
                            when (info.captionsAvailable) {
                                true -> "has captions"
                                false -> "no captions"
                                null -> "captions unknown"
                            },
                            if (info.captionsAvailable == true) ChipTone.Ok else ChipTone.Off
                        )
                    }
                }
            }

            // 3. Statistics the spec asks for
            SectionTitle("Statistics")
            GlowCard(Modifier.fillMaxWidth(), glow = false) {
                StatRow("Video duration", state.stats.durationMs?.let { formatDuration(it) } ?: "—")
                StatRow("Subtitle lines", state.stats.lineCount.toString())
                StatRow("Words", state.stats.wordCount.toString())
                StatRow("Characters", state.stats.characterCount.toString())
                StatRow("Original language", state.stats.originalLanguage ?: "—")
                StatRow("Subtitle language", state.stats.subtitleLanguage)
                StatRow("Status", state.stats.status)
            }

            // 4. The two routes that are actually allowed
            SectionTitle("How to get the subtitles")

            GlowCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlowIcon(Icons.Filled.UploadFile, size = 40)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Use a video file", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Pick a video you recorded or are allowed to use. " +
                                "Speech-to-text writes the subtitles from its audio.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PgMuted
                        )
                    }
                }
                if (state.importing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = PgPurple, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Reading the video…", color = PgMuted)
                    }
                }
                GlowButton(
                    text = "Choose a video file",
                    icon = Icons.Filled.UploadFile,
                    enabled = !state.importing,
                    onClick = { picker.launch(arrayOf("video/*")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            GlowCard(Modifier.fillMaxWidth(), glow = false) {
                Text("Your own YouTube video", fontWeight = FontWeight.SemiBold)
                Text(
                    "If the video is on your own channel, YouTube lets you download its captions " +
                        "after you sign in as that channel. That sign-in is not built yet, so for now " +
                        "download the .srt from YouTube Studio and import it in the subtitle editor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = PgMuted
                )
                StatusChip("Needs Google sign-in - not built yet", ChipTone.Warn)
            }

            BackendNotice(
                "PG Recap does not download other people's videos or captions. That is against " +
                    "YouTube's terms and infringes the rights of whoever made the video.",
                Modifier.fillMaxWidth()
            )

            Spacer(Modifier.size(8.dp))
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = PgMuted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}
