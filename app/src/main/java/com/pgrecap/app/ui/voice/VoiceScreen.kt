package com.pgrecap.app.ui.voice

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.pgrecap.app.audio.rememberAudioPlayer
import com.pgrecap.app.data.remote.AiResult
import com.pgrecap.app.data.remote.AiServiceProvider
import com.pgrecap.app.data.remote.BurmeseVoices
import com.pgrecap.app.data.remote.TtsRequest
import com.pgrecap.app.data.remote.VoiceDto
import com.pgrecap.app.data.remote.awaitJob
import com.pgrecap.app.data.settings.SettingsRepository
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.AudioPlayerBar
import com.pgrecap.app.ui.components.BackendNotice
import com.pgrecap.app.ui.components.ChipTone
import com.pgrecap.app.ui.components.ErrorNotice
import com.pgrecap.app.ui.components.GlowButton
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.PgScaffold
import com.pgrecap.app.ui.components.SectionTitle
import com.pgrecap.app.ui.components.StatusChip
import com.pgrecap.app.util.saveToDownloads
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgSurfaceHigh
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * Sample voice profiles shown until the server sends its real list.
 * Azure offers exactly two Burmese neural voices today: one male, one female.
 */
private val presetVoices = listOf(
    VoiceDto(BurmeseVoices.MALE, "Thiha - male narrator", "male", style = "Steady, storytelling"),
    VoiceDto(BurmeseVoices.FEMALE, "Nilar - female narrator", "female", style = "Clear, calm")
)

data class VoiceUiState(
    val voices: List<VoiceDto> = presetVoices,
    val voicesFromServer: Boolean = false,
    val selectedId: String = presetVoices.first().id,
    val text: String = "",
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val stage: String? = null,
    val progress: Float = 0f,
    val error: String? = null,
    val audioFile: File? = null
) {
    val busy: Boolean get() = stage != null
}

class VoiceViewModel(
    private val aiServiceProvider: AiServiceProvider,
    settingsRepository: SettingsRepository,
    private val cacheDir: File
) : ViewModel() {

    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private val _audioReady = MutableSharedFlow<File>(extraBufferCapacity = 2)
    val audioReady: SharedFlow<File> = _audioReady.asSharedFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val serverConfigured: StateFlow<Boolean> = settingsRepository.settings
        .map { it.isConfigured }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        viewModelScope.launch {
            val result = aiServiceProvider.current().voices()
            if (result is AiResult.Success && result.data.isNotEmpty()) {
                _state.update {
                    it.copy(
                        voices = result.data,
                        voicesFromServer = true,
                        selectedId = result.data.firstOrNull { v -> v.id == it.selectedId }?.id
                            ?: result.data.first().id
                    )
                }
            }
        }
    }

    fun select(id: String) = _state.update { it.copy(selectedId = id) }
    fun onText(text: String) = _state.update { it.copy(text = text, error = null) }
    fun onSpeed(v: Float) = _state.update { it.copy(speed = v) }
    fun onPitch(v: Float) = _state.update { it.copy(pitch = v) }

    /** Starts the job, waits for it, downloads the audio, then hands it to the player. */
    fun generate() {
        val current = _state.value
        if (current.text.isBlank() || current.busy) return
        _state.update { it.copy(stage = "Sending to the server…", progress = 0f, error = null) }
        viewModelScope.launch {
            val service = aiServiceProvider.current()
            val started = service.synthesize(
                TtsRequest(
                    text = current.text,
                    voiceId = current.selectedId,
                    speed = current.speed,
                    pitch = current.pitch
                )
            )
            if (started is AiResult.Failure) {
                _state.update { it.copy(stage = null, error = started.message) }
                return@launch
            }
            val job = (started as AiResult.Success).data

            _state.update { it.copy(stage = "Generating the voice…") }
            val finished = service.awaitJob(job.jobId) { p ->
                _state.update { it.copy(progress = p) }
            }
            if (finished is AiResult.Failure) {
                _state.update { it.copy(stage = null, error = finished.message) }
                return@launch
            }
            val url = (finished as AiResult.Success).data.resultUrl
            if (url.isNullOrBlank()) {
                _state.update {
                    it.copy(stage = null, error = "The server finished but sent no audio to download.")
                }
                return@launch
            }

            _state.update { it.copy(stage = "Downloading the audio…") }
            val target = File(cacheDir, "voice_${job.jobId}.mp3")
            when (val downloaded = service.download(url, target)) {
                is AiResult.Failure ->
                    _state.update { it.copy(stage = null, error = downloaded.message) }
                is AiResult.Success -> {
                    _state.update { it.copy(stage = null, progress = 1f, audioFile = downloaded.data) }
                    _audioReady.emit(downloaded.data)
                }
            }
        }
    }

    fun save(context: Context) {
        val file = _state.value.audioFile ?: return
        viewModelScope.launch {
            val name = "PG-Recap-voice-${System.currentTimeMillis()}.mp3"
            _messages.emit(
                saveToDownloads(context, file, name, "audio/mpeg")
                    ?.let { "Saved to Downloads as $name" }
                    ?: "Could not save the file."
            )
        }
    }
}

