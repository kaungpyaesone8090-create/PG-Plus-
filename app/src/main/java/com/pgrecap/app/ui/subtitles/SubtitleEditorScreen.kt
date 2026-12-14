package com.pgrecap.app.ui.subtitles

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.pgrecap.app.audio.rememberAudioPlayer
import com.pgrecap.app.data.remote.BurmeseVoices
import com.pgrecap.app.data.subtitle.SrtFormat
import com.pgrecap.app.data.subtitle.SubtitleCue
import com.pgrecap.app.data.subtitle.SubtitleFormat
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.AudioPlayerBar
import com.pgrecap.app.ui.components.BackendNotice
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.PgScaffold
import com.pgrecap.app.ui.components.SecondaryButton
import com.pgrecap.app.ui.components.SectionTitle
import com.pgrecap.app.ui.components.VoiceToggle
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgPurpleBright
import com.pgrecap.app.ui.theme.PgSurfaceHigh

@Composable
fun SubtitleEditorScreen(projectId: String, onBack: () -> Unit) {
    val container = appContainer()
    val context = LocalContext.current
    val vm: SubtitleEditorViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                SubtitleEditorViewModel(
                    projectId,
                    container.subtitleRepository,
                    container.aiServiceProvider,
                    context.cacheDir
                )
            }
        }
    )
    val cues by vm.cues.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val player = rememberAudioPlayer()
    val audio by player.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SubtitleCue?>(null) }

    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(vm) {
        vm.audioReady.collect { file -> player.load(file, label = "Dialogue voice-over") }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importSrt(context.contentResolver, uri)
    }
    // CreateDocument fixes its mime type at construction, so each format gets a launcher.
    var exportFormat by remember { mutableStateOf<SubtitleFormat?>(null) }
    var showExportChooser by remember { mutableStateOf(false) }
    val srtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(SubtitleFormat.SRT.mimeType)
    ) { uri -> if (uri != null) vm.exportAs(context.contentResolver, uri, SubtitleFormat.SRT) }
    val vttLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(SubtitleFormat.VTT.mimeType)
    ) { uri -> if (uri != null) vm.exportAs(context.contentResolver, uri, SubtitleFormat.VTT) }
    val txtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(SubtitleFormat.TXT.mimeType)
    ) { uri -> if (uri != null) vm.exportAs(context.contentResolver, uri, SubtitleFormat.TXT) }

    LaunchedEffect(exportFormat) {
        val format = exportFormat ?: return@LaunchedEffect
        val name = format.fileName("subtitles_my")
        when (format) {
            SubtitleFormat.SRT -> srtLauncher.launch(name)
            SubtitleFormat.VTT -> vttLauncher.launch(name)
            SubtitleFormat.TXT -> txtLauncher.launch(name)
        }
        exportFormat = null
    }

    PgScaffold(
        title = "Burmese subtitles",
        onBack = onBack,
        snackbarHostState = snackbar,
        actions = {
            IconButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                Icon(Icons.Filled.FileUpload, contentDescription = "Import .srt")
            }
            IconButton(onClick = { showExportChooser = true }, enabled = cues.isNotEmpty()) {
                Icon(Icons.Filled.FileDownload, contentDescription = "Export subtitles")
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editing = vm.newCueTemplate() },
                containerColor = PgPurple,
                contentColor = Color.White
            ) { Icon(Icons.Filled.Add, contentDescription = "Add line") }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                BackendNotice(
                    "Translation and voice need the AI server. Typing, importing (.srt), editing and " +
                        "picking a voice per line all work without it.",
                    Modifier.fillMaxWidth()
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(
                        text = "AI translate all lines to Burmese",
                        icon = Icons.Filled.Translate,
                        enabled = busy == null && cues.isNotEmpty(),
                        onClick = vm::translateAllToBurmese,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(
                            text = "Alternate voices",
                            icon = Icons.Filled.SwapHoriz,
                            enabled = busy == null && cues.isNotEmpty(),
                            onClick = { vm.alternateAllVoices() },
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryButton(
                            text = "Read aloud",
                            icon = Icons.Filled.RecordVoiceOver,
                            enabled = busy == null && cues.isNotEmpty(),
                            onClick = vm::generateDialogueAudio,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    busy?.let { stage ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = PgPurple, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(stage, color = PgMuted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (progress > 0f) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = PgPurple,
                                trackColor = PgSurfaceHigh
                            )
                        }
                    }
                }
            }

            if (audio.hasAudio) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionTitle("Listen")
                        AudioPlayerBar(
                            state = audio,
                            onTogglePlay = player::togglePlay,
                            onSeek = player::seekTo,
                            onSave = { vm.saveAudio(context) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (cues.isEmpty()) {
                item {
                    Text(
                        "No subtitles yet. Tap + to add a line, or import an .srt file.",
                        color = PgMuted,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            }
            itemsIndexedCues(cues, vm) { cue -> editing = cue }
        }
    }

    if (showExportChooser) {
        AlertDialog(
            onDismissRequest = { showExportChooser = false },
            title = { Text("Export subtitles as") },
            text = {
                Column {
                    SubtitleFormat.entries.forEach { format ->
                        TextButton(
                            onClick = { showExportChooser = false; exportFormat = format },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(format.label, modifier = Modifier.fillMaxWidth()) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExportChooser = false }) { Text("Cancel") }
            }
        )
    }

    editing?.let { cue ->
        CueEditDialog(
            cue = cue,
            onDismiss = { editing = null },
            onSave = { vm.upsert(it); editing = null }
        )
    }
}

/** Keeps the list body readable: one row per cue, with its voice switch. */
private fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexedCues(
    cues: List<SubtitleCue>,
    vm: SubtitleEditorViewModel,
    onEdit: (SubtitleCue) -> Unit
) {
    items(cues, key = { it.id }) { cue ->
        val index = cues.indexOfFirst { it.id == cue.id }
        CueRow(
            cue = cue,
            fallbackVoice = BurmeseVoices.alternating(if (index >= 0) index else 0),
            onEdit = { onEdit(cue) },
            onToggleVoice = { vm.toggleVoice(cue.id) },
            onSplit = { vm.split(cue.id) },
            onMerge = { vm.mergeWithNext(cue.id) },
            onDelete = { vm.delete(cue.id) }
        )
    }
}

@Composable
private fun CueRow(
    cue: SubtitleCue,
    fallbackVoice: String,
    onEdit: () -> Unit,
    onToggleVoice: () -> Unit,
    onSplit: () -> Unit,
    onMerge: () -> Unit,
    onDelete: () -> Unit
) {
    val effectiveVoice = cue.voiceId ?: fallbackVoice
    GlowCard(Modifier.fillMaxWidth(), glow = false, onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${SrtFormat.formatTime(cue.startMs)}  →  ${SrtFormat.formatTime(cue.endMs)}",
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelMedium,
                color = PgPurpleBright,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onSplit, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.CallSplit, contentDescription = "Split", tint = PgMuted)
            }
            IconButton(onClick = onMerge, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.CallMerge, contentDescription = "Merge with next", tint = PgMuted)
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = PgMuted)
            }
        }
        Text(
            cue.text.ifBlank { "(empty)" },
            style = MaterialTheme.typography.bodyLarge,
            color = if (cue.text.isBlank()) PgMuted else MaterialTheme.colorScheme.onSurface
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            VoiceToggle(
                isFemale = BurmeseVoices.isFemale(effectiveVoice),
                onToggle = onToggleVoice,
                modifier = Modifier
            )
            Spacer(Modifier.width(8.dp))
            if (cue.voiceId == null) {
                Text("auto", style = MaterialTheme.typography.labelSmall, color = PgMuted)
            }
            cue.speaker?.let {
                Spacer(Modifier.width(8.dp))
                Text("speaker $it", style = MaterialTheme.typography.labelSmall, color = PgMuted)
            }
        }
    }
}

