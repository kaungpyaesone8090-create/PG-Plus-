package com.pgrecap.app.ui.project

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pgrecap.app.data.project.ProjectRepository
import com.pgrecap.app.data.project.VideoProject
import com.pgrecap.app.data.remote.AiResult
import com.pgrecap.app.data.remote.AiServiceProvider
import com.pgrecap.app.data.remote.BurmeseVoices
import com.pgrecap.app.data.remote.TranscribeRequest
import com.pgrecap.app.data.remote.awaitJob
import com.pgrecap.app.data.settings.SettingsRepository
import com.pgrecap.app.data.subtitle.SrtFormat
import com.pgrecap.app.data.subtitle.SubtitleRepository
import com.pgrecap.app.work.UploadScheduler
import com.pgrecap.app.work.UploadUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ProjectViewModel(
    private val projectId: String,
    projectRepository: ProjectRepository,
    settingsRepository: SettingsRepository,
    private val uploadScheduler: UploadScheduler,
    private val aiServiceProvider: AiServiceProvider,
    private val subtitleRepository: SubtitleRepository,
    private val cacheDir: File
) : ViewModel() {

    val project: StateFlow<VideoProject?> = projectRepository.observe(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val serverConfigured: StateFlow<Boolean> = settingsRepository.settings
        .map { it.isConfigured }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val upload: StateFlow<UploadUiState> = uploadScheduler.observe(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UploadUiState.Idle)

    private val _subtitleStage = MutableStateFlow<String?>(null)
    val subtitleStage: StateFlow<String?> = _subtitleStage.asStateFlow()

    private val _subtitleProgress = MutableStateFlow(0f)
    val subtitleProgress: StateFlow<Float> = _subtitleProgress.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch { projectRepository.load() }
    }

    /**
     * Asks the server to read the uploaded video's own audio, turn it into timed
     * lines, translate them to Burmese, then stores them for the subtitle editor.
     */
    fun generateSubtitles(uploadId: String) {
        if (_subtitleStage.value != null) return
        viewModelScope.launch {
            _subtitleStage.value = "Asking the server to listen to the audio…"
            _subtitleProgress.value = 0f
            val service = aiServiceProvider.current()
            val started = service.transcribe(
                TranscribeRequest(uploadId = uploadId, sourceLang = "en", translateTo = "my")
            )
            if (started is AiResult.Failure) {
                _subtitleStage.value = null
                _messages.emit(started.message)
                return@launch
            }
            val job = (started as AiResult.Success).data

            _subtitleStage.value = "Writing the subtitles…"
            val finished = service.awaitJob(job.jobId) { p -> _subtitleProgress.value = p }
            if (finished is AiResult.Failure) {
                _subtitleStage.value = null
                _messages.emit(finished.message)
                return@launch
            }
            val url = (finished as AiResult.Success).data.resultUrl
            if (url.isNullOrBlank()) {
                _subtitleStage.value = null
                _messages.emit("The server finished but sent no subtitle file.")
                return@launch
            }

            _subtitleStage.value = "Downloading the subtitles…"
            val target = File(cacheDir, "subs_${job.jobId}.srt")
            when (val downloaded = service.download(url, target)) {
                is AiResult.Failure -> {
                    _subtitleStage.value = null
                    _messages.emit(downloaded.message)
                }
                is AiResult.Success -> {
                    val cues = withContext(Dispatchers.IO) {
                        SrtFormat.parse(downloaded.data.readText(Charsets.UTF_8))
                    }
                    if (cues.isEmpty()) {
                        _subtitleStage.value = null
                        _messages.emit("The subtitle file the server sent was empty.")
                        return@launch
                    }
                    // Give the lines alternating voices so they read back as two speakers.
                    subtitleRepository.save(
                        projectId,
                        cues.mapIndexed { index, cue ->
                            cue.copy(voiceId = BurmeseVoices.alternating(index))
                        }
                    )
                    _subtitleStage.value = null
                    _subtitleProgress.value = 1f
                    _messages.emit("${cues.size} subtitle lines are ready in the subtitle editor.")
                }
            }
        }
    }

    fun startUpload() {
        project.value?.let(uploadScheduler::enqueue)
    }

    fun cancelUpload() = uploadScheduler.cancel(projectId)
}
