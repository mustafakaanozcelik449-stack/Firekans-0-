package com.example.gles.entities

import com.example.gles.core.CharacterTextures
import com.example.gles.core.GlMath
import com.example.gles.core.GpuMesh
import com.example.gles.core.MaterialTexPair
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.core.SculptedMeshes
import com.example.gles.core.TextureRegistry
import com.example.gles.world.StationWorldRenderer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class MonsterGpuAssets(
  meshes: MeshRegistry,
  textures: TextureRegistry,
  lowMemoryMode: Boolean = false,
) {
  private val texSize = if (lowMemoryMode) 256 else 512
  private val aniso = if (lowMemoryMode) 2 else 4

  val redSinew: MaterialTexPair = CharacterTextures.createMonsterSkinPair(textures, 0xff1e1e, size = texSize, anisotropy = aniso)
  val cyanSinew: MaterialTexPair = CharacterTextures.createMonsterSkinPair(textures, 0x00e5ff, fleshBaseRgb = 0x101822, size = texSize, anisotropy = aniso)
  val acidChitin: MaterialTexPair = CharacterTextures.createChitinPair(textures, 0x162b1c, 0x76ff03, size = texSize, anisotropy = aniso)
  val orangeSinew: MaterialTexPair = CharacterTextures.createMonsterSkinPair(textures, 0xff6d00, size = texSize, anisotropy = aniso)
  val armorPair: MaterialTexPair = CharacterTextures.createRustedArmorPair(textures, size = texSize, anisotropy = aniso)

  // High-detail sculpted meshes
  val unitCyl: GpuMesh = meshes.track(MeshBuilders.createCylinder(1f, 1f, 1f, 18))
  val unitSphere: GpuMesh = meshes.track(MeshBuilders.createSphere(1f, 16, 22))
  val unitCone: GpuMesh = meshes.track(MeshBuilders.createCone(1f, 1f, 14))
  val roundedBox: GpuMesh = meshes.track(SculptedMeshes.createRoundedBox(1f, 1f, 1f, power = 0.24f, rings = 12, sectors = 20))
  val gauntTorso: GpuMesh = meshes.track(
    SculptedMeshes.createLathe(
      profile = listOf(
        Triple(0.001f, -0.44f, 0f),
        Triple(0.16f, -0.38f, 0f),
        Triple(0.12f, -0.14f, -0.02f),
        Triple(0.22f, 0.14f, 0.04f),
        Triple(0.26f, 0.30f, 0.03f),
        Triple(0.14f, 0.42f, 0.02f),
        Triple(0.001f, 0.44f, 0.02f),
      ),
      sectors = 22, xScale = 1.18f, zScale = 0.72f,
    )
  )
  val armorCuirass: GpuMesh = meshes.track(SculptedMeshes.createRoundedBox(0.88f, 1.02f, 0.54f, power = 0.28f, rings = 14, sectors = 22))
  val limbSegment: GpuMesh = meshes.track(SculptedMeshes.createTaperedLimb(0.95f, 1.12f, 0.68f, sectors = 18))
  val craniumSkull: GpuMesh = meshes.track(SculptedMeshes.createHumanCranium())
  val curvedClaw: GpuMesh = meshes.track(SculptedMeshes.createCurvedClaw(0.38f, 0.036f, 0.78f, segs = 12, sectors = 12))
  val carapaceShell: GpuMesh = meshes.track(SculptedMeshes.createCarapaceShell(0.56f, 0.30f, 0.38f))
  val ribTorus: GpuMesh = meshes.track(MeshBuilders.createTorus(0.21f, 0.024f, 10, 20))
  val sonarRing: GpuMesh = meshes.track(MeshBuilders.createRing(0.32f, 0.44f, 28))
}

object MonsterModelRenderer {

