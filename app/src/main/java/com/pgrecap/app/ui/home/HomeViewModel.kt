package com.pgrecap.app.ui.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pgrecap.app.data.project.ProjectRepository
import com.pgrecap.app.data.project.VideoProject
import com.pgrecap.app.data.style.StyleRepository
import com.pgrecap.app.data.subtitle.SubtitleRepository
import com.pgrecap.app.data.video.VideoMetadataReader
import com.pgrecap.app.util.MAX_VIDEO_DURATION_MS
import com.pgrecap.app.util.formatDuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface ImportState {
    data object Idle : ImportState
    data object Reading : ImportState
    data class Error(val message: String) : ImportState
}

class HomeViewModel(
    private val projectRepository: ProjectRepository,
    private val subtitleRepository: SubtitleRepository,
    private val styleRepository: StyleRepository,
    private val metadataReader: VideoMetadataReader
) : ViewModel() {

    val projects: StateFlow<List<VideoProject>> = projectRepository.projects

    private val _importState = MutableStateFlow<ImportState>(ImportState.Idle)
    val importState: StateFlow<ImportState> = _importState.asStateFlow()

    init {
        viewModelScope.launch { projectRepository.load() }
    }

    fun importVideo(uri: Uri, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            _importState.value = ImportState.Reading
            try {
                val info = metadataReader.read(uri)
                if (info.durationMs > MAX_VIDEO_DURATION_MS) {
                    _importState.value = ImportState.Error(
                        "This video is ${formatDuration(info.durationMs)} long. PG Recap supports videos up to 2 hours."
                    )
                    return@launch
                }
                val project = VideoProject(
                    id = UUID.randomUUID().toString(),
                    title = info.displayName,
                    videoUri = uri.toString(),
                    durationMs = info.durationMs,
                    sizeBytes = info.sizeBytes,
                    width = info.width,
                    height = info.height,
                    createdAt = System.currentTimeMillis()
                )
                projectRepository.add(project)
                _importState.value = ImportState.Idle
                onCreated(project.id)
            } catch (e: Exception) {
                _importState.value = ImportState.Error(
                    "Could not read this video (${e.message ?: e.javaClass.simpleName}). Try another file."
                )
            }
        }
    }

    fun dismissError() {
        _importState.value = ImportState.Idle
    }

    fun rename(project: VideoProject, title: String) {
        viewModelScope.launch { projectRepository.rename(project.id, title) }
    }

    fun delete(project: VideoProject) {
        viewModelScope.launch {
            projectRepository.delete(project.id)
            subtitleRepository.delete(project.id)
            styleRepository.delete(project.id)
        }
    }
}
