package com.pgrecap.app.ui.style

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.pgrecap.app.data.style.AspectPreset
import com.pgrecap.app.data.style.FillMode
import com.pgrecap.app.data.style.SubtitleFontFamily
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.PgScaffold
import com.pgrecap.app.ui.components.SecondaryButton
import com.pgrecap.app.ui.components.SectionTitle
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgPurpleBright
import com.pgrecap.app.ui.theme.PgSurfaceHigh
import java.util.Locale

private val FRAME_COLORS = listOf(
    0xFF000000L, 0xFF0B0B12L, 0xFFFFFFFFL, 0xFF7C3AEDL,
    0xFFA855F7L, 0xFF1E3A8AL, 0xFF065F46L, 0xFF7F1D1DL
)
private val TEXT_COLORS = listOf(
    0xFFFFFFFFL, 0xFFFBBF24L, 0xFF4ADE80L, 0xFFC084FCL, 0xFF000000L, 0xFFFF6B8AL
)
private val BOX_COLORS = listOf(
    0x00000000L, 0x66000000L, 0x99000000L, 0xCC000000L, 0xFF000000L, 0x99A855F7L
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StyleEditorScreen(projectId: String, onBack: () -> Unit) {
    val container = appContainer()
    val context = LocalContext.current
    val vm: StyleEditorViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                StyleEditorViewModel(
                    projectId,
                    container.projectRepository,
                    container.styleRepository,
                    container.subtitleRepository
                )
            }
        }
    )
    val style by vm.style.collectAsStateWithLifecycle()
    val project by vm.project.collectAsStateWithLifecycle()
    val sampleText by vm.sampleText.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var tab by remember { mutableIntStateOf(0) }
    var backdrop by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val player = remember(project?.videoUri) {
        project?.videoUri?.let { uri ->
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(uri))
                prepare()
                repeatMode = Player.REPEAT_MODE_ALL
                volume = 0f          // the preview is about the picture
                playWhenReady = true
            }
        }
    }
    DisposableEffect(player) {
        onDispose { player?.release() }
    }
    LaunchedEffect(project?.videoUri, style.frame.blurredBackground) {
        val uri = project?.videoUri
        if (style.frame.blurredBackground && uri != null && backdrop == null) {
            backdrop = container.videoMetadataReader.smallFrame(Uri.parse(uri))
        }
    }
    DisposableEffect(Unit) { onDispose { vm.saveNow() } }

    val videoAspect = project?.let {
        if (it.width > 0 && it.height > 0) it.width.toFloat() / it.height else 16f / 9f
    } ?: (16f / 9f)

    PgScaffold(title = "Frame and subtitle style", onBack = onBack, snackbarHostState = snackbar) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StylePreview(
                style = style,
                player = player,
                videoAspect = videoAspect,
                sampleText = sampleText,
                backdrop = backdrop,
                onPan = { dx, dy -> vm.nudge(dx, dy) },
                onZoom = { factor -> vm.setZoom(style.frame.zoom * factor) }
            )
            Text(
                "Drag to move the video, pinch to zoom. Changes save by themselves.",
                style = MaterialTheme.typography.bodySmall,
                color = PgMuted
            )

            TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Frame") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Subtitles") })
            }

            if (tab == 0) FrameControls(vm, style.frame) else SubtitleControls(vm, style.subtitle)
            Spacer(Modifier.size(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FrameControls(vm: StyleEditorViewModel, frame: com.pgrecap.app.data.style.FrameStyle) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Aspect ratio")
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AspectPreset.entries.forEach { preset ->
                FilterChip(
                    selected = frame.preset == preset,
                    onClick = { vm.setPreset(preset) },
                    label = { Text(preset.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PgPurple.copy(alpha = 0.25f)
                    )
                )
            }
        }
        Text(
            "${frame.preset.note} - exports at ${frame.outputWidth} x ${frame.outputHeight}",
            style = MaterialTheme.typography.bodySmall,
            color = PgMuted
        )

        if (frame.preset == AspectPreset.CUSTOM) {
            var w by remember { mutableStateOf(frame.customWidth.toString()) }
            var h by remember { mutableStateOf(frame.customHeight.toString()) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = w,
                    onValueChange = {
                        w = it.filter(Char::isDigit).take(4)
                        vm.setCustomSize(w.toIntOrNull() ?: frame.customWidth, h.toIntOrNull() ?: frame.customHeight)
                    },
                    label = { Text("Width") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = h,
                    onValueChange = {
                        h = it.filter(Char::isDigit).take(4)
                        vm.setCustomSize(w.toIntOrNull() ?: frame.customWidth, h.toIntOrNull() ?: frame.customHeight)
                    },
                    label = { Text("Height") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        SectionTitle("Fit or fill")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FillMode.entries.forEach { mode ->
                FilterChip(
                    selected = frame.fillMode == mode,
                    onClick = { vm.setFillMode(mode) },
                    label = { Text(if (mode == FillMode.FIT) "Fit (show all)" else "Fill (crop)") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PgPurple.copy(alpha = 0.25f)
                    )
                )
            }
        }

        LabelledSlider(
            "Zoom", String.format(Locale.US, "%.2fx", frame.zoom),
            frame.zoom, 0.5f..3f, vm::setZoom
        )
        LabelledSlider(
            "Move left and right", String.format(Locale.US, "%+.0f%%", frame.offsetX * 100),
            frame.offsetX, -1f..1f, { vm.setOffset(it, frame.offsetY) }
        )
        LabelledSlider(
            "Move up and down", String.format(Locale.US, "%+.0f%%", frame.offsetY * 100),
            frame.offsetY, -1f..1f, { vm.setOffset(frame.offsetX, it) }
        )

        SectionTitle("Background")
        ColorRow(FRAME_COLORS, frame.backgroundColor, vm::setBackgroundColor)
        SwitchRow(
            "Blurred background",
            "Fills the empty area with a blurred still from the video",
            frame.blurredBackground, vm::setBlurredBackground
        )

        SecondaryButton(
            "Reset frame", onClick = vm::resetFrame,
            icon = Icons.Filled.Restore, modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubtitleControls(vm: StyleEditorViewModel, sub: com.pgrecap.app.data.style.SubtitleStyle) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabelledSlider(
            "Font size", "${sub.fontSizeSp.toInt()} sp",
            sub.fontSizeSp, 10f..48f, vm::setFontSize
        )

        SectionTitle("Font")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtitleFontFamily.entries.forEach { family ->
                FilterChip(
                    selected = sub.fontFamily == family,
                    onClick = { vm.setFontFamily(family) },
                    label = {
                        Text(family.name.lowercase().replaceFirstChar { it.uppercase() })
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PgPurple.copy(alpha = 0.25f)
                    )
                )
            }
        }
        SwitchRow("Bold", "Thicker letters, easier to read on video", sub.bold, vm::setBold)

        SectionTitle("Text colour")
        ColorRow(TEXT_COLORS, sub.textColor, vm::setTextColor)

        SectionTitle("Box behind the text")
        ColorRow(BOX_COLORS, sub.backgroundColor, vm::setSubtitleBackground)
        Text(
            "The first swatch is fully transparent - no box.",
            style = MaterialTheme.typography.bodySmall, color = PgMuted
        )

        SectionTitle("Outline")
        ColorRow(listOf(0xFF000000L, 0xFFFFFFFFL, 0xFF7C3AEDL), sub.outlineColor, vm::setOutlineColor)
        LabelledSlider(
            "Outline width", String.format(Locale.US, "%.1f", sub.outlineWidth),
            sub.outlineWidth, 0f..8f, vm::setOutlineWidth
        )
        SwitchRow("Shadow", "A soft drop shadow behind the letters", sub.shadow, vm::setShadow)

        LabelledSlider(
            "Distance from the bottom", "${sub.bottomMarginPercent.toInt()}%",
            sub.bottomMarginPercent, 0f..45f, vm::setBottomMargin
        )
        LabelledSlider(
            "Side margins", "${sub.sideMarginPercent.toInt()}%",
            sub.sideMarginPercent, 0f..25f, vm::setSideMargin
        )

        SecondaryButton(
            "Reset subtitle style", onClick = vm::resetSubtitleStyle,
            icon = Icons.Filled.Restore, modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun LabelledSlider(
    label: String,
    value: String,
    current: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge, color = PgPurpleBright)
        }
        Slider(
            value = current, onValueChange = onChange, valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = PgPurple, activeTrackColor = PgPurple, inactiveTrackColor = PgSurfaceHigh
            )
        )
    }
}

@Composable
private fun ColorRow(colors: List<Long>, selected: Long, onPick: (Long) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        colors.forEach { argb ->
            val isSelected = argb == selected
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(argb.toComposeColor())
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) PgPurpleBright else Color.White.copy(alpha = 0.25f),
                        shape = CircleShape
                    )
                    .clickable { onPick(argb) }
            )
        }
    }
}

@Composable
private fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    GlowCard(Modifier.fillMaxWidth(), glow = false) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = PgMuted)
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked, onCheckedChange = onChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White, checkedTrackColor = PgPurple
                )
            )
        }
    }
}
