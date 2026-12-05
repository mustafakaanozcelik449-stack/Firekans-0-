package com.example.gles.entities

import com.example.gles.core.CharacterTextures
import com.example.gles.core.GlMath
import com.example.gles.core.GlTexture
import com.example.gles.core.GpuMesh
import com.example.gles.core.MaterialTexPair
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.core.SculptedMeshes
import com.example.gles.core.TextureRegistry
import com.example.gles.world.StationWorldRenderer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class AbsurdChaosGpuAssets(
  meshes: MeshRegistry,
  textures: TextureRegistry,
  lowMemoryMode: Boolean = false,
) {
  private val texSize = if (lowMemoryMode) 128 else 256
  private val aniso = if (lowMemoryMode) 1 else 4

  val woodPair: MaterialTexPair
  val cactusPair: MaterialTexPair
  val chitinPair: MaterialTexPair
  val flyChitinPair: MaterialTexPair
  val wingTex: GlTexture
  val suitDoctorPair: MaterialTexPair
  val suitDivaPair: MaterialTexPair
  val suitKongrePair: MaterialTexPair
  val skinPair: MaterialTexPair
  val paleSkinPair: MaterialTexPair
  val armorPair: MaterialTexPair

  init {
    var wPair: MaterialTexPair
    var cPair: MaterialTexPair
    var chPair: MaterialTexPair
    var fChPair: MaterialTexPair
    var wTex: GlTexture
    var docPair: MaterialTexPair
    var divPair: MaterialTexPair
    var konPair: MaterialTexPair
    var skPair: MaterialTexPair
    var pSkPair: MaterialTexPair
    var arPair: MaterialTexPair
    try {
      wPair = CharacterTextures.createWoodBarkPair(textures, size = texSize)
      cPair = CharacterTextures.createCactusPair(textures, size = texSize)
      chPair = CharacterTextures.createChitinPair(textures, 0x38201b, 0xff1744, size = texSize, anisotropy = aniso)
      fChPair = CharacterTextures.createChitinPair(textures, 0x1b4d24, 0x76ff03, size = texSize, anisotropy = aniso)
      wTex = textures.track(GlTexture(CharacterTextures.createWingMembraneBitmap(0x76ff03, size = texSize), repeat = false, anisotropyLevel = aniso))
      docPair = CharacterTextures.createTacticalSuitPair(textures, 0xf2f4f7, 0x0288d1, size = texSize, anisotropy = aniso)
      divPair = CharacterTextures.createTacticalSuitPair(textures, 0xd838f2, 0xffd740, size = texSize, anisotropy = aniso)
      konPair = CharacterTextures.createTacticalSuitPair(textures, 0x1a237e, 0xd50000, size = texSize, anisotropy = aniso)
      skPair = CharacterTextures.createDetailedSkinPair(textures, 0xf7cbb2, 0xd8a184, size = texSize)
      pSkPair = CharacterTextures.createDetailedSkinPair(textures, 0xe1e7ea, 0x9aa9b2, size = texSize)
      arPair = CharacterTextures.createRustedArmorPair(textures, size = texSize, anisotropy = aniso)
    } catch (_: OutOfMemoryError) {
      wPair = CharacterTextures.createWoodBarkPair(textures, size = 128)
      cPair = CharacterTextures.createCactusPair(textures, size = 128)
      chPair = CharacterTextures.createChitinPair(textures, 0x38201b, 0xff1744, size = 128, anisotropy = 1)
      fChPair = CharacterTextures.createChitinPair(textures, 0x1b4d24, 0x76ff03, size = 128, anisotropy = 1)
      wTex = textures.track(GlTexture(CharacterTextures.createWingMembraneBitmap(0x76ff03, size = 128), repeat = false, anisotropyLevel = 1))
      docPair = CharacterTextures.createTacticalSuitPair(textures, 0xf2f4f7, 0x0288d1, size = 128, anisotropy = 1)
      divPair = CharacterTextures.createTacticalSuitPair(textures, 0xd838f2, 0xffd740, size = 128, anisotropy = 1)
      konPair = CharacterTextures.createTacticalSuitPair(textures, 0x1a237e, 0xd50000, size = 128, anisotropy = 1)
      skPair = CharacterTextures.createDetailedSkinPair(textures, 0xf7cbb2, 0xd8a184, size = 128)
      pSkPair = CharacterTextures.createDetailedSkinPair(textures, 0xe1e7ea, 0x9aa9b2, size = 128)
      arPair = CharacterTextures.createRustedArmorPair(textures, size = 128, anisotropy = 1)
    }
    woodPair = wPair
    cactusPair = cPair
    chitinPair = chPair
    flyChitinPair = fChPair
    wingTex = wTex
    suitDoctorPair = docPair
    suitDivaPair = divPair
    suitKongrePair = konPair
    skinPair = skPair
    paleSkinPair = pSkPair
    armorPair = arPair
  }

  val roundedBox: GpuMesh = meshes.track(SculptedMeshes.createRoundedBox(1f, 1f, 1f, power = 0.26f, rings = 10, sectors = 18))
  val torso: GpuMesh = meshes.track(SculptedMeshes.createHumanTorso(female = false))
  val vest: GpuMesh = meshes.track(SculptedMeshes.createTacticalVest(female = false))
  val cranium: GpuMesh = meshes.track(SculptedMeshes.createHumanCranium())
  val limb: GpuMesh = meshes.track(SculptedMeshes.createTaperedLimb(0.92f, 1.08f, 0.72f, sectors = 18))
  val claw: GpuMesh = meshes.track(SculptedMeshes.createCurvedClaw(0.36f, 0.032f, 0.72f, segs = 10, sectors = 12))
  val carapace: GpuMesh = meshes.track(SculptedMeshes.createCarapaceShell(0.54f, 0.28f, 0.38f))
  val wingBlade: GpuMesh = meshes.track(SculptedMeshes.createWingBlade(0.76f, 0.30f, segs = 8))
  val logBody: GpuMesh = meshes.track(
    SculptedMeshes.createLathe(
      profile = listOf(
        Triple(0.001f, -0.66f, 0f),
        Triple(0.24f, -0.62f, 0f),
        Triple(0.27f, -0.30f, 0f),
        Triple(0.25f, 0.05f, 0f),
        Triple(0.27f, 0.42f, 0f),
        Triple(0.23f, 0.63f, 0f),
        Triple(0.001f, 0.67f, 0f),
      ),
      sectors = 22,
    )
  )
  val ribTorus: GpuMesh = meshes.track(MeshBuilders.createTorus(0.18f, 0.022f, 8, 18))
  val cyl: GpuMesh = meshes.track(MeshBuilders.createCylinder(1f, 1f, 1f, 18))
  val sphere: GpuMesh = meshes.track(MeshBuilders.createSphere(1f, 16, 20))
  val cone: GpuMesh = meshes.track(MeshBuilders.createCone(1f, 1f, 14))
  val torus: GpuMesh = meshes.track(MeshBuilders.createTorus(0.4f, 0.08f, 10, 20))
}

