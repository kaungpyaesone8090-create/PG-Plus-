package com.pgrecap.app.ui.subtitles

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pgrecap.app.data.remote.AiResult
import com.pgrecap.app.data.remote.AiServiceProvider
import com.pgrecap.app.data.remote.TranslateRequest
import com.pgrecap.app.data.subtitle.SrtFormat
import com.pgrecap.app.data.subtitle.SubtitleCue
import com.pgrecap.app.data.subtitle.SubtitleRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SubtitleEditorViewModel(
    private val projectId: String,
    private val repository: SubtitleRepository,
    private val aiServiceProvider: AiServiceProvider
) : ViewModel() {

    private val _cues = MutableStateFlow<List<SubtitleCue>>(emptyList())
    val cues: StateFlow<List<SubtitleCue>> = _cues.asStateFlow()

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch { _cues.value = repository.load(projectId) }
    }

    private fun update(newList: List<SubtitleCue>) {
        val sorted = newList.sortedBy { it.startMs }
        _cues.value = sorted
        viewModelScope.launch { repository.save(projectId, sorted) }
    }

    private fun nextId(): Long = (_cues.value.maxOfOrNull { it.id } ?: 0L) + 1

    fun newCueTemplate(): SubtitleCue {
        val lastEnd = _cues.value.maxOfOrNull { it.endMs } ?: 0L
        return SubtitleCue(id = nextId(), startMs = lastEnd, endMs = lastEnd + 2_000, text = "")
    }

    fun upsert(cue: SubtitleCue) {
        val exists = _cues.value.any { it.id == cue.id }
        update(if (exists) _cues.value.map { if (it.id == cue.id) cue else it } else _cues.value + cue)
    }

    fun delete(id: Long) = update(_cues.value.filterNot { it.id == id })

    /** Splits a cue in two at its midpoint, dividing the text at a line break or space. */
    fun split(id: Long) {
        val cue = _cues.value.firstOrNull { it.id == id } ?: return
        val mid = cue.startMs + (cue.endMs - cue.startMs) / 2
        val text = cue.text
        val cut = text.indexOf('\n').takeIf { it > 0 }
            ?: text.lastIndexOf(' ', text.length / 2).takeIf { it > 0 }
            ?: (text.length / 2)
        val first = cue.copy(endMs = mid, text = text.substring(0, cut).trim())
        val second = SubtitleCue(nextId(), mid, cue.endMs, text.substring(cut).trim())
        update(_cues.value.filterNot { it.id == id } + first + second)
    }

    fun importSrt(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    resolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                } ?: throw IllegalStateException("File could not be opened")
                val parsed = SrtFormat.parse(text)
                if (parsed.isEmpty()) {
                    _messages.emit("No subtitles found in that file.")
                } else {
                    update(parsed)
                    _messages.emit("Imported ${parsed.size} subtitle lines.")
                }
            } catch (e: Exception) {
                _messages.emit("Import failed: ${e.message}")
            }
        }
    }

    fun exportSrt(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            try {
                val content = SrtFormat.format(_cues.value)
                withContext(Dispatchers.IO) {
                    resolver.openOutputStream(uri, "wt")?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                        ?: throw IllegalStateException("File could not be created")
                }
                _messages.emit("Exported ${_cues.value.size} lines as .srt")
            } catch (e: Exception) {
                _messages.emit("Export failed: ${e.message}")
            }
        }
    }

    /** Sends each line to the AI server for EN → MY translation. Stops at the first failure. */
    fun translateAllToBurmese() {
        if (_busy.value != null) return
        viewModelScope.launch {
            val service = aiServiceProvider.current()
            val source = _cues.value
            if (source.isEmpty()) {
                _messages.emit("Add or import subtitles first.")
                return@launch
            }
            val translated = mutableListOf<SubtitleCue>()
            for ((index, cue) in source.withIndex()) {
                _busy.value = "Translating ${index + 1} / ${source.size}…"
                when (val result = service.translate(TranslateRequest(text = cue.text))) {
                    is AiResult.Success -> translated += cue.copy(text = result.data.translatedText)
                    is AiResult.Failure -> {
                        _busy.value = null
                        _messages.emit(result.message)
                        return@launch
                    }
                }
            }
            update(translated)
            _busy.value = null
            _messages.emit("Translated ${translated.size} lines to Burmese.")
        }
    }
}
