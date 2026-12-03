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
import kotlin.math.cos
import kotlin.math.sin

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
}

object MonsterModelRenderer {

  private fun shockTint(shocked: Boolean, t: Float): Int =
    if (shocked && sin(t * 44f) > 0.15f) 0x2cc8e0 else 0

  /** Eerie asymmetric horror neck twitch burst. */
  private fun horrorTwitch(t: Float, seed: Float): Float {
    val g = sin(t * 1.9f + seed) * sin(t * 5.7f + seed * 1.7f)
    return if (g > 0.72f) sin(t * 31f + seed) * 0.24f else 0f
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
          when {
            nodeName.contains("Spine_02") -> {
              val shockX = if (shocked) sin(t * 42f) * 0.14f else 0f
              val shockZ = if (shocked) cos(t * 36f) * 0.12f else 0f
              val hunch = if (chasing) 0.18f else 0.08f
              GlbAnimator.rotateJointEuler(rotQ, off, hunch + shockX, turnLean * 0.5f, shockZ + turnLean * 0.35f)
            }
            nodeName.contains("Spine1") -> {
              val shockX = if (shocked) cos(t * 39f) * 0.12f else 0f
              GlbAnimator.rotateJointEuler(rotQ, off, (if (chasing) 0.14f else 0.06f) + shockX, turnLean * 0.4f, 0f)
            }
            nodeName.contains("Neck") || nodeName.contains("Head_06") -> {
              val headBias = if (chasing) -0.18f else 0.04f
              val cockZ = 0.16f + sin(t * 1.4f) * 0.07f + twitch + if (shocked) sin(t * 48f) * 0.26f else 0f
              val lookY = sin(t * 0.9f) * 0.12f + twitch * 0.8f
              GlbAnimator.rotateJointEuler(rotQ, off, headBias, lookY, cockZ)
            }
            shocked && (nodeName.contains("LeftArm") || nodeName.contains("RightArm")) -> {
              GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 44f) * 0.22f, 0f, cos(t * 40f) * 0.20f)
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
          when (nodeName) {
            "spine_01", "spine_02" -> {
              val shockX = if (shocked) sin(t * 45f) * 0.16f else 0f
              val shockZ = if (shocked) cos(t * 38f) * 0.14f else 0f
              GlbAnimator.rotateJointEuler(rotQ, off, (if (chasing) 0.16f else 0.08f) + shockX, turnLean * 0.45f, shockZ + turnLean * 0.3f)
            }
            "neck_01", "Head" -> {
              val snapZ = -0.18f + sin(t * 1.6f) * 0.08f + twitch + if (shocked) sin(t * 50f) * 0.28f else 0f
              val pitchX = if (chasing) -0.16f else 0.05f
              GlbAnimator.rotateJointEuler(rotQ, off, pitchX, twitch * 0.9f, snapZ)
            }
            "upperarm_l", "upperarm_r" -> {
              val spread = if (nodeName.endsWith("_l")) -0.10f else 0.10f
              if (shocked) {
                GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 44f) * 0.25f, 0f, spread + cos(t * 41f) * 0.22f)
              } else if (chasing && !m.grabActive) {
                GlbAnimator.rotateJointEuler(rotQ, off, -0.22f, 0f, spread)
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
          when {
            nodeName == "Body" -> {
              val grabPitch = if (m.grabActive) -0.26f else 0f
              val shockRoll = if (shocked) sin(t * 48f) * 0.18f else 0f
              GlbAnimator.rotateJointEuler(rotQ, off, grabPitch, turnLean * 0.5f, shockRoll + turnLean)
            }
            shocked && (nodeName.startsWith("Shoulder")) -> {
              GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 44f) * 0.20f, 0f, cos(t * 40f) * 0.20f)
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
          when {
            nodeName == "Spine_3" || nodeName == "Spine_4" -> {
              val shockZ = if (shocked) sin(t * 42f) * 0.14f else 0f
              val hunch = if (chasing) 0.10f else 0.03f
              GlbAnimator.rotateJointEuler(rotQ, off, hunch, turnLean * 0.5f, shockZ + turnLean * 0.3f)
            }
            nodeName == "Head" -> {
              GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 1.7f) * 0.05f, twitch * 0.7f, twitch + if (shocked) sin(t * 46f) * 0.24f else 0f)
            }
            shocked && nodeName.startsWith("ClawBig_1") -> {
              GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 46f) * 0.24f, 0f, cos(t * 40f) * 0.20f)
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
    val py = if (m.grabActive) m.grabY + 0.55f else m.y
    val pz = if (m.grabActive) m.grabZ else m.z
    val pYaw = if (m.grabActive) m.grabYaw else m.yaw
    val shocked = m.shockTimer > 0f
    val chasing = m.state == "CHASE" || m.state == "CEILING_STALK" || m.state == "CEILING_DROP" || m.grabActive
    val dt = m.animState.updateSpatial(px, pz, pYaw, t)
    val moving = m.animState.smoothedSpeed > 0.16f || m.state == "CEILING_DROP" || m.state == "CEILING_CLIMB"