class AbsurdChaosRenderer {
  private var assets: AbsurdChaosGpuAssets? = null

  fun initGl(renderer: StationWorldRenderer) {
    assets = AbsurdChaosGpuAssets(renderer.meshes, renderer.textures, renderer.lowMemoryMode)
  }

  fun drawOpaque(
    renderer: StationWorldRenderer,
    system: AbsurdChaosSystem,
    t: Float,
  ) {
    if (!system.enabled) return
    val a = assets ?: return
    for (prop in system.props) {
      if (prop.collected) continue
      drawProp(renderer, a, prop, t)
    }
    for (actor in system.actors) {
      drawActor(renderer, a, actor, t)
    }
  }

  private fun drawProp(
    r: StationWorldRenderer,
    a: AbsurdChaosGpuAssets,
    prop: ChaosProp,
    t: Float,
  ) {
    val st = r.stack
    st.push()
    st.translate(prop.x, 0f, prop.z)

    when (prop.kind) {
      ChaosPropKind.KONGRE_KURSUSU -> {
        r.setMaterial(diffuse = a.woodPair.diffuse, normal = a.woodPair.normal, baseColorHex = 0x6d4c41, roughness = 0.54f)
        st.push(); st.translate(0f, 0.06f, 0f); st.scale(1.06f, 0.12f, 0.68f); r.drawMesh(a.roundedBox); st.pop()
        st.push(); st.translate(0f, 0.64f, 0f); st.scale(0.92f, 1.12f, 0.52f); r.drawMesh(a.roundedBox); st.pop()
        st.push(); st.translate(0f, 1.24f, 0.04f); st.rotateX(0.14f); st.scale(1.02f, 0.08f, 0.64f); r.drawMesh(a.roundedBox); st.pop()
        r.setMaterial(baseColorHex = 0x1565c0, emissiveHex = 0x0d47a1, emissiveIntensity = 0.85f)
        st.push(); st.translate(0f, 0.78f, 0.27f); st.scale(0.68f, 0.50f, 0.04f); r.drawMesh(a.roundedBox); st.pop()
        r.setMaterial(baseColorHex = 0xffd54f, emissiveHex = 0xffb300, emissiveIntensity = 1.4f, metallic = 0.85f)
        st.push(); st.translate(0f, 1.38f, 0.14f); st.rotateX(0.28f); st.scale(0.025f, 0.28f, 0.025f); r.drawMesh(a.cyl); st.pop()
        st.push(); st.translate(0f, 1.54f, 0.19f); st.scale(0.055f, 0.065f, 0.055f); r.drawMesh(a.sphere); st.pop()
      }
      ChaosPropKind.KALEMLIK -> {
        val bob = 0.58f + sin(t * 2.8f + prop.x) * 0.06f
        st.translate(0f, bob, 0f)
        st.rotateY(t * 1.4f)
        r.setMaterial(baseColorHex = 0x00bcd4, emissiveHex = 0x00838f, emissiveIntensity = 1.1f, metallic = 0.45f, roughness = 0.28f)
        st.push(); st.scale(0.19f, 0.34f, 0.19f); r.drawMesh(a.cyl); st.pop()
        r.setMaterial(baseColorHex = 0xe0f7fa, metallic = 0.8f)
        st.push(); st.translate(0f, 0.17f, 0f); st.rotateX(GlMath.HALF_PI); st.scale(0.48f, 0.48f, 0.24f); r.drawMesh(a.torus); st.pop()
        val colors = intArrayOf(0xff1744, 0xffea00, 0x00e676, 0xd500f9)
        for (i in 0 until 4) {
          r.setMaterial(baseColorHex = colors[i], emissiveHex = colors[i], emissiveIntensity = 1.4f, unlit = true)
          st.push()
          st.translate((i - 1.5f) * 0.05f, 0.24f, (i % 2 - 0.5f) * 0.05f)
          st.rotateZ((i - 1.5f) * 0.16f)
          st.scale(0.024f, 0.26f, 0.024f)
          r.drawMesh(a.cyl)
          st.translate(0f, 0.62f, 0f)
          st.scale(1.05f, 0.28f, 1.05f)
          r.drawMesh(a.cone)
          st.pop()
        }
      }
      ChaosPropKind.LGS_MAT_KITABI -> {
        val bob = 0.78f + sin(t * 2.5f + prop.z) * 0.09f
        st.translate(0f, bob, 0f)
        st.rotateY(t * 1.1f)
        st.rotateX(0.32f)
        r.setMaterial(baseColorHex = 0xd50000, emissiveHex = 0xb71c1c, emissiveIntensity = 1.05f, roughness = 0.36f)
        st.push(); st.scale(0.54f, 0.70f, 0.11f); r.drawMesh(a.roundedBox); st.pop()
        // White paper page edge block + cover panels
        r.setMaterial(baseColorHex = 0xf5f2ea, roughness = 0.82f)
        st.push(); st.translate(0.02f, 0f, 0f); st.scale(0.51f, 0.66f, 0.085f); r.drawMesh(a.roundedBox); st.pop()
        r.setMaterial(baseColorHex = 0xffffff, emissiveHex = 0xffffff, emissiveIntensity = 0.9f, unlit = true)
        st.push(); st.translate(0f, 0.13f, 0.062f); st.scale(0.36f, 0.18f, 0.02f); r.drawMesh(a.roundedBox); st.pop()
        r.setMaterial(baseColorHex = 0x2979ff, emissiveHex = 0x2979ff, emissiveIntensity = 1.3f, unlit = true)
        st.push(); st.translate(0f, -0.14f, 0.062f); st.scale(0.36f, 0.10f, 0.02f); r.drawMesh(a.roundedBox); st.pop()
      }
    }
    st.pop()
  }

