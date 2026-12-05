package com.example.gles.cinematics

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.example.gles.core.GlMath
import com.example.gles.core.GlTexture
import com.example.gles.core.GpuMesh
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.core.TextureRegistry
import com.example.gles.core.Vec3
import com.example.gles.entities.BaseMonster
import com.example.gles.entities.MonsterSystem
import com.example.gles.entities.NpcSystem
import com.example.gles.entities.ParticleEffectsManager
import com.example.gles.entities.StationNpc
import com.example.gles.trailer.TrailerHeliRenderer
import com.example.gles.world.CameraRenderState
import com.example.gles.world.DoorEntity
import com.example.gles.world.DynamicPointLight
import com.example.gles.world.StationWorldRenderer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

enum class CinematicType {
  NONE,
  INTRO_ARRIVAL,
  INTRO_WAKEUP,
  NPC_DIALOGUE,
  COMPANION_FATE,
  FUSE_INSTALL,
  SERVER_BOOT,
  DOOR_UNLOCK,
  KEYCARD_INSPECT,
  CLUE_INSPECT,
  GUARD_INSPECT,
  AIRLOCK_OPEN,
  ESCAPE_VICTORY,
  GRAB_STRUGGLE,
  GRAB_KILL,
}

data class CinematicUiState(
  val active: Boolean = false,
  val type: CinematicType = CinematicType.NONE,
  val speaker: String = "",
  val role: String = "",
  val subtitle: String = "",
  val showSkip: Boolean = false,
  val npcChoicesVisible: Boolean = false,
  val canRecruitCompanion: Boolean = false,
  val lineIndex: Int = 0,
  val lineCount: Int = 0,
  val strugglePrompt: String = "",
)

