package com.example.gles.trailer

import com.example.gles.core.GlMath
import com.example.gles.core.GpuMesh
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.core.SculptedMeshes
import com.example.gles.world.DynamicPointLight
import com.example.gles.world.StationMap
import com.example.gles.world.StationWorldRenderer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Procedural 3D Rescue Helicopter, Exterior Helipad, Rooftop Warning Masts,
 * Volumetric Searchlight Cone & High-RPM Rotor Blur for the Trailer Extraction Finale.
 */
class TrailerHeliRenderer(meshes: MeshRegistry) {

  class HeliFlightPose {
    var x: Float = PAD_X
    var y: Float = 1.24f
    var z: Float = PAD_Z
    var yaw: Float = -0.34f
    var pitch: Float = 0f
    var roll: Float = 0f
    var rotorAngle: Float = 0f
    var searchYaw: Float = 0f
    var searchPitch: Float = 0.45f
  }

  companion object {
    const val PAD_X = 0f
    const val PAD_Y = 0.08f
    const val PAD_Z = 39.5f

    fun computeEscapePose(uRaw: Float, timeSec: Float, out: HeliFlightPose) {
      val u = uRaw.coerceIn(0f, 1f)
      val liftU = ((u - 0.12f) / 0.88f).coerceIn(0f, 1f)
      val flyU = ((u - 0.28f) / 0.72f).coerceIn(0f, 1f)
      val flyEase = flyU * flyU
      val smoothFly = flyU * flyU * (3f - 2f * flyU)
      // 1 - (1 - liftU)^1.65 without pow import
      val inv = 1f - liftU
      val climbCurve = 1f - inv * kotlin.math.sqrt(inv)

      out.x = PAD_X - 16.5f * flyEase
      out.y = 1.24f + 14.5f * climbCurve
      out.z = PAD_Z + 29.0f * flyEase
      out.yaw = GlMath.lerp(-0.34f, -0.68f, smoothFly)
      out.pitch = -0.22f * smoothFly
      out.roll = -0.26f * sin(flyU * PI.toFloat() * 0.85f)
      out.rotorAngle = timeSec * 28f
      out.searchYaw = sin(timeSec * 1.9f) * 0.45f
      out.searchPitch = GlMath.lerp(0.45f, 0.22f, flyU)
    }
  }

  private val boxMesh: GpuMesh = meshes.track(MeshBuilders.createBox(1f, 1f, 1f))
  private val padDeckMesh: GpuMesh = meshes.track(MeshBuilders.createBox(14.5f, 0.28f, 14.5f, uScale = 4f, vScale = 4f))
  private val apronMesh: GpuMesh = meshes.track(MeshBuilders.createBox(6.8f, 0.24f, 6.4f, uScale = 2f, vScale = 2f))
  private val padCircleMesh: GpuMesh = meshes.track(MeshBuilders.createRing(3.45f, 3.85f, 36))
  private val rotorBlurMesh: GpuMesh = meshes.track(MeshBuilders.createRing(0.45f, 4.35f, 36))
  private val sphereMesh: GpuMesh = meshes.track(MeshBuilders.createSphere(1f, 10, 14))
  private val turbinePodMesh: GpuMesh = meshes.track(SculptedMeshes.createRoundedBox(1.14f, 0.58f, 2.55f, power = 0.34f, rings = 10, sectors = 16))
  private val tailBoomMesh: GpuMesh = meshes.track(MeshBuilders.createCylinder(0.13f, 0.31f, 4.35f, 14))
  private val nozzleMesh: GpuMesh = meshes.track(MeshBuilders.createCylinder(0.17f, 0.22f, 0.54f, 12))
  private val mastMesh: GpuMesh = meshes.track(MeshBuilders.createCylinder(0.06f, 0.14f, 3.2f, 8))
  private val bladeMesh: GpuMesh = meshes.track(SculptedMeshes.createWingBlade(span = 4.35f, chord = 0.27f, segs = 6))
  private val tailBladeMesh: GpuMesh = meshes.track(SculptedMeshes.createWingBlade(span = 0.92f, chord = 0.14f, segs = 4))
  private val searchBeamMesh: GpuMesh = meshes.track(MeshBuilders.createCylinder(0.16f, 3.25f, 15.5f, 18, openEnded = true))

