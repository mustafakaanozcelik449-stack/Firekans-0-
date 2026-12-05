package com.example.gles.trailer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.GLUtils
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.gles.cinematics.ArrivalDiorama
import com.example.gles.core.Color3
import com.example.gles.core.DeviceMemoryTier
import com.example.gles.core.GlMath
import com.example.gles.core.GpuMesh
import com.example.gles.core.MeshBuilders
import com.example.gles.core.ShaderProgram
import com.example.gles.core.Vec3
import com.example.gles.entities.MonsterSystem
import com.example.gles.entities.NpcSystem
import com.example.gles.entities.ParticleEffectsManager
import com.example.gles.entities.TavanAvcisiMonster
import com.example.gles.world.CameraRenderState
import com.example.gles.world.DynamicPointLight
import com.example.gles.world.StationMap
import com.example.gles.world.StationWorldRenderer
import com.example.gles.world.StationWorldState
import com.example.model.GraphicsQualityPreset
import com.example.model.GraphicsSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

data class TrailerCaption(
  val title: String = "",
  val subtitle: String = "",
  val accentColor: Int = Color.rgb(57, 255, 136),
  val centered: Boolean = false,
  val alpha: Float = 0f,
  val blackFade: Float = 0f,
  val actLabel: String = "BÖLÜM 01",
  val titleProgress: Float = 1f,
  val exitProgress: Float = 0f,
  val glitchBurst: Float = 0f,
  val flashAmount: Float = 0f,
  val flashColor: Color3 = Color3(1f, 0.94f, 0.88f),
  val whipStreak: Float = 0f,
  val shutterWipe: Float = 0f,
  val shutterStyle: Int = 0,
  val pulseEnergy: Float = 0.25f,
  val chromaBoost: Boolean = false,
  val barScale: Float = 1f,
)

/**
 * Self-contained OpenGL ES 3.0 3D cinematic scene engine for the 60-second Frekans-0 trailer.
 * Features dynamic Dutch-roll camera choreography, whip-pan & shutter GPU transitions,
 * beat-synced optical flares, kinetic Turkish typography, and zero-GC frame pacing shared
 * identically by the live preview and the hardware MP4 exporter.
 */