class ArrivalDiorama(
  val spawnX: Float,
  val spawnZ: Float,
  meshes: MeshRegistry,
  textures: TextureRegistry,
) {
  private val shaftShell = meshes.track(MeshBuilders.createCylinder(4.4f, 4.4f, 34f, 12, openEnded = true))
  private val railMesh = meshes.track(MeshBuilders.createBox(0.18f, 34f, 0.18f))
  private val ringMesh = meshes.track(MeshBuilders.createTorus(3.85f, 0.09f, 6, 18))
  private val floorMesh = meshes.track(MeshBuilders.createBox(2.7f, 0.16f, 2.7f))
  private val ceilMesh = meshes.track(MeshBuilders.createBox(2.7f, 0.18f, 2.7f))
  private val sideWallMesh = meshes.track(MeshBuilders.createBox(0.14f, 2.45f, 2.68f))
  private val backWallMesh = meshes.track(MeshBuilders.createBox(2.68f, 2.45f, 0.14f))
  private val frontLowerMesh = meshes.track(MeshBuilders.createBox(2.68f, 0.86f, 0.16f))
  private val frontUpperMesh = meshes.track(MeshBuilders.createBox(2.68f, 0.48f, 0.16f))
  private val strutMesh = meshes.track(MeshBuilders.createBox(0.24f, 1.15f, 0.18f))
  private val glassMesh = meshes.track(MeshBuilders.createPlane(2.08f, 1.12f))
  private val screenMesh = meshes.track(MeshBuilders.createPlane(1.16f, 0.56f))
  private val cableMesh = meshes.track(MeshBuilders.createCylinder(0.055f, 0.055f, 6.0f, 8))
  private val beaconMesh = meshes.track(MeshBuilders.createSphere(0.11f, 8, 8))
  private val shadowBodyMesh = meshes.track(MeshBuilders.createCapsule(0.32f, 1.2f, 6, 10))
  private val shadowEyeMesh = meshes.track(MeshBuilders.createSphere(0.055f, 6, 6))

  private val telemetryTex: GlTexture = textures.track(GlTexture(createArrivalTelemetryBitmap(), repeat = false))

  private val ringHeights = FloatArray(8) { i -> -2f + i * 3.8f }
  var podY: Float = 14.5f
    private set
  private var podRotX = 0f
  private var podRotY = 0f
  private var podRotZ = 0f
  private var cableVisible = true
  private var beaconIntensity = 2.6f
  private var cabIntensity = 2.2f
  private var shadowVisible = false
  private var shadowX = 0f
  private var shadowY = 0f
  private var shadowZ = -2.35f

  fun update(elapsed: Float, tSec: Float) {
    if (elapsed < 2.0f) {
      val u = elapsed / 2.0f
      podY = 14.5f - u * 8.2f
      podRotX = sin(tSec * 7.5f) * 0.012f
      podRotY = 0f
      podRotZ = cos(tSec * 6.2f) * 0.012f
      cableVisible = true
      beaconIntensity = 2.6f + sin(tSec * 8.0f) * 1.4f
      cabIntensity = 2.2f
      shadowVisible = false
    } else if (elapsed < 3.9f) {
      val u = (elapsed - 2.0f) / 1.9f
      podY = 6.3f - u.pow(1.6f) * 5.7f
      podRotX = 0.08f * sin(u * PI.toFloat())
      podRotY = 0f
      podRotZ = -0.14f * u + sin(tSec * 24f) * 0.035f
      cableVisible = false
      beaconIntensity = 5.2f + sin(tSec * 22.0f) * 3.4f
      val arc = sin(tSec * 47f) * sin(tSec * 19f)
      cabIntensity = if (arc < -0.25f) 0.28f else 2.15f
      shadowVisible = elapsed < 3.5f
      shadowX = -2.4f + u * 5.0f
      shadowY = podY + 1.45f
      shadowZ = -2.35f
    } else {
      val u = min(1f, (elapsed - 3.9f) / 1.3f)
      val recoil = kotlin.math.exp(-u * 5.8f) * sin(u * 15f)
      val bounce = kotlin.math.exp(-u * 6.5f) * abs(sin(u * 14f)) * 0.35f
      podY = 0.15f + bounce
      podRotX = 0.11f + recoil * 0.07f
      podRotY = 0.06f
      podRotZ = -0.18f - recoil * 0.08f
      cableVisible = false
      beaconIntensity = if (u > 0.6f) 0.4f else 4.5f * (1f - u)
      cabIntensity = 0.25f + abs(recoil) * 0.8f
      shadowVisible = false
    }

    val ringStep = when {
      elapsed < 2.0f -> 0.085f
      elapsed < 3.9f -> 0.085f + ((elapsed - 2.0f) / 1.9f) * 0.34f
      else -> 0.02f * max(0f, 1f - (elapsed - 3.9f) / 0.8f)
    }
    for (i in ringHeights.indices) {
      ringHeights[i] = ((ringHeights[i] + ringStep) % 28f) - 2f
    }
  }

  fun fillCameraPose(elapsed: Float, tSec: Float, outCam: CameraRenderState) {
    val camX = spawnX
    val camY = podY + 1.48f
    val camZ = spawnZ + 0.42f
    var shake = 0.014f
    var pitch = -0.05f
    if (elapsed in 2.0f..3.9f) {
      shake = 0.048f
      pitch = -0.08f + sin(tSec * 18f) * 0.04f
    } else if (elapsed >= 3.9f) {
      val decay = max(0f, 1f - (elapsed - 3.9f) / 1.1f)
      shake = 0.095f * decay
      pitch = -0.26f
    }
    val yaw = sin(tSec * 1.8f) * 0.09f
    outCam.pos.set(
      camX + (Random.nextFloat() - 0.5f) * shake,
      camY + (Random.nextFloat() - 0.5f) * shake,
      camZ + (Random.nextFloat() - 0.5f) * shake,
    )
    val cp = cos(pitch)
    outCam.forward.set(sin(yaw) * cp, sin(pitch), -cos(yaw) * cp).normalize()
    outCam.right.set(cos(yaw), 0f, sin(yaw)).normalize()
    outCam.up.set(
      outCam.right.y * outCam.forward.z - outCam.right.z * outCam.forward.y,
      outCam.right.z * outCam.forward.x - outCam.right.x * outCam.forward.z,
      outCam.right.x * outCam.forward.y - outCam.right.y * outCam.forward.x,
    ).normalize()
    outCam.fovDeg = if (elapsed in 2.0f..3.9f) 82f else 76f
    outCam.flashlightOn = false
  }

  fun collectLights(outLights: MutableList<DynamicPointLight>) {
    outLights.add(DynamicPointLight(spawnX, podY + 2.1f, spawnZ - 0.8f, 1f, 0.17f, 0.17f, beaconIntensity, 8.0f))
    outLights.add(DynamicPointLight(spawnX, podY + 1.9f, spawnZ + 0.35f, 0.56f, 0.79f, 0.98f, cabIntensity, 6.5f))
  }

  fun drawOpaque(renderer: StationWorldRenderer) {
    val st = renderer.stack
    st.push()
    st.translate(spawnX, 0f, spawnZ)

    // Shaft shell & rails
    renderer.setMaterial(baseColorHex = 0x0b1015, roughness = 0.9f, metallic = 0.2f)
    st.push(); st.translate(0f, 14f, 0f); renderer.drawMesh(shaftShell); st.pop()

    renderer.setMaterial(baseColorHex = 0x10161c, metallic = 0.85f, roughness = 0.42f)
    for ((rx, rz) in arrayOf(-1.75f to -1.75f, 1.75f to -1.75f, -1.75f to 1.75f, 1.75f to 1.75f)) {
      st.push(); st.translate(rx, 14f, rz); renderer.drawMesh(railMesh); st.pop()
    }

    for (i in ringHeights.indices) {
      if (i % 2 == 0) renderer.setMaterial(baseColorHex = 0xff6b35, emissiveHex = 0xff6b35, emissiveIntensity = 1.6f, unlit = true)
      else renderer.setMaterial(baseColorHex = 0x10161c, metallic = 0.85f)
      st.push(); st.translate(0f, ringHeights[i], 0f); st.rotateX(GlMath.HALF_PI); renderer.drawMesh(ringMesh); st.pop()
    }

    // Pod cabin
    st.push()
    st.translate(0f, podY, 0f)
    st.rotateY(podRotY)
    st.rotateX(podRotX)
    st.rotateZ(podRotZ)

    renderer.setMaterial(baseColorHex = 0x10161c, metallic = 0.85f, roughness = 0.42f)
    st.push(); st.translate(0f, -0.08f, 0f); renderer.drawMesh(floorMesh); st.pop()
    if (cableVisible) {
      st.push(); st.translate(0f, 5.4f, 0f); renderer.drawMesh(cableMesh); st.pop()
    }

    renderer.setMaterial(baseColorHex = 0x1b252e, metallic = 0.78f, roughness = 0.36f)
    st.push(); st.translate(0f, 2.45f, 0f); renderer.drawMesh(ceilMesh); st.pop()
    st.push(); st.translate(-1.32f, 1.2f, 0f); renderer.drawMesh(sideWallMesh); st.pop()
    st.push(); st.translate(1.32f, 1.2f, 0f); renderer.drawMesh(sideWallMesh); st.pop()
    st.push(); st.translate(0f, 1.2f, 1.32f); renderer.drawMesh(backWallMesh); st.pop()
    st.push(); st.translate(0f, 0.43f, -1.30f); renderer.drawMesh(frontLowerMesh); st.pop()
    st.push(); st.translate(0f, 2.21f, -1.30f); renderer.drawMesh(frontUpperMesh); st.pop()

    renderer.setMaterial(baseColorHex = 0xd99b26, metallic = 0.35f, roughness = 0.55f)
    st.push(); st.translate(-1.14f, 1.42f, -1.30f); renderer.drawMesh(strutMesh); st.pop()
    st.push(); st.translate(1.14f, 1.42f, -1.30f); renderer.drawMesh(strutMesh); st.pop()

    renderer.setMaterial(diffuse = telemetryTex, unlit = true)
    st.push(); st.translate(0f, 0.72f, -1.19f); st.rotateX(-0.35f); renderer.drawMesh(screenMesh); st.pop()

    renderer.setMaterial(baseColorHex = 0xff2b2b, emissiveHex = 0xff2b2b, emissiveIntensity = 2.0f, unlit = true)
    st.push(); st.translate(-0.92f, 2.26f, -0.95f); renderer.drawMesh(beaconMesh); st.pop()
    st.push(); st.translate(0.92f, 2.26f, -0.95f); renderer.drawMesh(beaconMesh); st.pop()
    st.pop() // pod

    if (shadowVisible) {
      val eyePulse = 1.9f + 0.65f * sin(12.5f * podY)
      st.push()
      st.translate(shadowX, shadowY, shadowZ)
      st.rotateY(PI.toFloat() * 0.15f)
      st.rotateZ(sin(shadowX * 1.4f) * 0.12f)
      renderer.setMaterial(baseColorHex = 0x050304, unlit = true)
      renderer.drawMesh(shadowBodyMesh)
      renderer.setMaterial(baseColorHex = 0xff2222, emissiveHex = 0xff2222, emissiveIntensity = eyePulse, unlit = true)
      st.push(); st.translate(-0.11f, 0.62f, 0.25f); renderer.drawMesh(shadowEyeMesh); st.pop()
      st.push(); st.translate(0.11f, 0.62f, 0.25f); renderer.drawMesh(shadowEyeMesh); st.pop()
      st.pop()
    }

    st.pop()
  }

  fun drawTransparent(renderer: StationWorldRenderer) {
    val st = renderer.stack
    renderer.setMaterial(baseColorHex = 0x9ec8d8, alpha = 0.24f, roughness = 0.08f, metallic = 0.25f)
    st.push()
    st.translate(spawnX, podY, spawnZ)
    st.rotateY(podRotY)
    st.rotateX(podRotX)
    st.rotateZ(podRotZ)
    st.translate(0f, 1.42f, -1.28f)
    renderer.drawMesh(glassMesh)
    st.pop()
  }

  private fun createArrivalTelemetryBitmap(): Bitmap {
    val bmp = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(7, 16, 23))
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.style = Paint.Style.STROKE
    p.strokeWidth = 4f
    p.color = Color.rgb(255, 82, 82)
    c.drawRect(8f, 8f, 504f, 248f, p)

    p.style = Paint.Style.FILL
    p.color = Color.argb(40, 255, 82, 82)
    c.drawRect(14f, 14f, 498f, 58f, p)

    p.typeface = Typeface.MONOSPACE
    p.isFakeBoldText = true
    p.color = Color.rgb(255, 110, 99)
    p.textSize = 21f
    c.drawText("FREKANS-0 // KARANTİNA ŞAFTI", 26f, 44f, p)

    p.color = Color.rgb(57, 255, 136)
    p.textSize = 32f
    c.drawText("DERİNLİK: -420m", 26f, 108f, p)

    p.color = Color.rgb(255, 209, 128)
    p.textSize = 19f
    c.drawText("KABİN: ASANSÖR POD-04 [ACİL İNİŞ]", 26f, 152f, p)

    p.isFakeBoldText = false
    p.color = Color.rgb(128, 222, 234)
    p.textSize = 17f
    c.drawText("SİSMİK UYARI: ŞAFT HALATI GERİLİMİ KRİTİK", 26f, 192f, p)

    p.isFakeBoldText = true
    p.color = Color.rgb(255, 82, 82)
    p.textSize = 17f
    c.drawText("DURUM: KARANTİNA İHLALİ ALGILANDI", 26f, 224f, p)
    return bmp
  }
}