  // Sculpted aerodynamic UH-60 / Blackhawk-inspired rescue fuselage (revolved around Y, rotated onto Z)
  private val fuselageMesh: GpuMesh = meshes.track(
    SculptedMeshes.createLathe(
      profile = listOf(
        Triple(0.001f, -2.55f, 0.08f),
        Triple(0.32f, -2.20f, 0.05f),
        Triple(0.76f, -1.55f, -0.02f),
        Triple(1.06f, -0.65f, -0.05f),
        Triple(1.12f, 0.45f, -0.04f),
        Triple(1.00f, 1.35f, 0.04f),
        Triple(0.66f, 2.05f, 0.12f),
        Triple(0.26f, 2.52f, 0.18f),
        Triple(0.001f, 2.68f, 0.20f),
      ),
      sectors = 22,
      xScale = 0.96f,
      zScale = 0.86f,
    )
  )

  private val canopyMesh: GpuMesh = meshes.track(
    SculptedMeshes.createLathe(
      profile = listOf(
        Triple(0.001f, -0.55f, 0f),
        Triple(0.72f, -0.45f, 0f),
        Triple(0.84f, 0.10f, 0f),
        Triple(0.62f, 0.62f, 0.05f),
        Triple(0.24f, 0.98f, 0.10f),
        Triple(0.001f, 1.08f, 0.12f),
      ),
      sectors = 18,
      xScale = 0.98f,
      zScale = 0.72f,
    )
  )

  fun collectLights(
    out: MutableList<DynamicPointLight>,
    heliX: Float,
    heliY: Float,
    heliZ: Float,
    timeSec: Float,
    inAir: Boolean,
  ) {
    val blink = if (sin(timeSec * 12f) > 0.1f) 1f else 0.18f
    val fastPulse = 0.55f + 0.45f * sin(timeSec * 15f)
    // Helipad corner floodlight & rescue green/amber pad beacon
    out.add(DynamicPointLight(PAD_X, 2.4f, PAD_Z, 0.35f, 1.0f, 0.65f, 5.2f * fastPulse, 20f))
    out.add(DynamicPointLight(PAD_X - 6.2f, 1.6f, PAD_Z + 6.2f, 1.0f, 0.68f, 0.18f, 4.4f, 18f))
    out.add(DynamicPointLight(PAD_X + 6.2f, 1.6f, PAD_Z - 6.2f, 0.25f, 0.95f, 1.0f, 4.4f, 18f))

    // Helicopter belly searchlight & twin turbine orange afterglow
    val beamFocusY = if (inAir) (heliY - 7.5f).coerceAtLeast(0.8f) else 0.8f
    out.add(DynamicPointLight(heliX, beamFocusY, heliZ + 2.5f, 0.95f, 0.97f, 1.0f, 7.5f, 24f))
    out.add(DynamicPointLight(heliX, heliY + 0.4f, heliZ - 1.6f, 1.0f, 0.44f, 0.12f, 4.8f, 14f))
    out.add(DynamicPointLight(heliX, heliY + 1.4f, heliZ - 4.8f, 1.0f, 0.14f, 0.10f, 3.8f * blink, 12f))

    // Bunker south rooftop red perimeter beacons (visible as helicopter climbs away)
    val roofY = StationMap.WALL_HEIGHT + 3.3f
    out.add(DynamicPointLight(-9.5f, roofY, 27.2f, 1.0f, 0.15f, 0.12f, 4.5f * blink, 22f))
    out.add(DynamicPointLight(9.5f, roofY, 27.2f, 1.0f, 0.15f, 0.12f, 4.5f * (1.18f - blink), 22f))
  }