@Composable
private fun CueEditDialog(cue: SubtitleCue, onDismiss: () -> Unit, onSave: (SubtitleCue) -> Unit) {
    var start by remember { mutableStateOf(SrtFormat.formatTime(cue.startMs)) }
    var end by remember { mutableStateOf(SrtFormat.formatTime(cue.endMs)) }
    var text by remember { mutableStateOf(cue.text) }
    var female by remember { mutableStateOf(BurmeseVoices.isFemale(cue.voiceId)) }
    val startMs = SrtFormat.parseTime(start)
    val endMs = SrtFormat.parseTime(end)
    val error = when {
        startMs == null -> "Start time format: 00:00:01,000"
        endMs == null -> "End time format: 00:00:03,500"
        endMs <= startMs -> "End must be after start"
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit subtitle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = start, onValueChange = { start = it },
                        label = { Text("Start") }, singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = end, onValueChange = { end = it },
                        label = { Text("End") }, singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("Text (မြန်မာ)") },
                    minLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Voice", style = MaterialTheme.typography.labelLarge, color = PgMuted)
                    Spacer(Modifier.width(12.dp))
                    VoiceToggle(isFemale = female, onToggle = { female = !female })
                }
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = error == null,
                onClick = {
                    if (startMs != null && endMs != null) {
                        onSave(
                            cue.copy(
                                startMs = startMs,
                                endMs = endMs,
                                text = text.trim(),
                                voiceId = if (female) BurmeseVoices.FEMALE else BurmeseVoices.MALE
                            )
                        )
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
