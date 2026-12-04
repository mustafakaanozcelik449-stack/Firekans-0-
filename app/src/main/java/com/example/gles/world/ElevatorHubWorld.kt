package com.example.gles.world

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.Matrix
import com.example.gles.core.BunkerTexturePack
import com.example.gles.core.BunkerWorldShader
import com.example.gles.core.Color3
import com.example.gles.core.GlMath
import com.example.gles.core.GlTexture
import com.example.gles.core.GpuMesh
import com.example.gles.core.MeshBuilders
import com.example.gles.core.ProceduralTextures
import com.example.model.GraphicsQualityPreset
import com.example.model.GraphicsSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class ElevatorBayDef(
  val id: String,
  val label: String,
  val subtitle: String,
  val capacity: Int,
  val centerX: Float,
  val centerZ: Float,
  val minX: Float,
  val maxX: Float,
  val minZ: Float,
  val maxZ: Float,
  val isEastSide: Boolean,
  val doorCoord: Float,
  val accentHex: Int,
)

class ElevatorBayRuntimeState(
  val def: ElevatorBayDef,
  @Volatile var phase: String = "IDLE", // IDLE, COUNTDOWN, LAUNCHING
  @Volatile var controllerUid: String = "",
  @Volatile var countdownEndsAtMs: Long = 0L,
  @Volatile var targetRoomCode: String = "",
  @Volatile var targetHostUid: String = "",
  @Volatile var targetSeed: Int = 0,
  @Volatile var riderUids: List<String> = emptyList(),
  @Volatile var doorCloseProgress: Float = 0f, // 0 = open, 1 = shut
  @Volatile var updatedAtMs: Long = 0L,
)

class ElevatorHubState {
  companion object {
    const val WALL_HEIGHT = 4.4f
    const val ROOM_MIN_X = -11.6f
    const val ROOM_MAX_X = 9.6f
    const val ROOM_MIN_Z = -8.2f
    const val ROOM_MAX_Z = 10.6f

    val ELEVATOR_DEFS = listOf(
      ElevatorBayDef(
        id = "elev_1",
        label = "ASANSÖR 1",
        subtitle = "2 KİŞİLİK HIZLI SEFER",
        capacity = 2,
        centerX = -7.2f,
        centerZ = -9.9f,
        minX = -8.9f,
        maxX = -5.5f,
        minZ = -11.5f,
        maxZ = -8.2f,
        isEastSide = false,
        doorCoord = -8.2f,
        accentHex = 0x39ff88,
      ),
      ElevatorBayDef(
        id = "elev_2",
        label = "ASANSÖR 2",
        subtitle = "4 KİŞİLİK STANDART EKİP",
        capacity = 4,
        centerX = 0.0f,
        centerZ = -9.9f,
        minX = -1.9f,
        maxX = 1.9f,
        minZ = -11.5f,
        maxZ = -8.2f,
        isEastSide = false,
        doorCoord = -8.2f,
        accentHex = 0xf5a623,
      ),
      ElevatorBayDef(
        id = "elev_3",
        label = "ASANSÖR 3",
        subtitle = "8 KİŞİLİK TAKTİK EKİP",
        capacity = 8,
        centerX = 7.0f,
        centerZ = -9.9f,
        minX = 4.8f,
        maxX = 9.2f,
        minZ = -11.5f,
        maxZ = -8.2f,
        isEastSide = false,
        doorCoord = -8.2f,
        accentHex = 0x00e5ff,
      ),
      ElevatorBayDef(
        id = "elev_4",
        label = "BÜYÜK ASANSÖR",
        subtitle = "15 KİŞİLİK KONVOY SEFERİ",
        capacity = 15,
        centerX = 11.9f,
        centerZ = 0.2f,
        minX = 9.6f,
        maxX = 14.2f,
        minZ = -3.1f,
        maxZ = 3.5f,
        isEastSide = true,
        doorCoord = 9.6f,
        accentHex = 0xff3b30,
      ),
    )
  }

  val bays: Map<String, ElevatorBayRuntimeState> =
    ELEVATOR_DEFS.associate { it.id to ElevatorBayRuntimeState(it) }

  fun findElevatorAt(x: Float, z: Float): ElevatorBayRuntimeState? {
    for (bay in bays.values) {
      val d = bay.def
      if (x >= d.minX + 0.15f && x <= d.maxX - 0.15f && z >= d.minZ + 0.15f && z <= d.maxZ - 0.05f) {
        return bay
      }
    }
    return null
  }

