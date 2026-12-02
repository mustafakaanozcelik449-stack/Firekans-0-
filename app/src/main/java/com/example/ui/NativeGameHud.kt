package com.example.ui

import android.opengl.GLSurfaceView
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gles.cinematics.CinematicType
import com.example.gles.engine.LgsQuizState
import com.example.gles.engine.NativeGameEngine
import com.example.gles.engine.NativeHudState
import com.example.gles.engine.NativeMinimapSnapshot
import com.example.gles.world.StationMap
import com.example.ui.theme.AlarmCrimson
import com.example.ui.theme.BioAmber
import com.example.ui.theme.BunkerBorder
import com.example.ui.theme.BunkerSteel
import com.example.ui.theme.ObsidianBunker
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.TelemetryMuted
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private val CyanTaser = Color(0xFF00E5FF)
private val UvViolet = Color(0xFFB388FF)

@Composable
fun NativeGlSurfaceContainer(
  engine: NativeGameEngine,
  modifier: Modifier = Modifier,
) {
  val lifecycleOwner = LocalLifecycleOwner.current
  val glViewRef = remember(engine) { arrayOfNulls<GLSurfaceView>(1) }

  DisposableEffect(lifecycleOwner, engine) {
    val obs = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          runCatching { glViewRef[0]?.onResume() }
          engine.setPaused(false)
        }
        Lifecycle.Event.ON_PAUSE -> {
          engine.setPaused(true)
          engine.saveCheckpointNow()
          runCatching { glViewRef[0]?.onPause() }
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(obs)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(obs)
      runCatching { glViewRef[0]?.onPause() }
      glViewRef[0] = null
    }
  }

  AndroidView(
    factory = { ctx ->
      GLSurfaceView(ctx).apply {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(ResilientEglConfigChooser())
        preserveEGLContextOnPause = true
        setRenderer(engine.glRenderer)
        renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        glViewRef[0] = this
      }
    },
    modifier = modifier.fillMaxSize(),
  )
}

private class ResilientEglConfigChooser : GLSurfaceView.EGLConfigChooser {
  override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
    val candidates = listOf(
      intArrayOf(
        EGL10.EGL_RED_SIZE, 8,
        EGL10.EGL_GREEN_SIZE, 8,
        EGL10.EGL_BLUE_SIZE, 8,
        EGL10.EGL_ALPHA_SIZE, 8,
        EGL10.EGL_DEPTH_SIZE, 24,
        EGL10.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT_KHR
        EGL10.EGL_NONE,
      ),
      intArrayOf(
        EGL10.EGL_RED_SIZE, 8,
        EGL10.EGL_GREEN_SIZE, 8,
        EGL10.EGL_BLUE_SIZE, 8,
        EGL10.EGL_ALPHA_SIZE, 8,
        EGL10.EGL_DEPTH_SIZE, 16,
        EGL10.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT_KHR (16-bit depth for budget GPUs)
        EGL10.EGL_NONE,
      ),
      intArrayOf(
        EGL10.EGL_RED_SIZE, 5,
        EGL10.EGL_GREEN_SIZE, 6,
        EGL10.EGL_BLUE_SIZE, 5,
        EGL10.EGL_DEPTH_SIZE, 16,
        EGL10.EGL_RENDERABLE_TYPE, 0x0040,
        EGL10.EGL_NONE,
      ),
      intArrayOf(
        EGL10.EGL_RED_SIZE, 8,
        EGL10.EGL_GREEN_SIZE, 8,
        EGL10.EGL_BLUE_SIZE, 8,
        EGL10.EGL_ALPHA_SIZE, 8,
        EGL10.EGL_DEPTH_SIZE, 16,
        EGL10.EGL_RENDERABLE_TYPE, 4, // EGL_OPENGL_ES2_BIT
        EGL10.EGL_NONE,
      ),
      intArrayOf(
        EGL10.EGL_RED_SIZE, 5,
        EGL10.EGL_GREEN_SIZE, 6,
        EGL10.EGL_BLUE_SIZE, 5,
        EGL10.EGL_DEPTH_SIZE, 16,
        EGL10.EGL_RENDERABLE_TYPE, 4,
        EGL10.EGL_NONE,
      ),
      intArrayOf(
        EGL10.EGL_DEPTH_SIZE, 16,
        EGL10.EGL_NONE,
      ),
      intArrayOf(EGL10.EGL_NONE),
    )

    val numConfig = IntArray(1)
    val configs = arrayOfNulls<EGLConfig>(1)
    for (spec in candidates) {
      numConfig[0] = 0
      configs[0] = null
      if (egl.eglChooseConfig(display, spec, configs, 1, numConfig) &&
        numConfig[0] > 0 &&
        configs[0] != null
      ) {
        return configs[0]!!
      }
    }
    throw IllegalArgumentException("Uygun OpenGL ES yapılandırması bulunamadı")
  }
}