  fun drawOpaque(
    renderer: StationWorldRenderer,
    heliX: Float,
    heliY: Float,
    heliZ: Float,
    heliYaw: Float,
    heliPitch: Float,
    heliRoll: Float,
    rotorAngle: Float,
    searchYaw: Float,
    timeSec: Float,
  ) {
    val st = renderer.stack
    val halfPi = (PI * 0.5).toFloat()
    val strobeCycle = timeSec % 1.15f
    val beaconOn = strobeCycle < 0.09f || (strobeCycle in 0.18f..0.27f)
    val inAirFrac = ((heliY - 1.28f) / 1.4f).coerceIn(0f, 1f)
    val turbineVib = sin(timeSec * 52f) * 0.008f
    val skidExtend = inAirFrac * 0.09f

    // 1. Exterior Helipad Deck + Bunker Connector Apron
    renderer.setMaterial(
      diffuse = renderer.concreteTex,
      baseColorHex = 0x3b444b,
      metallic = 0.28f,
      roughness = 0.66f,
    )
    st.push()
    st.translate(PAD_X, PAD_Y - 0.14f, PAD_Z)
    renderer.drawMesh(padDeckMesh)
    st.pop()

    st.push()
    st.translate(PAD_X, PAD_Y - 0.16f, 31.2f)
    renderer.drawMesh(apronMesh)
    st.pop()

    // Glowing Helipad Painted 'H' + Perimeter Beacon Posts
    renderer.setMaterial(baseColorHex = 0xffca28, emissiveHex = 0xff9800, emissiveIntensity = 1.25f, unlit = true)
    st.push()
    st.translate(PAD_X, PAD_Y + 0.015f, PAD_Z)
    st.rotateX(-halfPi)
    renderer.drawMesh(padCircleMesh)
    st.pop()
    for (xBar in floatArrayOf(-1.15f, 1.15f)) {
      st.push()
      st.translate(PAD_X + xBar, PAD_Y + 0.015f, PAD_Z)
      st.scale(0.36f, 0.03f, 3.2f)
      renderer.drawMesh(boxMesh)
      st.pop()
    }
    st.push()
    st.translate(PAD_X, PAD_Y + 0.015f, PAD_Z)
    st.scale(2.3f, 0.03f, 0.38f)
    renderer.drawMesh(boxMesh)
    st.pop()

    for (cx in floatArrayOf(-6.3f, 6.3f)) {
      for (cz in floatArrayOf(-6.3f, 6.3f)) {
        renderer.setMaterial(baseColorHex = 0x263238, metallic = 0.85f, roughness = 0.30f)
        st.push()
        st.translate(PAD_X + cx, PAD_Y + 0.25f, PAD_Z + cz)
        st.scale(0.22f, 0.50f, 0.22f)
        renderer.drawMesh(boxMesh)
        st.pop()

        val col = if ((cx > 0f) == (cz > 0f)) 0x39ff88 else 0xffb300
        renderer.setMaterial(baseColorHex = col, emissiveHex = col, emissiveIntensity = if (beaconOn) 2.2f else 0.7f, unlit = true)
        st.push()
        st.translate(PAD_X + cx, PAD_Y + 0.56f, PAD_Z + cz)
        st.scale(0.14f, 0.14f, 0.14f)
        renderer.drawMesh(sphereMesh)
        st.pop()
      }
    }

    // Bunker Rooftop Radio Towers & Crimson Beacons (skyline anchor as helicopter climbs)
    for (rx in floatArrayOf(-9.5f, 9.5f)) {
      renderer.setMaterial(baseColorHex = 0x2c3740, metallic = 0.82f, roughness = 0.32f)
      st.push()
      st.translate(rx, StationMap.WALL_HEIGHT + 1.6f, 27.2f)
      renderer.drawMesh(mastMesh)
      st.pop()

      renderer.setMaterial(
        baseColorHex = 0xff3b30,
        emissiveHex = 0xff1744,
        emissiveIntensity = if (beaconOn) 2.4f else 0.4f,
        unlit = true,
      )
      st.push()
      st.translate(rx, StationMap.WALL_HEIGHT + 3.25f, 27.2f)
      st.scale(0.18f, 0.18f, 0.18f)
      renderer.drawMesh(sphereMesh)
      st.pop()
    }

    // 2. 3D Twin-Turbine Rescue Helicopter
    st.push()
    st.translate(heliX, heliY, heliZ)
    st.rotateY(heliYaw)
    st.rotateX(heliPitch)
    st.rotateZ(heliRoll)

    // Armored Tactical Olive-Slate Fuselage
    renderer.setMaterial(
      diffuse = renderer.concreteTex,
      baseColorHex = 0x29363d,
      metallic = 0.68f,
      roughness = 0.30f,
    )
    st.push()
    st.rotateX(halfPi)
    renderer.drawMesh(fuselageMesh)
    st.pop()

    // Rescue High-Vis Orange Identification Stripe Along Belly/Sides
    renderer.setMaterial(baseColorHex = 0xd95f18, emissiveHex = 0x451804, emissiveIntensity = 0.25f, metallic = 0.45f, roughness = 0.32f)
    st.push()
    st.translate(0f, -0.14f, -0.35f)
    st.scale(2.02f, 0.26f, 2.35f)
    renderer.drawMesh(boxMesh)
    st.pop()

    // Tinted Armored Cockpit Canopy + Warm Instrument Glow Inside
    renderer.setMaterial(
      baseColorHex = 0x162b36,
      emissiveHex = 0x104c5c,
      emissiveIntensity = 0.72f,
      metallic = 0.92f,
      roughness = 0.08f,
    )
    st.push()
    st.translate(0f, 0.22f, 1.56f)
    st.rotateX(halfPi + 0.34f)
    renderer.drawMesh(canopyMesh)
    st.pop()

    // Pilot & Co-Pilot Helmet Silhouettes Visible Behind Windshield
    renderer.setMaterial(baseColorHex = 0x1b2226, metallic = 0.35f, roughness = 0.45f)
    for (px in floatArrayOf(-0.28f, 0.28f)) {
      st.push()
      st.translate(px, 0.22f, 1.48f)
      st.scale(0.16f, 0.19f, 0.18f)
      renderer.drawMesh(sphereMesh)
      st.pop()
    }

    // Dorsal Twin-Turbine Engine Pod (subtle high-RPM turbine vibration)
    renderer.setMaterial(baseColorHex = 0x222c33, metallic = 0.78f, roughness = 0.28f)
    st.push()
    st.translate(turbineVib * 0.5f, 0.92f + turbineVib, -0.18f)
    renderer.drawMesh(turbinePodMesh)
    st.pop()

    // Twin Engine Exhaust Pipes & Glowing Jet Afterburn Cores
    for (ex in floatArrayOf(-0.36f, 0.36f)) {
      renderer.setMaterial(baseColorHex = 0x3b444b, metallic = 0.90f, roughness = 0.22f)
      st.push()
      st.translate(ex, 0.92f, -1.55f)
      st.rotateX(halfPi + 0.10f)
      renderer.drawMesh(nozzleMesh)
      st.pop()

      val exhaustFlicker = 1.6f + 0.45f * sin(timeSec * 36f + ex * 4f)
      renderer.setMaterial(baseColorHex = 0xffa726, emissiveHex = 0xff5722, emissiveIntensity = exhaustFlicker, unlit = true)
      st.push()
      st.translate(ex, 0.94f, -1.78f)
      st.scale(0.14f, 0.14f, 0.10f)
      renderer.drawMesh(sphereMesh)
      st.pop()
    }

    // Tapered Tail Boom + Vertical & Horizontal Stabilizers
    renderer.setMaterial(baseColorHex = 0x26333b, metallic = 0.72f, roughness = 0.30f)
    st.push()
    st.translate(0f, 0.24f, -4.15f)
    st.rotateX(-halfPi + 0.05f)
    renderer.drawMesh(tailBoomMesh)
    st.pop()

    // Swept Vertical Tail Fin
    st.push()
    st.translate(0f, 0.92f, -6.05f)
    st.rotateX(-0.38f)
    st.scale(0.12f, 1.48f, 0.88f)
    renderer.drawMesh(boxMesh)
    st.pop()

    // Horizontal Stabilizer Wings at Tail
    st.push()
    st.translate(0f, 0.28f, -5.85f)
    st.scale(2.15f, 0.08f, 0.56f)
    renderer.drawMesh(boxMesh)
    st.pop()

    // Flashing Anti-Collision Beacon on Top of Tail Fin
    renderer.setMaterial(
      baseColorHex = 0xff3b30,
      emissiveHex = 0xff1744,
      emissiveIntensity = if (beaconOn) 2.5f else 0.25f,
      unlit = true,
    )
    st.push()
    st.translate(0f, 1.72f, -6.32f)
    st.scale(0.11f, 0.11f, 0.11f)
    renderer.drawMesh(sphereMesh)
    st.pop()

    // Spinning Tail Rotor (left side of tail fin)
    renderer.setMaterial(baseColorHex = 0x161c20, metallic = 0.70f, roughness = 0.34f)
    st.push()
    st.translate(-0.18f, 1.32f, -6.18f)
    st.rotateX(rotorAngle * 2.1f)
    st.rotateY(halfPi)
    for (b in 0 until 2) {
      st.push()
      st.rotateY(b * PI.toFloat())
      renderer.drawMesh(tailBladeMesh)
      st.pop()
    }
    st.pop()

    // Stub Wing Sponsons & Wingtip Navigation Strobes (Green Port / Red Starboard)
    renderer.setMaterial(baseColorHex = 0x263138, metallic = 0.76f, roughness = 0.30f)
    st.push()
    st.translate(0f, -0.24f, 0.05f)
    st.scale(3.15f, 0.22f, 0.78f)
    renderer.drawMesh(boxMesh)
    st.pop()

    renderer.setMaterial(baseColorHex = 0x39ff88, emissiveHex = 0x2de074, emissiveIntensity = if (beaconOn) 2.3f else 0.7f, unlit = true)
    st.push(); st.translate(1.62f, -0.22f, 0.10f); st.scale(0.09f, 0.09f, 0.09f); renderer.drawMesh(sphereMesh); st.pop()
    renderer.setMaterial(baseColorHex = 0xff3b30, emissiveHex = 0xff1744, emissiveIntensity = if (!beaconOn) 2.3f else 0.7f, unlit = true)
    st.push(); st.translate(-1.62f, -0.22f, 0.10f); st.scale(0.09f, 0.09f, 0.09f); renderer.drawMesh(sphereMesh); st.pop()

    // Twin Tubular Landing Skids + 4 Angled Struts (smooth shock extension on liftoff)
    renderer.setMaterial(baseColorHex = 0x34404a, metallic = 0.88f, roughness = 0.25f)
    for (sx in floatArrayOf(-0.96f, 0.96f)) {
      st.push()
      st.translate(sx, -1.16f - skidExtend, 0.15f)
      st.scale(0.10f, 0.10f, 3.65f)
      renderer.drawMesh(boxMesh)
      st.pop()
      for (sz in floatArrayOf(-0.85f, 0.95f)) {
        st.push()
        st.translate(sx * 0.84f, -0.86f - skidExtend * 0.5f, sz)
        st.rotateZ(if (sx > 0f) -0.44f else 0.44f)
        st.scale(0.08f, 0.72f + skidExtend, 0.09f)
        renderer.drawMesh(boxMesh)
        st.pop()
      }
    }

    // Nose Searchlight Turret Lens
    renderer.setMaterial(baseColorHex = 0xffffff, emissiveHex = 0xe8f6ff, emissiveIntensity = 2.4f, unlit = true)
    st.push()
    st.translate(0f, -0.62f, 2.05f)
    st.rotateY(searchYaw)
    st.scale(0.18f, 0.18f, 0.22f)
    renderer.drawMesh(sphereMesh)
    st.pop()

    // Main Rotor Mast, Hub & 4 Swept Composite Blades (with aerodynamic lift coning & collective pitch flutter)
    renderer.setMaterial(baseColorHex = 0x1c2429, metallic = 0.85f, roughness = 0.26f)
    st.push()
    st.translate(0f, 1.38f, 0.02f)
    st.scale(0.24f, 0.48f, 0.24f)
    renderer.drawMesh(boxMesh)
    st.pop()

    val bladeCone = 0.04f + inAirFrac * 0.055f + sin(timeSec * 28f) * 0.008f
    st.push()
    st.translate(0f, 1.62f, 0.02f)
    st.rotateY(rotorAngle)
    st.push(); st.scale(0.28f, 0.14f, 0.28f); renderer.drawMesh(sphereMesh); st.pop()
    for (i in 0 until 4) {
      st.push()
      st.rotateY(i * halfPi)
      st.rotateZ(bladeCone)
      st.rotateX(0.10f + sin(rotorAngle + i * halfPi) * 0.025f)
      renderer.drawMesh(bladeMesh)
      st.pop()
    }
    st.pop()

    st.pop() // end helicopter transform
  }

