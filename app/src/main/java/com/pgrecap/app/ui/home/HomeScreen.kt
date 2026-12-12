package com.pgrecap.app.ui.home

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.pgrecap.app.data.project.VideoProject
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.ErrorNotice
import com.pgrecap.app.ui.components.GlowButton
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.GlowIcon
import com.pgrecap.app.ui.components.SectionTitle
import com.pgrecap.app.ui.theme.GlowTitleStyle
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgPurpleBright
import com.pgrecap.app.util.formatBytes
import com.pgrecap.app.util.formatDuration

@Composable
fun HomeScreen(onOpenProject: (String) -> Unit) {
    val container = appContainer()
    val vm: HomeViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    container.projectRepository,
                    container.subtitleRepository,
                    container.styleRepository,
                    container.videoMetadataReader
                )
            }
        }
    )
    val projects by vm.projects.collectAsStateWithLifecycle()
    val importState by vm.importState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<VideoProject?>(null) }
    var pendingRename by remember { mutableStateOf<VideoProject?>(null) }

    // OpenDocument gives a URI we can keep access to across restarts,
    // so the 2-hour video never needs to be copied into the app.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vm.importVideo(uri, onOpenProject)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(Modifier.padding(bottom = 8.dp)) {
                Text(
                    "PG Recap",
                    style = GlowTitleStyle.copy(
                        color = PgPurpleBright,
                        shadow = Shadow(color = PgPurple, blurRadius = 24f)
                    )
                )
                Text(
                    "Video recap studio · English → မြန်မာ",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PgMuted
                )
            }
        }

        item {
            GlowCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlowIcon(Icons.Filled.VideoLibrary, size = 52)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Import a video", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Pick a video from your phone · up to 2 hours",
                            style = MaterialTheme.typography.bodySmall,
                            color = PgMuted
                        )
                    }
                }
                when (val state = importState) {
                    ImportState.Reading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = PgPurple, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Reading video…", color = PgMuted)
                    }
                    is ImportState.Error -> {
                        ErrorNotice(state.message, Modifier.fillMaxWidth())
                        TextButton(onClick = vm::dismissError) { Text("Dismiss") }
                    }
                    ImportState.Idle -> Unit
                }
                GlowButton(
                    text = "Choose video",
                    icon = Icons.Filled.VideoLibrary,
                    enabled = importState != ImportState.Reading,
                    onClick = { picker.launch(arrayOf("video/*")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item { SectionTitle("Your projects", Modifier.padding(top = 8.dp)) }

        if (projects.isEmpty()) {
            item {
                Text(
                    "No projects yet. Import a video to start.",
                    color = PgMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            items(projects, key = { it.id }) { project ->
                ProjectRow(
                    project = project,
                    onClick = { onOpenProject(project.id) },
                    onRename = { pendingRename = project },
                    onDelete = { pendingDelete = project }
                )
            }
        }
    }

    pendingRename?.let { project ->
        var newTitle by remember(project.id) { mutableStateOf(project.title) }
        AlertDialog(
            onDismissRequest = { pendingRename = null },
            title = { Text("Rename project") },
            text = {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Project name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newTitle.isNotBlank(),
                    onClick = { vm.rename(project, newTitle); pendingRename = null }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { pendingRename = null }) { Text("Cancel") } }
        )
    }

    pendingDelete?.let { project ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete project?") },
            text = { Text("\"${project.title}\" and its subtitles will be removed from PG Recap. The original video on your phone is not deleted.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(project); pendingDelete = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ProjectRow(
    project: VideoProject,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    GlowCard(modifier = Modifier.fillMaxWidth(), glow = false, onClick = onClick) {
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
                    "${formatDuration(project.durationMs)} · ${formatBytes(project.sizeBytes)}" +
                        if (project.width > 0) " · ${project.width}×${project.height}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = PgMuted
                )
            }
            IconButton(onClick = onRename) {
                Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = "Rename", tint = PgMuted)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = PgMuted)
            }
        }
    }
}
