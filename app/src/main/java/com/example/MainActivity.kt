package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.engine.AppTab
import com.example.ui.VozTvViewModel
import com.example.ui.components.TvAmbientScaffold
import com.example.ui.screens.AppsScreen
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.VozTvTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            VozTvTheme {
                val vm: VozTvViewModel = viewModel()
                val state by vm.uiState.collectAsStateWithLifecycle()
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    vm.onMicPermissionResult(granted)
                }

                // Checa permissão inicial e solicita de forma limpa se ainda não concedida
                LaunchedEffect(Unit) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    vm.onMicPermissionResult(granted)
                }

                // Mantém tela ligada se configurado (ideal para usar o UniTV V10 como central Alexa)
                LaunchedEffect(state.preferences.keepScreenOn) {
                    if (state.preferences.keepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                // Gerencia escuta de voz ao entrar/sair de primeiro plano (economiza RAM/bateria)
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> vm.onAppForegroundChanged(true)
                            Lifecycle.Event.ON_PAUSE -> vm.onAppForegroundChanged(false)
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                // Volta para a aba Assistente ao pressionar Voltar nas abas secundárias
                BackHandler(enabled = state.currentTab != AppTab.ASSISTANT) {
                    vm.selectTab(AppTab.ASSISTANT)
                }

                TvAmbientScaffold(
                    currentTab = state.currentTab,
                    onSelectTab = vm::selectTab
                ) { isWideScreen ->
                    when (state.currentTab) {
                        AppTab.ASSISTANT -> AssistantScreen(
                            state = state,
                            isWideScreen = isWideScreen,
                            onOrbClick = {
                                if (!state.hasMicPermission) {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    vm.onOrbClicked()
                                }
                            },
                            onRequestMicPermission = {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onSubmitTextCommand = vm::processCommand,
                            onReplayResponse = vm::speakLastResponse,
                            onStopSpeaking = vm::stopSpeaking,
                            onVolumeAdjust = vm::adjustVolumeQuick,
                            onTogglePlayPause = vm::togglePlayPauseQuick,
                            onGoHome = vm::goHomeQuick,
                            onDismissError = vm::dismissError
                        )

                        AppTab.APPS -> AppsScreen(
                            apps = state.installedApps,
                            isLoading = state.isLoadingApps,
                            searchQuery = state.appSearchQuery,
                            onSearchChange = vm::updateAppSearchQuery,
                            onRefresh = vm::refreshInstalledApps,
                            onLaunchApp = vm::launchInstalledApp
                        )

                        AppTab.HISTORY -> HistoryScreen(
                            history = state.history,
                            onRepeatCommand = { cmd ->
                                vm.selectTab(AppTab.ASSISTANT)
                                vm.processCommand(cmd)
                            },
                            onClearHistory = vm::clearHistory
                        )

                        AppTab.SETTINGS -> SettingsScreen(
                            preferences = state.preferences,
                            isTtsReady = state.isTtsReady,
                            isPtBrVoiceAvailable = state.isPtBrVoiceAvailable,
                            hardwareInfo = state.hardwareInfo,
                            onWakeListeningChange = vm::setWakeListeningEnabled,
                            onWakePhraseChange = vm::setWakePhrase,
                            onTtsEnabledChange = vm::setTtsEnabled,
                            onTtsRateChange = vm::setTtsSpeechRate,
                            onTtsPitchChange = vm::setTtsPitch,
                            onKeepScreenOnChange = vm::setKeepScreenOn,
                            onTestVoice = vm::testPortugueseVoice
                        )
                    }
                }
            }
        }
    }
}