  fun drawTransparent(
    renderer: StationWorldRenderer,
    heliX: Float,
    heliY: Float,
    heliZ: Float,
    heliYaw: Float,
    heliPitch: Float,
    heliRoll: Float,
    searchYaw: Float,
    searchPitch: Float,
  ) {
    val st = renderer.stack
    val halfPi = (PI * 0.5).toFloat()

    st.push()
    st.translate(heliX, heliY, heliZ)
    st.rotateY(heliYaw)
    st.rotateX(heliPitch)
    st.rotateZ(heliRoll)

    // Semi-transparent high-RPM main rotor motion-blur disc
    renderer.setMaterial(
      baseColorHex = 0x1e2830,
      alpha = 0.24f,
      unlit = true,
    )
    st.push()
    st.translate(0f, 1.63f, 0.02f)
    st.rotateX(halfPi)
    renderer.drawMesh(rotorBlurMesh)
    st.pop()

    // Volumetric Rescue Searchlight Cone sweeping down from helicopter nose
    renderer.setMaterial(
      baseColorHex = 0xdff6ff,
      emissiveHex = 0xc8eeff,
      emissiveIntensity = 1.25f,
      alpha = 0.075f,
      unlit = true,
    )
    st.push()
    st.translate(0f, -0.62f, 2.05f)
    st.rotateY(searchYaw)
    st.rotateX(searchPitch)
    st.translate(0f, -7.75f, 0f)
    renderer.drawMesh(searchBeamMesh)
    st.pop()

    st.pop()
  }
}
