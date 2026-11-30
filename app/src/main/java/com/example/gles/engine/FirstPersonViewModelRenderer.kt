package com.example.gles.engine

import android.opengl.GLES30
import com.example.gles.core.GlMath
import com.example.gles.core.GpuMesh
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.world.StationWorldRenderer
import kotlin.math.PI
import kotlin.math.sin

/**
 * First-person tactical gloved sleeve + metallic flashlight body + lens + Fresnel-style
 * volumetric cone, plus the left reaching hand & held keycard used during interactions.
 */
class FirstPersonViewModelRenderer {

  private lateinit var sleeveMesh: GpuMesh
  private lateinit var barrelMesh: GpuMesh
  private lateinit var bezelMesh: GpuMesh
  private lateinit var lensMesh: GpuMesh
  private lateinit var beamConeMesh: GpuMesh
  private lateinit var palmMesh: GpuMesh
  private lateinit var fingerMesh: GpuMesh
  private lateinit var cardMesh: GpuMesh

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

  fun initGl(meshes: MeshRegistry) {
    sleeveMesh = meshes.track(MeshBuilders.createCylinder(0.036f, 0.044f, 0.24f, 10))
    barrelMesh = meshes.track(MeshBuilders.createCylinder(0.030f, 0.034f, 0.22f, 12))
    bezelMesh = meshes.track(MeshBuilders.createCylinder(0.042f, 0.032f, 0.05f, 12))
    lensMesh = meshes.track(MeshBuilders.createCircle(0.034f, 14))
    beamConeMesh = meshes.track(MeshBuilders.createCylinder(0.02f, 0.95f, 4.4f, 20, openEnded = true))
    palmMesh = meshes.track(MeshBuilders.createBox(0.078f, 0.032f, 0.11f))
    fingerMesh = meshes.track(MeshBuilders.createCylinder(0.0085f, 0.007f, 0.085f, 6))
    cardMesh = meshes.track(MeshBuilders.createBox(0.068f, 0.006f, 0.10f))
  }

  fun triggerReach(kind: String = "GRAB", cardLevel: Int = 0, onApex: (() -> Unit)? = null) {
    if (reachActive && !reachApexFired) {
      reachApexFired = true
      reachOnApex?.invoke()
    }
    reachKind = kind
    reachCardLevel = cardLevel
    reachTimer = 0f
    reachDuration = if (kind == "KEYCARD") 0.56f else 0.44f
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

      // Gloved sleeve
      renderer.setMaterial(baseColorHex = 0x1c2228, roughness = 0.78f, metallic = 0.05f)
      st.push()
      st.translate(0.02f, -0.02f, 0.12f)
      st.rotateX(GlMath.HALF_PI)
      renderer.drawMesh(sleeveMesh)
      st.pop()

      // Metallic flashlight barrel + flared bezel
      renderer.setMaterial(baseColorHex = 0x2b353f, metallic = 0.92f, roughness = 0.22f)
      st.push()
      st.rotateX(GlMath.HALF_PI)
      renderer.drawMesh(barrelMesh)
      st.pop()
      st.push()
      st.translate(0f, 0f, -0.11f)
      st.rotateX(GlMath.HALF_PI)
      renderer.drawMesh(bezelMesh)
      st.pop()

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
      st.push()
      st.translate(0f, 0f, -0.136f)
      st.rotateY(PI.toFloat())
      renderer.drawMesh(lensMesh)
      st.pop()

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

      renderer.setMaterial(baseColorHex = 0x1c2228, roughness = 0.78f)
      st.push()
      st.translate(0f, -0.02f, 0.17f)
      st.rotateX(GlMath.HALF_PI)
      renderer.drawMesh(sleeveMesh)
      st.pop()
      st.push()
      st.translate(0f, -0.015f, -0.05f)
      renderer.drawMesh(palmMesh)
      st.pop()
      for (f in -3..3 step 2) {
        st.push()
        st.translate(f * 0.0095f, -0.022f, -0.135f)
        st.rotateX(PI.toFloat() * 0.44f)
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