class CinematicManager {
  var type: CinematicType = CinematicType.NONE
    private set
  private var elapsed = 0f
  private var duration = 0f
  private var activeNpc: StationNpc? = null
  private var activeMonster: BaseMonster? = null
  private var npcLineIndex = 0
  private var phaseStage = 0
  private var activeLogLines: List<Pair<String, String>> = emptyList()

  // Reference camera origin/target
  private var camStartX = 0f
  private var camStartY = 1.65f
  private var camStartZ = 0f
  private var camTargetX = 0f
  private var camTargetY = 1.5f
  private var camTargetZ = 0f

  private var subtitle = ""
  private var speaker = ""
  private var role = ""
  private var strugglePrompt = ""
  private var onFinish: (() -> Unit)? = null
  private var onNpcTalkLine: ((StationNpc, String) -> Unit)? = null
  private var onLogTalkLine: ((String, String) -> Unit)? = null
  private var onSoundCue: ((String) -> Unit)? = null

  private val escapeHeliPose = TrailerHeliRenderer.HeliFlightPose()

  var arrivalDiorama: ArrivalDiorama? = null
    private set

  val isActive: Boolean
    get() = type != CinematicType.NONE

  val isEscapeVictory: Boolean
    get() = type == CinematicType.ESCAPE_VICTORY

