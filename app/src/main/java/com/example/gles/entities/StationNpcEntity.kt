package com.example.gles.entities

import com.example.gles.core.CharacterTextures
import com.example.gles.core.Color3
import com.example.gles.core.EntityAnimState
import com.example.gles.core.GlMath
import com.example.gles.core.GlTexture
import com.example.gles.core.GlbAnimator
import com.example.gles.core.GlbMatOverride
import com.example.gles.core.GlbMaterial
import com.example.gles.core.GlbModelAsset
import com.example.gles.core.GpuMesh
import com.example.gles.core.MaterialTexPair
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.core.ProceduralTextures
import com.example.gles.core.SculptedMeshes
import com.example.gles.core.TextureRegistry
import com.example.gles.core.Vec3
import com.example.gles.world.DoorEntity
import com.example.gles.world.DynamicPointLight
import com.example.gles.world.NpcSpec
import com.example.gles.world.StationMap
import com.example.gles.world.StationWorldRenderer
import com.example.gles.world.StationWorldState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class NpcGpuAssets(
  meshes: MeshRegistry,
  val textures: TextureRegistry,
  val lowMemoryMode: Boolean = false,
  requestedTexSize: Int = if (lowMemoryMode) 256 else 512,
  renderer: StationWorldRenderer? = null,
) {
  val texSize = requestedTexSize.coerceIn(256, 768)
  val aniso = if (lowMemoryMode) 1 else 4

  val docFModel: GlbModelAsset? = renderer?.loadGlbModel("models/npc_doctor_f.glb")
  val docMModel: GlbModelAsset? = renderer?.loadGlbModel("models/npc_doctor_m.glb")
  val soldierMModel: GlbModelAsset? = renderer?.loadGlbModel("models/npc_soldier_m.glb")
  val workerFModel: GlbModelAsset? = renderer?.loadGlbModel("models/npc_worker_f.glb")

  val docFAnim: GlbAnimator? = docFModel?.let { GlbAnimator(it) }
  val docMAnim: GlbAnimator? = docMModel?.let { GlbAnimator(it) }
  val soldierMAnim: GlbAnimator? = soldierMModel?.let { GlbAnimator(it) }
  val workerFAnim: GlbAnimator? = workerFModel?.let { GlbAnimator(it) }

  val armorPair: MaterialTexPair = try {
    CharacterTextures.createRustedArmorPair(textures, size = texSize, anisotropy = aniso)
  } catch (_: OutOfMemoryError) {
    CharacterTextures.createRustedArmorPair(textures, size = 256, anisotropy = 1)
  }

  val roundedBox: GpuMesh = meshes.track(SculptedMeshes.createRoundedBox(1f, 1f, 1f, power = 0.26f, rings = 10, sectors = 18))
  val torsoMale: GpuMesh = meshes.track(SculptedMeshes.createHumanTorso(female = false))
  val torsoFemale: GpuMesh = meshes.track(SculptedMeshes.createHumanTorso(female = true))
  val vestMale: GpuMesh = meshes.track(SculptedMeshes.createTacticalVest(female = false))
  val vestFemale: GpuMesh = meshes.track(SculptedMeshes.createTacticalVest(female = true))
  val cranium: GpuMesh = meshes.track(SculptedMeshes.createHumanCranium())
  val limb: GpuMesh = meshes.track(SculptedMeshes.createTaperedLimb(0.92f, 1.08f, 0.72f, sectors = 18))
  val unitCyl: GpuMesh = meshes.track(MeshBuilders.createCylinder(1f, 1f, 1f, 18))
  val unitSphere: GpuMesh = meshes.track(MeshBuilders.createSphere(1f, 16, 20))
  val unitTorus: GpuMesh = meshes.track(MeshBuilders.createTorus(1f, 0.22f, 10, 20))
  val bloodDisc: GpuMesh = meshes.track(MeshBuilders.createCircle(0.75f, 24))
}

class StationNpc(val spec: NpcSpec) {
  val id: String = spec.id
  val name: String = spec.name
  val role: String = spec.role
  var x: Float = spec.x
  var z: Float = spec.z
  var baseYaw: Float = spec.rotY
  var seated: Boolean = spec.seated
  val limping: Boolean = spec.bandaged
  var talked: Boolean = false
  var state: String = "IDLE" // IDLE | FOLLOW | COMBAT | FALLEN
  var hp: Float = 100f
  val maxHp: Float = 100f
  var combatDuration: Float = spec.combatDuration
  var combatTimer: Float = spec.combatDuration
  var fireCooldown: Float = 0.6f
  var calloutCooldown: Float = 5.0f
  var recoilAmt: Float = 0f
  var muzzleFlashTimer: Float = 0f

  private val blinkPhase = (spec.id.hashCode() and 0xFF) / 60f
  private var walkPhase = (spec.id.hashCode() and 0x7F) / 20f
  private var walkingNow = false
  private val animState = EntityAnimState(blinkPhase)
  private val handPosTmp = Vec3()

  // Animated joint state
  private var torsoY = 1.24f
  private var torsoPitch = 0f
  private var torsoYaw = 0f
  private var torsoScaleY = 1f
  private var headYaw = 0f
  private var headPitch = 0f
  private var jawDrop = 0f
  private var blinkAmt = 0f
  private var browLift = 0f
  private var leftLegHipX = 0f
  private var leftLegKneeX = 0f
  private var rightLegHipX = 0f
  private var rightLegKneeX = 0f
  private var leftShoulderX = -0.08f
  private var leftShoulderZ = 0f
  private var leftElbowX = -0.25f
  private var rightShoulderX = -0.65f
  private var rightElbowX = -0.85f
  private var sacrificeMode = false
  private var sacrificeFlash = 0f
  private var statusLightColorHex = spec.badgeHex
  private var statusLightIntensity = 0.45f

  // Per-NPC procedural diffuse + normal map textures
  private var coatPair: MaterialTexPair? = null
  private var vestPair: MaterialTexPair? = null
  private var skinPair: MaterialTexPair? = null
  private var hairTex: GlTexture? = null

  init {
    applyPostureImmediate()
  }

  fun initTextures(assets: NpcGpuAssets) {
    val t = assets.textures
    val texSize = assets.texSize.coerceIn(192, 512)
    val aniso = assets.aniso
    try {
      coatPair = CharacterTextures.createTacticalSuitPair(t, spec.coatColorHex, 0x1c2429, size = texSize, anisotropy = aniso)
      vestPair = CharacterTextures.createTacticalSuitPair(t, spec.accentColorHex, 0x10151a, size = texSize, anisotropy = aniso)
      skinPair = CharacterTextures.createDetailedSkinPair(t, spec.skinHex, spec.skinShadeHex, size = texSize)
      hairTex = t.track(GlTexture(ProceduralTextures.createHairBitmap(spec.hairColorHex), repeat = false, anisotropyLevel = aniso))
    } catch (_: OutOfMemoryError) {
      coatPair = CharacterTextures.createTacticalSuitPair(t, spec.coatColorHex, 0x1c2429, size = 192, anisotropy = 1)
      vestPair = CharacterTextures.createTacticalSuitPair(t, spec.accentColorHex, 0x10151a, size = 192, anisotropy = 1)
      skinPair = CharacterTextures.createDetailedSkinPair(t, spec.skinHex, spec.skinShadeHex, size = 192)
      hairTex = t.track(GlTexture(ProceduralTextures.createHairBitmap(spec.hairColorHex), repeat = false, anisotropyLevel = 1))
    }
  }

  private fun applyPostureImmediate() {
    if (seated) {
      torsoY = 0.74f
      leftLegHipX = -1.42f
      leftLegKneeX = 1.15f
      rightLegHipX = -1.32f
      rightLegKneeX = 0.72f
    } else {
      torsoY = 1.24f
      leftLegHipX = 0f
      leftLegKneeX = 0f
      rightLegHipX = 0f
      rightLegKneeX = 0f
    }
  }