  private fun drawActor(
    r: StationWorldRenderer,
    a: AbsurdChaosGpuAssets,
    actor: ChaosActor,
    t: Float,
  ) {
    val st = r.stack
    val stunned = actor.stunTimer > 0f
    val bounce = if (stunned) 0f else abs(sin(t * 6.5f + actor.x)) * 0.10f
    val strideTilt = if (stunned) 0f else sin(t * 6.5f + actor.x) * 0.065f

    st.push()
    st.translate(actor.x, bounce, actor.z)
    st.rotateY(actor.yaw)
    if (stunned) st.rotateZ(sin(t * 36f) * 0.18f) else st.rotateZ(strideTilt)

    when (actor.kind) {
      ChaosActorKind.TUNG_SAHUR -> {
        // Sculpted normal-mapped wood-bark log + expressive eyes & brows + articulated limbs + carved baseball bat
        r.setMaterial(diffuse = a.woodPair.diffuse, normal = a.woodPair.normal, baseColorHex = 0x9b622e, roughness = 0.64f)
        st.push(); st.translate(0f, 1.06f, 0f); st.rotateX(sin(t * 13f) * 0.05f); r.drawMesh(a.logBody); st.pop()
        r.setMaterial(baseColorHex = 0xffffff, emissiveHex = 0xffffff, emissiveIntensity = 1.05f, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.095f, 1.36f, 0.24f); st.scale(0.068f, 0.068f, 0.045f); r.drawMesh(a.sphere); st.pop()
        }
        r.setMaterial(baseColorHex = 0x111111, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.095f, 1.36f, 0.278f); st.scale(0.028f, 0.028f, 0.02f); r.drawMesh(a.sphere); st.pop()
          st.push(); st.translate(s * 0.10f, 1.46f + sin(t * 8f) * 0.012f, 0.25f); st.rotateZ(s * -0.18f); st.scale(0.11f, 0.026f, 0.04f); r.drawMesh(a.roundedBox); st.pop()
        }
        st.push(); st.translate(0f, 1.15f, 0.255f); st.scale(0.20f, 0.06f, 0.04f); r.drawMesh(a.roundedBox); st.pop()

        r.setMaterial(diffuse = a.woodPair.diffuse, normal = a.woodPair.normal, baseColorHex = 0x76451b, roughness = 0.68f)
        for (s in intArrayOf(-1, 1)) {
          st.push()
          st.translate(s * 0.14f, 0.44f, 0f)
          st.rotateX(sin(t * 9f) * 0.42f * s)
          st.push(); st.translate(0f, -0.18f, 0f); st.scale(0.055f, 0.44f, 0.055f); r.drawMesh(a.limb); st.pop()
          st.push(); st.translate(0f, -0.40f, 0.04f); st.rotateX(sin(t * 9f + 0.6f) * 0.18f * s); st.scale(0.10f, 0.065f, 0.18f); r.drawMesh(a.roundedBox); st.pop()
          st.pop()
          // Arms
          st.push()
          st.translate(s * 0.29f, 1.10f, 0f)
          st.rotateX(if (s > 0) -0.82f + sin(t * 10f) * 0.34f else sin(t * 9f) * 0.38f)
          st.push(); st.translate(0f, -0.18f, 0f); st.scale(0.044f, 0.38f, 0.044f); r.drawMesh(a.limb); st.pop()
          if (s > 0) {
            r.setMaterial(diffuse = a.woodPair.diffuse, normal = a.woodPair.normal, baseColorHex = 0xdcb076, roughness = 0.44f)
            st.push(); st.translate(0f, -0.34f, 0.26f); st.rotateX(GlMath.HALF_PI + sin(t * 10f - 0.35f) * 0.22f); st.scale(0.058f, 0.92f, 0.058f); r.drawMesh(a.limb); st.pop()
          }
          st.pop()
        }
      }

