package com.example.ui

import android.content.Context
import android.content.Intent
import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.gles.trailer.TrailerAudioPlayer
import com.example.gles.trailer.TrailerExportCancelledException
import com.example.gles.trailer.TrailerExportProgress
import com.example.gles.trailer.TrailerExportQuality
import com.example.gles.trailer.TrailerExportResult
import com.example.gles.trailer.TrailerMp4Exporter
import com.example.gles.trailer.TrailerSceneEngine
import com.example.gles.trailer.TrailerSoundtrack
import com.example.model.GraphicsQualityPreset
import com.example.model.GraphicsSettings
import com.example.ui.theme.AlarmCrimson
import com.example.ui.theme.BioAmber
import com.example.ui.theme.BunkerBorder
import com.example.ui.theme.BunkerSteel
import com.example.ui.theme.ObsidianBunker
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.TelemetryMuted
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.State
import com.example.gles.core.DeviceMemoryTier
import kotlin.math.abs

private class TrailerPlaybackClock {
  @Volatile var playing: Boolean = true
  @Volatile var glReady: Boolean = false
  @Volatile var readyToAdvance: Boolean = false
  @Volatile var currentTimeSec: Float = 0f
  var onTimeChanged: ((Float) -> Unit)? = null
  var onGlReady: (() -> Unit)? = null
}

private class TrailerPreviewGlRenderer(
  private val context: Context,
  private val clock: TrailerPlaybackClock,
) : GLSurfaceView.Renderer {
  private var engine: TrailerSceneEngine? = null
  private var viewW = 1280
  private var viewH = 720
  private var lastNanos = System.nanoTime()
  private var lastUiNotifyMs = 0L

  // Pre-built quality ladder for adaptive lag prevention (zero GL re-init needed when stepping down)
  private val gfxMediumPreview = GraphicsSettings.forPreset(GraphicsQualityPreset.MEDIUM, showFps = false).copy(
    resolutionScale = 0.64f,
    shadowResolution = 512,
    anisotropy = 2,
    bloomEnabled = false,
    volumetricBeamEnabled = true,
    reflectionsEnabled = true,
    sharpenAndChromaticEnabled = false,
    filmGrainEnabled = false,
  )
  private val gfxLowPreview = GraphicsSettings.forPreset(GraphicsQualityPreset.LOW, showFps = false).copy(
    resolutionScale = 0.56f,
    shadowResolution = 256,
    anisotropy = 1,
    bloomEnabled = false,
    volumetricBeamEnabled = false,
    reflectionsEnabled = false,
    sharpenAndChromaticEnabled = false,
    filmGrainEnabled = false,
  )
  private val gfxPerfPreview = GraphicsSettings.forPreset(GraphicsQualityPreset.PERFORMANCE, showFps = false).copy(
    resolutionScale = 0.48f,
    shadowResolution = 0,
    anisotropy = 1,
    bloomEnabled = false,
    volumetricBeamEnabled = false,
    reflectionsEnabled = false,
    sharpenAndChromaticEnabled = false,
    filmGrainEnabled = false,
  )

  private var qualityLevel = 0
  private var warmupFrames = 0
  private var cooldownFrames = 0
  private var avgRenderMs = 16f

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    engine?.dispose()
    val tier = DeviceMemoryTier.detect(context)
    qualityLevel = if (tier == DeviceMemoryTier.HIGH) 0 else 1
    warmupFrames = 14
    cooldownFrames = 0
    avgRenderMs = 16f

    val initialGfx = when (qualityLevel) {
      0 -> gfxMediumPreview
      1 -> gfxLowPreview
      else -> gfxPerfPreview
    }
    engine = TrailerSceneEngine(context, initialGfx, previewMode = true).apply { initGl() }
    lastNanos = System.nanoTime()
    clock.glReady = true
    clock.onGlReady?.invoke()
  }

  override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
    viewW = width.coerceAtLeast(1)
    viewH = height.coerceAtLeast(1)
  }

  override fun onDrawFrame(gl: GL10?) {
    val now = System.nanoTime()
    val rawDt = ((now - lastNanos) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.25f)
    lastNanos = now

    val activePlay = clock.playing && clock.readyToAdvance
    if (activePlay) {
      var nextT = clock.currentTimeSec + rawDt
      if (nextT >= TrailerSoundtrack.DURATION_SEC) {
        nextT %= TrailerSoundtrack.DURATION_SEC
      }
      clock.currentTimeSec = nextT
    }

    val activeGfx = when (qualityLevel) {
      0 -> gfxMediumPreview
      1 -> gfxLowPreview
      else -> gfxPerfPreview
    }
    val animStep = if (activePlay) rawDt.coerceAtMost(0.05f) else 0.001f

    val renderStart = System.nanoTime()
    engine?.renderFrameAt(
      trailerTimeSec = clock.currentTimeSec,
      animStepDt = animStep,
      width = viewW,
      height = viewH,
      settingsOverride = activeGfx,
    )
    val renderMs = (System.nanoTime() - renderStart) / 1_000_000f

    if (warmupFrames > 0) {
      warmupFrames--
    } else {
      avgRenderMs = avgRenderMs * 0.85f + renderMs * 0.15f
      if (cooldownFrames > 0) {
        cooldownFrames--
      } else if (qualityLevel < 2 && avgRenderMs > 26f) {
        qualityLevel++
        cooldownFrames = 24
        avgRenderMs = 18f
      }
    }

    val nowMs = now / 1_000_000L
    if (nowMs - lastUiNotifyMs >= 140L) {
      lastUiNotifyMs = nowMs
      clock.onTimeChanged?.invoke(clock.currentTimeSec)
    }
  }

  fun dispose() {
    engine?.dispose()
    engine = null
  }
}

