package com.pgrecap.app.ui.style

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pgrecap.app.data.project.ProjectRepository
import com.pgrecap.app.data.project.VideoProject
import com.pgrecap.app.data.style.AspectPreset
import com.pgrecap.app.data.style.FillMode
import com.pgrecap.app.data.style.FrameStyle
import com.pgrecap.app.data.style.ProjectStyle
import com.pgrecap.app.data.style.StyleRepository
import com.pgrecap.app.data.style.SubtitleFontFamily
import com.pgrecap.app.data.style.SubtitleStyle
import com.pgrecap.app.data.subtitle.SubtitleRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A line of Burmese shown in the preview when the project has no subtitles yet. */
private const val SAMPLE_LINE = "ဒီနေရာမှာ စာတန်းက ဒီလို ပေါ်ပါမယ်"

class StyleEditorViewModel(
    private val projectId: String,
    projectRepository: ProjectRepository,
    private val styleRepository: StyleRepository,
    private val subtitleRepository: SubtitleRepository
) : ViewModel() {

    val project: StateFlow<VideoProject?> = projectRepository.observe(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _style = MutableStateFlow(ProjectStyle())
    val style: StateFlow<ProjectStyle> = _style.asStateFlow()

    private val _sampleText = MutableStateFlow(SAMPLE_LINE)
    val sampleText: StateFlow<String> = _sampleText.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    @OptIn(FlowPreview::class)
    private fun autoSave() {
        viewModelScope.launch {
            // Skip the value loaded from disk, then write at most a few times a second.
            _style.drop(1).debounce(400).collect { current ->
                if (_loaded.value) styleRepository.save(projectId, current)
            }
        }
    }

    init {
        viewModelScope.launch {
            projectRepository.load()
            _style.value = styleRepository.load(projectId)
            val cues = subtitleRepository.load(projectId)
            cues.firstOrNull { it.text.isNotBlank() }?.let { _sampleText.value = it.text }
            _loaded.value = true
        }
        autoSave()
    }

    // ---- frame ---------------------------------------------------------- //

    private fun frame(block: FrameStyle.() -> FrameStyle) {
        _style.value = _style.value.copy(frame = _style.value.frame.block())
    }

    fun setPreset(preset: AspectPreset) = frame { copy(preset = preset) }
    fun setCustomSize(width: Int, height: Int) = frame {
        copy(customWidth = width.coerceIn(64, 7680), customHeight = height.coerceIn(64, 7680))
    }
    fun setFillMode(mode: FillMode) = frame { copy(fillMode = mode) }
    fun setZoom(value: Float) = frame { copy(zoom = value.coerceIn(0.5f, 3f)) }
    fun nudge(dx: Float, dy: Float) = frame {
        copy(
            offsetX = (offsetX + dx).coerceIn(-1f, 1f),
            offsetY = (offsetY + dy).coerceIn(-1f, 1f)
        )
    }
    fun setOffset(x: Float, y: Float) = frame {
        copy(offsetX = x.coerceIn(-1f, 1f), offsetY = y.coerceIn(-1f, 1f))
    }
    fun setBackgroundColor(argb: Long) = frame { copy(backgroundColor = argb) }
    fun setBlurredBackground(on: Boolean) = frame { copy(blurredBackground = on) }

    fun resetFrame() {
        frame { FrameStyle(preset = preset, customWidth = customWidth, customHeight = customHeight) }
        viewModelScope.launch { _messages.emit("Zoom, position and background reset.") }
    }

    // ---- subtitles ------------------------------------------------------ //

    private fun subtitle(block: SubtitleStyle.() -> SubtitleStyle) {
        _style.value = _style.value.copy(subtitle = _style.value.subtitle.block())
    }

    fun setFontSize(sp: Float) = subtitle { copy(fontSizeSp = sp.coerceIn(10f, 48f)) }
    fun setFontFamily(family: SubtitleFontFamily) = subtitle { copy(fontFamily = family) }
    fun setBold(on: Boolean) = subtitle { copy(bold = on) }
    fun setTextColor(argb: Long) = subtitle { copy(textColor = argb) }
    fun setSubtitleBackground(argb: Long) = subtitle { copy(backgroundColor = argb) }
    fun setOutlineColor(argb: Long) = subtitle { copy(outlineColor = argb) }
    fun setOutlineWidth(value: Float) = subtitle { copy(outlineWidth = value.coerceIn(0f, 8f)) }
    fun setShadow(on: Boolean) = subtitle { copy(shadow = on) }
    fun setBottomMargin(percent: Float) = subtitle { copy(bottomMarginPercent = percent.coerceIn(0f, 45f)) }
    fun setSideMargin(percent: Float) = subtitle { copy(sideMarginPercent = percent.coerceIn(0f, 25f)) }

    fun resetSubtitleStyle() {
        _style.value = _style.value.copy(subtitle = SubtitleStyle())
        viewModelScope.launch { _messages.emit("Subtitle style reset.") }
    }

    /** Writes immediately, for when the screen is closing. */
    fun saveNow() {
        viewModelScope.launch { styleRepository.save(projectId, _style.value) }
    }
}
