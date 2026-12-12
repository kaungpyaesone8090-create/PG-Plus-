package com.pgrecap.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.pgrecap.app.BuildConfig
import com.pgrecap.app.data.remote.AiResult
import com.pgrecap.app.data.remote.AiServiceProvider
import com.pgrecap.app.data.settings.SettingsRepository
import com.pgrecap.app.di.appContainer
import com.pgrecap.app.ui.components.ChipTone
import com.pgrecap.app.ui.components.ErrorNotice
import com.pgrecap.app.ui.components.GlowButton
import com.pgrecap.app.ui.components.GlowCard
import com.pgrecap.app.ui.components.SecondaryButton
import com.pgrecap.app.ui.components.SectionTitle
import com.pgrecap.app.ui.components.StatusChip
import com.pgrecap.app.ui.theme.GlowTitleStyle
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgPurpleBright
import com.pgrecap.app.ui.theme.PgSuccess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val serverUrl: String = "",
    val apiKey: String = "",
    val savedUrl: String = "",
    val testing: Boolean = false,
    val testOk: String? = null,
    val testError: String? = null,
    val savedMessage: String? = null
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val aiServiceProvider: AiServiceProvider
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val s = settingsRepository.settings.first()
            _state.update { it.copy(serverUrl = s.serverUrl, apiKey = s.apiKey, savedUrl = s.serverUrl) }
        }
    }

    fun onUrl(v: String) = _state.update { it.copy(serverUrl = v, savedMessage = null) }
    fun onKey(v: String) = _state.update { it.copy(apiKey = v, savedMessage = null) }

    fun save() {
        viewModelScope.launch {
            val s = _state.value
            settingsRepository.save(s.serverUrl, s.apiKey)
            _state.update {
                it.copy(
                    savedUrl = s.serverUrl.trim(),
                    savedMessage = if (s.serverUrl.isBlank()) "Saved. AI server disconnected." else "Saved.",
                    testOk = null,
                    testError = null
                )
            }
        }
    }

    fun testConnection() {
        viewModelScope.launch {
            val s = _state.value
            settingsRepository.save(s.serverUrl, s.apiKey)
            _state.update { it.copy(testing = true, testOk = null, testError = null, savedUrl = s.serverUrl.trim()) }
            when (val result = aiServiceProvider.current().health()) {
                is AiResult.Success -> _state.update {
                    it.copy(
                        testing = false,
                        testOk = buildString {
                            append("Connected · status: ${result.data.status}")
                            result.data.version?.let { v -> append(" · v$v") }
                            if (result.data.capabilities.isNotEmpty()) {
                                append("\nCapabilities: ${result.data.capabilities.joinToString()}")
                            }
                        }
                    )
                }
                is AiResult.Failure -> _state.update { it.copy(testing = false, testError = result.message) }
            }
        }
    }
}

@Composable
fun SettingsScreen() {
    val container = appContainer()
    val vm: SettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer { SettingsViewModel(container.settingsRepository, container.aiServiceProvider) }
        }
    )
    val state by vm.state.collectAsStateWithLifecycle()

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Settings",
            style = GlowTitleStyle.copy(color = PgPurpleBright, shadow = Shadow(PgPurple, blurRadius = 20f))
        )

        GlowCard(Modifier.fillMaxWidth()) {
            Row {
                SectionTitle("AI server", Modifier.weight(1f))
                StatusChip(
                    if (state.savedUrl.isBlank()) "Not connected" else "URL saved",
                    if (state.savedUrl.isBlank()) ChipTone.Warn else ChipTone.Ok
                )
            }
            Text(
                "PG Recap sends translation, transcription and voice requests to your own AI server. " +
                    "Nothing AI-related works until a server is set and passes the connection test.",
                style = MaterialTheme.typography.bodySmall,
                color = PgMuted
            )
            OutlinedTextField(
                value = state.serverUrl,
                onValueChange = vm::onUrl,
                label = { Text("Server URL") },
                placeholder = { Text("https://api.example.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = state.apiKey,
                onValueChange = vm::onKey,
                label = { Text("API key (optional)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlowButton("Save", onClick = vm::save, icon = Icons.Filled.Save, modifier = Modifier.weight(1f))
                SecondaryButton(
                    "Test",
                    onClick = vm::testConnection,
                    icon = Icons.Filled.NetworkCheck,
                    enabled = state.serverUrl.isNotBlank() && !state.testing,
                    modifier = Modifier.weight(1f)
                )
            }
            if (state.testing) Text("Testing connection…", color = PgMuted)
            state.savedMessage?.let { Text(it, color = PgSuccess) }
            state.testOk?.let { Text(it, color = PgSuccess) }
            state.testError?.let { ErrorNotice(it, Modifier.fillMaxWidth()) }
            Text(
                "The API key is stored on this device only.",
                style = MaterialTheme.typography.bodySmall,
                color = PgMuted
            )
        }

        GlowCard(Modifier.fillMaxWidth(), glow = false) {
            SectionTitle("About")
            Text("PG Recap ${BuildConfig.VERSION_NAME}")
            Text(
                "Video length limit: 2 hours. Burmese text uses Unicode (not Zawgyi).",
                style = MaterialTheme.typography.bodySmall,
                color = PgMuted
            )
        }
    }
}
