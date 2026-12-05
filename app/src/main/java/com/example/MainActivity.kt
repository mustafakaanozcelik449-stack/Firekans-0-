package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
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
import com.example.ui.NativeGameHud
import com.example.ui.NativeGlSurfaceContainer
import com.example.ui.TrailerScreen
import com.example.ui.WaitingLobbyOverlay
import com.example.ui.theme.AlarmCrimson
import com.example.ui.theme.BioAmber
import com.example.ui.theme.BunkerSteel
import com.example.ui.theme.FrekansZeroTheme
import com.example.ui.theme.ObsidianBunker
import com.example.ui.theme.PhosphorGreen
import com.example.data.GoogleAuthHelper
import com.example.viewmodel.GameViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.credentials.CredentialManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
  val listener = FirebaseAuth.AuthStateListener { auth -> trySend(auth.currentUser) }
  addAuthStateListener(listener)
  awaitClose { removeAuthStateListener(listener) }
}

private const val APP_CHECK_TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private fun configureAppCheck(context: Context, intent: Intent?) {
  try {
    if (FirebaseApp.getApps(context).isEmpty()) {
      FirebaseApp.initializeApp(context)
    }
    if (BuildConfig.DEBUG) {
      val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
      if (!debugToken.isNullOrEmpty()) {
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
          "$DEBUG_STORE_PREFIX$persistenceKey",
          Context.MODE_PRIVATE,
        )
        prefs.edit()
          .putString(DEBUG_SECRET_KEY, debugToken)
          .commit()
        Log.d(APP_CHECK_TAG, "App Check debug secret configured successfully.")
      } else {
        Log.w(APP_CHECK_TAG, "No debug token found in Intent extra.")
      }
      FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance(),
      )
      Log.d(APP_CHECK_TAG, "DebugAppCheckProviderFactory installed.")
    } else {
      val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
      if (resId != 0) {
        val siteKey = context.getString(resId)
        if (siteKey.isNotBlank()) {
          FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            RecaptchaAppCheckProviderFactory.getInstance(siteKey),
          )
          Log.d(APP_CHECK_TAG, "RecaptchaAppCheckProviderFactory installed.")
        } else {
          Log.e(APP_CHECK_TAG, "recaptcha_site_key resource string is blank.")
        }
      } else {
        Log.e(APP_CHECK_TAG, "recaptcha_site_key string resource not found in package.")
      }
    }
  } catch (e: Exception) {
    Log.e(APP_CHECK_TAG, "Failed to initialize Firebase App Check", e)
  }
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)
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
        val activeEngine by gameViewModel.activeEngine.collectAsStateWithLifecycle()
        val activeAchievementToast by
          gameViewModel.activeAchievementToast.collectAsStateWithLifecycle()
        val onlineUseFirebase by gameViewModel.onlineUseFirebase.collectAsStateWithLifecycle()
        val firebaseAuth = remember { runCatching { Firebase.auth }.getOrNull() }
        val firebaseUserFlow = remember(firebaseAuth) { firebaseAuth?.authStateFlow() ?: flowOf(null) }
        val firebaseUser by
          firebaseUserFlow.collectAsStateWithLifecycle(
            initialValue = firebaseAuth?.currentUser
          )
        val context = LocalContext.current
        val appScope = rememberCoroutineScope()
        val credentialManager = remember(context) { runCatching { CredentialManager.create(context) }.getOrNull() }
        var pendingMicLaunchAction by remember { mutableStateOf<(() -> Unit)?>(null) }

        val micPermissionLauncher =
          rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            gameViewModel.updateMicPermission(granted)
            val pending = pendingMicLaunchAction
            pendingMicLaunchAction = null
            pending?.invoke()
          }

        val launchWithOptionalMicPrompt: (() -> Unit) -> Unit = { launchAction ->
          if (!hasMicPermission && settings.micEnabled) {
            pendingMicLaunchAction = launchAction
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
          } else {
            launchAction()
          }
        }

        LaunchedEffect(Unit) {
          val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
              PackageManager.PERMISSION_GRANTED
          gameViewModel.updateMicPermission(granted)
          GoogleAuthHelper.attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
              gameViewModel.syncGoogleAccount(firebaseAuth?.currentUser?.displayName)
            },
            onUnauthenticated = {},
            scope = appScope,
          )
        }

        val keepAwake = screenState is ScreenState.SessionActive || screenState is ScreenState.Trailer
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
            activeEngine?.let { engine ->
              key(engine) {
                NativeGlSurfaceContainer(
                  engine = engine,
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }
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
                    } else if (firebaseUser == null && settings.activeUsername == null && !settings.isGuest) {
                      AuthScreen(
                        authError = authError,
                        authBusy = authBusy,
                        onClearError = gameViewModel::clearAuthError,
                        onLogin = gameViewModel::login,
                        onRegister = gameViewModel::register,
                        onContinueAsGuest = gameViewModel::continueAsGuest,
                        onGoogleSignInSuccess = {
                          gameViewModel.syncGoogleAccount(firebaseAuth?.currentUser?.displayName)
                        },
                      )
                    } else {
                      key(firebaseUser?.uid ?: "local") {
                        LobbyScreen(
                          settings = settings,
                          hasMicPermission = hasMicPermission,
                          isGoogleSignedIn = firebaseUser != null,
                          googleUserName = firebaseUser?.displayName,
                          onlineUseFirebase = onlineUseFirebase,
                          onToggleOnlineUseFirebase = gameViewModel::setOnlineUseFirebase,
                          onGoogleSignInSuccess = {
                            gameViewModel.syncGoogleAccount(firebaseAuth?.currentUser?.displayName)
                          },
                          onRequestMicPermission = {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                          },
                          onPlayerNameChange = gameViewModel::updatePlayerName,
                          onSensitivityChange = gameViewModel::updateLookSensitivity,
                          onMicDefaultChange = gameViewModel::updateMicDefault,
                          onOrientationModeChange = gameViewModel::updateOrientationMode,
                          onPerformanceModeChange = gameViewModel::togglePerformanceMode,
                          onAudioModeChange = gameViewModel::updateAudioMode,
                          onMasterVolumeChange = gameViewModel::updateMasterVolume,
                          onVibrationChange = gameViewModel::updateVibrationEnabled,
                          onVibrationIntensityChange = gameViewModel::updateVibrationIntensity,
                          onDifficultyChange = gameViewModel::updateDifficulty,
                          onAbsurdModeChange = gameViewModel::updateAbsurdMode,
                          onSelectGraphicsPreset = gameViewModel::applyGraphicsPreset,
                          onUpdateGraphics = gameViewModel::updateGraphicsSettings,
                          onResumeSaved = gameViewModel::resumeSavedSolo,
                          onDeleteSaved = gameViewModel::clearSavedSolo,
                          onLogout = {
                            GoogleAuthHelper.signOut(
                              credentialManager = credentialManager,
                              scope = appScope,
                              beforeSignOut = { gameViewModel.logout() },
                            )
                          },
                          onStartOffline = gameViewModel::startOfflineSolo,
                          onStartElevatorHub = {
                            launchWithOptionalMicPrompt { gameViewModel.startElevatorHub() }
                          },
                          onStartQuickMatch = {
                            launchWithOptionalMicPrompt { gameViewModel.startQuickMatch() }
                          },
                          onCreateRoom = {
                            launchWithOptionalMicPrompt { gameViewModel.createPrivateRoom() }
                          },
                          onJoinRoom = { code ->
                            launchWithOptionalMicPrompt { gameViewModel.joinPrivateRoom(code) }
                          },
                          onOpenTrailerStudio = gameViewModel::openTrailerStudio,
                        )
                      }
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
                        activeEngine?.let { engine ->
                          NativeGameHud(
                            engine = engine,
                            modifier = Modifier.fillMaxSize(),
                          )
                        }
                        InGameTopOverlay(
                          session = state,
                          settings = settings,
                          micMuted = micMuted,
                          onToggleMic = gameViewModel::toggleMic,
                          onSensitivityChange = gameViewModel::updateLookSensitivity,
                          onMicDefaultChange = gameViewModel::updateMicDefault,
                          onOrientationModeChange = gameViewModel::updateOrientationMode,
                          onPerformanceModeChange = gameViewModel::togglePerformanceMode,
                          onAudioModeChange = gameViewModel::updateAudioMode,
                          onMasterVolumeChange = gameViewModel::updateMasterVolume,
                          onVibrationChange = gameViewModel::updateVibrationEnabled,
                          onVibrationIntensityChange = gameViewModel::updateVibrationIntensity,
                          onDifficultyChange = gameViewModel::updateDifficulty,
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

                  is ScreenState.Trailer -> {
                    TrailerScreen(
                      onBack = gameViewModel::closeTrailerStudio,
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