  val escapeProgress: Float
    get() = if (type == CinematicType.ESCAPE_VICTORY) (elapsed / max(0.2f, duration)).coerceIn(0f, 1f) else 0f

  fun currentNpc(): StationNpc? = activeNpc

  fun currentLogLines(): List<Pair<String, String>> = activeLogLines

  fun startArrival(
    spawnX: Float,
    spawnZ: Float,
    renderer: StationWorldRenderer,
    onSpeak: (String, String, Float, Float) -> Unit,
    onCue: (String) -> Unit,
    onDone: () -> Unit,
  ) {
    arrivalDiorama = ArrivalDiorama(spawnX, spawnZ, renderer.meshes, renderer.textures)
    type = CinematicType.INTRO_ARRIVAL
    elapsed = 0f
    duration = 5.4f
    phaseStage = 0
    speaker = "KOMUTA MERKEZİ"
    role = "Asansör Pod-04"
    subtitle = "Acil iniş başlatıldı: Yeraltı Karantina Sektörü -420m..."
    onSoundCue = onCue
    onFinish = {
      arrivalDiorama = null
      startWakeup(spawnX, spawnZ, onDone)
    }
    onSpeak("komuta", "Karantina istasyonuna iniş başlatıldı. Şaft basıncı kritik.", 0.9f, 1.0f)
  }

