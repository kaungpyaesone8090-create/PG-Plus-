package com.pgrecap.app.ui.project

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pgrecap.app.data.project.ProjectRepository
import com.pgrecap.app.data.project.VideoProject
import com.pgrecap.app.data.settings.SettingsRepository
import com.pgrecap.app.work.UploadScheduler
import com.pgrecap.app.work.UploadUiState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProjectViewModel(
    private val projectId: String,
    projectRepository: ProjectRepository,
    settingsRepository: SettingsRepository,
    private val uploadScheduler: UploadScheduler
) : ViewModel() {

    val project: StateFlow<VideoProject?> = projectRepository.observe(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val serverConfigured: StateFlow<Boolean> = settingsRepository.settings
        .map { it.isConfigured }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val upload: StateFlow<UploadUiState> = uploadScheduler.observe(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UploadUiState.Idle)

    init {
        viewModelScope.launch { projectRepository.load() }
    }

    fun startUpload() {
        project.value?.let(uploadScheduler::enqueue)
    }

    fun cancelUpload() = uploadScheduler.cancel(projectId)
}