  fun drawYanki(m: YankiMonster, renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (m.grabActive) m.grabX else m.x
    val py = if (m.grabActive) m.grabY else 0f
    val pz = if (m.grabActive) m.grabZ else m.z
    val pYaw = if (m.grabActive) m.grabYaw else m.yaw

    val shocked = m.shockTimer > 0f
    m.auraColorHex = when {
      shocked -> 0x00e5ff
      m.grabActive -> 0xff1818
      else -> 0xe53935
    }
    m.auraIntensity = when {
      shocked -> 3.2f * (0.5f + 0.5f * sin(t * 50f))
      m.grabActive -> 3.6f + sin(t * 24f) * 0.8f
      m.state == "CHASE" -> 2.6f
      else -> 1.15f
    }
    m.auraHeight = 2.0f

    val chaseMult = if (m.state == "CHASE") 2.6f else 1.0f
    val jawOpen = when {
      m.grabActive -> 0.65f - m.grabBiteProgress * 0.45f + abs(sin(t * 16f)) * 0.28f
      shocked -> 0.55f
      m.state == "CHASE" -> 0.38f + abs(sin(t * 14f)) * 0.36f
      else -> 0.10f + sin(t * 2.5f) * 0.06f
    }
    val headRoll = when {
      m.grabActive -> sin(t * 22f) * 0.22f
      shocked -> cos(t * 54f) * 0.55f
      else -> sin(t * 7.5f * chaseMult) * 0.26f
    }
    val armL = when {
      m.grabActive -> -1.55f + sin(t * 18f) * 0.28f
      shocked -> -0.7f + sin(t * 40f) * 0.45f
      m.state == "CHASE" -> -1.15f + sin(t * 11f) * 0.38f
      else -> sin(t * 4.8f) * 0.45f
    }
    val armR = when {
      m.grabActive -> -1.55f - sin(t * 18f) * 0.28f
      shocked -> -0.7f - sin(t * 40f) * 0.45f
      m.state == "CHASE" -> -1.15f - sin(t * 11f) * 0.38f
      else -> -sin(t * 4.8f) * 0.45f
    }

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    if (m.grabActive) st.rotateZ(sin(t * 28f) * 0.09f) else if (shocked) st.rotateZ(sin(t * 48f) * 0.16f)

    // Hunched sculpted muscular torso + pelvis + spine
    st.push()
    st.translate(0f, 1.0f, 0f)
    if (m.grabActive) st.rotateX(0.25f + m.grabBiteProgress * 0.28f)

    renderer.setMaterial(diffuse = assets.redSinew.diffuse, normal = assets.redSinew.normal, baseColorHex = 0x3b181f, emissiveHex = 0x5c0808, emissiveIntensity = 0.85f, metallic = 0.18f, roughness = 0.32f)
    st.push(); st.translate(0f, 0.02f, 0f); st.scale(0.18f, 0.24f, 0.15f); renderer.drawMesh(assets.unitSphere); st.pop()
    st.push(); st.translate(0f, 0.58f, 0.08f); st.rotateX(0.24f); st.scale(1.12f, 1.38f, 1.05f); renderer.drawMesh(assets.gauntTorso); st.pop()
    // Hunched shoulder traps
    for (s in intArrayOf(-1, 1)) {
      st.push(); st.translate(s * 0.23f, 0.94f, 0.12f); st.scale(0.14f, 0.12f, 0.14f); renderer.drawMesh(assets.unitSphere); st.pop()
    }

    // Curved dorsal vertebrae spikes & exposed ribcage
    renderer.setMaterial(baseColorHex = 0xc9beae, roughness = 0.46f)
    for (v in 0 until 7) {
      st.push()
      st.translate(0f, 0.25f + v * 0.14f, -0.10f + v * 0.028f)
      st.rotateX(-PI.toFloat() * 0.62f)
      st.scale(0.65f, 0.52f, 0.65f)
      renderer.drawMesh(assets.curvedClaw)
      st.pop()
    }
    for (r in 0 until 5) {
      st.push()
      st.translate(0f, 0.92f - r * 0.13f, 0.14f)
      st.rotateX(GlMath.HALF_PI)
      st.scale(1.06f - r * 0.08f, 0.92f - r * 0.07f, 1f)
      renderer.drawMesh(assets.ribTorus)
      st.pop()
    }

    // Pulsing exposed heart core
    val heartPulse = 0.105f * (1f + sin(t * (if (m.state == "CHASE") 14f else 5f)) * 0.18f)
    renderer.setMaterial(baseColorHex = 0xff1e2d, emissiveHex = 0xff1e2d, emissiveIntensity = 2.1f, unlit = true)
    st.push(); st.translate(0f, 0.72f, 0.14f); st.scale(heartPulse, heartPulse * 1.25f, heartPulse); renderer.drawMesh(assets.unitSphere); st.pop()
    st.pop() // end torso

    // Sculpted elongated cranium + cheekbone ridges + articulated maw
    st.push()
    st.translate(0f, 2.24f, 0.24f)
    st.rotateZ(headRoll)
    st.rotateX(if (m.grabActive) -0.14f + m.grabBiteProgress * 0.24f else cos(t * 4.5f) * 0.14f)

    renderer.setMaterial(diffuse = assets.redSinew.diffuse, normal = assets.redSinew.normal, baseColorHex = 0xd6cab8, roughness = 0.42f)
    st.push(); st.scale(1.45f, 1.72f, 1.65f); renderer.drawMesh(assets.craniumSkull); st.pop()
    // Brow ridge & cheekbones
    for (side in intArrayOf(-1, 1)) {
      st.push(); st.translate(side * 0.085f, 0.075f, 0.15f); st.scale(0.068f, 0.032f, 0.075f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(side * 0.095f, -0.02f, 0.13f); st.scale(0.055f, 0.042f, 0.07f); renderer.drawMesh(assets.unitSphere); st.pop()
    }

    renderer.setMaterial(baseColorHex = 0x5c0a12, emissiveHex = 0x3b0408, emissiveIntensity = 0.75f, roughness = 0.22f)
    st.push(); st.translate(0f, -0.065f, 0.12f); st.scale(0.22f, 0.13f, 0.20f); renderer.drawMesh(assets.roundedBox); st.pop()

    // Curved upper fangs
    renderer.setMaterial(baseColorHex = 0xe2d8c5, roughness = 0.34f)
    for (ti in 0 until 6) {
      val tt = (ti / 5f) * 2f - 1f
      st.push()
      st.translate(tt * 0.088f, -0.11f, 0.19f + (1f - abs(tt)) * 0.03f)
      st.rotateX(PI.toFloat() * 0.92f)
      st.scale(0.24f, 0.24f, 0.24f)
      renderer.drawMesh(assets.curvedClaw)
      st.pop()
    }

    // 3 blazing sunken eyes
    renderer.setMaterial(baseColorHex = 0xff2424, emissiveHex = 0xff2424, emissiveIntensity = 2.5f, unlit = true)
    val eyes = arrayOf(
      floatArrayOf(-0.078f, 0.045f, 0.19f, 0.038f),
      floatArrayOf(0.078f, 0.045f, 0.19f, 0.038f),
      floatArrayOf(0.01f, 0.125f, 0.195f, 0.024f),
    )
    for (e in eyes) {
      st.push(); st.translate(e[0], e[1], e[2]); st.scale(e[3], e[3], e[3]); renderer.drawMesh(assets.unitSphere); st.pop()
    }

    // Articulated sculpted lower jaw
    st.push()
    st.translate(0f, -0.12f, 0.04f)
    st.rotateX(jawOpen)
    renderer.setMaterial(baseColorHex = 0xc9beae, roughness = 0.46f)
    st.push(); st.translate(0f, -0.05f, 0.10f); st.scale(0.17f, 0.095f, 0.24f); renderer.drawMesh(assets.roundedBox); st.pop()
    renderer.setMaterial(baseColorHex = 0x700c18, roughness = 0.2f)
    st.push(); st.translate(0f, -0.015f, 0.14f); st.rotateX(PI.toFloat() * 0.42f); st.scale(0.022f, 0.22f, 0.016f); renderer.drawMesh(assets.limbSegment); st.pop()
    renderer.setMaterial(baseColorHex = 0xe2d8c5, roughness = 0.34f)
    for (ti in 0 until 5) {
      val tt = (ti / 4f) * 2f - 1f
      st.push()
      st.translate(tt * 0.075f, 0.0f, 0.18f + (1f - abs(tt)) * 0.024f)
      st.rotateX(0.15f)
      st.scale(0.24f, 0.25f, 0.24f)
      renderer.drawMesh(assets.curvedClaw)
      st.pop()
    }
    st.pop() // jaw
    st.pop() // head

    // Multi-jointed anatomical clawed arms
    for (side in intArrayOf(-1, 1)) {
      val rot = if (side < 0) armL else armR
      st.push()
      st.translate(side * 0.34f, 1.92f, 0.16f)
      st.rotateX(rot)
      if (m.grabActive) st.rotateZ(if (side < 0) 0.25f else -0.25f)
      renderer.setMaterial(diffuse = assets.redSinew.diffuse, normal = assets.redSinew.normal, baseColorHex = 0x3b181f, emissiveHex = 0x620a0a, emissiveIntensity = 0.85f, roughness = 0.30f)
      st.push(); st.scale(0.085f, 0.085f, 0.085f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(0f, -0.36f, 0f); st.scale(0.068f, 0.78f, 0.068f); renderer.drawMesh(assets.limbSegment); st.pop()
      st.push()
      st.translate(0f, -0.74f, 0f)
      st.rotateX(-0.38f)
      st.push(); st.scale(0.058f, 0.058f, 0.058f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(0f, -0.40f, 0f); st.scale(0.052f, 0.84f, 0.052f); renderer.drawMesh(assets.limbSegment); st.pop()
      renderer.setMaterial(baseColorHex = 0x5c0a12, roughness = 0.25f)
      st.push(); st.translate(0f, -0.82f, 0.02f); st.scale(0.105f, 0.125f, 0.065f); renderer.drawMesh(assets.roundedBox); st.pop()
      renderer.setMaterial(baseColorHex = 0x26080c, metallic = 0.75f, roughness = 0.22f)
      for (ci in -1..1) {
        st.push(); st.translate(ci * 0.036f, -0.86f, 0.04f); st.rotateX(PI.toFloat() * 0.84f); st.scale(0.62f, 0.88f, 0.62f); renderer.drawMesh(assets.curvedClaw); st.pop()
      }
      st.pop()
      st.pop()
    }

    // Sculpted digitigrade legs + clawed feet
    for (side in intArrayOf(-1, 1)) {
      val legSwing = sin(t * 5.6f * chaseMult) * 0.42f * side
      st.push()
      st.translate(side * 0.17f, 0.96f, 0f)
      st.rotateX(legSwing)
      renderer.setMaterial(diffuse = assets.redSinew.diffuse, normal = assets.redSinew.normal, baseColorHex = 0x3b181f, emissiveHex = 0x620a0a, emissiveIntensity = 0.78f, roughness = 0.32f)
      st.push(); st.translate(0f, -0.24f, 0.02f); st.rotateX(-0.18f); st.scale(0.088f, 0.52f, 0.092f); renderer.drawMesh(assets.limbSegment); st.pop()
      st.push(); st.translate(0f, -0.47f, 0.06f); st.scale(0.065f, 0.065f, 0.065f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(0f, -0.71f, -0.02f); st.rotateX(0.22f); st.scale(0.060f, 0.52f, 0.064f); renderer.drawMesh(assets.limbSegment); st.pop()
      st.push(); st.translate(0f, -0.94f, 0.05f); st.scale(0.11f, 0.06f, 0.20f); renderer.drawMesh(assets.roundedBox); st.pop()
      st.pop()
    }

    st.pop()
  }

  fun drawGolge(m: GolgeStalker, renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (m.grabActive) m.grabX else m.x
    val py = if (m.grabActive) m.grabY + 0.18f else 0f
    val pz = if (m.grabActive) m.grabZ else m.z
    val pYaw = if (m.grabActive) m.grabYaw else m.yaw
    val shocked = m.shockTimer > 0f

    m.auraColorHex = 0x00e5ff
    m.auraIntensity = if (shocked) 3.5f else if (m.grabActive) 3.5f else if (m.state == "CHASE") 2.4f else 1.2f
    m.auraHeight = 1.65f

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    if (m.grabActive) st.rotateZ(sin(t * 30f) * 0.1f) else if (shocked) st.rotateZ(sin(t * 52f) * 0.2f)

    // Sleek hunched biomech torso
    renderer.setMaterial(diffuse = assets.cyanSinew.diffuse, normal = assets.cyanSinew.normal, baseColorHex = 0x263847, emissiveHex = 0x005e70, emissiveIntensity = 1.05f, metallic = 0.25f, roughness = 0.26f)
    st.push(); st.translate(0f, 1.24f, 0f); st.rotateX(0.45f); st.scale(1.05f, 1.32f, 0.98f); renderer.drawMesh(assets.gauntTorso); st.pop()

    // Glowing cyan acoustic vocal sac
    val sac = 0.155f * (1f + sin(t * (if (m.state == "CHASE") 14f else 4.5f)) * 0.18f)
    renderer.setMaterial(baseColorHex = 0x00e5ff, emissiveHex = 0x00e5ff, emissiveIntensity = 2.0f, unlit = true)
    st.push(); st.translate(0f, 1.48f, 0.26f); st.scale(sac, sac * 1.15f, sac); renderer.drawMesh(assets.unitSphere); st.pop()

    // Eyeless split vertical maw head + acoustic crest tendrils
    st.push()
    st.translate(0f, 1.82f, 0.38f)
    st.rotateY(if (shocked) cos(t * 44f) * 0.7f else sin(t * 5.0f) * 0.35f)
    renderer.setMaterial(diffuse = assets.cyanSinew.diffuse, normal = assets.cyanSinew.normal, baseColorHex = 0xa2b8c6, roughness = 0.42f)
    st.push(); st.translate(0f, 0f, -0.05f); st.rotateX(0.28f); st.scale(1.42f, 1.35f, 1.75f); renderer.drawMesh(assets.craniumSkull); st.pop()

    val split = when {
      m.grabActive -> 0.42f - m.grabBiteProgress * 0.25f + abs(sin(t * 18f)) * 0.28f
      m.state == "CHASE" -> 0.22f + abs(sin(t * 14f)) * 0.26f
      else -> 0.06f
    }
    for (side in intArrayOf(-1, 1)) {
      st.push()
      st.translate(side * 0.07f, -0.02f, 0.14f)
      st.rotateY(side * split)
      renderer.setMaterial(baseColorHex = 0x9ab0bd, roughness = 0.42f)
      st.push(); st.scale(0.105f, 0.25f, 0.155f); renderer.drawMesh(assets.roundedBox); st.pop()
      renderer.setMaterial(baseColorHex = 0xdbe6ec, roughness = 0.3f)
      for (ft in -2..2) {
        st.push()
        st.translate(-side * 0.05f, ft * 0.048f, 0.05f)
        st.rotateZ(side * GlMath.HALF_PI)
        st.scale(0.24f, 0.24f, 0.24f)
        renderer.drawMesh(assets.curvedClaw)
        st.pop()
      }
      st.pop()
    }
    renderer.setMaterial(baseColorHex = 0x00f0ff, emissiveHex = 0x00f0ff, emissiveIntensity = 1.65f, unlit = true)
    for (i in -3..3) {
      st.push()
      st.translate(i * 0.048f, 0.16f, -0.08f)
      st.rotateZ(-i * 0.22f)
      st.rotateX(-0.42f)
      st.scale(0.016f, 0.44f, 0.016f)
      renderer.drawMesh(assets.limbSegment)
      st.pop()
    }
    st.pop() // head

    // Scythe-clawed gaunt arms
    val spd = if (m.state == "CHASE") 12f else 5.5f
    for (side in intArrayOf(-1, 1)) {
      val rot = if (m.grabActive) -1.45f + sin(t * 20f) * 0.35f * (-side)
      else if (m.state == "CHASE") -0.9f + sin(t * spd) * 0.45f * (-side)
      else sin(t * spd) * 0.3f * (-side)
      st.push()
      st.translate(side * 0.30f, 1.56f, 0.16f)
      st.rotateX(rot)
      renderer.setMaterial(diffuse = assets.cyanSinew.diffuse, normal = assets.cyanSinew.normal, baseColorHex = 0x263847, emissiveHex = 0x005e70, emissiveIntensity = 0.95f)
      st.push(); st.scale(0.065f, 0.065f, 0.065f); renderer.drawMesh(assets.unitSphere); st.pop()
      st.push(); st.translate(0f, -0.34f, 0f); st.scale(0.052f, 0.74f, 0.052f); renderer.drawMesh(assets.limbSegment); st.pop()
      renderer.setMaterial(baseColorHex = 0xa2b8c6, metallic = 0.55f, roughness = 0.32f)
      st.push(); st.translate(0f, -0.70f, 0.02f); st.rotateX(PI.toFloat() * 0.72f); st.scale(1.1f, 1.65f, 1.1f); renderer.drawMesh(assets.curvedClaw); st.pop()
      st.pop()
    }

    // Digitigrade legs
    renderer.setMaterial(diffuse = assets.cyanSinew.diffuse, normal = assets.cyanSinew.normal, baseColorHex = 0x263847, emissiveHex = 0x005e70, emissiveIntensity = 0.9f)
    for (side in intArrayOf(-1, 1)) {
      st.push()
      st.translate(side * 0.14f, 0.92f, -0.06f)
      st.rotateX(sin(t * spd) * 0.38f * (-side))
      st.push(); st.translate(0f, -0.24f, 0f); st.scale(0.068f, 0.50f, 0.068f); renderer.drawMesh(assets.limbSegment); st.pop()
      st.push(); st.translate(0f, -0.68f, -0.02f); st.scale(0.052f, 0.50f, 0.052f); renderer.drawMesh(assets.limbSegment); st.pop()
      st.pop()
    }

    st.pop()
  }

  fun drawSurungen(m: SurungenMonster, renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (m.grabActive) m.grabX else m.x
    val py = if (m.grabActive) m.grabY + 0.72f else 0f
    val pz = if (m.grabActive) m.grabZ else m.z
    val pYaw = if (m.grabActive) m.grabYaw else m.yaw
    val shocked = m.shockTimer > 0f

    m.auraColorHex = if (shocked) 0x00e5ff else 0x76ff03
    m.auraIntensity = if (shocked) 3.2f else if (m.grabActive) 3.2f else if (m.state == "CHASE") 2.4f else 1.1f
    m.auraHeight = 0.72f
    m.auraRange = 6.4f

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    if (m.grabActive) st.rotateX(-0.35f + m.grabBiteProgress * 0.25f) else if (shocked) st.rotateZ(sin(t * 58f) * 0.25f)

    // Segmented arachnid carapace thorax + abdomen
    st.push()
    st.translate(0f, 0.48f, 0f)
    if (m.grabActive) st.rotateX(-0.25f)
    renderer.setMaterial(diffuse = assets.acidChitin.diffuse, normal = assets.acidChitin.normal, baseColorHex = 0x223828, emissiveHex = 0x164a0c, emissiveIntensity = 1.0f, metallic = 0.48f, roughness = 0.24f)
    for (seg in -1..1) {
      val sScale = 1.0f - abs(seg) * 0.14f
      st.push(); st.translate(0f, 0.03f, seg * 0.22f); st.scale(0.95f * sScale, 0.92f * sScale, 0.85f); renderer.drawMesh(assets.carapaceShell); st.pop()
    }
    st.push(); st.translate(0f, 0.04f, -0.54f); st.scale(0.28f, 0.22f, 0.42f); renderer.drawMesh(assets.unitSphere); st.pop()

    // 3 glowing acid venom sacs
    val sacScale = 1f + sin(t * 7f) * 0.14f
    renderer.setMaterial(baseColorHex = 0x76ff03, emissiveHex = 0x76ff03, emissiveIntensity = 2.0f, unlit = true)
    for (s in 0 until 3) {
      val rad = (0.105f - s * 0.014f) * sacScale
      st.push(); st.translate(0f, 0.20f, 0.08f - s * 0.28f); st.scale(rad, rad, rad); renderer.drawMesh(assets.unitSphere); st.pop()
    }

    // Segmented scorpion tail with curved stinger
    renderer.setMaterial(diffuse = assets.acidChitin.diffuse, normal = assets.acidChitin.normal, baseColorHex = 0x223828, emissiveHex = 0x164a0c, emissiveIntensity = 0.9f)
    st.push()
    st.translate(0f, 0.08f, -0.82f)
    st.rotateY(sin(t * (if (m.state == "CHASE") 12f else 4f)) * 0.35f)
    st.push(); st.translate(0f, 0.08f, -0.14f); st.rotateX(-PI.toFloat() * 0.56f); st.scale(1.1f, 1.45f, 1.1f); renderer.drawMesh(assets.curvedClaw); st.pop()
    st.pop()

    // Sculpted head carapace + 6 glowing eyes + curved mandibles
    st.push()
    st.translate(0f, 0.06f, 0.52f)
    st.rotateZ(sin(t * 10f) * 0.18f)
    st.push(); st.scale(0.76f, 0.80f, 0.92f); renderer.drawMesh(assets.carapaceShell); st.pop()

    renderer.setMaterial(baseColorHex = 0x9cff2e, emissiveHex = 0x9cff2e, emissiveIntensity = 2.2f, unlit = true)
    val eyes = arrayOf(-0.11f to 0.05f, 0.11f to 0.05f, -0.055f to 0.07f, 0.055f to 0.07f, -0.085f to -0.01f, 0.085f to -0.01f)
    for ((ex, ey) in eyes) {
      st.push(); st.translate(ex, ey, 0.17f); st.scale(0.025f, 0.025f, 0.025f); renderer.drawMesh(assets.unitSphere); st.pop()
    }

    val snap = if (m.grabActive) abs(sin(t * 22f)) * 0.46f else if (m.state == "CHASE") abs(sin(t * 16f)) * 0.35f else 0.08f
    renderer.setMaterial(baseColorHex = 0xd6decb, roughness = 0.34f)
    st.push(); st.translate(-0.11f, -0.04f, 0.18f); st.rotateX(PI.toFloat() * 0.5f); st.rotateZ(-0.22f - snap); st.scale(0.75f, 0.85f, 0.75f); renderer.drawMesh(assets.curvedClaw); st.pop()
    st.push(); st.translate(0.11f, -0.04f, 0.18f); st.rotateX(PI.toFloat() * 0.5f); st.rotateZ(0.22f + snap); st.scale(0.75f, 0.85f, 0.75f); renderer.drawMesh(assets.curvedClaw); st.pop()
    st.pop() // head
    st.pop() // body

    // 6 multi-jointed spider legs
    val legCoords = arrayOf(
      -0.24f to 0.34f, 0.24f to 0.34f,
      -0.26f to 0.0f, 0.26f to 0.0f,
      -0.24f to -0.34f, 0.24f to -0.34f,
    )
    val legSpd = if (m.state == "CHASE") 19f else 9.5f
    legCoords.forEachIndexed { idx, (lx, lz) ->
      val side = if (lx > 0f) 1f else -1f
      val swing = if (m.grabActive) sin(t * 28f + idx) * 0.55f else sin(t * legSpd + idx * 1.05f) * 0.42f
      st.push()
      st.translate(lx, 0.48f, lz)
      st.rotateX(swing)
      renderer.setMaterial(diffuse = assets.acidChitin.diffuse, normal = assets.acidChitin.normal, baseColorHex = 0x223828, emissiveHex = 0x164a0c, emissiveIntensity = 0.85f)
      st.push(); st.translate(side * 0.18f, 0.08f, 0f); st.rotateZ(side * -1.1f); st.scale(0.036f, 0.44f, 0.036f); renderer.drawMesh(assets.limbSegment); st.pop()
      renderer.setMaterial(baseColorHex = 0xd6decb, roughness = 0.36f)
      st.push(); st.translate(side * 0.34f, -0.22f, 0f); st.rotateZ(side * 0.22f); st.scale(0.022f, 0.54f, 0.022f); renderer.drawMesh(assets.limbSegment); st.pop()
      st.pop()
    }

    st.pop()
  }

  fun drawNobetci(m: NobetciMonster, renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (m.grabActive) m.grabX else m.x
    val py = if (m.grabActive) m.grabY - 0.1f else 0f
    val pz = if (m.grabActive) m.grabZ else m.z
    val pYaw = if (m.grabActive) m.grabYaw else m.yaw
    val shocked = m.shockTimer > 0f

    m.auraColorHex = when {
      shocked -> 0x00e5ff
      m.grabActive -> 0xff5500
      else -> 0xffab00
    }
    m.auraIntensity = if (shocked) 3.4f else if (m.grabActive) 3.5f else if (m.state == "CHASE") 2.6f else 1.3f
    m.auraHeight = 2.2f
    m.auraRange = 8.2f

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    if (m.grabActive) st.rotateZ(sin(t * 16f) * 0.07f) else if (shocked) st.rotateZ(sin(t * 42f) * 0.14f)

    // Beveled exo-armor chestplate + backpack + sculpted pauldrons
    renderer.setMaterial(diffuse = assets.armorPair.diffuse, normal = assets.armorPair.normal, baseColorHex = 0x455460, metallic = 0.82f, roughness = 0.30f)
    st.push(); st.translate(0f, 1.48f, 0f); renderer.drawMesh(assets.armorCuirass); st.pop()
    st.push(); st.translate(0f, 1.56f, -0.36f); st.scale(0.56f, 0.66f, 0.28f); renderer.drawMesh(assets.roundedBox); st.pop()
    st.push(); st.translate(-0.54f, 1.90f, 0f); st.scale(0.28f, 0.24f, 0.28f); renderer.drawMesh(assets.unitSphere); st.pop()
    st.push(); st.translate(0.54f, 1.90f, 0f); st.scale(0.28f, 0.24f, 0.28f); renderer.drawMesh(assets.unitSphere); st.pop()
    for (sx in floatArrayOf(-0.6f, 0.6f)) {
      st.push()
      st.translate(sx, 2.08f, 0f)
      st.rotateZ(if (sx > 0f) -0.45f else 0.45f)
      st.scale(0.85f, 0.95f, 0.85f)
      renderer.drawMesh(assets.curvedClaw)
      st.pop()
    }

    // Power core amber glow
    renderer.setMaterial(baseColorHex = 0xffab00, emissiveHex = 0xffab00, emissiveIntensity = 2.3f, unlit = true)
    st.push(); st.translate(0f, 1.56f, -0.49f); st.scale(0.09f, 0.48f, 0.09f); renderer.drawMesh(assets.unitCyl); st.pop()

    // Mutated flesh burst ribs
    renderer.setMaterial(diffuse = assets.orangeSinew.diffuse, normal = assets.orangeSinew.normal, baseColorHex = 0x622222, emissiveHex = 0x702200, emissiveIntensity = 0.9f)
    for (r in 0 until 3) {
      st.push(); st.translate(0.22f, 1.62f - r * 0.14f, 0.25f); st.rotateY(0.4f); st.scale(0.75f, 0.75f, 0.75f); renderer.drawMesh(assets.ribTorus); st.pop()
    }

    // Head: Shattered riot helmet + cyclops eye + iron-toothed jaw
    st.push()
    st.translate(0f, 2.24f, 0.08f)
    renderer.setMaterial(diffuse = assets.armorPair.diffuse, normal = assets.armorPair.normal, baseColorHex = 0x455460, metallic = 0.82f, roughness = 0.30f)
    st.push(); st.translate(0f, 0.05f, 0f); st.scale(0.26f, 0.34f, 0.26f); renderer.drawMesh(assets.unitSphere); st.pop()
    renderer.setMaterial(diffuse = assets.orangeSinew.diffuse, normal = assets.orangeSinew.normal, baseColorHex = 0x622222, emissiveHex = 0x702200, emissiveIntensity = 0.85f)
    st.push(); st.translate(0.02f, -0.02f, 0.08f); st.scale(0.20f, 0.20f, 0.20f); renderer.drawMesh(assets.unitSphere); st.pop()
    renderer.setMaterial(baseColorHex = 0xffab00, emissiveHex = 0xffab00, emissiveIntensity = 2.4f, unlit = true)
    st.push(); st.translate(-0.04f, 0.04f, 0.23f); st.scale(0.068f, 0.068f, 0.068f); renderer.drawMesh(assets.unitSphere); st.pop()
    st.push(); st.translate(0.09f, 0.08f, 0.21f); st.rotateZ(-0.22f); st.scale(0.22f, 0.055f, 0.10f); renderer.drawMesh(assets.roundedBox); st.pop()

    val jawOpen = if (m.grabActive) 0.45f - m.grabBiteProgress * 0.35f + abs(sin(t * 12f)) * 0.25f
    else if (m.state == "CHASE") 0.28f + abs(sin(t * 9f)) * 0.24f else 0.05f
    st.push()
    st.translate(0f, -0.14f, 0.08f)
    st.rotateX(jawOpen)
    renderer.setMaterial(baseColorHex = 0x2a343d, metallic = 0.82f)
    st.push(); st.translate(0f, -0.04f, 0.08f); st.scale(0.24f, 0.10f, 0.22f); renderer.drawMesh(assets.roundedBox); st.pop()
    renderer.setMaterial(baseColorHex = 0xb8ad9c, roughness = 0.44f)
    for (ti in 0 until 4) {
      val tt = (ti / 3f) * 2f - 1f
      st.push(); st.translate(tt * 0.09f, 0.01f, 0.17f); st.scale(0.25f, 0.25f, 0.25f); renderer.drawMesh(assets.curvedClaw); st.pop()
    }
    st.pop() // jaw
    st.pop() // head

    val spd = if (m.state == "CHASE") 7.5f else 4.2f
    // Right arm + Spiked War-Mace
    val rRot = if (m.grabActive) -1.1f - m.grabBiteProgress * 0.65f else if (m.state == "CHASE") -0.55f + sin(t * spd) * 0.38f else sin(t * spd) * 0.15f
    st.push()
    st.translate(0.56f, 1.82f, 0.04f)
    st.rotateX(rRot)
    renderer.setMaterial(diffuse = assets.orangeSinew.diffuse, normal = assets.orangeSinew.normal, baseColorHex = 0x622222, emissiveHex = 0x702200, emissiveIntensity = 0.85f)
    st.push(); st.translate(0f, -0.45f, 0f); st.scale(0.11f, 0.96f, 0.11f); renderer.drawMesh(assets.limbSegment); st.pop()
    renderer.setMaterial(diffuse = assets.armorPair.diffuse, normal = assets.armorPair.normal, baseColorHex = 0x455460, metallic = 0.86f)
    st.push(); st.translate(0f, -0.88f, 0.44f); st.rotateX(PI.toFloat() / 2.3f); st.scale(0.052f, 1.45f, 0.052f); renderer.drawMesh(assets.unitCyl); st.pop()
    st.push(); st.translate(0f, -1.04f, 0.95f); st.scale(0.22f, 0.22f, 0.34f); renderer.drawMesh(assets.roundedBox); st.pop()
    st.pop()

    // Left hydraulic claw arm
    val lRot = if (m.grabActive) -1.5f + sin(t * 15f) * 0.25f else if (m.state == "CHASE") -0.95f - sin(t * spd) * 0.32f else -sin(t * spd) * 0.25f
    st.push()
    st.translate(-0.56f, 1.82f, 0.04f)
    st.rotateX(lRot)
    renderer.setMaterial(diffuse = assets.armorPair.diffuse, normal = assets.armorPair.normal, baseColorHex = 0x455460, metallic = 0.85f)
    st.push(); st.translate(0f, -0.44f, 0f); st.scale(0.105f, 0.94f, 0.105f); renderer.drawMesh(assets.limbSegment); st.pop()
    renderer.setMaterial(baseColorHex = 0xb8ad9c)
    for (c in -1..1) {
      st.push(); st.translate(c * 0.05f, -0.86f, 0.04f); st.rotateX(PI.toFloat() * 0.84f); st.scale(0.68f, 0.78f, 0.68f); renderer.drawMesh(assets.curvedClaw); st.pop()
    }
    st.pop()

    // Heavy armored legs + boots
    renderer.setMaterial(diffuse = assets.armorPair.diffuse, normal = assets.armorPair.normal, baseColorHex = 0x455460, metallic = 0.82f)
    for (side in intArrayOf(-1, 1)) {
      st.push()
      st.translate(side * 0.23f, 0.96f, 0f)
      st.rotateX(sin(t * spd) * 0.35f * (-side))
      st.push(); st.translate(0f, -0.46f, 0f); st.scale(0.145f, 0.96f, 0.145f); renderer.drawMesh(assets.limbSegment); st.pop()
      st.push(); st.translate(0f, -0.92f, 0.06f); st.scale(0.24f, 0.13f, 0.36f); renderer.drawMesh(assets.roundedBox); st.pop()
      st.pop()
    }

    st.pop()
  }
}
