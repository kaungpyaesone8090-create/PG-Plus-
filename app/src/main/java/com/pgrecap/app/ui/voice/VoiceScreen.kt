package com.pgrecap.app.ui.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.pgrecap.app.data.remote.AiResult
import com.pgrecap.app.data.remote.AiServiceProvider
import com.pgrecap.app.data.remote.TtsRequest
import com.pgrecap.app.data.remote.VoiceDto
import com.pgrecap.app.data.settings.SettingsRepository
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.BackendNotice
import com.pgrecap.app.ui.components.ChipTone
import com.pgrecap.app.ui.components.ErrorNotice
import com.pgrecap.app.ui.components.GlowButton
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.PgScaffold
import com.pgrecap.app.ui.components.SectionTitle
import com.pgrecap.app.ui.components.StatusChip
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgSuccess
import com.pgrecap.app.ui.theme.PgSurfaceHigh
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Placeholder voice profiles shown until the server provides its real list via GET /v1/voices.
 * Their ids are examples only — the server decides which voices exist.
 */
private val presetVoices = listOf(
    VoiceDto("my-male-narrator", "Thiha · Narrator", "male", style = "Deep, storytelling"),
    VoiceDto("my-female-calm", "Hnin · Calm", "female", style = "Soft, clear"),
    VoiceDto("my-male-energetic", "Aung · Energetic", "male", style = "Fast, exciting recaps"),
    VoiceDto("my-female-news", "Su · News", "female", style = "Formal, neutral")
)

data class VoiceUiState(
    val voices: List<VoiceDto> = presetVoices,
    val voicesFromServer: Boolean = false,
    val selectedId: String = presetVoices.first().id,
    val text: String = "",
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val loading: Boolean = false,
    val error: String? = null,
    val info: String? = null
)

class VoiceViewModel(
    private val aiServiceProvider: AiServiceProvider,
    settingsRepository: SettingsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    val serverConfigured: StateFlow<Boolean> = settingsRepository.settings
        .map { it.isConfigured }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        viewModelScope.launch {
            val result = aiServiceProvider.current().voices()
            if (result is AiResult.Success && result.data.isNotEmpty()) {
                _state.update {
                    it.copy(voices = result.data, voicesFromServer = true, selectedId = result.data.first().id)
                }
            }
        }
    }

    fun select(id: String) = _state.update { it.copy(selectedId = id) }
    fun onText(text: String) = _state.update { it.copy(text = text, error = null) }
    fun onSpeed(v: Float) = _state.update { it.copy(speed = v) }
    fun onPitch(v: Float) = _state.update { it.copy(pitch = v) }

    fun generate() {
        val s = _state.value
        if (s.text.isBlank() || s.loading) return
        _state.update { it.copy(loading = true, error = null, info = null) }
        viewModelScope.launch {
            val result = aiServiceProvider.current().synthesize(
                TtsRequest(text = s.text, voiceId = s.selectedId, speed = s.speed, pitch = s.pitch)
            )
            _state.update {
                when (result) {
                    is AiResult.Success -> it.copy(
                        loading = false,
                        info = "Voice job ${result.data.jobId} is ${result.data.status}. " +
                            "Playback will be added once the server returns audio."
                    )
                    is AiResult.Failure -> it.copy(loading = false, error = result.message)
                }
            }
        }
    }
}

@Composable
fun VoiceScreen(onBack: () -> Unit) {
    val container = appContainer()
    val vm: VoiceViewModel = viewModel(
        factory = viewModelFactory {
            initializer { VoiceViewModel(container.aiServiceProvider, container.settingsRepository) }
        }
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val configured by vm.serverConfigured.collectAsStateWithLifecycle()

    PgScaffold(title = "Burmese AI voice", onBack = onBack) { padding ->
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
                colors = SliderDefaults.colors(thumbColor = PgPurple, activeTrackColor = PgPurple, inactiveTrackColor = PgSurfaceHigh)
            )
            SectionTitle("Pitch  ${String.format(Locale.US, "%.2f", state.pitch)}")
            Slider(
                value = state.pitch, onValueChange = vm::onPitch, valueRange = 0.5f..1.5f,
                colors = SliderDefaults.colors(thumbColor = PgPurple, activeTrackColor = PgPurple, inactiveTrackColor = PgSurfaceHigh)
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
                text = if (state.loading) "Generating…" else "Generate voice",
                icon = Icons.Filled.RecordVoiceOver,
                enabled = state.text.isNotBlank() && !state.loading,
                onClick = vm::generate,
                modifier = Modifier.fillMaxWidth()
            )
            state.error?.let { ErrorNotice(it, Modifier.fillMaxWidth()) }
            state.info?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = PgSuccess)
                    Spacer(Modifier.width(8.dp))
                    Text(it, color = PgSuccess, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
