package com.example.gles.entities

import com.example.gles.core.GpuMesh
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.world.StationWorldRenderer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class AbsurdChaosGpuAssets(meshes: MeshRegistry) {
  val box: GpuMesh = meshes.track(MeshBuilders.createBox(1f, 1f, 1f))
  val cyl: GpuMesh = meshes.track(MeshBuilders.createCylinder(1f, 1f, 1f, 10))
  val sphere: GpuMesh = meshes.track(MeshBuilders.createSphere(1f, 10, 12))
  val cone: GpuMesh = meshes.track(MeshBuilders.createCone(1f, 1f, 8))
  val torus: GpuMesh = meshes.track(MeshBuilders.createTorus(0.4f, 0.08f, 8, 16))
}

class AbsurdChaosRenderer {
  private var assets: AbsurdChaosGpuAssets? = null

  fun initGl(meshes: MeshRegistry) {
    assets = AbsurdChaosGpuAssets(meshes)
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
        r.setMaterial(baseColorHex = 0x5d4037, roughness = 0.6f)
        st.push(); st.translate(0f, 0.62f, 0f); st.scale(0.95f, 1.24f, 0.56f); r.drawMesh(a.box); st.pop()
        r.setMaterial(baseColorHex = 0x1565c0, emissiveHex = 0x0d47a1, emissiveIntensity = 0.8f)
        st.push(); st.translate(0f, 0.78f, 0.30f); st.scale(0.68f, 0.50f, 0.04f); r.drawMesh(a.box); st.pop()
        r.setMaterial(baseColorHex = 0xffd54f, emissiveHex = 0xffb300, emissiveIntensity = 1.4f)
        st.push(); st.translate(0f, 1.38f, 0.12f); st.scale(0.03f, 0.28f, 0.03f); r.drawMesh(a.cyl); st.pop()
        st.push(); st.translate(0f, 1.54f, 0.16f); st.scale(0.06f, 0.06f, 0.06f); r.drawMesh(a.sphere); st.pop()
      }
      ChaosPropKind.KALEMLIK -> {
        val bob = 0.58f + sin(t * 2.8f + prop.x) * 0.06f
        st.translate(0f, bob, 0f)
        st.rotateY(t * 1.4f)
        r.setMaterial(baseColorHex = 0x00bcd4, emissiveHex = 0x00838f, emissiveIntensity = 1.1f)
        st.push(); st.scale(0.18f, 0.34f, 0.18f); r.drawMesh(a.cyl); st.pop()
        val colors = intArrayOf(0xff1744, 0xffea00, 0x00e676, 0xd500f9)
        for (i in 0 until 4) {
          r.setMaterial(baseColorHex = colors[i], emissiveHex = colors[i], emissiveIntensity = 1.4f, unlit = true)
          st.push()
          st.translate((i - 1.5f) * 0.05f, 0.24f, (i % 2 - 0.5f) * 0.05f)
          st.rotateZ((i - 1.5f) * 0.16f)
          st.scale(0.024f, 0.28f, 0.024f)
          r.drawMesh(a.cyl)
          st.pop()
        }
      }
      ChaosPropKind.UZUN_PARLAMENT -> {
        // Absurd 1.8m tall blue-white-gold meme monolith
        r.setMaterial(baseColorHex = 0x0d2b6b, roughness = 0.35f)
        st.push(); st.translate(0f, 0.90f, 0f); st.scale(0.46f, 1.80f, 0.24f); r.drawMesh(a.box); st.pop()
        r.setMaterial(baseColorHex = 0xf5f5f5, emissiveHex = 0xbbdefb, emissiveIntensity = 0.7f)
        st.push(); st.translate(0f, 1.45f, 0f); st.scale(0.48f, 0.32f, 0.26f); r.drawMesh(a.box); st.pop()
        r.setMaterial(baseColorHex = 0xffca28, emissiveHex = 0xffb300, emissiveIntensity = 1.5f)
        st.push(); st.translate(0f, 1.24f, 0f); st.scale(0.49f, 0.07f, 0.27f); r.drawMesh(a.box); st.pop()
      }
      ChaosPropKind.LGS_MAT_KITABI -> {
        val bob = 0.78f + sin(t * 2.5f + prop.z) * 0.09f
        st.translate(0f, bob, 0f)
        st.rotateY(t * 1.1f)
        st.rotateX(0.32f)
        r.setMaterial(baseColorHex = 0xd50000, emissiveHex = 0xb71c1c, emissiveIntensity = 1.1f)
        st.push(); st.scale(0.54f, 0.70f, 0.12f); r.drawMesh(a.box); st.pop()
        r.setMaterial(baseColorHex = 0xffffff, emissiveHex = 0xffffff, emissiveIntensity = 0.9f, unlit = true)
        st.push(); st.translate(0f, 0.12f, 0.068f); st.scale(0.36f, 0.18f, 0.02f); r.drawMesh(a.box); st.pop()
        r.setMaterial(baseColorHex = 0x2979ff, emissiveHex = 0x2979ff, emissiveIntensity = 1.3f, unlit = true)
        st.push(); st.translate(0f, -0.14f, 0.068f); st.scale(0.36f, 0.10f, 0.02f); r.drawMesh(a.box); st.pop()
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

    st.push()
    st.translate(actor.x, bounce, actor.z)
    st.rotateY(actor.yaw)
    if (stunned) st.rotateZ(sin(t * 36f) * 0.18f)

    when (actor.kind) {
      ChaosActorKind.TUNG_SAHUR -> {
        // Iconic wooden log body + stick legs + baseball bat!
        r.setMaterial(baseColorHex = 0x8d5524, roughness = 0.72f)
        st.push(); st.translate(0f, 1.05f, 0f); st.scale(0.28f, 1.32f, 0.28f); r.drawMesh(a.cyl); st.pop()
        // Cartoon eyes & grin
        r.setMaterial(baseColorHex = 0xffffff, emissiveHex = 0xffffff, emissiveIntensity = 1.1f, unlit = true)
        st.push(); st.translate(-0.10f, 1.35f, 0.24f); st.scale(0.07f, 0.07f, 0.04f); r.drawMesh(a.sphere); st.pop()
        st.push(); st.translate(0.10f, 1.35f, 0.24f); st.scale(0.07f, 0.07f, 0.04f); r.drawMesh(a.sphere); st.pop()
        r.setMaterial(baseColorHex = 0x111111, unlit = true)
        st.push(); st.translate(-0.10f, 1.35f, 0.275f); st.scale(0.03f, 0.03f, 0.02f); r.drawMesh(a.sphere); st.pop()
        st.push(); st.translate(0.10f, 1.35f, 0.275f); st.scale(0.03f, 0.03f, 0.02f); r.drawMesh(a.sphere); st.pop()
        st.push(); st.translate(0f, 1.15f, 0.26f); st.scale(0.18f, 0.06f, 0.03f); r.drawMesh(a.box); st.pop()
        // Legs & arms
        r.setMaterial(baseColorHex = 0x6d3f18)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.14f, 0.24f, 0f); st.rotateX(sin(t * 9f) * 0.35f * s); st.scale(0.05f, 0.48f, 0.05f); r.drawMesh(a.cyl); st.pop()
        }
        // Wooden Bat held forward
        st.push()
        st.translate(0.32f, 1.02f, 0.16f)
        st.rotateX(-0.75f + sin(t * 10f) * 0.28f)
        r.setMaterial(baseColorHex = 0xd7a86e, roughness = 0.5f)
        st.push(); st.translate(0f, 0.42f, 0f); st.scale(0.055f, 0.92f, 0.055f); r.drawMesh(a.cyl); st.pop()
        st.pop()
      }