@Composable
fun NativeGameHud(
  engine: NativeGameEngine,
  modifier: Modifier = Modifier,
) {
  val hud by engine.hudState.collectAsStateWithLifecycle()

  Box(modifier = modifier.fillMaxSize()) {
    // 1. Atmospheric Vignettes (Low Sanity, Damage Flash, Jumpscare, Locker Hiding, Diva Disco)
    AtmosphericScreenVignette(hud)

    // 2. Active Gameplay Layer (Look Zone, Crosshair, Stats, Radar, Touch Controls)
    val quizActive = hud.lgsQuiz?.active == true
    if (!hud.cinematic.active && !hud.keypadOpen && !hud.inventoryOpen && !quizActive) {
      // Right-half multi-touch camera look pad (sits underneath buttons so controls stay responsive)
      Box(
        modifier = Modifier
          .align(Alignment.CenterEnd)
          .fillMaxWidth(0.58f)
          .fillMaxHeight()
          .pointerInput(engine) {
            awaitPointerEventScope {
              while (true) {
                val event = awaitPointerEvent()
                for (change in event.changes) {
                  if (change.pressed) {
                    val d = change.positionChange()
                    if (d.x != 0f || d.y != 0f) {
                      engine.addLookDelta(d.x, d.y)
                      change.consume()
                    }
                  }
                }
              }
            }
          }
      )

      // Center Crosshair
      Box(
        modifier = Modifier.align(Alignment.Center),
        contentAlignment = Alignment.Center,
      ) {
        val dotColor = when {
          hud.interactPrompt != null -> PhosphorGreen
          hud.uvMode -> UvViolet
          else -> Color.White.copy(alpha = 0.65f)
        }
        Box(
          modifier = Modifier
            .size(if (hud.interactPrompt != null) 10.dp else 5.dp)
            .background(dotColor, CircleShape)
            .border(1.dp, Color.Black.copy(alpha = 0.6f), CircleShape)
        )
      }

      // Left Tactical Stack: Elevator Hub Overview OR Match Mission, Vitals, Mini-Map, Companion
      Column(
        modifier = Modifier
          .align(Alignment.TopStart)
          .statusBarsPadding()
          .padding(start = 12.dp, top = 56.dp)
          .widthIn(max = 260.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (hud.isElevatorHub) {
          ElevatorHubLeftPanel(hud)
        } else {
          MissionAndVitalsPanel(hud)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            BunkerMiniMap(hud.minimap)
            if (hud.companion.active) {
              CompanionStatusCard(hud)
            }
          }
        }
      }

      // Mimicry, Elevator Boarding & Status Banners (Top-Center below header)
      Column(
        modifier = Modifier
          .align(Alignment.TopCenter)
          .statusBarsPadding()
          .padding(top = 58.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (hud.isElevatorHub) {
          hud.activeElevator?.let { activeElev ->
            val elevColor = Color(activeElev.accentHex or 0xFF000000.toInt())
            Surface(
              color = ObsidianBunker.copy(alpha = 0.90f),
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.4.dp, elevColor),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Text(
                  text = "${activeElev.label} (${activeElev.occupantCount}/${activeElev.capacity})",
                  style = MaterialTheme.typography.labelLarge,
                  color = elevColor,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text =
                    if (activeElev.isLaunching) "KAPILAR KAPANIYOR — İSTASYONA İNİLİYOR!"
                    else if (activeElev.countdownSec > 0) "KALKIŞA ${activeElev.countdownSec} SN • ${if (activeElev.isController) "LİDER SENSİN" else "HAZIR"}"
                    else "ASANSÖR KABİNİNE GİRDİN",
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White,
                )
              }
            }
          }
        }
        if (hud.isMimicking) {
          Surface(
            color = AlarmCrimson.copy(alpha = 0.90f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(Icons.Default.Warning, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
              Text(
                text = "TAKLİT SİNYALİ: ${hud.mimicSpeakerName} (?)",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
        if (hud.statusBanner.isNotBlank()) {
          Surface(
            color = ObsidianBunker.copy(alpha = 0.84f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, PhosphorGreen.copy(alpha = 0.65f)),
          ) {
            Text(
              text = hud.statusBanner,
              style = MaterialTheme.typography.labelMedium,
              color = PhosphorGreen,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            )
          }
        }
      }

      // Interactive Prompt Card (Bottom Center)
      hud.interactPrompt?.let { prompt ->
        Surface(
          onClick = { engine.interact() },
          color = ObsidianBunker.copy(alpha = 0.88f),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.4.dp, PhosphorGreen),
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = 86.dp)
            .testTag("hud_interact_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Default.TouchApp, contentDescription = prompt.actionLabel, tint = PhosphorGreen)
            Column {
              Text(
                text = "[${prompt.actionLabel}] ${prompt.title}",
                style = MaterialTheme.typography.labelLarge,
                color = PhosphorGreen,
                fontWeight = FontWeight.Bold,
              )
              if (prompt.subtitle.isNotBlank()) {
                Text(
                  text = prompt.subtitle,
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White.copy(alpha = 0.82f),
                )
              }
            }
          }
        }
      }

      // Bottom-Center Subtitle Caption
      hud.subtitle?.let { sub ->
        Surface(
          color = ObsidianBunker.copy(alpha = 0.82f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, Color(sub.accentHex or 0xFF000000.toInt()).copy(alpha = 0.65f)),
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = 18.dp, start = 140.dp, end = 180.dp),
        ) {
          Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
            Text(
              text = sub.speaker,
              style = MaterialTheme.typography.labelSmall,
              color = Color(sub.accentHex or 0xFF000000.toInt()),
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = sub.text,
              style = MaterialTheme.typography.bodySmall,
              color = Color.White,
            )
          }
        }
      }

      // Left Virtual Movement Joystick
      VirtualMoveJoystick(
        modifier = Modifier
          .align(Alignment.BottomStart)
          .navigationBarsPadding()
          .padding(start = 18.dp, bottom = 18.dp),
        onMove = { mx, my -> engine.setJoystick(mx, my) },
      )

      // Right Tactical Action Buttons
      TacticalActionCluster(
        hud = hud,
        onToggleFlashlight = engine::toggleFlashlight,
        onToggleUv = engine::toggleUvMode,
        onToggleSprint = engine::toggleSprint,
        onToggleCrouch = engine::toggleCrouch,
        onThrowFlare = engine::throwFlare,
        onFireTaser = engine::fireTaser,
        onThrowKalemlik = engine::useKalemlik,
        onThrowMathBook = engine::useMathBook,
        onOpenInventory = { engine.setInventoryOpen(true) },
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .navigationBarsPadding()
          .padding(end = 14.dp, bottom = 14.dp),
      )
    }

    // 3. Cinematics / Dialogue / Grab Struggle Overlay
    if (hud.cinematic.active) {
      CinematicOverlay(
        hud = hud,
        onSkip = engine::skipCutscene,
        onAdvance = engine::advanceDialogue,
        onRecruit = engine::recruitCompanion,
        onDismiss = engine::dismissDialogue,
        onStruggleTap = engine::struggleTap,
      )
    }

    // 4. Tactical Inventory & Blackbox Lore Modal
    if (hud.inventoryOpen) {
      InventoryAndLoreModal(
        hud = hud,
        onUseItem = { key -> engine.useInventoryItem(key) },
        onClose = { engine.setInventoryOpen(false) },
      )
    }

    // 5. Saçmalık Modu: LGS Matematik Sınavı Modal
    hud.lgsQuiz?.takeIf { it.active }?.let { quiz ->
      LgsQuizOverlay(
        quiz = quiz,
        onAnswer = engine::answerLgsQuiz,
      )
    }
  }
}

