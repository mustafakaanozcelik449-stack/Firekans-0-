package com.example.gles.world

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import com.example.gles.core.BunkerTexturePack
import com.example.gles.core.BunkerWorldShader
import com.example.gles.core.Color3
import com.example.gles.core.GlMath
import com.example.gles.core.GlTexture
import com.example.gles.core.GpuMesh
import com.example.gles.core.MatrixStack
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.core.PostProcessPipeline
import com.example.gles.core.ProceduralTextures
import com.example.gles.core.TextureRegistry
import com.example.gles.core.Vec3
import com.example.model.GraphicsQualityPreset
import com.example.model.GraphicsSettings
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

data class CameraRenderState(
  val pos: Vec3 = Vec3(-15f, 1.65f, -15f),
  val forward: Vec3 = Vec3(0f, 0f, 1f),
  val right: Vec3 = Vec3(1f, 0f, 0f),
  val up: Vec3 = Vec3(0f, 1f, 0f),
  var fovDeg: Float = 72f,
  var flashlightOn: Boolean = true,
  var uvMode: Boolean = false,
  var flashlightIntensity: Float = 4.8f,
  var damageFlash: Float = 0f,
  var sanityRatio: Float = 1f,
)

class StationWorldRenderer(
  private val state: StationWorldState,
) {
  val meshes = MeshRegistry()
  val textures = TextureRegistry()
  val shader = BunkerWorldShader()
  val postFx = PostProcessPipeline()

  var pack: BunkerTexturePack? = null
    private set
  var lowMemoryMode: Boolean = false
    private set
  val stack = MatrixStack(32)
  private val viewMat = FloatArray(16)
  private val projMat = FloatArray(16)
  private val viewProjMat = FloatArray(16)

  // Dynamic light gather buffers (max 10 nearest lights to camera)
  private val activeLights = ArrayList<DynamicPointLight>(64)
  private val pointPosArr = FloatArray(BunkerWorldShader.MAX_POINT_LIGHTS * 3)
  private val pointColArr = FloatArray(BunkerWorldShader.MAX_POINT_LIGHTS * 3)
  private val pointRangeArr = FloatArray(BunkerWorldShader.MAX_POINT_LIGHTS)

  // Shared world geometry meshes
  private lateinit var floorPlaneMesh: GpuMesh
  private lateinit var wallBoxMesh: GpuMesh
  private lateinit var airlockDoorMesh: GpuMesh
  private lateinit var stainPlaneMesh: GpuMesh
  private lateinit var puddleDiscMesh: GpuMesh
  private lateinit var trussMesh: GpuMesh
  private lateinit var pipeMesh: GpuMesh

  private lateinit var canopyMesh: GpuMesh
  private lateinit var rodMesh: GpuMesh
  private lateinit var hoodSpineMesh: GpuMesh
  private lateinit var hoodSkirtMesh: GpuMesh
  private lateinit var endCapMesh: GpuMesh
  private lateinit var grilleBarMesh: GpuMesh
  private lateinit var tubeMesh: GpuMesh
  private lateinit var haloMesh: GpuMesh
  private lateinit var shaftMesh: GpuMesh

  private lateinit var bulkheadBaseMesh: GpuMesh
  private lateinit var bulkheadDomeMesh: GpuMesh
  private lateinit var bulkheadCageMesh: GpuMesh
  private lateinit var beaconHousingMesh: GpuMesh
  private lateinit var beaconDomeMesh: GpuMesh

  private lateinit var signMesh: GpuMesh
  private lateinit var deskMesh: GpuMesh
  private lateinit var crtMesh: GpuMesh
  private lateinit var archTopMesh: GpuMesh
  private lateinit var bedFrameMesh: GpuMesh
  private lateinit var bedMattressMesh: GpuMesh
  private lateinit var autopsyMesh: GpuMesh
  private lateinit var tankGlassMesh: GpuMesh
  private lateinit var specimenMesh: GpuMesh
  private lateinit var rackMesh: GpuMesh
  private lateinit var rackLedMesh: GpuMesh
  private lateinit var termConsoleMesh: GpuMesh
  private lateinit var termScreenMesh: GpuMesh
  private lateinit var turbineMesh: GpuMesh

  private lateinit var jambMesh: GpuMesh
  private lateinit var transomMesh: GpuMesh
  private lateinit var readerBoxMesh: GpuMesh
  private lateinit var readerLedMesh: GpuMesh
  private lateinit var doorLeafMesh: GpuMesh

  private lateinit var lockerBackMesh: GpuMesh
  private lateinit var lockerSideMesh: GpuMesh
  private lateinit var lockerCapMesh: GpuMesh
  private lateinit var lockerFrontMesh: GpuMesh

  private lateinit var loreBoxMesh: GpuMesh
  private lateinit var panelBoxMesh: GpuMesh
  private lateinit var fuseSlotMesh: GpuMesh
  private lateinit var fuseItemMesh: GpuMesh
  private lateinit var clueMesh: GpuMesh
  private lateinit var keycardMesh: GpuMesh
  private lateinit var supplyBattMesh: GpuMesh
  private lateinit var supplyTaserMesh: GpuMesh
  private lateinit var supplyMedMesh: GpuMesh
  private lateinit var supplyPillMesh: GpuMesh
  private lateinit var decalPlaneMesh: GpuMesh
  private lateinit var dustQuadMesh: GpuMesh

  // Pre-generated per-entity textures
  private val signTextures = ArrayList<GlTexture>()
  private val doorLeafTextures = ArrayList<GlTexture>()
  private val clueTextures = ArrayList<GlTexture>()
  private val keycardTextures = ArrayList<GlTexture>()
  private val decalTextures = ArrayList<GlTexture>()

  private val wallCells = ArrayList<WorldXZ>(220)
  private val airlockCells = ArrayList<WorldXZ>(2)

  fun initGlResources(settings: GraphicsSettings) {
    meshes.disposeAll()
    textures.disposeAll()
    shader.program.invalidateGl()
    postFx.invalidateGl()

    val lowMem = settings.preset == GraphicsQualityPreset.PERFORMANCE || settings.preset == GraphicsQualityPreset.LOW
    lowMemoryMode = lowMem
    pack = try {
      ProceduralTextures.createBunkerPack(textures, lowMem, settings.anisotropy)
    } catch (_: OutOfMemoryError) {
      textures.disposeAll()
      ProceduralTextures.createBunkerPack(textures, lowMemoryMode = true, anisotropy = 1)
    }

    val totalW = StationMap.GRID_COLS * StationMap.CELL_SIZE
    val totalH = StationMap.GRID_ROWS * StationMap.CELL_SIZE

    floorPlaneMesh = meshes.track(MeshBuilders.createPlane(totalW, totalH, 22f, 21f))
    wallBoxMesh = meshes.track(MeshBuilders.createBox(StationMap.CELL_SIZE, StationMap.WALL_HEIGHT, StationMap.CELL_SIZE))
    airlockDoorMesh = meshes.track(MeshBuilders.createBox(StationMap.CELL_SIZE, StationMap.WALL_HEIGHT, 0.5f))
    stainPlaneMesh = meshes.track(MeshBuilders.createPlane(2.4f, 2.4f))
    puddleDiscMesh = meshes.track(MeshBuilders.createCircle(1.0f, 18))
    trussMesh = meshes.track(MeshBuilders.createBox(totalW - 6f, 0.34f, 0.32f))
    pipeMesh = meshes.track(MeshBuilders.createCylinder(0.11f, 0.11f, totalW - 6f, 10))

    canopyMesh = meshes.track(MeshBuilders.createBox(0.28f, 0.06f, 0.92f))
    rodMesh = meshes.track(MeshBuilders.createCylinder(0.02f, 0.02f, 0.44f, 6))
    hoodSpineMesh = meshes.track(MeshBuilders.createBox(1.66f, 0.06f, 0.44f))
    hoodSkirtMesh = meshes.track(MeshBuilders.createBox(1.66f, 0.14f, 0.035f))
    endCapMesh = meshes.track(MeshBuilders.createBox(0.07f, 0.16f, 0.46f))
    grilleBarMesh = meshes.track(MeshBuilders.createBox(0.025f, 0.025f, 0.42f))
    tubeMesh = meshes.track(MeshBuilders.createCylinder(0.032f, 0.032f, 1.5f, 8))
    haloMesh = meshes.track(MeshBuilders.createPlane(1f, 1f))
    shaftMesh = meshes.track(MeshBuilders.createCylinder(0.45f, 1.35f, 2.9f, 14, openEnded = true))

    bulkheadBaseMesh = meshes.track(MeshBuilders.createBox(0.32f, 0.46f, 0.08f))
    bulkheadDomeMesh = meshes.track(MeshBuilders.createSphere(0.13f, 8, 12))
    bulkheadCageMesh = meshes.track(MeshBuilders.createTorus(0.14f, 0.014f, 6, 12))
    beaconHousingMesh = meshes.track(MeshBuilders.createCylinder(0.14f, 0.18f, 0.12f, 10))
    beaconDomeMesh = meshes.track(MeshBuilders.createSphere(0.12f, 8, 10))

    signMesh = meshes.track(MeshBuilders.createPlane(1.9f, 0.48f))
    deskMesh = meshes.track(MeshBuilders.createBox(1.9f, 0.9f, 0.85f))
    crtMesh = meshes.track(MeshBuilders.createBox(0.54f, 0.4f, 0.34f))
    archTopMesh = meshes.track(MeshBuilders.createBox(0.45f, 0.36f, 4.6f))
    bedFrameMesh = meshes.track(MeshBuilders.createBox(1.8f, 0.14f, 0.85f))
    bedMattressMesh = meshes.track(MeshBuilders.createBox(1.7f, 0.16f, 0.78f))
    autopsyMesh = meshes.track(MeshBuilders.createBox(2.0f, 0.9f, 0.95f))
    tankGlassMesh = meshes.track(MeshBuilders.createCylinder(0.46f, 0.46f, 2.7f, 14))
    specimenMesh = meshes.track(MeshBuilders.createCapsule(0.16f, 0.9f, 5, 10))
    rackMesh = meshes.track(MeshBuilders.createBox(0.85f, 2.6f, 0.85f))
    rackLedMesh = meshes.track(MeshBuilders.createBox(0.52f, 0.09f, 0.05f))
    termConsoleMesh = meshes.track(MeshBuilders.createBox(1.45f, 1.25f, 0.68f))
    termScreenMesh = meshes.track(MeshBuilders.createPlane(1.25f, 0.62f))
    turbineMesh = meshes.track(MeshBuilders.createCylinder(0.68f, 0.68f, 2.0f, 14))

    jambMesh = meshes.track(MeshBuilders.createBox(1.38f, StationMap.WALL_HEIGHT, 0.62f))
    transomMesh = meshes.track(MeshBuilders.createBox(2.88f, StationMap.WALL_HEIGHT - 2.95f, 0.62f))
    readerBoxMesh = meshes.track(MeshBuilders.createBox(0.18f, 0.30f, 0.05f))
    readerLedMesh = meshes.track(MeshBuilders.createBox(0.12f, 0.05f, 0.06f))
    doorLeafMesh = meshes.track(MeshBuilders.createBox(1.41f, 2.94f, 0.14f))

    lockerBackMesh = meshes.track(MeshBuilders.createBox(0.90f, 2.25f, 0.06f))
    lockerSideMesh = meshes.track(MeshBuilders.createBox(0.06f, 2.25f, 0.82f))
    lockerCapMesh = meshes.track(MeshBuilders.createBox(0.90f, 0.06f, 0.82f))
    lockerFrontMesh = meshes.track(MeshBuilders.createBox(0.84f, 2.18f, 0.05f))

    loreBoxMesh = meshes.track(MeshBuilders.createBox(0.38f, 0.15f, 0.26f))
    panelBoxMesh = meshes.track(MeshBuilders.createBox(1.1f, 1.55f, 0.48f))
    fuseSlotMesh = meshes.track(MeshBuilders.createBox(0.2f, 0.42f, 0.16f))
    fuseItemMesh = meshes.track(MeshBuilders.createCylinder(0.15f, 0.15f, 0.58f, 12))
    clueMesh = meshes.track(MeshBuilders.createPlane(0.76f, 0.76f))
    keycardMesh = meshes.track(MeshBuilders.createBox(0.32f, 0.025f, 0.20f))
    supplyBattMesh = meshes.track(MeshBuilders.createCylinder(0.11f, 0.11f, 0.42f, 10))
    supplyTaserMesh = meshes.track(MeshBuilders.createCylinder(0.09f, 0.14f, 0.36f, 6))
    supplyMedMesh = meshes.track(MeshBuilders.createBox(0.46f, 0.26f, 0.34f))
    supplyPillMesh = meshes.track(MeshBuilders.createBox(0.34f, 0.28f, 0.34f))
    decalPlaneMesh = meshes.track(MeshBuilders.createPlane(2.1f, 1.05f))
    dustQuadMesh = meshes.track(MeshBuilders.createPlane(0.11f, 0.11f))

    wallCells.clear()
    airlockCells.clear()
    for (gz in 0 until StationMap.GRID_ROWS) {
      for (gx in 0 until StationMap.GRID_COLS) {
        when (StationMap.STATION_GRID[gz][gx]) {
          1 -> wallCells.add(StationMap.gridToWorld(gx, gz))
          3 -> airlockCells.add(StationMap.gridToWorld(gx, gz))
        }
      }
    }

    signTextures.clear()
    for (s in state.roomSigns) {
      signTextures.add(textures.track(GlTexture(ProceduralTextures.createRoomSignBitmap(s.title, s.accentHex), repeat = false, anisotropyLevel = 1)))
    }
    doorLeafTextures.clear()
    for (d in state.doors) {
      doorLeafTextures.add(textures.track(GlTexture(ProceduralTextures.createDoorBitmap(d.title, d.accentHex, d.reqKeycard), repeat = false, anisotropyLevel = settings.anisotropy)))
    }
    clueTextures.clear()
    for (c in state.clueItems) {
      clueTextures.add(textures.track(GlTexture(ProceduralTextures.createNoteBitmap(c.slotIndex, c.digit), repeat = false, anisotropyLevel = 1)))
    }
    keycardTextures.clear()
    for (k in state.keycards) {
      keycardTextures.add(textures.track(GlTexture(ProceduralTextures.createKeycardBitmap(k.level, k.colorHex), repeat = false, anisotropyLevel = 1)))
    }
    decalTextures.clear()
    for (dc in state.wallDecals) {
      decalTextures.add(textures.track(GlTexture(ProceduralTextures.createGraffitiBitmap(dc.mainText, dc.subText, dc.isUv), repeat = false, anisotropyLevel = 1)))
    }
  }

  /**
   * Renders the full station geometry and lighting, plus optional overlay callback for
   * entities/particles/cinematic props added in Bölüm 2+.
   */
  fun renderFrame(
    screenW: Int,
    screenH: Int,
    timeSec: Float,
    cam: CameraRenderState,
    settings: GraphicsSettings,
    extraPointLights: List<DynamicPointLight> = emptyList(),
    onDrawExtraOpaque: ((BunkerWorldShader, FloatArray) -> Unit)? = null,
    onDrawExtraTransparent: ((BunkerWorldShader, FloatArray) -> Unit)? = null,
  ) {
    val texPack = pack ?: return
    val usePostFx = settings.preset != GraphicsQualityPreset.PERFORMANCE &&
      (settings.bloomEnabled || settings.sharpenAndChromaticEnabled || settings.filmGrainEnabled)

    val renderW = (screenW * settings.resolutionScale).toInt().coerceAtLeast(160)
    val renderH = (screenH * settings.resolutionScale).toInt().coerceAtLeast(100)

    val activePostFx = usePostFx && postFx.ensureTarget(renderW, renderH)

    if (activePostFx) {
      postFx.bindForScenePass()
    } else {
      GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
      GLES30.glViewport(0, 0, screenW, screenH)
    }

    GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    GLES30.glClearColor(0.004f, 0.006f, 0.009f, 1f)
    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

    val aspect = screenW.toFloat() / screenH.coerceAtLeast(1)
    GlMath.setPerspective(projMat, cam.fovDeg, aspect, 0.08f, 68f)
    GlMath.setLookAt(
      viewMat,
      cam.pos.x, cam.pos.y, cam.pos.z,
      cam.pos.x + cam.forward.x, cam.pos.y + cam.forward.y, cam.pos.z + cam.forward.z,
    )
    Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)

    gatherNearestLights(timeSec, cam.pos, extraPointLights)

    val prog = shader.program
    prog.use()
    prog.setMat4("uViewProj", viewProjMat)
    prog.setVec3("uCameraPos", cam.pos.x, cam.pos.y, cam.pos.z)
    prog.setVec3("uAmbientSky", 0.032f, 0.044f, 0.056f)
    prog.setVec3("uAmbientGround", 0.012f, 0.016f, 0.020f)
    prog.setVec3("uFogColor", 0.004f, 0.007f, 0.010f)
    prog.setFloat("uFogDensity", if (settings.preset == GraphicsQualityPreset.PERFORMANCE) 0.095f else 0.076f)
    prog.setFloat("uExposure", settings.exposure * 0.85f)

    // Bind flashlight cookie on texture unit 2
    texPack.flashlightCookieTex.bind(2)
    prog.setInt("uFlashCookieMap", 2)
    prog.setInt("uHasFlashCookie", 1)
    prog.setVec3("uFlashPos", cam.pos.x, cam.pos.y - 0.06f, cam.pos.z)
    prog.setVec3("uFlashDir", cam.forward.x, cam.forward.y, cam.forward.z)
    prog.setVec3("uFlashRight", cam.right.x, cam.right.y, cam.right.z)
    prog.setVec3("uFlashUp", cam.up.x, cam.up.y, cam.up.z)
    if (cam.uvMode) {
      prog.setVec3("uFlashColor", 0.65f, 0.38f, 1.0f)
      prog.setInt("uFlashUvMode", 1)
    } else {
      prog.setVec3("uFlashColor", 1.0f, 0.94f, 0.84f)
      prog.setInt("uFlashUvMode", 0)
    }
    prog.setFloat("uFlashIntensity", if (cam.flashlightOn) cam.flashlightIntensity else 0f)
    prog.setFloat("uFlashCosInner", 0.90f)
    prog.setFloat("uFlashCosOuter", 0.68f)
    prog.setFloat("uFlashRange", 26f)

    // Bind dynamic point lights
    val lightCount = activeLights.size.coerceAtMost(BunkerWorldShader.MAX_POINT_LIGHTS)
    for (i in 0 until lightCount) {
      val l = activeLights[i]
      pointPosArr[i * 3] = l.x
      pointPosArr[i * 3 + 1] = l.y
      pointPosArr[i * 3 + 2] = l.z
      pointColArr[i * 3] = l.r * l.intensity * 0.25f
      pointColArr[i * 3 + 1] = l.g * l.intensity * 0.25f
      pointColArr[i * 3 + 2] = l.b * l.intensity * 0.25f
      pointRangeArr[i] = l.range
    }
    shader.setPointLights(pointPosArr, pointColArr, pointRangeArr, lightCount)

    prog.setInt("uDiffuseMap", 0)
    prog.setInt("uNormalMap", 1)
    prog.setFloat("uUvClue", 0f)

    drawOpaqueWorld(timeSec, texPack, settings)
    onDrawExtraOpaque?.invoke(shader, viewProjMat)

    // Transparent pass (decals, puddles, dust, volumetric shafts, halos)
    GLES30.glEnable(GLES30.GL_BLEND)
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
    GLES30.glDepthMask(false)
    drawTransparentWorld(timeSec, cam, texPack, settings)
    onDrawExtraTransparent?.invoke(shader, viewProjMat)
    GLES30.glDepthMask(true)
    GLES30.glDisable(GLES30.GL_BLEND)

    if (activePostFx) {
      val vig = 0.30f + (1f - cam.sanityRatio) * 0.42f
      postFx.renderToScreen(
        screenW = screenW,
        screenH = screenH,
        timeSec = timeSec,
        bloomStrength = if (settings.bloomEnabled) 0.42f else 0f,
        chromaticAmount = if (settings.sharpenAndChromaticEnabled) 0.0038f else 0f,
        grainAmount = if (settings.filmGrainEnabled) 0.032f else 0f,
        vignetteStrength = vig,
        damageFlash = cam.damageFlash,
      )
    }
  }

  private fun gatherNearestLights(
    timeSec: Float,
    camPos: Vec3,
    extra: List<DynamicPointLight>,
  ) {
    activeLights.clear()
    for (rl in state.roomLights) {
      var intens = rl.intensity
      if (rl.flicker) {
        val f = sin(timeSec * 14f + rl.phase) * sin(timeSec * 31f + rl.phase * 0.5f)
        if (f > 0.52f) intens *= 0.14f
      }
      val c = Color3.fromHex(rl.colorHex)
      activeLights.add(DynamicPointLight(rl.x, StationMap.WALL_HEIGHT - 0.62f, rl.z, c.r, c.g, c.b, intens, rl.range))
    }
    for (bh in state.bulkheads) {
      var intens = bh.intensity
      if (bh.flicker) {
        val f = sin(timeSec * 18f + bh.phase)
        if (f > 0.6f) intens *= 0.18f
      }
      val c = Color3.fromHex(bh.colorHex)
      activeLights.add(DynamicPointLight(bh.x, bh.y, bh.z, c.r, c.g, c.b, intens, 6.4f))
    }
    for (k in state.keycards) {
      if (!k.collected) {
        val c = Color3.fromHex(k.colorHex)
        activeLights.add(DynamicPointLight(k.x, k.y + 0.18f, k.z, c.r, c.g, c.b, 1.75f, 4.8f))
      }
    }
    for (f in state.fuseItems) {
      if (!f.collected) {
        activeLights.add(DynamicPointLight(f.x, 0.85f, f.z, 1f, 0.70f, 0f, 1.9f, 5.0f))
      }
    }
    if (state.serverActive) {
      for (b in state.alarmBeacons) {
        val pulse = 0.5f + 0.5f * sin(timeSec * 8f)
        activeLights.add(DynamicPointLight(b.cx, StationMap.WALL_HEIGHT - 0.35f, b.cz, 1f, 0.12f, 0.12f, 4.2f * pulse, 15f))
      }
    }
    activeLights.addAll(extra)
    activeLights.sortBy { l ->
      val dx = l.x - camPos.x
      val dy = l.y - camPos.y
      val dz = l.z - camPos.z
      dx * dx + dy * dy + dz * dz
    }
  }

  fun setMaterial(
    diffuse: GlTexture? = null,
    normal: GlTexture? = null,
    baseColorHex: Int = 0xFFFFFF,
    alpha: Float = 1f,
    emissiveHex: Int = 0x000000,
    emissiveIntensity: Float = 0f,
    metallic: Float = 0.25f,
    roughness: Float = 0.7f,
    uvRepeatX: Float = 1f,
    uvRepeatY: Float = 1f,
    unlit: Boolean = false,
    uvClue: Boolean = false,
  ) {
    val p = shader.program
    if (diffuse != null) {
      diffuse.bind(0)
      p.setInt("uHasDiffuse", 1)
    } else {
      p.setInt("uHasDiffuse", 0)
    }
    if (normal != null) {
      normal.bind(1)
      p.setInt("uHasNormal", 1)
      p.setFloat("uNormalStrength", 1.25f)
    } else {
      p.setInt("uHasNormal", 0)
    }
    val bc = Color3.fromHex(baseColorHex)
    val ec = Color3.fromHex(emissiveHex)
    p.setVec4("uBaseColor", bc.r, bc.g, bc.b, alpha)
    p.setVec3("uEmissiveColor", ec.r, ec.g, ec.b)
    p.setFloat("uEmissiveIntensity", emissiveIntensity)
    p.setFloat("uMetallic", metallic)
    p.setFloat("uRoughness", roughness)
    p.setVec2("uUvRepeat", uvRepeatX, uvRepeatY)
    p.setInt("uUnlit", if (unlit) 1 else 0)
    p.setFloat("uUvClue", if (uvClue) 1f else 0f)
  }

  fun drawMesh(mesh: GpuMesh) {
    shader.program.setMat4("uModel", stack.current)
    mesh.draw()
  }

  private fun drawOpaqueWorld(timeSec: Float, texPack: BunkerTexturePack, settings: GraphicsSettings) {
    val useNormals = settings.preset != GraphicsQualityPreset.PERFORMANCE

    // 1. Floor & Ceiling
    setMaterial(
      diffuse = texPack.floorTex,
      normal = if (useNormals) texPack.floorNormalTex else null,
      metallic = 0.30f,
      roughness = 0.65f,
    )
    stack.push()
    stack.rotateX(-GlMath.HALF_PI)
    drawMesh(floorPlaneMesh)
    stack.pop()

    setMaterial(
      diffuse = texPack.ceilTex,
      normal = if (useNormals) texPack.ceilNormalTex else null,
      metallic = 0.45f,
      roughness = 0.68f,
    )
    stack.push()
    stack.translate(0f, StationMap.WALL_HEIGHT, 0f)
    stack.rotateX(GlMath.HALF_PI)
    drawMesh(floorPlaneMesh)
    stack.pop()

    // 2. Riveted Bunker Walls
    setMaterial(
      diffuse = texPack.wallTex,
      normal = if (useNormals) texPack.wallNormalTex else null,
      metallic = 0.42f,
      roughness = 0.68f,
    )
    for (wc in wallCells) {
      stack.push()
      stack.translate(wc.x, StationMap.WALL_HEIGHT * 0.5f, wc.z)
      drawMesh(wallBoxMesh)
      stack.pop()
    }

    // 3. Airlock Blast Gates
    val airlockColor = if (state.serverActive) 0x388e3c else 0x5c1f1f
    val airlockEmissive = if (state.serverActive) 0x1b5e20 else 0x701414
    setMaterial(
      baseColorHex = airlockColor,
      emissiveHex = airlockEmissive,
      emissiveIntensity = 1.0f,
      metallic = 0.85f,
      roughness = 0.28f,
    )
    val liftY = state.airlockProgress * 3.8f
    for (ac in airlockCells) {
      stack.push()
      stack.translate(ac.x, StationMap.WALL_HEIGHT * 0.5f + liftY, ac.z)
      drawMesh(airlockDoorMesh)
      stack.pop()
    }

    // 4. Overhead Steel Trusses & Pipes
    setMaterial(baseColorHex = 0x394752, metallic = 0.85f, roughness = 0.28f)
    val trussZs = floatArrayOf(2f, 4f, 6f, 8.5f, 13f, 17f)
    for (gz in trussZs) {
      val p = StationMap.gridToWorld(10.5f, gz)
      stack.push()
      stack.translate(0f, StationMap.WALL_HEIGHT - 0.17f, p.z)
      drawMesh(trussMesh)
      stack.pop()
    }
    val p8 = StationMap.gridToWorld(10.5f, 8.5f)
    for (sign in floatArrayOf(-1f, 1f)) {
      stack.push()
      stack.translate(0f, StationMap.WALL_HEIGHT - 0.45f, p8.z + sign * 0.9f)
      stack.rotateZ(GlMath.HALF_PI)
      drawMesh(pipeMesh)
      stack.pop()
    }

    // 5. Suspended Industrial Troffers
    state.roomLights.forEachIndexed { idx, cfg ->
      stack.push()
      stack.translate(cfg.x, StationMap.WALL_HEIGHT, cfg.z)
      stack.rotateY(cfg.rotY)

      setMaterial(baseColorHex = 0x1e262d, metallic = 0.86f, roughness = 0.28f)
      stack.push()
      stack.translate(0f, -0.03f, 0f)
      drawMesh(canopyMesh)
      stack.pop()

      setMaterial(baseColorHex = 0x455460, metallic = 0.88f, roughness = 0.25f)
      stack.push(); stack.translate(-0.62f, -0.22f, 0f); drawMesh(rodMesh); stack.pop()
      stack.push(); stack.translate(0.62f, -0.22f, 0f); drawMesh(rodMesh); stack.pop()

      // Hood
      stack.push()
      stack.translate(0f, -0.44f, 0f)
      if (cfg.flicker) stack.rotateZ(if (idx % 2 == 0) 0.068f else -0.058f)

      setMaterial(baseColorHex = 0x1e262d, metallic = 0.86f, roughness = 0.28f)
      stack.push(); stack.translate(0f, 0.04f, 0f); drawMesh(hoodSpineMesh); stack.pop()
      stack.push(); stack.translate(0f, -0.02f, 0.24f); stack.rotateX(-0.44f); drawMesh(hoodSkirtMesh); stack.pop()
      stack.push(); stack.translate(0f, -0.02f, -0.24f); stack.rotateX(0.44f); drawMesh(hoodSkirtMesh); stack.pop()
      stack.push(); stack.translate(-0.80f, -0.02f, 0f); drawMesh(endCapMesh); stack.pop()
      stack.push(); stack.translate(0.80f, -0.02f, 0f); drawMesh(endCapMesh); stack.pop()

      setMaterial(baseColorHex = 0x455460, metallic = 0.88f, roughness = 0.25f)
      for (bx in floatArrayOf(-0.45f, -0.15f, 0.15f, 0.45f)) {
        stack.push(); stack.translate(bx, -0.085f, 0f); drawMesh(grilleBarMesh); stack.pop()
      }

      var tubeGlow = 1.6f
      if (cfg.flicker && sin(timeSec * 14f + cfg.phase) > 0.55f) tubeGlow = 0.2f
      setMaterial(baseColorHex = 0xffffff, emissiveHex = cfg.colorHex, emissiveIntensity = tubeGlow, unlit = true)
      stack.push(); stack.translate(0f, -0.035f, 0.09f); stack.rotateZ(GlMath.HALF_PI); drawMesh(tubeMesh); stack.pop()

      setMaterial(baseColorHex = 0x3b444b, emissiveHex = cfg.colorHex, emissiveIntensity = if (cfg.flicker) 0.22f else tubeGlow, unlit = !cfg.flicker)
      stack.push(); stack.translate(0f, -0.035f, -0.09f); stack.rotateZ(GlMath.HALF_PI); drawMesh(tubeMesh); stack.pop()

      stack.pop()
      stack.pop()
    }

    // 6. Wall Bulkheads & Alarm Beacons
    for (bh in state.bulkheads) {
      stack.push()
      stack.translate(bh.x, bh.y, bh.z)
      stack.rotateY(bh.rotY)
      setMaterial(baseColorHex = 0x1e262d, metallic = 0.86f, roughness = 0.28f)
      drawMesh(bulkheadBaseMesh)

      val glow = if (bh.flicker && sin(timeSec * 18f + bh.phase) > 0.6f) 0.25f else 1.7f
      setMaterial(baseColorHex = 0xffffff, emissiveHex = bh.colorHex, emissiveIntensity = glow, unlit = true)
      stack.push(); stack.translate(0f, 0f, 0.05f); stack.scale(0.85f, 1.35f, 0.55f); drawMesh(bulkheadDomeMesh); stack.pop()

      setMaterial(baseColorHex = 0x455460, metallic = 0.88f, roughness = 0.25f)
      stack.push(); stack.translate(0f, 0f, 0.08f); stack.scale(0.9f, 1.38f, 1f); drawMesh(bulkheadCageMesh); stack.pop()
      stack.pop()
    }

    for (b in state.alarmBeacons) {
      setMaterial(baseColorHex = 0x1e262d, metallic = 0.86f, roughness = 0.28f)
      stack.push(); stack.translate(b.cx, StationMap.WALL_HEIGHT - 0.06f, b.cz); drawMesh(beaconHousingMesh); stack.pop()

      val strobe = if (state.serverActive) 0.6f + 1.4f * (0.5f + 0.5f * sin(timeSec * 8f)) else 0.35f
      setMaterial(baseColorHex = 0x3b0808, emissiveHex = 0xff1e1e, emissiveIntensity = strobe, unlit = state.serverActive)
      stack.push(); stack.translate(b.cx, StationMap.WALL_HEIGHT - 0.16f, b.cz); drawMesh(beaconDomeMesh); stack.pop()
    }

    // 7. Room Signage Plaques
    state.roomSigns.forEachIndexed { idx, s ->
      setMaterial(diffuse = signTextures.getOrNull(idx), unlit = true)
      stack.push()
      stack.translate(s.x, 3.45f, s.z)
      stack.rotateY(s.rotY)
      drawMesh(signMesh)
      stack.pop()
    }

    // 8. Rich Room Props (Security Desk, Archway, Beds, Autopsy, Tank, Racks, Terminal, Generator Turbine)
    setMaterial(baseColorHex = 0x5c6d7a, metallic = 0.85f, roughness = 0.24f)
    stack.push(); stack.translate(state.secDeskPos.x, 0.45f, state.secDeskPos.z); drawMesh(deskMesh); stack.pop()
    setMaterial(baseColorHex = 0x162026, emissiveHex = 0x22cc66, emissiveIntensity = 1.2f)
    stack.push(); stack.translate(state.secDeskPos.x - 0.38f, 1.1f, state.secDeskPos.z); drawMesh(crtMesh); stack.pop()
    stack.push(); stack.translate(state.secDeskPos.x + 0.38f, 1.1f, state.secDeskPos.z); drawMesh(crtMesh); stack.pop()

    setMaterial(baseColorHex = 0x5c6d7a, metallic = 0.85f, roughness = 0.24f)
    stack.push(); stack.translate(state.archPos.x, 3.6f, state.archPos.z); drawMesh(archTopMesh); stack.pop()

    for (bp in state.hospitalBedPositions) {
      stack.push()
      stack.translate(bp.x, 0f, bp.z)
      stack.rotateY(0.2f)
      setMaterial(baseColorHex = 0x5c6d7a, metallic = 0.85f, roughness = 0.24f)
      stack.push(); stack.translate(0f, 0.55f, 0f); drawMesh(bedFrameMesh); stack.pop()
      setMaterial(baseColorHex = 0x919b96, metallic = 0.1f, roughness = 0.85f)
      stack.push(); stack.translate(0f, 0.70f, 0f); drawMesh(bedMattressMesh); stack.pop()
      stack.pop()
    }

    setMaterial(baseColorHex = 0x5c6d7a, metallic = 0.85f, roughness = 0.24f)
    stack.push(); stack.translate(state.morgTablePos.x, 0.45f, state.morgTablePos.z); drawMesh(autopsyMesh); stack.pop()

    // Bio-containment specimen core
    setMaterial(baseColorHex = 0x0e2418, roughness = 0.7f)
    stack.push()
    stack.translate(state.bioTankPos.x - 0.65f, 1.5f + sin(timeSec * 1.4f) * 0.08f, state.bioTankPos.z)
    drawMesh(specimenMesh)
    stack.pop()

    // Server racks & LEDs + Main Terminal
    state.serverRackPositions.forEachIndexed { idx, rp ->
      setMaterial(baseColorHex = 0x1e262d, metallic = 0.86f, roughness = 0.26f)
      stack.push(); stack.translate(rp.x, 1.3f, rp.z); drawMesh(rackMesh); stack.pop()

      val ledHex = if (idx == 0 || state.serverActive) 0x39ff88 else 0xe53935
      setMaterial(baseColorHex = ledHex, emissiveHex = ledHex, emissiveIntensity = 1.4f, unlit = true)
      stack.push(); stack.translate(rp.x, 1.95f, rp.z + 0.44f); drawMesh(rackLedMesh); stack.pop()
    }

    setMaterial(baseColorHex = 0x24303a, metallic = 0.82f, roughness = 0.28f)
    stack.push(); stack.translate(state.serverTerminalPos.x, 0.625f, state.serverTerminalPos.z); drawMesh(termConsoleMesh); stack.pop()
    val termTex = if (state.serverActive) texPack.termActiveTex else texPack.termIdleTex
    setMaterial(diffuse = termTex, unlit = true)
    stack.push(); stack.translate(state.serverTerminalPos.x, 1.56f, state.serverTerminalPos.z + 0.16f); drawMesh(termScreenMesh); stack.pop()

    // Generator Turbine (rotates faster when fuses installed / active)
    val spinAngle = timeSec * (0.4f + state.fusesInstalled * 1.6f)
    setMaterial(baseColorHex = 0x5c6d7a, metallic = 0.85f, roughness = 0.24f)
    stack.push()
    stack.translate(state.genTurbinePos.x, 1.05f, state.genTurbinePos.z)
    stack.rotateZ(GlMath.HALF_PI)
    stack.rotateY(spinAngle)
    drawMesh(turbineMesh)
    stack.pop()

    // Main Fuse Panel
    setMaterial(baseColorHex = 0x34444e, metallic = 0.82f, roughness = 0.3f)
    stack.push(); stack.translate(state.panelPos.x, 1.5f, state.panelPos.z); drawMesh(panelBoxMesh); stack.pop()
    for (i in 0 until 3) {
      val installed = i < state.fusesInstalled
      val col = if (installed) 0x39ff88 else 0xe53935
      setMaterial(baseColorHex = 0x111111, emissiveHex = col, emissiveIntensity = 1.5f, unlit = true)
      stack.push()
      stack.translate(state.panelPos.x + (i - 1) * 0.28f, 1.62f, state.panelPos.z + 0.26f)
      drawMesh(fuseSlotMesh)
      stack.pop()
    }

    // 9. Hinged Double-Leaf Armored Security Doors
    state.doors.forEachIndexed { idx, d ->
      stack.push()
      stack.translate(d.x, 0f, d.z)
      stack.rotateY(d.rotY)

      setMaterial(baseColorHex = 0x222c34, metallic = 0.86f, roughness = 0.28f)
      stack.push(); stack.translate(-2.11f, StationMap.WALL_HEIGHT * 0.5f, 0f); drawMesh(jambMesh); stack.pop()
      stack.push(); stack.translate(2.11f, StationMap.WALL_HEIGHT * 0.5f, 0f); drawMesh(jambMesh); stack.pop()
      stack.push(); stack.translate(0f, 2.95f + (StationMap.WALL_HEIGHT - 2.95f) * 0.5f, 0f); drawMesh(transomMesh); stack.pop()

      val ledHex = when {
        d.unlocked -> 0x39ff88
        d.reqKeycard == 1 -> 0x29b6f6
        else -> 0xff3b30
      }
      for (zOff in floatArrayOf(-0.33f, 0.33f)) {
        setMaterial(baseColorHex = 0x222c34, metallic = 0.86f, roughness = 0.28f)
        stack.push(); stack.translate(1.58f, 1.38f, zOff); drawMesh(readerBoxMesh); stack.pop()
        setMaterial(baseColorHex = ledHex, emissiveHex = ledHex, emissiveIntensity = 1.4f, unlit = true)
        stack.push(); stack.translate(1.58f, 1.48f, zOff); drawMesh(readerLedMesh); stack.pop()
      }

      val swingAngle = d.openProgress * 1.42f
      setMaterial(
        diffuse = doorLeafTextures.getOrNull(idx),
        normal = if (useNormals) texPack.doorNormalTex else null,
        metallic = 0.78f,
        roughness = 0.34f,
      )
      // Left hinged leaf
      stack.push()
      stack.translate(-1.42f, 1.47f, 0f)
      stack.rotateY(-swingAngle)
      stack.translate(0.705f, 0f, 0f)
      drawMesh(doorLeafMesh)
      stack.pop()
      // Right hinged leaf
      stack.push()
      stack.translate(1.42f, 1.47f, 0f)
      stack.rotateY(swingAngle)
      stack.translate(-0.705f, 0f, 0f)
      drawMesh(doorLeafMesh)
      stack.pop()

      stack.pop()
    }

    // 10. Interactive Lockers
    for (lk in state.lockers) {
      stack.push()
      stack.translate(lk.x, 0f, lk.z)
      stack.rotateY(lk.yaw)

      setMaterial(baseColorHex = 0x10161b, metallic = 0.5f, roughness = 0.78f)
      stack.push(); stack.translate(0f, 1.125f, -0.38f); drawMesh(lockerBackMesh); stack.pop()
      stack.push(); stack.translate(-0.42f, 1.125f, 0f); drawMesh(lockerSideMesh); stack.pop()
      stack.push(); stack.translate(0.42f, 1.125f, 0f); drawMesh(lockerSideMesh); stack.pop()
      stack.push(); stack.translate(0f, 2.22f, 0f); drawMesh(lockerCapMesh); stack.pop()

      setMaterial(diffuse = texPack.lockerTex, metallic = 0.72f, roughness = 0.32f)
      stack.push()
      stack.translate(-0.42f, 1.12f, 0.40f)
      stack.rotateY(-lk.openProgress * 1.5f)
      stack.translate(0.42f, 0f, 0f)
      drawMesh(lockerFrontMesh)
      stack.pop()

      stack.pop()
    }

    // 11. Collectibles (Lore Boxes, Fuses, Clue Notes, Keycards, Supplies)
    for (lore in state.loreItems) {
      if (lore.collected) continue
      setMaterial(baseColorHex = 0x00e5ff, emissiveHex = 0x00c8e8, emissiveIntensity = 1.5f, metallic = 0.5f)
      stack.push()
      stack.translate(lore.x, 0.96f + sin(timeSec * 2.2f) * 0.04f, lore.z)
      stack.rotateY(timeSec * 0.8f)
      drawMesh(loreBoxMesh)
      stack.pop()
    }

    for (fuse in state.fuseItems) {
      if (fuse.collected) continue
      setMaterial(baseColorHex = 0xffb300, emissiveHex = 0xff9800, emissiveIntensity = 1.5f, metallic = 0.65f, roughness = 0.25f)
      stack.push()
      stack.translate(fuse.x, 0.72f + sin(timeSec * 2.6f) * 0.05f, fuse.z)
      stack.rotateY(timeSec * 1.2f)
      stack.rotateZ(GlMath.HALF_PI)
      drawMesh(fuseItemMesh)
      stack.pop()
    }

    state.clueItems.forEachIndexed { idx, c ->
      if (c.discovered) return@forEachIndexed
      setMaterial(diffuse = clueTextures.getOrNull(idx), emissiveHex = 0x52462c, emissiveIntensity = 0.85f)
      stack.push()
      stack.translate(c.x, 1.35f, c.z)
      stack.rotateY(sin(timeSec * 1.1f + idx) * 0.25f)
      drawMesh(clueMesh)
      stack.pop()
    }

    state.keycards.forEachIndexed { idx, k ->
      if (k.collected) return@forEachIndexed
      setMaterial(diffuse = keycardTextures.getOrNull(idx), emissiveHex = k.colorHex, emissiveIntensity = 0.6f, metallic = 0.45f, roughness = 0.25f)
      stack.push()
      stack.translate(k.x, k.y + sin(timeSec * 2.8f + idx) * 0.04f, k.z)
      stack.rotateY(timeSec * 1.4f)
      drawMesh(keycardMesh)
      stack.pop()
    }

    for (s in state.supplyItems) {
      if (s.collected) continue
      val (col, emi, mesh) = when (s.type) {
        SupplyType.BATTERY -> Triple(0x39ff88, 0x26b863, supplyBattMesh)
        SupplyType.MEDKIT -> Triple(0xff5252, 0xc62828, supplyMedMesh)
        SupplyType.FLARE -> Triple(0xff6e40, 0xd84315, supplyBattMesh)
        SupplyType.TASER -> Triple(0x00e5ff, 0x0091ea, supplyTaserMesh)
        SupplyType.PILL -> Triple(0x64b5f6, 0x3888d4, supplyPillMesh)
      }
      setMaterial(baseColorHex = col, emissiveHex = emi, emissiveIntensity = 1.45f, roughness = 0.24f)
      stack.push()
      stack.translate(s.x, 0.62f + sin(timeSec * 2.4f + s.x) * 0.04f, s.z)
      stack.rotateY(timeSec * 1.1f)
      drawMesh(mesh)
      stack.pop()
    }
  }

  private fun drawTransparentWorld(
    timeSec: Float,
    cam: CameraRenderState,
    texPack: BunkerTexturePack,
    settings: GraphicsSettings,
  ) {
    // Blood Floor Stains
    setMaterial(diffuse = texPack.stainTex, alpha = 0.88f, unlit = false)
    for ((pos, rotZ) in state.stainPositions) {
      stack.push()
      stack.translate(pos.x, 0.015f, pos.z)
      stack.rotateX(-GlMath.HALF_PI)
      stack.rotateZ(rotZ)
      drawMesh(stainPlaneMesh)
      stack.pop()
    }

    // Wet Puddles
    setMaterial(
      baseColorHex = 0x0b141a,
      alpha = 0.58f,
      metallic = if (settings.reflectionsEnabled) 0.85f else 0.45f,
      roughness = 0.08f,
    )
    for (p in state.puddleZones) {
      stack.push()
      stack.translate(p.x, 0.01f, p.z)
      stack.rotateX(-GlMath.HALF_PI)
      stack.rotateZ(p.rotY)
      stack.scale(p.radius * 1.25f, p.radius * 0.82f, 1f)
      drawMesh(puddleDiscMesh)
      stack.pop()
    }

    // Bio-containment green tank cylinder
    setMaterial(
      baseColorHex = 0x2ecc71,
      alpha = 0.55f,
      emissiveHex = 0x1e8449,
      emissiveIntensity = 0.8f,
      roughness = 0.12f,
    )
    stack.push()
    stack.translate(state.bioTankPos.x - 0.65f, 1.45f, state.bioTankPos.z)
    drawMesh(tankGlassMesh)
    stack.pop()

    // Wall Blood Graffiti & UV Clues
    state.wallDecals.forEachIndexed { idx, dc ->
      setMaterial(
        diffuse = decalTextures.getOrNull(idx),
        alpha = if (dc.isUv) 0.95f else 0.88f,
        unlit = !dc.isUv,
        uvClue = dc.isUv,
      )
      stack.push()
      stack.translate(dc.x, dc.y, dc.z)
      stack.rotateY(dc.rotY)
      drawMesh(decalPlaneMesh)
      stack.pop()
    }

    // Additive Volumetric Ceiling Halos & Dust Motes
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)

    if (settings.volumetricBeamEnabled) {
      state.roomLights.forEachIndexed { idx, rl ->
        if (idx % 2 == 0 || !rl.flicker) {
          setMaterial(baseColorHex = rl.colorHex, alpha = 0.034f, unlit = true)
          stack.push()
          stack.translate(rl.x, StationMap.WALL_HEIGHT - 1.98f, rl.z)
          drawMesh(shaftMesh)
          stack.pop()
        }
        setMaterial(diffuse = texPack.haloTex, baseColorHex = rl.colorHex, alpha = 0.22f, unlit = true)
        stack.push()
        stack.translate(rl.x, StationMap.WALL_HEIGHT - 0.50f, rl.z)
        stack.rotateY(GlMath.atan2Yaw(cam.pos.x - rl.x, cam.pos.z - rl.z))
        stack.scale(2.9f, 1.25f, 1f)
        drawMesh(haloMesh)
        stack.pop()
      }
    }

    // Floating dust motes (skipped on PERFORMANCE preset)
    if (settings.preset != GraphicsQualityPreset.PERFORMANCE) {
      setMaterial(diffuse = texPack.haloTex, baseColorHex = 0xdff5ea, alpha = 0.32f, unlit = true)
      val count = if (settings.preset == GraphicsQualityPreset.LOW) 45 else 110
      val dust = state.dustPositions
      for (i in 0 until count) {
        val dx = dust[i * 3]
        val dy = dust[i * 3 + 1] + sin(timeSec * 0.7f + i) * 0.12f
        val dz = dust[i * 3 + 2]
        // Only draw dust near player to stay super fast
        val dSq = (dx - cam.pos.x) * (dx - cam.pos.x) + (dz - cam.pos.z) * (dz - cam.pos.z)
        if (dSq > 144f) continue
        stack.push()
        stack.translate(dx, dy, dz)
        stack.rotateY(GlMath.atan2Yaw(cam.pos.x - dx, cam.pos.z - dz))
        drawMesh(dustQuadMesh)
        stack.pop()
      }
    }

    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
  }

  fun dispose() {
    meshes.disposeAll()
    textures.disposeAll()
    shader.dispose()
    postFx.dispose()
  }
}

