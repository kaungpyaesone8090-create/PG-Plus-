package com.pgrecap.app.ui.autosubs

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pgrecap.app.data.project.ProjectRepository
import com.pgrecap.app.data.project.VideoProject
import com.pgrecap.app.data.remote.AiResult
import com.pgrecap.app.data.remote.AiServiceProvider
import com.pgrecap.app.data.remote.YouTubeInfo
import com.pgrecap.app.data.subtitle.SubtitleRepository
import com.pgrecap.app.data.video.VideoMetadataReader
import com.pgrecap.app.data.youtube.YouTubeUrl
import com.pgrecap.app.util.MAX_VIDEO_DURATION_MS
import com.pgrecap.app.util.formatDuration
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/** The numbers the spec asks the Auto Subtitles screen to display. */
data class SubtitleStats(
    val durationMs: Long? = null,
    val lineCount: Int = 0,
    val wordCount: Int = 0,
    val characterCount: Int = 0,
    val originalLanguage: String? = null,
    val subtitleLanguage: String = "မြန်မာ (my)",
    val status: String = "Waiting for a video"
)

data class AutoSubtitlesUiState(
    val url: String = "",
    val urlLooksValid: Boolean = false,
    val checking: Boolean = false,
    val info: YouTubeInfo? = null,
    val error: String? = null,
    val importing: Boolean = false,
    val stats: SubtitleStats = SubtitleStats()
)

class AutoSubtitlesViewModel(
    private val aiServiceProvider: AiServiceProvider,
    private val projectRepository: ProjectRepository,
    private val subtitleRepository: SubtitleRepository,
    private val metadataReader: VideoMetadataReader
) : ViewModel() {

    private val _state = MutableStateFlow(AutoSubtitlesUiState())
    val state: StateFlow<AutoSubtitlesUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun onUrl(value: String) = _state.update {
        it.copy(url = value, urlLooksValid = YouTubeUrl.isValid(value), error = null)
    }

    /** Reads only what YouTube publishes: title, channel, thumbnail, duration, caption flag. */
    fun check() {
        val current = _state.value
        if (current.checking) return
        val id = YouTubeUrl.videoId(current.url)
        if (id == null) {
            _state.update { it.copy(error = "That does not look like a YouTube video link.") }
            return
        }
        _state.update {
            it.copy(checking = true, error = null, info = null,
                stats = it.stats.copy(status = "Reading the video's details…"))
        }
        viewModelScope.launch {
            when (val result = aiServiceProvider.current().youtubeInfo(YouTubeUrl.watchUrl(id))) {
                is AiResult.Success -> {
                    val info = result.data
                    _state.update {
                        it.copy(
                            checking = false,
                            info = info,
                            stats = it.stats.copy(
                                durationMs = info.durationMs,
                                originalLanguage = info.language,
                                status = "Details loaded. No subtitles yet."
                            )
                        )
                    }
                    info.note?.let { note -> _messages.emit(note) }
                }
                is AiResult.Failure -> _state.update {
                    it.copy(
                        checking = false,
                        error = result.message,
                        stats = it.stats.copy(status = "Could not read the video")
                    )
                }
            }
        }
    }

    /**
     * Imports a video file the user is allowed to use, so speech-to-text can
     * write the subtitles. The file is referenced, never copied.
     */
    fun importOwnFile(uri: Uri, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(importing = true, error = null) }
            try {
                val media = metadataReader.read(uri)
                if (media.durationMs > MAX_VIDEO_DURATION_MS) {
                    _state.update {
                        it.copy(
                            importing = false,
                            error = "This video is ${formatDuration(media.durationMs)} long. " +
                                "PG Recap supports videos up to 2 hours."
                        )
                    }
                    return@launch
                }
                val info = _state.value.info
                val project = VideoProject(
                    id = UUID.randomUUID().toString(),
                    title = info?.title?.takeIf { it.isNotBlank() } ?: media.displayName,
                    videoUri = uri.toString(),
                    durationMs = media.durationMs,
                    sizeBytes = media.sizeBytes,
                    width = media.width,
                    height = media.height,
                    createdAt = System.currentTimeMillis()
                )
                projectRepository.add(project)
                _state.update {
                    it.copy(importing = false, stats = it.stats.copy(
                        durationMs = media.durationMs,
                        status = "Project created. Upload it, then make subtitles from the audio."
                    ))
                }
                onCreated(project.id)
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        importing = false,
                        error = "Could not read this video (${e.message ?: e.javaClass.simpleName})."
                    )
                }
            }
        }
    }

    /** Recomputes the line / word / character counts from a project's stored subtitles. */
    fun refreshStatsFor(projectId: String) {
        viewModelScope.launch {
            val cues = subtitleRepository.load(projectId)
            if (cues.isEmpty()) return@launch
            _state.update {
                it.copy(stats = it.stats.copy(
                    lineCount = cues.size,
                    wordCount = cues.sumOf { c -> c.text.split(Regex("\\s+")).count { w -> w.isNotBlank() } },
                    characterCount = cues.sumOf { c -> c.text.length },
                    status = "${cues.size} subtitle lines ready"
                ))
            }
        }
    }

    fun clear() = _state.update { AutoSubtitlesUiState() }
}
