package com.example

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.GamePhase
import com.example.model.OrientationFixMode
import com.example.model.ScreenState
import com.example.ui.AchievementUnlockToastOverlay
import com.example.ui.AuthScreen
import com.example.ui.EvacuationKeypadDialog
import com.example.ui.GameResultScreen
import com.example.ui.InGameTopOverlay
import com.example.ui.LobbyScreen
import com.example.ui.WaitingLobbyOverlay
import com.example.ui.theme.AlarmCrimson
import com.example.ui.theme.BioAmber
import com.example.ui.theme.BunkerSteel
import com.example.ui.theme.FrekansZeroTheme
import com.example.ui.theme.ObsidianBunker
import com.example.ui.theme.PhosphorGreen
import com.example.viewmodel.GameViewModel
import com.example.webview.GameWebViewContainer
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Try system/sensor landscape first; if device refuses to rotate, VirtualLandscapeContainer engages automatically.
    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#07090B")),
      navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#07090B")),
    )
    setContent {
      FrekansZeroTheme {
        val gameViewModel: GameViewModel = viewModel()
        val screenState by gameViewModel.screenState.collectAsStateWithLifecycle()
        val settings by gameViewModel.settings.collectAsStateWithLifecycle()
        val hasMicPermission by gameViewModel.hasMicPermission.collectAsStateWithLifecycle()
        val micMuted by gameViewModel.micMuted.collectAsStateWithLifecycle()
        val engineError by gameViewModel.engineError.collectAsStateWithLifecycle()
        val authError by gameViewModel.authError.collectAsStateWithLifecycle()
        val authBusy by gameViewModel.authBusy.collectAsStateWithLifecycle()
        val activeAchievementToast by
          gameViewModel.activeAchievementToast.collectAsStateWithLifecycle()
        val context = LocalContext.current

        val micPermissionLauncher =
          rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            gameViewModel.updateMicPermission(granted)
          }

        LaunchedEffect(Unit) {
          val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
              PackageManager.PERMISSION_GRANTED
          gameViewModel.updateMicPermission(granted)
        }

        val keepAwake = screenState is ScreenState.SessionActive
        DisposableEffect(keepAwake) {
          if (keepAwake) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
          } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
          }
          onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }

        var orientationGraceElapsed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
          requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
          delay(420L)
          orientationGraceElapsed = true
        }

        LaunchedEffect(settings.orientationMode) {
          if (settings.orientationMode != OrientationFixMode.VIRTUAL_LANDSCAPE_90) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
          }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(ObsidianBunker)) {
          val isSystemPortrait = maxHeight > maxWidth
          val waitingForInitialRotation =
            !orientationGraceElapsed &&
              isSystemPortrait &&
              settings.orientationMode == OrientationFixMode.AUTO

          val virtualLandscape =
            when (settings.orientationMode) {
              OrientationFixMode.AUTO -> orientationGraceElapsed && isSystemPortrait
              OrientationFixMode.SYSTEM_LANDSCAPE -> false
              OrientationFixMode.VIRTUAL_LANDSCAPE_90 -> isSystemPortrait
            }

          var showVirtualNotice by remember { mutableStateOf(false) }
          LaunchedEffect(virtualLandscape) {
            gameViewModel.notifyVirtualLandscapeActive(virtualLandscape)
            if (virtualLandscape) {
              showVirtualNotice = true
              delay(3200L)
              showVirtualNotice = false
            } else {
              showVirtualNotice = false
            }
          }

          if (screenState is ScreenState.SessionActive) {
            GameWebViewContainer(
              viewModel = gameViewModel,
              modifier = Modifier.fillMaxSize(),
            )
          }

          if (waitingForInitialRotation) {
            Box(
              modifier = Modifier.fillMaxSize().background(ObsidianBunker),
              contentAlignment = Alignment.Center,
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                CircularProgressIndicator(color = PhosphorGreen)
                Text(
                  text = "Ekran yatay moda ayarlanıyor...",
                  style = MaterialTheme.typography.labelLarge,
                  color = PhosphorGreen,
                )
              }
            }
          } else {
            VirtualLandscapeContainer(
              enabled = virtualLandscape,
              modifier = Modifier.fillMaxSize(),
            ) {
              Box(modifier = Modifier.fillMaxSize()) {
                when (val state = screenState) {
                  is ScreenState.Lobby -> {
                    if (!settings.authLoaded) {
                      Box(
                        modifier = Modifier.fillMaxSize().background(ObsidianBunker),
                        contentAlignment = Alignment.Center,
                      ) {
                        CircularProgressIndicator(color = PhosphorGreen)
                      }
                    } else if (settings.activeUsername == null && !settings.isGuest) {
                      AuthScreen(
                        authError = authError,
                        authBusy = authBusy,
                        onClearError = gameViewModel::clearAuthError,
                        onLogin = gameViewModel::login,
                        onRegister = gameViewModel::register,
                        onContinueAsGuest = gameViewModel::continueAsGuest,
                      )
                    } else {
                      LobbyScreen(
                        settings = settings,
                        hasMicPermission = hasMicPermission,
                        onRequestMicPermission = {
                          micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onPlayerNameChange = gameViewModel::updatePlayerName,
                        onSensitivityChange = gameViewModel::updateLookSensitivity,
                        onMicDefaultChange = gameViewModel::updateMicDefault,
                        onOrientationModeChange = gameViewModel::updateOrientationMode,
                        onSelectGraphicsPreset = gameViewModel::applyGraphicsPreset,
                        onUpdateGraphics = gameViewModel::updateGraphicsSettings,
                        onResumeSaved = gameViewModel::resumeSavedSolo,
                        onDeleteSaved = gameViewModel::clearSavedSolo,
                        onLogout = gameViewModel::logout,
                        onStartOffline = gameViewModel::startOfflineSolo,
                        onStartQuickMatch = {
                          if (!hasMicPermission && settings.micEnabled) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                          }
                          gameViewModel.startQuickMatch()
                        },
                        onCreateRoom = {
                          if (!hasMicPermission && settings.micEnabled) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                          }
                          gameViewModel.createPrivateRoom()
                        },
                        onJoinRoom = { code ->
                          if (!hasMicPermission && settings.micEnabled) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                          }
                          gameViewModel.joinPrivateRoom(code)
                        },
                      )
                    }
                  }

                  is ScreenState.SessionActive -> {
                    BackHandler { gameViewModel.saveAndLeaveSession() }
                    Box(modifier = Modifier.fillMaxSize()) {
                      if (state.phase == GamePhase.WAITING_LOBBY) {
                        WaitingLobbyOverlay(
                          session = state,
                          micMuted = micMuted,
                          onToggleMic = gameViewModel::toggleMic,
                          onHostStartMatch = gameViewModel::hostStartMatch,
                          onLeave = gameViewModel::leaveSession,
                        )
                      } else {
                        InGameTopOverlay(
                          session = state,
                          settings = settings,
                          micMuted = micMuted,
                          onToggleMic = gameViewModel::toggleMic,
                          onSensitivityChange = gameViewModel::updateLookSensitivity,
                          onMicDefaultChange = gameViewModel::updateMicDefault,
                          onOrientationModeChange = gameViewModel::updateOrientationMode,
                          onSelectGraphicsPreset = gameViewModel::applyGraphicsPreset,
                          onUpdateGraphics = gameViewModel::updateGraphicsSettings,
                          onSaveProgress = gameViewModel::saveCurrentSoloGame,
                          onSaveAndLeave = gameViewModel::saveAndLeaveSession,
                          onLeave = gameViewModel::leaveSession,
                        )
                      }

                      if (state.telemetry.keypadOpen) {
                        EvacuationKeypadDialog(
                          discoveredDigits = state.telemetry.discoveredDigits,
                          onSubmitCode = gameViewModel::submitKeypadCode,
                          onDismiss = gameViewModel::closeKeypad,
                        )
                      }

                      engineError?.let { errorMsg ->
                        Box(
                          modifier =
                            Modifier.fillMaxSize()
                              .background(ObsidianBunker.copy(alpha = 0.92f))
                              .padding(24.dp),
                          contentAlignment = Alignment.Center,
                        ) {
                          Card(
                            colors = CardDefaults.cardColors(containerColor = BunkerSteel),
                            border = BorderStroke(1.dp, AlarmCrimson),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                          ) {
                            Column(
                              modifier = Modifier.padding(20.dp),
                              verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                              Text(
                                "3D MOTOR HATASI",
                                style = MaterialTheme.typography.titleMedium,
                                color = AlarmCrimson,
                              )
                              Text(errorMsg, style = MaterialTheme.typography.bodyMedium)
                              Button(
                                onClick = gameViewModel::leaveSession,
                                colors = ButtonDefaults.buttonColors(containerColor = AlarmCrimson),
                              ) {
                                Text("ANA MENÜYE DÖN")
                              }
                            }
                          }
                        }
                      }
                    }
                  }

                  is ScreenState.Result -> {
                    BackHandler { gameViewModel.leaveSession() }
                    GameResultScreen(
                      result = state.result,
                      onReplay = { gameViewModel.replayLastMode(state.result.mode) },
                      onBackToMenu = gameViewModel::leaveSession,
                    )
                  }
                }

                if (showVirtualNotice) {
                  Surface(
                    color = BunkerSteel.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, BioAmber.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(20.dp),
                    modifier =
                      Modifier.align(Alignment.TopCenter)
                        .padding(top = 12.dp),
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Icon(
                        imageVector = Icons.Default.ScreenRotation,
                        contentDescription = null,
                        tint = BioAmber,
                        modifier = Modifier.size(16.dp),
                      )
                      Text(
                        text = "Sensör Koruması: Sanal Yatay Mod Aktif (90°)",
                        style = MaterialTheme.typography.labelSmall,
                        color = BioAmber,
                      )
                    }
                  }
                }

                AchievementUnlockToastOverlay(
                  achievement = activeAchievementToast,
                  modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

/**
 * When the device fails to rotate into landscape (e.g., locked portrait or broken gyro),
 * rotates the entire Compose layout 90 degrees clockwise so the game stays playable horizontally.
 */
@Composable
private fun VirtualLandscapeContainer(
  enabled: Boolean,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  if (!enabled) {
    Box(modifier = modifier) { content() }
    return
  }

  Box(
    modifier =
      modifier
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .layout { measurable, constraints ->
          val placeable =
            measurable.measure(
              constraints.copy(
                minWidth = constraints.minHeight,
                maxWidth = constraints.maxHeight,
                minHeight = constraints.minWidth,
                maxHeight = constraints.maxWidth,
              )
            )
          layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeWithLayer(
              x = (constraints.maxWidth - placeable.width) / 2,
              y = (constraints.maxHeight - placeable.height) / 2,
            ) {
              rotationZ = 90f
            }
          }
        },
  ) {
    content()
  }
}
