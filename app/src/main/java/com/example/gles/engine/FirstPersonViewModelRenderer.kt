package com.example.gles.engine

import android.opengl.GLES30
import com.example.gles.core.CharacterTextures
import com.example.gles.core.GlMath
import com.example.gles.core.GpuMesh
import com.example.gles.core.MaterialTexPair
import com.example.gles.core.MeshBuilders
import com.example.gles.core.SculptedMeshes
import com.example.gles.world.StationWorldRenderer
import kotlin.math.PI
import kotlin.math.sin

/**
 * First-person tactical gloved sleeve + knurled metallic flashlight body + lens + Fresnel-style
 * volumetric cone, plus the left reaching hand & held keycard used during interactions.
 */
class FirstPersonViewModelRenderer {

  private lateinit var sleeveMesh: GpuMesh
  private lateinit var barrelMesh: GpuMesh
  private lateinit var gripRingMesh: GpuMesh
  private lateinit var bezelMesh: GpuMesh
  private lateinit var lensMesh: GpuMesh
  private lateinit var beamConeMesh: GpuMesh
  private lateinit var palmMesh: GpuMesh
  private lateinit var fingerMesh: GpuMesh
  private lateinit var cardMesh: GpuMesh
  private lateinit var suitPair: MaterialTexPair
  private lateinit var metalPair: MaterialTexPair

  // Left reaching arm animation state
  var reachKind: String = "GRAB"
    private set
  var reachCardLevel: Int = 0
    private set
  private var reachTimer: Float = 0f
  private var reachDuration: Float = 0.44f
  private var reachActive: Boolean = false
  private var reachApexFired: Boolean = false
  private var reachOnApex: (() -> Unit)? = null

  fun initGl(renderer: StationWorldRenderer) {
    val meshes = renderer.meshes
    val textures = renderer.textures
    val texSize = renderer.entityTexSize.coerceIn(192, 512)
    val aniso = if (renderer.lowMemoryMode) 1 else 4

    try {
      suitPair = CharacterTextures.createTacticalSuitPair(textures, 0x1c242b, 0x0e1318, size = texSize, anisotropy = aniso)
      metalPair = CharacterTextures.createRustedArmorPair(textures, size = texSize, anisotropy = aniso)
    } catch (_: OutOfMemoryError) {
      suitPair = CharacterTextures.createTacticalSuitPair(textures, 0x1c242b, 0x0e1318, size = 192, anisotropy = 1)
      metalPair = CharacterTextures.createRustedArmorPair(textures, size = 192, anisotropy = 1)
    }

    sleeveMesh = meshes.track(SculptedMeshes.createTaperedLimb(0.95f, 1.06f, 0.78f, sectors = 20))
    barrelMesh = meshes.track(MeshBuilders.createCylinder(0.030f, 0.035f, 0.22f, 22))
    gripRingMesh = meshes.track(MeshBuilders.createTorus(0.034f, 0.0045f, 8, 20))
    bezelMesh = meshes.track(MeshBuilders.createCylinder(0.044f, 0.033f, 0.055f, 22))
    lensMesh = meshes.track(MeshBuilders.createCircle(0.035f, 22))
    beamConeMesh = meshes.track(MeshBuilders.createCylinder(0.02f, 0.95f, 4.4f, 22, openEnded = true))
    palmMesh = meshes.track(SculptedMeshes.createRoundedBox(0.078f, 0.032f, 0.11f, power = 0.34f, rings = 8, sectors = 16))
    fingerMesh = meshes.track(SculptedMeshes.createTaperedLimb(0.0092f, 0.0096f, 0.0068f, sectors = 12))
    cardMesh = meshes.track(SculptedMeshes.createRoundedBox(0.068f, 0.006f, 0.10f, power = 0.22f, rings = 6, sectors = 12))
  }

  fun triggerReach(kind: String = "GRAB", cardLevel: Int = 0, onApex: (() -> Unit)? = null) {
    if (reachActive && !reachApexFired) {
      reachApexFired = true
      reachOnApex?.invoke()
    }
    reachKind = kind
    reachCardLevel = cardLevel
    reachTimer = 0f
    reachDuration = when (kind) {
      "KEYCARD" -> 0.32f
      "DOOR" -> 0.34f
      else -> 0.40f
    }
    reachActive = true
    reachApexFired = false
    reachOnApex = onApex
  }

  fun cancelReach() {
    reachActive = false
    reachOnApex = null
  }

  fun updateReach(dt: Float, allowed: Boolean) {
    if (!reachActive || !allowed) {
      if (!allowed) reachActive = false
      return
    }
    reachTimer += dt
    val u = (reachTimer / reachDuration).coerceIn(0f, 1f)
    if (!reachApexFired && u >= 0.42f) {
      reachApexFired = true
      reachOnApex?.invoke()
    }
    if (u >= 1.0f) {
      reachActive = false
      reachOnApex = null
    }
  }