@Composable
private fun AtmosphericScreenVignette(hud: NativeHudState) {
  if (hud.hiding) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.horizontalGradient(
            listOf(
              Color.Black.copy(alpha = 0.88f),
              Color.Transparent,
              Color.Black.copy(alpha = 0.88f),
            )
          )
        )
    ) {
      Surface(
        color = ObsidianBunker.copy(alpha = 0.82f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BioAmber.copy(alpha = 0.65f)),
        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp),
      ) {
        Text(
          text = "DOLAPTA SAKLANIYORSUN — Sessiz Kal",
          style = MaterialTheme.typography.labelMedium,
          color = BioAmber,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
      }
    }
  }

  val flashAlpha = maxOf(hud.damageFlash, hud.jumpscareFlash)
  if (flashAlpha > 0.02f) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(AlarmCrimson.copy(alpha = (flashAlpha * 0.42f).coerceIn(0f, 0.55f)))
    )
  }

  if (hud.absurdMode && hud.absurdDiscoFlash > 0.02f) {
    val discoAlpha = (hud.absurdDiscoFlash * 0.30f).coerceIn(0f, 0.32f)
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.linearGradient(
            listOf(
              Color(0xFFE040FB).copy(alpha = discoAlpha),
              Color(0xFF00E5FF).copy(alpha = discoAlpha * 0.7f),
              Color(0xFFFFD600).copy(alpha = discoAlpha * 0.6f),
            )
          )
        )
    )
  }

  if (hud.sanity < 45) {
    val ratio = ((45 - hud.sanity) / 45f).coerceIn(0f, 1f)
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.radialGradient(
            listOf(Color.Transparent, Color.Black.copy(alpha = ratio * 0.55f))
          )
        )
    )
  }
}

