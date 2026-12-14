package com.pgrecap.app.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.ChipTone
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.GlowIcon
import com.pgrecap.app.ui.components.SectionTitle
import com.pgrecap.app.ui.components.StatusChip
import com.pgrecap.app.ui.theme.GlowTitleStyle
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgPurpleBright
import com.pgrecap.app.util.formatDuration

private data class EditorFeature(
    val title: String,
    val detail: String,
    val icon: ImageVector,
    val ready: Boolean
)

/**
 * The Video Editor section. Picking a project opens what is built today
 * (subtitles, translation, voice). The frame, logo, title and export tools are
 * listed with their real state so nothing here looks finished before it is.
 */
@Composable
fun VideoEditorScreen(onOpenProject: (String) -> Unit) {
    val container = appContainer()
    val projects by container.projectRepository.projects.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { container.projectRepository.load() }

    val features = listOf(
        EditorFeature("Subtitle editor", "Edit lines and timing, pick a voice per line, import and export .srt",
            Icons.Filled.Subtitles, ready = true),
        EditorFeature("Aspect ratio", "16:9, 9:16, 1:1 and custom sizes",
            Icons.Filled.AspectRatio, ready = false),
        EditorFeature("Frame editor", "Zoom, move, crop, fit and fill, background colour and blur",
            Icons.Filled.Crop, ready = false),
        EditorFeature("Logo and watermark", "Your own logo, placed, resized and faded where you want it",
            Icons.Filled.BrandingWatermark, ready = false),
        EditorFeature("Title editor", "Opening and ending titles with Myanmar Unicode fonts",
            Icons.Filled.TextFields, ready = false),
        EditorFeature("Export", "MP4 with burned-in subtitles, your logo and the AI narration mixed in",
            Icons.Filled.Upload, ready = false)
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "Video Editor",
                style = GlowTitleStyle.copy(color = PgPurpleBright, shadow = Shadow(PgPurple, blurRadius = 20f))
            )
        }

        item { SectionTitle("Choose a project to edit") }
        if (projects.isEmpty()) {
            item {
                Text(
                    "No projects yet. Import a video from Home or Auto Subtitles first.",
                    color = PgMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            items(projects, key = { it.id }) { project ->
                GlowCard(Modifier.fillMaxWidth(), glow = false, onClick = { onOpenProject(project.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Movie, contentDescription = null, tint = PgPurpleBright)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                project.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                formatDuration(project.durationMs),
                                style = MaterialTheme.typography.bodySmall,
                                color = PgMuted
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForwardIos,
                            contentDescription = null,
                            tint = PgMuted
                        )
                    }
                }
            }
        }

        item { SectionTitle("Editing tools") }
        items(features) { feature ->
            GlowCard(Modifier.fillMaxWidth(), glow = feature.ready) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlowIcon(feature.icon, size = 40)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(feature.title, fontWeight = FontWeight.SemiBold)
                        Text(
                            feature.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = PgMuted
                        )
                    }
                }
                StatusChip(
                    if (feature.ready) "Ready" else "Not built yet",
                    if (feature.ready) ChipTone.Ok else ChipTone.Off
                )
            }
        }
    }
}
