package com.example.gles.entities

import com.example.gles.core.CharacterTextures
import com.example.gles.core.Color3
import com.example.gles.core.GlbAnimator
import com.example.gles.core.GlbMatOverride
import com.example.gles.core.GlbModelAsset
import com.example.gles.core.GpuMesh
import com.example.gles.core.MaterialTexPair
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.core.SculptedMeshes
import com.example.gles.core.GlMath
import com.example.gles.core.TextureRegistry
import com.example.gles.world.StationWorldRenderer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class MonsterGpuAssets(
  meshes: MeshRegistry,
  textures: TextureRegistry,
  lowMemoryMode: Boolean = false,
  requestedTexSize: Int = if (lowMemoryMode) 256 else 512,
  renderer: StationWorldRenderer? = null,
) {
  private val texSize = requestedTexSize.coerceIn(256, 768)
  private val aniso = if (lowMemoryMode) 1 else 4

  val redSinew: MaterialTexPair
  val corpseSinew: MaterialTexPair
  val acidChitin: MaterialTexPair
  val orangeSinew: MaterialTexPair
  val armorPair: MaterialTexPair

  val yankiModel: GlbModelAsset? = renderer?.loadGlbModel("models/monster_yanki.glb")
  val golgeModel: GlbModelAsset? = renderer?.loadGlbModel("models/monster_golge.glb")
  val surungenModel: GlbModelAsset? = renderer?.loadGlbModel("models/monster_surungen.glb")
  val nobetciModel: GlbModelAsset? = renderer?.loadGlbModel("models/monster_nobetci.glb")

  val yankiAnim: GlbAnimator? = yankiModel?.let { GlbAnimator(it) }
  val golgeAnim: GlbAnimator? = golgeModel?.let { GlbAnimator(it) }
  val surungenAnim: GlbAnimator? = surungenModel?.let { GlbAnimator(it) }
  val nobetciAnim: GlbAnimator? = nobetciModel?.let { GlbAnimator(it) }

  init {
    var rPair: MaterialTexPair
    var cPair: MaterialTexPair
    var aPair: MaterialTexPair
    var oPair: MaterialTexPair
    var mPair: MaterialTexPair
    try {
      rPair = CharacterTextures.createMonsterSkinPair(textures, 0x610c11, fleshBaseRgb = 0x220a0d, size = texSize, anisotropy = aniso)
      cPair = CharacterTextures.createMonsterSkinPair(textures, 0x1b2b34, fleshBaseRgb = 0x24292e, size = texSize, anisotropy = aniso)
      aPair = CharacterTextures.createChitinPair(textures, 0x121813, 0x2c381f, size = texSize, anisotropy = aniso)
      oPair = CharacterTextures.createMonsterSkinPair(textures, 0x6b210d, fleshBaseRgb = 0x29110d, size = texSize, anisotropy = aniso)
      mPair = CharacterTextures.createRustedArmorPair(textures, size = texSize, anisotropy = aniso)
    } catch (_: OutOfMemoryError) {
      rPair = CharacterTextures.createMonsterSkinPair(textures, 0x610c11, fleshBaseRgb = 0x220a0d, size = 256, anisotropy = 1)
      cPair = CharacterTextures.createMonsterSkinPair(textures, 0x1b2b34, fleshBaseRgb = 0x24292e, size = 256, anisotropy = 1)
      aPair = CharacterTextures.createChitinPair(textures, 0x121813, 0x2c381f, size = 256, anisotropy = 1)
      oPair = CharacterTextures.createMonsterSkinPair(textures, 0x6b210d, fleshBaseRgb = 0x29110d, size = 256, anisotropy = 1)
      mPair = CharacterTextures.createRustedArmorPair(textures, size = 256, anisotropy = 1)
    }
    redSinew = rPair
    corpseSinew = cPair
    acidChitin = aPair
    orangeSinew = oPair
    armorPair = mPair
  }

  // Fallback sculpted meshes & transparent sonar ring
  val unitSphere: GpuMesh = meshes.track(MeshBuilders.createSphere(1f, 14, 18))
  val roundedBox: GpuMesh = meshes.track(SculptedMeshes.createRoundedBox(1f, 1f, 1f, power = 0.24f, rings = 10, sectors = 16))
  val gauntTorso: GpuMesh = meshes.track(
    SculptedMeshes.createLathe(
      profile = listOf(
        Triple(0.001f, -0.44f, 0f),
        Triple(0.145f, -0.38f, 0f),
        Triple(0.105f, -0.14f, -0.025f),
        Triple(0.205f, 0.14f, 0.042f),
        Triple(0.245f, 0.30f, 0.032f),
        Triple(0.125f, 0.42f, 0.020f),
        Triple(0.001f, 0.44f, 0.020f),
      ),
      sectors = 18, xScale = 1.15f, zScale = 0.70f,
    )
  )
  val horrorSkull: GpuMesh = meshes.track(SculptedMeshes.createHorrorSkull())
  val sonarRing: GpuMesh = meshes.track(MeshBuilders.createRing(0.46f, 0.50f, 28))

  // Dedicated Tavan-11 giant horror insectoid sculpted meshes
  val bugThorax: GpuMesh = meshes.track(
    SculptedMeshes.createLathe(
      profile = listOf(
        Triple(0.001f, -0.28f, 0.02f),
        Triple(0.065f, -0.24f, 0.01f), // narrow petiole waist
        Triple(0.155f, -0.10f, -0.028f),
        Triple(0.215f, 0.05f, -0.042f), // arched mesothorax hump
        Triple(0.185f, 0.19f, -0.020f),
        Triple(0.095f, 0.27f, 0.010f),  // prothorax neck
        Triple(0.001f, 0.29f, 0.010f),
      ),
      sectors = 20, xScale = 0.96f, zScale = 0.72f,
    )
  )
  val bugAbdomen: GpuMesh = meshes.track(
    SculptedMeshes.createLathe(
      profile = listOf(
        Triple(0.001f, -0.44f, 0.040f), // pointed stinger tip
        Triple(0.032f, -0.37f, 0.025f),
        Triple(0.105f, -0.25f, 0.005f),
        Triple(0.188f, -0.11f, -0.018f),
        Triple(0.242f, 0.04f, -0.035f), // bulbous venom gaster
        Triple(0.232f, 0.18f, -0.028f),
        Triple(0.165f, 0.30f, -0.010f),
        Triple(0.068f, 0.38f, 0.005f), // petiole junction
        Triple(0.001f, 0.40f, 0.005f),
      ),
      sectors = 22, xScale = 0.98f, zScale = 0.86f,
    )
  )
  val bugHead: GpuMesh = meshes.track(
    SculptedMeshes.createLathe(
      profile = listOf(
        Triple(0.001f, -0.16f, 0.010f),
        Triple(0.082f, -0.13f, 0.004f),
        Triple(0.158f, -0.02f, -0.016f), // wide mantis ocular ridge
        Triple(0.145f, 0.07f, -0.010f),
        Triple(0.088f, 0.14f, 0.008f),
        Triple(0.048f, 0.19f, 0.018f),  // tapered jaw snout
        Triple(0.001f, 0.21f, 0.020f),
      ),
      sectors = 18, xScale = 1.24f, zScale = 0.72f,
    )
  )
  val bugCarapace: GpuMesh = meshes.track(SculptedMeshes.createCarapaceShell(w = 0.44f, h = 0.22f, d = 0.34f))
  val bugLimb: GpuMesh = meshes.track(SculptedMeshes.createTaperedLimb(rTop = 1.0f, rMid = 0.84f, rBot = 0.46f, sectors = 12))
  val bugMandible: GpuMesh = meshes.track(
    SculptedMeshes.createCurvedClaw(length = 0.42f, baseRadius = 0.048f, bendAngle = 1.05f, segs = 12, sectors = 10)
  )
  val bugWing: GpuMesh = meshes.track(SculptedMeshes.createWingBlade(span = 0.80f, chord = 0.30f, segs = 10))
}

