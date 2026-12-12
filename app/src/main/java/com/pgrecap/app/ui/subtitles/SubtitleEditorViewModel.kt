package com.pgrecap.app.ui.subtitles

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pgrecap.app.data.remote.AiResult
import com.pgrecap.app.data.remote.AiServiceProvider
import com.pgrecap.app.data.remote.BurmeseVoices
import com.pgrecap.app.data.remote.DialogueLine
import com.pgrecap.app.data.remote.DialogueRequest
import com.pgrecap.app.data.remote.awaitJob
import com.pgrecap.app.data.remote.TranslateRequest
import com.pgrecap.app.data.subtitle.SrtFormat
import com.pgrecap.app.data.subtitle.SubtitleCue
import com.pgrecap.app.data.subtitle.SubtitleFormat
import com.pgrecap.app.data.subtitle.SubtitleWriter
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
import com.pgrecap.app.util.saveToDownloads
import java.io.File

class SubtitleEditorViewModel(
    private val projectId: String,
    private val repository: SubtitleRepository,
    private val aiServiceProvider: AiServiceProvider,
    private val cacheDir: File
) : ViewModel() {

    private val _cues = MutableStateFlow<List<SubtitleCue>>(emptyList())
    val cues: StateFlow<List<SubtitleCue>> = _cues.asStateFlow()

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _audioReady = MutableSharedFlow<File>(extraBufferCapacity = 2)
    val audioReady: SharedFlow<File> = _audioReady.asSharedFlow()

    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress.asStateFlow()

    private val _lastAudio = MutableStateFlow<File?>(null)
    val lastAudio: StateFlow<File?> = _lastAudio.asStateFlow()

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

    fun exportAs(resolver: ContentResolver, uri: Uri, format: SubtitleFormat) {
        viewModelScope.launch {
            try {
                val content = SubtitleWriter.write(_cues.value, format)
                withContext(Dispatchers.IO) {
                    resolver.openOutputStream(uri, "wt")?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                        ?: throw IllegalStateException("File could not be created")
                }
                _messages.emit("Exported ${_cues.value.size} lines as .${format.extension}")
            } catch (e: Exception) {
                _messages.emit("Export failed: ${e.message}")
            }
        }
    }

    /**
     * Joins a line with the one after it: the text runs together and the timing
     * spans both. Does nothing on the last line.
     */
    fun mergeWithNext(id: Long) {
        val ordered = _cues.value.sortedBy { it.startMs }
        val index = ordered.indexOfFirst { it.id == id }
        if (index < 0 || index == ordered.lastIndex) {
            viewModelScope.launch { _messages.emit("There is no line after this one to merge into.") }
            return
        }
        val first = ordered[index]
        val second = ordered[index + 1]
        val joined = first.copy(
            endMs = maxOf(first.endMs, second.endMs),
            text = listOf(first.text.trim(), second.text.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")
        )
        update(ordered.filterNot { it.id == first.id || it.id == second.id } + joined)
    }

    /** Switches one line between the male and the female voice. */
    fun toggleVoice(id: Long) {
        val cue = _cues.value.firstOrNull { it.id == id } ?: return
        val next = if (BurmeseVoices.isFemale(cue.voiceId)) BurmeseVoices.MALE else BurmeseVoices.FEMALE
        update(_cues.value.map { if (it.id == id) it.copy(voiceId = next) else it })
    }

    /** Gives the lines alternating voices, so a dialogue reads back as two people. */
    fun alternateAllVoices(startWithFemale: Boolean = false) {
        if (_cues.value.isEmpty()) return
        update(
            _cues.value.sortedBy { it.startMs }.mapIndexed { index, cue ->
                cue.copy(voiceId = BurmeseVoices.alternating(index, startWithFemale))
            }
        )
        viewModelScope.launch { _messages.emit("Voices now alternate between male and female.") }
    }

    /**
     * Reads every line in its own voice and returns one audio file.
     * Lines with no voice set keep alternating, so this always produces two speakers.
     */
    fun generateDialogueAudio() {
        if (_busy.value != null) return
        val source = _cues.value.sortedBy { it.startMs }.filter { it.text.isNotBlank() }
        viewModelScope.launch {
            if (source.isEmpty()) {
                _messages.emit("Add or import subtitles first.")
                return@launch
            }
            _busy.value = "Sending ${source.size} lines to the server…"
            _progress.value = 0f
            val service = aiServiceProvider.current()
            val request = DialogueRequest(
                lines = source.mapIndexed { index, cue ->
                    DialogueLine(
                        text = cue.text,
                        voiceId = cue.voiceId ?: BurmeseVoices.alternating(index)
                    )
                },
                gapMs = 250
            )
            val started = service.dialogue(request)
            if (started is AiResult.Failure) {
                _busy.value = null
                _messages.emit(started.message)
                return@launch
            }
            val job = (started as AiResult.Success).data

            _busy.value = "Reading the lines aloud…"
            val finished = service.awaitJob(job.jobId) { p -> _progress.value = p }
            if (finished is AiResult.Failure) {
                _busy.value = null
                _messages.emit(finished.message)
                return@launch
            }
            val url = (finished as AiResult.Success).data.resultUrl
            if (url.isNullOrBlank()) {
                _busy.value = null
                _messages.emit("The server finished but sent no audio to download.")
                return@launch
            }

            _busy.value = "Downloading the audio…"
            val target = File(cacheDir, "dialogue_${job.jobId}.mp3")
            when (val downloaded = service.download(url, target)) {
                is AiResult.Failure -> {
                    _busy.value = null
                    _messages.emit(downloaded.message)
                }
                is AiResult.Success -> {
                    _busy.value = null
                    _progress.value = 1f
                    _lastAudio.value = downloaded.data
                    _audioReady.emit(downloaded.data)
                }
            }
        }
    }

    fun saveAudio(context: Context) {
        val file = _lastAudio.value ?: return
        viewModelScope.launch {
            val name = "PG-Recap-dialogue-${System.currentTimeMillis()}.mp3"
            _messages.emit(
                saveToDownloads(context, file, name, "audio/mpeg")
                    ?.let { "Saved to Downloads as $name" } ?: "Could not save the file."
            )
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
