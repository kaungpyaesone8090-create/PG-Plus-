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
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.pgrecap.app.data.subtitle.SrtFormat
import com.pgrecap.app.data.subtitle.SubtitleCue
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.BackendNotice
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.PgScaffold
import com.pgrecap.app.ui.components.SecondaryButton
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgPurpleBright

@Composable
fun SubtitleEditorScreen(projectId: String, onBack: () -> Unit) {
    val container = appContainer()
    val vm: SubtitleEditorViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                SubtitleEditorViewModel(projectId, container.subtitleRepository, container.aiServiceProvider)
            }
        }
    )
    val cues by vm.cues.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    var editing by remember { mutableStateOf<SubtitleCue?>(null) }

    LaunchedEffect(vm) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importSrt(context.contentResolver, uri)
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-subrip")
    ) { uri ->
        if (uri != null) vm.exportSrt(context.contentResolver, uri)
    }

    PgScaffold(
        title = "Burmese subtitles",
        onBack = onBack,
        snackbarHostState = snackbar,
        actions = {
            IconButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                Icon(Icons.Filled.FileUpload, contentDescription = "Import .srt")
            }
            IconButton(onClick = { exportLauncher.launch("subtitles_my.srt") }, enabled = cues.isNotEmpty()) {
                Icon(Icons.Filled.FileDownload, contentDescription = "Export .srt")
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
                    "Automatic transcription needs the AI server. You can type, import (.srt) and edit Burmese subtitles now.",
                    Modifier.fillMaxWidth()
                )
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SecondaryButton(
                        text = "AI translate all lines to Burmese",
                        icon = Icons.Filled.Translate,
                        enabled = busy == null && cues.isNotEmpty(),
                        onClick = vm::translateAllToBurmese,
                        modifier = Modifier.weight(1f)
                    )
                }
                busy?.let {
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = PgPurple, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(it, color = PgMuted)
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
            items(cues, key = { it.id }) { cue ->
                CueRow(
                    cue = cue,
                    onEdit = { editing = cue },
                    onSplit = { vm.split(cue.id) },
                    onDelete = { vm.delete(cue.id) }
                )
            }
        }
    }

    editing?.let { cue ->
        CueEditDialog(
            cue = cue,
            onDismiss = { editing = null },
            onSave = { vm.upsert(it); editing = null }
        )
    }
}

@Composable
private fun CueRow(cue: SubtitleCue, onEdit: () -> Unit, onSplit: () -> Unit, onDelete: () -> Unit) {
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
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = PgMuted)
            }
        }
        Text(
            cue.text.ifBlank { "(empty)" },
            style = MaterialTheme.typography.bodyLarge,
            color = if (cue.text.isBlank()) PgMuted else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CueEditDialog(cue: SubtitleCue, onDismiss: () -> Unit, onSave: (SubtitleCue) -> Unit) {
    var start by remember { mutableStateOf(SrtFormat.formatTime(cue.startMs)) }
    var end by remember { mutableStateOf(SrtFormat.formatTime(cue.endMs)) }
    var text by remember { mutableStateOf(cue.text) }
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
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = error == null,
                onClick = {
                    if (startMs != null && endMs != null) {
                        onSave(cue.copy(startMs = startMs, endMs = endMs, text = text.trim()))
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