  fun drawOpaque(
    renderer: StationWorldRenderer,
    camX: Float,
    camY: Float,
    camZ: Float,
    camYaw: Float,
    camPitch: Float,
    camRoll: Float,
    walkBobPhase: Float,
    stepImpact: Float,
    activeSprint: Boolean,
    exhausted: Boolean,
    handDeltaYaw: Float,
    handDeltaPitch: Float,
    tSec: Float,
    hiding: Boolean,
    inCutscene: Boolean,
    allowReachInCutscene: Boolean,
    flashlightOn: Boolean,
    uvMode: Boolean,
  ) {
    if (hiding) return
    val prevCull = renderer.cullFaceEnabled
    renderer.setCullFace(true)
    val st = renderer.stack
    st.push()
    st.translate(camX, camY, camZ)
    st.rotateY(camYaw)
    st.rotateX(camPitch)
    st.rotateZ(camRoll)

    if (!inCutscene) {
      val swayX = kotlin.math.cos(walkBobPhase * 0.5f) * (if (activeSprint) 0.018f else 0.010f)
      val swayY = sin(walkBobPhase) * (if (activeSprint) 0.022f else 0.012f) - stepImpact * 0.45f
      val idleTilt = sin(tSec * 4.0f) * (if (exhausted) 0.032f else 0.008f)

      st.push()
      st.translate(0.24f + swayX, -0.20f + swayY, -0.35f)
      st.rotateY(handDeltaYaw * 0.85f)
      st.rotateX(handDeltaPitch * 0.85f + idleTilt)
      st.rotateZ(-handDeltaYaw * 0.45f)

      // Gloved sleeve + wrist cuff + gloved palm & wrapped fingers gripping flashlight
      renderer.setMaterial(diffuse = suitPair.diffuse, normal = suitPair.normal, baseColorHex = 0x1c242b, roughness = 0.70f, metallic = 0.08f)
      st.push()
      st.translate(0.022f, -0.024f, 0.14f)
      st.rotateX(GlMath.HALF_PI)
      st.scale(0.042f, 0.25f, 0.042f)
      renderer.drawMesh(sleeveMesh)
      st.pop()

      renderer.setMaterial(baseColorHex = 0x12171d, roughness = 0.52f, metallic = 0.18f)
      st.push(); st.translate(0.018f, -0.014f, 0.005f); st.scale(0.82f, 1.05f, 0.65f); renderer.drawMesh(palmMesh); st.pop()
      for (fi in 0 until 3) {
        st.push()
        st.translate(-0.022f, -0.008f, -0.035f + fi * 0.024f)
        st.rotateZ(1.15f)
        st.scale(1f, 0.072f, 1f)
        renderer.drawMesh(fingerMesh)
        st.pop()
      }

      // Metallic flashlight barrel + knurled grip rings + flared bezel
      renderer.setMaterial(diffuse = metalPair.diffuse, normal = metalPair.normal, baseColorHex = 0x2f3a46, metallic = 0.90f, roughness = 0.22f)
      st.push()
      st.rotateX(GlMath.HALF_PI)
      renderer.drawMesh(barrelMesh)
      st.pop()
      for (rz in floatArrayOf(-0.045f, -0.015f, 0.015f, 0.045f)) {
        st.push(); st.translate(0f, 0f, rz); renderer.drawMesh(gripRingMesh); st.pop()
      }
      st.push()
      st.translate(0f, 0f, -0.11f)
      st.rotateX(GlMath.HALF_PI)
      renderer.drawMesh(bezelMesh)
      st.pop()

      // Tactical side mode indicator LED
      val switchHex = if (!flashlightOn) 0x332222 else if (uvMode) 0xb388ff else 0x39ff88
      renderer.setMaterial(baseColorHex = switchHex, emissiveHex = switchHex, emissiveIntensity = if (flashlightOn) 1.6f else 0.25f, unlit = flashlightOn)
      st.push(); st.translate(0f, 0.034f, -0.055f); st.scale(0.16f, 0.22f, 0.18f); renderer.drawMesh(cardMesh); st.pop()

      // Glowing lens disc
      val lensColor = when {
        !flashlightOn -> 0x22252a
        uvMode -> 0xb388ff
        else -> 0xfff5de
      }
      renderer.setMaterial(
        baseColorHex = lensColor,
        emissiveHex = if (flashlightOn) lensColor else 0x000000,
        emissiveIntensity = if (flashlightOn) 2.2f else 0f,
        unlit = flashlightOn,
      )
      renderer.setCullFace(false)
      st.push()
      st.translate(0f, 0f, -0.138f)
      st.rotateY(PI.toFloat())
      renderer.drawMesh(lensMesh)
      st.pop()
      renderer.setCullFace(true)

      st.pop() // flashlight hand
    }

    // Left Reaching Arm & Held Keycard
    if (reachActive && (!inCutscene || allowReachInCutscene)) {
      val u = (reachTimer / reachDuration).coerceIn(0f, 1f)
      val ext = sin(u * PI.toFloat())
      val xOff = if (reachKind == "KEYCARD") -0.14f + ext * 0.08f else -0.30f + ext * 0.20f
      val yOff = if (reachKind == "PUSH") -0.26f + ext * 0.14f else -0.32f + ext * 0.19f
      val zOff = -0.18f - ext * 0.42f

      st.push()
      st.translate(xOff, yOff, zOff)
      st.rotateY(-0.25f * ext)
      st.rotateX(if (reachKind == "DOOR") -0.18f * ext else 0.12f * ext)
      st.rotateZ(if (reachKind == "DOOR" || reachKind == "LOCKER") -0.45f * ext else -0.12f * ext)

      renderer.setMaterial(diffuse = suitPair.diffuse, normal = suitPair.normal, baseColorHex = 0x1c242b, roughness = 0.70f)
      st.push()
      st.translate(0f, -0.02f, 0.17f)
      st.rotateX(GlMath.HALF_PI)
      st.scale(0.042f, 0.25f, 0.042f)
      renderer.drawMesh(sleeveMesh)
      st.pop()
      renderer.setMaterial(baseColorHex = 0x141a20, roughness = 0.52f)
      st.push()
      st.translate(0f, -0.015f, -0.05f)
      renderer.drawMesh(palmMesh)
      st.pop()
      for (f in -3..3 step 2) {
        st.push()
        st.translate(f * 0.0095f, -0.022f, -0.135f)
        st.rotateX(PI.toFloat() * 0.44f)
        st.scale(1f, 0.088f, 1f)
        renderer.drawMesh(fingerMesh)
        st.pop()
      }
      if (reachKind == "KEYCARD" && u < 0.84f) {
        val cardCol = if (reachCardLevel == 2) 0xff5252 else 0x29b6f6
        renderer.setMaterial(baseColorHex = cardCol, emissiveHex = cardCol, emissiveIntensity = 1.3f, unlit = true)
        st.push()
        st.translate(0.01f, -0.004f, -0.145f)
        renderer.drawMesh(cardMesh)
        st.pop()
      }
      st.pop()
    }

    st.pop() // camera local
    renderer.setCullFace(prevCull)
  }