@Composable
fun VoiceScreen(onBack: (() -> Unit)? = null) {
    val container = appContainer()
    val context = LocalContext.current
    val vm: VoiceViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                VoiceViewModel(
                    container.aiServiceProvider,
                    container.settingsRepository,
                    context.cacheDir
                )
            }
        }
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val configured by vm.serverConfigured.collectAsStateWithLifecycle()
    val player = rememberAudioPlayer()
    val audio by player.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(vm) {
        vm.audioReady.collect { file -> player.load(file, label = "Generated voice") }
    }
    LaunchedEffect(vm, snackbar) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    PgScaffold(title = "Burmese AI voice", onBack = onBack, snackbarHostState = snackbar) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!configured) {
                BackendNotice("Voice generation runs on your AI server. The voices below are sample profiles until the server is connected.")
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Choose a voice", Modifier.weight(1f))
                StatusChip(
                    if (state.voicesFromServer) "From server" else "Sample list",
                    if (state.voicesFromServer) ChipTone.Ok else ChipTone.Off
                )
            }
            state.voices.forEach { voice ->
                val selected = voice.id == state.selectedId
                GlowCard(Modifier.fillMaxWidth(), glow = selected, onClick = { vm.select(voice.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = selected,
                            onClick = { vm.select(voice.id) },
                            colors = RadioButtonDefaults.colors(selectedColor = PgPurple)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(voice.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                listOfNotNull(
                                    voice.gender?.replaceFirstChar { it.titlecase(Locale.US) },
                                    voice.style
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = PgMuted
                            )
                        }
                    }
                }
            }

            SectionTitle("Speed  ${String.format(Locale.US, "%.2fx", state.speed)}")
            Slider(
                value = state.speed, onValueChange = vm::onSpeed, valueRange = 0.5f..2f,
                colors = SliderDefaults.colors(
                    thumbColor = PgPurple, activeTrackColor = PgPurple, inactiveTrackColor = PgSurfaceHigh
                )
            )
            SectionTitle("Pitch  ${String.format(Locale.US, "%.2f", state.pitch)}")
            Slider(
                value = state.pitch, onValueChange = vm::onPitch, valueRange = 0.5f..1.5f,
                colors = SliderDefaults.colors(
                    thumbColor = PgPurple, activeTrackColor = PgPurple, inactiveTrackColor = PgSurfaceHigh
                )
            )

            SectionTitle("Burmese text")
            OutlinedTextField(
                value = state.text,
                onValueChange = vm::onText,
                placeholder = { Text("ဒီနေရာမှာ မြန်မာစာ ရိုက်ထည့်ပါ…") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp)
            )

            GlowButton(
                text = if (state.busy) "Working…" else "Generate voice",
                icon = Icons.Filled.RecordVoiceOver,
                enabled = state.text.isNotBlank() && !state.busy,
                onClick = vm::generate,
                modifier = Modifier.fillMaxWidth()
            )

            state.stage?.let { stage ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = PgPurple, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stage, color = PgMuted, style = MaterialTheme.typography.bodySmall)
                }
                if (state.progress > 0f) {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = PgPurple,
                        trackColor = PgSurfaceHigh
                    )
                }
            }
            state.error?.let { ErrorNotice(it, Modifier.fillMaxWidth()) }

            if (audio.hasAudio) {
                SectionTitle("Listen")
                AudioPlayerBar(
                    state = audio,
                    onTogglePlay = player::togglePlay,
                    onSeek = player::seekTo,
                    onSave = { vm.save(context) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (!state.busy && state.error == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PlayCircleOutline, contentDescription = null, tint = PgMuted)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Generated audio appears here with a player.",
                        color = PgMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