@Composable
private fun ElevatorHubLeftPanel(hud: NativeHudState) {
  Surface(
    color = ObsidianBunker.copy(alpha = 0.80f),
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, CyanTaser.copy(alpha = 0.65f)),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "MERKEZ ASANSÖR İSTASYONU",
          style = MaterialTheme.typography.labelSmall,
          color = CyanTaser,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
        if (hud.showFpsCounter) {
          Text(
            text = "${hud.fps} FPS",
            style = MaterialTheme.typography.labelSmall,
            color = TelemetryMuted,
          )
        }
      }
      Text(
        text = "${hud.players.size} operatör çevrimiçi • Bir kabine yürü",
        style = MaterialTheme.typography.labelSmall,
        color = Color.White.copy(alpha = 0.82f),
        fontSize = 10.sp,
      )
      if (hud.absurdMode) {
        Surface(
          color = Color(0xFFE040FB).copy(alpha = 0.22f),
          shape = RoundedCornerShape(6.dp),
          border = BorderStroke(1.dp, Color(0xFFE040FB)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFFFFD600), modifier = Modifier.size(12.dp))
            Text(
              text = "SAÇMALIK MODU AKTİF",
              style = MaterialTheme.typography.labelSmall,
              color = Color(0xFFFFD600),
              fontWeight = FontWeight.Bold,
              fontSize = 10.sp,
            )
          }
        }
      }
      hud.elevators.forEach { elev ->
        val elevAccent = Color(elev.accentHex or 0xFF000000.toInt())
        Surface(
          color = if (elev.localInside) elevAccent.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.35f),
          shape = RoundedCornerShape(6.dp),
          border = BorderStroke(1.dp, if (elev.localInside) elevAccent else BunkerBorder),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "${elev.label} [${elev.occupantCount}/${elev.capacity}]",
              style = MaterialTheme.typography.labelSmall,
              color = if (elev.localInside) elevAccent else Color.White,
              fontWeight = if (elev.localInside) FontWeight.Bold else FontWeight.Normal,
              fontSize = 10.sp,
            )
            val statusText = when {
              elev.isLaunching -> "İNİLİYOR"
              elev.countdownSec > 0 -> "${elev.countdownSec}sn"
              else -> "BOŞ"
            }
            Text(
              text = statusText,
              style = MaterialTheme.typography.labelSmall,
              color = if (elev.isLaunching) BioAmber else if (elev.countdownSec > 0) elevAccent else TelemetryMuted,
              fontWeight = FontWeight.Bold,
              fontSize = 10.sp,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun MissionAndVitalsPanel(hud: NativeHudState) {
  Surface(
    color = ObsidianBunker.copy(alpha = 0.76f),
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, BunkerBorder),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = hud.missionHeadline,
          style = MaterialTheme.typography.labelSmall,
          color = PhosphorGreen,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
        if (hud.showFpsCounter) {
          Text(
            text = "${hud.fps} FPS",
            style = MaterialTheme.typography.labelSmall,
            color = TelemetryMuted,
          )
        }
      }

      if (hud.absurdMode) {
        Surface(
          color = Color(0xFFE040FB).copy(alpha = 0.22f),
          shape = RoundedCornerShape(6.dp),
          border = BorderStroke(1.dp, Color(0xFFE040FB)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFFFFD600), modifier = Modifier.size(12.dp))
            Text(
              text = "SAÇMALIK MODU • KAOS AKTİF",
              style = MaterialTheme.typography.labelSmall,
              color = Color(0xFFFFD600),
              fontWeight = FontWeight.Bold,
              fontSize = 10.sp,
            )
          }
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = "KOD: ${hud.discoveredDigits.joinToString("-")}",
          style = MaterialTheme.typography.labelSmall,
          color = BioAmber,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "SİGORTA: ${hud.fusesInstalled}/3 (El:${hud.fusesCarried})",
          style = MaterialTheme.typography.labelSmall,
          color = Color.White.copy(alpha = 0.85f),
        )
        if (hud.keycardLevel > 0) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(Icons.Default.Key, contentDescription = null, tint = CyanTaser, modifier = Modifier.size(12.dp))
            Text("LV.${hud.keycardLevel}", style = MaterialTheme.typography.labelSmall, color = CyanTaser)
          }
        }
      }

      if (hud.players.size > 1) {
        Text(
          text = buildString {
            append("EKİP: ${hud.players.size}/${hud.maxPlayers}")
            if (hud.assignedMonsterLabel.isNotBlank()) {
              append(" • AI: ${hud.assignedMonsterLabel}")
            }
          },
          style = MaterialTheme.typography.labelSmall,
          color = CyanTaser,
          fontSize = 10.sp,
          fontWeight = FontWeight.SemiBold,
        )
      }

      VitalMiniBar("CAN", hud.health, if (hud.health > 35) PhosphorGreen else AlarmCrimson)
      VitalMiniBar("AKIL", hud.sanity, if (hud.sanity > 40) Color(0xFF64B5F6) else AlarmCrimson)
      VitalMiniBar("PİL", hud.battery, if (hud.battery > 20) BioAmber else AlarmCrimson)
      VitalMiniBar(if (hud.exhausted) "NEFES" else "ENERJİ", hud.stamina, if (hud.exhausted) AlarmCrimson else Color.White.copy(alpha = 0.85f))
    }
  }
}