  fun checkCollision(x: Float, z: Float, radius: Float): Boolean {
    // Check central reception desk at (0, 2.2) width 5.0, depth 1.1
    if (x + radius > -2.5f && x - radius < 2.5f && z + radius > 1.65f && z - radius < 2.75f) {
      return true
    }

    // Check inside any open elevator alcove
    for (bay in bays.values) {
      val d = bay.def
      val inAlcoveX = x > d.minX && x < d.maxX
      val inAlcoveZ = z > d.minZ && z < d.maxZ
      if (inAlcoveX && inAlcoveZ) {
        // Collide with interior back/side walls
        if (!d.isEastSide) {
          if (x - radius < d.minX || x + radius > d.maxX || z - radius < d.minZ) return true
          if (bay.doorCloseProgress > 0.45f && z + radius > d.doorCoord - 0.12f) return true
        } else {
          if (z - radius < d.minZ || z + radius > d.maxZ || x + radius > d.maxX) return true
          if (bay.doorCloseProgress > 0.45f && x - radius < d.doorCoord + 0.12f) return true
        }
        return false
      }
    }

    // Main atrium bounds (allow doorway openings if doorCloseProgress <= 0.45f)
    if (x - radius < ROOM_MIN_X) return true
    if (z + radius > ROOM_MAX_Z) return true

    if (z - radius < ROOM_MIN_Z) {
      val northBay = bays.values.firstOrNull { !it.def.isEastSide && x - radius >= it.def.minX && x + radius <= it.def.maxX }
      if (northBay == null || northBay.doorCloseProgress > 0.45f) return true
    }

    if (x + radius > ROOM_MAX_X) {
      val eastBay = bays["elev_4"]
      val fitsEast = eastBay != null && z - radius >= eastBay.def.minZ && z + radius <= eastBay.def.maxZ
      if (!fitsEast || eastBay!!.doorCloseProgress > 0.45f) return true
    }

    // 4 decorative atrium pillars
    val pillars = arrayOf(-6.8f to 3.4f, 6.2f to 3.4f, -6.8f to -3.6f, 6.2f to -3.6f)
    for ((px, pz) in pillars) {
      if (abs(x - px) < 0.48f + radius && abs(z - pz) < 0.48f + radius) return true
    }

    return false
  }

  fun animateDoors(dt: Float) {
    for (bay in bays.values) {
      val target = if (bay.phase == "LAUNCHING") 1f else 0f
      if (abs(bay.doorCloseProgress - target) > 0.005f) {
        bay.doorCloseProgress += (target - bay.doorCloseProgress) * min(1f, dt * 3.8f)
      }
    }
  }
}

