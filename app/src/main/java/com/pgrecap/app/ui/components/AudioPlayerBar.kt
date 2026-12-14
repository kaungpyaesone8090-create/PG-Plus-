package com.pgrecap.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pgrecap.app.audio.AudioState
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgPurpleBright
import com.pgrecap.app.ui.theme.PgPurpleDeep
import com.pgrecap.app.ui.theme.PgSurface
import com.pgrecap.app.ui.theme.PgSurfaceHigh
import com.pgrecap.app.util.formatDuration

/**
 * Play / pause, a seek bar and a save button for a generated voice-over.
 */
@Composable
fun AudioPlayerBar(
    state: AudioState,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onSave: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .shadow(12.dp, shape, ambientColor = PgPurple, spotColor = PgPurple)
            .clip(shape)
            .background(PgSurface)
            .border(1.dp, PgPurple.copy(alpha = 0.5f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (state.buffering) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = PgPurpleBright, strokeWidth = 2.dp)
                } else {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .shadow(10.dp, CircleShape, ambientColor = PgPurple, spotColor = PgPurple)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(PgPurpleDeep, PgPurple))),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(onClick = onTogglePlay, modifier = Modifier.size(46.dp)) {
                            Icon(
                                if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (state.playing) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    state.source ?: "No audio yet",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1
                )
                Text(
                    "${formatDuration(state.positionMs)} / ${formatDuration(state.durationMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = PgMuted
                )
            }
            if (onSave != null) {
                IconButton(onClick = onSave) {
                    Icon(Icons.Filled.Download, contentDescription = "Save audio", tint = PgPurpleBright)
                }
            }
        }
        Slider(
            value = state.progress,
            onValueChange = onSeek,
            enabled = state.durationMs > 0,
            colors = SliderDefaults.colors(
                thumbColor = PgPurpleBright,
                activeTrackColor = PgPurple,
                inactiveTrackColor = PgSurfaceHigh
            )
        )
        state.error?.let { ErrorNotice(it, Modifier.fillMaxWidth()) }
    }
}

/** A small male / female switch used on each subtitle line. */
@Composable
fun VoiceToggle(
    isFemale: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = if (isFemale) "မိန်းမသံ" else "ယောက်ျားသံ"
) {
    val tint = if (isFemale) PgPurpleBright else PgPurple
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(tint)
        )
        Spacer(Modifier.width(7.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}