@Composable
private fun VitalMiniBar(label: String, value: Int, barColor: Color) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = TelemetryMuted,
      modifier = Modifier.width(42.dp),
      fontSize = 10.sp,
    )
    LinearProgressIndicator(
      progress = { (value / 100f).coerceIn(0f, 1f) },
      color = barColor,
      trackColor = Color.White.copy(alpha = 0.12f),
      modifier = Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)),
    )
    Text(
      text = "$value%",
      style = MaterialTheme.typography.labelSmall,
      color = barColor,
      fontSize = 10.sp,
      modifier = Modifier.width(30.dp),
      textAlign = TextAlign.End,
    )
  }
}

@Composable
private fun BunkerMiniMap(snap: NativeMinimapSnapshot) {
  Surface(
    color = ObsidianBunker.copy(alpha = 0.80f),
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, BunkerBorder),
    modifier = Modifier.size(102.dp),
  ) {
    Canvas(modifier = Modifier.fillMaxSize().padding(5.dp)) {
      val rows = StationMap.GRID_ROWS
      val cols = StationMap.GRID_COLS
      val cw = size.width / cols
      val ch = size.height / rows

      for (gz in 0 until rows) {
        for (gx in 0 until cols) {
          val cell = StationMap.STATION_GRID[gz][gx]
          val color = when {
            cell == 1 -> Color(0xFF283743)
            cell == 2 -> Color(0xFF143524)
            cell == 3 && !snap.airlockOpen -> Color(0xFF6B1E1E)
            cell == 3 && snap.airlockOpen -> Color(0xFF298049)
            else -> Color(0xFF0A0F14)
          }
          drawRect(color = color, topLeft = Offset(gx * cw, gz * ch), size = Size(cw + 0.5f, ch + 0.5f))
        }
      }

      fun toMini(wx: Float, wz: Float): Offset {
        val gx = wx / StationMap.CELL_SIZE + StationMap.GRID_CENTER_X + 0.5f
        val gz = wz / StationMap.CELL_SIZE + StationMap.GRID_CENTER_Z + 0.5f
        return Offset((gx * cw).coerceIn(0f, size.width), (gz * ch).coerceIn(0f, size.height))
      }

      for ((fx, fz) in snap.fusePositions) {
        drawCircle(BioAmber, radius = 2.6f, center = toMini(fx, fz))
      }
      for ((nx, nz) in snap.npcPositions) {
        drawCircle(CyanTaser, radius = 2.6f, center = toMini(nx, nz))
      }
      for ((mx, mz) in snap.monsterPositions) {
        if (hypot(mx - snap.playerX, mz - snap.playerZ) < 16f || snap.serverActive) {
          drawCircle(AlarmCrimson, radius = 3.2f, center = toMini(mx, mz))
        }
      }

      val pPos = toMini(snap.playerX, snap.playerZ)
      val fwdX = -sin(snap.playerYaw)
      val fwdZ = -cos(snap.playerYaw)
      drawLine(
        color = PhosphorGreen,
        start = pPos,
        end = Offset(pPos.x + fwdX * 9f, pPos.y + fwdZ * 9f),
        strokeWidth = 2f,
      )
      drawCircle(PhosphorGreen, radius = 3.6f, center = pPos)
    }
  }
}

@Composable
private fun CompanionStatusCard(hud: NativeHudState) {
  Surface(
    color = ObsidianBunker.copy(alpha = 0.80f),
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, CyanTaser.copy(alpha = 0.65f)),
    modifier = Modifier.width(126.dp),
  ) {
    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        text = hud.companion.name,
        style = MaterialTheme.typography.labelSmall,
        color = CyanTaser,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = "${hud.companion.state} • ${hud.companion.combatRemainingSec}sn",
        style = MaterialTheme.typography.labelSmall,
        color = Color.White.copy(alpha = 0.8f),
        fontSize = 10.sp,
      )
      LinearProgressIndicator(
        progress = { (hud.companion.hp / 100f).coerceIn(0f, 1f) },
        color = PhosphorGreen,
        trackColor = Color.White.copy(alpha = 0.14f),
        modifier = Modifier.fillMaxWidth().height(4.dp),
      )
    }
  }
}