object MonsterModelRenderer {

  private val limbMat = FloatArray(16)

  private fun shockTint(shocked: Boolean, t: Float): Int =
    if (shocked && sin(t * 44f) > 0.15f) 0x2cc8e0 else 0

  /** Eerie asymmetric horror neck twitch burst. */
  private fun horrorTwitch(t: Float, seed: Float): Float {
    val g = sin(t * 1.9f + seed) * sin(t * 5.7f + seed * 1.7f)
    return if (g > 0.72f) sin(t * 31f + seed) * 0.24f else 0f
  }

  /**
   * Aligns a unit-Y tapered limb mesh directly from point A (-Y/bot) to point B (+Y/top)
   * with zero per-call heap allocations.
   */
  private fun drawLimbSegment(
    renderer: StationWorldRenderer,
    mesh: GpuMesh,
    ax: Float,
    ay: Float,
    az: Float,
    bx: Float,
    by: Float,
    bz: Float,
    radiusX: Float,
    radiusZ: Float = radiusX,
  ) {
    val dx = bx - ax
    val dy = by - ay
    val dz = bz - az
    val len = sqrt(dx * dx + dy * dy + dz * dz)
    if (len < 1e-4f) return
    val ux = dx / len
    val uy = dy / len
    val uz = dz / len

    // Choose non-collinear reference Z vector so (X, Y, Z) forms a right-handed orthonormal basis
    val rx0: Float
    val ry0: Float
    val rz0: Float
    if (abs(uz) < 0.90f) {
      rx0 = 0f; ry0 = 0f; rz0 = 1f
    } else {
      rx0 = 1f; ry0 = 0f; rz0 = 0f
    }
    // X = normalize(cross(Y, refZ))
    var xx = uy * rz0 - uz * ry0
    var xy = uz * rx0 - ux * rz0
    var xz = ux * ry0 - uy * rx0
    val xLen = sqrt(xx * xx + xy * xy + xz * xz).coerceAtLeast(1e-5f)
    xx /= xLen; xy /= xLen; xz /= xLen
    // Z = cross(X, Y)
    val zx = xy * uz - xz * uy
    val zy = xz * ux - xx * uz
    val zz = xx * uy - xy * ux

    val m = limbMat
    m[0] = xx * radiusX; m[1] = xy * radiusX; m[2] = xz * radiusX; m[3] = 0f
    m[4] = ux * len;     m[5] = uy * len;     m[6] = uz * len;     m[7] = 0f
    m[8] = zx * radiusZ; m[9] = zy * radiusZ; m[10] = zz * radiusZ; m[11] = 0f
    m[12] = (ax + bx) * 0.5f
    m[13] = (ay + by) * 0.5f
    m[14] = (az + bz) * 0.5f
    m[15] = 1f

    val st = renderer.stack
    st.push()
    st.mul(m)
    renderer.drawMesh(mesh)
    st.pop()
  }