  fun activateCompanion(durationSec: Float? = null) {
    seated = false
    sacrificeMode = false
    applyPostureImmediate()
    state = "FOLLOW"
    hp = maxHp
    combatDuration = durationSec ?: spec.combatDuration
    combatTimer = combatDuration
    fireCooldown = 0.5f
    calloutCooldown = 3.5f
  }

  fun setFallenPose() {
    state = "FALLEN"
    seated = false
    sacrificeMode = false
    hp = 0f
    combatTimer = 0f
    muzzleFlashTimer = 0f
    statusLightColorHex = 0xff5252
    statusLightIntensity = 0.45f
  }

  fun poseForSacrifice(tSec: Float, flashAmt: Float) {
    seated = false
    sacrificeMode = true
    sacrificeFlash = flashAmt
    applyPostureImmediate()
    torsoPitch = -0.12f + flashAmt * 0.25f
    rightShoulderX = -1.45f - sin(tSec * 14f) * 0.08f
    rightElbowX = -0.15f
    leftShoulderX = -1.25f
    leftShoulderZ = -0.25f
    jawDrop = abs(sin(tSec * 18f)) * 0.018f
    muzzleFlashTimer = if (flashAmt > 0.35f) 0.1f else 0f
    statusLightColorHex = spec.weaponColorHex
    statusLightIntensity = 1.6f + flashAmt * 3.2f
  }

  fun updateIdle(tSec: Float, playerX: Float, playerZ: Float, isTalking: Boolean, talkPulse: Float = 0.6f) {
    if (state == "FALLEN") {
      statusLightIntensity = 0.24f + 0.20f * sin(tSec * 6.5f)
      return
    }
    sacrificeMode = false
    val breath = sin(tSec * (if (seated) 3.2f else 2.2f))
    torsoScaleY = 1f + breath * 0.016f

    val dx = playerX - x
    val dz = playerZ - z
    val dist = hypot(dx, dz)

    val blinkCycle = (tSec + blinkPhase) % 3.8f
    blinkAmt = if (blinkCycle > 3.64f) sin(((blinkCycle - 3.64f) / 0.16f) * PI.toFloat()) else 0f
    val bPulse = 0.78f + 0.22f * sin(tSec * 4.5f)
    statusLightIntensity = if (isTalking) 0.85f else 0.42f * bPulse

    if (state == "IDLE") {
      if (dist < 11.0f || isTalking) {
        val worldAngle = atan2(dx, dz)
        val rel = GlMath.wrapAngle(worldAngle - baseYaw).coerceIn(-1.05f, 1.05f)
        torsoYaw += (rel * 0.35f - torsoYaw) * 0.08f
        headYaw += (rel * 0.65f - headYaw) * 0.15f
        val targetPitch = if (seated) -0.26f else if (isTalking) sin(tSec * 5.2f) * 0.06f else 0f
        headPitch += (targetPitch - headPitch) * 0.12f
      } else {
        torsoYaw *= 0.94f
        headYaw = sin(tSec * 0.85f) * 0.28f
        headPitch = if (seated) -0.18f else 0.04f * sin(tSec * 1.1f)
      }
    }

    if (isTalking) {
      val speechOsc = abs(sin(tSec * 16.0f)) * (0.4f + talkPulse * 0.6f)
      jawDrop = speechOsc * 0.017f
      browLift = sin(tSec * 4.0f) * 0.004f
      if (seated) {
        rightShoulderX = -0.55f + sin(tSec * 3.4f) * 0.14f
        rightElbowX = -0.75f
        leftShoulderX = -0.95f + sin(tSec * 4.5f) * 0.22f
        leftElbowX = -0.65f
      } else {
        rightShoulderX = -0.78f + sin(tSec * 3.8f) * 0.18f
        rightElbowX = -0.68f
        leftShoulderX = -0.62f + cos(tSec * 4.2f) * 0.24f
        leftElbowX = -0.82f + sin(tSec * 5.0f) * 0.18f
      }
    } else if (state == "IDLE") {
      jawDrop = 0f
      browLift = 0f
      if (!talked && dist < 10.5f && !seated) {
        leftShoulderX = -1.65f
        leftShoulderZ = -0.35f - sin(tSec * 5.4f) * 0.24f
        leftElbowX = -0.55f + sin(tSec * 5.4f) * 0.25f
        rightShoulderX = -0.72f
        rightElbowX = -0.88f
      } else if (seated) {
        rightShoulderX = -0.42f
        rightElbowX = -0.62f
        leftShoulderX = -0.58f + breath * 0.05f
        leftElbowX = -0.45f
      } else {
        rightShoulderX = -0.65f + breath * 0.04f
        rightElbowX = -0.85f
        leftShoulderX = -0.08f + breath * 0.03f
        leftShoulderZ = 0f
        leftElbowX = -0.25f
      }
    }
  }