      ChaosActorKind.LIRILI_LARILA -> {
        // Ribbed normal-mapped cactus elephant + curved trunk + flop ears + giant flip-flop sandals
        r.setMaterial(diffuse = a.cactusPair.diffuse, normal = a.cactusPair.normal, baseColorHex = 0x3b8f3f, roughness = 0.58f)
        st.push(); st.translate(0f, 0.98f, 0f); st.scale(0.36f, 0.96f, 0.34f); r.drawMesh(a.limb); st.pop()
        st.push(); st.translate(0f, 1.56f, 0.06f); st.scale(0.30f, 0.28f, 0.32f); r.drawMesh(a.sphere); st.pop()
        // Saguaro cactus arms
        for (s in intArrayOf(-1, 1)) {
          st.push()
          st.translate(s * 0.34f, 1.06f, 0f)
          st.rotateZ(s * -0.55f)
          st.push(); st.scale(0.11f, 0.42f, 0.11f); r.drawMesh(a.limb); st.pop()
          st.push(); st.translate(s * 0.04f, 0.24f, 0f); st.rotateZ(s * 0.55f); st.scale(0.10f, 0.30f, 0.10f); r.drawMesh(a.limb); st.pop()
          st.pop()
        }
        // Sculpted curved elephant trunk & ears
        st.push()
        st.translate(0f, 1.46f, 0.34f)
        st.rotateX(0.95f + sin(t * 4f) * 0.18f)
        st.scale(0.085f, 0.54f, 0.085f)
        r.drawMesh(a.limb)
        st.pop()
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.42f, 1.56f, -0.02f); st.rotateY(s * (-0.32f + sin(t * 6.5f) * 0.16f)); st.scale(0.28f, 0.38f, 0.07f); r.drawMesh(a.roundedBox); st.pop()
        }
        // Eyes
        r.setMaterial(baseColorHex = 0xffffff, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.12f, 1.66f, 0.32f); st.scale(0.055f, 0.055f, 0.035f); r.drawMesh(a.sphere); st.pop()
        }
        // Giant bright flip-flop sandals + strap
        for (s in intArrayOf(-1, 1)) {
          r.setMaterial(baseColorHex = 0xff6d00, emissiveHex = 0xff6d00, emissiveIntensity = 0.7f, roughness = 0.42f)
          st.push(); st.translate(s * 0.22f, 0.07f, 0.12f); st.scale(0.24f, 0.10f, 0.46f); r.drawMesh(a.roundedBox); st.pop()
          r.setMaterial(baseColorHex = 0xffea00, roughness = 0.35f)
          st.push(); st.translate(s * 0.22f, 0.14f, 0.16f); st.scale(0.28f, 0.22f, 0.22f); r.drawMesh(a.torus); st.pop()
        }
      }

      ChaosActorKind.HOROR_BOCEGI -> {
        // Segmented glossy armored cockroach with curved carapace, 6 jointed legs, mandibles & twitching antennae
        r.setMaterial(diffuse = a.chitinPair.diffuse, normal = a.chitinPair.normal, baseColorHex = 0x4e302b, metallic = 0.45f, roughness = 0.20f)
        for (seg in -1..1) {
          val sc = 1.0f - abs(seg) * 0.14f
          st.push(); st.translate(0f, 0.34f, seg * 0.28f); st.scale(0.88f * sc, 0.85f * sc, 0.92f); r.drawMesh(a.carapace); st.pop()
        }
        st.push(); st.translate(0f, 0.38f, 0.70f); st.scale(0.62f, 0.65f, 0.68f); r.drawMesh(a.carapace); st.pop()

        r.setMaterial(baseColorHex = 0xff1744, emissiveHex = 0xff1744, emissiveIntensity = 2.4f, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.10f, 0.43f, 0.88f); st.scale(0.048f, 0.048f, 0.048f); r.drawMesh(a.sphere); st.pop()
        }
        r.setMaterial(diffuse = a.chitinPair.diffuse, normal = a.chitinPair.normal, baseColorHex = 0x5d4037, roughness = 0.32f)
        for (row in -1..1) {
          for (s in intArrayOf(-1, 1)) {
            st.push()
            st.translate(s * 0.36f, 0.28f, row * 0.30f)
            st.rotateZ(s * (0.65f + sin(t * 24f + row) * 0.35f))
            st.push(); st.translate(0f, -0.18f, 0f); st.scale(0.036f, 0.40f, 0.036f); r.drawMesh(a.limb); st.pop()
            st.pop()
          }
        }
        for (s in intArrayOf(-1, 1)) {
          st.push()
          st.translate(s * 0.12f, 0.52f, 0.84f)
          st.rotateX(0.65f)
          st.rotateZ(s * -0.35f + sin(t * 14f) * 0.15f)
          st.scale(0.55f, 1.55f, 0.55f)
          r.drawMesh(a.claw)
          st.pop()
        }
      }

      ChaosActorKind.DOKTOR -> {
        drawSculptedHuman(r, a, a.suitDoctorPair, coatHex = 0xffffff, pantsHex = 0x0288d1, t = t)
        // Stethoscope + metallic head mirror + giant glowing cyan syringe
        r.setMaterial(baseColorHex = 0x182026, roughness = 0.4f)
        st.push(); st.translate(0f, 1.52f, 0.04f); st.rotateX(GlMath.HALF_PI); st.scale(0.26f, 0.26f, 0.14f); r.drawMesh(a.torus); st.pop()
        r.setMaterial(baseColorHex = 0xe0e0e0, metallic = 0.92f, roughness = 0.14f)
        st.push(); st.translate(0f, 1.88f, 0.14f); st.rotateX(GlMath.HALF_PI); st.scale(0.08f, 0.03f, 0.08f); r.drawMesh(a.cyl); st.pop()
        // Giant glowing syringe in right hand with jab motion
        st.push()
        st.translate(0.32f, 1.18f + sin(t * 7f) * 0.04f, 0.34f)
        st.rotateX(PI.toFloat() * 0.38f + sin(t * 7f - 0.3f) * 0.14f)
        r.setMaterial(baseColorHex = 0x00e5ff, emissiveHex = 0x00e5ff, emissiveIntensity = 1.8f, unlit = true)
        st.push(); st.scale(0.052f, 0.48f, 0.052f); r.drawMesh(a.cyl); st.pop()
        r.setMaterial(baseColorHex = 0xeceff1, metallic = 0.92f, roughness = 0.15f)
        st.push(); st.translate(0f, 0.34f, 0f); st.scale(0.012f, 0.24f, 0.012f); r.drawMesh(a.cone); st.pop()
        st.push(); st.translate(0f, -0.30f, 0f); st.scale(0.08f, 0.025f, 0.08f); r.drawMesh(a.cyl); st.pop()
        st.pop()
      }

      ChaosActorKind.SINEK -> {
        // Giant hovering fly with normal-mapped iridescent thorax/abdomen, 6 legs, glowing red compound eyes, and 4 veined airfoil wings!
        val hover = 1.48f + sin(t * 14f) * 0.14f
        st.push()
        st.translate(0f, hover, 0f)
        r.setMaterial(diffuse = a.flyChitinPair.diffuse, normal = a.flyChitinPair.normal, baseColorHex = 0x266d2e, metallic = 0.65f, roughness = 0.20f)
        st.push(); st.scale(0.24f, 0.22f, 0.34f); r.drawMesh(a.sphere); st.pop()
        st.push(); st.translate(0f, -0.05f, -0.34f); st.rotateX(-0.18f); st.scale(0.76f, 0.86f, 1.08f); r.drawMesh(a.carapace); st.pop()
        // Compound glowing red eyes + proboscis
        r.setMaterial(baseColorHex = 0xff1744, emissiveHex = 0xff1744, emissiveIntensity = 2.2f, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.13f, 0.08f, 0.28f); st.scale(0.115f, 0.125f, 0.115f); r.drawMesh(a.sphere); st.pop()
        }
        r.setMaterial(baseColorHex = 0x162219, roughness = 0.4f)
        st.push(); st.translate(0f, -0.06f, 0.34f); st.rotateX(PI.toFloat() * 0.65f); st.scale(0.45f, 0.55f, 0.45f); r.drawMesh(a.claw); st.pop()
        // 6 tucked legs
        for (row in -1..1) {
          for (s in intArrayOf(-1, 1)) {
            st.push()
            st.translate(s * 0.14f, -0.14f, row * 0.12f)
            st.rotateZ(s * 0.45f)
            st.rotateX(0.35f)
            st.scale(0.022f, 0.30f, 0.022f)
            r.drawMesh(a.limb)
            st.pop()
          }
        }
        // Veined flapping cambered wings (forewings + hindwings)
        r.setMaterial(diffuse = a.wingTex, baseColorHex = 0xe0f7fa, emissiveHex = 0x76ff03, emissiveIntensity = 0.95f, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push()
          st.translate(s * 0.14f, 0.16f, 0.02f)
          st.rotateZ(s * (0.28f + sin(t * 48f) * 0.58f))
          if (s < 0) st.scale(-1f, 1f, 1f)
          r.drawMesh(a.wingBlade)
          st.pop()
          st.push()
          st.translate(s * 0.12f, 0.14f, -0.12f)
          st.rotateZ(s * (-0.10f + sin(t * 48f + 0.6f) * 0.48f))
          st.scale(s * 0.72f, 0.72f, 0.72f)
          r.drawMesh(a.wingBlade)
          st.pop()
        }
        st.pop()
      }

      ChaosActorKind.DIVA -> {
        drawSculptedHuman(r, a, a.suitDivaPair, coatHex = 0xe040fb, pantsHex = 0x16161c, t = t)
        // Gold designer shades + sparkling mic
        r.setMaterial(baseColorHex = 0xffd740, emissiveHex = 0xffab00, emissiveIntensity = 2.1f, unlit = true)
        st.push(); st.translate(0f, 1.79f, 0.14f); st.scale(0.24f, 0.07f, 0.05f); r.drawMesh(a.roundedBox); st.pop()
        r.setMaterial(baseColorHex = 0x1c2228, metallic = 0.85f)
        st.push(); st.translate(0.32f, 1.24f, 0.24f); st.rotateX(0.35f); st.scale(0.022f, 0.20f, 0.022f); r.drawMesh(a.cyl); st.pop()
        r.setMaterial(baseColorHex = 0xffd740, emissiveHex = 0xffab00, emissiveIntensity = 2.0f, unlit = true)
        st.push(); st.translate(0.32f, 1.37f, 0.28f); st.scale(0.055f, 0.055f, 0.055f); r.drawMesh(a.sphere); st.pop()
      }

      ChaosActorKind.KONGRE_BASKANI -> {
        drawSculptedHuman(r, a, a.suitKongrePair, coatHex = 0x1a237e, pantsHex = 0x263238, t = t)
        r.setMaterial(baseColorHex = 0xff1744, emissiveHex = 0xd50000, emissiveIntensity = 1.0f)
        st.push(); st.translate(0f, 1.28f, 0.17f); st.scale(0.075f, 0.34f, 0.03f); r.drawMesh(a.roundedBox); st.pop()
      }

      ChaosActorKind.OCU -> {
        // Dark hooded specter with glowing amber eyes, jagged claw grin & clawed shadow arms
        r.setMaterial(diffuse = a.armorPair.diffuse, normal = a.armorPair.normal, baseColorHex = 0x14141c, roughness = 0.86f)
        st.push(); st.translate(0f, 1.04f, 0f); st.scale(0.44f, 1.15f, 0.42f); r.drawMesh(a.cone); st.pop()
        st.push(); st.translate(0f, 1.76f, 0f); r.drawMesh(a.cranium); st.pop()
        st.push(); st.translate(0f, 1.82f, -0.02f); st.scale(0.18f, 0.20f, 0.19f); r.drawMesh(a.sphere); st.pop()
        r.setMaterial(baseColorHex = 0xffea00, emissiveHex = 0xffd600, emissiveIntensity = 2.8f, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.085f, 1.80f, 0.15f); st.scale(0.048f, 0.048f, 0.032f); r.drawMesh(a.sphere); st.pop()
        }
        st.push(); st.translate(0f, 1.66f, 0.145f); st.scale(0.17f, 0.052f, 0.04f); r.drawMesh(a.roundedBox); st.pop()
        r.setMaterial(baseColorHex = 0x14141c, roughness = 0.7f)
        for (s in intArrayOf(-1, 1)) {
          st.push()
          st.translate(s * 0.28f, 1.46f, 0.08f)
          st.rotateX(-0.95f + sin(t * 8f) * 0.25f * s)
          st.push(); st.translate(0f, -0.26f, 0f); st.scale(0.048f, 0.56f, 0.048f); r.drawMesh(a.limb); st.pop()
          st.push(); st.translate(0f, -0.54f, 0.04f); st.rotateX(PI.toFloat() * 0.8f); st.scale(0.75f, 0.75f, 0.75f); r.drawMesh(a.claw); st.pop()
          st.pop()
        }
      }

      ChaosActorKind.LULULU -> {
        r.setMaterial(baseColorHex = 0x18ffff, emissiveHex = 0x00bcd4, emissiveIntensity = 1.6f)
        st.push(); st.translate(0f, 1.05f, 0f); st.rotateY(t * 4f); st.scale(0.42f, 0.42f, 0.42f); r.drawMesh(a.sphere); st.pop()
        r.setMaterial(baseColorHex = 0xff4081, emissiveHex = 0xff4081, emissiveIntensity = 2.0f, unlit = true)
        st.push(); st.translate(0f, 1.05f, 0f); st.rotateX(t * 3.5f); st.scale(1.35f, 1.35f, 1.35f); r.drawMesh(a.torus); st.pop()
        r.setMaterial(baseColorHex = 0xffea00, emissiveHex = 0xffea00, emissiveIntensity = 1.8f, unlit = true)
        st.push(); st.translate(0f, 1.05f, 0f); st.rotateY(t * 3.0f); st.rotateZ(0.8f); st.scale(1.12f, 1.12f, 1.12f); r.drawMesh(a.torus); st.pop()
        r.setMaterial(baseColorHex = 0xffffff, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.16f, 1.16f, 0.39f); st.scale(0.09f, 0.09f, 0.05f); r.drawMesh(a.sphere); st.pop()
        }
      }

      ChaosActorKind.SCP_096 -> {
        // Towering gaunt pale humanoid with exposed ribcage, sculpted cranium, unhinging jaw & abnormally long clawed arms
        val enraged = actor.rageTimer > 0f
        r.setMaterial(diffuse = a.paleSkinPair.diffuse, normal = a.paleSkinPair.normal, baseColorHex = 0xdfe6e9, emissiveHex = if (enraged) 0xff1744 else 0x455a64, emissiveIntensity = if (enraged) 1.15f else 0.28f, roughness = 0.44f)
        st.push(); st.translate(0f, 1.42f, 0f); st.scale(0.95f, 1.24f, 0.85f); r.drawMesh(a.torso); st.pop()
        for (rib in 0 until 4) {
          st.push(); st.translate(0f, 1.62f - rib * 0.11f, 0.03f); st.rotateX(GlMath.HALF_PI); st.scale(1.02f - rib * 0.07f, 0.72f, 1f); r.drawMesh(a.ribTorus); st.pop()
        }
        // Cranium + unhinged jaw
        st.push()
        st.translate(0f, 2.08f, 0.02f)
        r.drawMesh(a.cranium)
        if (enraged) {
          r.setMaterial(baseColorHex = 0x200000, emissiveHex = 0xff1744, emissiveIntensity = 1.6f, unlit = true)
          st.push(); st.translate(0f, -0.09f, 0.12f); st.scale(0.11f, 0.24f, 0.07f); r.drawMesh(a.roundedBox); st.pop()
        }
        st.pop()

        r.setMaterial(diffuse = a.paleSkinPair.diffuse, normal = a.paleSkinPair.normal, baseColorHex = 0xdfe6e9, emissiveHex = if (enraged) 0xff1744 else 0x455a64, emissiveIntensity = if (enraged) 1.0f else 0.22f)
        for (s in intArrayOf(-1, 1)) {
          st.push()
          st.translate(s * 0.13f, 0.94f, 0f)
          st.rotateX(sin(t * (if (enraged) 16f else 4f)) * 0.45f * s)
          st.push(); st.translate(0f, -0.24f, 0f); st.scale(0.064f, 0.50f, 0.064f); r.drawMesh(a.limb); st.pop()
          st.push(); st.translate(0f, -0.70f, 0f); st.scale(0.052f, 0.48f, 0.052f); r.drawMesh(a.limb); st.pop()
          st.pop()

          // Extra-long gaunt arms + bloody claws
          st.push()
          st.translate(s * 0.26f, 1.78f, 0.04f)
          st.rotateX(if (enraged) -1.25f + sin(t * 20f) * 0.45f else -0.45f)
          st.push(); st.translate(0f, -0.52f, 0f); st.scale(0.048f, 1.08f, 0.048f); r.drawMesh(a.limb); st.pop()
          r.setMaterial(baseColorHex = 0x7f0000, roughness = 0.25f)
          for (ci in -1..1) {
            st.push(); st.translate(ci * 0.025f, -1.04f, 0.03f); st.rotateX(PI.toFloat() * 0.85f); st.scale(0.45f, 0.65f, 0.45f); r.drawMesh(a.claw); st.pop()
          }
          st.pop()
        }
      }

      ChaosActorKind.SCP_001 -> {
        // Towering fiery golden-crimson Gate Guardian with armored body, halo, 4 cambered angel wings & crossguard flaming sword
        st.push()
        st.translate(0f, 0.45f + sin(t * 2.2f) * 0.15f, 0f)
        r.setMaterial(diffuse = a.armorPair.diffuse, normal = a.armorPair.normal, baseColorHex = 0xff8f00, emissiveHex = 0xff6d00, emissiveIntensity = 1.9f, metallic = 0.85f, roughness = 0.22f)
        st.push(); st.translate(0f, 1.48f, 0f); st.scale(1.25f, 1.45f, 1.15f); r.drawMesh(a.torso); st.pop()
        st.push(); st.translate(0f, 1.56f, 0f); st.scale(1.30f, 1.40f, 1.20f); r.drawMesh(a.vest); st.pop()
        st.push(); st.translate(0f, 2.28f, 0f); st.scale(1.25f, 1.25f, 1.25f); r.drawMesh(a.cranium); st.pop()
        // Radiant Halo
        r.setMaterial(baseColorHex = 0xffff8d, emissiveHex = 0xffab00, emissiveIntensity = 3.0f, unlit = true)
        st.push(); st.translate(0f, 2.52f, -0.10f); st.scale(0.85f, 0.85f, 0.85f); r.drawMesh(a.torus); st.pop()

        // 4 Cambered Angelic Fire Wings
        r.setMaterial(baseColorHex = 0xff5722, emissiveHex = 0xff6d00, emissiveIntensity = 2.6f, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push()
          st.translate(s * 0.24f, 1.92f, -0.18f)
          st.rotateZ(s * (0.42f + sin(t * 3.5f) * 0.12f))
          st.scale(s * 1.95f, 1.35f, 1.2f)
          r.drawMesh(a.wingBlade)
          st.pop()

          st.push()
          st.translate(s * 0.20f, 1.54f, -0.20f)
          st.rotateZ(s * (-0.18f + sin(t * 3.5f + 0.5f) * 0.10f))
          st.scale(s * 1.55f, 1.10f, 1.0f)
          r.drawMesh(a.wingBlade)
          st.pop()
        }

        // Crossguard Flaming Sword with poised flourish
        st.push()
        st.translate(0.50f, 1.48f + sin(t * 2.2f - 0.4f) * 0.06f, 0.42f)
        st.rotateX(0.42f + sin(t * 2.8f) * 0.10f)
        r.setMaterial(baseColorHex = 0xffea00, emissiveHex = 0xffab00, emissiveIntensity = 3.2f, unlit = true)
        st.push(); st.translate(0f, 0.55f, 0f); st.scale(0.08f, 1.85f, 0.14f); r.drawMesh(a.roundedBox); st.pop()
        st.push(); st.translate(0f, -0.35f, 0f); st.scale(0.46f, 0.08f, 0.10f); r.drawMesh(a.roundedBox); st.pop()
        st.pop()
        st.pop()
      }
    }

    st.pop()
  }

  private fun drawSculptedHuman(
    r: StationWorldRenderer,
    a: AbsurdChaosGpuAssets,
    suitPair: MaterialTexPair,
    coatHex: Int,
    pantsHex: Int,
    t: Float,
  ) {
    val st = r.stack
    val stride = sin(t * 7f) * 0.35f
    val torsoTwist = sin(t * 7f) * 0.08f
    // Sculpted torso + vest + belt
    r.setMaterial(diffuse = suitPair.diffuse, normal = suitPair.normal, baseColorHex = coatHex, roughness = 0.56f, metallic = 0.12f)
    st.push(); st.translate(0f, 1.24f, 0f); st.rotateY(torsoTwist); r.drawMesh(a.torso); st.pop()
    st.push(); st.translate(0f, 1.31f, 0.01f); st.rotateY(torsoTwist); r.drawMesh(a.vest); st.pop()
    r.setMaterial(baseColorHex = 0x101418, roughness = 0.4f)
    st.push(); st.translate(0f, 0.98f, 0f); st.scale(0.38f, 0.06f, 0.25f); r.drawMesh(a.roundedBox); st.pop()

    // Neck + sculpted cranium + eyes + hair with secondary head counter-turn
    val headTurn = -torsoTwist * 0.5f + sin(t * 2.3f) * 0.06f
    r.setMaterial(diffuse = a.skinPair.diffuse, normal = a.skinPair.normal, roughness = 0.45f)
    st.push(); st.translate(0f, 1.65f, 0f); st.scale(0.056f, 0.14f, 0.056f); r.drawMesh(a.limb); st.pop()
    st.push()
    st.translate(0f, 1.79f, 0f)
    st.rotateY(headTurn)
    r.drawMesh(a.cranium)
    r.setMaterial(baseColorHex = 0x1a1e24, roughness = 0.72f)
    st.push(); st.translate(0f, 0.05f, -0.015f); st.scale(0.132f, 0.115f, 0.14f); r.drawMesh(a.sphere); st.pop()
    r.setMaterial(baseColorHex = 0xf5f5f5, unlit = true)
    for (s in -1..1 step 2) {
      st.push(); st.translate(s * 0.042f, 0.03f, 0.115f); st.scale(0.018f, 0.018f, 0.015f); r.drawMesh(a.sphere); st.pop()
    }
    st.pop()

    // Articulated legs + boots with knee bend lag
    for (s in -1..1 step 2) {
      st.push()
      st.translate(s * 0.105f, 0.86f, 0f)
      st.rotateX(stride * s)
      r.setMaterial(baseColorHex = pantsHex, roughness = 0.66f)
      st.push(); st.translate(0f, -0.22f, 0f); st.scale(0.078f, 0.44f, 0.080f); r.drawMesh(a.limb); st.pop()
      st.push()
      st.translate(0f, -0.44f, 0f)
      st.rotateX(kotlin.math.max(0f, -stride * s * 0.85f))
      st.push(); st.translate(0f, -0.18f, 0f); st.scale(0.062f, 0.42f, 0.064f); r.drawMesh(a.limb); st.pop()
      r.setMaterial(baseColorHex = 0x101418, roughness = 0.36f)
      st.push(); st.translate(0f, -0.39f, 0.03f); st.scale(0.108f, 0.08f, 0.19f); r.drawMesh(a.roundedBox); st.pop()
      st.pop()
      st.pop()

      // Articulated arms + forearm swing lag + hands
      st.push()
      st.translate(s * 0.25f, 1.50f, 0f)
      st.rotateX(-stride * s * 0.85f)
      r.setMaterial(diffuse = suitPair.diffuse, normal = suitPair.normal, baseColorHex = coatHex, roughness = 0.58f)
      st.push(); st.translate(0f, -0.14f, 0f); st.scale(0.052f, 0.28f, 0.052f); r.drawMesh(a.limb); st.pop()
      st.push()
      st.translate(0f, -0.28f, 0f)
      st.rotateX(-0.22f - kotlin.math.max(0f, stride * s * 0.35f))
      st.push(); st.translate(0f, -0.12f, 0f); st.scale(0.044f, 0.26f, 0.044f); r.drawMesh(a.limb); st.pop()
      r.setMaterial(diffuse = a.skinPair.diffuse, normal = a.skinPair.normal, roughness = 0.46f)
      st.push(); st.translate(0f, -0.27f, 0f); st.scale(0.052f, 0.065f, 0.042f); r.drawMesh(a.roundedBox); st.pop()
      st.pop()
      st.pop()
    }
  }
}