private class TrailerEglConfigChooser : GLSurfaceView.EGLConfigChooser {
  override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
    val candidates = listOf(
      intArrayOf(
        EGL10.EGL_RED_SIZE, 8,
        EGL10.EGL_GREEN_SIZE, 8,
        EGL10.EGL_BLUE_SIZE, 8,
        EGL10.EGL_ALPHA_SIZE, 8,
        EGL10.EGL_DEPTH_SIZE, 24,
        EGL10.EGL_RENDERABLE_TYPE, 0x0040,
        EGL10.EGL_NONE,
      ),
      intArrayOf(
        EGL10.EGL_RED_SIZE, 8,
        EGL10.EGL_GREEN_SIZE, 8,
        EGL10.EGL_BLUE_SIZE, 8,
        EGL10.EGL_ALPHA_SIZE, 8,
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
        EGL10.EGL_RENDERABLE_TYPE, 4,
        EGL10.EGL_NONE,
      ),
      intArrayOf(EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_NONE),
    )
    val configs = arrayOfNulls<EGLConfig>(1)
    val num = IntArray(1)
    for (attrs in candidates) {
      if (egl.eglChooseConfig(display, attrs, configs, 1, num) && num[0] > 0 && configs[0] != null) {
        return configs[0]!!
      }
    }
    throw IllegalStateException("OpenGL ES config seçilemedi")
  }
}