      ChaosActorKind.LIRILI_LARILA -> {
        // Cactus-Elephant in colorful sandals!
        r.setMaterial(baseColorHex = 0x2e7d32, roughness = 0.65f)
        st.push(); st.translate(0f, 1.02f, 0f); st.scale(0.42f, 0.96f, 0.42f); r.drawMesh(a.cyl); st.pop()
        st.push(); st.translate(0f, 1.56f, 0.06f); st.scale(0.32f, 0.30f, 0.34f); r.drawMesh(a.sphere); st.pop()
        // Elephant Trunk & Ears
        st.push(); st.translate(0f, 1.48f, 0.42f); st.rotateX(0.95f + sin(t * 4f) * 0.18f); st.scale(0.08f, 0.56f, 0.08f); r.drawMesh(a.cyl); st.pop()
        r.setMaterial(baseColorHex = 0x43a047)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.44f, 1.58f, 0f); st.scale(0.24f, 0.34f, 0.06f); r.drawMesh(a.box); st.pop()
        }
        // Giant Flip-Flop Sandals
        r.setMaterial(baseColorHex = 0xff6d00, emissiveHex = 0xff6d00, emissiveIntensity = 0.8f)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.22f, 0.08f, 0.12f); st.scale(0.24f, 0.12f, 0.46f); r.drawMesh(a.box); st.pop()
        }
      }

      ChaosActorKind.HOROR_BOCEGI -> {
        // Giant glossy armored cockroach with twitching legs & antennae!
        r.setMaterial(baseColorHex = 0x3e2723, metallic = 0.4f, roughness = 0.18f)
        st.push(); st.translate(0f, 0.34f, 0f); st.scale(0.48f, 0.24f, 0.95f); r.drawMesh(a.sphere); st.pop()
        st.push(); st.translate(0f, 0.38f, 0.72f); st.scale(0.22f, 0.18f, 0.24f); r.drawMesh(a.sphere); st.pop()
        r.setMaterial(baseColorHex = 0xff1744, emissiveHex = 0xff1744, emissiveIntensity = 2.4f, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.10f, 0.44f, 0.90f); st.scale(0.045f, 0.045f, 0.045f); r.drawMesh(a.sphere); st.pop()
        }
        r.setMaterial(baseColorHex = 0x5d4037)
        for (row in -1..1) {
          for (s in intArrayOf(-1, 1)) {
            st.push()
            st.translate(s * 0.48f, 0.22f, row * 0.32f)
            st.rotateZ(s * (0.6f + sin(t * 24f + row) * 0.35f))
            st.scale(0.035f, 0.44f, 0.035f)
            r.drawMesh(a.cyl)
            st.pop()
          }
        }
        // Long antennae
        for (s in intArrayOf(-1, 1)) {
          st.push()
          st.translate(s * 0.14f, 0.58f, 1.05f)
          st.rotateX(0.9f)
          st.rotateZ(s * -0.35f + sin(t * 14f) * 0.15f)
          st.scale(0.02f, 0.75f, 0.02f)
          r.drawMesh(a.cyl)
          st.pop()
        }
      }

      ChaosActorKind.DOKTOR -> {
        drawHumanSilhoutte(r, a, coatHex = 0xffffff, pantsHex = 0x0288d1, headHex = 0xffccbc, t = t)
        // Head mirror + giant glowing syringe
        r.setMaterial(baseColorHex = 0xe0e0e0, metallic = 0.9f, roughness = 0.15f)
        st.push(); st.translate(0f, 1.88f, 0.17f); st.scale(0.08f, 0.08f, 0.03f); r.drawMesh(a.cyl); st.pop()
        r.setMaterial(baseColorHex = 0x00e5ff, emissiveHex = 0x00e5ff, emissiveIntensity = 1.8f, unlit = true)
        st.push(); st.translate(0.34f, 1.18f, 0.35f); st.rotateX(PI.toFloat() * 0.4f); st.scale(0.05f, 0.65f, 0.05f); r.drawMesh(a.cyl); st.pop()
      }

      ChaosActorKind.SINEM -> {
        drawHumanSilhoutte(r, a, coatHex = 0xff4081, pantsHex = 0x311b92, headHex = 0xffd7c4, t = t)
        // Crown / Star Halo
        r.setMaterial(baseColorHex = 0xffd600, emissiveHex = 0xffab00, emissiveIntensity = 2.0f, unlit = true)
        st.push(); st.translate(0f, 2.08f, 0f); st.rotateX(PI.toFloat() * 0.5f); st.scale(0.45f, 0.45f, 0.45f); r.drawMesh(a.torus); st.pop()
      }

      ChaosActorKind.DIVA -> {
        drawHumanSilhoutte(r, a, coatHex = 0xe040fb, pantsHex = 0x111111, headHex = 0xf5cba7, t = t)
        // Gold Shades & Microphone
        r.setMaterial(baseColorHex = 0xffd740, emissiveHex = 0xffab00, emissiveIntensity = 2.2f, unlit = true)
        st.push(); st.translate(0f, 1.78f, 0.16f); st.scale(0.26f, 0.08f, 0.05f); r.drawMesh(a.box); st.pop()
        st.push(); st.translate(0.32f, 1.38f, 0.28f); st.scale(0.06f, 0.06f, 0.06f); r.drawMesh(a.sphere); st.pop()
      }

      ChaosActorKind.KONGRE_BASKANI -> {
        drawHumanSilhoutte(r, a, coatHex = 0x1a237e, pantsHex = 0x263238, headHex = 0xf5cba7, t = t)
        r.setMaterial(baseColorHex = 0xff1744, emissiveHex = 0xd50000, emissiveIntensity = 1.1f)
        st.push(); st.translate(0f, 1.28f, 0.19f); st.scale(0.08f, 0.34f, 0.03f); r.drawMesh(a.box); st.pop()
      }

      ChaosActorKind.OCU -> {
        r.setMaterial(baseColorHex = 0x121218, roughness = 0.9f)
        st.push(); st.translate(0f, 1.12f, 0f); st.scale(0.48f, 1.10f, 0.48f); r.drawMesh(a.cone); st.pop()
        st.push(); st.translate(0f, 1.78f, 0f); st.scale(0.32f, 0.34f, 0.32f); r.drawMesh(a.sphere); st.pop()
        r.setMaterial(baseColorHex = 0xffea00, emissiveHex = 0xffd600, emissiveIntensity = 2.8f, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.12f, 1.84f, 0.27f); st.scale(0.075f, 0.075f, 0.04f); r.drawMesh(a.sphere); st.pop()
        }
        st.push(); st.translate(0f, 1.66f, 0.26f); st.scale(0.24f, 0.08f, 0.04f); r.drawMesh(a.box); st.pop()
      }

      ChaosActorKind.LULULU -> {
        // Spinning colorful rainbow-cyan orb with orbiting torus & big googly eyes
        r.setMaterial(baseColorHex = 0x18ffff, emissiveHex = 0x00bcd4, emissiveIntensity = 1.6f)
        st.push(); st.translate(0f, 1.05f, 0f); st.rotateY(t * 4f); st.scale(0.44f, 0.44f, 0.44f); r.drawMesh(a.sphere); st.pop()
        r.setMaterial(baseColorHex = 0xff4081, emissiveHex = 0xff4081, emissiveIntensity = 2.0f, unlit = true)
        st.push(); st.translate(0f, 1.05f, 0f); st.rotateX(t * 3.5f); st.scale(1.35f, 1.35f, 1.35f); r.drawMesh(a.torus); st.pop()
        r.setMaterial(baseColorHex = 0xffffff, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.16f, 1.16f, 0.40f); st.scale(0.09f, 0.09f, 0.05f); r.drawMesh(a.sphere); st.pop()
        }
      }

      ChaosActorKind.SCP_096 -> {
        // Tall, ghostly pale skinny humanoid; jaw drops & arms flail when enraged!
        val enraged = actor.rageTimer > 0f
        r.setMaterial(baseColorHex = 0xdfe6e9, emissiveHex = if (enraged) 0xff1744 else 0x455a64, emissiveIntensity = if (enraged) 1.4f else 0.35f)
        st.push(); st.translate(0f, 1.32f, 0f); st.scale(0.26f, 0.92f, 0.18f); r.drawMesh(a.box); st.pop()
        st.push(); st.translate(0f, 2.02f, 0f); st.scale(0.17f, 0.24f, 0.17f); r.drawMesh(a.sphere); st.pop()
        for (s in intArrayOf(-1, 1)) {
          st.push(); st.translate(s * 0.14f, 0.46f, 0f); st.rotateX(sin(t * (if (enraged) 16f else 4f)) * 0.4f * s); st.scale(0.06f, 0.92f, 0.06f); r.drawMesh(a.cyl); st.pop()
          st.push()
          st.translate(s * 0.24f, 1.62f, 0.06f)
          st.rotateX(if (enraged) -1.2f + sin(t * 20f) * 0.4f else -0.45f)
          st.scale(0.045f, 1.15f, 0.045f)
          r.drawMesh(a.cyl)
          st.pop()
        }
        // Screaming dark open mouth when enraged
        if (enraged) {
          r.setMaterial(baseColorHex = 0x200000, emissiveHex = 0xff1744, emissiveIntensity = 1.6f, unlit = true)
          st.push(); st.translate(0f, 1.92f, 0.15f); st.scale(0.11f, 0.22f, 0.06f); r.drawMesh(a.box); st.pop()
        }
      }

      ChaosActorKind.SCP_001 -> {
        // Towering fiery golden-crimson Gate Guardian with giant blazing wings & sword!
        st.push()
        st.translate(0f, 0.45f + sin(t * 2.2f) * 0.15f, 0f)
        r.setMaterial(baseColorHex = 0xff6d00, emissiveHex = 0xffab00, emissiveIntensity = 2.6f, unlit = true)
        st.push(); st.translate(0f, 1.50f, 0f); st.scale(0.45f, 1.55f, 0.45f); r.drawMesh(a.cone); st.pop()
        st.push(); st.translate(0f, 2.38f, 0f); st.scale(0.24f, 0.24f, 0.24f); r.drawMesh(a.sphere); st.pop()
        // Giant Angelic Fire Wings
        r.setMaterial(baseColorHex = 0xff3d00, emissiveHex = 0xff6d00, emissiveIntensity = 2.8f, unlit = true)
        for (s in intArrayOf(-1, 1)) {
          st.push()
          st.translate(s * 0.85f, 1.85f, -0.18f)
          st.rotateZ(s * (0.45f + sin(t * 3.5f) * 0.12f))
          st.scale(1.25f, 0.36f, 0.08f)
          r.drawMesh(a.box)
          st.pop()
        }
        // Blazing Flaming Sword
        r.setMaterial(baseColorHex = 0xffff00, emissiveHex = 0xffab00, emissiveIntensity = 3.2f, unlit = true)
        st.push(); st.translate(0.48f, 1.55f, 0.42f); st.rotateX(0.45f); st.scale(0.07f, 1.95f, 0.14f); r.drawMesh(a.box); st.pop()
        st.pop()
      }
    }

    st.pop()
  }

  private fun drawHumanSilhoutte(
    r: StationWorldRenderer,
    a: AbsurdChaosGpuAssets,
    coatHex: Int,
    pantsHex: Int,
    headHex: Int,
    t: Float,
  ) {
    val st = r.stack
    r.setMaterial(baseColorHex = coatHex, roughness = 0.6f)
    st.push(); st.translate(0f, 1.24f, 0f); st.scale(0.44f, 0.64f, 0.26f); r.drawMesh(a.box); st.pop()
    r.setMaterial(baseColorHex = headHex, roughness = 0.5f)
    st.push(); st.translate(0f, 1.76f, 0f); st.scale(0.16f, 0.18f, 0.16f); r.drawMesh(a.sphere); st.pop()
    r.setMaterial(baseColorHex = pantsHex, roughness = 0.7f)
    for (s in intArrayOf(-1, 1)) {
      st.push(); st.translate(s * 0.12f, 0.46f, 0f); st.rotateX(sin(t * 7f) * 0.3f * s); st.scale(0.08f, 0.90f, 0.08f); r.drawMesh(a.cyl); st.pop()
      st.push(); st.translate(s * 0.28f, 1.26f, 0f); st.rotateX(-sin(t * 7f) * 0.3f * s); st.scale(0.06f, 0.60f, 0.06f); r.drawMesh(a.cyl); st.pop()
    }
  }
}