  fun drawYanki(m: YankiMonster, renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (m.grabActive) m.grabX else m.x
    val py = if (m.grabActive) m.grabY else 0f
    val pz = if (m.grabActive) m.grabZ else m.z
    val pYaw = if (m.grabActive) m.grabYaw else m.yaw
    val shocked = m.shockTimer > 0f
    val chasing = m.state == "CHASE" || m.state == "FLARE_RECOIL" || m.grabActive
    val dt = m.animState.updateSpatial(px, pz, pYaw, t)
    val moving = m.animState.smoothedSpeed > 0.20f

    m.auraColorHex = when {
      shocked -> 0x26c6da
      m.grabActive -> 0x990f0f
      else -> 0x6b0b0b
    }
    m.auraIntensity = when {
      shocked -> 2.1f * (0.5f + 0.5f * sin(t * 50f))
      m.grabActive -> 0.85f + sin(t * 20f) * 0.2f
      m.state == "CHASE" -> 0.55f
      else -> 0.06f
    }
    m.auraRange = if (shocked) 4.8f else if (chasing) 3.6f else 2.4f
    m.auraHeight = 2.0f

    val model = assets.yankiModel
    val anim = assets.yankiAnim
    if (model != null && anim != null) {
      val clipName = when {
        m.grabActive -> "Zombie_Skill"
        shocked -> "Zombie_EnemySpotted"
        moving && chasing -> "Zombie_Chase"
        moving -> "Zombie_Walk_Root"
        else -> "Zombie_Idle"
      }
      val loop = !shocked
      val rate = when {
        m.grabActive -> 1.15f
        shocked -> 0.85f
        moving && chasing -> (m.animState.smoothedSpeed / 3.8f).coerceIn(0.85f, 1.32f)
        moving -> (m.animState.smoothedSpeed / 2.2f).coerceIn(0.82f, 1.24f)
        else -> 1.0f
      }
      val clip = model.findClip(clipName, "Zombie_Walk_Root", "Zombie_Idle")
      val sPulse = shockTint(shocked, t)
      val turnLean = (m.animState.turnRate * 0.07f).coerceIn(-0.22f, 0.22f)
      val twitch = horrorTwitch(t, 1.3f)

      st.push()
      st.translate(px, py, pz)
      st.rotateY(pYaw)
      st.scale(1.12f, 1.14f, 1.12f)
      m.animState.stepAndDraw(
        animator = anim,
        renderer = renderer,
        clip = clip,
        dt = dt,
        loop = loop,
        rate = rate,
        transitionSec = if (m.grabActive || shocked) 0.14f else 0.24f,
        jointOverlay = { nodeName, rotQ, off, _, _ ->
          val breath = sin(t * (if (chasing) 6.2f else 2.6f)) * 0.036f
          when {
            nodeName.contains("Spine_02") -> {
              val shockX = if (shocked) sin(t * 42f) * 0.14f else 0f
              val shockZ = if (shocked) cos(t * 36f) * 0.12f else 0f
              val hunch = (if (chasing) 0.18f else 0.08f) + breath
              GlbAnimator.rotateJointEuler(rotQ, off, hunch + shockX, turnLean * 0.5f, shockZ + turnLean * 0.35f)
            }
            nodeName.contains("Spine1") -> {
              val shockX = if (shocked) cos(t * 39f) * 0.12f else 0f
              GlbAnimator.rotateJointEuler(rotQ, off, (if (chasing) 0.14f else 0.06f) + breath * 0.7f + shockX, turnLean * 0.4f, 0f)
            }
            nodeName.contains("Neck") || nodeName.contains("Head_06") -> {
              val headBias = if (chasing) -0.18f else 0.04f
              val cockZ = 0.16f + sin(t * 1.4f) * 0.07f + twitch + if (shocked) sin(t * 48f) * 0.26f else 0f
              val lookY = sin(t * 0.9f) * 0.12f + twitch * 0.8f
              GlbAnimator.rotateJointEuler(rotQ, off, headBias, lookY, cockZ)
            }
            nodeName.contains("LeftArm") || nodeName.contains("RightArm") -> {
              if (shocked) {
                GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 44f) * 0.22f, 0f, cos(t * 40f) * 0.20f)
              } else if (chasing && !m.grabActive) {
                val side = if (nodeName.contains("Left")) 1f else -1f
                GlbAnimator.rotateJointEuler(rotQ, off, -0.24f + sin(t * 7.2f + side) * 0.12f, 0f, side * 0.08f)
              }
            }
          }
        },
        matResolver = { mat ->
          if (sPulse != 0) {
            val c = Color3.fromHex(sPulse)
            GlbMatOverride(
              r = c.r, g = c.g, b = c.b,
              roughness = 0.28f, metallic = 0.25f,
              emissiveHex = 0x168090, emissiveIntensity = 0.55f,
              horrorSkin = 1.4f,
            )
          } else if (mat.name.equals("ZombieHead", ignoreCase = true)) {
            GlbMatOverride(
              r = 0.84f, g = 0.64f, b = 0.60f,
              roughness = 0.20f, metallic = 0.08f,
              emissiveHex = if (chasing) 0x3b0505 else 0x140202,
              emissiveIntensity = if (chasing) 0.48f else 0.18f,
              horrorSkin = 1.85f,
              normalOverride = assets.redSinew.normal,
            )
          } else {
            GlbMatOverride(
              r = 0.52f, g = 0.49f, b = 0.46f,
              roughness = 0.46f, metallic = 0.16f,
              horrorSkin = 1.15f,
              normalOverride = assets.armorPair.normal,
            )
          }
        },
      )
      st.pop()
      return
    }

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    renderer.setMaterial(diffuse = assets.redSinew.diffuse, normal = assets.redSinew.normal, baseColorHex = 0x5c2428, roughness = 0.24f, horrorSkin = 1.6f)
    st.push(); st.translate(0f, 1.4f, 0f); st.scale(1.1f, 1.4f, 0.95f); renderer.drawMesh(assets.gauntTorso); st.pop()
    st.push(); st.translate(0f, 2.15f, 0.12f); st.scale(1.3f, 1.5f, 1.4f); renderer.drawMesh(assets.horrorSkull); st.pop()
    st.pop()
  }

  fun drawGolge(m: GolgeStalker, renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (m.grabActive) m.grabX else m.x
    val py = if (m.grabActive) m.grabY + 0.10f else 0f
    val pz = if (m.grabActive) m.grabZ else m.z
    val pYaw = if (m.grabActive) m.grabYaw else m.yaw
    val shocked = m.shockTimer > 0f
    val chasing = m.state == "CHASE" || m.grabActive
    val dt = m.animState.updateSpatial(px, pz, pYaw, t)
    val moving = m.animState.smoothedSpeed > 0.20f

    m.auraColorHex = if (shocked) 0x26c6da else if (chasing) 0x8f1414 else 0x1a303a
    m.auraIntensity = if (shocked) 2.2f else if (m.grabActive) 0.72f else if (chasing) 0.42f else 0.05f
    m.auraRange = if (shocked) 4.6f else 3.0f
    m.auraHeight = 1.75f

    val model = assets.golgeModel
    val anim = assets.golgeAnim
    if (model != null && anim != null) {
      val clipName = when {
        m.grabActive -> "Zombie_Scratch"
        shocked -> "Hit_Knockback"
        moving && chasing -> "Zombie_Chase"
        moving -> "Zombie_Walk_Fwd_Loop"
        else -> "Zombie_Idle_Loop"
      }
      val loop = !shocked
      val rate = when {
        m.grabActive -> 1.18f
        shocked -> 0.90f
        moving && chasing -> (m.animState.smoothedSpeed / 4.0f).coerceIn(0.88f, 1.28f)
        moving -> (m.animState.smoothedSpeed / 2.2f).coerceIn(0.84f, 1.22f)
        else -> 1.0f
      }
      val clip = model.findClip(clipName, "Zombie_Walk_Fwd_Loop", "Zombie_Idle_Loop")
      val sPulse = shockTint(shocked, t)
      val turnLean = (m.animState.turnRate * 0.08f).coerceIn(-0.24f, 0.24f)
      val twitch = horrorTwitch(t, 3.7f)

      st.push()
      st.translate(px, py, pz)
      st.rotateY(pYaw)
      st.scale(1.06f, 1.08f, 1.06f)
      m.animState.stepAndDraw(
        animator = anim,
        renderer = renderer,
        clip = clip,
        dt = dt,
        loop = loop,
        rate = rate,
        transitionSec = if (m.grabActive || shocked) 0.13f else 0.22f,
        jointOverlay = { nodeName, rotQ, off, _, _ ->
          val breath = sin(t * (if (chasing) 6.6f else 2.9f) + 1.2f) * 0.038f
          when (nodeName) {
            "spine_01", "spine_02" -> {
              val shockX = if (shocked) sin(t * 45f) * 0.16f else 0f
              val shockZ = if (shocked) cos(t * 38f) * 0.14f else 0f
              GlbAnimator.rotateJointEuler(rotQ, off, (if (chasing) 0.16f else 0.08f) + breath + shockX, turnLean * 0.45f, shockZ + turnLean * 0.3f)
            }
            "neck_01", "Head" -> {
              val snapZ = -0.18f + sin(t * 1.6f) * 0.08f + twitch + if (shocked) sin(t * 50f) * 0.28f else 0f
              val listenYaw = if (!chasing) sin(t * 2.1f) * 0.16f else 0f
              val pitchX = if (chasing) -0.16f else 0.05f
              GlbAnimator.rotateJointEuler(rotQ, off, pitchX, twitch * 0.9f + listenYaw, snapZ)
            }
            "upperarm_l", "upperarm_r" -> {
              val spread = if (nodeName.endsWith("_l")) -0.10f else 0.10f
              if (shocked) {
                GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 44f) * 0.25f, 0f, spread + cos(t * 41f) * 0.22f)
              } else if (chasing && !m.grabActive) {
                val tremor = sin(t * 14f + spread * 10f) * 0.08f
                GlbAnimator.rotateJointEuler(rotQ, off, -0.22f + tremor, 0f, spread)
              }
            }
          }
        },
        matResolver = { mat ->
          if (mat.name.equals("M_Joints", ignoreCase = true)) {
            val pulse = 0.65f + 0.35f * sin(t * if (chasing) 10f else 4f)
            val bioHex = when {
              sPulse != 0 -> 0x4de8ff
              shocked -> 0x26c6da
              chasing -> 0xd32f2f
              else -> 0x238f9e
            }
            val c = Color3.fromHex(bioHex)
            GlbMatOverride(
              r = c.r * 0.7f, g = c.g * 0.7f, b = c.b * 0.7f,
              emissiveHex = bioHex,
              emissiveIntensity = (if (chasing) 1.55f else 0.95f) * pulse,
              roughness = 0.18f, metallic = 0.22f,
              horrorSkin = 1.5f,
            )
          } else if (sPulse != 0) {
            val c = Color3.fromHex(sPulse)
            GlbMatOverride(
              r = c.r, g = c.g, b = c.b,
              roughness = 0.26f, metallic = 0.28f,
              emissiveHex = 0x12788a, emissiveIntensity = 0.55f,
              horrorSkin = 2.0f,
            )
          } else {
            GlbMatOverride(
              r = 0.11f, g = 0.13f, b = 0.16f,
              roughness = 0.24f, metallic = 0.16f,
              emissiveHex = if (chasing) 0x260404 else 0x05090c,
              emissiveIntensity = if (chasing) 0.42f else 0.14f,
              horrorSkin = 2.0f,
            )
          }
        },
      )
      st.pop()
      return
    }

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    renderer.setMaterial(diffuse = assets.corpseSinew.diffuse, normal = assets.corpseSinew.normal, baseColorHex = 0x525d66, roughness = 0.28f, horrorSkin = 1.8f)
    st.push(); st.translate(0f, 1.3f, 0f); st.scale(1.0f, 1.35f, 0.9f); renderer.drawMesh(assets.gauntTorso); st.pop()
    st.push(); st.translate(0f, 1.95f, 0.18f); st.scale(1.3f, 1.3f, 1.5f); renderer.drawMesh(assets.horrorSkull); st.pop()
    st.pop()
  }

  fun drawSurungen(m: SurungenMonster, renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (m.grabActive) m.grabX else m.x
    val py = if (m.grabActive) m.grabY + 0.48f else 0f
    val pz = if (m.grabActive) m.grabZ else m.z
    val pYaw = if (m.grabActive) m.grabYaw else m.yaw
    val shocked = m.shockTimer > 0f
    val chasing = m.state == "CHASE" || m.state == "FLARE_RECOIL" || m.grabActive
    val dt = m.animState.updateSpatial(px, pz, pYaw, t)
    val moving = m.animState.smoothedSpeed > 0.20f

    m.auraColorHex = if (shocked) 0x26c6da else 0x2c3b18
    m.auraIntensity = if (shocked) 2.1f else if (m.grabActive) 0.55f else if (chasing) 0.34f else 0.04f
    m.auraHeight = 0.78f
    m.auraRange = if (shocked) 4.4f else 2.8f

    val model = assets.surungenModel
    val anim = assets.surungenAnim
    if (model != null && anim != null) {
      val clipName = when {
        m.grabActive -> "Attack"
        shocked -> "Hit"
        moving && chasing -> "Run"
        moving -> "Walk"
        else -> "Idle"
      }
      val loop = !shocked
      val rate = when {
        m.grabActive -> 1.05f
        shocked -> 0.85f
        moving && chasing -> (m.animState.smoothedSpeed / 4.2f).coerceIn(0.85f, 1.24f)
        moving -> (m.animState.smoothedSpeed / 2.7f).coerceIn(0.85f, 1.20f)
        else -> 1.0f
      }
      val clip = model.findClip(clipName, "Walk", "Idle")
      val sPulse = shockTint(shocked, t)
      val turnLean = (m.animState.turnRate * 0.08f).coerceIn(-0.22f, 0.22f)

      st.push()
      st.translate(px, py, pz)
      st.rotateY(pYaw)
      st.scale(0.78f, 0.72f, 0.78f)
      m.animState.stepAndDraw(
        animator = anim,
        renderer = renderer,
        clip = clip,
        dt = dt,
        loop = loop,
        rate = rate,
        transitionSec = if (m.grabActive || shocked) 0.12f else 0.20f,
        jointOverlay = { nodeName, rotQ, off, _, _ ->
          val breath = sin(t * (if (chasing) 7.4f else 3.2f) + 2.4f) * 0.032f
          val slither = if (moving) sin(t * 7.8f) * (0.04f + 0.07f * (m.animState.smoothedSpeed / 4.2f).coerceIn(0f, 1f)) else 0f
          when {
            nodeName == "Body" -> {
              val grabPitch = if (m.grabActive) -0.26f else 0f
              val shockRoll = if (shocked) sin(t * 48f) * 0.18f else 0f
              GlbAnimator.rotateJointEuler(rotQ, off, grabPitch + breath, turnLean * 0.5f + slither, shockRoll + turnLean + slither * 0.45f)
            }
            nodeName.startsWith("Shoulder") -> {
              if (shocked) {
                GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 44f) * 0.20f, 0f, cos(t * 40f) * 0.20f)
              } else if (moving) {
                val side = if (nodeName.contains("L") || nodeName.contains("1")) 1f else -1f
                GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 7.8f + side) * 0.08f, 0f, 0f)
              }
            }
          }
        },
        matResolver = { _ ->
          if (sPulse != 0) {
            val c = Color3.fromHex(sPulse)
            GlbMatOverride(
              r = c.r, g = c.g, b = c.b,
              roughness = 0.24f, metallic = 0.42f,
              emissiveHex = 0x167888, emissiveIntensity = 0.50f,
              horrorSkin = 1.6f,
            )
          } else {
            GlbMatOverride(
              r = 0.76f, g = 0.88f, b = 0.68f,
              roughness = 0.22f, metallic = 0.48f,
              emissiveHex = if (chasing) 0x1f2f0c else 0x091105,
              emissiveIntensity = if (chasing) 0.38f else 0.12f,
              horrorSkin = 1.65f,
            )
          }
        },
      )
      st.pop()
      return
    }

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    renderer.setMaterial(diffuse = assets.acidChitin.diffuse, normal = assets.acidChitin.normal, baseColorHex = 0x2c362a, roughness = 0.22f, horrorSkin = 1.6f)
    st.push(); st.translate(0f, 0.45f, 0f); st.scale(0.55f, 0.35f, 0.75f); renderer.drawMesh(assets.unitSphere); st.pop()
    st.pop()
  }

  fun drawNobetci(m: NobetciMonster, renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (m.grabActive) m.grabX else m.x
    val py = if (m.grabActive) m.grabY - 0.12f else 0f
    val pz = if (m.grabActive) m.grabZ else m.z
    val pYaw = if (m.grabActive) m.grabYaw else m.yaw
    val shocked = m.shockTimer > 0f
    val chasing = m.state == "CHASE" || m.grabActive
    val dt = m.animState.updateSpatial(px, pz, pYaw, t)
    val moving = m.animState.smoothedSpeed > 0.18f

    m.auraColorHex = when {
      shocked -> 0x26c6da
      m.grabActive -> 0xa8240a
      else -> 0x7a3208
    }
    m.auraIntensity = if (shocked) 2.2f else if (m.grabActive) 0.80f else if (chasing) 0.52f else 0.08f
    m.auraHeight = 2.25f
    m.auraRange = if (shocked) 4.8f else 3.6f

    val model = assets.nobetciModel
    val anim = assets.nobetciAnim
    if (model != null && anim != null) {
      val clipName = when {
        m.grabActive -> "Attack"
        shocked -> "Hit"
        moving && chasing -> "Charge"
        moving -> "Walk"
        else -> "Alien_Idle"
      }
      val loop = !shocked
      val rate = when {
        m.grabActive -> 1.08f
        shocked -> 0.90f
        moving && chasing -> (m.animState.smoothedSpeed / 3.3f).coerceIn(0.85f, 1.25f)
        moving -> (m.animState.smoothedSpeed / 2.0f).coerceIn(0.82f, 1.20f)
        else -> 1.0f
      }
      val clip = model.findClip(clipName, "Walk", "Alien_Idle")
      val sPulse = shockTint(shocked, t)
      val turnLean = (m.animState.turnRate * 0.06f).coerceIn(-0.20f, 0.20f)
      val twitch = horrorTwitch(t, 6.1f)

      st.push()
      st.translate(px, py, pz)
      st.rotateY(pYaw)
      st.scale(0.98f, 1.00f, 0.98f)
      m.animState.stepAndDraw(
        animator = anim,
        renderer = renderer,
        clip = clip,
        dt = dt,
        loop = loop,
        rate = rate,
        transitionSec = if (m.grabActive || shocked) 0.14f else 0.24f,
        jointOverlay = { nodeName, rotQ, off, _, _ ->
          val breath = sin(t * (if (chasing) 5.8f else 2.2f) + 0.6f) * 0.030f
          val stompHeave = if (moving) kotlin.math.abs(sin(t * (if (chasing) 7.2f else 4.2f))) * 0.055f else 0f
          when {
            nodeName == "Spine_3" || nodeName == "Spine_4" -> {
              val shockZ = if (shocked) sin(t * 42f) * 0.14f else 0f
              val hunch = (if (chasing) 0.10f else 0.03f) + breath + stompHeave
              GlbAnimator.rotateJointEuler(rotQ, off, hunch, turnLean * 0.5f, shockZ + turnLean * 0.3f)
            }
            nodeName == "Head" -> {
              GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 1.7f) * 0.05f - stompHeave * 0.5f, twitch * 0.7f, twitch + if (shocked) sin(t * 46f) * 0.24f else 0f)
            }
            nodeName.startsWith("ClawBig_1") -> {
              if (shocked) {
                GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 46f) * 0.24f, 0f, cos(t * 40f) * 0.20f)
              } else {
                val sway = sin(t * (if (chasing) 6.5f else 2.4f)) * 0.09f
                GlbAnimator.rotateJointEuler(rotQ, off, sway, 0f, 0f)
              }
            }
          }
        },
        matResolver = { mat ->
          when {
            mat.name.equals("M_Alien_Eyes", ignoreCase = true) -> {
              val eyeHex = if (shocked) 0x26c6da else if (chasing) 0xff2214 else 0xff6d00
              GlbMatOverride(
                r = 1f, g = 0.85f, b = 0.75f,
                emissiveHex = eyeHex,
                emissiveIntensity = if (chasing) 2.1f else 1.45f,
                unlit = true,
              )
            }
            sPulse != 0 -> {
              val c = Color3.fromHex(sPulse)
              GlbMatOverride(
                r = c.r, g = c.g, b = c.b,
                roughness = 0.26f, metallic = 0.52f,
                emissiveHex = 0x168090, emissiveIntensity = 0.50f,
                horrorSkin = 1.8f,
              )
            }
            mat.name.equals("M_Alien_Cyan", ignoreCase = true) -> {
              GlbMatOverride(
                r = 0.36f, g = 0.44f, b = 0.50f,
                metallic = 0.86f, roughness = 0.18f,
                emissiveHex = if (chasing) 0x1f0a06 else 0x061014,
                emissiveIntensity = if (chasing) 0.28f else 0.10f,
                horrorSkin = 0.85f,
              )
            }
            else -> {
              GlbMatOverride(
                r = 0.22f, g = 0.11f, b = 0.09f,
                metallic = 0.52f, roughness = 0.26f,
                emissiveHex = if (chasing) 0x3b0c04 else 0x140402,
                emissiveIntensity = if (chasing) 0.40f else 0.14f,
                horrorSkin = 1.95f,
              )
            }
          }
        },
      )
      st.pop()
      return
    }

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    renderer.setMaterial(diffuse = assets.armorPair.diffuse, normal = assets.armorPair.normal, baseColorHex = 0x36414a, metallic = 0.80f, roughness = 0.34f, horrorSkin = 1.4f)
    st.push(); st.translate(0f, 1.3f, 0f); st.scale(0.85f, 1.15f, 0.75f); renderer.drawMesh(assets.roundedBox); st.pop()
    st.pop()
  }

  fun drawTavan(m: TavanAvcisiMonster, renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (m.grabActive) m.grabX else m.x
    val py = if (m.grabActive) m.grabY + 0.52f else m.y
    val pz = if (m.grabActive) m.grabZ else m.z
    val pYaw = if (m.grabActive) m.grabYaw else m.yaw
    val shocked = m.shockTimer > 0f
    val dropping = m.state == "CEILING_DROP"
    val chasing = m.state == "CHASE" || m.state == "CEILING_STALK" || dropping || m.grabActive
    val dt = m.animState.updateSpatial(px, pz, pYaw, t)
    val moving = m.animState.smoothedSpeed > 0.14f || dropping || m.state == "CEILING_CLIMB"

    val heightFrac = if (m.grabActive) 0f else (py / TavanAvcisiMonster.CEILING_Y).coerceIn(0f, 1f)
    val flipRoll = PI.toFloat() * GlMath.smoothstep(0.15f, 0.72f, heightFrac)

    val strideRate = when {
      shocked -> 24f
      m.grabActive -> 16f
      dropping -> 22f
      moving -> (4.6f + m.animState.smoothedSpeed * 3.1f).coerceIn(4.6f, 20f)
      else -> 1.8f
    }
    m.bugWalkPhase += dt * strideRate

    m.auraColorHex = when {
      shocked -> 0x26c6da
      dropping -> 0xff1744
      chasing -> 0xff3d00
      else -> 0x8f1d0e
    }
    m.auraIntensity = when {
      shocked -> 2.25f
      dropping -> 1.55f
      chasing -> 1.25f
      else -> 0.45f
    }
    m.auraHeight = if (heightFrac > 0.5f) -0.58f else 0.85f
    m.auraRange = if (shocked) 5.0f else if (chasing) 5.4f else 3.4f

    val sPulse = shockTint(shocked, t)
    val halfPi = (PI * 0.5).toFloat()
    val turnLean = (m.animState.turnRate * 0.08f).coerceIn(-0.22f, 0.22f)
    val twitch = horrorTwitch(t, 9.4f)
    val breath = sin(t * (if (chasing) 9.2f else 3.4f)) * 0.022f
    val shockJitterX = if (shocked) sin(t * 48f) * 0.04f else 0f
    val shockJitterY = if (shocked) cos(t * 42f) * 0.03f else 0f

    // Body hovers low and wide on floor (~0.32m), hangs cleanly under ceiling (~0.26m below pivot -> 4.00m)
    val bodyY = 0.30f - 0.04f * heightFrac + breath + shockJitterY
    val surfaceY = -0.31f * heightFrac // 0.00 on floor, -0.31 on ceiling -> worldY = 4.57m touching 4.60m slab
    val bodyPitch = when {
      m.grabActive -> -0.36f + sin(m.grabBiteProgress * 18f) * 0.14f
      dropping -> 0.48f
      chasing -> 0.12f
      else -> 0.03f
    }
    val bodySway = if (moving) sin(m.bugWalkPhase) * 0.045f else 0f

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    st.rotateZ(flipRoll + turnLean * 0.7f + bodySway)

    // ---------------------------------------------------------
    // 1) Central Thorax, Segmented Carapace & Venomous Abdomen
    // ---------------------------------------------------------
    st.push()
    st.translate(shockJitterX, bodyY, 0f)
    st.rotateX(bodyPitch)

    val chitinTint = if (sPulse != 0) sPulse else if (chasing) 0x2f1312 else 0x201012
    val chitinEmissive = if (sPulse != 0) 0x18889a else if (chasing) 0x420b08 else 0x160404
    val chitinEmissiveInt = if (sPulse != 0) 0.55f else if (chasing) 0.42f else 0.16f

    // Cephalothorax (horizontal along Z)
    renderer.setMaterial(
      diffuse = assets.acidChitin.diffuse,
      normal = assets.acidChitin.normal,
      baseColorHex = chitinTint,
      emissiveHex = chitinEmissive,
      emissiveIntensity = chitinEmissiveInt,
      metallic = 0.42f,
      roughness = 0.16f,
      horrorSkin = 1.95f,
    )
    st.push()
    st.translate(0f, 0.03f, 0.06f)
    st.rotateX(halfPi)
    st.scale(1.12f, 1.10f, 1.05f)
    renderer.drawMesh(assets.bugThorax)
    st.pop()

    // Two overlapping armored dorsal carapace plates over thorax
    for (p in 0 until 2) {
      val pzOff = 0.13f - p * 0.17f
      val pScale = 1.02f - p * 0.08f
      st.push()
      st.translate(0f, 0.12f - p * 0.015f, pzOff)
      st.rotateX(-0.14f + p * 0.10f)
      st.scale(pScale * 1.04f, pScale * 0.82f, pScale * 1.10f)
      renderer.drawMesh(assets.bugCarapace)
      st.pop()
    }

    // Pulsing elongated gaster / abdomen extending backward (-Z)
    val abBob = sin(t * (if (chasing) 8.5f else 3.1f) - 0.8f) * 0.07f + if (shocked) sin(t * 44f) * 0.18f else 0f
    st.push()
    st.translate(0f, 0.04f, -0.22f)
    st.rotateX(-0.16f + abBob)

    // Glowing bioluminescent venom sac core pulsing underneath/between armor rings
    val sacPulse = 0.65f + 0.35f * sin(t * (if (chasing) 11f else 4.2f))
    val sacHex = if (sPulse != 0) 0x3ae8ff else if (chasing) 0xff2a14 else 0xb8240c
    renderer.setMaterial(
      diffuse = assets.redSinew.diffuse,
      normal = assets.redSinew.normal,
      baseColorHex = 0x3b0b08,
      emissiveHex = sacHex,
      emissiveIntensity = (if (chasing) 1.35f else 0.72f) * sacPulse,
      metallic = 0.20f,
      roughness = 0.24f,
      horrorSkin = 1.9f,
    )
    val dropStretch = if (dropping) 1.12f else 1f
    st.push()
    st.translate(0f, -0.01f, -0.34f)
    st.rotateX(halfPi)
    val sacScale = 1f + 0.055f * sacPulse
    st.scale(1.18f * sacScale, 1.24f * dropStretch, 1.12f * sacScale)
    renderer.drawMesh(assets.bugAbdomen)
    st.pop()

    // Three dark chitinous armor rings cradling the top of the abdomen
    renderer.setMaterial(
      diffuse = assets.acidChitin.diffuse,
      normal = assets.acidChitin.normal,
      baseColorHex = chitinTint,
      emissiveHex = chitinEmissive,
      emissiveIntensity = chitinEmissiveInt,
      metallic = 0.48f,
      roughness = 0.15f,
      horrorSkin = 2.0f,
    )
    for (ring in 0 until 3) {
      val rz = -0.14f - ring * 0.16f
      val rScale = 1.12f - ring * 0.22f
      st.push()
      st.translate(0f, 0.11f - ring * 0.025f, rz)
      st.rotateX(0.18f + ring * 0.08f)
      st.scale(rScale, rScale * 0.85f, rScale * 0.92f)
      renderer.drawMesh(assets.bugCarapace)
      st.pop()
    }

    // Twin curved rear stinger cerci at tip of abdomen (curving inward like earwig pincers)
    for (side in -1..1 step 2) {
      st.push()
      st.translate(side * 0.050f, -0.02f, -0.73f)
      st.rotateY(-side * 0.28f)
      st.rotateX(-halfPi - 0.16f)
      st.rotateY(-side * halfPi)
      st.scale(0.65f, 0.72f, 0.65f)
      renderer.drawMesh(assets.bugMandible)
      st.pop()
    }
    st.pop() // end abdomen

    // ---------------------------------------------------------
    // 2) Flaring / Fluttering Chitinous Elytra Wing-Cases
    // ---------------------------------------------------------
    val wingFlare = when {
      shocked -> 0.55f + sin(t * 54f) * 0.35f
      m.grabActive || dropping -> 0.68f + sin(t * 34f) * 0.26f
      chasing -> 0.42f + sin(t * 28f) * 0.20f
      else -> 0.12f + sin(t * 6f) * 0.04f
    }
    renderer.setMaterial(
      diffuse = assets.orangeSinew.diffuse,
      normal = assets.orangeSinew.normal,
      baseColorHex = if (sPulse != 0) sPulse else 0x3b120e,
      emissiveHex = if (sPulse != 0) 0x1e889c else if (chasing) 0x6e140a else 0x260805,
      emissiveIntensity = if (sPulse != 0) 0.55f else if (chasing) 0.52f else 0.18f,
      metallic = 0.36f,
      roughness = 0.22f,
      horrorSkin = 1.75f,
    )
    for (side in -1..1 step 2) {
      st.push()
      st.translate(side * 0.10f, 0.14f, 0.06f)
      if (side < 0) st.scale(-1f, 1f, 1f)
      st.rotateY(1.24f - wingFlare * 0.65f)
      st.rotateZ(0.18f + wingFlare * 0.42f)
      st.scale(1.02f, 1.0f, 0.95f)
      renderer.drawMesh(assets.bugWing)
      st.pop()
    }

    // ---------------------------------------------------------
    // 3) Predatory Mantis/Beetle Head, 6 Compound Eyes, Chattering Mandibles & Antennae
    // ---------------------------------------------------------
    val headPitch = (if (chasing) 0.18f else 0.08f) + sin(t * 2.2f) * 0.05f
    val headRoll = twitch + if (shocked) sin(t * 50f) * 0.28f else sin(t * 1.4f) * 0.08f
    val headYaw = twitch * 0.85f + sin(t * 1.7f) * 0.12f

    st.push()
    st.translate(0f, 0.04f, 0.34f)
    st.rotateY(headYaw)
    st.rotateX(headPitch)
    st.rotateZ(headRoll)

    renderer.setMaterial(
      diffuse = assets.acidChitin.diffuse,
      normal = assets.acidChitin.normal,
      baseColorHex = chitinTint,
      emissiveHex = chitinEmissive,
      emissiveIntensity = chitinEmissiveInt,
      metallic = 0.46f,
      roughness = 0.14f,
      horrorSkin = 2.0f,
    )
    st.push()
    st.translate(0f, 0f, 0.10f)
    st.rotateX(halfPi)
    st.scale(1.12f, 1.14f, 1.06f)
    renderer.drawMesh(assets.bugHead)
    st.pop()

    // Dorsal head horn/crest
    st.push()
    st.translate(0f, 0.08f, 0.05f)
    st.rotateX(0.28f)
    st.scale(0.32f, 0.34f, 0.42f)
    renderer.drawMesh(assets.bugCarapace)
    st.pop()

    // 6 Glowing Compound Spider/Mantis Eyes (two angled clusters of 3)
    val eyeHex = if (shocked) 0x26c6da else if (dropping) 0xff1744 else if (chasing) 0xff2c12 else 0xff6d00
    val eyeInt = if (chasing || shocked) 2.25f else 1.50f
    renderer.setMaterial(
      baseColorHex = 0xfff0e6,
      emissiveHex = eyeHex,
      emissiveIntensity = eyeInt,
      unlit = true,
    )
    for (side in -1..1 step 2) {
      // Main large lateral compound eye
      st.push()
      st.translate(side * 0.155f, 0.036f, 0.14f)
      st.scale(0.040f, 0.032f, 0.048f)
      renderer.drawMesh(assets.unitSphere)
      st.pop()
      // Mid predatory eye
      st.push()
      st.translate(side * 0.095f, 0.044f, 0.195f)
      st.scale(0.025f, 0.022f, 0.028f)
      renderer.drawMesh(assets.unitSphere)
      st.pop()
      // Inner forward ocellus
      st.push()
      st.translate(side * 0.042f, 0.036f, 0.228f)
      st.scale(0.017f, 0.016f, 0.018f)
      renderer.drawMesh(assets.unitSphere)
      st.pop()
    }

    // Twin serrated chattering mandibles & smaller inner palps
    val jawFreq = if (m.grabActive || dropping) 26f else if (chasing) 16f else 5.5f
    val jawOpen = (if (m.grabActive) 0.18f + 0.32f * abs(sin(m.grabBiteProgress * 14f)) else 0.14f + 0.22f * abs(sin(t * jawFreq))) +
      if (shocked) 0.20f * sin(t * 44f) else 0f
    renderer.setMaterial(
      diffuse = assets.orangeSinew.diffuse,
      normal = assets.orangeSinew.normal,
      baseColorHex = if (sPulse != 0) sPulse else 0x5c1a12,
      emissiveHex = if (sPulse != 0) 0x168090 else if (chasing) 0x450b04 else 0x140302,
      emissiveIntensity = if (chasing || sPulse != 0) 0.45f else 0.15f,
      metallic = 0.55f,
      roughness = 0.18f,
      horrorSkin = 1.6f,
    )
    for (side in -1..1 step 2) {
      // Main curved outer mandible
      st.push()
      st.translate(side * 0.072f, -0.025f, 0.20f)
      st.rotateY(side * jawOpen)
      st.rotateX(halfPi + 0.14f)
      st.rotateY(-side * halfPi)
      st.scale(0.85f, 0.88f, 0.85f)
      renderer.drawMesh(assets.bugMandible)
      st.pop()

      // Inner small sensory palp/fang
      st.push()
      st.translate(side * 0.032f, -0.045f, 0.21f)
      st.rotateY(-side * (jawOpen * 0.4f))
      st.rotateX(halfPi + 0.30f)
      st.rotateY(-side * halfPi)
      st.scale(0.42f, 0.46f, 0.42f)
      renderer.drawMesh(assets.bugMandible)
      st.pop()
    }

    // Twin long twitching segmented antennae sweeping forward
    renderer.setMaterial(
      diffuse = assets.acidChitin.diffuse,
      normal = assets.acidChitin.normal,
      baseColorHex = chitinTint,
      emissiveHex = chitinEmissive,
      emissiveIntensity = chitinEmissiveInt,
      metallic = 0.35f,
      roughness = 0.22f,
      horrorSkin = 1.5f,
    )
    for (side in -1..1 step 2) {
      val antWiggle = sin(t * (if (chasing) 14f else 6.5f) + side * 1.1f) * 0.07f
      val antLift = cos(t * (if (chasing) 11f else 4.8f) + side * 0.7f) * 0.05f
      val a0x = side * 0.08f
      val a0y = 0.04f
      val a0z = 0.17f
      val a1x = side * 0.22f + antWiggle * 0.6f
      val a1y = 0.15f + antLift
      val a1z = 0.38f
      val a2x = side * 0.36f + antWiggle * 1.4f
      val a2y = 0.06f + antLift * 1.5f
      val a2z = 0.62f
      drawLimbSegment(renderer, assets.bugLimb, a1x, a1y, a1z, a0x, a0y, a0z, 0.014f)
      drawLimbSegment(renderer, assets.bugLimb, a2x, a2y, a2z, a1x, a1y, a1z, 0.009f)
    }

    st.pop() // end head
    st.pop() // end central body pitch

    // ---------------------------------------------------------
    // 4) 6 Articulated Spider/Beetle Walking Legs (Tripod Gait, Ceiling- & Floor-Anchored)
    // ---------------------------------------------------------
    renderer.setMaterial(
      diffuse = assets.acidChitin.diffuse,
      normal = assets.acidChitin.normal,
      baseColorHex = if (sPulse != 0) sPulse else 0x261111,
      emissiveHex = if (sPulse != 0) 0x168090 else if (chasing) 0x3b0907 else 0x120303,
      emissiveIntensity = if (sPulse != 0) 0.55f else if (chasing) 0.36f else 0.12f,
      metallic = 0.45f,
      roughness = 0.17f,
      horrorSkin = 1.9f,
    )

    val hipZList = floatArrayOf(0.20f, 0.02f, -0.16f)
    val footBaseXList = floatArrayOf(0.84f, 0.96f, 0.80f)
    val footBaseZList = floatArrayOf(0.56f, 0.00f, -0.58f)
    val kneeSpreadXList = floatArrayOf(0.58f, 0.68f, 0.56f)
    val kneeZList = floatArrayOf(0.38f, 0.02f, -0.38f)

    for (pair in 0 until 3) {
      for (sideIdx in 0..1) {
        val side = if (sideIdx == 0) 1f else -1f
        // Alternating insect tripod gait: (L0, R1, L2) vs (R0, L1, R2)
        val tripodOffset = if ((pair % 2 == 0) == (sideIdx == 0)) 0f else PI.toFloat()
        val phase = m.bugWalkPhase + tripodOffset
        val swingSin = sin(phase)
        val strideCos = cos(phase)

        val strideAmp = when {
          m.grabActive -> 0.10f
          dropping -> 0.18f
          moving -> (0.14f + m.animState.smoothedSpeed * 0.032f).coerceIn(0.14f, 0.28f)
          else -> 0.025f
        }
        val liftAmp = when {
          shocked -> 0.22f
          dropping -> 0.26f
          moving -> 0.17f
          else -> 0.02f
        }
        val lift = if (swingSin > 0f) swingSin * liftAmp else 0f
        val shockLegX = if (shocked) sin(t * 50f + pair * 1.9f + sideIdx * 2.5f) * 0.12f else 0f
        val shockLegY = if (shocked) abs(cos(t * 46f + pair * 2.3f)) * 0.16f else 0f

        val hipX = side * 0.17f
        val hipY = bodyY + 0.02f
        val hipZ = hipZList[pair]

        val footX = side * footBaseXList[pair] + shockLegX
        val footY = if (m.grabActive) {
          // Legs curled outward/flailing while clinging to player
          0.12f + 0.12f * swingSin
        } else {
          surfaceY + lift + shockLegY
        }
        val footZ = footBaseZList[pair] + strideCos * strideAmp

        // High-arched spider knee above carapace on floor, splayed & hooked upward on ceiling
        val kneeX = side * kneeSpreadXList[pair] + shockLegX * 0.5f
        val kneeY = bodyY + 0.34f - 0.24f * heightFrac + lift * 0.45f
        val kneeZ = kneeZList[pair] + strideCos * (strideAmp * 0.45f)

        // Coxa-Femur segment (thicker near hip)
        drawLimbSegment(renderer, assets.bugLimb, kneeX, kneeY, kneeZ, hipX, hipY, hipZ, 0.044f)
        // Tibia-Tarsus segment (thick at knee, tapering sharp toward ceiling/floor tip)
        drawLimbSegment(renderer, assets.bugLimb, footX, footY, footZ, kneeX, kneeY, kneeZ, 0.030f)

        // Glowing chitinous knee joint node
        st.push()
        st.translate(kneeX, kneeY, kneeZ)
        st.scale(0.046f, 0.046f, 0.046f)
        renderer.drawMesh(assets.unitSphere)
        st.pop()
      }
    }

    // ---------------------------------------------------------
    // 5) Twin Front Raptorial Mantis Scythe Arms (Reaching & Slashing Prey)
    // ---------------------------------------------------------
    for (sideIdx in 0..1) {
      val side = if (sideIdx == 0) 1f else -1f
      val slashPhase = t * (if (m.grabActive || dropping) 14f else if (chasing) 8.5f else 2.6f) + sideIdx * 1.4f
      val slashFwd = if (m.grabActive || dropping || chasing) sin(slashPhase) * 0.18f else sin(slashPhase) * 0.04f
      val slashReach = if (m.grabActive || dropping) 0.26f else if (chasing) 0.16f else 0.02f

      val shX = side * 0.15f
      val shY = bodyY - 0.02f
      val shZ = 0.27f

      val elX = side * 0.34f
      val elY = bodyY + 0.08f + (if (chasing || m.grabActive) 0.12f else -0.04f)
      val elZ = 0.48f + slashReach * 0.4f

      val handX = side * (0.20f - slashReach * 0.15f)
      val handY = bodyY + 0.14f * heightFrac - 0.12f * (1f - heightFrac) + (if (m.grabActive) 0.16f * sin(slashPhase) else 0f)
      val handZ = 0.72f + slashReach + slashFwd

      drawLimbSegment(renderer, assets.bugLimb, elX, elY, elZ, shX, shY, shZ, 0.038f)
      drawLimbSegment(renderer, assets.bugLimb, handX, handY, handZ, elX, elY, elZ, 0.028f)

      // Sharp mantis scythe blade hooking forward and inward around prey with slash curl
      val clawCurl = 0.16f * sin(slashPhase + 0.4f)
      st.push()
      st.translate(handX, handY, handZ)
      st.rotateY(side * (0.18f + clawCurl))
      st.rotateX(halfPi + 0.14f + clawCurl * 0.65f)
      st.rotateY(-side * halfPi)
      st.scale(0.68f, 0.88f, 0.68f)
      renderer.drawMesh(assets.bugMandible)
      st.pop()
    }

    st.pop()
  }
}