@Composable
private fun VirtualMoveJoystick(
  modifier: Modifier = Modifier,
  onMove: (Float, Float) -> Unit,
) {
  val sizeDp = 128.dp
  val radiusPx = with(LocalDensity.current) { 44.dp.toPx() }
  var knobX by remember { mutableFloatStateOf(0f) }
  var knobY by remember { mutableFloatStateOf(0f) }

  Box(
    modifier = modifier
      .size(sizeDp)
      .background(ObsidianBunker.copy(alpha = 0.48f), CircleShape)
      .border(1.5.dp, PhosphorGreen.copy(alpha = 0.45f), CircleShape)
      .pointerInput(Unit) {
        detectDragGestures(
          onDragEnd = {
            knobX = 0f; knobY = 0f
            onMove(0f, 0f)
          },
          onDragCancel = {
            knobX = 0f; knobY = 0f
            onMove(0f, 0f)
          },
          onDrag = { change, dragAmount ->
            change.consume()
            val nx = knobX + dragAmount.x
            val ny = knobY + dragAmount.y
            val dist = hypot(nx, ny)
            if (dist > radiusPx) {
              knobX = (nx / dist) * radiusPx
              knobY = (ny / dist) * radiusPx
            } else {
              knobX = nx
              knobY = ny
            }
            onMove((knobX / radiusPx).coerceIn(-1f, 1f), (-knobY / radiusPx).coerceIn(-1f, 1f))
          },
        )
      },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = Modifier
        .offset { IntOffset(knobX.roundToInt(), knobY.roundToInt()) }
        .size(48.dp)
        .background(PhosphorGreen.copy(alpha = 0.35f), CircleShape)
        .border(1.5.dp, PhosphorGreen, CircleShape)
    )
  }
}

@Composable
private fun TacticalActionCluster(
  hud: NativeHudState,
  onToggleFlashlight: () -> Unit,
  onToggleUv: () -> Unit,
  onToggleSprint: () -> Unit,
  onToggleCrouch: () -> Unit,
  onThrowFlare: () -> Unit,
  onFireTaser: () -> Unit,
  onThrowKalemlik: () -> Unit,
  onThrowMathBook: () -> Unit,
  onOpenInventory: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    horizontalAlignment = Alignment.End,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (hud.absurdMode) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TacticalCircleBtn(
          icon = Icons.Default.Edit,
          label = "KALEM:${hud.kalemlikCount}",
          active = hud.kalemlikCount > 0,
          accent = Color(0xFFFFD600),
          tag = "hud_kalemlik_button",
          onClick = onThrowKalemlik,
        )
        TacticalCircleBtn(
          icon = Icons.Default.Calculate,
          label = "LGS:${hud.mathBookCount}",
          active = hud.mathBookCount > 0,
          accent = Color(0xFFFF5252),
          tag = "hud_mathbook_button",
          onClick = onThrowMathBook,
        )
      }
    }
    if (!hud.isElevatorHub) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TacticalCircleBtn(
          icon = Icons.Default.Flare,
          label = "${hud.inventory.flare}",
          active = hud.inventory.flare > 0,
          accent = Color(0xFFFF6E40),
          tag = "hud_flare_button",
          onClick = onThrowFlare,
        )
        TacticalCircleBtn(
          icon = Icons.Default.Bolt,
          label = "${hud.inventory.taser}",
          active = hud.inventory.taser > 0,
          accent = CyanTaser,
          tag = "hud_taser_button",
          onClick = onFireTaser,
        )
        TacticalCircleBtn(
          icon = Icons.Default.Backpack,
          label = "ÇANTA",
          active = hud.inventoryOpen,
          accent = BioAmber,
          tag = "hud_inventory_button",
          onClick = onOpenInventory,
        )
      }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      TacticalCircleBtn(
        icon = Icons.Default.VisibilityOff,
        label = "EĞİL",
        active = hud.crouching,
        accent = PhosphorGreen,
        tag = "hud_crouch_button",
        onClick = onToggleCrouch,
      )
      TacticalCircleBtn(
        icon = Icons.Default.DirectionsRun,
        label = "KOŞ",
        active = hud.sprinting,
        accent = PhosphorGreen,
        tag = "hud_sprint_button",
        onClick = onToggleSprint,
      )
      if (!hud.isElevatorHub) {
        TacticalCircleBtn(
          icon = Icons.Default.Visibility,
          label = "UV",
          active = hud.uvMode,
          accent = UvViolet,
          tag = "hud_uv_button",
          onClick = onToggleUv,
        )
      }
      TacticalCircleBtn(
        icon = if (hud.flashlightOn) Icons.Default.FlashlightOn else Icons.Default.FlashlightOff,
        label = "FENER",
        active = hud.flashlightOn,
        accent = BioAmber,
        tag = "hud_flashlight_button",
        onClick = onToggleFlashlight,
      )
    }
  }
}