/**
 * Standalone GLSurfaceView.Renderer wrapper ready for live station preview or driving from GameEngine.
 */
class BunkerGlRenderer(
  private val worldState: StationWorldState,
  var graphicsSettings: GraphicsSettings = GraphicsSettings(),
  private val hubState: ElevatorHubState? = null,
) : GLSurfaceView.Renderer {
  val worldRenderer = StationWorldRenderer(worldState)
  private val hubRenderer: ElevatorHubRenderer? = if (hubState != null) ElevatorHubRenderer(hubState, worldRenderer) else null
  val camera = CameraRenderState()

  private var surfaceW = 1280
  private var surfaceH = 720
  private var lastNanos = System.nanoTime()
  private var elapsedSec = 0f

  var onInitExtraGl: ((StationWorldRenderer) -> Unit)? = null
  var onUpdateFrame: ((dt: Float, elapsedSec: Float, renderer: BunkerGlRenderer) -> Unit)? = null
  var onDrawExtraOpaque: ((BunkerWorldShader, FloatArray) -> Unit)? = null
  var onDrawExtraTransparent: ((BunkerWorldShader, FloatArray) -> Unit)? = null
  var onError: ((String) -> Unit)? = null
  val frameExtraLights = ArrayList<DynamicPointLight>(16)

  @Volatile private var glReady = false
  @Volatile private var glFailed = false

  private fun reportGlFailure(phase: String, t: Throwable) {
    Log.e("BunkerGlRenderer", "GL error during $phase", t)
    if (!glFailed) {
      glFailed = true
      glReady = false
      val msg = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
      onError?.invoke("3D grafik motoru başlatılamadı ($phase): $msg")
    }
  }

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    try {
      glFailed = false
      if (hubRenderer != null) {
        hubRenderer.initGlResources(graphicsSettings)
      } else {
        worldRenderer.initGlResources(graphicsSettings)
      }
      onInitExtraGl?.invoke(worldRenderer)
      lastNanos = System.nanoTime()
      glReady = true
    } catch (t: Throwable) {
      reportGlFailure("onSurfaceCreated", t)
    }
  }

  override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
    surfaceW = width.coerceAtLeast(1)
    surfaceH = height.coerceAtLeast(1)
  }

  override fun onDrawFrame(gl: GL10?) {
    if (glFailed || !glReady) {
      runCatching {
        GLES30.glClearColor(0.02f, 0.03f, 0.04f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
      }
      return
    }
    try {
      val now = System.nanoTime()
      val dt = ((now - lastNanos) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.08f)
      lastNanos = now
      elapsedSec += dt

      frameExtraLights.clear()
      onUpdateFrame?.invoke(dt, elapsedSec, this)

      if (hubRenderer != null) {
        hubRenderer.renderFrame(
          screenW = surfaceW,
          screenH = surfaceH,
          timeSec = elapsedSec,
          cam = camera,
          settings = graphicsSettings,
          extraPointLights = frameExtraLights,
          onDrawExtraOpaque = onDrawExtraOpaque,
          onDrawExtraTransparent = onDrawExtraTransparent,
        )
      } else {
        worldRenderer.renderFrame(
          screenW = surfaceW,
          screenH = surfaceH,
          timeSec = elapsedSec,
          cam = camera,
          settings = graphicsSettings,
          extraPointLights = frameExtraLights,
          onDrawExtraOpaque = onDrawExtraOpaque,
          onDrawExtraTransparent = onDrawExtraTransparent,
        )
      }

      // Optional frame pacing cap for PERFORMANCE preset (30 FPS)
      val maxFps = graphicsSettings.maxFps
      if (maxFps in 15..59) {
        val targetNs = 1_000_000_000L / maxFps
        val spentNs = System.nanoTime() - now
        val sleepMs = (targetNs - spentNs) / 1_000_000L
        if (sleepMs in 2..30) {
          try {
            Thread.sleep(sleepMs)
          } catch (_: InterruptedException) {
          }
        }
      }
    } catch (t: Throwable) {
      reportGlFailure("onDrawFrame", t)
    }
  }
}
