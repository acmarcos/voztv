package com.example.ui.screens

import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SettingsVoice
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.AssistantStatus
import com.example.engine.CommandCategory
import com.example.ui.MainUiState
import com.example.ui.components.VoiceOrb
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberNotice
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TealSpeaking
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class QuickAction(
    val label: String,
    val icon: ImageVector,
    val tag: String,
    val onClick: () -> Unit
)

@Composable
fun AssistantScreen(
    state: MainUiState,
    isWideScreen: Boolean,
    onOrbClick: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onSubmitTextCommand: (String) -> Unit,
    onReplayResponse: () -> Unit,
    onStopSpeaking: () -> Unit,
    onVolumeAdjust: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onGoHome: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var clockText by remember { mutableStateOf(formatCurrentTime()) }
    var dateText by remember { mutableStateOf(formatCurrentDate()) }
    var commandInput by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatCurrentTime()
            dateText = formatCurrentDate()
            delay(15_000L)
        }
    }

    val quickActions = remember {
        listOf(
            QuickAction(
                label = "Música YouTube",
                icon = Icons.Rounded.MusicNote,
                tag = "quick_youtube_chip",
                onClick = { onSubmitTextCommand("Tocar música no YouTube") }
            ),
            QuickAction(
                label = "Abrir UniTV",
                icon = Icons.Rounded.LiveTv,
                tag = "quick_unitv_chip",
                onClick = { onSubmitTextCommand("Abrir UniTV") }
            ),
            QuickAction(
                label = "Vol -",
                icon = Icons.AutoMirrored.Rounded.VolumeDown,
                tag = "quick_vol_down_chip",
                onClick = { onVolumeAdjust(AudioManager.ADJUST_LOWER) }
            ),
            QuickAction(
                label = "Mudo",
                icon = Icons.AutoMirrored.Rounded.VolumeMute,
                tag = "quick_mute_chip",
                onClick = { onVolumeAdjust(AudioManager.ADJUST_TOGGLE_MUTE) }
            ),
            QuickAction(
                label = "Vol +",
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                tag = "quick_vol_up_chip",
                onClick = { onVolumeAdjust(AudioManager.ADJUST_RAISE) }
            ),
            QuickAction(
                label = "Play / Pause",
                icon = Icons.Rounded.Pause,
                tag = "quick_media_chip",
                onClick = onTogglePlayPause
            ),
            QuickAction(
                label = "Início TV",
                icon = Icons.Rounded.Home,
                tag = "quick_home_chip",
                onClick = onGoHome
            )
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Cabeçalho com relógio ambiente + badge de status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(
                        text = clockText,
                        style = if (isWideScreen) {
                            MaterialTheme.typography.displayMedium
                        } else {
                            MaterialTheme.typography.headlineMedium
                        },
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, SurfaceBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SettingsVoice,
                            contentDescription = null,
                            tint = if (state.hasMicPermission && state.preferences.wakeListeningEnabled) {
                                CyanPulse
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (state.hasMicPermission && state.preferences.wakeListeningEnabled) {
                                "“${state.preferences.wakePhrase}”"
                            } else {
                                "UniTV V10"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (isWideScreen) 18.dp else 28.dp))

            // Aviso de erro transiente
            AnimatedVisibility(visible = !state.errorBanner.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = CoralContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.errorBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissError) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_clear_search),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Orbe central animado estilo Alexa
            VoiceOrb(
                status = state.status,
                rmsLevel = state.rmsLevel,
                onClick = onOrbClick,
                orbSize = if (isWideScreen) 172.dp else 196.dp
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Título de estado atual
            Text(
                text = when (state.status) {
                    AssistantStatus.Idle -> stringResource(R.string.state_idle)
                    AssistantStatus.PermissionNeeded -> stringResource(R.string.state_permission_needed)
                    AssistantStatus.Unavailable -> stringResource(R.string.state_unavailable)
                    AssistantStatus.WakeListening -> stringResource(R.string.state_wake_listening)
                    is AssistantStatus.ActiveListening -> stringResource(R.string.state_active_listening)
                    is AssistantStatus.Processing -> stringResource(R.string.state_processing)
                    is AssistantStatus.Speaking -> stringResource(R.string.state_speaking)
                },
                style = MaterialTheme.typography.headlineSmall,
                color = when (state.status) {
                    is AssistantStatus.ActiveListening -> CyanPulse
                    is AssistantStatus.Speaking -> TealSpeaking
                    is AssistantStatus.PermissionNeeded -> AmberNotice
                    else -> MaterialTheme.colorScheme.onBackground
                },
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Transcrição parcial ao vivo ou dica
            val subtitleText = when (val s = state.status) {
                is AssistantStatus.ActiveListening ->
                    s.partialText.ifBlank { "Fale: “abrir YouTube”, “tocar música…” ou faça uma pergunta." }
                is AssistantStatus.Processing -> "“${s.query}”"
                is AssistantStatus.PermissionNeeded -> stringResource(R.string.permission_rationale)
                else -> stringResource(R.string.wake_hint)
            }
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            // Botão de permissão do microfone quando necessário
            AnimatedVisibility(visible = !state.hasMicPermission) {
                Button(
                    onClick = onRequestMicPermission,
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .testTag("grant_mic_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.grant_microphone))
                }
            }

            // Botão para silenciar enquanto o TTS está falando
            AnimatedVisibility(visible = state.isSpeaking) {
                Button(
                    onClick = onStopSpeaking,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .testTag("stop_speaking_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = TealSpeaking
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.stop_speaking))
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Cartão de última resposta
            AnimatedVisibility(
                visible = state.lastResponse.isNotBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f),
                    border = BorderStroke(
                        1.dp,
                        if (state.lastResponseIsAiDemo) AmberNotice.copy(alpha = 0.4f) else SurfaceBorder
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.lastUserCommand.ifBlank { "Último comando" },
                                style = MaterialTheme.typography.labelLarge,
                                color = CyanPulse,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onReplayResponse,
                                modifier = Modifier.testTag("replay_response_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_speak_response),
                                    tint = TealSpeaking
                                )
                            }
                        }
                        Text(
                            text = state.lastResponse,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (state.lastResponseIsAiDemo || state.lastResponseCategory == CommandCategory.AI_DEMO) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = AmberContainer,
                                border = BorderStroke(1.dp, AmberNotice.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = stringResource(R.string.cd_ai_badge),
                                        tint = AmberNotice,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.ai_demo_notice),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AmberNotice
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.lastResponse.isBlank()) {
                // Aviso sutil do modo de demonstração da IA na tela inicial
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = AmberContainer.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, AmberNotice.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = stringResource(R.string.cd_ai_badge),
                            tint = AmberNotice,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.ai_demo_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberNotice
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Campo de texto alternativo para controle remoto/teclado
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = commandInput,
                    onValueChange = { commandInput = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.command_input_hint),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (commandInput.isNotBlank()) {
                                onSubmitTextCommand(commandInput)
                                commandInput = ""
                                focusManager.clearFocus()
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanPulse,
                        unfocusedBorderColor = SurfaceBorder,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.8f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_input_field")
                )

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (commandInput.isNotBlank()) CyanPulse else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, if (commandInput.isNotBlank()) CyanPulse else SurfaceBorder)
                ) {
                    IconButton(
                        onClick = {
                            if (commandInput.isNotBlank()) {
                                onSubmitTextCommand(commandInput)
                                commandInput = ""
                                focusManager.clearFocus()
                            }
                        },
                        enabled = commandInput.isNotBlank(),
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("send_command_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.send_command),
                            tint = if (commandInput.isNotBlank()) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Atalhos rápidos do UniTV V10
            Text(
                text = stringResource(R.string.quick_controls_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            )
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 0.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(quickActions, key = { it.tag }) { action ->
                Surface(
                    onClick = action.onClick,
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, SurfaceBorder),
                    modifier = Modifier.testTag(action.tag)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = action.icon,
                            contentDescription = null,
                            tint = CyanPulse,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = action.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

private fun formatCurrentTime(): String {
    return SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date())
}

private fun formatCurrentDate(): String {
    val raw = SimpleDateFormat("EEEE, d 'de' MMMM", Locale("pt", "BR")).format(Date())
    return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("pt", "BR")) else it.toString() }
}