@Composable
private fun TacticalCircleBtn(
  icon: ImageVector,
  label: String,
  active: Boolean,
  accent: Color,
  tag: String,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    color = if (active) accent.copy(alpha = 0.25f) else ObsidianBunker.copy(alpha = 0.74f),
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.2.dp, if (active) accent else BunkerBorder),
    modifier = Modifier.size(54.dp).testTag(tag),
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(4.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Icon(icon, contentDescription = label, tint = if (active) accent else Color.White.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
      Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = if (active) accent else TelemetryMuted)
    }
  }
}

@Composable
private fun CinematicOverlay(
  hud: NativeHudState,
  onSkip: () -> Unit,
  onAdvance: () -> Unit,
  onRecruit: () -> Unit,
  onDismiss: () -> Unit,
  onStruggleTap: () -> Unit,
) {
  val cin = hud.cinematic
  Box(modifier = Modifier.fillMaxSize()) {
    // Letterbox cinema bars
    Box(modifier = Modifier.fillMaxWidth().height(42.dp).background(Color.Black).align(Alignment.TopCenter))
    Box(modifier = Modifier.fillMaxWidth().height(42.dp).background(Color.Black).align(Alignment.BottomCenter))

    if (cin.showSkip) {
      OutlinedButton(
        onClick = onSkip,
        border = BorderStroke(1.dp, TelemetryMuted),
        modifier = Modifier
          .align(Alignment.TopEnd)
          .statusBarsPadding()
          .padding(top = 48.dp, end = 16.dp)
          .height(48.dp)
          .testTag("cutscene_skip_button"),
      ) {
        Text("SAHNEYİ ATLA", color = Color.White, style = MaterialTheme.typography.labelMedium)
      }
    }

    if (cin.type == CinematicType.GRAB_STRUGGLE) {
      Button(
        onClick = onStruggleTap,
        colors = ButtonDefaults.buttonColors(containerColor = AlarmCrimson, contentColor = Color.White),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
          .align(Alignment.Center)
          .height(64.dp)
          .testTag("grab_struggle_button"),
      ) {
        Icon(Icons.Default.Bolt, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(cin.strugglePrompt.ifBlank { "ŞOK / ÇIRPIN!" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
      }
    }

    Card(
      colors = CardDefaults.cardColors(containerColor = ObsidianBunker.copy(alpha = 0.90f)),
      border = BorderStroke(1.2.dp, PhosphorGreen.copy(alpha = 0.55f)),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(horizontal = 24.dp, vertical = 48.dp)
        .widthIn(max = 620.dp)
        .fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(
            text = if (cin.role.isNotBlank()) "${cin.speaker} // ${cin.role}" else cin.speaker,
            style = MaterialTheme.typography.labelLarge,
            color = PhosphorGreen,
            fontWeight = FontWeight.Bold,
          )
          if (cin.lineCount > 1) {
            Text(
              text = "${cin.lineIndex + 1} / ${cin.lineCount}",
              style = MaterialTheme.typography.labelSmall,
              color = TelemetryMuted,
            )
          }
        }
        Text(text = cin.subtitle, style = MaterialTheme.typography.bodyLarge, color = Color.White)

        if (cin.type == CinematicType.NPC_DIALOGUE || cin.lineCount > 0) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (cin.npcChoicesVisible && cin.canRecruitCompanion) {
              Button(
                onClick = onRecruit,
                colors = ButtonDefaults.buttonColors(containerColor = CyanTaser, contentColor = ObsidianBunker),
                modifier = Modifier.height(48.dp).testTag("npc_recruit_button"),
              ) {
                Text("YANINA AL (YOLDAŞ)", fontWeight = FontWeight.Bold)
              }
              Spacer(Modifier.width(10.dp))
              OutlinedButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("VEDALAŞ", color = TelemetryMuted)
              }
            } else {
              Button(
                onClick = onAdvance,
                colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = ObsidianBunker),
                modifier = Modifier.height(48.dp).testTag("npc_next_button"),
              ) {
                Text("DEVAM ET", fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun InventoryAndLoreModal(
  hud: NativeHudState,
  onUseItem: (String) -> Unit,
  onClose: () -> Unit,
) {
  BackHandler(onBack = onClose)
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black.copy(alpha = 0.78f))
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    contentAlignment = Alignment.Center,
  ) {
    Card(
      colors = CardDefaults.cardColors(containerColor = BunkerSteel),
      border = BorderStroke(1.2.dp, BioAmber.copy(alpha = 0.65f)),
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier
        .padding(20.dp)
        .widthIn(max = 520.dp)
        .fillMaxWidth()
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
    ) {
      Column(
        modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("TAKTİK ÇANTA VE KAYITLAR", style = MaterialTheme.typography.titleMedium, color = BioAmber)
          IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Kapat", tint = TelemetryMuted)
          }
        }

        InventoryRow(Icons.Default.FlashlightOn, "Yüksek Kapasiteli Pil (+65%)", hud.inventory.battery) { onUseItem("battery") }
        InventoryRow(Icons.Default.HealthAndSafety, "İlk Yardım Çantası (+55 Sağlık)", hud.inventory.medkit) { onUseItem("medkit") }
        InventoryRow(Icons.Default.Medication, "Sakinleştirici Hap (+45 Akıl Sağlığı)", hud.inventory.pill) { onUseItem("pill") }
        InventoryRow(Icons.Default.Flare, "Sinyal Fişeği (Yaratık Uzaklaştır)", hud.inventory.flare) { onUseItem("flare") }
        InventoryRow(Icons.Default.Bolt, "Şok Kartuşu (6sn Sersemletme)", hud.inventory.taser) { onUseItem("taser") }

        Text(
          text = "TOPLANAN KARA KUTU KAYITLARI (${hud.collectedLore.size})",
          style = MaterialTheme.typography.labelLarge,
          color = PhosphorGreen,
          modifier = Modifier.padding(top = 6.dp),
        )
        if (hud.collectedLore.isEmpty()) {
          Text(
            text = "Henüz kara kutu kaydı toplanmadı. Mavi kutuları tara.",
            style = MaterialTheme.typography.bodySmall,
            color = TelemetryMuted,
          )
        } else {
          hud.collectedLore.forEach { lore ->
            Surface(color = ObsidianBunker, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, BunkerBorder)) {
              Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(lore.speaker, style = MaterialTheme.typography.labelSmall, color = CyanTaser)
                Text(lore.preview, style = MaterialTheme.typography.bodySmall, color = Color.White)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun InventoryRow(
  icon: ImageVector,
  title: String,
  count: Int,
  onUse: () -> Unit,
) {
  Surface(color = ObsidianBunker, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, BunkerBorder)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, tint = BioAmber, modifier = Modifier.size(20.dp))
        Column {
          Text(title, style = MaterialTheme.typography.bodyMedium, color = Color.White)
          Text("Adet: $count", style = MaterialTheme.typography.labelSmall, color = TelemetryMuted)
        }
      }
      Button(
        onClick = onUse,
        enabled = count > 0,
        colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = ObsidianBunker),
        modifier = Modifier.height(48.dp),
      ) {
        Text("KULLAN", fontWeight = FontWeight.Bold)
      }
    }
  }
}

@Composable
private fun LgsQuizOverlay(
  quiz: LgsQuizState,
  onAnswer: (Int) -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black.copy(alpha = 0.78f))
      .clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = {},
      ),
    contentAlignment = Alignment.Center,
  ) {
    Card(
      colors = CardDefaults.cardColors(containerColor = BunkerSteel),
      border = BorderStroke(1.8.dp, Color(0xFFFF5252)),
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier
        .padding(20.dp)
        .widthIn(max = 520.dp)
        .fillMaxWidth()
        .testTag("lgs_quiz_dialog"),
    ) {
      Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Calculate, contentDescription = null, tint = Color(0xFFFFD600), modifier = Modifier.size(22.dp))
            Text(
              text = "LGS MATEMATİK KİTABI SINAVI",
              style = MaterialTheme.typography.titleMedium,
              color = Color(0xFFFFD600),
              fontWeight = FontWeight.Bold,
            )
          }
          Surface(
            color = if (quiz.remainingSec <= 4) AlarmCrimson else ObsidianBunker,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, Color(0xFFFF5252)),
          ) {
            Text(
              text = "${quiz.remainingSec} sn",
              style = MaterialTheme.typography.labelLarge,
              color = Color.White,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
        Text(
          text = quiz.question,
          style = MaterialTheme.typography.bodyLarge,
          color = Color.White,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "Doğru cevap: +35 Can, +35 Akıl & +1 Kalemlik!",
          style = MaterialTheme.typography.labelSmall,
          color = PhosphorGreen,
        )
        val labels = listOf("A", "B", "C", "D")
        quiz.options.forEachIndexed { idx, opt ->
          Button(
            onClick = { onAnswer(idx) },
            colors = ButtonDefaults.buttonColors(
              containerColor = ObsidianBunker,
              contentColor = Color.White,
            ),
            border = BorderStroke(1.dp, Color(0xFF2979FF)),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("lgs_option_$idx"),
          ) {
            Text(
              text = "${labels.getOrElse(idx) { "${idx + 1}" }}) $opt",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }
  }
}