  fun drawTransparent(
    renderer: StationWorldRenderer,
    camX: Float,
    camY: Float,
    camZ: Float,
    camYaw: Float,
    camPitch: Float,
    camRoll: Float,
    walkBobPhase: Float,
    stepImpact: Float,
    activeSprint: Boolean,
    exhausted: Boolean,
    handDeltaYaw: Float,
    handDeltaPitch: Float,
    tSec: Float,
    hiding: Boolean,
    inCutscene: Boolean,
    flashlightOn: Boolean,
    uvMode: Boolean,
    volumetricEnabled: Boolean,
    sputter: Float,
  ) {
    if (hiding || inCutscene || !flashlightOn || !volumetricEnabled) return
    val st = renderer.stack
    val swayX = kotlin.math.cos(walkBobPhase * 0.5f) * (if (activeSprint) 0.018f else 0.010f)
    val swayY = sin(walkBobPhase) * (if (activeSprint) 0.022f else 0.012f) - stepImpact * 0.45f
    val idleTilt = sin(tSec * 4.0f) * (if (exhausted) 0.032f else 0.008f)

    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
    val beamHex = if (uvMode) 0x9b6bff else 0xfff1d6
    val beamAlpha = (if (uvMode) 0.11f else 0.085f) * sputter
    renderer.setMaterial(baseColorHex = beamHex, alpha = beamAlpha, unlit = true)

    st.push()
    st.translate(camX, camY, camZ)
    st.rotateY(camYaw)
    st.rotateX(camPitch)
    st.rotateZ(camRoll)
    st.translate(0.24f + swayX, -0.20f + swayY, -0.35f)
    st.rotateY(handDeltaYaw * 0.85f)
    st.rotateX(handDeltaPitch * 0.85f + idleTilt)
    st.rotateZ(-handDeltaYaw * 0.45f)
    st.translate(0f, 0f, -2.35f)
    st.rotateX(-GlMath.HALF_PI)
    renderer.drawMesh(beamConeMesh)
    st.pop()

    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
  }
}