class ElevatorHubRenderer(
  private val hubState: ElevatorHubState,
  private val worldRenderer: StationWorldRenderer,
) {
  private val viewMat = FloatArray(16)
  private val projMat = FloatArray(16)
  private val viewProjMat = FloatArray(16)

  private val activeLights = ArrayList<DynamicPointLight>(32)
  private val pointPosArr = FloatArray(BunkerWorldShader.MAX_POINT_LIGHTS * 3)
  private val pointColArr = FloatArray(BunkerWorldShader.MAX_POINT_LIGHTS * 3)
  private val pointRangeArr = FloatArray(BunkerWorldShader.MAX_POINT_LIGHTS)
  private val targetDims = IntArray(2)

  private lateinit var floorMesh: GpuMesh
  private lateinit var ceilMesh: GpuMesh
  private lateinit var carpetRunnerMesh: GpuMesh
  private lateinit var sideWallWestMesh: GpuMesh
  private lateinit var southWallMesh: GpuMesh
  private lateinit var northSegMesh: GpuMesh
  private lateinit var eastSegMesh: GpuMesh
  private lateinit var pillarMesh: GpuMesh
  private lateinit var deskMesh: GpuMesh
  private lateinit var deskLampMesh: GpuMesh
  private lateinit var signMesh: GpuMesh
  private lateinit var welcomeSignMesh: GpuMesh
  private lateinit var chandelierRingMesh: GpuMesh
  private lateinit var chandelierBulbMesh: GpuMesh
  private lateinit var wallSconceMesh: GpuMesh

  // Reusable elevator bay meshes (scaled per bay via stack)
  private lateinit var unitBoxMesh: GpuMesh
  private lateinit var cabLampMesh: GpuMesh

  private val elevSignTextures = HashMap<String, GlTexture>()
  private lateinit var welcomeSignTex: GlTexture
  private lateinit var woodFloorTex: GlTexture
  private var woodFloorNormalTex: GlTexture? = null
  private lateinit var hotelWallTex: GlTexture
  private lateinit var brassTex: GlTexture

  fun initGlResources(settings: GraphicsSettings) {
    worldRenderer.initGlResources(settings)
    val meshes = worldRenderer.meshes
    val textures = worldRenderer.textures

    floorMesh = meshes.track(MeshBuilders.createPlane(28f, 24f, 10f, 9f))
    ceilMesh = meshes.track(MeshBuilders.createPlane(28f, 24f, 8f, 7f))
    carpetRunnerMesh = meshes.track(MeshBuilders.createPlane(2.8f, 16.5f))
    sideWallWestMesh = meshes.track(MeshBuilders.createBox(0.6f, ElevatorHubState.WALL_HEIGHT, 24f))
    southWallMesh = meshes.track(MeshBuilders.createBox(26f, ElevatorHubState.WALL_HEIGHT, 0.6f))
    northSegMesh = meshes.track(MeshBuilders.createBox(1f, ElevatorHubState.WALL_HEIGHT, 0.55f))
    eastSegMesh = meshes.track(MeshBuilders.createBox(0.55f, ElevatorHubState.WALL_HEIGHT, 1f))
    pillarMesh = meshes.track(MeshBuilders.createBox(0.92f, ElevatorHubState.WALL_HEIGHT, 0.92f))
    deskMesh = meshes.track(MeshBuilders.createBox(5.0f, 1.05f, 1.1f))
    deskLampMesh = meshes.track(MeshBuilders.createCylinder(0.18f, 0.25f, 0.28f, 10))
    signMesh = meshes.track(MeshBuilders.createPlane(2.7f, 0.68f))
    welcomeSignMesh = meshes.track(MeshBuilders.createPlane(4.4f, 0.95f))
    chandelierRingMesh = meshes.track(MeshBuilders.createTorus(1.1f, 0.06f, 8, 20))
    chandelierBulbMesh = meshes.track(MeshBuilders.createSphere(0.12f, 8, 10))
    wallSconceMesh = meshes.track(MeshBuilders.createBox(0.24f, 0.36f, 0.16f))
    unitBoxMesh = meshes.track(MeshBuilders.createBox(1f, 1f, 1f))
    cabLampMesh = meshes.track(MeshBuilders.createBox(1.2f, 0.08f, 0.4f))

    val safeAniso = if (worldRenderer.lowMemoryMode) 1 else settings.anisotropy.coerceIn(1, 4)
    val assets = worldRenderer.assetManager
    val maxHubTex = worldRenderer.worldTexSize
    try {
      val floorBmp = ProceduralTextures.loadAssetBitmap(assets, "textures/hub_floor.jpg", maxHubTex)
        ?: createHotelMarbleFloorBitmap()
      val wallBmp = ProceduralTextures.loadAssetBitmap(assets, "textures/hub_wall.jpg", maxHubTex)
        ?: createHotelWallPanelBitmap()
      val brassBmp = ProceduralTextures.loadAssetBitmap(assets, "textures/hub_brass.jpg")
        ?: createBrushedBrassBitmap()
      woodFloorTex = textures.track(GlTexture(floorBmp, repeat = true, anisotropyLevel = safeAniso))
      woodFloorNormalTex = ProceduralTextures.loadAssetBitmap(
        assets,
        "textures/hub_floor_n.png",
        maxHubTex.coerceAtMost(512),
      )?.let { bmp ->
        textures.track(GlTexture(bmp, repeat = true, anisotropyLevel = safeAniso))
      } ?: worldRenderer.pack?.floorNormalTex
      hotelWallTex = textures.track(GlTexture(wallBmp, repeat = true, anisotropyLevel = safeAniso))
      brassTex = textures.track(GlTexture(brassBmp, repeat = true, anisotropyLevel = 2.coerceAtMost(safeAniso)))
      welcomeSignTex = textures.track(
        GlTexture(
          ProceduralTextures.createRoomSignBitmap("FREKANS-0 // ASANSÖR İSTASYONU", 0xf5a623),
          repeat = false,
          anisotropyLevel = 1,
        )
      )
      elevSignTextures.clear()
      for (d in ElevatorHubState.ELEVATOR_DEFS) {
        elevSignTextures[d.id] = textures.track(
          GlTexture(createElevatorPlaqueBitmap(d.label, d.capacity, d.accentHex), repeat = false, anisotropyLevel = 1)
        )
      }
    } catch (_: OutOfMemoryError) {
      woodFloorTex = worldRenderer.pack!!.floorTex
      woodFloorNormalTex = worldRenderer.pack!!.floorNormalTex
      hotelWallTex = worldRenderer.pack!!.wallTex
      brassTex = worldRenderer.pack!!.lockerTex
      welcomeSignTex = worldRenderer.pack!!.termIdleTex
      elevSignTextures.clear()
    }
  }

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
    val texPack = worldRenderer.pack ?: return
    val isPerf = settings.preset == GraphicsQualityPreset.PERFORMANCE
    val wantsPostFx = !isPerf &&
      (settings.bloomEnabled || settings.sharpenAndChromaticEnabled || settings.filmGrainEnabled)
    worldRenderer.computeTargetResolution(screenW, screenH, settings, targetDims)
    val renderW = targetDims[0]
    val renderH = targetDims[1]
    val needsFbo = wantsPostFx || renderW != screenW || renderH != screenH

    val activeFbo = needsFbo && worldRenderer.postFx.ensureTarget(renderW, renderH)

    if (activeFbo) {
      worldRenderer.postFx.bindForScenePass()
    } else {
      GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
      GLES30.glViewport(0, 0, screenW, screenH)
    }

    GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    GLES30.glClearColor(0.025f, 0.018f, 0.016f, 1f)
    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

    val aspect = screenW.toFloat() / screenH.coerceAtLeast(1)
    GlMath.setPerspective(projMat, cam.fovDeg, aspect, 0.08f, 64f)
    GlMath.setLookAt(
      viewMat,
      cam.pos.x, cam.pos.y, cam.pos.z,
      cam.pos.x + cam.forward.x, cam.pos.y + cam.forward.y, cam.pos.z + cam.forward.z,
      cam.up.x, cam.up.y, cam.up.z,
    )
    Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)

    gatherHubLights(timeSec, cam.pos.x, cam.pos.y, cam.pos.z, extraPointLights)

    val prog = worldRenderer.shader.program
    prog.use()
    worldRenderer.resetFrameShaderCache(settings.preset)
    val qualityTier = when (settings.preset) {
      GraphicsQualityPreset.PERFORMANCE -> 0
      GraphicsQualityPreset.LOW -> 1
      else -> 2
    }
    prog.setInt("uQualityTier", qualityTier)
    prog.setMat4("uViewProj", viewProjMat)
    prog.setVec3("uCameraPos", cam.pos.x, cam.pos.y, cam.pos.z)
    prog.setVec3("uAmbientSky", 0.30f, 0.25f, 0.20f)
    prog.setVec3("uAmbientGround", 0.14f, 0.10f, 0.08f)
    prog.setVec3("uFogColor", 0.026f, 0.018f, 0.015f)
    prog.setFloat("uFogDensity", 0.024f)
    prog.setFloat("uExposure", settings.exposure * 1.08f)

    texPack.flashlightCookieTex.bind(2)
    prog.setInt("uFlashCookieMap", 2)
    prog.setInt("uHasFlashCookie", 1)
    val fLen = kotlin.math.sqrt(
      cam.forward.x * cam.forward.x + cam.forward.y * cam.forward.y + cam.forward.z * cam.forward.z
    ).coerceAtLeast(1e-4f)
    val fdx = cam.forward.x / fLen
    val fdy = cam.forward.y / fLen
    val fdz = cam.forward.z / fLen
    var rx = cam.right.x
    var ry = cam.right.y
    var rz = cam.right.z
    var ux = ry * fdz - rz * fdy
    var uy = rz * fdx - rx * fdz
    var uz = rx * fdy - ry * fdx
    val uLen = kotlin.math.sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-4f)
    ux /= uLen; uy /= uLen; uz /= uLen
    rx = fdy * uz - fdz * uy
    ry = fdz * ux - fdx * uz
    rz = fdx * uy - fdy * ux
    prog.setVec3("uFlashPos", cam.pos.x + fdx * 0.10f, cam.pos.y - 0.05f + fdy * 0.10f, cam.pos.z + fdz * 0.10f)
    prog.setVec3("uFlashDir", fdx, fdy, fdz)
    prog.setVec3("uFlashRight", rx, ry, rz)
    prog.setVec3("uFlashUp", ux, uy, uz)
    prog.setVec3("uFlashColor", 1.0f, 0.92f, 0.80f)
    prog.setInt("uFlashUvMode", 0)
    prog.setFloat("uFlashIntensity", if (cam.flashlightOn) cam.flashlightIntensity * 0.85f else 0f)
    prog.setFloat("uFlashCosInner", 0.92f)
    prog.setFloat("uFlashCosOuter", 0.72f)
    prog.setFloat("uFlashRange", if (isPerf) 16f else 22f)

    val maxLights = if (qualityTier == 0) 2 else if (qualityTier == 1) 4 else BunkerWorldShader.MAX_POINT_LIGHTS
    val lightCount = activeLights.size.coerceAtMost(maxLights)
    for (i in 0 until lightCount) {
      val l = activeLights[i]
      pointPosArr[i * 3] = l.x
      pointPosArr[i * 3 + 1] = l.y
      pointPosArr[i * 3 + 2] = l.z
      pointColArr[i * 3] = l.r * l.intensity * 0.55f
      pointColArr[i * 3 + 1] = l.g * l.intensity * 0.55f
      pointColArr[i * 3 + 2] = l.b * l.intensity * 0.55f
      pointRangeArr[i] = l.range
    }
    worldRenderer.shader.setPointLights(pointPosArr, pointColArr, pointRangeArr, lightCount)
    prog.setInt("uDiffuseMap", 0)
    prog.setInt("uNormalMap", 1)
    worldRenderer.shader.setSkinning(false)

    drawOpaqueAtrium(timeSec, texPack)
    worldRenderer.setCullFace(false)
    onDrawExtraOpaque?.invoke(worldRenderer.shader, viewProjMat)
    worldRenderer.setCullFace(false)

    GLES30.glEnable(GLES30.GL_BLEND)
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
    GLES30.glDepthMask(false)
    drawTransparentAtrium(cam, texPack)
    worldRenderer.setCullFace(false)
    onDrawExtraTransparent?.invoke(worldRenderer.shader, viewProjMat)
    worldRenderer.setCullFace(false)
    GLES30.glDepthMask(true)
    GLES30.glDisable(GLES30.GL_BLEND)

    if (activeFbo) {
      worldRenderer.postFx.renderToScreen(
        screenW = screenW,
        screenH = screenH,
        timeSec = timeSec,
        bloomStrength = if (wantsPostFx && settings.bloomEnabled) 0.45f else 0f,
        chromaticAmount = 0f,
        grainAmount = if (wantsPostFx && settings.filmGrainEnabled) 0.018f else 0f,
        vignetteStrength = if (wantsPostFx) 0.18f else 0f,
        damageFlash = 0f,
      )
    }
  }

  private fun gatherHubLights(
    timeSec: Float,
    cx: Float,
    cy: Float,
    cz: Float,
    extra: List<DynamicPointLight>,
  ) {
    activeLights.clear()
    // Warm hotel chandelier overhead lights
    activeLights.add(DynamicPointLight(-1f, 3.85f, -0.5f, 1.0f, 0.78f, 0.48f, 3.8f, 16f))
    activeLights.add(DynamicPointLight(0f, 2.2f, 2.2f, 1.0f, 0.70f, 0.32f, 2.6f, 10f))
    activeLights.add(DynamicPointLight(-5.5f, 3.6f, 4.5f, 1.0f, 0.74f, 0.42f, 2.4f, 13f))
    activeLights.add(DynamicPointLight(4.5f, 3.6f, 4.5f, 1.0f, 0.74f, 0.42f, 2.4f, 13f))

    // Each elevator bay has warm/status beacon light
    for (bay in hubState.bays.values) {
      val d = bay.def
      val c = Color3.fromHex(d.accentHex)
      val pulse = if (bay.phase == "COUNTDOWN") 0.65f + 0.35f * sin(timeSec * 6f) else 1.0f
      activeLights.add(DynamicPointLight(d.centerX, 2.95f, d.centerZ, c.r, c.g, c.b, 2.4f * pulse, 9.5f))
    }

    activeLights.addAll(extra)
    activeLights.sortBy { l ->
      val dx = l.x - cx
      val dy = l.y - cy
      val dz = l.z - cz
      dx * dx + dy * dy + dz * dz
    }
  }

  private fun drawOpaqueAtrium(timeSec: Float, texPack: BunkerTexturePack) {
    val st = worldRenderer.stack

    // 1. Dark marble/wood floor & coffered ceiling
    worldRenderer.setMaterial(diffuse = woodFloorTex, normal = woodFloorNormalTex, metallic = 0.22f, roughness = 0.42f)
    st.push()
    st.translate(1.5f, 0f, -0.4f)
    st.rotateX(-GlMath.HALF_PI)
    worldRenderer.drawMesh(floorMesh)
    st.pop()

    worldRenderer.setMaterial(diffuse = texPack.ceilTex, baseColorHex = 0x3b2c23, metallic = 0.25f, roughness = 0.7f)
    st.push()
    st.translate(1.5f, ElevatorHubState.WALL_HEIGHT, -0.4f)
    st.rotateX(GlMath.HALF_PI)
    worldRenderer.drawMesh(ceilMesh)
    st.pop()

    // Crimson hotel velvet carpet runner
    worldRenderer.setMaterial(baseColorHex = 0x6b181d, metallic = 0.05f, roughness = 0.88f)
    st.push()
    st.translate(0f, 0.012f, -0.3f)
    st.rotateX(-GlMath.HALF_PI)
    worldRenderer.drawMesh(carpetRunnerMesh)
    st.pop()

    // 2. Perimeter walls & North/East bay dividers
    worldRenderer.setMaterial(diffuse = hotelWallTex, metallic = 0.15f, roughness = 0.65f)
    // West wall
    st.push(); st.translate(ElevatorHubState.ROOM_MIN_X - 0.3f, ElevatorHubState.WALL_HEIGHT * 0.5f, 0f); worldRenderer.drawMesh(sideWallWestMesh); st.pop()
    // South wall
    st.push(); st.translate(0f, ElevatorHubState.WALL_HEIGHT * 0.5f, ElevatorHubState.ROOM_MAX_Z + 0.3f); worldRenderer.drawMesh(southWallMesh); st.pop()

    // North wall segments around elev_1 (-8.9..-5.5), elev_2 (-1.9..1.9), elev_3 (4.8..9.2)
    drawNorthWallSeg(-10.45f, 3.1f)
    drawNorthWallSeg(-3.7f, 3.6f)
    drawNorthWallSeg(3.35f, 2.9f)
    drawNorthWallSeg(9.55f, 0.7f)

    // East wall segments around elev_4 (-3.1..3.5)
    drawEastWallSeg(-5.7f, 5.2f)
    drawEastWallSeg(7.05f, 7.1f)

    // Decorative Pillars with Brass trim
    val pillars = arrayOf(-6.8f to 3.4f, 6.2f to 3.4f, -6.8f to -3.6f, 6.2f to -3.6f)
    for ((px, pz) in pillars) {
      worldRenderer.setMaterial(diffuse = hotelWallTex, baseColorHex = 0x5c4230, roughness = 0.55f)
      st.push(); st.translate(px, ElevatorHubState.WALL_HEIGHT * 0.5f, pz); worldRenderer.drawMesh(pillarMesh); st.pop()
      worldRenderer.setMaterial(diffuse = brassTex, metallic = 0.88f, roughness = 0.25f)
      st.push(); st.translate(px, 0.14f, pz); st.scale(1.06f, 0.28f, 1.06f); worldRenderer.drawMesh(unitBoxMesh); st.pop()
      st.push(); st.translate(px, ElevatorHubState.WALL_HEIGHT - 0.14f, pz); st.scale(1.06f, 0.28f, 1.06f); worldRenderer.drawMesh(unitBoxMesh); st.pop()
    }

    // Reception desk + brass lamps + overhead welcome plaque
    worldRenderer.setMaterial(diffuse = hotelWallTex, baseColorHex = 0x4b2e1e, metallic = 0.15f, roughness = 0.45f)
    st.push(); st.translate(0f, 0.525f, 2.2f); worldRenderer.drawMesh(deskMesh); st.pop()
    worldRenderer.setMaterial(diffuse = brassTex, metallic = 0.90f, roughness = 0.22f)
    st.push(); st.translate(0f, 1.07f, 2.2f); st.scale(5.16f, 0.08f, 1.24f); worldRenderer.drawMesh(unitBoxMesh); st.pop()

    for (lx in floatArrayOf(-1.8f, 1.8f)) {
      worldRenderer.setMaterial(baseColorHex = 0xfff3d0, emissiveHex = 0xffb74d, emissiveIntensity = 1.6f, unlit = true)
      st.push(); st.translate(lx, 1.28f, 2.2f); worldRenderer.drawMesh(deskLampMesh); st.pop()
    }

    worldRenderer.setMaterial(diffuse = welcomeSignTex, unlit = true)
    st.push(); st.translate(0f, 3.35f, 2.2f); worldRenderer.drawMesh(welcomeSignMesh); st.pop()

    // Warm chandelier overhead
    worldRenderer.setMaterial(diffuse = brassTex, metallic = 0.9f, roughness = 0.2f)
    st.push()
    st.translate(-0.8f, ElevatorHubState.WALL_HEIGHT - 0.55f, -0.5f)
    st.rotateX(GlMath.HALF_PI)
    worldRenderer.drawMesh(chandelierRingMesh)
    st.pop()
    worldRenderer.setMaterial(baseColorHex = 0xfff0c8, emissiveHex = 0xffc864, emissiveIntensity = 1.8f, unlit = true)
    for (bi in 0 until 6) {
      val a = (bi / 6f) * GlMath.TWO_PI + timeSec * 0.15f
      st.push()
      st.translate(-0.8f + cos(a) * 1.1f, ElevatorHubState.WALL_HEIGHT - 0.62f, -0.5f + sin(a) * 1.1f)
      worldRenderer.drawMesh(chandelierBulbMesh)
      st.pop()
    }

    // 3. The 4 Elevator Bays (Cabin interior, Brass Frame, Sliding Doors, Overhead Plaque)
    for (bay in hubState.bays.values) {
      drawElevatorBay(bay, timeSec)
    }
  }

  private fun drawNorthWallSeg(centerX: Float, width: Float) {
    val st = worldRenderer.stack
    st.push()
    st.translate(centerX, ElevatorHubState.WALL_HEIGHT * 0.5f, ElevatorHubState.ROOM_MIN_Z - 0.25f)
    st.scale(width, 1f, 1f)
    worldRenderer.drawMesh(northSegMesh)
    st.pop()
  }

  private fun drawEastWallSeg(centerZ: Float, length: Float) {
    val st = worldRenderer.stack
    st.push()
    st.translate(ElevatorHubState.ROOM_MAX_X + 0.25f, ElevatorHubState.WALL_HEIGHT * 0.5f, centerZ)
    st.scale(1f, 1f, length)
    worldRenderer.drawMesh(eastSegMesh)
    st.pop()
  }

  private fun drawElevatorBay(bay: ElevatorBayRuntimeState, timeSec: Float) {
    val d = bay.def
    val st = worldRenderer.stack
    val w = d.maxX - d.minX
    val depth = d.maxZ - d.minZ
    val cabH = 3.25f

    // Cabin interior enclosure
    worldRenderer.setMaterial(diffuse = hotelWallTex, baseColorHex = 0x2a1d17, metallic = 0.25f, roughness = 0.55f)
    if (!d.isEastSide) {
      // Back wall (-Z), Left wall, Right wall, Ceiling, Floor
      st.push(); st.translate(d.centerX, cabH * 0.5f, d.minZ - 0.12f); st.scale(w, cabH, 0.24f); worldRenderer.drawMesh(unitBoxMesh); st.pop()
      st.push(); st.translate(d.minX - 0.12f, cabH * 0.5f, d.centerZ); st.scale(0.24f, cabH, depth); worldRenderer.drawMesh(unitBoxMesh); st.pop()
      st.push(); st.translate(d.maxX + 0.12f, cabH * 0.5f, d.centerZ); st.scale(0.24f, cabH, depth); worldRenderer.drawMesh(unitBoxMesh); st.pop()
    } else {
      // Back wall (+X), North wall, South wall
      st.push(); st.translate(d.maxX + 0.12f, cabH * 0.5f, d.centerZ); st.scale(0.24f, cabH, depth); worldRenderer.drawMesh(unitBoxMesh); st.pop()
      st.push(); st.translate(d.centerX, cabH * 0.5f, d.minZ - 0.12f); st.scale(w, cabH, 0.24f); worldRenderer.drawMesh(unitBoxMesh); st.pop()
      st.push(); st.translate(d.centerX, cabH * 0.5f, d.maxZ + 0.12f); st.scale(w, cabH, 0.24f); worldRenderer.drawMesh(unitBoxMesh); st.pop()
    }
    // Cabin ceiling & carpet floor
    worldRenderer.setMaterial(diffuse = brassTex, baseColorHex = 0x453528, metallic = 0.65f, roughness = 0.4f)
    st.push(); st.translate(d.centerX, cabH + 0.1f, d.centerZ); st.scale(w, 0.2f, depth); worldRenderer.drawMesh(unitBoxMesh); st.pop()
    worldRenderer.setMaterial(baseColorHex = 0x4d1419, roughness = 0.85f)
    st.push(); st.translate(d.centerX, 0.02f, d.centerZ); st.scale(w - 0.1f, 0.03f, depth - 0.1f); worldRenderer.drawMesh(unitBoxMesh); st.pop()

    // Cabin interior warm LED fixture
    val lampCol = if (bay.phase == "COUNTDOWN" && sin(timeSec * 8f) > 0f) d.accentHex else 0xffe4b5
    worldRenderer.setMaterial(baseColorHex = 0xffffff, emissiveHex = lampCol, emissiveIntensity = 1.7f, unlit = true)
    st.push(); st.translate(d.centerX, cabH - 0.05f, d.centerZ); worldRenderer.drawMesh(cabLampMesh); st.pop()

    // Brass portal header & sliding elevator doors
    val portalSpan = if (!d.isEastSide) w else depth
    val doorLeafW = portalSpan * 0.5f
    val slideOffset = (1f - bay.doorCloseProgress) * (doorLeafW * 0.92f)

    if (!d.isEastSide) {
      // North wall transom above bay
      worldRenderer.setMaterial(diffuse = hotelWallTex, baseColorHex = 0x4c3728)
      st.push(); st.translate(d.centerX, cabH + (ElevatorHubState.WALL_HEIGHT - cabH) * 0.5f, d.doorCoord - 0.18f); st.scale(w, ElevatorHubState.WALL_HEIGHT - cabH, 0.4f); worldRenderer.drawMesh(unitBoxMesh); st.pop()

      // Brass portal trim
      worldRenderer.setMaterial(diffuse = brassTex, metallic = 0.92f, roughness = 0.22f)
      st.push(); st.translate(d.centerX, cabH - 0.12f, d.doorCoord + 0.04f); st.scale(w + 0.2f, 0.24f, 0.22f); worldRenderer.drawMesh(unitBoxMesh); st.pop()

      // Sliding Left & Right Door Leaves
      worldRenderer.setMaterial(diffuse = brassTex, baseColorHex = 0x8f7446, metallic = 0.85f, roughness = 0.30f)
      st.push(); st.translate(d.centerX - doorLeafW * 0.5f - slideOffset, cabH * 0.5f, d.doorCoord); st.scale(doorLeafW, cabH - 0.15f, 0.14f); worldRenderer.drawMesh(unitBoxMesh); st.pop()
      st.push(); st.translate(d.centerX + doorLeafW * 0.5f + slideOffset, cabH * 0.5f, d.doorCoord); st.scale(doorLeafW, cabH - 0.15f, 0.14f); worldRenderer.drawMesh(unitBoxMesh); st.pop()

      // Overhead Sign Plaque facing South (+Z)
      elevSignTextures[d.id]?.let { tex ->
        worldRenderer.setMaterial(diffuse = tex, unlit = true)
        st.push(); st.translate(d.centerX, cabH + 0.52f, d.doorCoord + 0.08f); worldRenderer.drawMesh(signMesh); st.pop()
      }
    } else {
      // East wall transom above grand bay
      worldRenderer.setMaterial(diffuse = hotelWallTex, baseColorHex = 0x4c3728)
      st.push(); st.translate(d.doorCoord + 0.18f, cabH + (ElevatorHubState.WALL_HEIGHT - cabH) * 0.5f, d.centerZ); st.scale(0.4f, ElevatorHubState.WALL_HEIGHT - cabH, depth); worldRenderer.drawMesh(unitBoxMesh); st.pop()

      worldRenderer.setMaterial(diffuse = brassTex, metallic = 0.92f, roughness = 0.22f)
      st.push(); st.translate(d.doorCoord - 0.04f, cabH - 0.12f, d.centerZ); st.scale(0.22f, 0.24f, depth + 0.2f); worldRenderer.drawMesh(unitBoxMesh); st.pop()

      worldRenderer.setMaterial(diffuse = brassTex, baseColorHex = 0x8f7446, metallic = 0.85f, roughness = 0.30f)
      st.push(); st.translate(d.doorCoord, cabH * 0.5f, d.centerZ - doorLeafW * 0.5f - slideOffset); st.scale(0.14f, cabH - 0.15f, doorLeafW); worldRenderer.drawMesh(unitBoxMesh); st.pop()
      st.push(); st.translate(d.doorCoord, cabH * 0.5f, d.centerZ + doorLeafW * 0.5f + slideOffset); st.scale(0.14f, cabH - 0.15f, doorLeafW); worldRenderer.drawMesh(unitBoxMesh); st.pop()

      // Overhead Sign Plaque facing West (-X)
      elevSignTextures[d.id]?.let { tex ->
        worldRenderer.setMaterial(diffuse = tex, unlit = true)
        st.push(); st.translate(d.doorCoord - 0.08f, cabH + 0.52f, d.centerZ); st.rotateY(-GlMath.HALF_PI); worldRenderer.drawMesh(signMesh); st.pop()
      }
    }
  }

  private fun drawTransparentAtrium(cam: CameraRenderState, texPack: BunkerTexturePack) {
    val st = worldRenderer.stack
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
    for (bay in hubState.bays.values) {
      val d = bay.def
      val alpha = if (bay.phase == "COUNTDOWN") 0.36f else 0.18f
      worldRenderer.setMaterial(diffuse = texPack.haloTex, baseColorHex = d.accentHex, alpha = alpha, unlit = true)
      st.push()
      st.translate(d.centerX, 0.04f, d.centerZ)
      st.rotateX(-GlMath.HALF_PI)
      val rad = if (d.capacity >= 15) 4.2f else 2.5f
      st.scale(rad, rad, 1f)
      worldRenderer.drawMesh(wallSconceMesh)
      st.pop()
    }
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
  }

  private fun createHotelMarbleFloorBitmap(): Bitmap {
    val s = 256
    val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(42, 30, 24))
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val half = s / 2f
    p.color = Color.rgb(54, 38, 29)
    c.drawRect(0f, 0f, half, half, p)
    c.drawRect(half, half, s.toFloat(), s.toFloat(), p)
    p.style = Paint.Style.STROKE
    p.color = Color.rgb(25, 17, 13)
    p.strokeWidth = 4f
    c.drawRect(0f, 0f, s.toFloat(), s.toFloat(), p)
    c.drawLine(half, 0f, half, s.toFloat(), p)
    c.drawLine(0f, half, s.toFloat(), half, p)
    return bmp
  }

  private fun createHotelWallPanelBitmap(): Bitmap {
    val s = 256
    val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(66, 46, 35))
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = Color.rgb(48, 32, 24)
    c.drawRect(0f, s * 0.65f, s.toFloat(), s.toFloat(), p)
    p.color = Color.rgb(176, 136, 68)
    c.drawRect(0f, s * 0.63f, s.toFloat(), s * 0.66f, p)
    p.style = Paint.Style.STROKE
    p.color = Color.rgb(34, 22, 16)
    p.strokeWidth = 4f
    c.drawRect(14f, 18f, s * 0.45f, s * 0.56f, p)
    c.drawRect(s * 0.55f, 18f, s - 14f, s * 0.56f, p)
    return bmp
  }

  private fun createBrushedBrassBitmap(): Bitmap {
    val s = 128
    val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(192, 152, 74))
    val p = Paint()
    for (y in 0 until s step 3) {
      p.color = if (y % 6 == 0) Color.argb(30, 255, 245, 200) else Color.argb(25, 40, 25, 10)
      c.drawRect(0f, y.toFloat(), s.toFloat(), y + 1f, p)
    }
    return bmp
  }

  private fun createElevatorPlaqueBitmap(label: String, capacity: Int, accentHex: Int): Bitmap {
    val bmp = Bitmap.createBitmap(512, 128, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(16, 13, 12))
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = accentHex or (0xFF shl 24)
      style = Paint.Style.STROKE
      strokeWidth = 7f
    }
    c.drawRect(7f, 7f, 505f, 121f, p)
    p.style = Paint.Style.FILL
    p.typeface = Typeface.MONOSPACE
    p.isFakeBoldText = true
    p.textAlign = Paint.Align.CENTER
    p.textSize = 36f
    c.drawText(label, 256f, 56f, p)
    p.color = Color.rgb(245, 232, 204)
    p.textSize = 26f
    c.drawText("KAPASİTE: $capacity KİŞİ", 256f, 98f, p)
    return bmp
  }
}