  fun updateCompanion(
    dt: Float,
    tSec: Float,
    playerX: Float,
    playerZ: Float,
    monsters: List<BaseMonster>,
    doors: List<DoorEntity>?,
    onFireShot: (StationNpc, BaseMonster, Vec3, Vec3) -> Unit,
    onFallOrExpire: (StationNpc, BaseMonster?) -> Unit,
    onCallout: (StationNpc, String) -> Unit,
  ) {
    if (state != "FOLLOW" && state != "COMBAT") return

    combatTimer = max(0f, combatTimer - dt)
    fireCooldown = max(0f, fireCooldown - dt)
    calloutCooldown = max(0f, calloutCooldown - dt)
    recoilAmt = max(0f, recoilAmt - dt * 5.5f)
    muzzleFlashTimer = max(0f, muzzleFlashTimer - dt)

    var closestM: BaseMonster? = null
    var closestDist = 99f
    var combatTarget: BaseMonster? = null
    var combatDist = 99f
    for (m in monsters) {
      val d = hypot(m.x - x, m.z - z)
      if (d < closestDist) {
        closestDist = d
        closestM = m
      }
      if (d < 13.0f && d < combatDist && StationMap.hasLineOfSight(x, z, m.x, m.z, doors)) {
        combatDist = d
        combatTarget = m
      }
    }

    if (closestM != null && closestDist < 2.1f && closestM.shockTimer <= 0.05f) {
      hp = max(0f, hp - 26f * dt)
    }

    if (hp <= 0f || combatTimer <= 0f) {
      onFallOrExpire(this, closestM)
      return
    }

    state = if (combatTarget != null) "COMBAT" else "FOLLOW"

    val pDist = hypot(playerX - x, playerZ - z)
    var moveSpeed = 0f
    var desiredX = x
    var desiredZ = z

    if (pDist > 2.55f) {
      val curG = StationMap.worldToGrid(x, z)
      val tgtG = StationMap.worldToGrid(playerX, playerZ)
      val step = StationMap.findNextStepBFS(curG.gx, curG.gz, tgtG.gx, tgtG.gz, doors)
      val dest = if (step != null) StationMap.gridToWorld(step.gx, step.gz) else com.example.gles.world.WorldXZ(playerX, playerZ)
      desiredX = dest.x
      desiredZ = dest.z
      moveSpeed = if (pDist > 6.5f) 4.35f else 3.25f
      if (limping) moveSpeed *= 0.78f
    } else if (combatTarget != null && combatDist < 3.6f) {
      val awayX = x - combatTarget.x
      val awayZ = z - combatTarget.z
      val len = hypot(awayX, awayZ).coerceAtLeast(1f)
      desiredX = x + (awayX / len) * 2.0f
      desiredZ = z + (awayZ / len) * 2.0f
      moveSpeed = 2.0f
    }

    var moved = false
    if (moveSpeed > 0.05f) {
      val mdx = desiredX - x
      val mdz = desiredZ - z
      val mlen = hypot(mdx, mdz)
      if (mlen > 0.08f) {
        val vx = (mdx / mlen) * moveSpeed * dt
        val vz = (mdz / mlen) * moveSpeed * dt
        val r = 0.34f
        if (!StationMap.checkCollision(x + vx, z, r, true, doors)) {
          x += vx
          moved = true
        }
        if (!StationMap.checkCollision(x, z + vz, r, true, doors)) {
          z += vz
          moved = true
        }
      }
    }

    val aimX = when {
      combatTarget != null -> combatTarget.x
      moved -> desiredX
      else -> playerX
    }
    val aimZ = when {
      combatTarget != null -> combatTarget.z
      moved -> desiredZ
      else -> playerZ
    }
    val targetYaw = atan2(aimX - x, aimZ - z)
    baseYaw = GlMath.lerpAngle(baseYaw, targetYaw, min(1f, dt * 8.5f))
    torsoYaw = 0f
    headYaw = 0f

    walkingNow = moved
    if (moved) {
      walkPhase += dt * (if (moveSpeed > 3.5f) 11.5f else 8.2f)
      val stride = sin(walkPhase) * 0.52f
      leftLegHipX = stride
      leftLegKneeX = max(0f, -stride * 0.85f)
      rightLegHipX = -stride * (if (limping) 0.55f else 1.0f)
      rightLegKneeX = max(0f, stride * 0.85f)
      torsoY = 1.24f + abs(sin(walkPhase)) * 0.035f
    } else {
      leftLegHipX *= 0.84f
      leftLegKneeX *= 0.84f
      rightLegHipX *= 0.84f
      rightLegKneeX *= 0.84f
      torsoY = 1.24f
    }

    if (combatTarget != null) {
      rightShoulderX = -1.48f + recoilAmt * 0.28f
      rightElbowX = -0.14f
      leftShoulderX = -1.18f
      leftShoulderZ = 0.24f
      leftElbowX = -0.58f

      if (fireCooldown <= 0f) {
        fireCooldown = if (spec.weaponType == "TACTICAL_CARBINE") 1.35f else 1.75f
        recoilAmt = 1.0f
        muzzleFlashTimer = 0.085f
        val fwdX = sin(baseYaw)
        val fwdZ = cos(baseYaw)
        // Right hand sits at local -X, which under rotateY(baseYaw) maps to (-cos(baseYaw), 0, +sin(baseYaw))
        val rightHandX = -cos(baseYaw)
        val rightHandZ = sin(baseYaw)
        val isSoldier = id == "npc_murat"
        val muzzleDist = if (isSoldier) 0.70f else 0.64f
        val latOff = if (isSoldier) 0.14f else 0.19f
        val muzzleY = if (isSoldier) 1.25f else 1.00f
        val muzzle = Vec3(
          x + fwdX * muzzleDist + rightHandX * latOff,
          muzzleY,
          z + fwdZ * muzzleDist + rightHandZ * latOff,
        )
        val hitY = if (combatTarget.y > 1.8f) combatTarget.y - 0.35f else combatTarget.y + 1.32f
        val hit = Vec3(combatTarget.x, hitY, combatTarget.z)
        onFireShot(this, combatTarget, muzzle, hit)
        if (calloutCooldown <= 0f && spec.combatLines.isNotEmpty()) {
          calloutCooldown = 13.0f
          val line = spec.combatLines[((tSec * 10f).toInt()) % spec.combatLines.size]
          onCallout(this, line)
        }
      }
    } else {
      rightShoulderX = -0.78f + sin(tSec * 2.5f) * 0.04f
      rightElbowX = -0.62f
      leftShoulderX = -0.45f
      leftShoulderZ = 0.14f
      leftElbowX = -0.72f
    }

    updateIdle(tSec, playerX, playerZ, false, 0f)
  }

  fun appendStatusLight(outLights: MutableList<DynamicPointLight>) {
    val c = com.example.gles.core.Color3.fromHex(statusLightColorHex)
    val ly = if (state == "FALLEN") 0.55f else if (seated) 1.22f else 1.72f
    outLights.add(DynamicPointLight(x, ly, z, c.r, c.g, c.b, statusLightIntensity, 7.2f))
  }

  private fun resolveNpcMat(mat: GlbMaterial): GlbMatOverride {
    val shade = 0.78f
    fun col(hex: Int, mult: Float = shade, rough: Float = 0.62f, met: Float = 0.08f): GlbMatOverride {
      val c = Color3.fromHex(hex)
      return GlbMatOverride(r = c.r * mult, g = c.g * mult, b = c.b * mult, roughness = rough, metallic = met)
    }
    return when (mat.name) {
      "VanguardBodyMat" -> GlbMatOverride(
        r = 0.78f, g = 0.84f, b = 0.90f,
        roughness = 0.42f, metallic = 0.48f,
      )
      "Vanguard_VisorMat" -> GlbMatOverride(
        r = 0.70f, g = 0.95f, b = 1.0f,
        emissiveHex = spec.badgeHex, emissiveIntensity = 0.72f,
        roughness = 0.16f, metallic = 0.65f,
      )
      "Skin" -> col(spec.skinHex, mult = 0.72f, rough = 0.54f, met = 0.04f)
      "Hair" -> col(spec.hairColorHex, mult = 0.75f, rough = 0.78f)
      "Main", "Shirt" -> col(spec.coatColorHex, mult = 0.76f, rough = 0.68f, met = 0.08f)
      "Black", "Vest", "DarkGreen" -> col(spec.accentColorHex, mult = 0.72f, rough = 0.52f, met = 0.22f)
      "Helmet" -> col(0x28343e, mult = 0.82f, rough = 0.36f, met = 0.55f)
      "Hat" -> col(0x8c6d1f, mult = 0.76f, rough = 0.44f, met = 0.15f)
      "Pants" -> col(0x1f2830, mult = 0.80f, rough = 0.74f)
      "Brown" -> col(0x2e2118, mult = 0.80f, rough = 0.58f)
      "Face" -> GlbMatOverride(r = 0.84f, g = 0.80f, b = 0.76f, roughness = 0.28f, metallic = 0.03f)
      else -> GlbMatOverride(
        r = (mat.baseR * 0.8f).coerceAtLeast(0.12f),
        g = (mat.baseG * 0.8f).coerceAtLeast(0.12f),
        b = (mat.baseB * 0.8f).coerceAtLeast(0.12f),
        roughness = mat.roughness,
        metallic = mat.metallic,
      )
    }
  }