  fun startWakeup(spawnX: Float, spawnZ: Float, onDone: () -> Unit) {
    type = CinematicType.INTRO_WAKEUP
    elapsed = 0f
    duration = 3.2f
    camStartX = spawnX
    camStartZ = spawnZ
    speaker = "OPERATÖR"
    role = "Ana Karantina Holü"
    subtitle = "Sistemler çevrimiçi... Hayatta kalanları bul, 3 sigortayı tak ve tahliye ol."
    onFinish = onDone
  }

  fun startNpcDialogue(
    npc: StationNpc,
    onLineSpoken: (StationNpc, String) -> Unit,
    onDone: () -> Unit,
  ) {
    type = CinematicType.NPC_DIALOGUE
    activeNpc = npc
    activeLogLines = emptyList()
    npcLineIndex = 0
    elapsed = 0f
    duration = 999f
    speaker = npc.name
    role = npc.role
    subtitle = npc.spec.lines.firstOrNull() ?: ""
    onNpcTalkLine = onLineSpoken
    onFinish = onDone
    if (subtitle.isNotEmpty()) onLineSpoken(npc, subtitle)
  }

  fun startLogDialogue(
    cinematicType: CinematicType,
    targetX: Float,
    targetY: Float,
    targetZ: Float,
    playerX: Float,
    playerZ: Float,
    speakerName: String,
    roleName: String,
    lines: List<String>,
    onLineSpoken: ((String, String) -> Unit)? = null,
    onDone: () -> Unit,
  ) {
    type = cinematicType
    activeNpc = null
    activeLogLines = lines.map { speakerName to it }
    npcLineIndex = 0
    elapsed = 0f
    duration = 999f
    camStartX = playerX
    camStartY = 1.45f
    camStartZ = playerZ
    camTargetX = targetX
    camTargetY = targetY
    camTargetZ = targetZ
    speaker = speakerName
    role = roleName
    subtitle = lines.firstOrNull() ?: ""
    onLogTalkLine = onLineSpoken
    onFinish = onDone
    if (subtitle.isNotEmpty()) onLogTalkLine?.invoke(speaker, subtitle)
  }

  fun advanceNpcDialogue(): Boolean {
    val npc = activeNpc
    if (npc != null) {
      npcLineIndex++
      if (npcLineIndex < npc.spec.lines.size) {
        subtitle = npc.spec.lines[npcLineIndex]
        onNpcTalkLine?.invoke(npc, subtitle)
        return true
      }
      finishNow()
      return false
    }
    if (activeLogLines.isNotEmpty()) {
      npcLineIndex++
      if (npcLineIndex < activeLogLines.size) {
        speaker = activeLogLines[npcLineIndex].first
        subtitle = activeLogLines[npcLineIndex].second
        onLogTalkLine?.invoke(speaker, subtitle)
        return true
      }
      finishNow()
      return false
    }
    return false
  }

