package com.pgrecap.app.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pgrecap.app.data.settings.ServerSettings
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.BackendNotice
import com.pgrecap.app.ui.components.ChipTone
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.GlowIcon
import com.pgrecap.app.ui.components.StatusChip
import com.pgrecap.app.ui.theme.GlowTitleStyle
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgPurpleBright

private enum class ToolKind { Offline, NeedsServer }

private data class AiTool(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val kind: ToolKind,
    val onClick: (() -> Unit)?
)

@Composable
fun AiToolsScreen(
    onOpenTranslate: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val container = appContainer()
    val settings by container.settingsRepository.settings
        .collectAsStateWithLifecycle(initialValue = ServerSettings())

    val tools = listOf(
        AiTool("Subtitle editor", "Edit Burmese subtitles, import/export .srt — works offline",
            Icons.Filled.Subtitles, ToolKind.Offline, onOpenProjects),
        AiTool("EN → မြန်မာ translation", "AI translation of text and subtitle lines",
            Icons.Filled.Translate, ToolKind.NeedsServer, onOpenTranslate),
        AiTool("Burmese AI voice", "Text-to-speech with voice, speed and pitch options",
            Icons.Filled.RecordVoiceOver, ToolKind.NeedsServer, onOpenVoice),
        AiTool("Auto transcription", "Turn English speech into timed subtitles (upload a video from its project page)",
            Icons.Filled.ClosedCaption, ToolKind.NeedsServer, onOpenProjects),
        AiTool("Recap script", "Summarise a long video into a recap narration script — planned",
            Icons.Filled.Summarize, ToolKind.NeedsServer, null),
        AiTool("Dub & mix", "Replace or mix the original audio with the Burmese voice — planned",
            Icons.Filled.GraphicEq, ToolKind.NeedsServer, null)
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlowIcon(Icons.Filled.AutoAwesome)
                Spacer(Modifier.width(12.dp))
                Text(
                    "AI Tools",
                    style = GlowTitleStyle.copy(color = PgPurpleBright, shadow = Shadow(PgPurple, blurRadius = 20f))
                )
            }
        }
        if (!settings.isConfigured) {
            item {
                GlowCard(Modifier.fillMaxWidth(), glow = false, onClick = onOpenSettings) {
                    BackendNotice(
                        "AI features need your AI server. Tap here to add its URL in Settings.",
                        Modifier.fillMaxWidth()
                    )
                }
            }
        }
        items(tools) { tool ->
            ToolCard(tool, serverConfigured = settings.isConfigured)
        }
    }
}

@Composable
private fun ToolCard(tool: AiTool, serverConfigured: Boolean) {
    GlowCard(Modifier.fillMaxWidth(), glow = tool.onClick != null, onClick = tool.onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlowIcon(tool.icon, size = 44)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(tool.title, fontWeight = FontWeight.SemiBold)
                Text(tool.subtitle, style = MaterialTheme.typography.bodySmall, color = PgMuted)
            }
        }
        val (label, tone) = when {
            tool.kind == ToolKind.Offline -> "Ready" to ChipTone.Ok
            tool.onClick == null -> "Coming soon" to ChipTone.Off
            serverConfigured -> "Server set" to ChipTone.Ok
            else -> "Needs AI server" to ChipTone.Warn
        }
        Row(Modifier.padding(start = 58.dp)) { StatusChip(label, tone) }
    }
}