  fun drawOpaque(renderer: StationWorldRenderer, assets: NpcGpuAssets, timeSec: Float = 0f) {
    val st = renderer.stack
    val (modelAsset, anim) = when (id) {
      "npc_selin" -> assets.docFModel to assets.docFAnim
      "npc_murat" -> assets.soldierMModel to assets.soldierMAnim
      "npc_zeynep" -> assets.workerFModel to assets.workerFAnim
      else -> assets.docMModel to assets.docMAnim
    }
    if (modelAsset != null && anim != null) {
      val dt = animState.updateSpatial(x, z, baseYaw, timeSec)
      val moving = walkingNow || animState.smoothedSpeed > 0.20f
      val isSoldier = id == "npc_murat"
      val isCombat = state == "COMBAT" || sacrificeMode
      val (clipName, loop, rate) = when {
        state == "FALLEN" -> Triple("Defeat", false, 1.0f)
        seated -> Triple("SitDown", false, 1.0f)
        isSoldier && isCombat -> Triple(
          if (moving) "Walk" else "Idle",
          true,
          if (animState.smoothedSpeed > 3.6f) 1.26f else 1.02f,
        )
        isCombat -> Triple("Shoot_OneHanded", false, if (recoilAmt > 0.08f) 1.45f else 0f)
        moving -> Triple("Walk", true, if (animState.smoothedSpeed > 3.6f) 1.32f else 1.08f)
        else -> Triple("Idle", true, 1.0f)
      }
      val clip = modelAsset.findClip(clipName, "Idle")
      val breathPhase = timeSec * (if (isCombat) 3.4f else 1.9f) + x * 0.7f
      val breathX = sin(breathPhase) * (if (isCombat) 0.045f else 0.024f)
      val swayZ = sin(breathPhase * 0.5f) * 0.018f + (animState.turnRate * 0.05f).coerceIn(-0.14f, 0.14f)
      val talkAmt = if (jawDrop > 0.002f) (jawDrop * 12f).coerceIn(0f, 1f) else 0f
      val talkGesture = talkAmt * sin(timeSec * 5.2f + x)
      val recoilKick = recoilAmt * 0.24f
      val npcJointOverlay: ((String, FloatArray, Int, FloatArray, Int) -> Unit)? =
        if (state == "FALLEN") null else { nodeName, rotQuat, rotOff, _, _ ->
          when (nodeName) {
            "mixamorig:Spine1", "mixamorig:Spine2", "Spine_1", "Spine_2", "Torso" -> {
              GlbAnimator.rotateJointEuler(rotQuat, rotOff, breathX + talkGesture * 0.025f, headYaw * 0.14f, swayZ)
            }
            "mixamorig:Head", "Head" -> {
              val talkNod = if (talkAmt > 0.02f) sin(timeSec * 8.5f) * (0.04f + 0.04f * talkAmt) else sin(timeSec * 1.3f + z) * 0.04f
              GlbAnimator.rotateJointEuler(rotQuat, rotOff, headPitch * 0.6f + talkNod, headYaw * 0.45f, talkGesture * 0.04f)
            }
            "mixamorig:RightArm", "UpperArm.R" -> if (isSoldier && isCombat) {
              GlbAnimator.rotateJointEuler(rotQuat, rotOff, 1.35f - recoilKick, 0f, 0.50f)
            } else if (!isCombat && talkAmt > 0.05f) {
              GlbAnimator.rotateJointEuler(rotQuat, rotOff, -0.22f * talkAmt + talkGesture * 0.18f, 0f, 0.08f * talkAmt)
            }
            "mixamorig:RightForeArm", "Forearm.R" -> if (isSoldier && isCombat) {
              GlbAnimator.rotateJointEuler(rotQuat, rotOff, 0.50f + recoilKick * 0.35f, 0f, 0.20f)
            } else if (!isCombat && talkAmt > 0.05f) {
              GlbAnimator.rotateJointEuler(rotQuat, rotOff, -0.35f * talkAmt + sin(timeSec * 6.4f) * 0.16f * talkAmt, 0f, 0f)
            }
            "mixamorig:LeftArm", "UpperArm.L" -> if (isSoldier && isCombat) {
              GlbAnimator.rotateJointEuler(rotQuat, rotOff, -1.40f + recoilKick * 0.5f, 0f, 0.40f)
            } else if (!isCombat && talkAmt > 0.05f) {
              GlbAnimator.rotateJointEuler(rotQuat, rotOff, -0.14f * talkAmt - talkGesture * 0.12f, 0f, -0.06f * talkAmt)
            }
            "mixamorig:LeftForeArm", "Forearm.L" -> if (isSoldier && isCombat) {
              GlbAnimator.rotateJointEuler(rotQuat, rotOff, 0.60f, 0f, 0f)
            } else if (!isCombat && talkAmt > 0.05f) {
              GlbAnimator.rotateJointEuler(rotQuat, rotOff, -0.24f * talkAmt + cos(timeSec * 5.8f) * 0.12f * talkAmt, 0f, 0f)
            }
          }
        }

      st.push()
      st.translate(x, 0f, z)
      st.rotateY(baseYaw + headYaw * 0.35f)
      st.scale(0.98f, 0.98f, 0.98f)
      animState.stepAndDraw(
        animator = anim,
        renderer = renderer,
        clip = clip,
        dt = dt,
        loop = loop,
        rate = rate,
        transitionSec = 0.18f,
        jointOverlay = npcJointOverlay,
        matResolver = { mat -> resolveNpcMat(mat) },
      )

      if (isCombat && state != "FALLEN") {
        val hasHand = anim.getNodePosition(
          if (isSoldier) "mixamorig:RightHand" else "Fist.R",
          handPosTmp,
        )
        val hx = if (hasHand) handPosTmp.x else if (isSoldier) -0.14f else -0.19f
        val hy = if (hasHand) handPosTmp.y else if (isSoldier) 1.27f else 1.00f
        val hz = if (hasHand) handPosTmp.z else if (isSoldier) 0.32f else 0.48f
        val isCarbine = spec.weaponType == "TACTICAL_CARBINE"
        val kickZ = recoilAmt * 0.038f
        val kickPitch = -recoilAmt * 0.14f

        st.push()
        st.translate(hx, hy, hz - kickZ)
        st.rotateX(kickPitch)
        renderer.setMaterial(baseColorHex = 0x161e26, metallic = 0.85f, roughness = 0.26f)
        st.push(); st.translate(0f, 0.02f, if (isCarbine) 0.08f else 0.04f); st.scale(0.048f, 0.068f, if (isCarbine) 0.38f else 0.21f); renderer.drawMesh(assets.roundedBox); st.pop()
        st.push(); st.translate(0f, -0.045f, -0.01f); st.rotateX(-0.22f); st.scale(0.030f, 0.085f, 0.042f); renderer.drawMesh(assets.roundedBox); st.pop()
        val barrelLen = if (isCarbine) 0.28f else 0.16f
        val barrelZ = if (isCarbine) 0.30f else 0.16f
        st.push(); st.translate(0f, 0.026f, barrelZ); st.rotateX(GlMath.HALF_PI); st.scale(0.015f, barrelLen, 0.015f); renderer.drawMesh(assets.unitCyl); st.pop()
        renderer.setMaterial(baseColorHex = spec.weaponColorHex, emissiveHex = spec.weaponColorHex, emissiveIntensity = 0.72f, roughness = 0.24f)
        st.push(); st.translate(0f, 0.060f, if (isCarbine) 0.11f else 0.06f); st.scale(0.036f, 0.020f, 0.10f); renderer.drawMesh(assets.roundedBox); st.pop()

        if (muzzleFlashTimer > 0f) {
          val tipZ = barrelZ + barrelLen * 0.5f + 0.035f
          val flashScale = (muzzleFlashTimer / 0.085f).coerceIn(0.35f, 1.1f)
          renderer.setMaterial(baseColorHex = 0xffffff, emissiveHex = 0xfff3d6, emissiveIntensity = 2.5f, unlit = true)
          st.push(); st.translate(0f, 0.026f, tipZ); st.scale(0.030f * flashScale, 0.030f * flashScale, 0.055f * flashScale); renderer.drawMesh(assets.unitSphere); st.pop()
          renderer.setMaterial(baseColorHex = spec.weaponColorHex, emissiveHex = spec.weaponColorHex, emissiveIntensity = 2.0f, unlit = true)
          st.push(); st.translate(0f, 0.026f, tipZ + 0.055f); st.rotateX(GlMath.HALF_PI); st.scale(0.024f * flashScale, 0.13f * flashScale, 0.024f * flashScale); renderer.drawMesh(assets.unitCyl); st.pop()
        }
        st.pop()
      }
      st.pop()
      return
    }

    val isFemale = id == "npc_selin" || id == "npc_zeynep"
    val chestW = if (isFemale) 0.190f else 0.222f
    val waistW = if (isFemale) 0.145f else 0.175f
    val hasWeapon = state == "FOLLOW" || state == "COMBAT" || sacrificeMode

    val coatDiff = coatPair?.diffuse
    val coatNorm = coatPair?.normal
    val vestDiff = vestPair?.diffuse
    val vestNorm = vestPair?.normal
    val skinDiff = skinPair?.diffuse
    val skinNorm = skinPair?.normal

    st.push()
    if (state == "FALLEN") {
      st.translate(x, 0.14f, z)
      st.rotateZ(0.25f)
      st.rotateY(baseYaw)
      st.rotateX(-GlMath.HALF_PI + 0.15f)
    } else {
      st.translate(x, 0f, z)
      st.rotateY(baseYaw)
    }

    // Articulated anatomical legs (thigh + armored knee pad + calf + tactical boot)
    val hipY = if (seated) 0.34f else 0.86f
    for (side in intArrayOf(-1, 1)) {
      val hipRot = if (side < 0) leftLegHipX else rightLegHipX
      val kneeRot = if (side < 0) leftLegKneeX else rightLegKneeX
      val bandaged = side > 0 && spec.bandaged

      st.push()
      st.translate(side * 0.105f, hipY, 0f)
      st.rotateX(hipRot)
      renderer.setMaterial(diffuse = coatDiff, normal = coatNorm, baseColorHex = 0x26323d, roughness = 0.62f, metallic = 0.14f)
      st.push(); st.scale(0.072f, 0.072f, 0.072f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(0f, -0.22f, 0f); st.scale(0.082f, 0.44f, 0.086f); renderer.drawMesh(assets.limb); st.pop()

      st.push()
      st.translate(0f, -0.43f, 0f)
      st.rotateX(kneeRot)
      // Knee joint & protective tactical knee pad
      renderer.setMaterial(baseColorHex = 0x101418, roughness = 0.38f, metallic = 0.32f)
      st.push(); st.scale(0.064f, 0.064f, 0.064f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(0f, 0.01f, 0.06f); st.scale(0.11f, 0.11f, 0.06f); renderer.drawMesh(assets.roundedBox); st.pop()

      renderer.setMaterial(
        diffuse = if (bandaged) null else coatDiff,
        normal = if (bandaged) null else coatNorm,
        baseColorHex = if (bandaged) 0xd8d2c6 else 0x26323d,
        roughness = if (bandaged) 0.88f else 0.60f,
      )
      st.push(); st.translate(0f, -0.21f, 0f); st.scale(0.064f, 0.42f, 0.068f); renderer.drawMesh(assets.limb); st.pop()

      // Sculpted tactical boot (ankle cuff, sole, toe cap)
      renderer.setMaterial(baseColorHex = 0x12171d, roughness = 0.36f, metallic = 0.28f)
      st.push(); st.translate(0f, -0.35f, 0f); st.scale(0.068f, 0.09f, 0.072f); renderer.drawMesh(assets.unitCyl); st.pop()
      st.push(); st.translate(0f, -0.405f, 0.032f); st.scale(0.112f, 0.082f, 0.20f); renderer.drawMesh(assets.roundedBox); st.pop()
      st.push(); st.translate(0f, -0.415f, 0.118f); st.scale(0.054f, 0.038f, 0.068f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.pop()
      st.pop()
    }

    // Sculpted Torso + Tactical Vest + Harness + Utility Belt + Collar
    st.push()
    st.translate(0f, torsoY, 0f)
    st.rotateY(torsoYaw)
    st.rotateX(torsoPitch)
    st.scale(1f, torsoScaleY, 1f)

    renderer.setMaterial(diffuse = coatDiff, normal = coatNorm, roughness = 0.72f, metallic = 0.08f)
    renderer.drawMesh(if (isFemale) assets.torsoFemale else assets.torsoMale)

    renderer.setMaterial(diffuse = vestDiff, normal = vestNorm, roughness = 0.50f, metallic = 0.20f)
    st.push(); st.translate(0f, 0.07f, 0.008f); renderer.drawMesh(if (isFemale) assets.vestFemale else assets.vestMale); st.pop()

    // Shoulder harness straps & chest pouch
    renderer.setMaterial(baseColorHex = 0x141b22, roughness = 0.48f, metallic = 0.25f)
    for (sx in floatArrayOf(-0.105f, 0.105f)) {
      st.push(); st.translate(sx, 0.18f, 0.01f); st.scale(0.052f, 0.34f, 0.24f); renderer.drawMesh(assets.roundedBox); st.pop()
    }
    st.push(); st.translate(-0.085f, 0.02f, 0.155f); st.scale(0.095f, 0.11f, 0.045f); renderer.drawMesh(assets.roundedBox); st.pop()

    // Belt + metallic buckle + hip pouches
    renderer.setMaterial(baseColorHex = 0x101418, roughness = 0.38f, metallic = 0.30f)
    st.push(); st.translate(0f, -0.255f, 0f); st.scale(waistW * 2.38f, 0.068f, waistW * 1.62f); renderer.drawMesh(assets.roundedBox); st.pop()
    st.push(); st.translate(-waistW * 1.12f, -0.265f, 0.02f); st.scale(0.065f, 0.11f, 0.095f); renderer.drawMesh(assets.roundedBox); st.pop()
    st.push(); st.translate(waistW * 1.12f, -0.265f, 0.02f); st.scale(0.065f, 0.11f, 0.095f); renderer.drawMesh(assets.roundedBox); st.pop()
    renderer.setMaterial(baseColorHex = 0x9fb2bd, metallic = 0.85f, roughness = 0.22f)
    st.push(); st.translate(0f, -0.255f, waistW * 0.82f); st.scale(0.072f, 0.056f, 0.028f); renderer.drawMesh(assets.roundedBox); st.pop()

    // Collar
    renderer.setMaterial(diffuse = vestDiff, normal = vestNorm, roughness = 0.56f)
    st.push(); st.translate(0f, 0.365f, 0f); st.rotateX(GlMath.HALF_PI); st.scale(0.096f, 0.096f, 0.12f); renderer.drawMesh(assets.unitTorus); st.pop()

    if (spec.stethoscope) {
      renderer.setMaterial(baseColorHex = 0x182026, roughness = 0.42f)
      st.push(); st.translate(0f, 0.34f, 0.04f); st.rotateX(PI.toFloat() * 0.46f); st.scale(0.105f, 0.105f, 0.05f); renderer.drawMesh(assets.unitTorus); st.pop()
      renderer.setMaterial(baseColorHex = 0xb0bec5, metallic = 0.88f, roughness = 0.20f)
      st.push(); st.translate(-0.075f, 0.16f, 0.165f); st.rotateX(GlMath.HALF_PI); st.scale(0.026f, 0.014f, 0.026f); renderer.drawMesh(assets.unitCyl); st.pop()
    }

    // ID Badge + Subdued Shoulder Transponder
    renderer.setMaterial(baseColorHex = 0xbfc6cc, roughness = 0.42f)
    st.push(); st.translate(0.095f, 0.16f, 0.155f); st.scale(0.086f, 0.060f, 0.016f); renderer.drawMesh(assets.roundedBox); st.pop()
    renderer.setMaterial(baseColorHex = spec.badgeHex, emissiveHex = spec.badgeHex, emissiveIntensity = 0.45f, roughness = 0.3f)
    st.push(); st.translate(0.095f, 0.184f, 0.158f); st.scale(0.086f, 0.018f, 0.016f); renderer.drawMesh(assets.roundedBox); st.pop()
    st.push(); st.translate(-0.20f, 0.33f, 0.05f); st.scale(0.024f, 0.024f, 0.024f); renderer.drawMesh(assets.unitSphere); st.pop()

    // Neck
    renderer.setMaterial(diffuse = skinDiff, normal = skinNorm, roughness = 0.54f)
    st.push(); st.translate(0f, 0.415f, 0f); st.scale(0.056f, 0.155f, 0.056f); renderer.drawMesh(assets.limb); st.pop()

    // Sculpted Head + Cranium + Cheekbones + Nose + Ears + Recessed Realistic Eyes
    st.push()
    st.translate(0f, 0.56f, 0.01f)
    st.rotateY(headYaw)
    st.rotateX(headPitch)

    renderer.setMaterial(diffuse = skinDiff, normal = skinNorm, roughness = 0.54f)
    renderer.drawMesh(assets.cranium)
    st.push(); st.translate(-0.054f, -0.012f, 0.086f); st.scale(0.044f, 0.040f, 0.046f); renderer.drawMesh(assets.unitSphere); st.pop()
    st.push(); st.translate(0.054f, -0.012f, 0.086f); st.scale(0.044f, 0.040f, 0.046f); renderer.drawMesh(assets.unitSphere); st.pop()
    // Nose bridge + tip
    st.push(); st.translate(0f, 0.010f, 0.125f); st.rotateX(-0.28f); st.scale(0.014f, 0.052f, 0.015f); renderer.drawMesh(assets.limb); st.pop()
    st.push(); st.translate(0f, -0.014f, 0.138f); st.scale(0.015f, 0.014f, 0.015f); renderer.drawMesh(assets.unitSphere); st.pop()
    for (ex in floatArrayOf(-0.118f, 0.118f)) {
      st.push(); st.translate(ex, 0.005f, -0.005f); st.scale(0.014f, 0.032f, 0.022f); renderer.drawMesh(assets.unitSphere); st.pop()
    }

    // Recessed orbital hollows, muted sclera, lit realistic irises & heavy brow ridges
    for (side in intArrayOf(-1, 1)) {
      val ex = side * 0.041f
      // Darkened orbital socket + under-eye exhaustion shadow
      renderer.setMaterial(baseColorHex = spec.skinShadeHex, roughness = 0.72f)
      st.push(); st.translate(ex, 0.034f, 0.097f); st.scale(0.024f, 0.019f, 0.012f); renderer.drawMesh(assets.unitSphere); st.pop()
      renderer.setMaterial(baseColorHex = 0x3a2f2e, roughness = 0.76f)
      st.push(); st.translate(ex, 0.023f, 0.106f); st.scale(0.016f, 0.006f, 0.009f); renderer.drawMesh(assets.unitSphere); st.pop()

      // Muted, realistically recessed eyeball + lit iris + pupil
      renderer.setMaterial(baseColorHex = 0xc4bfb6, roughness = 0.22f)
      st.push(); st.translate(ex, 0.035f, 0.104f); st.scale(0.0145f, 0.0105f, 0.012f); renderer.drawMesh(assets.unitSphere); st.pop()
      renderer.setMaterial(baseColorHex = spec.eyeColorHex, roughness = 0.14f, metallic = 0.06f)
      st.push(); st.translate(ex, 0.035f, 0.1135f); st.scale(0.0075f, 0.0075f, 0.004f); renderer.drawMesh(assets.unitSphere); st.pop()
      renderer.setMaterial(baseColorHex = 0x050708, roughness = 0.10f)
      st.push(); st.translate(ex, 0.035f, 0.115f); st.scale(0.0038f, 0.0038f, 0.003f); renderer.drawMesh(assets.unitSphere); st.pop()

      // Upper and lower eyelids + gaunt brow arch
      renderer.setMaterial(diffuse = skinDiff, normal = skinNorm, roughness = 0.56f)
      st.push(); st.translate(ex, 0.044f - blinkAmt * 0.008f, 0.107f); st.scale(0.018f, 0.0065f + blinkAmt * 0.014f, 0.015f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(ex, 0.027f, 0.106f); st.scale(0.016f, 0.004f, 0.013f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(ex, 0.056f + browLift * 0.5f, 0.112f); st.rotateZ(if (side < 0) 0.10f else -0.10f); st.scale(0.044f, 0.014f, 0.022f); renderer.drawMesh(assets.roundedBox); st.pop()

      renderer.setMaterial(diffuse = hairTex, roughness = 0.78f)
      st.push(); st.translate(ex, 0.061f + browLift, 0.116f); st.rotateZ(if (side < 0) 0.12f else -0.12f); st.scale(0.040f, 0.0085f, 0.014f); renderer.drawMesh(assets.roundedBox); st.pop()
    }

    if (spec.glasses) {
      renderer.setMaterial(baseColorHex = 0x12161a, metallic = 0.80f, roughness = 0.24f)
      for (gx in floatArrayOf(-0.041f, 0.041f)) {
        st.push(); st.translate(gx, 0.035f, 0.124f); st.scale(0.023f, 0.021f, 0.010f); renderer.drawMesh(assets.unitTorus); st.pop()
      }
      st.push(); st.translate(0f, 0.038f, 0.125f); st.scale(0.034f, 0.0045f, 0.0045f); renderer.drawMesh(assets.roundedBox); st.pop()
    }

    // Jaw, lips, optional sculpted beard & lowered respirator collar
    st.push()
    st.translate(0f, -0.036f - jawDrop, 0.024f)
    renderer.setMaterial(diffuse = skinDiff, normal = skinNorm, roughness = 0.54f)
    st.push(); st.translate(0f, -0.032f, 0.046f); st.scale(0.056f, 0.060f, 0.062f); renderer.drawMesh(assets.unitSphere); st.pop()
    renderer.setMaterial(baseColorHex = if (isFemale) 0x7c4643 else 0x6f453e, roughness = 0.48f)
    st.push(); st.translate(0f, -0.006f, 0.104f); st.scale(0.042f, 0.009f, 0.016f); renderer.drawMesh(assets.roundedBox); st.pop()
    st.push(); st.translate(0f, -0.017f, 0.102f); st.scale(0.038f, 0.010f, 0.016f); renderer.drawMesh(assets.roundedBox); st.pop()
    if (spec.beard) {
      renderer.setMaterial(diffuse = hairTex, roughness = 0.78f)
      st.push(); st.translate(0f, -0.040f, 0.052f); st.scale(0.062f, 0.058f, 0.064f); renderer.drawMesh(assets.unitSphere); st.pop()
    }
    renderer.setMaterial(diffuse = vestDiff, normal = vestNorm, roughness = 0.62f)
    st.push(); st.translate(0f, -0.064f, 0.02f); st.rotateX(PI.toFloat() * 0.48f); st.scale(0.068f, 0.068f, 0.08f); renderer.drawMesh(assets.unitTorus); st.pop()
    st.pop() // jaw

    // Tactical Helmet with Subdued Headlamp & Rim OR Hair
    if (spec.helmet) {
      renderer.setMaterial(diffuse = assets.armorPair.diffuse, normal = assets.armorPair.normal, baseColorHex = 0x2c363e, metallic = 0.55f, roughness = 0.36f)
      st.push(); st.translate(0f, 0.052f, -0.006f); st.scale(0.148f, 0.118f, 0.156f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(0f, 0.015f, -0.01f); st.rotateX(GlMath.HALF_PI); st.scale(0.132f, 0.140f, 0.08f); renderer.drawMesh(assets.unitTorus); st.pop()
      renderer.setMaterial(baseColorHex = 0x8db2bd, emissiveHex = 0x769aa6, emissiveIntensity = 0.55f, roughness = 0.25f)
      st.push(); st.translate(0f, 0.104f, 0.138f); st.scale(0.062f, 0.030f, 0.034f); renderer.drawMesh(assets.roundedBox); st.pop()
    } else {
      renderer.setMaterial(diffuse = hairTex, roughness = 0.72f)
      st.push(); st.translate(0f, 0.055f, -0.016f); st.scale(0.134f, 0.120f, 0.142f); renderer.drawMesh(assets.unitSphere); st.pop()
      if (spec.hairStyle == "BUN") {
        st.push(); st.translate(0f, 0.055f, -0.152f); st.scale(0.062f, 0.062f, 0.062f); renderer.drawMesh(assets.unitSphere); st.pop()
      } else if (spec.hairStyle == "BOB") {
        for (hx in floatArrayOf(-0.102f, 0.102f)) {
          st.push(); st.translate(hx, -0.032f, -0.018f); st.scale(0.036f, 0.185f, 0.042f); renderer.drawMesh(assets.limb); st.pop()
        }
        st.push(); st.translate(0f, -0.038f, -0.110f); st.scale(0.185f, 0.175f, 0.075f); renderer.drawMesh(assets.roundedBox); st.pop()
      }
      if (spec.bandaged) {
        renderer.setMaterial(baseColorHex = 0xd8d2c6, roughness = 0.88f)
        st.push(); st.translate(0f, 0.075f, 0f); st.rotateZ(0.08f); st.scale(0.146f, 0.046f, 0.146f); renderer.drawMesh(assets.unitCyl); st.pop()
      }
      if (spec.headset) {
        renderer.setMaterial(baseColorHex = 0x1a2229, metallic = 0.55f, roughness = 0.3f)
        st.push(); st.translate(0.126f, 0.005f, 0.005f); st.rotateZ(GlMath.HALF_PI); st.scale(0.024f, 0.022f, 0.024f); renderer.drawMesh(assets.unitCyl); st.pop()
        st.push(); st.translate(0.114f, -0.028f, 0.065f); st.rotateX(GlMath.HALF_PI); st.scale(0.006f, 0.12f, 0.006f); renderer.drawMesh(assets.unitCyl); st.pop()
      }
    }
    st.pop() // head

    // Articulated Arms + Gloved Hands + Props / Multi-part Weapons
    for (side in intArrayOf(-1, 1)) {
      val sRotX = if (side < 0) leftShoulderX else rightShoulderX
      val sRotZ = if (side < 0) leftShoulderZ else 0f
      val eRotX = if (side < 0) leftElbowX else rightElbowX

      st.push()
      st.translate(side * (chestW + 0.034f), 0.27f, 0f)
      st.rotateZ(sRotZ)
      st.rotateX(sRotX)

      renderer.setMaterial(diffuse = coatDiff, normal = coatNorm, roughness = 0.72f)
      st.push(); st.scale(0.062f, 0.062f, 0.062f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(0f, -0.135f, 0f); st.scale(0.052f, 0.27f, 0.052f); renderer.drawMesh(assets.limb); st.pop()

      st.push()
      st.translate(0f, -0.27f, 0f)
      st.rotateX(eRotX)
      renderer.setMaterial(diffuse = coatDiff, normal = coatNorm, roughness = 0.72f)
      st.push(); st.scale(0.046f, 0.046f, 0.046f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(0f, -0.13f, 0f); st.scale(0.044f, 0.26f, 0.044f); renderer.drawMesh(assets.limb); st.pop()

      // Gloved wrist cuff + palm + articulated fingers
      renderer.setMaterial(baseColorHex = 0x1a2229, roughness = 0.54f, metallic = 0.2f)
      st.push(); st.translate(0f, -0.258f, 0f); st.scale(0.060f, 0.052f, 0.050f); renderer.drawMesh(assets.roundedBox); st.pop()
      renderer.setMaterial(diffuse = skinDiff, normal = skinNorm, roughness = 0.46f)
      st.push(); st.translate(0f, -0.285f, 0.008f); st.scale(0.056f, 0.070f, 0.042f); renderer.drawMesh(assets.roundedBox); st.pop()
      for (fi in -1..1) {
        st.push(); st.translate(fi * 0.015f, -0.328f, 0.014f); st.rotateX(0.25f); st.scale(0.009f, 0.045f, 0.009f); renderer.drawMesh(assets.limb); st.pop()
      }

      if (!hasWeapon) {
        if (side > 0 && (spec.propType == "TABLET" || spec.propType == "PAD")) {
          val padHex = if (spec.propType == "PAD") 0x1c7885 else 0x267d4c
          renderer.setMaterial(baseColorHex = 0x1a2229, metallic = 0.6f, roughness = 0.3f)
          st.push(); st.translate(0f, -0.31f, 0.09f); st.scale(0.18f, 0.018f, 0.24f); renderer.drawMesh(assets.roundedBox); st.pop()
          renderer.setMaterial(baseColorHex = padHex, emissiveHex = padHex, emissiveIntensity = 0.50f, roughness = 0.22f)
          st.push(); st.translate(0f, -0.299f, 0.09f); st.scale(0.15f, 0.006f, 0.20f); renderer.drawMesh(assets.roundedBox); st.pop()
        } else if (side < 0 && spec.propType == "FLARE") {
          renderer.setMaterial(baseColorHex = 0xa83816, emissiveHex = 0xbf360c, emissiveIntensity = 0.70f, roughness = 0.42f)
          st.push(); st.translate(0f, -0.29f, 0.08f); st.rotateX(GlMath.HALF_PI); st.scale(0.022f, 0.22f, 0.022f); renderer.drawMesh(assets.unitCyl); st.pop()
        } else if (side > 0 && spec.propType == "BATON") {
          renderer.setMaterial(baseColorHex = 0x1c2833, metallic = 0.84f, roughness = 0.22f)
          st.push(); st.translate(0f, -0.30f, 0.14f); st.rotateX(PI.toFloat() / 2.2f); st.scale(0.022f, 0.36f, 0.022f); renderer.drawMesh(assets.unitCyl); st.pop()
          renderer.setMaterial(baseColorHex = 0x208899, emissiveHex = 0x00acc1, emissiveIntensity = 0.55f, roughness = 0.25f)
          st.push(); st.translate(0f, -0.33f, 0.31f); st.scale(0.028f, 0.028f, 0.028f); renderer.drawMesh(assets.unitSphere); st.pop()
        }
      } else if (side > 0) {
        val isCarbine = spec.weaponType == "TACTICAL_CARBINE"
        renderer.setMaterial(baseColorHex = 0x161e26, metallic = 0.85f, roughness = 0.25f)
        // Receiver + stock/grip + magazine + barrel + optic
        st.push(); st.translate(0f, -0.275f, 0.14f); st.scale(0.056f, 0.082f, if (isCarbine) 0.42f else 0.25f); renderer.drawMesh(assets.roundedBox); st.pop()
        st.push(); st.translate(0f, -0.33f, 0.14f); st.rotateX(-0.2f); st.scale(0.034f, 0.095f, 0.05f); renderer.drawMesh(assets.roundedBox); st.pop()
        st.push(); st.translate(0f, -0.265f, if (isCarbine) 0.42f else 0.30f); st.rotateX(GlMath.HALF_PI); st.scale(0.017f, if (isCarbine) 0.32f else 0.18f, 0.017f); renderer.drawMesh(assets.unitCyl); st.pop()
        renderer.setMaterial(baseColorHex = spec.weaponColorHex, emissiveHex = spec.weaponColorHex, emissiveIntensity = 0.55f, roughness = 0.25f)
        st.push(); st.translate(0f, -0.228f, 0.18f); st.scale(0.044f, 0.024f, 0.12f); renderer.drawMesh(assets.roundedBox); st.pop()
        if (muzzleFlashTimer > 0f) {
          renderer.setMaterial(baseColorHex = 0xffe0b2, emissiveHex = 0xffab40, emissiveIntensity = 2.4f, unlit = true)
          st.push(); st.translate(0f, -0.265f, if (isCarbine) 0.59f else 0.41f); st.scale(0.065f, 0.065f, 0.065f); renderer.drawMesh(assets.unitSphere); st.pop()
        }
      }

      st.pop() // elbow
      st.pop() // shoulder
    }

    st.pop() // torso
    st.pop() // npc root
  }
}

class NpcSystem(private val worldState: StationWorldState) {
  val npcs: List<StationNpc> = worldState.npcSpecs.map { StationNpc(it) }
  var assets: NpcGpuAssets? = null
    private set

  fun initGl(renderer: StationWorldRenderer) {
    val a = NpcGpuAssets(
      meshes = renderer.meshes,
      textures = renderer.textures,
      lowMemoryMode = renderer.lowMemoryMode,
      requestedTexSize = renderer.entityTexSize,
      renderer = renderer,
    )
    assets = a
    for (npc in npcs) {
      npc.initTextures(a)
    }
  }

  fun findById(id: String): StationNpc? = npcs.firstOrNull { it.id == id }

  fun activeCompanion(): StationNpc? = npcs.firstOrNull { it.state == "FOLLOW" || it.state == "COMBAT" }

  fun collectLights(outLights: MutableList<DynamicPointLight>, timeSec: Float) {
    for (npc in npcs) {
      npc.appendStatusLight(outLights)
    }
    // Fallen guard dim SOS strobe
    val fg = worldState.fallenGuardPos
    val pulse = 0.45f + 0.45f * sin(timeSec * 5f)
    outLights.add(DynamicPointLight(fg.x, 0.45f, fg.z + 0.45f, 1f, 0.18f, 0.14f, 0.48f * pulse, 3.6f))
  }

  fun drawOpaque(renderer: StationWorldRenderer, timeSec: Float = 0f) {
    val a = assets ?: return
    for (i in 0 until npcs.size) {
      val npc = npcs[i]
      if (!renderer.isVisibleNow(npc.x, npc.z, maxDistSq = 950f, marginCos = -0.22f, cullByWalls = true)) continue
      npc.drawOpaque(renderer, a, timeSec)
    }

    // Fallen Guard (Onur) in Karantina Koğuşu using rigged GLB Defeat pose
    val fg = worldState.fallenGuardPos
    if (!renderer.isVisibleNow(fg.x, fg.z, maxDistSq = 950f, marginCos = -0.22f, cullByWalls = true)) return
    val st = renderer.stack
    val fgModel = a.soldierMModel
    val fgAnim = a.soldierMAnim
    if (fgModel != null && fgAnim != null) {
      val defeatClip = fgModel.findClip("Defeat", "Idle")
      val pulse = 0.55f + 0.45f * sin(timeSec * 5f)
      st.push()
      st.translate(fg.x, 0f, fg.z)
      st.rotateY(0.7f)
      fgAnim.drawBlended(renderer, defeatClip, 2.5f, loop = false) { mat ->
        if (mat.name == "Vanguard_VisorMat") {
          GlbMatOverride(
            r = 0.72f, g = 0.14f, b = 0.12f,
            emissiveHex = 0xb71c1c, emissiveIntensity = 0.85f * pulse,
            roughness = 0.18f, metallic = 0.55f,
          )
        } else {
          GlbMatOverride(
            r = 0.52f, g = 0.46f, b = 0.46f,
            roughness = 0.46f, metallic = 0.42f,
            horrorSkin = 0.8f,
          )
        }
      }
      st.pop()
      return
    }

    st.push()
    st.translate(fg.x, 0f, fg.z)
    st.rotateY(0.7f)

    // Torso & Tactical Riot Vest lying prone/sideways
    st.push()
    st.translate(0f, 0.15f, 0f)
    st.rotateZ(0.24f)
    st.rotateX(-GlMath.HALF_PI + 0.12f)
    renderer.setMaterial(diffuse = a.armorPair.diffuse, normal = a.armorPair.normal, baseColorHex = 0x2a3844, roughness = 0.45f, metallic = 0.55f)
    renderer.drawMesh(a.torsoMale)
    st.push(); st.translate(0f, 0.06f, 0.01f); renderer.drawMesh(a.vestMale); st.pop()
    // Shoulder pauldrons
    for (sx in floatArrayOf(-0.24f, 0.24f)) {
      st.push(); st.translate(sx, 0.24f, 0f); st.scale(0.085f, 0.095f, 0.095f); renderer.drawMesh(a.unitSphere); st.pop()
    }
    // Helmet & Dim SOS Visor
    st.push()
    st.translate(-0.04f, 0.54f, 0.02f)
    renderer.drawMesh(a.cranium)
    st.push(); st.translate(0f, 0.04f, -0.01f); st.scale(0.148f, 0.122f, 0.155f); renderer.drawMesh(a.unitSphere); st.pop()
    renderer.setMaterial(baseColorHex = 0x991b18, emissiveHex = 0x8f1a14, emissiveIntensity = 0.65f, roughness = 0.30f)
    st.push(); st.translate(0f, 0.03f, 0.132f); st.scale(0.16f, 0.048f, 0.055f); renderer.drawMesh(a.roundedBox); st.pop()
    st.pop()
    st.pop()

    // Articulated fallen legs & heavy boots
    renderer.setMaterial(diffuse = a.armorPair.diffuse, normal = a.armorPair.normal, baseColorHex = 0x26323d, roughness = 0.72f)
    for (side in intArrayOf(-1, 1)) {
      st.push()
      st.translate(side * 0.13f, 0.085f, -0.35f)
      st.rotateY(side * -0.14f)
      st.rotateX(GlMath.HALF_PI)
      st.push(); st.translate(0f, -0.18f, 0f); st.scale(0.085f, 0.44f, 0.085f); renderer.drawMesh(a.limb); st.pop()
      st.push(); st.translate(0f, -0.58f, 0f); st.scale(0.068f, 0.42f, 0.068f); renderer.drawMesh(a.limb); st.pop()
      renderer.setMaterial(baseColorHex = 0x101418, roughness = 0.35f, metallic = 0.35f)
      st.push(); st.translate(0f, -0.80f, 0.04f); st.scale(0.115f, 0.09f, 0.21f); renderer.drawMesh(a.roundedBox); st.pop()
      st.pop()
    }
    // Fallen outstretched arm + dropped tactical carbine
    renderer.setMaterial(diffuse = a.armorPair.diffuse, normal = a.armorPair.normal, baseColorHex = 0x26323d, roughness = 0.65f)
    st.push(); st.translate(0.34f, 0.08f, 0.24f); st.rotateZ(-0.62f); st.rotateX(GlMath.HALF_PI); st.scale(0.055f, 0.52f, 0.055f); renderer.drawMesh(a.limb); st.pop()
    renderer.setMaterial(baseColorHex = 0x161e26, metallic = 0.85f, roughness = 0.25f)
    st.push(); st.translate(0.54f, 0.045f, 0.56f); st.rotateY(0.55f); st.scale(0.055f, 0.08f, 0.46f); renderer.drawMesh(a.roundedBox); st.pop()
    st.pop()
  }

  fun drawTransparent(renderer: StationWorldRenderer) {
    val a = assets ?: return
    for (i in 0 until npcs.size) {
      val npc = npcs[i]
      if (!renderer.isVisibleNow(npc.x, npc.z, maxDistSq = 950f, marginCos = -0.22f, cullByWalls = true)) continue
      if (npc.state == "FALLEN") {
        renderer.drawContactShadow(npc.x, npc.z, 1.20f, 1.35f, 0.45f)
      } else {
        renderer.drawContactShadow(npc.x, npc.z, 0.90f, 0.90f, 0.48f)
      }
    }

    val fg = worldState.fallenGuardPos
    if (!renderer.isVisibleNow(fg.x, fg.z, maxDistSq = 950f, marginCos = -0.22f, cullByWalls = true)) return
    renderer.drawContactShadow(fg.x, fg.z, 1.35f, 1.55f, 0.46f)
    val st = renderer.stack
    renderer.setMaterial(baseColorHex = 0x3b0406, alpha = 0.90f, roughness = 0.16f)
    st.push()
    st.translate(fg.x, 0f, fg.z)
    st.rotateY(0.7f)
    st.translate(0.08f, 0.012f, 0.05f)
    st.rotateX(-GlMath.HALF_PI)
    renderer.drawMesh(a.bloodDisc)
    st.pop()
  }
}