  fun startCompanionFate(
    npc: StationNpc,
    monsters: MonsterSystem,
    particles: ParticleEffectsManager,
    onCue: (String) -> Unit,
    onDone: () -> Unit,
  ) {
    type = CinematicType.COMPANION_FATE
    activeNpc = npc
    elapsed = 0f
    duration = 4.2f
    phaseStage = 0
    speaker = npc.name
    role = "SON DİRENİŞ"
    subtitle = npc.spec.sacrificeLine
    onSoundCue = onCue
    onFinish = {
      npc.setFallenPose()
      for (m in monsters.all) {
        if (kotlin.math.hypot(m.x - npc.x, m.z - npc.z) < 12f) {
          m.applyTaserStun(6.0f)
        }
      }
      particles.emitShockwaveRing(npc.x, 0.4f, npc.z, npc.spec.weaponColorHex, 14f)
      particles.emitSparks(npc.x, 1.2f, npc.z, npc.spec.weaponColorHex, 28, 1.5f)
      onDone()
    }
    onCue("sacrifice_blast")
  }

  fun startGrabStruggle(
    monster: BaseMonster,
    playerX: Float,
    playerZ: Float,
    playerYaw: Float,
    taserCharges: Int,
    onDone: () -> Unit,
  ) {
    type = CinematicType.GRAB_STRUGGLE
    activeMonster = monster
    elapsed = 0f
    duration = 1.6f
    camStartX = playerX
    camStartY = 1.55f
    camStartZ = playerZ
    camTargetX = playerX - sin(playerYaw) * 0.9f
    camTargetZ = playerZ - cos(playerYaw) * 0.9f
    speaker = monster.name
    role = "YAKALANDIN!"
    subtitle = if (taserCharges > 0) "ŞOK CİHAZINI KULLAN!" else "YARATIK SENİ YAKALADI!"
    strugglePrompt = if (taserCharges > 0) "ŞOK İLE KURTUL" else "ÇIRPIN!"
    onFinish = onDone
  }

  fun startGrabKill(
    monster: BaseMonster,
    playerX: Float,
    playerZ: Float,
    playerYaw: Float,
    onDone: () -> Unit,
  ) {
    type = CinematicType.GRAB_KILL
    activeMonster = monster
    elapsed = 0f
    duration = 1.45f
    camStartX = playerX
    camStartY = 1.45f
    camStartZ = playerZ
    camTargetX = playerX - sin(playerYaw) * 0.72f
    camTargetZ = playerZ - cos(playerYaw) * 0.72f
    speaker = monster.name
    role = "ÖLÜMCÜL DARBE"
    subtitle = "${monster.name} karanlığın içine çekti..."
    strugglePrompt = ""
    onFinish = onDone
  }

  fun startInteractionFocus(
    cinematicType: CinematicType,
    targetX: Float,
    targetY: Float,
    targetZ: Float,
    playerX: Float,
    playerZ: Float,
    title: String,
    text: String,
    durSec: Float = 2.0f,
    onDone: () -> Unit,
  ) {
    type = cinematicType
    elapsed = 0f
    duration = durSec
    camStartX = playerX
    camStartY = 1.62f
    camStartZ = playerZ
    camTargetX = targetX
    camTargetY = targetY
    camTargetZ = targetZ
    speaker = title
    role = ""
    subtitle = text
    onFinish = onDone
  }

  fun skip() {
    if (type == CinematicType.NONE) return
    if (type == CinematicType.GRAB_KILL || type == CinematicType.GRAB_STRUGGLE) return
    finishNow()
  }

  private fun finishNow() {
    activeMonster?.clearGrabPose()
    activeMonster = null
    activeNpc = null
    val cb = onFinish
    onFinish = null
    type = CinematicType.NONE
    subtitle = ""
    speaker = ""
    role = ""
    strugglePrompt = ""
    cb?.invoke()
  }