@Composable
fun TrailerScreen(
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()

  val clock = remember { TrailerPlaybackClock() }
  val glRenderer = remember(context) { TrailerPreviewGlRenderer(context, clock) }
  val glViewRef = remember { arrayOfNulls<GLSurfaceView>(1) }

  var glReady by remember { mutableStateOf(false) }
  var playing by remember { mutableStateOf(true) }
  var muted by remember { mutableStateOf(false) }
  var hideHud by remember { mutableStateOf(false) }
  val uiTimeState = remember { mutableFloatStateOf(0f) }
  var scrubbing by remember { mutableStateOf(false) }

  var selectedQuality by remember { mutableStateOf(TrailerExportQuality.HD_720P) }
  var pcmAudio by remember { mutableStateOf<ShortArray?>(null) }
  var audioPlayer by remember { mutableStateOf<TrailerAudioPlayer?>(null) }

  var exporting by remember { mutableStateOf(false) }
  var exportProgress by remember { mutableStateOf(TrailerExportProgress(0f, "Hazırlanıyor...")) }
  var exportResult by remember { mutableStateOf<TrailerExportResult?>(null) }
  var exportError by remember { mutableStateOf<String?>(null) }
  val cancelFlag = remember { AtomicBoolean(false) }

  BackHandler {
    if (exporting) {
      cancelFlag.set(true)
    } else {
      onBack()
    }
  }

  // Synthesize stereo soundtrack once (or reuse cached PCM) & attach synchronized player
  LaunchedEffect(Unit) {
    val synthesized = withContext(Dispatchers.Default) {
      TrailerSoundtrack.getOrSynthesize()
    }
    pcmAudio = synthesized
    val player = TrailerAudioPlayer(synthesized).apply {
      start()
      seekToSec(clock.currentTimeSec)
      setMuted(muted)
      setPlaying(playing && !exporting && glReady)
    }
    audioPlayer = player
  }

  val mainHandler = remember { Handler(Looper.getMainLooper()) }

  LaunchedEffect(clock) {
    if (clock.glReady) {
      glReady = true
    }
    clock.onGlReady = {
      mainHandler.post { glReady = true }
    }
    clock.onTimeChanged = { t ->
      mainHandler.post {
        if (!scrubbing) {
          uiTimeState.floatValue = t
        }
      }
    }
  }

  LaunchedEffect(playing, muted, exporting, glReady, audioPlayer) {
    val ready = glReady && audioPlayer != null
    clock.readyToAdvance = ready
    val activePlay = playing && !exporting && ready
    clock.playing = activePlay
    audioPlayer?.setMuted(muted)
    if (activePlay) {
      val drift = abs((audioPlayer?.currentCursorSec() ?: 0f) - clock.currentTimeSec)
      if (drift > 0.25f) {
        audioPlayer?.seekToSec(clock.currentTimeSec)
      }
    }
    audioPlayer?.setPlaying(activePlay)
  }

  DisposableEffect(lifecycleOwner, glRenderer) {
    val obs = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          runCatching { glViewRef[0]?.onResume() }
          if (playing && !exporting && glReady) audioPlayer?.setPlaying(true)
        }
        Lifecycle.Event.ON_PAUSE -> {
          audioPlayer?.setPlaying(false)
          runCatching { glViewRef[0]?.onPause() }
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(obs)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(obs)
      cancelFlag.set(true)
      audioPlayer?.dispose()
      audioPlayer = null
      val view = glViewRef[0]
      glViewRef[0] = null
      runCatching {
        view?.queueEvent { glRenderer.dispose() }
        view?.onPause()
      }
    }
  }

  val startExport: () -> Unit = {
    if (!exporting) {
      exportError = null
      exportResult = null
      cancelFlag.set(false)
      exporting = true
      val totalFrames = 30 * TrailerSoundtrack.DURATION_SEC.toInt()
      exportProgress = TrailerExportProgress(0.01f, "Video oluşturucu başlatılıyor...", 0, totalFrames)

      scope.launch {
        val resultOrError = withContext(Dispatchers.Default) {
          runCatching {
            TrailerMp4Exporter.export(
              context = context,
              quality = selectedQuality,
              pcmAudio = pcmAudio,
              cancelFlag = cancelFlag,
              onProgress = { prog -> exportProgress = prog },
            )
          }
        }
        exporting = false
        resultOrError.onSuccess { res ->
          exportResult = res
        }.onFailure { err ->
          if (err !is TrailerExportCancelledException) {
            exportError = err.localizedMessage ?: "MP4 video oluşturulamadı"
          }
        }
      }
    }
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(ObsidianBunker)
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          enabled = hideHud && !exporting && exportResult == null,
          onClick = { hideHud = false },
        ),
  ) {
    // Live 3D OpenGL ES Trailer Preview Canvas
    AndroidView(
      factory = { ctx ->
        GLSurfaceView(ctx).apply {
          setEGLContextClientVersion(3)
          setEGLConfigChooser(TrailerEglConfigChooser())
          preserveEGLContextOnPause = true
          setRenderer(glRenderer)
          renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
          glViewRef[0] = this
        }
      },
      modifier = Modifier.fillMaxSize(),
    )

    // Brief startup readiness indicator while GL textures/GLBs and PCM audio prepare
    if ((!glReady || audioPlayer == null) && !exporting) {
      Surface(
        color = ObsidianBunker.copy(alpha = 0.88f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, PhosphorGreen.copy(alpha = 0.55f)),
        modifier = Modifier.align(Alignment.Center),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          CircularProgressIndicator(
            color = PhosphorGreen,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(20.dp),
          )
          Text(
            text = "3D Sahne ve Ses Hazırlanıyor...",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }

    if (!hideHud) {
      // Top Navigation & Audio Strip
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          onClick = onBack,
          color = ObsidianBunker.copy(alpha = 0.84f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, BunkerBorder),
          modifier = Modifier.height(48.dp).testTag("trailer_back_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Lobiye Dön",
              tint = PhosphorGreen,
            )
            Text(
              text = "LOBİYE DÖN",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onBackground,
            )
          }
        }

        Surface(
          color = ObsidianBunker.copy(alpha = 0.84f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, AlarmCrimson.copy(alpha = 0.55f)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Default.Movie,
              contentDescription = null,
              tint = AlarmCrimson,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = "${TrailerSoundtrack.DURATION_SEC.toInt()} SN SİNEMATİK FRAGMAN STÜDYOSU",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onBackground,
              fontWeight = FontWeight.Bold,
            )
          }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Surface(
            onClick = { muted = !muted },
            color = ObsidianBunker.copy(alpha = 0.84f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, if (muted) AlarmCrimson else PhosphorGreen.copy(alpha = 0.6f)),
            modifier = Modifier.size(48.dp).testTag("trailer_mute_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector =
                  if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = if (muted) "Sesi Aç" else "Sesi Kapat",
                tint = if (muted) AlarmCrimson else PhosphorGreen,
              )
            }
          }

          Surface(
            onClick = { hideHud = true },
            color = ObsidianBunker.copy(alpha = 0.84f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, BunkerBorder),
            modifier = Modifier.size(48.dp).testTag("trailer_toggle_hud_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Default.VisibilityOff,
                contentDescription = "Arayüzü Gizle",
                tint = TelemetryMuted,
              )
            }
          }
        }
      }

      // Isolated Bottom Scrubber & MP4 Generator Dock (avoids recomposing AndroidView on time ticks)
      TrailerBottomDock(
        timeState = uiTimeState,
        playing = playing,
        selectedQuality = selectedQuality,
        exporting = exporting,
        onScrub = { nextSec ->
          scrubbing = true
          uiTimeState.floatValue = nextSec
          clock.currentTimeSec = nextSec
          audioPlayer?.seekToSec(nextSec)
        },
        onScrubFinished = { scrubbing = false },
        onTogglePlay = { playing = !playing },
        onRestart = {
          uiTimeState.floatValue = 0f
          clock.currentTimeSec = 0f
          audioPlayer?.seekToSec(0f)
          playing = true
        },
        onSelectQuality = { selectedQuality = it },
        onStartExport = startExport,
        modifier =
          Modifier.fillMaxWidth()
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp),
      )
    } else {
      // Minimal corner hint when HUD is hidden
      Surface(
        onClick = { hideHud = false },
        color = ObsidianBunker.copy(alpha = 0.65f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BunkerBorder),
        modifier =
          Modifier.align(Alignment.TopEnd)
            .statusBarsPadding()
            .padding(14.dp)
            .size(48.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Default.Visibility,
            contentDescription = "Kontrolleri Göster",
            tint = PhosphorGreen,
          )
        }
      }
    }

    // Export Progress Overlay
    if (exporting) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(ObsidianBunker.copy(alpha = 0.88f))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Card(
          colors = CardDefaults.cardColors(containerColor = BunkerSteel),
          border = BorderStroke(1.5.dp, AlarmCrimson),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              CircularProgressIndicator(
                color = AlarmCrimson,
                modifier = Modifier.size(28.dp),
              )
              Column {
                Text(
                  text = "TANITIM VİDEOSU MP4 OLARAK OLUŞTURULUYOR",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = selectedQuality.detail,
                  style = MaterialTheme.typography.labelSmall,
                  color = TelemetryMuted,
                )
              }
            }

            LinearProgressIndicator(
              progress = { exportProgress.fraction.coerceIn(0f, 1f) },
              color = PhosphorGreen,
              trackColor = ObsidianBunker,
              modifier = Modifier.fillMaxWidth().height(8.dp),
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = exportProgress.phaseLabel,
                style = MaterialTheme.typography.labelSmall,
                color = TelemetryMuted,
              )
              Text(
                text = "%${(exportProgress.fraction * 100f).toInt().coerceIn(0, 100)}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = PhosphorGreen,
              )
            }

            OutlinedButton(
              onClick = { cancelFlag.set(true) },
              border = BorderStroke(1.dp, AlarmCrimson),
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("trailer_cancel_export_button"),
            ) {
              Text("İPTAL ET", color = AlarmCrimson, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }

    // Export Completion Overlay
    exportResult?.let { res ->
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(ObsidianBunker.copy(alpha = 0.88f))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Card(
          colors = CardDefaults.cardColors(containerColor = BunkerSteel),
          border = BorderStroke(1.5.dp, PhosphorGreen),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.widthIn(max = 500.dp).fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = PhosphorGreen,
                modifier = Modifier.size(28.dp),
              )
              Text(
                text = "MP4 TANITIM VİDEOSU HAZIR!",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = PhosphorGreen,
              )
            }

            val sizeMb = String.format(Locale.US, "%.1f MB", res.sizeBytes / (1024f * 1024f))
            Text(
              text = "${res.fileName}\n${res.width}×${res.height} • ${res.durationSec} saniye • $sizeMb\nKayıt yeri: ${res.displayLocation}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Button(
                onClick = {
                  val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(res.uri, "video/mp4")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                  }
                  runCatching { context.startActivity(intent) }
                    .onFailure {
                      exportError = "Cihazda MP4 oynatıcı bulunamadı. Dosya Galeri / Movies/Frekans-0 klasörüne kaydedildi."
                      exportResult = null
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen),
                modifier = Modifier.weight(1f).height(48.dp).testTag("trailer_open_video_button"),
              ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = ObsidianBunker)
                Spacer(Modifier.width(6.dp))
                Text("VİDEOYU AÇ", color = ObsidianBunker, fontWeight = FontWeight.Bold)
              }

              OutlinedButton(
                onClick = {
                  val share = Intent(Intent.ACTION_SEND).apply {
                    type = "video/mp4"
                    putExtra(Intent.EXTRA_STREAM, res.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                  }
                  runCatching {
                    context.startActivity(Intent.createChooser(share, "Tanıtım Videosunu Paylaş"))
                  }
                },
                border = BorderStroke(1.dp, BioAmber),
                modifier = Modifier.weight(1f).height(48.dp).testTag("trailer_share_video_button"),
              ) {
                Icon(Icons.Default.Share, contentDescription = null, tint = BioAmber)
                Spacer(Modifier.width(6.dp))
                Text("PAYLAŞ", color = BioAmber, fontWeight = FontWeight.Bold)
              }
            }

            OutlinedButton(
              onClick = { exportResult = null },
              border = BorderStroke(1.dp, BunkerBorder),
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("trailer_close_result_button"),
            ) {
              Text("STÜDYOYA DÖN", color = TelemetryMuted)
            }
          }
        }
      }
    }

    // Error Dialog
    exportError?.let { msg ->
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(ObsidianBunker.copy(alpha = 0.88f))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Card(
          colors = CardDefaults.cardColors(containerColor = BunkerSteel),
          border = BorderStroke(1.2.dp, AlarmCrimson),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = "VİDEO İŞLEME BİLGİSİ",
              style = MaterialTheme.typography.titleMedium,
              color = AlarmCrimson,
              fontWeight = FontWeight.Bold,
            )
            Text(text = msg, style = MaterialTheme.typography.bodyMedium)
            Button(
              onClick = { exportError = null },
              colors = ButtonDefaults.buttonColors(containerColor = AlarmCrimson),
              modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
              Text("TAMAM", color = Color.White, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TrailerBottomDock(
  timeState: State<Float>,
  playing: Boolean,
  selectedQuality: TrailerExportQuality,
  exporting: Boolean,
  onScrub: (Float) -> Unit,
  onScrubFinished: () -> Unit,
  onTogglePlay: () -> Unit,
  onRestart: () -> Unit,
  onSelectQuality: (TrailerExportQuality) -> Unit,
  onStartExport: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiTimeSec = timeState.value
  val durSec = TrailerSoundtrack.DURATION_SEC.toInt()
  val secInt = uiTimeSec.toInt().coerceIn(0, durSec)

  Surface(
    color = ObsidianBunker.copy(alpha = 0.90f),
    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    border = BorderStroke(1.dp, BunkerBorder),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "%02d:%02d".format(secInt / 60, secInt % 60),
          style = MaterialTheme.typography.labelMedium,
          color = PhosphorGreen,
          fontWeight = FontWeight.Bold,
        )
        Slider(
          value = uiTimeSec.coerceIn(0f, TrailerSoundtrack.DURATION_SEC),
          onValueChange = onScrub,
          onValueChangeFinished = onScrubFinished,
          valueRange = 0f..TrailerSoundtrack.DURATION_SEC,
          colors =
            SliderDefaults.colors(
              thumbColor = PhosphorGreen,
              activeTrackColor = PhosphorGreen,
              inactiveTrackColor = BunkerSteel,
            ),
          modifier = Modifier.weight(1f).testTag("trailer_timeline_slider"),
        )
        Text(
          text = "%02d:%02d".format(durSec / 60, durSec % 60),
          style = MaterialTheme.typography.labelMedium,
          color = TelemetryMuted,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            onClick = onTogglePlay,
            color = BunkerSteel,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, PhosphorGreen.copy(alpha = 0.7f)),
            modifier = Modifier.size(48.dp).testTag("trailer_play_pause_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (playing) "Duraklat" else "Oynat",
                tint = PhosphorGreen,
              )
            }
          }

          Surface(
            onClick = onRestart,
            color = BunkerSteel,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, BunkerBorder),
            modifier = Modifier.size(48.dp).testTag("trailer_restart_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Default.Replay,
                contentDescription = "Başa Sar",
                tint = BioAmber,
              )
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TrailerExportQuality.entries.forEach { q ->
              val selected = selectedQuality == q
              Surface(
                onClick = { onSelectQuality(q) },
                color = if (selected) PhosphorGreen.copy(alpha = 0.16f) else BunkerSteel,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (selected) PhosphorGreen else BunkerBorder),
                modifier =
                  Modifier.height(48.dp)
                    .testTag(if (q == TrailerExportQuality.HD_720P) "trailer_quality_720p" else "trailer_quality_540p"),
              ) {
                Box(
                  modifier = Modifier.padding(horizontal = 10.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = q.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) PhosphorGreen else TelemetryMuted,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                  )
                }
              }
            }
          }
        }

        Button(
          onClick = onStartExport,
          enabled = !exporting,
          colors = ButtonDefaults.buttonColors(containerColor = AlarmCrimson),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.height(48.dp).testTag("export_mp4_button"),
        ) {
          Icon(
            imageVector = Icons.Default.Movie,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(8.dp))
          Text(
            text = "MP4 VİDEO OLUŞTUR (${TrailerSoundtrack.DURATION_SEC.toInt()} SN)",
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