class TrailerSceneEngine(
  private val context: Context,
  private val graphicsSettings: GraphicsSettings = GraphicsSettings.forPreset(
    GraphicsQualityPreset.HIGH,
    showFps = false,
  ).copy(resolutionScale = 1.0f),
  private val previewMode: Boolean = false,
) {
  private val worldState = StationWorldState(seed = 40409)
  private val worldRenderer = StationWorldRenderer(worldState)
  private val monsterSystem = MonsterSystem(worldState)
  private val npcSystem = NpcSystem(worldState)
  private val particles = ParticleEffectsManager()
  private var arrivalDiorama: ArrivalDiorama? = null
  private var heliRenderer: TrailerHeliRenderer? = null
  private val camera = CameraRenderState()
  private val extraLights = ArrayList<DynamicPointLight>(28)
  private val chromaSettings = graphicsSettings.copy(sharpenAndChromaticEnabled = true)

  private var heliX = TrailerHeliRenderer.PAD_X
  private var heliY = 1.25f
  private var heliZ = TrailerHeliRenderer.PAD_Z
  private var heliYaw = -0.38f
  private var heliPitch = 0f
  private var heliRoll = 0f
  private var heliRotorAngle = 0f
  private var heliSearchYaw = 0f
  private var heliSearchPitch = 0.35f
  private var lastHeliWashSmokeT = -1f

  // Overlay 2.39:1 letterbox + Turkish kinetic typography + GPU transition post-pass
  private val overlayW = if (previewMode) 640 else 960
  private val overlayH = if (previewMode) 360 else 540
  private val overlayBmp = Bitmap.createBitmap(overlayW, overlayH, Bitmap.Config.ARGB_8888)
  private val overlayCanvas = Canvas(overlayBmp)
  private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private var overlayTexAllocated = false
  private var lastOverlayUploadT = -999f
  private var lastOverlayTitle = ""
  private var lastOverlaySub = ""
  private var lastOverlayCentered = false
  private var lastOverlayBlack = -1f
  private var lastRecSecondTenths = -1
  private var cachedRecLabel = "REC  00:00.0 / 01:18"
  private var cachedCenterShadeAlpha = -1
  private var cachedCenterShade: LinearGradient? = null
  private var cachedLeftShadeAlpha = -1
  private var cachedLeftShadeBaseY = -1f
  private var cachedLeftShade: LinearGradient? = null
  private val overlayShader = ShaderProgram(OVERLAY_VERT, OVERLAY_FRAG)
  private var overlayQuad: GpuMesh? = null
  private var overlayTexId = 0

  private val titleTypeface: Typeface =
    runCatching { ResourcesCompat.getFont(context, R.font.chakra_petch) }.getOrNull()
      ?: Typeface.DEFAULT_BOLD
  private val monoTypeface: Typeface =
    runCatching { ResourcesCompat.getFont(context, R.font.jetbrains_mono) }.getOrNull()
      ?: Typeface.MONOSPACE

  private val wardDoorPos = StationMap.gridToWorld(9f, 3.5f)
  private var glInitialized = false
  private var animClockSec = 0f
  private var lastShotTrigger = -1
  private var lastTaserTriggered = false
  private var lastSonarTrigger = -1
  private var lastCrashSparks = false
  private var lastTavanSparks = false
  private var lastTavanDropBoom = false
  private var lastAirlockBurst = false
  private var lastAirlockSteamT = -1f
  private var lastWardDoorFx = false
  private var lastWardSteamT = -1f
  private var lastMedlabDoorFx = false
  private var lastBreachDoorFx = false
  private var lastEscapeShot = -1

  fun initGl() {
    disposeGlOnly()
    worldRenderer.assetManager = context.assets
    worldRenderer.setMemoryTier(DeviceMemoryTier.detect(context))
    worldRenderer.initGlResources(graphicsSettings)
    npcSystem.initGl(worldRenderer)
    monsterSystem.initGl(worldRenderer)
    particles.initGl(worldRenderer)
    for (v in worldState.steamVentCoords) {
      particles.registerSteamVent(v.x, v.y, v.z, v.colorHex)
    }
    for (s in worldState.sparkCoords) {
      particles.registerSparkSource(s.x, s.y, s.z, s.colorHex)
    }
    val arrivalPos = StationMap.gridToWorld(2.5f, 3.5f)
    arrivalDiorama = ArrivalDiorama(
      spawnX = arrivalPos.x,
      spawnZ = arrivalPos.z,
      meshes = worldRenderer.meshes,
      textures = worldRenderer.textures,
    )
    heliRenderer = TrailerHeliRenderer(worldRenderer.meshes)

    overlayQuad = MeshBuilders.createScreenQuad()
    val texs = IntArray(1)
    GLES30.glGenTextures(1, texs, 0)
    overlayTexId = texs[0]
    overlayTexAllocated = false
    if (overlayTexId != 0) {
      GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, overlayTexId)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
      GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    glInitialized = true
    animClockSec = 0.05f
    lastOverlayUploadT = -999f
    lastOverlayTitle = ""
    lastOverlaySub = ""
    lastOverlayBlack = -1f
    lastShotTrigger = -1
    lastTaserTriggered = false
    lastSonarTrigger = -1
    lastCrashSparks = false
    lastTavanSparks = false
    lastTavanDropBoom = false
    lastAirlockBurst = false
    lastAirlockSteamT = -1f
    lastWardDoorFx = false
    lastWardSteamT = -1f
    lastMedlabDoorFx = false
    lastBreachDoorFx = false
    lastEscapeShot = -1
    lastHeliWashSmokeT = -1f
    heliRotorAngle = 0f
  }

  /**
   * Renders a complete frame at [trailerTimeSec] (0f..78f) into the currently bound EGL surface.
   * [animStepDt] must always be >= 0 so GLB skeletal animations stay monotonic even during scrubbing.
   */
  fun renderFrameAt(
    trailerTimeSec: Float,
    animStepDt: Float,
    width: Int,
    height: Int,
    settingsOverride: GraphicsSettings? = null,
  ) {
    if (!glInitialized) return
    val t = trailerTimeSec.coerceIn(0f, TrailerSoundtrack.DURATION_SEC)
    val safeDt = animStepDt.coerceIn(0f, 0.06f)
    animClockSec += max(0.001f, safeDt)

    val caption = updateStoryboard(t, safeDt)
    particles.update(safeDt, animClockSec)

    val isHeliShot = t in 64.6f..71.5f
    extraLights.clear()
    if (t < 4.2f) {
      arrivalDiorama?.collectLights(extraLights)
    }
    if (t in 5.8f..8.3f) {
      val unlockBurst = pulseDecay(t, 6.40f, 3.2f)
      val steadyScan = 0.85f + 0.35f * sin(t * 7.5f)
      extraLights.add(
        DynamicPointLight(
          wardDoorPos.x - 0.35f,
          1.62f,
          wardDoorPos.z,
          0.22f,
          1.0f,
          0.58f,
          steadyScan + unlockBurst * 6.8f,
          9.5f,
        )
      )
    }
    if (t >= 55.0f && t < 64.6f) {
      val ap = worldState.airlockPos
      val sweep = sin(t * 5.5f) * 1.4f
      val beaconPulse = 0.65f + 0.35f * sin(t * 14f)
      extraLights.add(DynamicPointLight(ap.x, 3.2f, ap.z + 1.8f, 0.22f, 1.0f, 0.56f, 5.2f * beaconPulse, 14f))
      extraLights.add(DynamicPointLight(ap.x + sweep, 2.8f, ap.z + 3.4f, 1.0f, 0.86f, 0.62f, 6.4f, 16f))
    }
    if (isHeliShot) {
      heliRenderer?.collectLights(extraLights, heliX, heliY, heliZ, t, inAir = t > 66.2f)
    }
    monsterSystem.collectAuraLights(extraLights)
    npcSystem.collectLights(extraLights, animClockSec)
    particles.collectLights(extraLights)

    val effectiveSettings = when {
      settingsOverride != null -> settingsOverride
      !previewMode && (caption.chromaBoost || t in 36.0f..53.2f) -> chromaSettings
      else -> graphicsSettings
    }

    worldRenderer.renderFrame(
      screenW = width.coerceAtLeast(64),
      screenH = height.coerceAtLeast(64),
      timeSec = animClockSec,
      cam = camera,
      settings = effectiveSettings,
      extraPointLights = extraLights,
      farPlane = if (isHeliShot) 140f else 64f,
      fogDensityOverride = if (isHeliShot) 0.017f else null,
      ambientScale = if (isHeliShot) 2.5f else 1f,
      onDrawExtraOpaque = { _, _ ->
        if (t < 4.2f) {
          arrivalDiorama?.drawOpaque(worldRenderer)
        } else {
          npcSystem.drawOpaque(worldRenderer, animClockSec)
          monsterSystem.drawOpaque(worldRenderer, animClockSec)
          if (t in 60.0f..71.5f) {
            heliRenderer?.drawOpaque(
              worldRenderer,
              heliX = heliX,
              heliY = heliY,
              heliZ = heliZ,
              heliYaw = heliYaw,
              heliPitch = heliPitch,
              heliRoll = heliRoll,
              rotorAngle = heliRotorAngle,
              searchYaw = heliSearchYaw,
              timeSec = t,
            )
          }
        }
        particles.drawOpaque(worldRenderer)
      },
      onDrawExtraTransparent = { _, _ ->
        if (t < 4.2f) {
          arrivalDiorama?.drawTransparent(worldRenderer)
        } else {
          npcSystem.drawTransparent(worldRenderer)
          monsterSystem.drawTransparent(worldRenderer, animClockSec)
          if (t in 60.0f..71.5f) {
            heliRenderer?.drawTransparent(
              worldRenderer,
              heliX = heliX,
              heliY = heliY,
              heliZ = heliZ,
              heliYaw = heliYaw,
              heliPitch = heliPitch,
              heliRoll = heliRoll,
              searchYaw = heliSearchYaw,
              searchPitch = heliSearchPitch,
            )
          }
        }
        particles.drawTransparent(worldRenderer, camera.pos)
      },
    )

    drawCinemaOverlay(t, caption, width, height)
  }

  private fun updateStoryboard(t: Float, dt: Float): TrailerCaption {
    if (t < 6.35f) {
      lastWardDoorFx = false
      lastWardSteamT = -1f
    }
    if (t < 12.15f) lastMedlabDoorFx = false
    if (t < 35.85f) lastBreachDoorFx = false
    if (t < 55.05f) {
      lastAirlockBurst = false
      lastAirlockSteamT = -1f
    }

    for (i in 0 until worldState.doors.size) {
      val d = worldState.doors[i]
      when (d.id) {
        "door_ward" -> {
          val openProg = if (t < 6.40f) 0f else smooth(((t - 6.40f) / 1.38f).coerceIn(0f, 1f))
          d.unlocked = true
          d.isOpen = t >= 6.40f
          d.openProgress = openProg
          if (t >= 6.40f && !lastWardDoorFx && dt > 0f) {
            lastWardDoorFx = true
            val c = cos(d.rotY)
            val s = sin(d.rotY)
            particles.emitShockwaveRing(d.x, 0.24f, d.z, 0x39ff88, 10.5f)
            particles.emitSparks(d.x + c * 1.52f, 1.48f, d.z - s * 1.52f, 0x39ff88, 16, 1.1f)
            particles.emitSparks(d.x, 1.45f, d.z, 0x39ff88, 22, 1.25f)
            particles.emitSparks(d.x, 2.65f, d.z, 0xffb84d, 14, 1.0f)
          }
          if (openProg in 0.04f..0.88f && dt > 0f && t - lastWardSteamT > 0.13f) {
            lastWardSteamT = t
            val c = cos(d.rotY)
            val s = sin(d.rotY)
            for (side in -1..1 step 2) {
              val off = side * (0.25f + 0.95f * openProg)
              particles.emitSmoke(d.x + c * off, 0.55f, d.z - s * off, 0xc4e6dc, size = 0.78f, vy = 1.15f)
              particles.emitSmoke(d.x + c * off, 2.25f, d.z - s * off, 0xc4e6dc, size = 0.60f, vy = -0.35f)
            }
          }
        }
        "door_medlab_n" -> {
          val openProg = if (t < 12.18f) 0f else smooth(((t - 12.18f) / 1.30f).coerceIn(0f, 1f))
          d.unlocked = true
          d.isOpen = t >= 12.18f
          d.openProgress = openProg
          if (t >= 12.18f && !lastMedlabDoorFx && dt > 0f) {
            lastMedlabDoorFx = true
            particles.emitShockwaveRing(d.x, 0.24f, d.z, 0x39ff88, 9.0f)
            particles.emitSparks(d.x, 1.45f, d.z, 0x39ff88, 16, 1.1f)
          }
        }
        "door_server_n" -> {
          val openProg = if (t < 25.85f) 0f else smooth(((t - 25.85f) / 1.25f).coerceIn(0f, 1f))
          d.unlocked = true
          d.isOpen = t >= 25.85f
          d.openProgress = openProg
        }
        "door_gen_n" -> {
          val openProg = if (t < 35.92f) 0f else smooth(((t - 35.92f) / 1.25f).coerceIn(0f, 1f))
          d.unlocked = t >= 35.92f
          d.isOpen = t >= 35.92f
          d.openProgress = openProg
          if (t >= 35.92f && !lastBreachDoorFx && dt > 0f) {
            lastBreachDoorFx = true
            particles.emitShockwaveRing(d.x, 0.25f, d.z, 0xff5252, 11.0f)
            particles.emitSparks(d.x, 1.50f, d.z, 0xff5252, 22, 1.3f)
          }
        }
        "door_morg_w" -> {
          d.unlocked = true
          d.isOpen = true
          d.openProgress = 1f
        }
        else -> {
          d.unlocked = false
          d.isOpen = false
          d.openProgress = 0f
        }
      }
    }
    worldState.serverActive = t >= 36.0f
    worldState.fusesInstalled = if (t >= 36.0f) 3 else if (t >= 12.5f) 1 else 0
    worldState.airlockOpen = t >= 55.1f
    worldState.airlockProgress = when {
      t < 55.1f -> 0f
      t < 58.0f -> smooth(((t - 55.1f) / 2.9f).coerceIn(0f, 1f))
      else -> 1f
    }

    val yanki = monsterSystem.yanki
    val golge = monsterSystem.golge
    val surungen = monsterSystem.surungen
    val nobetci = monsterSystem.nobetci
    val tavan = monsterSystem.tavan
    yanki.clearGrabPose()
    golge.clearGrabPose()
    surungen.clearGrabPose()
    nobetci.clearGrabPose()
    tavan.clearGrabPose()
    yanki.shockTimer = 0f
    golge.shockTimer = 0f
    surungen.shockTimer = 0f
    nobetci.shockTimer = 0f
    tavan.shockTimer = 0f

    val selin = npcSystem.findById("npc_selin")
    val kerem = npcSystem.findById("npc_kerem")
    val murat = npcSystem.findById("npc_murat")
    val zeynep = npcSystem.findById("npc_zeynep")

    if (selin != null) {
      val sp = StationMap.gridToWorld(6.3f, 3.2f)
      selin.x = sp.x; selin.z = sp.z; selin.baseYaw = -GlMath.HALF_PI
      selin.state = "IDLE"; selin.seated = false; selin.muzzleFlashTimer = 0f
    }
    if (kerem != null) {
      val kp = StationMap.gridToWorld(12.2f, 5.0f)
      kerem.x = kp.x; kerem.z = kp.z; kerem.baseYaw = -PI.toFloat() * 0.65f
      kerem.state = "IDLE"; kerem.seated = true; kerem.muzzleFlashTimer = 0f
    }
    if (zeynep != null) {
      val zp = StationMap.gridToWorld(10.5f, 11.3f)
      zeynep.x = zp.x; zeynep.z = zp.z; zeynep.baseYaw = 0.05f
      zeynep.state = "IDLE"; zeynep.seated = false; zeynep.muzzleFlashTimer = 0f
    }
    if (murat != null && t < 41.0f) {
      val mp = StationMap.gridToWorld(4.2f, 13.8f)
      murat.x = mp.x; murat.z = mp.z; murat.baseYaw = 0.7f
      murat.state = "IDLE"; murat.seated = false; murat.muzzleFlashTimer = 0f
    }

    if (t < 3.5f) lastCrashSparks = false
    if (t < 26.0f) lastSonarTrigger = -1
    if (t < 32.4f) {
      lastTavanSparks = false
      lastTavanDropBoom = false
    }
    if (t < 41.0f) {
      lastShotTrigger = -1
      lastTaserTriggered = false
    }

    camera.damageFlash = 0f
    camera.sanityRatio = 1f
    camera.uvMode = false
    camera.flashlightIntensity = 5.4f

    fun parkUnused(except: String, alsoKeepTavan: Boolean = false) {
      val far = StationMap.gridToWorld(19f, 2f)
      if (except != "YANKI") { yanki.x = far.x; yanki.y = 0f; yanki.z = far.z; yanki.state = "PATROL" }
      if (except != "GOLGE") { golge.x = far.x; golge.y = 0f; golge.z = far.z; golge.state = "PATROL" }
      if (except != "SURUNGEN") { surungen.x = far.x; surungen.y = 0f; surungen.z = far.z; surungen.state = "PATROL" }
      if (except != "NOBETCI") { nobetci.x = far.x; nobetci.y = 0f; nobetci.z = far.z; nobetci.state = "PATROL" }
      if (except != "TAVAN" && !alsoKeepTavan) {
        tavan.x = far.x; tavan.y = TavanAvcisiMonster.CEILING_Y; tavan.z = far.z; tavan.state = "CEILING_PATROL"
      }
    }

    return when {
      // =========================================================================
      // ACT 1a (0..4.2s): High-Velocity Elevator Plunge & Impact Crash
      // =========================================================================
      t < 4.2f -> {
        parkUnused("")
        arrivalDiorama?.update(t, animClockSec)
        arrivalDiorama?.fillCameraPose(t, animClockSec, camera)

        // Add thrilling plunge roll, cable-snap jolt (2.15s), and acceleration FOV boost
        val snapJolt = pulseDecay(t, 2.15f, 4.5f)
        val extraRoll = sin(t * 16f) * (1.8f + t * 0.65f) + snapJolt * 7.5f
        applyRollToCamera(extraRoll)
        camera.fovDeg = (camera.fovDeg + (t / 4.2f).pow(2f) * 11f - snapJolt * 6f).coerceIn(54f, 96f)
        camera.flashlightOn = false

        val impactFlash = if (t >= 3.92f) ((t - 3.92f) / 0.28f).coerceIn(0f, 1f) else 0f
        if (t >= 3.98f && !lastCrashSparks && dt > 0f) {
          lastCrashSparks = true
          particles.emitSparks(camera.pos.x, camera.pos.y - 0.3f, camera.pos.z + 1.2f, 0xff7043, 24, 1.4f)
        }
        camera.damageFlash = (impactFlash * 0.75f + snapJolt * 0.28f).coerceIn(0f, 0.9f)

        val openReveal = (1f - t / 0.55f).coerceIn(0f, 1f)
        val glitch = max(snapJolt * 0.72f, impactFlash * 0.85f)
        TrailerCaption(
          title = "SEKTÖR 01 // -420 METRE",
          subtitle = "72 SAATTİR İLETİŞİM KESİK",
          accentColor = Color.rgb(255, 82, 82),
          alpha = windowFade(t, 0.50f, 3.95f, 0.22f),
          blackFade = if (t < 0.32f) 1f - t / 0.32f else 0f,
          actLabel = "ŞAFT-04 DÜŞÜŞ",
          titleProgress = ((t - 0.50f) / 0.38f).coerceIn(0f, 1f),
          exitProgress = ((t - 3.68f) / 0.32f).coerceIn(0f, 1f),
          glitchBurst = glitch,
          flashAmount = max(snapJolt * 0.45f, impactFlash.pow(1.4f) * 0.92f),
          flashColor = Color3(1f, 0.42f, 0.28f),
          shutterWipe = openReveal,
          shutterStyle = if (openReveal > 0f) 2 else 0,
          pulseEnergy = max(0.30f, max(snapJolt, impactFlash)),
          chromaBoost = glitch > 0.25f,
          barScale = 1f + impactFlash * 0.32f,
        )
      }

      // =========================================================================
      // ACT 1b (4.2..8.0s): Crash Wake-Up -> Dr. Selin -> First Door Opening FX!
      // =========================================================================
      t < 8.0f -> {
        parkUnused("")
        val u = ((t - 4.2f) / 3.8f).coerceIn(0f, 1f)
        val pStart = StationMap.gridToWorld(3.3f, 3.6f)
        val pMid = StationMap.gridToWorld(5.3f, 3.28f)
        val pDoorCam = StationMap.gridToWorld(7.35f, 3.45f)
        val selinEye = StationMap.gridToWorld(6.3f, 3.2f)
        val doorLook = wardDoorPos

        val whipIn = whipCurve(t, 4.2f, 0.34f, fromStart = true)
        val whipOut = whipCurve(t, 7.76f, 0.24f, fromStart = false)
        val punch = pulseDecay(t, 5.15f, 6.0f) // Flashlight ignition kick
        val doorUnlockFlash = pulseDecay(t, 6.40f, 4.8f)
        val entryFlash = pulseDecay(t, 4.2f, 5.5f)

        val selinFrac = smooth(((t - 4.2f) / 2.0f).coerceIn(0f, 1f))
        val doorPushFrac = smooth(((t - 6.15f) / 1.85f).coerceIn(0f, 1f))
        val gazeDoorFrac = smooth(((t - 6.22f) / 0.85f).coerceIn(0f, 1f))

        val cx = if (t < 6.15f) {
          GlMath.lerp(pStart.x, pMid.x, selinFrac)
        } else {
          GlMath.lerp(pMid.x, pDoorCam.x, doorPushFrac)
        }
        val cz = if (t < 6.15f) {
          GlMath.lerp(pStart.z, pMid.z, selinFrac) + sin(selinFrac * PI.toFloat()) * 0.20f
        } else {
          GlMath.lerp(pMid.z, pDoorCam.z, doorPushFrac)
        }
        val cy = GlMath.lerp(0.76f, 1.60f, easeOutCubic((u * 1.45f).coerceIn(0f, 1f))) +
          sin(u * PI.toFloat() * 3.0f) * 0.022f

        val lx = GlMath.lerp(selinEye.x, doorLook.x, gazeDoorFrac)
        val ly = GlMath.lerp(1.44f, 1.52f, gazeDoorFrac)
        val lz = GlMath.lerp(selinEye.z, doorLook.z, gazeDoorFrac)

        val roll = -5.5f * (1f - u) + sin(t * 2.5f) * 1.5f + whipIn * -12f + whipOut * 14f - doorUnlockFlash * 3.5f
        val yawWhip = whipIn * -32f + whipOut * 36f
        val fov = GlMath.lerp(86f, 62f, selinFrac) - punch * 7f - doorUnlockFlash * 4.5f + whipOut * 16f

        setLookCamera(cx, cy, cz, lx, ly, lz, fov = fov, rollDeg = roll, whipYawDeg = yawWhip)
        camera.flashlightOn = t >= 5.15f
        camera.flashlightIntensity = if (t in 5.15f..5.35f) 7.4f else 5.6f
        if (selin != null) {
          selin.baseYaw = GlMath.lerpAngle(-GlMath.HALF_PI, GlMath.HALF_PI * 0.68f, gazeDoorFrac)
          selin.updateIdle(animClockSec, lx, lz, isTalking = t > 5.25f, talkPulse = 0.92f)
        }

        TrailerCaption(
          title = if (t >= 6.40f) "KARANTİNA BÖLÜMÜ AÇILDI" else "FREKANS-0 ÇÖKTÜ",
          subtitle = "HAYATTA KALANLARI BUL • TAHLİYE KODUNU ÇÖZ",
          accentColor = Color.rgb(57, 255, 136),
          alpha = windowFade(t, 4.55f, 7.82f, 0.20f),
          blackFade = 0f,
          actLabel = "KARANTİNA HOLÜ",
          titleProgress = ((t - 4.55f) / 0.34f).coerceIn(0f, 1f),
          exitProgress = ((t - 7.55f) / 0.28f).coerceIn(0f, 1f),
          glitchBurst = max(entryFlash * 0.65f, max(punch * 0.45f, doorUnlockFlash * 0.42f)),
          flashAmount = max(entryFlash * 0.85f, max(punch * 0.42f, doorUnlockFlash * 0.52f)),
          flashColor = Color3(0.42f, 1f, 0.68f),
          whipStreak = whipOut - whipIn,
          pulseEnergy = max(0.32f, max(punch, max(entryFlash, doorUnlockFlash))),
          chromaBoost = whipOut > 0.1f || punch > 0.2f || doorUnlockFlash > 0.2f,
        )
      }

      // =========================================================================
      // ACT 2a (8.0..12.5s): Pass Through Opened Door -> Orbit Guard & Heartbeat
      // =========================================================================
      t < 12.5f -> {
        parkUnused("")
        val u = ((t - 8.0f) / 4.5f).coerceIn(0f, 1f)
        val target = worldState.fallenGuardPos
        val arcAngle = GlMath.lerp(-0.55f, 0.85f, easeInOutSine(u))
        val radius = GlMath.lerp(4.4f, 2.55f, easeOutCubic(u))
        val orbitX = target.x + cos(arcAngle) * radius
        val orbitZ = target.z + sin(arcAngle) * radius
        val thresholdCam = StationMap.gridToWorld(9.45f, 3.65f)
        val enterBlend = smooth((u / 0.34f).coerceIn(0f, 1f))
        val cx = GlMath.lerp(thresholdCam.x, orbitX, enterBlend)
        val cz = GlMath.lerp(thresholdCam.z, orbitZ, enterBlend)
        val cy = GlMath.lerp(1.48f, GlMath.lerp(0.92f, 1.66f, smooth(u)), enterBlend)

        val whipIn = whipCurve(t, 8.0f, 0.26f, fromStart = true)
        val whipOut = whipCurve(t, 12.22f, 0.28f, fromStart = false)
        val hbPulse = max(pulseDecay(t, 9.14f, 8f), max(pulseDecay(t, 10.08f, 8f), pulseDecay(t, 11.02f, 8f)))

        setLookCamera(
          cx, cy, cz, target.x, 0.56f, target.z,
          fov = 68f - hbPulse * 4.5f + whipOut * 18f,
          rollDeg = GlMath.lerp(4.5f, -3.5f, u) + whipIn * 14f - whipOut * 16f,
          whipYawDeg = whipIn * 34f - whipOut * 42f,
        )
        camera.flashlightOn = true
        kerem?.updateIdle(animClockSec, cx, cz, isTalking = false)

        TrailerCaption(
          title = "KİMSE GÜVENDE DEĞİL",
          subtitle = "KARTLARI VE SİGORTALARI TOPLA",
          accentColor = Color.rgb(245, 166, 35),
          alpha = windowFade(t, 8.35f, 12.28f, 0.20f),
          blackFade = 0f,
          actLabel = "KARANTİNA KOĞUŞU",
          titleProgress = ((t - 8.35f) / 0.34f).coerceIn(0f, 1f),
          exitProgress = ((t - 12.0f) / 0.28f).coerceIn(0f, 1f),
          glitchBurst = max(whipIn * 0.4f, whipOut * 0.5f),
          flashAmount = hbPulse * 0.22f + whipIn * 0.28f,
          flashColor = Color3(1f, 0.72f, 0.25f),
          whipStreak = whipIn - whipOut,
          pulseEnergy = 0.28f + hbPulse * 0.65f,
          chromaBoost = whipOut > 0.1f,
        )
      }

      // =========================================================================
      // ACT 2b (12.5..17.0s): UV Discovery -> Bright Beam Overhead Ceiling Monster!
      // =========================================================================
      t < 17.0f -> {
        parkUnused("TAVAN")
        val u = ((t - 12.5f) / 4.5f).coerceIn(0f, 1f)
        val tank = worldState.bioTankPos
        val cStart = StationMap.gridToWorld(3.3f, 14.2f)
        val cEnd = StationMap.gridToWorld(3.3f, 13.5f)
        val cx = GlMath.lerp(cStart.x, cEnd.x, smooth(u))
        val cz = GlMath.lerp(cStart.z, cEnd.z, smooth(u))

        val ventCenter = StationMap.gridToWorld(4.0f, 13.0f)
        val ceilU = ((t - 14.3f) / 2.7f).coerceIn(0f, 1f)
        tavan.x = ventCenter.x + GlMath.lerp(1.9f, -0.3f, ceilU)
        tavan.y = TavanAvcisiMonster.CEILING_Y
        tavan.z = ventCenter.z
        tavan.yaw = -GlMath.HALF_PI
        tavan.state = "CEILING_STALK"

        val whipIn = whipCurve(t, 12.5f, 0.28f, fromStart = true)
        val uvFlash = pulseDecay(t, 13.48f, 7.0f)
        val whiteSnap = pulseDecay(t, 14.85f, 6.5f)
        val preCutShutter = ((t - 16.74f) / 0.26f).coerceIn(0f, 1f)
        val lookUpFrac = smooth(((t - 14.35f) / 0.85f).coerceIn(0f, 1f))
        val lookTargetX = GlMath.lerp(tank.x, tavan.x, lookUpFrac)
        val lookTargetY = GlMath.lerp(1.52f, TavanAvcisiMonster.CEILING_Y - 0.25f, lookUpFrac)
        val lookTargetZ = GlMath.lerp(tank.z, tavan.z, lookUpFrac)

        setLookCamera(
          cx, GlMath.lerp(1.42f, 1.56f, u), cz,
          lookTargetX, lookTargetY, lookTargetZ,
          fov = GlMath.lerp(72f, 78f, lookUpFrac) - uvFlash * 5f,
          rollDeg = GlMath.lerp(-4.0f, 4.5f, u) - whipIn * 14f + sin(t * 28f) * preCutShutter * 2.5f,
          whipYawDeg = -whipIn * 36f,
        )
        camera.flashlightOn = true
        camera.uvMode = t in 13.48f..14.85f
        camera.flashlightIntensity = when {
          t >= 14.85f -> 8.2f
          camera.uvMode -> 6.8f + uvFlash * 1.8f
          else -> 5.4f
        }

        TrailerCaption(
          title = if (t >= 14.85f) "TAVANLARDA AVLANIR" else "UV IŞIĞI GERÇEĞİ GÖSTERİR",
          subtitle = if (t >= 14.85f) "ÜSTÜNDEKİ HAVALANDIRMAYI KONTROL ET" else "DUVARLARDAKİ GİZLİ İPUÇLARINI OKU",
          accentColor = if (t >= 14.85f) Color.rgb(255, 112, 67) else Color.rgb(179, 136, 255),
          alpha = windowFade(t, 12.85f, 16.72f, 0.20f),
          blackFade = 0f,
          actLabel = "TIBBİ LABORATUVAR",
          titleProgress = ((t - 12.85f) / 0.34f).coerceIn(0f, 1f),
          exitProgress = ((t - 16.45f) / 0.28f).coerceIn(0f, 1f),
          glitchBurst = max(uvFlash * 0.55f, preCutShutter * 0.85f),
          flashAmount = max(uvFlash * 0.55f, whiteSnap * 0.45f),
          flashColor = if (t >= 14.85f) Color3(1f, 0.52f, 0.28f) else Color3(0.72f, 0.45f, 1f),
          whipStreak = -whipIn,
          shutterWipe = preCutShutter,
          shutterStyle = if (preCutShutter > 0f) 1 else 0,
          pulseEnergy = max(0.35f, max(uvFlash, preCutShutter)),
          chromaBoost = uvFlash > 0.15f || preCutShutter > 0.1f,
        )
      }

      // =========================================================================
      // ACT 3 (17.0..26.0s): YANKI-01 Corridor Reveal + Roar Snap-Cut
      // =========================================================================
      t < 26.0f -> {
        parkUnused("YANKI")
        val u = ((t - 17.0f) / 9.0f).coerceIn(0f, 1f)
        val mStart = StationMap.gridToWorld(14.5f, 8.5f)
        val mEnd = StationMap.gridToWorld(7.8f, 8.5f)
        yanki.x = GlMath.lerp(mStart.x, mEnd.x, easeInOutSine(u))
        yanki.z = mStart.z + sin(u * 7f) * 0.15f
        yanki.yaw = -GlMath.HALF_PI
        yanki.state = if (t >= 20.8f) "CHASE" else "PATROL"

        val roarHit = pulseDecay(t, 20.9f, 3.8f)
        val entryOpen = (1f - (t - 17.0f) / 0.30f).coerceIn(0f, 1f)
        val entryFlash = pulseDecay(t, 17.0f, 6.0f)
        val whipOut = whipCurve(t, 25.68f, 0.32f, fromStart = false)
        val staticGlitch = if (t in 19.45f..20.35f) sin((t - 19.45f) * 38f).let { abs(it) * 0.85f } else 0f

        // Two-angle dynamic edit: wide corridor stalk (17..20.8s) -> tight roar sprint cut (20.8..26s)
        val cx: Float
        val cy: Float
        val cz: Float
        val fov: Float
        val roll: Float
        if (t < 20.85f) {
          val su = ((t - 17.0f) / 3.85f).coerceIn(0f, 1f)
          val c0 = StationMap.gridToWorld(7.8f, 8.7f)
          val c1 = StationMap.gridToWorld(5.6f, 8.3f)
          cx = GlMath.lerp(c0.x, c1.x, smooth(su))
          cz = GlMath.lerp(c0.z, c1.z, smooth(su))
          // Step thump kicks aligned with footsteps
          val stepPulse = abs(sin((t - 17.8f).coerceAtLeast(0f) * PI.toFloat() / 0.76f)).pow(8f)
          cy = 1.24f + stepPulse * 0.05f
          fov = GlMath.lerp(72f, 58f, su) - stepPulse * 2.5f
          roll = -3.8f + stepPulse * 2.2f
        } else {
          val cu = ((t - 20.85f) / 5.15f).coerceIn(0f, 1f)
          val c0 = StationMap.gridToWorld(6.6f, 8.2f)
          val c1 = StationMap.gridToWorld(4.2f, 8.75f)
          cx = GlMath.lerp(c0.x, c1.x, cu) + sin(t * 28f) * (0.04f + roarHit * 0.06f)
          cz = GlMath.lerp(c0.z, c1.z, cu) + cos(t * 23f) * 0.04f
          cy = 1.56f + sin(t * 18f) * 0.045f
          fov = GlMath.lerp(50f, 68f, easeOutCubic(cu)) - roarHit * 8f + whipOut * 16f
          roll = sin(t * 3.4f) * 5.8f + roarHit * 7f + whipOut * 18f
        }

        setLookCamera(
          cx, cy, cz,
          yanki.x, 1.48f, yanki.z,
          fov = fov,
          rollDeg = roll,
          whipYawDeg = whipOut * 44f,
        )

        val flick = if (t in 23.1f..24.5f && sin(t * 38f) > 0.2f) 0.12f else 1f
        camera.flashlightOn = true
        camera.flashlightIntensity = (6.0f + roarHit * 2.0f) * flick
        camera.sanityRatio = (1f - u * 0.45f).coerceIn(0.35f, 1f)
        camera.damageFlash = (roarHit * 0.45f).coerceIn(0f, 0.65f)

        val cutSnap = pulseDecay(t, 20.85f, 7.5f)
        TrailerCaption(
          title = "YANKI-01",
          subtitle = "SESİNİ TAKLİT EDER • TAKIMIN SESİYLE AVLAR",
          accentColor = Color.rgb(255, 82, 82),
          alpha = windowFade(t, 17.45f, 25.65f, 0.22f),
          blackFade = 0f,
          actLabel = "MERKEZ KORİDOR",
          titleProgress = ((t - 17.45f) / 0.34f).coerceIn(0f, 1f),
          exitProgress = ((t - 25.35f) / 0.32f).coerceIn(0f, 1f),
          glitchBurst = max(staticGlitch, max(roarHit * 0.78f, cutSnap * 0.65f)),
          flashAmount = max(entryFlash * 0.85f, max(roarHit * 0.65f, cutSnap * 0.55f)),
          flashColor = Color3(1f, 0.22f, 0.22f),
          whipStreak = whipOut,
          shutterWipe = entryOpen,
          shutterStyle = if (entryOpen > 0f) 1 else 0,
          pulseEnergy = max(0.35f, max(roarHit, staticGlitch)),
          chromaBoost = t >= 20.8f || staticGlitch > 0.2f,
          barScale = 1f + roarHit * 0.26f,
        )
      }

      // =========================================================================
      // ACT 4a (26.0..31.0s): GOLGE-04 Sonar Shockwaves & Shriek Orbit
      // =========================================================================
      t < 31.0f -> {
        parkUnused("GOLGE")
        val u = ((t - 26.0f) / 5.0f).coerceIn(0f, 1f)
        val gStart = StationMap.gridToWorld(12.2f, 13.0f)
        val gEnd = StationMap.gridToWorld(9.8f, 13.2f)
        golge.x = GlMath.lerp(gStart.x, gEnd.x, smooth(u))
        golge.z = GlMath.lerp(gStart.z, gEnd.z, smooth(u))
        golge.yaw = -GlMath.HALF_PI
        golge.state = "CHASE"

        // Emit cyan 3D sonar shockwave rings locked to soundtrack sonar pings
        val sonarIdx = when {
          t >= 28.55f -> 3
          t >= 27.45f -> 2
          t >= 26.25f -> 1
          else -> 0
        }
        if (sonarIdx > lastSonarTrigger && dt > 0f) {
          lastSonarTrigger = sonarIdx
          particles.emitShockwaveRing(golge.x, 0.28f, golge.z, 0x00e5ff, 11.5f)
        }
        val sonarPulse = max(
          pulseDecay(t, 26.25f, 4.5f),
          max(pulseDecay(t, 27.45f, 4.5f), pulseDecay(t, 28.55f, 4.5f)),
        )
        val shriek = pulseDecay(t, 29.2f, 3.5f)
        val whipIn = whipCurve(t, 26.0f, 0.26f, fromStart = true)
        val whipOut = whipCurve(t, 30.70f, 0.30f, fromStart = false)

        val orbitAngle = GlMath.lerp(0.55f, -0.75f, smooth(u))
        val orbitR = GlMath.lerp(4.2f, 2.75f, easeOutCubic(u))
        val cx = golge.x - cos(orbitAngle) * orbitR + sin(t * 36f) * shriek * 0.05f
        val cz = golge.z + sin(orbitAngle) * orbitR + cos(t * 31f) * shriek * 0.05f
        setLookCamera(
          cx, 1.38f + sin(u * PI.toFloat()) * 0.22f, cz,
          golge.x, 1.36f, golge.z,
          fov = 68f - sonarPulse * 5f + shriek * 10f + whipOut * 16f,
          rollDeg = GlMath.lerp(-5f, 6f, u) - whipIn * 14f + whipOut * 16f + sin(t * 25f) * shriek * 4f,
          whipYawDeg = -whipIn * 36f + whipOut * 42f,
        )
        camera.flashlightOn = true
        camera.sanityRatio = 0.66f

        TrailerCaption(
          title = "GÖLGE-04",
          subtitle = "KÖR... AMA EN KÜÇÜK FISILTIYI BİLE DUYAR",
          accentColor = Color.rgb(0, 229, 255),
          alpha = windowFade(t, 26.35f, 30.68f, 0.20f),
          blackFade = 0f,
          actLabel = "SUNUCU SALONU",
          titleProgress = ((t - 26.35f) / 0.34f).coerceIn(0f, 1f),
          exitProgress = ((t - 30.40f) / 0.28f).coerceIn(0f, 1f),
          glitchBurst = max(sonarPulse * 0.45f, shriek * 0.85f),
          flashAmount = max(sonarPulse * 0.42f, shriek * 0.58f),
          flashColor = Color3(0f, 0.90f, 1f),
          whipStreak = whipOut - whipIn,
          pulseEnergy = max(0.32f, max(sonarPulse, shriek)),
          chromaBoost = shriek > 0.15f || whipOut > 0.1f,
        )
      }

      // =========================================================================
      // ACT 4b (31.0..36.0s): SURUNGEN-07 Low Chase -> TAVAN-11 Ceiling Crawl & Drop!
      // =========================================================================
      t < 36.0f -> {
        val inCeilingCut = t >= 32.55f
        val whipIn = whipCurve(t, 31.0f, 0.24f, fromStart = true)
        val screech = pulseDecay(t, 32.58f, 5.2f)
        val dropBoom = pulseDecay(t, 35.22f, 4.2f)
        val preBreachClose = ((t - 35.72f) / 0.28f).coerceIn(0f, 1f)

        if (!inCeilingCut) {
          parkUnused("SURUNGEN")
          val u = ((t - 31.0f) / 1.55f).coerceIn(0f, 1f)
          val sStart = StationMap.gridToWorld(13.8f, 17.0f)
          val sEnd = StationMap.gridToWorld(9.5f, 17.0f)
          surungen.x = GlMath.lerp(sStart.x, sEnd.x, u)
          surungen.y = 0f
          surungen.z = sStart.z + sin(u * 10f) * 0.22f
          surungen.yaw = -GlMath.HALF_PI
          surungen.state = "CHASE"

          val c0 = StationMap.gridToWorld(7.8f, 17.0f)
          val c1 = StationMap.gridToWorld(6.6f, 17.0f)
          val cx = GlMath.lerp(c0.x, c1.x, u)
          val cz = c0.z + sin(u * 6f) * 0.28f
          val cy = 0.72f + abs(sin(t * 14.3f)) * 0.08f
          val tiltUp = whipCurve(t, 32.35f, 0.20f, fromStart = false)

          setLookCamera(
            cx, cy, cz,
            surungen.x, 0.58f + tiltUp * 3.5f, surungen.z,
            fov = GlMath.lerp(74f, 80f, u) + tiltUp * 10f,
            rollDeg = sin(u * 7f) * 6.5f + whipIn * 14f - tiltUp * 10f,
            whipYawDeg = whipIn * 32f,
          )
        } else {
          parkUnused("TAVAN")
          val cu = ((t - 32.55f) / 3.45f).coerceIn(0f, 1f)
          val ventP = StationMap.gridToWorld(7.5f, 17.0f)
          tavan.z = ventP.z
          tavan.yaw = -GlMath.HALF_PI

          // 32.55..34.75 (2.20s): prominent inverted crawl on ceiling; 34.75..35.22: drop; 35.22..36.0: lunge
          when {
            t < 34.75f -> {
              val stalkU = ((t - 32.55f) / 2.20f).coerceIn(0f, 1f)
              tavan.x = ventP.x + GlMath.lerp(1.45f, -1.25f, smooth(stalkU))
              tavan.y = TavanAvcisiMonster.CEILING_Y
              tavan.state = "CEILING_STALK"
            }
            t < 35.22f -> {
              val du = ((t - 34.75f) / 0.47f).coerceIn(0f, 1f)
              tavan.x = ventP.x - 1.25f - du * 0.35f
              tavan.y = GlMath.lerp(TavanAvcisiMonster.CEILING_Y, 0f, du * du)
              tavan.state = "CEILING_DROP"
            }
            else -> {
              val lu = ((t - 35.22f) / 0.78f).coerceIn(0f, 1f)
              tavan.y = 0f
              tavan.x = ventP.x - 1.60f - lu * 1.95f
              tavan.state = "CHASE"
            }
          }

          if (!lastTavanSparks && dt > 0f) {
            lastTavanSparks = true
            particles.emitSparks(ventP.x + 0.6f, TavanAvcisiMonster.CEILING_Y, ventP.z, 0xff7043, 22, 1.35f)
          }
          if (t >= 35.22f && !lastTavanDropBoom && dt > 0f) {
            lastTavanDropBoom = true
            particles.emitShockwaveRing(tavan.x, 0.25f, tavan.z, 0xff3d00, 12.0f)
            particles.emitSparks(tavan.x, 0.45f, tavan.z, 0xff7043, 26, 1.5f)
          }

          val camBase = StationMap.gridToWorld(5.6f, 17.0f)
          val cx = camBase.x + sin(t * 28f) * dropBoom * 0.06f
          val cy = GlMath.lerp(1.36f, 1.22f, cu) + cos(t * 24f) * dropBoom * 0.05f
          val cz = camBase.z + sin(cu * 3.5f) * 0.18f
          val aimY = if (tavan.y > 1.5f) tavan.y - 0.22f else 0.78f
          setLookCamera(
            cx, cy, cz,
            tavan.x, aimY, tavan.z,
            fov = GlMath.lerp(78f, 84f, cu) - dropBoom * 6f,
            rollDeg = -4.5f + cu * 9f + sin(t * 30f) * dropBoom * 4.5f,
          )
        }

        camera.flashlightOn = true
        camera.flashlightIntensity = if (inCeilingCut) 8.4f else 5.8f
        camera.sanityRatio = 0.50f
        camera.damageFlash = (dropBoom * 0.45f).coerceIn(0f, 0.75f)

        val cutTilt = whipCurve(t, 32.55f, 0.20f, fromStart = true)
        TrailerCaption(
          title = if (inCeilingCut) "TAVAN-11" else "SÜRÜNGEN-07",
          subtitle = if (inCeilingCut) "YUKARIYA BAK! • TAVANDA SÜRÜNÜP İNER" else "GÖLGELERDE SÜRÜNÜR • İŞARET FİŞEĞİNDEN KAÇAR",
          accentColor = if (inCeilingCut) Color.rgb(255, 112, 67) else Color.rgb(57, 255, 136),
          alpha = windowFade(t, 31.25f, 35.72f, 0.18f),
          blackFade = 0f,
          actLabel = if (inCeilingCut) "TAVAN PUSUSU" else "GÜNEY KORİDORU",
          titleProgress = if (inCeilingCut) ((t - 32.58f) / 0.24f).coerceIn(0f, 1f) else ((t - 31.25f) / 0.30f).coerceIn(0f, 1f),
          exitProgress = ((t - 35.46f) / 0.26f).coerceIn(0f, 1f),
          glitchBurst = max(max(screech * 0.35f, dropBoom * 0.78f), preBreachClose * 0.90f),
          flashAmount = max(max(whipIn * 0.32f, screech * 0.28f), max(dropBoom * 0.68f, cutTilt * 0.30f)),
          flashColor = if (inCeilingCut) Color3(1f, 0.45f, 0.22f) else Color3(0.22f, 1f, 0.54f),
          whipStreak = if (inCeilingCut) cutTilt * 0.7f else whipIn,
          shutterWipe = preBreachClose,
          shutterStyle = if (preBreachClose > 0f) 2 else 0,
          pulseEnergy = 0.50f + max(screech * 0.3f, dropBoom * 0.5f),
          chromaBoost = dropBoom > 0.12f || preBreachClose > 0.1f,
        )
      }

      // =========================================================================
      // ACT 5a (36.0..41.2s): Blast-Door Breach & NOBETCI-09 Heavy Advance
      // =========================================================================
      t < 41.2f -> {
        parkUnused("NOBETCI")
        val u = ((t - 36.0f) / 5.2f).coerceIn(0f, 1f)
        val nStart = StationMap.gridToWorld(17.2f, 8.5f)
        val nEnd = StationMap.gridToWorld(12.0f, 8.5f)
        nobetci.x = GlMath.lerp(nStart.x, nEnd.x, easeOutCubic(u))
        nobetci.z = nStart.z
        nobetci.yaw = -GlMath.HALF_PI
        nobetci.state = "CHASE"

        val stepImpulse = abs(sin((t - 37.1f).coerceAtLeast(0f) * PI.toFloat() / 0.80f)).pow(8f)
        val roarHit = pulseDecay(t, 38.9f, 3.6f)
        val breachOpen = (1f - (t - 36.0f) / 0.30f).coerceIn(0f, 1f)
        val breachFlash = pulseDecay(t, 36.0f, 5.5f)
        val whipOut = whipCurve(t, 40.92f, 0.28f, fromStart = false)

        val c0 = StationMap.gridToWorld(9.4f, 8.8f)
        val c1 = StationMap.gridToWorld(10.3f, 8.3f)
        val cx = GlMath.lerp(c0.x, c1.x, u)
        val cz = GlMath.lerp(c0.z, c1.z, u)
        setLookCamera(
          cx, 1.18f + stepImpulse * 0.06f, cz,
          nobetci.x, 1.56f, nobetci.z,
          fov = GlMath.lerp(68f, 56f, u) - stepImpulse * 3f - roarHit * 6f + whipOut * 18f,
          rollDeg = sin(t * 2.8f) * 3.5f + stepImpulse * 3.2f - whipOut * 16f,
          whipYawDeg = -whipOut * 42f,
        )
        camera.flashlightOn = true
        camera.sanityRatio = 0.52f
        val klaxonPulse = ((sin(t * PI.toFloat() * 1.0f) + 1f) * 0.5f).pow(3f)
        camera.damageFlash = (klaxonPulse * 0.24f + roarHit * 0.35f).coerceIn(0f, 0.7f)

        TrailerCaption(
          title = "NÖBETÇİ-09",
          subtitle = "ZIRHLI İNFAZCI • KAPILARI PARÇALAR",
          accentColor = Color.rgb(255, 82, 82),
          alpha = windowFade(t, 36.35f, 40.92f, 0.20f),
          blackFade = 0f,
          actLabel = "ALARM // SEKTÖR İHLALİ",
          titleProgress = ((t - 36.35f) / 0.34f).coerceIn(0f, 1f),
          exitProgress = ((t - 40.66f) / 0.26f).coerceIn(0f, 1f),
          glitchBurst = max(breachFlash * 0.7f, roarHit * 0.6f),
          flashAmount = max(breachFlash * 0.90f, roarHit * 0.45f),
          flashColor = Color3(1f, 0.24f, 0.20f),
          whipStreak = -whipOut,
          shutterWipe = breachOpen,
          shutterStyle = if (breachOpen > 0f) 2 else 0,
          pulseEnergy = max(0.42f, max(klaxonPulse, max(stepImpulse, roarHit))),
          chromaBoost = true,
          barScale = 1f + breachFlash * 0.28f + roarHit * 0.18f,
        )
      }

      // =========================================================================
      // ACT 5b (41.2..50.0s): Multi-Angle Tactical Firefight & Taser Surge
      // =========================================================================
      t < 50.0f -> {
        parkUnused("NOBETCI")
        val u = ((t - 41.2f) / 8.8f).coerceIn(0f, 1f)
        val nStart = StationMap.gridToWorld(13.2f, 8.5f)
        val nEnd = StationMap.gridToWorld(10.5f, 8.5f)
        nobetci.x = GlMath.lerp(nStart.x, nEnd.x, u)
        nobetci.z = nStart.z
        nobetci.yaw = -GlMath.HALF_PI
        val stunned = t in 45.7f..48.2f
        nobetci.state = if (stunned) "STUNNED" else "CHASE"
        if (stunned) nobetci.shockTimer = 1.5f

        if (murat != null) {
          val m0 = StationMap.gridToWorld(8.6f, 8.85f)
          val m1 = StationMap.gridToWorld(7.5f, 8.75f)
          murat.x = GlMath.lerp(m0.x, m1.x, u)
          murat.z = GlMath.lerp(m0.z, m1.z, u)
          murat.baseYaw = GlMath.HALF_PI
          murat.state = "COMBAT"
          murat.seated = false

          val shotIdx = when {
            t >= 45.2f -> 4
            t >= 43.9f -> 3
            t >= 42.5f -> 2
            t >= 41.3f -> 1
            else -> 0
          }
          if (shotIdx > lastShotTrigger && dt > 0f) {
            lastShotTrigger = shotIdx
            murat.muzzleFlashTimer = 0.095f
            murat.recoilAmt = 1.0f
            particles.emitCompanionBolt(
              Vec3(murat.x + 0.68f, 1.25f, murat.z - 0.14f),
              Vec3(nobetci.x, 1.38f, nobetci.z),
              0x00e5ff,
            )
            particles.emitSparks(nobetci.x - 0.35f, 1.38f, nobetci.z, 0x00e5ff, 14, 1.25f)
          } else {
            murat.muzzleFlashTimer = max(0f, murat.muzzleFlashTimer - dt)
            murat.recoilAmt = max(0f, murat.recoilAmt - dt * 5.5f)
          }
          if (t >= 45.7f && !lastTaserTriggered && dt > 0f) {
            lastTaserTriggered = true
            particles.triggerTaserArc(
              Vec3(murat.x + 0.45f, 1.32f, murat.z - 0.1f),
              Vec3(nobetci.x, 1.35f, nobetci.z),
            )
            particles.emitShockwaveRing(nobetci.x, 0.3f, nobetci.z, 0x00e5ff, 13f)
            particles.emitSparks(nobetci.x, 1.35f, nobetci.z, 0x00e5ff, 26, 1.5f)
          }
        }

        val shotKick = max(
          pulseDecay(t, 41.35f, 12f),
          max(pulseDecay(t, 42.55f, 12f), max(pulseDecay(t, 43.95f, 12f), pulseDecay(t, 45.2f, 12f))),
        )
        val taserSurge = pulseDecay(t, 45.7f, 4.2f)
        val angleCut1 = whipCurve(t, 44.32f, 0.24f, fromStart = false) + whipCurve(t, 44.56f, 0.22f, fromStart = true)
        val angleCut2 = whipCurve(t, 47.28f, 0.24f, fromStart = false) + whipCurve(t, 47.52f, 0.22f, fromStart = true)
        val whipIn = whipCurve(t, 41.2f, 0.24f, fromStart = true)

        val midX = if (murat != null) (murat.x + nobetci.x) * 0.5f else nobetci.x
        val midZ = StationMap.gridToWorld(10f, 8.5f).z

        when {
          // Angle A (41.2..44.45s): Over-the-shoulder Murat fire angle
          t < 44.45f -> {
            val au = ((t - 41.2f) / 3.25f).coerceIn(0f, 1f)
            val c0 = StationMap.gridToWorld(6.7f, 9.25f)
            val c1 = StationMap.gridToWorld(7.2f, 8.95f)
            setLookCamera(
              GlMath.lerp(c0.x, c1.x, smooth(au)) + sin(t * 32f) * shotKick * 0.04f,
              1.54f,
              GlMath.lerp(c0.z, c1.z, smooth(au)),
              nobetci.x, 1.38f, nobetci.z,
              fov = 66f - shotKick * 5.5f + angleCut1 * 14f,
              rollDeg = -4.5f + shotKick * 4f + whipIn * 14f - angleCut1 * 16f,
              whipYawDeg = whipIn * 34f - angleCut1 * 38f,
            )
          }
          // Angle B (44.45..47.42s): Low reverse side shot capturing Taser shock impact
          t < 47.42f -> {
            val bu = ((t - 44.45f) / 2.97f).coerceIn(0f, 1f)
            val c0 = StationMap.gridToWorld(9.9f, 7.65f)
            val c1 = StationMap.gridToWorld(11.3f, 7.80f)
            setLookCamera(
              GlMath.lerp(c0.x, c1.x, smooth(bu)) + sin(t * 42f) * taserSurge * 0.06f,
              1.10f,
              GlMath.lerp(c0.z, c1.z, smooth(bu)),
              midX, 1.34f, midZ,
              fov = 72f - taserSurge * 9f + angleCut2 * 14f,
              rollDeg = 6.2f - bu * 4f + taserSurge * 7f + angleCut2 * 15f,
              whipYawDeg = angleCut2 * 38f,
            )
          }
          // Angle C (47.42..50.0s): Rapid dramatic dolly rush before sudden blackout cut
          else -> {
            val cu = ((t - 47.42f) / 2.58f).coerceIn(0f, 1f)
            val c0 = StationMap.gridToWorld(5.8f, 8.45f)
            val c1 = StationMap.gridToWorld(8.2f, 8.50f)
            setLookCamera(
              GlMath.lerp(c0.x, c1.x, cu * cu),
              1.48f,
              GlMath.lerp(c0.z, c1.z, cu),
              nobetci.x, 1.44f, nobetci.z,
              fov = GlMath.lerp(78f, 50f, cu),
              rollDeg = GlMath.lerp(-5f, 8.5f, cu),
            )
          }
        }

        camera.flashlightOn = true
        camera.sanityRatio = 0.42f
        camera.damageFlash = (taserSurge * 0.35f + shotKick * 0.25f).coerceIn(0f, 0.7f)

        val preDropBlack = if (t > 49.76f) ((t - 49.76f) / 0.24f).coerceIn(0f, 1f) else 0f
        val flashRgb = if (taserSurge > shotKick) Color3(0.05f, 0.92f, 1f) else Color3(1f, 0.85f, 0.45f)
        TrailerCaption(
          title = "KAÇIŞ YOK • HAYATTA KAL",
          subtitle = "ŞOK CİHAZI, FİŞEK VE TAKIM DESTEĞİYLE DİREN",
          accentColor = Color.rgb(0, 229, 255),
          alpha = windowFade(t, 41.52f, 49.40f, 0.22f),
          blackFade = preDropBlack,
          actLabel = "TAHLİYE SİRENİ AKTİF",
          titleProgress = ((t - 41.52f) / 0.32f).coerceIn(0f, 1f),
          exitProgress = ((t - 49.15f) / 0.26f).coerceIn(0f, 1f),
          glitchBurst = max(taserSurge * 0.92f, max(angleCut1, angleCut2) * 0.65f),
          flashAmount = max(taserSurge * 0.85f, shotKick * 0.48f),
          flashColor = flashRgb,
          whipStreak = whipIn + angleCut1 - angleCut2,
          pulseEnergy = max(0.45f, max(taserSurge, shotKick)),
          chromaBoost = true,
          barScale = 1f + taserSurge * 0.24f,
        )
      }

      // =========================================================================
      // ACT 6a (50.0..53.2s): Climactic Jumpscare Lunge
      // =========================================================================
      t < 53.2f -> {
        parkUnused("YANKI")
        val u = ((t - 50.0f) / 3.2f).coerceIn(0f, 1f)
        val camP = StationMap.gridToWorld(10.5f, 16.5f)
        val shake = (1f - u * 0.35f) * 0.095f
        val cx = camP.x + sin(t * 50f) * shake
        val cy = 1.48f + cos(t * 44f) * shake
        val cz = camP.z
        val gx = camP.x
        val gz = camP.z - 0.86f
        yanki.setGrabPose(gx, 0f, gz, 0f, (u * 1.18f).coerceIn(0f, 1f))

        val impact = pulseDecay(t, 50.08f, 3.2f)
        setLookCamera(
          cx, cy, cz, gx, 1.66f, gz,
          fov = GlMath.lerp(66f, 96f, easeOutCubic(u)),
          rollDeg = sin(t * 36f) * (6f + impact * 7f),
        )
        camera.flashlightOn = true
        camera.flashlightIntensity = 6.8f
        camera.damageFlash = (0.78f * (1f - u * 0.25f) + sin(t * 34f) * 0.18f).coerceIn(0f, 0.96f)
        camera.sanityRatio = 0.12f

        val crtClose = if (t > 53.02f) ((t - 53.02f) / 0.18f).coerceIn(0f, 1f) else 0f
        TrailerCaption(
          title = "",
          subtitle = "",
          blackFade = 0f,
          actLabel = "SİNYAL KAYBI",
          glitchBurst = max(0.55f, impact),
          flashAmount = impact * 0.92f,
          flashColor = Color3(1f, 0.16f, 0.16f),
          shutterWipe = crtClose,
          shutterStyle = if (crtClose > 0f) 3 else 0,
          pulseEnergy = 1.0f,
          chromaBoost = true,
          barScale = 1f + impact * 0.35f,
        )
      }

      // =========================================================================
      // ACT 6b (53.2..55.0s): CRT Blackout Static & Glitch Warning
      // =========================================================================
      t < 55.0f -> {
        parkUnused("")
        val camP = StationMap.gridToWorld(10.5f, 16.5f)
        setLookCamera(camP.x, 1.5f, camP.z, camP.x, 1.5f, camP.z - 2f, fov = 70f)
        camera.flashlightOn = false
        val crtFade = (1f - (t - 53.2f) / 0.28f).coerceIn(0f, 1f)
        val preLogoRiser = ((t - 54.74f) / 0.26f).coerceIn(0f, 1f)
        TrailerCaption(
          title = "SESİNİ DUYUYOR...",
          subtitle = "",
          accentColor = Color.rgb(255, 82, 82),
          centered = true,
          alpha = windowFade(t, 53.30f, 54.85f, 0.18f),
          blackFade = 0.98f,
          actLabel = "BAĞLANTI KESİLDİ",
          titleProgress = ((t - 53.30f) / 0.24f).coerceIn(0f, 1f),
          exitProgress = ((t - 54.68f) / 0.22f).coerceIn(0f, 1f),
          glitchBurst = 0.72f + preLogoRiser * 0.28f,
          flashAmount = crtFade * 0.75f,
          flashColor = Color3(0.85f, 0.95f, 1f),
          shutterWipe = crtFade,
          shutterStyle = if (crtFade > 0f) 3 else 0,
          pulseEnergy = 0.25f + preLogoRiser * 0.75f,
          chromaBoost = true,
        )
      }

      // =========================================================================
      // ACT 7a (55.0..60.2s): Airlock Blast-Gate Opening & Hangar Escape Sprint
      // =========================================================================
      t < 60.2f -> {
        parkUnused("NOBETCI", alsoKeepTavan = true)
        val u = ((t - 55.0f) / 5.2f).coerceIn(0f, 1f)
        val ap = worldState.airlockPos
        if (!lastAirlockBurst && dt > 0f) {
          lastAirlockBurst = true
          particles.emitShockwaveRing(ap.x, 0.35f, ap.z, 0x39ff88, 13f)
          for (dx in AIRLOCK_FX_XS) {
            particles.emitSparks(ap.x + dx, 1.85f, ap.z, 0x39ff88, 16, 1.2f)
            particles.emitSmoke(ap.x + dx, 0.7f, ap.z, 0xb8f0dc, size = 0.9f, vy = 1.0f)
          }
        }
        if (worldState.airlockProgress in 0.05f..0.85f && dt > 0f && t - lastAirlockSteamT > 0.16f) {
          lastAirlockSteamT = t
          val spread = 0.3f + worldState.airlockProgress * 2.1f
          particles.emitSmoke(ap.x - spread, 0.9f, ap.z, 0xc2ece0, size = 0.85f, vy = 1.1f)
          particles.emitSmoke(ap.x + spread, 0.9f, ap.z, 0xc2ece0, size = 0.85f, vy = 1.1f)
        }
        val nStart = StationMap.gridToWorld(13.8f, 17.0f)
        val nEnd = StationMap.gridToWorld(10.6f, 17.1f)
        nobetci.x = GlMath.lerp(nStart.x, nEnd.x, u)
        nobetci.z = GlMath.lerp(nStart.z, nEnd.z, u)
        nobetci.yaw = atan2(ap.x - nobetci.x, ap.z - nobetci.z)
        nobetci.state = "CHASE"

        tavan.x = StationMap.gridToWorld(10.5f, 17.0f).x + sin(t * 2.4f) * 0.6f
        tavan.y = TavanAvcisiMonster.CEILING_Y
        tavan.z = StationMap.gridToWorld(10.5f, 17.0f).z
        tavan.yaw = 0f
        tavan.state = "CEILING_STALK"

        val c0 = StationMap.gridToWorld(10.5f, 15.8f)
        val c1 = StationMap.gridToWorld(10.5f, 18.6f)
        val strideBob = abs(sin((t - 55.2f) * PI.toFloat() / 0.38f)) * 0.055f
        val openBurst = pulseDecay(t, 55.05f, 4.2f)
        val doorsOpen = (1f - (t - 55.0f) / 0.32f).coerceIn(0f, 1f)
        setLookCamera(
          c0.x + sin(t * 8.2f) * 0.04f,
          1.52f + strideBob,
          GlMath.lerp(c0.z, c1.z, smooth(u)),
          ap.x, 1.85f + worldState.airlockProgress * 0.75f, ap.z + 2.4f,
          fov = GlMath.lerp(76f, 84f, u),
          rollDeg = sin(t * 8.2f) * 2.4f,
        )
        camera.flashlightOn = true
        camera.flashlightIntensity = 6.2f
        camera.sanityRatio = 0.68f
        camera.damageFlash = openBurst * 0.16f

        TrailerCaption(
          title = "TAHLİYE KAPISI AÇILDI",
          subtitle = "GÜNEY HANGARINDAN KAÇ • SON DİRENİŞ",
          accentColor = Color.rgb(57, 255, 136),
          alpha = windowFade(t, 55.25f, 59.95f, 0.22f),
          blackFade = 0f,
          actLabel = "BÖLÜM 07 // TAHLİYE KAÇIŞI",
          titleProgress = ((t - 55.25f) / 0.32f).coerceIn(0f, 1f),
          exitProgress = ((t - 59.65f) / 0.28f).coerceIn(0f, 1f),
          glitchBurst = openBurst * 0.45f,
          flashAmount = openBurst * 0.75f,
          flashColor = Color3(0.32f, 1f, 0.62f),
          shutterWipe = doorsOpen,
          shutterStyle = if (doorsOpen > 0f) 2 else 0,
          pulseEnergy = max(0.45f, openBurst),
          chromaBoost = true,
          barScale = 1f + openBurst * 0.20f,
        )
      }

      // =========================================================================
      // ACT 7b (60.2..64.6s): Extraction Alcove, Flare Glow & Final Covering Fire
      // =========================================================================
      t < 64.6f -> {
        parkUnused("YANKI", alsoKeepTavan = true)
        val u = ((t - 60.2f) / 4.4f).coerceIn(0f, 1f)
        val ap = worldState.airlockPos
        val sill = StationMap.gridToWorld(10.5f, 16.9f)
        yanki.x = sill.x; yanki.y = 0f; yanki.z = GlMath.lerp(sill.z - 0.8f, ap.z - 0.65f, easeOutCubic(u))
        yanki.yaw = 0f
        yanki.state = "CHASE"

        tavan.x = ap.x + GlMath.lerp(-0.9f, 0.9f, u)
        tavan.y = TavanAvcisiMonster.CEILING_Y
        tavan.z = sill.z
        tavan.yaw = 0f
        tavan.state = "CEILING_STALK"

        heliX = TrailerHeliRenderer.PAD_X
        heliY = 1.24f + sin(t * 3.5f) * 0.04f
        heliZ = TrailerHeliRenderer.PAD_Z
        heliYaw = -0.32f
        heliPitch = 0f
        heliRoll = 0f
        heliRotorAngle = t * 24f
        heliSearchYaw = sin(t * 2.2f) * 0.35f
        heliSearchPitch = 0.42f

        if (murat != null) {
          val mp = StationMap.gridToWorld(9.7f, 18.9f)
          murat.x = mp.x; murat.z = mp.z
          murat.baseYaw = atan2(yanki.x - murat.x, yanki.z - murat.z)
          murat.state = "COMBAT"
          murat.seated = false
          val escShot = when {
            t >= 62.2f -> 2
            t >= 61.4f -> 1
            else -> 0
          }
          if (escShot > lastEscapeShot && dt > 0f) {
            lastEscapeShot = escShot
            murat.muzzleFlashTimer = 0.095f
            murat.recoilAmt = 1.0f
            val fwdX = sin(murat.baseYaw); val fwdZ = cos(murat.baseYaw)
            val rightHandX = -cos(murat.baseYaw); val rightHandZ = sin(murat.baseYaw)
            particles.emitCompanionBolt(
              Vec3(murat.x + fwdX * 0.68f + rightHandX * 0.14f, 1.25f, murat.z + fwdZ * 0.68f + rightHandZ * 0.14f),
              Vec3(yanki.x, 1.38f, yanki.z),
              0x00e5ff,
            )
          } else {
            murat.muzzleFlashTimer = max(0f, murat.muzzleFlashTimer - dt)
            murat.recoilAmt = max(0f, murat.recoilAmt - dt * 5.5f)
          }
        }

        val cam0 = StationMap.gridToWorld(10.5f, 19.05f)
        val cam1 = StationMap.gridToWorld(10.5f, 19.45f)
        val whipIn = whipCurve(t, 60.2f, 0.24f, fromStart = true)
        val preWhip = if (t > 64.25f) ((t - 64.25f) / 0.35f).coerceIn(0f, 1f) else 0f
        setLookCamera(
          GlMath.lerp(cam0.x, cam1.x, u),
          GlMath.lerp(1.38f, 2.25f, smooth(u)),
          GlMath.lerp(cam0.z, cam1.z, u),
          ap.x, GlMath.lerp(1.45f, 2.35f, smooth(u)), sill.z,
          fov = GlMath.lerp(72f, 62f, smooth(u)) + whipIn * 12f + preWhip * 14f,
          rollDeg = GlMath.lerp(-3.5f, 1.8f, u) - whipIn * 14f + preWhip * 16f,
          whipYawDeg = -whipIn * 36f + preWhip * 42f,
        )
        camera.flashlightOn = true
        camera.flashlightIntensity = 6.6f
        camera.sanityRatio = 0.78f

        TrailerCaption(
          title = "SON DİRENİŞ HATTI",
          subtitle = "KAÇIŞ PİSTİNE ULAŞ • GERİ DÖNME",
          accentColor = Color.rgb(255, 193, 7),
          alpha = windowFade(t, 60.45f, 64.25f, 0.22f),
          blackFade = 0f,
          actLabel = "TAHLİYE KORİDORU // SON SAVUNMA",
          titleProgress = ((t - 60.45f) / 0.34f).coerceIn(0f, 1f),
          exitProgress = ((t - 63.95f) / 0.28f).coerceIn(0f, 1f),
          glitchBurst = max(whipIn * 0.5f, preWhip * 0.65f),
          flashAmount = whipIn * 0.4f,
          flashColor = Color3(0.42f, 1f, 0.68f),
          whipStreak = max(whipIn, preWhip),
          pulseEnergy = 0.58f + preWhip * 0.42f,
          chromaBoost = preWhip > 0.1f,
          barScale = 1f + preWhip * 0.20f,
        )
      }

      // =========================================================================
      // ACT 7c (64.6..71.5s): Exterior Helipad Liftoff & Airborne Departure
      // =========================================================================
      t < 71.5f -> {
        parkUnused("YANKI", alsoKeepTavan = false)
        val u = ((t - 64.6f) / 6.9f).coerceIn(0f, 1f)
        val whipIn = whipCurve(t, 64.6f, 0.26f, fromStart = true)
        val preSlam = if (t > 71.15f) ((t - 71.15f) / 0.35f).coerceIn(0f, 1f) else 0f

        // Phase 1 (u 0..0.27): boarding & spool-up -> Phase 2 (u 0.27..1.0): liftoff, bank & fly-away
        val liftU = ((u - 0.12f) / 0.88f).coerceIn(0f, 1f)
        val flyU = ((u - 0.28f) / 0.72f).coerceIn(0f, 1f)
        val flyEase = flyU * flyU
        val climbCurve = 1f - (1f - liftU).pow(1.65f)

        heliX = TrailerHeliRenderer.PAD_X - 16.5f * flyEase
        heliY = 1.24f + 14.5f * climbCurve
        heliZ = TrailerHeliRenderer.PAD_Z + 29.0f * flyEase
        heliYaw = GlMath.lerp(-0.34f, -0.68f, smooth(flyU))
        heliPitch = -0.22f * smooth(flyU)
        heliRoll = -0.26f * sin(flyU * PI.toFloat() * 0.85f)
        val rotorSpool = GlMath.lerp(24f, 34f, smooth((u / 0.35f).coerceIn(0f, 1f)))
        heliRotorAngle = 64.6f * 24f + (t - 64.6f) * rotorSpool
        heliSearchYaw = sin(t * 1.9f) * 0.45f
        heliSearchPitch = GlMath.lerp(0.45f, 0.22f, flyU)

        // Survivors sprint onto the helipad to board before liftoff climbs away
        if (murat != null && zeynep != null) {
          if (u < 0.26f) {
            val boardU = (u / 0.26f).coerceIn(0f, 1f)
            murat.x = GlMath.lerp(-0.85f, -0.45f, boardU)
            murat.z = GlMath.lerp(33.2f, TrailerHeliRenderer.PAD_Z - 0.4f, boardU)
            murat.baseYaw = 0f
            murat.state = "COMBAT"
            murat.seated = false
            zeynep.x = GlMath.lerp(0.85f, 0.45f, boardU)
            zeynep.z = GlMath.lerp(32.5f, TrailerHeliRenderer.PAD_Z - 0.5f, boardU)
            zeynep.baseYaw = 0f
            zeynep.state = "FOLLOW"
            zeynep.seated = false
          } else {
            murat.x = 0f; murat.z = -120f
            zeynep.x = 0f; zeynep.z = -120f
          }
        }

        // Rotor wash smoke on helipad & twin turbine exhaust sparks in flight
        if (dt > 0f && t - lastHeliWashSmokeT > 0.14f) {
          lastHeliWashSmokeT = t
          if (u < 0.36f) {
            val ang = t * 5.2f
            particles.emitSmoke(TrailerHeliRenderer.PAD_X + cos(ang) * 2.4f, 0.45f, TrailerHeliRenderer.PAD_Z + sin(ang) * 2.4f, 0xc8dce6, size = 1.05f, vy = 0.85f)
          } else {
            particles.emitSparks(heliX, heliY + 0.85f, heliZ - 1.7f, 0xff8a30, 5, 0.65f)
          }
        }

        // Camera sweeps from low helipad angle into an epic airborne chase view above the shrinking bunker
        val cam0X = 7.4f; val cam0Y = 1.65f; val cam0Z = 33.4f
        val cam1X = heliX + 7.2f; val cam1Y = heliY + 1.4f; val cam1Z = heliZ - 9.8f
        val chaseBlend = smooth(((u - 0.14f) / 0.46f).coerceIn(0f, 1f))
        val lookX = GlMath.lerp(TrailerHeliRenderer.PAD_X, heliX - 1.5f * flyU, chaseBlend)
        val lookY = GlMath.lerp(2.05f, heliY - 0.85f, chaseBlend)
        val lookZ = GlMath.lerp(TrailerHeliRenderer.PAD_Z, heliZ + 2.2f, chaseBlend)

        setLookCamera(
          GlMath.lerp(cam0X, cam1X, chaseBlend),
          GlMath.lerp(cam0Y, cam1Y, chaseBlend),
          GlMath.lerp(cam0Z, cam1Z, chaseBlend),
          lookX, lookY, lookZ,
          fov = GlMath.lerp(66f, 74f, flyU) + whipIn * 10f,
          rollDeg = GlMath.lerp(3.2f, -6.5f * flyU, chaseBlend) - whipIn * 12f,
          whipYawDeg = -whipIn * 30f,
        )
        camera.flashlightOn = false
        camera.flashlightIntensity = 0f
        camera.sanityRatio = 0.92f

        TrailerCaption(
          title = "HELİKOPTERLE TAHLİYE",
          subtitle = "KARANTİNA BÖLGESİNDEN HAVALANIYORUZ",
          accentColor = Color.rgb(57, 255, 136),
          alpha = windowFade(t, 64.85f, 71.10f, 0.22f),
          blackFade = preSlam * 0.88f,
          actLabel = "TAHLİYE UÇUŞU // KURTARMA",
          titleProgress = ((t - 64.85f) / 0.34f).coerceIn(0f, 1f),
          exitProgress = ((t - 70.80f) / 0.28f).coerceIn(0f, 1f),
          glitchBurst = max(whipIn * 0.45f, preSlam * 0.80f),
          flashAmount = max(whipIn * 0.45f, preSlam * 0.72f),
          flashColor = Color3(0.45f, 1f, 0.72f),
          whipStreak = whipIn,
          shutterWipe = preSlam,
          shutterStyle = if (preSlam > 0f) 2 else 0,
          pulseEnergy = 0.55f + preSlam * 0.45f,
          chromaBoost = preSlam > 0.1f,
          barScale = 1f + preSlam * 0.22f,
        )
      }

      // =========================================================================
      // ACT 8 (71.5..78.0s): Final Logo Slam & Outro
      // =========================================================================
      else -> {
        parkUnused("YANKI", alsoKeepTavan = true)
        val u = ((t - 71.5f) / 6.5f).coerceIn(0f, 1f)
        val sill = StationMap.gridToWorld(10.5f, 14.0f)
        yanki.x = sill.x; yanki.y = 0f; yanki.z = sill.z; yanki.yaw = 0f; yanki.state = "PATROL"
        val ceilReveal = StationMap.gridToWorld(10.5f, 15.8f)
        tavan.x = ceilReveal.x + GlMath.lerp(-1.1f, 0.9f, u)
        tavan.y = TavanAvcisiMonster.CEILING_Y
        tavan.z = ceilReveal.z
        tavan.yaw = GlMath.HALF_PI
        tavan.state = "CEILING_STALK"

        val c0 = StationMap.gridToWorld(10.5f, 16.8f)
        val c1 = StationMap.gridToWorld(10.5f, 19.4f)
        val slamFlash = pulseDecay(t, 71.5f, 3.8f)
        val openDoors = (1f - (t - 71.5f) / 0.34f).coerceIn(0f, 1f)
        val outroBlack = if (t > 76.85f) ((t - 76.85f) / 1.15f).coerceIn(0f, 1f) else 0f

        setLookCamera(
          c0.x, 1.56f, GlMath.lerp(c0.z, c1.z, easeOutCubic(u)),
          sill.x, 2.15f, sill.z,
          fov = GlMath.lerp(80f, 66f, easeOutCubic(u)) - slamFlash * 5f,
          rollDeg = GlMath.lerp(4.0f, 0f, easeOutCubic((u * 2.0f).coerceIn(0f, 1f))),
        )
        camera.flashlightOn = true
        camera.flashlightIntensity = 6.2f
        camera.sanityRatio = 0.88f

        TrailerCaption(
          title = "FREKANS-0: YANKI",
          subtitle = "KORKUYA KULAK VERME • ŞİMDİ OYNA",
          accentColor = Color.rgb(57, 255, 136),
          centered = true,
          alpha = windowFade(t, 71.58f, 77.25f, 0.25f),
          blackFade = outroBlack,
          actLabel = "TAHLİYE TAMAMLANDI",
          titleProgress = ((t - 71.58f) / 0.38f).coerceIn(0f, 1f),
          exitProgress = ((t - 76.65f) / 0.55f).coerceIn(0f, 1f),
          glitchBurst = slamFlash * 0.65f,
          flashAmount = slamFlash * 0.92f,
          flashColor = Color3(0.38f, 1f, 0.65f),
          shutterWipe = openDoors,
          shutterStyle = if (openDoors > 0f) 2 else 0,
          pulseEnergy = max(0.28f, slamFlash),
          chromaBoost = slamFlash > 0.2f,
          barScale = 1f + slamFlash * 0.25f,
        )
      }
    }
  }

  private fun setLookCamera(
    cx: Float, cy: Float, cz: Float,
    tx: Float, ty: Float, tz: Float,
    fov: Float,
    rollDeg: Float = 0f,
    whipYawDeg: Float = 0f,
  ) {
    camera.pos.set(cx, cy, cz)
    var dx = tx - cx
    val dy = ty - cy
    var dz = tz - cz
    if (abs(whipYawDeg) > 0.01f) {
      val rad = whipYawDeg * (PI.toFloat() / 180f)
      val c = cos(rad)
      val s = sin(rad)
      val rx = dx * c - dz * s
      val rz = dx * s + dz * c
      dx = rx
      dz = rz
    }
    camera.forward.set(dx, dy, dz).normalize()
    val fx = camera.forward.x
    val fz = camera.forward.z
    val hLen = hypot(fx, fz).coerceAtLeast(1e-4f)
    camera.right.set(-fz / hLen, 0f, fx / hLen).normalize()
    camera.up.set(
      camera.right.y * camera.forward.z - camera.right.z * camera.forward.y,
      camera.right.z * camera.forward.x - camera.right.x * camera.forward.z,
      camera.right.x * camera.forward.y - camera.right.y * camera.forward.x,
    ).normalize()
    if (abs(rollDeg) > 0.01f) {
      applyRollToCamera(rollDeg)
    }
    camera.fovDeg = fov.coerceIn(40f, 105f)
  }

  private fun applyRollToCamera(rollDeg: Float) {
    val rad = rollDeg * (PI.toFloat() / 180f)
    val c = cos(rad)
    val s = sin(rad)
    val rx = camera.right.x
    val ry = camera.right.y
    val rz = camera.right.z
    val ux = camera.up.x
    val uy = camera.up.y
    val uz = camera.up.z
    camera.right.set(rx * c + ux * s, ry * c + uy * s, rz * c + uz * s).normalize()
    camera.up.set(ux * c - rx * s, uy * c - ry * s, uz * c - rz * s).normalize()
  }

  private fun smooth(u: Float): Float {
    val c = u.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
  }

  private fun easeOutCubic(u: Float): Float {
    val inv = 1f - u.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
  }

  private fun easeInOutSine(u: Float): Float {
    val c = u.coerceIn(0f, 1f)
    return -(cos(PI.toFloat() * c) - 1f) * 0.5f
  }

  private fun easeOutBack(u: Float): Float {
    val c = u.coerceIn(0f, 1f)
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val t1 = c - 1f
    return 1f + c3 * t1 * t1 * t1 + c1 * t1 * t1
  }

  /** Smooth bell whip curve: 0 -> 1 on cut boundary, then decays back. */
  private fun whipCurve(t: Float, edgeTime: Float, dur: Float, fromStart: Boolean): Float {
    val u = if (fromStart) {
      1f - ((t - edgeTime) / dur).coerceIn(0f, 1f)
    } else {
      1f - ((edgeTime - t) / dur).coerceIn(0f, 1f)
    }
    return if (u <= 0f) 0f else u * u
  }

  private fun pulseDecay(t: Float, startSec: Float, decayRate: Float): Float {
    val dt = t - startSec
    if (dt < 0f || dt > 1.8f) return 0f
    return exp((-dt * decayRate).toDouble()).toFloat()
  }

  private fun windowFade(t: Float, start: Float, end: Float, ramp: Float): Float {
    if (t < start || t > end) return 0f
    val fadeIn = ((t - start) / ramp).coerceIn(0f, 1f)
    val fadeOut = ((end - t) / ramp).coerceIn(0f, 1f)
    return min(fadeIn, fadeOut)
  }

  private fun drawCinemaOverlay(
    t: Float,
    cap: TrailerCaption,
    screenW: Int,
    screenH: Int,
  ) {
    val quad = overlayQuad ?: return
    if (overlayTexId == 0) return

    val captionChanged = cap.title != lastOverlayTitle ||
      cap.subtitle != lastOverlaySub ||
      cap.centered != lastOverlayCentered ||
      abs(cap.blackFade - lastOverlayBlack) > 0.04f ||
      (cap.alpha > 0.02f && cap.titleProgress < 0.99f)
    val needsRedraw = !overlayTexAllocated ||
      !previewMode ||
      captionChanged ||
      abs(t - lastOverlayUploadT) >= 0.065f

    if (needsRedraw) {
      lastOverlayUploadT = t
      lastOverlayTitle = cap.title
      lastOverlaySub = cap.subtitle
      lastOverlayCentered = cap.centered
      lastOverlayBlack = cap.blackFade

      val sScale = overlayW / 960f
      val c = overlayCanvas
      c.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)

      val p = overlayPaint
      p.reset()
      p.isAntiAlias = true
      if (cap.blackFade > 0.005f) {
        p.style = Paint.Style.FILL
        p.color = Color.argb((cap.blackFade.coerceIn(0f, 1f) * 255).toInt(), 3, 5, 7)
        c.drawRect(0f, 0f, overlayW.toFloat(), overlayH.toFloat(), p)
      }

      // Dynamic 2.39:1 cinema letterbox bars that pulse subtly with impact beats
      val barH = (overlayH * 0.115f * cap.barScale.coerceIn(0.9f, 1.45f))
      p.style = Paint.Style.FILL
      p.color = Color.rgb(4, 6, 8)
      c.drawRect(0f, 0f, overlayW.toFloat(), barH, p)
      c.drawRect(0f, overlayH - barH, overlayW.toFloat(), overlayH.toFloat(), p)

      // Glowing phosphor hairline inside bars
      val lineAlpha = (72 + (cap.pulseEnergy * 120f).toInt()).coerceIn(60, 220)
      val ar = Color.red(cap.accentColor)
      val ag = Color.green(cap.accentColor)
      val ab = Color.blue(cap.accentColor)
      p.color = Color.argb(lineAlpha, ar, ag, ab)
      c.drawRect(0f, barH - 2f * sScale, overlayW.toFloat(), barH, p)
      c.drawRect(0f, overlayH - barH, overlayW.toFloat(), overlayH - barH + 2f * sScale, p)

      // Top bar VHS REC + Timecode + Act indicator
      p.typeface = monoTypeface
      p.textSize = 15f * sScale
      val recBlink = (t * 2.5f).toInt() % 2 == 0
      if (recBlink) {
        p.color = Color.rgb(255, 82, 82)
        c.drawCircle(36f * sScale, barH * 0.5f, 5.5f * sScale, p)
      }
      p.color = Color.rgb(230, 236, 239)
      val totalSec = TrailerSoundtrack.DURATION_SEC.toInt()
      val secWhole = t.toInt().coerceIn(0, totalSec)
      val tenths = ((t - secWhole) * 10f).toInt().coerceIn(0, 9)
      val recKey = secWhole * 10 + tenths
      if (recKey != lastRecSecondTenths) {
        lastRecSecondTenths = recKey
        val mm = secWhole / 60
        val ss = secWhole % 60
        val totMm = totalSec / 60
        val totSs = totalSec % 60
        cachedRecLabel = "REC  %02d:%02d.%d / %02d:%02d".format(mm, ss, tenths, totMm, totSs)
      }
      c.drawText(cachedRecLabel, 52f * sScale, barH * 0.5f + 5f * sScale, p)

      p.textAlign = Paint.Align.RIGHT
      p.color = Color.rgb(162, 182, 196)
      c.drawText("FREKANS-0 // ${cap.actLabel}", overlayW - 28f * sScale, barH * 0.5f + 5f * sScale, p)
      p.textAlign = Paint.Align.LEFT

      // Bottom bar live reactive audio spectrum visualizer
      val barCount = 26
      val specCenterX = overlayW * 0.5f
      val specBaseY = overlayH - barH * 0.5f
      p.color = Color.argb(175, ar, ag, ab)
      for (i in 0 until barCount) {
        val norm = (i - barCount * 0.5f) / (barCount * 0.5f)
        val wave = 0.25f + 0.75f * abs(sin(t * (9.5f + i * 0.7f) + i * 0.65f))
        val hAmp = (3f + wave * (5f + cap.pulseEnergy * 16f)) * (1f - norm * norm * 0.45f) * sScale
        val bx = specCenterX + (i - barCount * 0.5f) * 11f * sScale
        c.drawRect(bx, specBaseY - hAmp, bx + 6f * sScale, specBaseY + hAmp, p)
      }

      // Kinetic Cinema Title Card (no slow CPU blur setShadowLayer — fast crisp drop-shadow draw)
      if (cap.alpha > 0.02f && (cap.title.isNotEmpty() || cap.subtitle.isNotEmpty())) {
        val aInt = (cap.alpha.coerceIn(0f, 1f) * 255).toInt()
        val inEase = easeOutBack(cap.titleProgress)
        val outEase = smooth(cap.exitProgress)
        val jitterX = if (cap.titleProgress < 0.45f && cap.glitchBurst > 0.1f) {
          sin(t * 75f) * 7f * cap.glitchBurst * sScale
        } else {
          0f
        }
        val dropCol = Color.argb((aInt * 0.85f).toInt(), 0, 0, 0)
        val dropOff = 2.2f * sScale

        if (cap.centered) {
          val scale = (0.86f + 0.14f * inEase) * (1f + outEase * 0.08f)
          c.save()
          c.translate(overlayW * 0.5f + jitterX, overlayH * 0.50f)
          c.scale(scale, scale)

          val bandAlpha = (aInt * 0.78f).toInt()
          if (cachedCenterShade == null || abs(bandAlpha - cachedCenterShadeAlpha) > 6) {
            cachedCenterShadeAlpha = bandAlpha
            cachedCenterShade = LinearGradient(
              0f, -86f * sScale, 0f, 86f * sScale,
              intArrayOf(Color.TRANSPARENT, Color.argb(bandAlpha, 6, 9, 13), Color.TRANSPARENT),
              floatArrayOf(0f, 0.5f, 1f),
              Shader.TileMode.CLAMP,
            )
          }
          p.shader = cachedCenterShade
          c.drawRect(-overlayW * 0.5f, -86f * sScale, overlayW * 0.5f, 86f * sScale, p)
          p.shader = null

          val ruleHalf = (overlayW * 0.34f) * cap.titleProgress.coerceIn(0.05f, 1f)
          p.color = Color.argb((aInt * 0.85f).toInt(), ar, ag, ab)
          c.drawRect(-ruleHalf, 12f * sScale, ruleHalf, 15f * sScale, p)

          p.textAlign = Paint.Align.CENTER
          p.typeface = titleTypeface
          p.isFakeBoldText = true
          p.textSize = (if (t >= 65.5f) 54f else 43f) * sScale
          p.color = dropCol
          c.drawText(cap.title, dropOff, -4f * sScale + dropOff, p)
          p.color = Color.argb(aInt, 236, 244, 248)
          c.drawText(cap.title, 0f, -4f * sScale, p)

          if (cap.subtitle.isNotEmpty()) {
            p.typeface = monoTypeface
            p.isFakeBoldText = true
            p.textSize = 18f * sScale
            p.color = dropCol
            c.drawText(cap.subtitle, dropOff, 44f * sScale + dropOff, p)
            p.color = Color.argb(aInt, ar, ag, ab)
            c.drawText(cap.subtitle, 0f, 44f * sScale, p)
          }
          c.restore()
        } else {
          val slideOffset = ((1f - inEase) * -86f + outEase * 120f) * sScale + jitterX
          val leftX = 48f * sScale + slideOffset
          val baseY = overlayH - barH - 26f * sScale

          val bandAlpha = (aInt * 0.78f).toInt()
          if (cachedLeftShade == null || abs(bandAlpha - cachedLeftShadeAlpha) > 6 || abs(baseY - cachedLeftShadeBaseY) > 4f) {
            cachedLeftShadeAlpha = bandAlpha
            cachedLeftShadeBaseY = baseY
            cachedLeftShade = LinearGradient(
              0f, baseY - 80f * sScale, overlayW * 0.76f, baseY - 80f * sScale,
              Color.argb(bandAlpha, 5, 8, 12),
              Color.TRANSPARENT,
              Shader.TileMode.CLAMP,
            )
          }
          p.shader = cachedLeftShade
          c.drawRect(0f, baseY - 80f * sScale, overlayW * 0.76f, baseY + 18f * sScale, p)
          p.shader = null

          val barExpand = cap.titleProgress.coerceIn(0f, 1f)
          p.color = Color.argb(aInt, ar, ag, ab)
          c.drawRect(leftX - 16f * sScale, baseY - 64f * sScale, leftX - 10f * sScale, baseY + 6f * sScale, p)
          c.drawRect(leftX, baseY - 14f * sScale, leftX + 340f * sScale * barExpand, baseY - 11.5f * sScale, p)

          p.textAlign = Paint.Align.LEFT
          p.typeface = titleTypeface
          p.isFakeBoldText = true
          p.textSize = 37f * sScale
          p.color = dropCol
          c.drawText(cap.title, leftX + dropOff, baseY - 26f * sScale + dropOff, p)
          p.color = Color.argb(aInt, 238, 245, 248)
          c.drawText(cap.title, leftX, baseY - 26f * sScale, p)

          if (cap.subtitle.isNotEmpty()) {
            p.typeface = monoTypeface
            p.isFakeBoldText = false
            p.textSize = 16f * sScale
            p.color = dropCol
            c.drawText(cap.subtitle, leftX + dropOff, baseY + 6f * sScale + dropOff, p)
            p.color = Color.argb(aInt, ar, ag, ab)
            c.drawText(cap.subtitle, leftX, baseY + 6f * sScale, p)
          }
        }
      }
    }

    // Upload Bitmap cleanly (only when redrawn) and composite over FBO 0 with GPU transition shaders
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    GLES30.glViewport(0, 0, screenW, screenH)
    GLES30.glDisable(GLES30.GL_DEPTH_TEST)
    GLES30.glEnable(GLES30.GL_BLEND)
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, overlayTexId)
    if (!overlayTexAllocated) {
      GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, overlayBmp, 0)
      overlayTexAllocated = true
    } else if (needsRedraw) {
      GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, overlayBmp)
    }

    overlayShader.use()
    overlayShader.setInt("uOverlayTex", 0)
    overlayShader.setFloat("uTime", t)
    overlayShader.setFloat("uGlitch", cap.glitchBurst.coerceIn(0f, 1f))
    overlayShader.setFloat("uFlash", cap.flashAmount.coerceIn(0f, 1f))
    overlayShader.setVec3("uFlashColor", cap.flashColor)
    overlayShader.setFloat("uWhip", cap.whipStreak.coerceIn(-1f, 1f))
    overlayShader.setFloat("uShutter", cap.shutterWipe.coerceIn(0f, 1f))
    overlayShader.setInt("uShutterStyle", cap.shutterStyle)
    overlayShader.setFloat("uPulse", cap.pulseEnergy.coerceIn(0f, 1f))
    quad.draw()

    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    GLES30.glDisable(GLES30.GL_BLEND)
    GLES30.glEnable(GLES30.GL_DEPTH_TEST)
  }

  private fun disposeGlOnly() {
    glInitialized = false
    arrivalDiorama = null
    heliRenderer = null
    overlayQuad?.dispose()
    overlayQuad = null
    if (overlayTexId != 0) {
      GLES30.glDeleteTextures(1, intArrayOf(overlayTexId), 0)
      overlayTexId = 0
    }
    overlayTexAllocated = false
    overlayShader.dispose()
    worldRenderer.dispose()
  }

  fun dispose() {
    disposeGlOnly()
    if (!overlayBmp.isRecycled) overlayBmp.recycle()
  }

  companion object {
    private val AIRLOCK_FX_XS = floatArrayOf(-1.8f, 0f, 1.8f)

    private const val OVERLAY_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
layout(location = 2) in vec2 aUv;
out vec2 vUv;
void main() {
  vUv = aUv;
  gl_Position = vec4(aPos.xy, 0.0, 1.0);
}
"""

    private const val OVERLAY_FRAG = """#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uOverlayTex;
uniform float uTime;
uniform float uGlitch;
uniform float uFlash;
uniform vec3 uFlashColor;
uniform float uWhip;
uniform float uShutter;
uniform int uShutterStyle;
uniform float uPulse;
out vec4 fragColor;

float hash12(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

void main() {
  // Flip V because GLUtils.texImage2D uploads top Bitmap row (y=0) at v=0, while screen top is v=1.
  vec2 uv = vec2(vUv.x, 1.0 - vUv.y);

  // 1. Glitch band tear & RGB split on overlay HUD + static bars (fast single-tap path when calm)
  vec4 col;
  if (uGlitch > 0.01) {
    float slice = floor(vUv.y * 32.0);
    float sliceNoise = hash12(vec2(slice, floor(uTime * 28.0)));
    float tearGate = step(1.0 - uGlitch * 0.55, sliceNoise);
    float tearShift = (sliceNoise - 0.5) * 0.075 * uGlitch * tearGate;
    float chromaShift = 0.009 * uGlitch;

    vec2 uvR = clamp(vec2(uv.x + tearShift + chromaShift, uv.y), 0.001, 0.999);
    vec2 uvG = clamp(vec2(uv.x + tearShift, uv.y), 0.001, 0.999);
    vec2 uvB = clamp(vec2(uv.x + tearShift - chromaShift, uv.y), 0.001, 0.999);

    vec4 texR = texture(uOverlayTex, uvR);
    vec4 texG = texture(uOverlayTex, uvG);
    vec4 texB = texture(uOverlayTex, uvB);
    col = vec4(texR.r, texG.g, texB.b, max(texG.a, max(texR.a, texB.a) * 0.85));

    float scanBar = tearGate * uGlitch * 0.38;
    vec3 tearTint = mix(vec3(0.0, 0.90, 1.0), vec3(1.0, 0.28, 0.28), step(0.5, sliceNoise));
    col.rgb = mix(col.rgb, tearTint, scanBar * 0.65);
    col.a = max(col.a, scanBar * 0.55);
  } else {
    col = texture(uOverlayTex, clamp(uv, 0.001, 0.999));
  }

  // 2. Whip-pan horizontal speed streaks
  float whipMag = abs(uWhip);
  if (whipMag > 0.01) {
    float streakBand = floor(vUv.y * 54.0);
    float rnd = hash12(vec2(streakBand, floor(uTime * 42.0)));
    float streakMask = smoothstep(0.35, 0.98, rnd) * whipMag;
    float edgeWeight = smoothstep(0.10, 0.48, abs(vUv.x - 0.5)) * 0.75 + 0.25;
    float smearAlpha = streakMask * edgeWeight * 0.42 + whipMag * 0.14;
    vec3 streakCol = mix(vec3(0.75, 0.95, 1.0), uFlashColor, 0.5);
    col.rgb = mix(col.rgb, streakCol, smearAlpha);
    col.a = max(col.a, smearAlpha);
  }

  // 3. Mechanical shutter wipes (1: diagonal blade, 2: bi-parting doors, 3: CRT collapse)
  if (uShutter > 0.005) {
    if (uShutterStyle == 1) {
      float diag = vUv.x * 0.75 + vUv.y * 0.45;
      float edge = uShutter * 1.25;
      if (diag < edge) {
        float seam = smoothstep(0.045, 0.0, edge - diag);
        col = vec4(mix(vec3(0.02, 0.03, 0.04), uFlashColor, seam), 1.0);
      }
    } else if (uShutterStyle == 2) {
      float halfGap = (1.0 - uShutter) * 0.52;
      float distCenter = abs(vUv.x - 0.5);
      if (distCenter > halfGap) {
        float seam = smoothstep(0.032, 0.0, distCenter - halfGap);
        col = vec4(mix(vec3(0.02, 0.03, 0.04), uFlashColor, seam), 1.0);
      }
    } else if (uShutterStyle == 3) {
      float openHalf = max(0.002, (1.0 - uShutter) * 0.52);
      float dy = abs(vUv.y - 0.5);
      if (dy > openHalf) {
        float beam = smoothstep(0.04, 0.0, dy - openHalf) * (1.0 - uShutter * 0.45);
        col = vec4(mix(vec3(0.01, 0.01, 0.015), vec3(0.85, 0.98, 1.0), beam), 1.0);
      }
    }
  }

  // 4. Beat-synced optical impact flash + horizontal anamorphic lens flare streak
  if (uFlash > 0.005) {
    float anamorphic = exp(-abs(vUv.y - 0.5) * 44.0) * (1.0 - abs(vUv.x - 0.5) * 0.75);
    float flareAlpha = clamp(uFlash * 0.42 + anamorphic * uFlash * 0.58, 0.0, 0.92);
    col.rgb = mix(col.rgb, uFlashColor, flareAlpha);
    col.a = max(col.a, flareAlpha);
  }

  // 5. Subtle reactive horror edge pulse during high-intensity beats
  float cornerDist = length(vUv - vec2(0.5)) * 1.414;
  float edgeGlow = smoothstep(0.72, 1.05, cornerDist) * uPulse * 0.14;
  if (edgeGlow > 0.005) {
    col.rgb = mix(col.rgb, uFlashColor * 0.85, edgeGlow);
    col.a = max(col.a, edgeGlow);
  }

  fragColor = col;
}
"""
  }
}