  fun update(dt: Float, tSec: Float, particles: ParticleEffectsManager) {
    if (type == CinematicType.NONE) return
    elapsed += dt

    if (type == CinematicType.INTRO_ARRIVAL) {
      val diorama = arrivalDiorama
      diorama?.update(elapsed, tSec)
      if (elapsed >= 2.0f && phaseStage == 0) {
        phaseStage = 1
        speaker = "ALARM // ŞAFT-04"
        subtitle = "KABLO KOPTU! Acil frenler devre dışı — iniş hızlanıyor!"
        onSoundCue?.invoke("cable_snap")
      } else if (elapsed >= 3.9f && phaseStage == 1) {
        phaseStage = 2
        speaker = "ACİL ÇARPIŞMA"
        subtitle = "Kabin -420m zeminine çakıldı! Fenerini aç ve çıkış ara..."
        onSoundCue?.invoke("pod_crash")
      }
    } else if (type == CinematicType.COMPANION_FATE) {
      val npc = activeNpc
      if (npc != null) {
        val flashAmt = if (elapsed > 2.2f) ((elapsed - 2.2f) / 2.0f).coerceIn(0f, 1f) else 0f
        npc.poseForSacrifice(tSec, flashAmt)
        if (elapsed > 2.6f && phaseStage == 0) {
          phaseStage = 1
          particles.emitSparks(npc.x, 1.35f, npc.z, npc.spec.weaponColorHex, 18, 1.2f)
        }
      }
    } else if (type == CinematicType.GRAB_STRUGGLE || type == CinematicType.GRAB_KILL) {
      val m = activeMonster
      if (m != null) {
        val bite = if (type == CinematicType.GRAB_KILL) (elapsed / duration).coerceIn(0f, 1f) else 0.15f
        val lookYaw = kotlin.math.atan2(camStartX - camTargetX, camStartZ - camTargetZ)
        m.setGrabPose(camTargetX, 0f, camTargetZ, lookYaw, bite)
      }
    }

    if (type != CinematicType.NPC_DIALOGUE && activeLogLines.isEmpty() && elapsed >= duration) {
      finishNow()
    }
  }

  private fun setRightAndOrthoUp(outCam: CameraRenderState) {
    val fx = outCam.forward.x
    val fz = outCam.forward.z
    val hLen = kotlin.math.hypot(fx, fz)
    if (hLen > 1e-4f) {
      outCam.right.set(-fz / hLen, 0f, fx / hLen)
    } else {
      outCam.right.set(1f, 0f, 0f)
    }
    setOrthoUp(outCam)
  }

  private fun setOrthoUp(outCam: CameraRenderState) {
    outCam.up.set(
      outCam.right.y * outCam.forward.z - outCam.right.z * outCam.forward.y,
      outCam.right.z * outCam.forward.x - outCam.right.x * outCam.forward.z,
      outCam.right.x * outCam.forward.y - outCam.right.y * outCam.forward.x,
    ).normalize()
  }