    val heightFrac = if (m.grabActive) 0f else (py / TavanAvcisiMonster.CEILING_Y).coerceIn(0f, 1f)
    val flipRoll = PI.toFloat() * GlMath.smoothstep(0.15f, 0.72f, heightFrac)

    m.auraColorHex = when {
      shocked -> 0x26c6da
      m.state == "CEILING_DROP" -> 0xff1744
      chasing -> 0xff3d00
      else -> 0x8f1d0e
    }
    m.auraIntensity = when {
      shocked -> 2.15f
      m.state == "CEILING_DROP" -> 1.15f
      chasing -> 0.58f
      else -> 0.14f
    }
    m.auraHeight = if (heightFrac > 0.5f) -0.45f else 0.82f
    m.auraRange = if (shocked) 4.6f else if (chasing) 3.8f else 2.8f

    val model = assets.surungenModel
    val anim = assets.surungenAnim
    if (model != null && anim != null) {
      val clipName = when {
        m.grabActive || m.state == "CEILING_DROP" -> "Attack"
        shocked -> "Hit"
        moving && chasing -> "Run"
        moving -> "Walk"
        else -> "Idle"
      }
      val loop = !shocked
      val rate = when {
        m.grabActive -> 1.15f
        m.state == "CEILING_DROP" -> 1.45f
        shocked -> 0.90f
        moving && chasing -> (m.animState.smoothedSpeed / 3.8f).coerceIn(0.95f, 1.38f)
        moving -> (m.animState.smoothedSpeed / 2.4f).coerceIn(0.88f, 1.25f)
        else -> 1.0f
      }
      val clip = model.findClip(clipName, "Walk", "Idle")
      val sPulse = shockTint(shocked, t)
      val turnLean = (m.animState.turnRate * 0.08f).coerceIn(-0.22f, 0.22f)

      st.push()
      st.translate(px, py, pz)
      st.rotateY(pYaw)
      st.rotateZ(flipRoll)
      st.scale(0.86f, 0.80f, 0.86f)
      m.animState.stepAndDraw(
        animator = anim,
        renderer = renderer,
        clip = clip,
        dt = dt,
        loop = loop,
        rate = rate,
        transitionSec = if (m.grabActive || shocked || m.state == "CEILING_DROP") 0.12f else 0.20f,
        jointOverlay = { nodeName, rotQ, off, _, _ ->
          when {
            nodeName == "Body" -> {
              val divePitch = when {
                m.grabActive -> -0.30f
                m.state == "CEILING_DROP" -> 0.55f
                else -> 0f
              }
              val shockRoll = if (shocked) sin(t * 48f) * 0.20f else 0f
              GlbAnimator.rotateJointEuler(rotQ, off, divePitch, turnLean * 0.5f, shockRoll + turnLean)
            }
            shocked && nodeName.startsWith("Shoulder") -> {
              GlbAnimator.rotateJointEuler(rotQ, off, sin(t * 46f) * 0.22f, 0f, cos(t * 42f) * 0.22f)
            }
          }
        },
        matResolver = { _ ->
          if (sPulse != 0) {
            val c = Color3.fromHex(sPulse)
            GlbMatOverride(
              r = c.r, g = c.g, b = c.b,
              roughness = 0.24f, metallic = 0.45f,
              emissiveHex = 0x167888, emissiveIntensity = 0.55f,
              horrorSkin = 1.8f,
            )
          } else {
            GlbMatOverride(
              r = 0.72f, g = 0.24f, b = 0.20f,
              roughness = 0.20f, metallic = 0.52f,
              emissiveHex = if (chasing) 0x5c0a04 else 0x220402,
              emissiveIntensity = if (chasing) 0.55f else 0.20f,
              horrorSkin = 1.95f,
              normalOverride = assets.redSinew.normal,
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
    st.rotateZ(flipRoll)
    renderer.setMaterial(diffuse = assets.redSinew.diffuse, normal = assets.redSinew.normal, baseColorHex = 0x521814, roughness = 0.22f, horrorSkin = 1.85f)
    st.push(); st.translate(0f, 0.45f, 0f); st.scale(0.60f, 0.38f, 0.80f); renderer.drawMesh(assets.unitSphere); st.pop()
    st.pop()
  }
}
