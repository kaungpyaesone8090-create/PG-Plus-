package com.pgrecap.app.ui.translate

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.pgrecap.app.data.remote.AiResult
import com.pgrecap.app.data.remote.AiServiceProvider
import com.pgrecap.app.data.remote.TranslateRequest
import com.pgrecap.app.data.settings.SettingsRepository
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.BackendNotice
import com.pgrecap.app.ui.components.ErrorNotice
import com.pgrecap.app.ui.components.GlowButton
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.PgScaffold
import com.pgrecap.app.ui.components.SecondaryButton
import com.pgrecap.app.ui.components.SectionTitle
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TranslationStyle(val apiValue: String, val label: String) {
    Natural("natural", "Natural"),
    Recap("recap", "Movie recap"),
    Formal("formal", "Formal"),
    Casual("casual", "Casual")
}

data class TranslateUiState(
    val input: String = "",
    val output: String = "",
    val style: TranslationStyle = TranslationStyle.Recap,
    val loading: Boolean = false,
    val error: String? = null
)

class TranslateViewModel(
    private val aiServiceProvider: AiServiceProvider,
    settingsRepository: SettingsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(TranslateUiState())
    val state: StateFlow<TranslateUiState> = _state.asStateFlow()

    val serverConfigured: StateFlow<Boolean> = settingsRepository.settings
        .map { it.isConfigured }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun onInput(text: String) = _state.update { it.copy(input = text, error = null) }
    fun onStyle(style: TranslationStyle) = _state.update { it.copy(style = style) }

    fun translate() {
        val current = _state.value
        if (current.input.isBlank() || current.loading) return
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val result = aiServiceProvider.current().translate(
                TranslateRequest(text = current.input, style = current.style.apiValue)
            )
            _state.update {
                when (result) {
                    is AiResult.Success -> it.copy(loading = false, output = result.data.translatedText)
                    is AiResult.Failure -> it.copy(loading = false, error = result.message)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslateScreen(onBack: (() -> Unit)? = null) {
    val container = appContainer()
    val vm: TranslateViewModel = viewModel(
        factory = viewModelFactory {
            initializer { TranslateViewModel(container.aiServiceProvider, container.settingsRepository) }
        }
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val configured by vm.serverConfigured.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    PgScaffold(title = "Translate EN → မြန်မာ", onBack = onBack) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!configured) {
                BackendNotice("AI translation runs on your AI server. Connect it in Settings — until then this button will report that the server is not connected.")
            }

            SectionTitle("English")
            OutlinedTextField(
                value = state.input,
                onValueChange = vm::onInput,
                placeholder = { Text("Paste English text or a recap script…") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp)
            )

            SectionTitle("Style")
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TranslationStyle.entries.forEach { style ->
                    FilterChip(
                        selected = state.style == style,
                        onClick = { vm.onStyle(style) },
                        label = { Text(style.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PgPurple.copy(alpha = 0.25f)
                        )
                    )
                }
            }

            GlowButton(
                text = if (state.loading) "Translating…" else "Translate to Burmese",
                icon = Icons.Filled.Translate,
                enabled = state.input.isNotBlank() && !state.loading,
                onClick = vm::translate,
                modifier = Modifier.fillMaxWidth()
            )

            state.error?.let { ErrorNotice(it, Modifier.fillMaxWidth()) }

            SectionTitle("မြန်မာ (Burmese)")
            GlowCard(Modifier.fillMaxWidth(), glow = state.output.isNotEmpty()) {
                Text(
                    state.output.ifEmpty { "The Burmese translation will appear here." },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (state.output.isEmpty()) PgMuted else MaterialTheme.colorScheme.onSurface
                )
            }
            if (state.output.isNotEmpty()) {
                SecondaryButton(
                    text = "Copy",
                    icon = Icons.Filled.ContentCopy,
                    onClick = { clipboard.setText(AnnotatedString(state.output)) }
                )
            }
        }
    }
}