  fun applyCameraOverride(tSec: Float, outCam: CameraRenderState): Boolean {
    if (type == CinematicType.NONE) return false
    when (type) {
      CinematicType.INTRO_ARRIVAL -> {
        arrivalDiorama?.fillCameraPose(elapsed, tSec, outCam)
        return true
      }
      CinematicType.INTRO_WAKEUP -> {
        val u = (elapsed / duration).coerceIn(0f, 1f)
        val smooth = u * u * (3f - 2f * u)
        val y = GlMath.lerp(0.32f, 1.65f, smooth)
        val pitch = GlMath.lerp(-0.42f, 0f, smooth)
        outCam.pos.set(camStartX, y, camStartZ)
        outCam.forward.set(0f, sin(pitch), -cos(pitch)).normalize()
        outCam.right.set(1f, 0f, 0f)
        setOrthoUp(outCam)
        outCam.fovDeg = GlMath.lerp(82f, 72f, smooth)
        return true
      }
      CinematicType.NPC_DIALOGUE -> {
        val npc = activeNpc ?: return false
        val faceX = sin(npc.baseYaw)
        val faceZ = cos(npc.baseYaw)
        val targetY = if (npc.seated) 1.05f else 1.54f
        val camX = npc.x + faceX * 1.48f
        val camZ = npc.z + faceZ * 1.48f
        outCam.pos.set(camX, targetY - 0.03f, camZ)
        outCam.forward.set(npc.x - camX, 0.03f, npc.z - camZ).normalize()
        setRightAndOrthoUp(outCam)
        outCam.fovDeg = 54f
        return true
      }
      CinematicType.COMPANION_FATE -> {
        val npc = activeNpc ?: return false
        val u = (elapsed / duration).coerceIn(0f, 1f)
        val ang = npc.baseYaw + (u - 0.5f) * 0.65f
        val dist = 2.1f + u * 0.9f
        val cx = npc.x + sin(ang) * dist
        val cz = npc.z + cos(ang) * dist
        outCam.pos.set(cx, 1.48f, cz)
        outCam.forward.set(npc.x - cx, 1.38f - 1.48f, npc.z - cz).normalize()
        setRightAndOrthoUp(outCam)
        outCam.fovDeg = 58f
        return true
      }
      CinematicType.ESCAPE_VICTORY -> {
        val u = (elapsed / max(0.2f, duration)).coerceIn(0f, 1f)
        TrailerHeliRenderer.computeEscapePose(u, tSec, escapeHeliPose)
        val flyU = ((u - 0.28f) / 0.72f).coerceIn(0f, 1f)
        val blendRaw = ((u - 0.14f) / 0.46f).coerceIn(0f, 1f)
        val chaseBlend = blendRaw * blendRaw * (3f - 2f * blendRaw)

        val cam0X = 7.4f; val cam0Y = 1.65f; val cam0Z = 33.4f
        val cam1X = escapeHeliPose.x + 7.2f
        val cam1Y = escapeHeliPose.y + 1.4f
        val cam1Z = escapeHeliPose.z - 9.8f

        val cx = GlMath.lerp(cam0X, cam1X, chaseBlend)
        val cy = GlMath.lerp(cam0Y, cam1Y, chaseBlend)
        val cz = GlMath.lerp(cam0Z, cam1Z, chaseBlend)
        val lx = GlMath.lerp(TrailerHeliRenderer.PAD_X, escapeHeliPose.x - 1.5f * flyU, chaseBlend)
        val ly = GlMath.lerp(2.05f, escapeHeliPose.y - 0.85f, chaseBlend)
        val lz = GlMath.lerp(TrailerHeliRenderer.PAD_Z, escapeHeliPose.z + 2.2f, chaseBlend)

        outCam.pos.set(cx, cy, cz)
        outCam.forward.set(lx - cx, ly - cy, lz - cz).normalize()
        setRightAndOrthoUp(outCam)
        outCam.fovDeg = GlMath.lerp(66f, 74f, flyU)
        return true
      }
      CinematicType.GRAB_STRUGGLE, CinematicType.GRAB_KILL -> {
        val shake = if (type == CinematicType.GRAB_KILL) 0.08f else 0.045f
        val cy = if (type == CinematicType.GRAB_KILL) 1.38f else 1.52f
        outCam.pos.set(
          camStartX + (Random.nextFloat() - 0.5f) * shake,
          cy + (Random.nextFloat() - 0.5f) * shake,
          camStartZ + (Random.nextFloat() - 0.5f) * shake,
        )
        outCam.forward.set(camTargetX - camStartX, 1.68f - cy, camTargetZ - camStartZ).normalize()
        setRightAndOrthoUp(outCam)
        outCam.fovDeg = if (type == CinematicType.GRAB_KILL) 84f else 76f
        return true
      }
      else -> {
        val u = (elapsed / max(0.2f, duration)).coerceIn(0f, 1f)
        val smooth = u * u * (3f - 2f * u)
        val cx = GlMath.lerp(camStartX, camTargetX, smooth * 0.35f)
        val cz = GlMath.lerp(camStartZ, camTargetZ, smooth * 0.35f)
        outCam.pos.set(cx, camStartY, cz)
        outCam.forward.set(camTargetX - cx, camTargetY - camStartY, camTargetZ - cz).normalize()
        setRightAndOrthoUp(outCam)
        outCam.fovDeg = 60f
        return true
      }
    }
  }

  fun uiState(): CinematicUiState {
    if (type == CinematicType.NONE) return CinematicUiState()
    val npc = activeNpc
    val totalLines = npc?.spec?.lines?.size ?: activeLogLines.size
    val isLastLine = (type == CinematicType.NPC_DIALOGUE && npc != null && npcLineIndex >= npc.spec.lines.size - 1)
    return CinematicUiState(
      active = true,
      type = type,
      speaker = speaker,
      role = role,
      subtitle = subtitle,
      showSkip = type == CinematicType.INTRO_ARRIVAL || type == CinematicType.INTRO_WAKEUP,
      npcChoicesVisible = isLastLine,
      canRecruitCompanion = npc != null && npc.state == "IDLE",
      lineIndex = npcLineIndex,
      lineCount = totalLines,
      strugglePrompt = strugglePrompt,
    )
  }
}
