package com.example.gles.world

import android.content.res.AssetManager
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import com.example.gles.core.BunkerTexturePack
import com.example.gles.core.BunkerWorldShader
import com.example.gles.core.Color3
import com.example.gles.core.DeviceMemoryTier
import com.example.gles.core.GlMath
import com.example.gles.core.GlTexture
import com.example.gles.core.GlbModelAsset
import com.example.gles.core.GlbModelCache
import com.example.gles.core.GpuMesh
import com.example.gles.core.MatrixStack
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.core.PostProcessPipeline
import com.example.gles.core.ProceduralTextures
import com.example.gles.core.SkinnedGpuMesh
import com.example.gles.core.StaticMeshBatchBuilder
import com.example.gles.core.TextureRegistry
import com.example.gles.core.Vec3
import com.example.model.GraphicsQualityPreset
import com.example.model.GraphicsSettings
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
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
  val glbCache = GlbModelCache()
  val shader = BunkerWorldShader()
  val postFx = PostProcessPipeline()

  var assetManager: AssetManager? = null
  var pack: BunkerTexturePack? = null
    private set
  var lowMemoryMode: Boolean = false
    private set
  var memoryTier: DeviceMemoryTier = DeviceMemoryTier.MID
    private set
  var worldTexSize: Int = 512
    private set
  var entityTexSize: Int = 512
    private set
  var lastCamera: CameraRenderState = CameraRenderState()
    private set

  fun setMemoryTier(tier: DeviceMemoryTier) {
    memoryTier = tier
  }

  fun loadGlbModel(assetPath: String): GlbModelAsset? =
    glbCache.getOrLoad(assetPath, assetManager, textures, lowMemoryMode)

  val stack = MatrixStack(32)
  private val viewMat = FloatArray(16)
  private val projMat = FloatArray(16)
  private val viewProjMat = FloatArray(16)

  // Dynamic light gather pool + zero-alloc top-K selection (max 10 nearest lights to camera)
  private val lightPool = Array(64) { DynamicPointLight(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f) }
  private val candLights = arrayOfNulls<DynamicPointLight>(128)
  private val candDistSq = FloatArray(128)
  private val selectedIdx = IntArray(BunkerWorldShader.MAX_POINT_LIGHTS)
  private val pointPosArr = FloatArray(BunkerWorldShader.MAX_POINT_LIGHTS * 3)
  private val pointColArr = FloatArray(BunkerWorldShader.MAX_POINT_LIGHTS * 3)
  private val pointRangeArr = FloatArray(BunkerWorldShader.MAX_POINT_LIGHTS)

  private var currentPreset: GraphicsQualityPreset = GraphicsQualityPreset.MEDIUM
  private val targetDims = IntArray(2)

  var cullFaceEnabled: Boolean = false
    private set
  private var cachedDiffuseId: Int = -1
  private var cachedNormalId: Int = -1
  private var cachedHasDiffuse: Int = -1
  private var cachedHasNormal: Int = -1
  private var cachedNormalStrength: Float = Float.NaN
  private var cachedBaseR: Float = Float.NaN
  private var cachedBaseG: Float = Float.NaN
  private var cachedBaseB: Float = Float.NaN
  private var cachedBaseA: Float = Float.NaN
  private var cachedEmissiveR: Float = Float.NaN
  private var cachedEmissiveG: Float = Float.NaN
  private var cachedEmissiveB: Float = Float.NaN
  private var cachedEmissiveIntensity: Float = Float.NaN
  private var cachedMetallic: Float = Float.NaN
  private var cachedRoughness: Float = Float.NaN
  private var cachedUvRepeatX: Float = Float.NaN
  private var cachedUvRepeatY: Float = Float.NaN
  private var cachedUnlit: Int = -1
  private var cachedUvClue: Float = Float.NaN
  private var cachedHorrorSkin: Float = Float.NaN
  private var cachedSkinned: Int = -1

  // Shared & batched world geometry meshes
  private lateinit var floorPlaneMesh: GpuMesh
  private lateinit var batchedWallsMesh: GpuMesh
  private lateinit var batchedStaticMetalMesh: GpuMesh
  private lateinit var contactShadowMesh: GpuMesh
  private lateinit var airlockDoorMesh: GpuMesh
  private lateinit var stainPlaneMesh: GpuMesh
  private lateinit var puddleDiscMesh: GpuMesh

  private lateinit var rodMesh: GpuMesh
  private lateinit var tubeMesh: GpuMesh
  private lateinit var haloMesh: GpuMesh
  private lateinit var shaftMesh: GpuMesh

  private lateinit var bulkheadDomeMesh: GpuMesh
  private lateinit var bulkheadCageMesh: GpuMesh
  private lateinit var beaconHousingMesh: GpuMesh
  private lateinit var beaconDomeMesh: GpuMesh

  private lateinit var signMesh: GpuMesh
  private lateinit var crtMesh: GpuMesh
  private lateinit var bedFrameMesh: GpuMesh
  private lateinit var bedMattressMesh: GpuMesh
  private lateinit var autopsyMesh: GpuMesh
  private lateinit var tankGlassMesh: GpuMesh
  private lateinit var specimenMesh: GpuMesh
  private lateinit var rackLedMesh: GpuMesh
  private lateinit var termConsoleMesh: GpuMesh
  private lateinit var termScreenMesh: GpuMesh
  private lateinit var turbineMesh: GpuMesh

  private lateinit var readerLedMesh: GpuMesh
  private lateinit var doorLeafMesh: GpuMesh
  private lateinit var doorSeamStripMesh: GpuMesh
  private lateinit var lockerFrontMesh: GpuMesh

  val concreteTex: GlTexture? get() = pack?.floorTex

  private lateinit var loreBoxMesh: GpuMesh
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
    glbCache.disposeAll()
    meshes.disposeAll()
    textures.disposeAll()
    shader.program.invalidateGl()
    postFx.invalidateGl()

    val lowMem = memoryTier == DeviceMemoryTier.LOW ||
      settings.preset == GraphicsQualityPreset.PERFORMANCE ||
      settings.preset == GraphicsQualityPreset.LOW
    lowMemoryMode = lowMem
    worldTexSize = GlTexture.resolveWorldTexSize(settings.preset, memoryTier)
    entityTexSize = GlTexture.resolveEntityTexSize(settings.preset, memoryTier)
    val safeAniso = if (lowMem) 1 else settings.anisotropy.coerceIn(1, 8)

    pack = try {
      ProceduralTextures.createBunkerPack(textures, lowMem, safeAniso, worldTexSize, assetManager)
    } catch (_: OutOfMemoryError) {
      textures.disposeAll()
      worldTexSize = 256
      entityTexSize = 256
      ProceduralTextures.createBunkerPack(textures, lowMemoryMode = true, anisotropy = 1, worldTexSize = 256, assetManager = assetManager)
    }

    val totalW = StationMap.GRID_COLS * StationMap.CELL_SIZE
    val totalH = StationMap.GRID_ROWS * StationMap.CELL_SIZE

    floorPlaneMesh = meshes.track(MeshBuilders.createPlane(totalW, totalH, 22f, 21f))
    airlockDoorMesh = meshes.track(MeshBuilders.createBox(StationMap.CELL_SIZE, StationMap.WALL_HEIGHT, 0.5f))
    stainPlaneMesh = meshes.track(MeshBuilders.createPlane(2.4f, 2.4f))
    contactShadowMesh = meshes.track(MeshBuilders.createPlane(1f, 1f))
    puddleDiscMesh = meshes.track(MeshBuilders.createCircle(1.0f, 16))

    rodMesh = meshes.track(MeshBuilders.createCylinder(0.02f, 0.02f, 0.44f, 6))
    tubeMesh = meshes.track(MeshBuilders.createCylinder(0.032f, 0.032f, 1.5f, 8))
    haloMesh = meshes.track(MeshBuilders.createPlane(1f, 1f))
    shaftMesh = meshes.track(MeshBuilders.createCylinder(0.45f, 1.35f, 2.9f, 12, openEnded = true))

    bulkheadDomeMesh = meshes.track(MeshBuilders.createSphere(0.13f, 8, 12))
    bulkheadCageMesh = meshes.track(MeshBuilders.createTorus(0.14f, 0.014f, 6, 12))
    beaconHousingMesh = meshes.track(MeshBuilders.createCylinder(0.14f, 0.18f, 0.12f, 10))
    beaconDomeMesh = meshes.track(MeshBuilders.createSphere(0.12f, 8, 10))

    signMesh = meshes.track(MeshBuilders.createPlane(1.9f, 0.48f))
    crtMesh = meshes.track(MeshBuilders.createBox(0.54f, 0.4f, 0.34f))
    bedFrameMesh = meshes.track(MeshBuilders.createBox(1.8f, 0.14f, 0.85f))
    bedMattressMesh = meshes.track(MeshBuilders.createBox(1.7f, 0.16f, 0.78f))
    autopsyMesh = meshes.track(MeshBuilders.createBox(2.0f, 0.9f, 0.95f))
    tankGlassMesh = meshes.track(MeshBuilders.createCylinder(0.46f, 0.46f, 2.7f, 14))
    specimenMesh = meshes.track(MeshBuilders.createCapsule(0.16f, 0.9f, 5, 10))
    rackLedMesh = meshes.track(MeshBuilders.createBox(0.52f, 0.09f, 0.05f))
    termConsoleMesh = meshes.track(MeshBuilders.createBox(1.45f, 1.25f, 0.68f))
    termScreenMesh = meshes.track(MeshBuilders.createPlane(1.25f, 0.62f))
    turbineMesh = meshes.track(MeshBuilders.createCylinder(0.68f, 0.68f, 2.0f, 14))

    readerLedMesh = meshes.track(MeshBuilders.createBox(0.12f, 0.05f, 0.06f))
    doorLeafMesh = meshes.track(MeshBuilders.createBox(1.41f, 2.94f, 0.14f))
    doorSeamStripMesh = meshes.track(MeshBuilders.createBox(0.042f, 2.88f, 0.165f))
    lockerFrontMesh = meshes.track(MeshBuilders.createBox(0.84f, 2.18f, 0.05f))

    loreBoxMesh = meshes.track(MeshBuilders.createBox(0.38f, 0.15f, 0.26f))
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

    // Batch neighbor-culled station walls into a single GPU draw call
    wallCells.clear()
    airlockCells.clear()
    val wallBatch = StaticMeshBatchBuilder()
    fun isSolidWall(nx: Int, nz: Int): Boolean =
      nz !in 0 until StationMap.GRID_ROWS ||
        nx !in 0 until StationMap.GRID_COLS ||
        StationMap.STATION_GRID[nz][nx] == 1

    for (gz in 0 until StationMap.GRID_ROWS) {
      for (gx in 0 until StationMap.GRID_COLS) {
        when (StationMap.STATION_GRID[gz][gx]) {
          1 -> {
            val wc = StationMap.gridToWorld(gx, gz)
            wallCells.add(wc)
            val pZ = !isSolidWall(gx, gz + 1)
            val nZ = !isSolidWall(gx, gz - 1)
            val pX = !isSolidWall(gx + 1, gz)
            val nX = !isSolidWall(gx - 1, gz)
            if (pZ || nZ || pX || nX) {
              wallBatch.addBox(
                cx = wc.x,
                cy = StationMap.WALL_HEIGHT * 0.5f,
                cz = wc.z,
                w = StationMap.CELL_SIZE,
                h = StationMap.WALL_HEIGHT,
                d = StationMap.CELL_SIZE,
                drawPosZ = pZ,
                drawNegZ = nZ,
                drawPosX = pX,
                drawNegX = nX,
                drawTop = false,
                drawBottom = false,
              )
            }
          }
          3 -> airlockCells.add(StationMap.gridToWorld(gx, gz))
        }
      }
    }
    batchedWallsMesh = meshes.track(wallBatch.build())

    // Batch static architectural steel props (trusses, pipes, troffer housings, bulkheads,
    // door jambs/transoms/readers, locker housings, desk, archway, server racks, fuse panel)
    val metalBatch = StaticMeshBatchBuilder()
    val trussZs = floatArrayOf(2f, 4f, 6f, 8.5f, 13f, 17f)
    for (gz in trussZs) {
      val p = StationMap.gridToWorld(10.5f, gz)
      metalBatch.addBox(0f, StationMap.WALL_HEIGHT - 0.17f, p.z, totalW - 6f, 0.34f, 0.32f, drawTop = false)
    }
    val p8 = StationMap.gridToWorld(10.5f, 8.5f)
    for (sign in floatArrayOf(-1f, 1f)) {
      metalBatch.addCylinder(
        cx = 0f,
        cy = StationMap.WALL_HEIGHT - 0.45f,
        cz = p8.z + sign * 0.9f,
        radiusTop = 0.11f,
        radiusBottom = 0.11f,
        height = totalW - 6f,
        segments = 8,
        rotZ = GlMath.HALF_PI,
        openEnded = true,
      )
    }
    // Overhead air-duct trunk & recessed ceiling ventilation hatches where overhead ambushers crawl
    val southCorridorZ = StationMap.gridToWorld(10.5f, 17f).z
    metalBatch.addBox(0f, StationMap.WALL_HEIGHT - 0.16f, p8.z, totalW - 7f, 0.30f, 0.86f, drawTop = false)
    metalBatch.addBox(0f, StationMap.WALL_HEIGHT - 0.16f, southCorridorZ, totalW - 9f, 0.28f, 0.78f, drawTop = false)
    for (v in state.ceilingVents) {
      stack.push()
      stack.translate(v.x, StationMap.WALL_HEIGHT - 0.06f, v.z)
      stack.rotateY(v.rotY)
      stack.push(); stack.translate(0f, -0.02f, -0.62f); metalBatch.addTransformedBox(stack.current, 1.36f, 0.14f, 0.12f, drawTop = false); stack.pop()
      stack.push(); stack.translate(0f, -0.02f, 0.62f); metalBatch.addTransformedBox(stack.current, 1.36f, 0.14f, 0.12f, drawTop = false); stack.pop()
      stack.push(); stack.translate(-0.62f, -0.02f, 0f); metalBatch.addTransformedBox(stack.current, 0.12f, 0.14f, 1.12f, drawTop = false); stack.pop()
      stack.push(); stack.translate(0.62f, -0.02f, 0f); metalBatch.addTransformedBox(stack.current, 0.12f, 0.14f, 1.12f, drawTop = false); stack.pop()
      for (lx in floatArrayOf(-0.38f, -0.14f, 0.14f, 0.38f)) {
        stack.push(); stack.translate(lx, -0.05f, 0f); stack.rotateZ(0.32f); metalBatch.addTransformedBox(stack.current, 0.05f, 0.09f, 1.10f); stack.pop()
      }
      stack.pop()
    }

    state.roomLights.forEachIndexed { idx, cfg ->
      stack.push()
      stack.translate(cfg.x, StationMap.WALL_HEIGHT, cfg.z)
      stack.rotateY(cfg.rotY)
      stack.push(); stack.translate(0f, -0.03f, 0f); metalBatch.addTransformedBox(stack.current, 0.28f, 0.06f, 0.92f); stack.pop()

      stack.push()
      stack.translate(0f, -0.44f, 0f)
      if (cfg.flicker) stack.rotateZ(if (idx % 2 == 0) 0.068f else -0.058f)
      stack.push(); stack.translate(0f, 0.04f, 0f); metalBatch.addTransformedBox(stack.current, 1.66f, 0.06f, 0.44f); stack.pop()
      stack.push(); stack.translate(0f, -0.02f, 0.24f); stack.rotateX(-0.44f); metalBatch.addTransformedBox(stack.current, 1.66f, 0.14f, 0.035f); stack.pop()
      stack.push(); stack.translate(0f, -0.02f, -0.24f); stack.rotateX(0.44f); metalBatch.addTransformedBox(stack.current, 1.66f, 0.14f, 0.035f); stack.pop()
      stack.push(); stack.translate(-0.80f, -0.02f, 0f); metalBatch.addTransformedBox(stack.current, 0.07f, 0.16f, 0.46f); stack.pop()
      stack.push(); stack.translate(0.80f, -0.02f, 0f); metalBatch.addTransformedBox(stack.current, 0.07f, 0.16f, 0.46f); stack.pop()
      for (bx in floatArrayOf(-0.45f, -0.15f, 0.15f, 0.45f)) {
        stack.push(); stack.translate(bx, -0.085f, 0f); metalBatch.addTransformedBox(stack.current, 0.025f, 0.025f, 0.42f); stack.pop()
      }
      stack.pop()
      stack.pop()
    }

    for (bh in state.bulkheads) {
      stack.push()
      stack.translate(bh.x, bh.y, bh.z)
      stack.rotateY(bh.rotY)
      metalBatch.addTransformedBox(stack.current, 0.32f, 0.46f, 0.08f)
      stack.pop()
    }

    metalBatch.addBox(state.secDeskPos.x, 0.45f, state.secDeskPos.z, 1.9f, 0.9f, 0.85f, drawBottom = false)
    metalBatch.addBox(state.archPos.x, 3.6f, state.archPos.z, 0.45f, 0.36f, 4.6f)
    for (rp in state.serverRackPositions) {
      metalBatch.addBox(rp.x, 1.3f, rp.z, 0.85f, 2.6f, 0.85f, drawBottom = false)
    }
    metalBatch.addBox(state.panelPos.x, 1.5f, state.panelPos.z, 1.1f, 1.55f, 0.48f)

    for (d in state.doors) {
      stack.push()
      stack.translate(d.x, 0f, d.z)
      stack.rotateY(d.rotY)
      stack.push(); stack.translate(-2.11f, StationMap.WALL_HEIGHT * 0.5f, 0f); metalBatch.addTransformedBox(stack.current, 1.38f, StationMap.WALL_HEIGHT, 0.62f, drawTop = false, drawBottom = false); stack.pop()
      stack.push(); stack.translate(2.11f, StationMap.WALL_HEIGHT * 0.5f, 0f); metalBatch.addTransformedBox(stack.current, 1.38f, StationMap.WALL_HEIGHT, 0.62f, drawTop = false, drawBottom = false); stack.pop()
      stack.push(); stack.translate(0f, 2.95f + (StationMap.WALL_HEIGHT - 2.95f) * 0.5f, 0f); metalBatch.addTransformedBox(stack.current, 2.88f, StationMap.WALL_HEIGHT - 2.95f, 0.62f, drawTop = false); stack.pop()
      for (zOff in floatArrayOf(-0.33f, 0.33f)) {
        stack.push(); stack.translate(1.58f, 1.38f, zOff); metalBatch.addTransformedBox(stack.current, 0.18f, 0.30f, 0.05f); stack.pop()
      }
      stack.pop()
    }

    for (lk in state.lockers) {
      stack.push()
      stack.translate(lk.x, 0f, lk.z)
      stack.rotateY(lk.yaw)
      stack.push(); stack.translate(0f, 1.125f, -0.38f); metalBatch.addTransformedBox(stack.current, 0.90f, 2.25f, 0.06f); stack.pop()
      stack.push(); stack.translate(-0.42f, 1.125f, 0f); metalBatch.addTransformedBox(stack.current, 0.06f, 2.25f, 0.82f); stack.pop()
      stack.push(); stack.translate(0.42f, 1.125f, 0f); metalBatch.addTransformedBox(stack.current, 0.06f, 2.25f, 0.82f); stack.pop()
      stack.push(); stack.translate(0f, 2.22f, 0f); metalBatch.addTransformedBox(stack.current, 0.90f, 0.06f, 0.82f); stack.pop()
      stack.pop()
    }

    batchedStaticMetalMesh = meshes.track(metalBatch.build())

    signTextures.clear()
    for (s in state.roomSigns) {
      signTextures.add(textures.track(GlTexture(ProceduralTextures.createRoomSignBitmap(s.title, s.accentHex), repeat = false, anisotropyLevel = 1)))
    }
    doorLeafTextures.clear()
    for (d in state.doors) {
      doorLeafTextures.add(textures.track(GlTexture(ProceduralTextures.createDoorBitmap(d.title, d.accentHex, d.reqKeycard), repeat = false, anisotropyLevel = safeAniso)))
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

  fun computeTargetResolution(screenW: Int, screenH: Int, settings: GraphicsSettings, outDims: IntArray) {
    val minScreen = minOf(screenW, screenH).coerceAtLeast(1)
    val (scaleCap, shortCap) = when (settings.preset) {
      GraphicsQualityPreset.PERFORMANCE -> 0.50f to 420
      GraphicsQualityPreset.LOW -> 0.72f to 576
      GraphicsQualityPreset.MEDIUM -> 0.92f to 780
      GraphicsQualityPreset.HIGH -> 1.0f to 1080
      GraphicsQualityPreset.ULTRA -> 1.25f to 1280
      GraphicsQualityPreset.EXTREME_4K -> 2.0f to 2160
      GraphicsQualityPreset.CUSTOM -> settings.resolutionScale to 2160
    }
    var effScale = minOf(settings.resolutionScale, scaleCap)
    val shortAfterScale = minScreen * effScale
    if (shortAfterScale > shortCap) {
      effScale = shortCap.toFloat() / minScreen.toFloat()
    }
    outDims[0] = (screenW * effScale).toInt().coerceAtLeast(160)
    outDims[1] = (screenH * effScale).toInt().coerceAtLeast(100)
  }

  fun setCullFace(enabled: Boolean) {
    if (cullFaceEnabled == enabled) return
    cullFaceEnabled = enabled
    if (enabled) {
      GLES30.glEnable(GLES30.GL_CULL_FACE)
    } else {
      GLES30.glDisable(GLES30.GL_CULL_FACE)
    }
  }

  fun resetFrameShaderCache(preset: GraphicsQualityPreset) {
    currentPreset = preset
    cachedDiffuseId = -1
    cachedNormalId = -1
    cachedHasDiffuse = -1
    cachedHasNormal = -1
    cachedNormalStrength = Float.NaN
    cachedBaseR = Float.NaN
    cachedBaseG = Float.NaN
    cachedBaseB = Float.NaN
    cachedBaseA = Float.NaN
    cachedEmissiveR = Float.NaN
    cachedEmissiveG = Float.NaN
    cachedEmissiveB = Float.NaN
    cachedEmissiveIntensity = Float.NaN
    cachedMetallic = Float.NaN
    cachedRoughness = Float.NaN
    cachedUvRepeatX = Float.NaN
    cachedUvRepeatY = Float.NaN
    cachedUnlit = -1
    cachedUvClue = Float.NaN
    cachedHorrorSkin = Float.NaN
    cachedSkinned = -1
    cullFaceEnabled = false
    GLES30.glDisable(GLES30.GL_CULL_FACE)
    GLES30.glCullFace(GLES30.GL_BACK)
    GLES30.glFrontFace(GLES30.GL_CCW)
  }

  fun isVisibleFrom(
    cam: CameraRenderState,
    wx: Float,
    wz: Float,
    maxDistSq: Float = 900f,
    marginCos: Float = -0.35f,
    cullByWalls: Boolean = false,
  ): Boolean {
    val tierDistFactor = when (currentPreset) {
      GraphicsQualityPreset.PERFORMANCE -> 0.45f
      GraphicsQualityPreset.LOW -> 0.65f
      GraphicsQualityPreset.MEDIUM -> 0.85f
      else -> 1.0f
    }
    val effMaxDistSq = maxDistSq * tierDistFactor
    val dx = wx - cam.pos.x
    val dz = wz - cam.pos.z
    val dSq = dx * dx + dz * dz
    if (dSq > effMaxDistSq) return false
    if (dSq >= 12f) {
      val hFwdLenSq = cam.forward.x * cam.forward.x + cam.forward.z * cam.forward.z
      if (hFwdLenSq > 0.06f && kotlin.math.abs(cam.forward.y) < 0.72f) {
        val invLen = 1f / kotlin.math.sqrt(dSq)
        val invFwd = 1f / kotlin.math.sqrt(hFwdLenSq)
        val dot = ((dx * cam.forward.x + dz * cam.forward.z) * invLen) * invFwd
        if (dot < marginCos) return false
      }
    }
    if (cullByWalls && StationMap.isOccludedByWalls(cam.pos.x, cam.pos.z, wx, wz)) {
      return false
    }
    return true
  }

  fun isVisibleNow(
    wx: Float,
    wz: Float,
    maxDistSq: Float = 900f,
    marginCos: Float = -0.35f,
    cullByWalls: Boolean = false,
  ): Boolean = isVisibleFrom(lastCamera, wx, wz, maxDistSq, marginCos, cullByWalls)

  fun drawContactShadow(wx: Float, wz: Float, sx: Float, sz: Float, alpha: Float = 0.58f) {
    val tex = pack?.contactShadowTex ?: return
    val prevCull = cullFaceEnabled
    setCullFace(false)
    setMaterial(diffuse = tex, baseColorHex = 0x050608, alpha = alpha, unlit = true)
    stack.push()
    stack.translate(wx, 0.022f, wz)
    stack.rotateX(-GlMath.HALF_PI)
    stack.scale(sx, sz, 1f)
    drawMesh(contactShadowMesh)
    stack.pop()
    setCullFace(prevCull)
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
    farPlane: Float = 64f,
    fogDensityOverride: Float? = null,
    ambientScale: Float = 1f,
    onDrawExtraOpaque: ((BunkerWorldShader, FloatArray) -> Unit)? = null,
    onDrawExtraTransparent: ((BunkerWorldShader, FloatArray) -> Unit)? = null,
  ) {
    lastCamera = cam
    val texPack = pack ?: return
    val isPerf = settings.preset == GraphicsQualityPreset.PERFORMANCE
    val wantsPostFx = !isPerf &&
      (settings.bloomEnabled || settings.sharpenAndChromaticEnabled || settings.filmGrainEnabled)
    computeTargetResolution(screenW, screenH, settings, targetDims)
    val renderW = targetDims[0]
    val renderH = targetDims[1]

    val needsFbo = wantsPostFx ||
      renderW != screenW ||
      renderH != screenH ||
      cam.damageFlash > 0.01f ||
      (!isPerf && cam.sanityRatio < 0.99f)

    val activeFbo = needsFbo && postFx.ensureTarget(renderW, renderH)

    if (activeFbo) {
      postFx.bindForScenePass()
    } else {
      GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
      GLES30.glViewport(0, 0, screenW, screenH)
    }

    GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    GLES30.glClearColor(0.002f, 0.004f, 0.007f, 1f)
    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

    val aspect = screenW.toFloat() / screenH.coerceAtLeast(1)
    GlMath.setPerspective(projMat, cam.fovDeg, aspect, 0.08f, farPlane)
    GlMath.setLookAt(
      viewMat,
      cam.pos.x, cam.pos.y, cam.pos.z,
      cam.pos.x + cam.forward.x, cam.pos.y + cam.forward.y, cam.pos.z + cam.forward.z,
      cam.up.x, cam.up.y, cam.up.z,
    )
    Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)

    val qualityTier = when (settings.preset) {
      GraphicsQualityPreset.PERFORMANCE -> 0
      GraphicsQualityPreset.LOW -> 1
      else -> 2
    }
    val maxLights = when (qualityTier) {
      0 -> 2
      1 -> 4
      else -> BunkerWorldShader.MAX_POINT_LIGHTS
    }
    val lightCount = gatherNearestLights(timeSec, cam.pos, extraPointLights, maxLights, qualityTier)

    val prog = shader.program
    prog.use()
    resetFrameShaderCache(settings.preset)
    prog.setInt("uQualityTier", qualityTier)
    prog.setMat4("uViewProj", viewProjMat)
    prog.setVec3("uCameraPos", cam.pos.x, cam.pos.y, cam.pos.z)
    prog.setVec3("uAmbientSky", 0.013f * ambientScale, 0.017f * ambientScale, 0.022f * ambientScale)
    prog.setVec3("uAmbientGround", 0.004f * ambientScale, 0.006f * ambientScale, 0.008f * ambientScale)
    prog.setVec3("uFogColor", 0.003f, 0.005f, 0.008f)
    prog.setFloat("uFogDensity", fogDensityOverride ?: if (isPerf) 0.114f else 0.094f)
    prog.setFloat("uExposure", settings.exposure * 0.84f)

    // Bind flashlight cookie on texture unit 2 (guaranteed orthonormal basis for any pitch)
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
    val uLenSq = ux * ux + uy * uy + uz * uz
    if (uLenSq < 1e-6f) {
      ux = 0f; uy = 1f; uz = 0f
    } else {
      val invU = 1f / kotlin.math.sqrt(uLenSq)
      ux *= invU; uy *= invU; uz *= invU
    }
    rx = fdy * uz - fdz * uy
    ry = fdz * ux - fdx * uz
    rz = fdx * uy - fdy * ux
    prog.setVec3("uFlashPos", cam.pos.x + fdx * 0.10f, cam.pos.y - 0.05f + fdy * 0.10f, cam.pos.z + fdz * 0.10f)
    prog.setVec3("uFlashDir", fdx, fdy, fdz)
    prog.setVec3("uFlashRight", rx, ry, rz)
    prog.setVec3("uFlashUp", ux, uy, uz)
    if (cam.uvMode) {
      prog.setVec3("uFlashColor", 0.65f, 0.38f, 1.0f)
      prog.setInt("uFlashUvMode", 1)
    } else {
      prog.setVec3("uFlashColor", 1.0f, 0.93f, 0.82f)
      prog.setInt("uFlashUvMode", 0)
    }
    prog.setFloat("uFlashIntensity", if (cam.flashlightOn) cam.flashlightIntensity else 0f)
    prog.setFloat("uFlashCosInner", 0.90f)
    prog.setFloat("uFlashCosOuter", 0.68f)
    prog.setFloat("uFlashRange", if (isPerf) 18f else if (qualityTier == 1) 22f else 26f)

    shader.setPointLights(pointPosArr, pointColArr, pointRangeArr, lightCount)

    prog.setInt("uDiffuseMap", 0)
    prog.setInt("uNormalMap", 1)
    cachedSkinned = 0
    shader.setSkinning(false)

    drawOpaqueWorld(timeSec, cam, texPack, settings)
    setCullFace(false)
    onDrawExtraOpaque?.invoke(shader, viewProjMat)
    setCullFace(false)

    // Transparent pass (decals, contact shadows, puddles, dust, volumetric shafts, halos)
    GLES30.glEnable(GLES30.GL_BLEND)
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
    GLES30.glDepthMask(false)
    drawTransparentWorld(timeSec, cam, texPack, settings)
    setCullFace(false)
    onDrawExtraTransparent?.invoke(shader, viewProjMat)
    setCullFace(false)
    GLES30.glDepthMask(true)
    GLES30.glDisable(GLES30.GL_BLEND)

    if (activeFbo) {
      val vig = if (wantsPostFx) 0.34f + (1f - cam.sanityRatio) * 0.44f else 0f
      postFx.renderToScreen(
        screenW = screenW,
        screenH = screenH,
        timeSec = timeSec,
        bloomStrength = if (wantsPostFx && settings.bloomEnabled) 0.42f else 0f,
        chromaticAmount = if (wantsPostFx && settings.sharpenAndChromaticEnabled) 0.0028f else 0f,
        grainAmount = if (wantsPostFx && settings.filmGrainEnabled) 0.030f else 0f,
        vignetteStrength = vig,
        damageFlash = cam.damageFlash,
      )
    }
  }

  private fun gatherNearestLights(
    timeSec: Float,
    camPos: Vec3,
    extra: List<DynamicPointLight>,
    maxLights: Int,
    qualityTier: Int,
  ): Int {
    var poolIdx = 0
    var candCount = 0
    val cutoffBase = if (qualityTier == 0) 18f else 28f

    fun pushLight(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float, intensity: Float, range: Float) {
      if (candCount >= candLights.size || poolIdx >= lightPool.size || intensity <= 0.01f) return
      val dx = x - camPos.x
      val dy = y - camPos.y
      val dz = z - camPos.z
      val dSq = dx * dx + dy * dy + dz * dz
      val maxReach = cutoffBase + range
      if (dSq > maxReach * maxReach) return
      val slot = lightPool[poolIdx++]
      slot.x = x; slot.y = y; slot.z = z
      slot.r = r; slot.g = g; slot.b = b
      slot.intensity = intensity; slot.range = range
      candLights[candCount] = slot
      candDistSq[candCount] = dSq
      candCount++
    }

    for (i in 0 until state.roomLights.size) {
      val rl = state.roomLights[i]
      var intens = rl.intensity * 0.82f
      if (rl.flicker) {
        val f = sin(timeSec * 14f + rl.phase) * sin(timeSec * 31f + rl.phase * 0.5f)
        if (f > 0.42f) intens *= 0.10f
      }
      val c = Color3.fromHex(rl.colorHex)
      pushLight(rl.x, StationMap.WALL_HEIGHT - 0.62f, rl.z, c.r, c.g, c.b, intens, rl.range * 0.88f)
    }
    for (i in 0 until state.bulkheads.size) {
      val bh = state.bulkheads[i]
      var intens = bh.intensity * 0.85f
      if (bh.flicker) {
        val f = sin(timeSec * 18f + bh.phase)
        if (f > 0.52f) intens *= 0.14f
      }
      val c = Color3.fromHex(bh.colorHex)
      pushLight(bh.x, bh.y, bh.z, c.r, c.g, c.b, intens, 5.4f)
    }
    for (i in 0 until state.keycards.size) {
      val k = state.keycards[i]
      if (!k.collected) {
        val c = Color3.fromHex(k.colorHex)
        pushLight(k.x, k.y + 0.18f, k.z, c.r, c.g, c.b, 0.72f, 3.4f)
      }
    }
    for (i in 0 until state.fuseItems.size) {
      val f = state.fuseItems[i]
      if (!f.collected) {
        pushLight(f.x, 0.85f, f.z, 1f, 0.65f, 0f, 0.85f, 3.6f)
      }
    }
    if (state.serverActive) {
      for (i in 0 until state.alarmBeacons.size) {
        val b = state.alarmBeacons[i]
        val pulse = 0.5f + 0.5f * sin(timeSec * 8f)
        pushLight(b.cx, StationMap.WALL_HEIGHT - 0.35f, b.cz, 1f, 0.10f, 0.10f, 3.8f * pulse, 14f)
      }
    }
    for (i in 0 until extra.size) {
      if (candCount >= candLights.size) break
      val l = extra[i]
      val dx = l.x - camPos.x
      val dy = l.y - camPos.y
      val dz = l.z - camPos.z
      val dSq = dx * dx + dy * dy + dz * dz
      val maxReach = cutoffBase + l.range
      if (dSq <= maxReach * maxReach) {
        candLights[candCount] = l
        candDistSq[candCount] = dSq
        candCount++
      }
    }

    val keep = candCount.coerceAtMost(maxLights)
    for (k in 0 until keep) {
      var bestIdx = k
      var bestD = candDistSq[k]
      for (j in k + 1 until candCount) {
        if (candDistSq[j] < bestD) {
          bestD = candDistSq[j]
          bestIdx = j
        }
      }
      if (bestIdx != k) {
        val tmpL = candLights[k]
        candLights[k] = candLights[bestIdx]
        candLights[bestIdx] = tmpL
        candDistSq[bestIdx] = candDistSq[k]
        candDistSq[k] = bestD
      }
      val l = candLights[k]!!
      pointPosArr[k * 3] = l.x
      pointPosArr[k * 3 + 1] = l.y
      pointPosArr[k * 3 + 2] = l.z
      pointColArr[k * 3] = l.r * l.intensity * 0.17f
      pointColArr[k * 3 + 1] = l.g * l.intensity * 0.17f
      pointColArr[k * 3 + 2] = l.b * l.intensity * 0.17f
      pointRangeArr[k] = l.range
    }
    return keep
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
    horrorSkin: Float = 0f,
  ) {
    val bc = Color3.fromHex(baseColorHex)
    val ec = Color3.fromHex(emissiveHex)
    applyMaterialUniforms(
      diffuse = diffuse,
      normal = normal,
      normalStrength = 1.25f,
      r = bc.r,
      g = bc.g,
      b = bc.b,
      alpha = alpha,
      emissiveR = ec.r,
      emissiveG = ec.g,
      emissiveB = ec.b,
      emissiveIntensity = emissiveIntensity,
      metallic = metallic,
      roughness = roughness,
      uvRepeatX = uvRepeatX,
      uvRepeatY = uvRepeatY,
      unlit = unlit,
      uvClue = if (uvClue) 1f else 0f,
      horrorSkin = horrorSkin,
    )
  }

  fun setMaterialLinear(
    diffuse: GlTexture? = null,
    normal: GlTexture? = null,
    r: Float = 1f,
    g: Float = 1f,
    b: Float = 1f,
    alpha: Float = 1f,
    emissiveHex: Int = 0x000000,
    emissiveR: Float = -1f,
    emissiveG: Float = -1f,
    emissiveB: Float = -1f,
    emissiveIntensity: Float = 0f,
    metallic: Float = 0.25f,
    roughness: Float = 0.7f,
    unlit: Boolean = false,
    horrorSkin: Float = 0f,
  ) {
    val er: Float
    val eg: Float
    val eb: Float
    if (emissiveR >= 0f && emissiveG >= 0f && emissiveB >= 0f) {
      er = emissiveR; eg = emissiveG; eb = emissiveB
    } else {
      val ec = Color3.fromHex(emissiveHex)
      er = ec.r; eg = ec.g; eb = ec.b
    }
    applyMaterialUniforms(
      diffuse = diffuse,
      normal = normal,
      normalStrength = 1.15f,
      r = r,
      g = g,
      b = b,
      alpha = alpha,
      emissiveR = er,
      emissiveG = eg,
      emissiveB = eb,
      emissiveIntensity = emissiveIntensity,
      metallic = metallic,
      roughness = roughness,
      uvRepeatX = 1f,
      uvRepeatY = 1f,
      unlit = unlit,
      uvClue = 0f,
      horrorSkin = horrorSkin,
    )
  }

  private fun applyMaterialUniforms(
    diffuse: GlTexture?,
    normal: GlTexture?,
    normalStrength: Float,
    r: Float,
    g: Float,
    b: Float,
    alpha: Float,
    emissiveR: Float,
    emissiveG: Float,
    emissiveB: Float,
    emissiveIntensity: Float,
    metallic: Float,
    roughness: Float,
    uvRepeatX: Float,
    uvRepeatY: Float,
    unlit: Boolean,
    uvClue: Float,
    horrorSkin: Float,
  ) {
    val p = shader.program
    val hasDiff = if (diffuse != null) 1 else 0
    if (diffuse != null && diffuse.id != cachedDiffuseId) {
      diffuse.bind(0)
      cachedDiffuseId = diffuse.id
    }
    if (hasDiff != cachedHasDiffuse) {
      p.setInt("uHasDiffuse", hasDiff)
      cachedHasDiffuse = hasDiff
    }

    val hasNorm = if (normal != null) 1 else 0
    if (normal != null) {
      if (normal.id != cachedNormalId) {
        normal.bind(1)
        cachedNormalId = normal.id
      }
      if (normalStrength != cachedNormalStrength) {
        p.setFloat("uNormalStrength", normalStrength)
        cachedNormalStrength = normalStrength
      }
    }
    if (hasNorm != cachedHasNormal) {
      p.setInt("uHasNormal", hasNorm)
      cachedHasNormal = hasNorm
    }

    if (r != cachedBaseR || g != cachedBaseG || b != cachedBaseB || alpha != cachedBaseA) {
      p.setVec4("uBaseColor", r, g, b, alpha)
      cachedBaseR = r; cachedBaseG = g; cachedBaseB = b; cachedBaseA = alpha
    }
    if (emissiveR != cachedEmissiveR || emissiveG != cachedEmissiveG || emissiveB != cachedEmissiveB) {
      p.setVec3("uEmissiveColor", emissiveR, emissiveG, emissiveB)
      cachedEmissiveR = emissiveR; cachedEmissiveG = emissiveG; cachedEmissiveB = emissiveB
    }
    if (emissiveIntensity != cachedEmissiveIntensity) {
      p.setFloat("uEmissiveIntensity", emissiveIntensity)
      cachedEmissiveIntensity = emissiveIntensity
    }
    if (metallic != cachedMetallic) {
      p.setFloat("uMetallic", metallic)
      cachedMetallic = metallic
    }
    if (roughness != cachedRoughness) {
      p.setFloat("uRoughness", roughness)
      cachedRoughness = roughness
    }
    if (uvRepeatX != cachedUvRepeatX || uvRepeatY != cachedUvRepeatY) {
      p.setVec2("uUvRepeat", uvRepeatX, uvRepeatY)
      cachedUvRepeatX = uvRepeatX; cachedUvRepeatY = uvRepeatY
    }
    val unlitInt = if (unlit) 1 else 0
    if (unlitInt != cachedUnlit) {
      p.setInt("uUnlit", unlitInt)
      cachedUnlit = unlitInt
    }
    if (uvClue != cachedUvClue) {
      p.setFloat("uUvClue", uvClue)
      cachedUvClue = uvClue
    }
    if (horrorSkin != cachedHorrorSkin) {
      p.setFloat("uHorrorSkin", horrorSkin)
      cachedHorrorSkin = horrorSkin
    }
  }

  fun drawMesh(mesh: GpuMesh) {
    shader.program.setMat4("uModel", stack.current)
    mesh.draw()
  }

  fun beginSkinnedNode(bones: FloatArray, boneCount: Int) {
    cachedSkinned = 1
    shader.setSkinning(true, bones, boneCount)
  }

  fun drawSkinnedPrimitiveOnly(mesh: SkinnedGpuMesh) {
    shader.program.setMat4("uModel", stack.current)
    mesh.draw()
  }

  fun endSkinnedNode() {
    if (cachedSkinned != 0) {
      cachedSkinned = 0
      shader.setSkinning(false)
    }
  }

  fun drawSkinnedMeshStatic(mesh: SkinnedGpuMesh) {
    if (cachedSkinned != 0) {
      cachedSkinned = 0
      shader.setSkinning(false)
    }
    shader.program.setMat4("uModel", stack.current)
    mesh.draw()
  }

  fun drawSkinnedMesh(mesh: SkinnedGpuMesh, bones: FloatArray, boneCount: Int) {
    shader.program.setMat4("uModel", stack.current)
    cachedSkinned = 1
    shader.setSkinning(true, bones, boneCount)
    mesh.draw()
    cachedSkinned = 0
    shader.setSkinning(false)
  }

  private fun drawOpaqueWorld(
    timeSec: Float,
    cam: CameraRenderState,
    texPack: BunkerTexturePack,
    settings: GraphicsSettings,
  ) {
    val useNormals = settings.preset != GraphicsQualityPreset.PERFORMANCE
    setCullFace(false)

    // 1. Floor & Ceiling (2 draw calls)
    setMaterial(
      diffuse = texPack.floorTex,
      normal = if (useNormals) texPack.floorNormalTex else null,
      metallic = 0.25f,
      roughness = 0.68f,
    )
    stack.push()
    stack.rotateX(-GlMath.HALF_PI)
    drawMesh(floorPlaneMesh)
    stack.pop()

    setMaterial(
      diffuse = texPack.ceilTex,
      normal = if (useNormals) texPack.ceilNormalTex else null,
      metallic = 0.42f,
      roughness = 0.72f,
    )
    stack.push()
    stack.translate(0f, StationMap.WALL_HEIGHT, 0f)
    stack.rotateX(GlMath.HALF_PI)
    drawMesh(floorPlaneMesh)
    stack.pop()

    // Closed world geometry safely uses hardware backface culling
    setCullFace(true)

    // 2. Neighbor-Culled & Batched Riveted Bunker Walls (1 draw call)
    setMaterial(
      diffuse = texPack.wallTex,
      normal = if (useNormals) texPack.wallNormalTex else null,
      metallic = 0.36f,
      roughness = 0.70f,
    )
    stack.push()
    drawMesh(batchedWallsMesh)
    stack.pop()

    // 3. Batched Static Architectural Metal (Trusses, Pipes, Troffers, Bulkheads, Door Frames, Lockers, Racks - 1 draw call)
    setMaterial(baseColorHex = 0x26313a, metallic = 0.82f, roughness = 0.34f)
    stack.push()
    drawMesh(batchedStaticMetalMesh)
    stack.pop()

    // 4. Airlock Blast Gates (split down the middle and retract left & right with hydraulic lock pins)
    val airlockColor = if (state.serverActive) 0x2e6f32 else 0x4d1818
    val airlockEmissive = if (state.serverActive) 0x164a1a else 0x5c1010
    val airFrac = state.airlockProgress.coerceIn(0f, 1f)
    val airSlide = (airFrac * airFrac * (3f - 2f * airFrac)) * 2.72f
    val airMoving = airFrac in 0.01f..0.98f
    val airLockPinRetract = (airFrac / 0.24f).coerceIn(0f, 1f)
    val airShudder = if (airMoving) sin(timeSec * 56f) * 0.008f else 0f
    val airSeamCol = if (state.serverActive) 0x39ff88 else 0xff3b30
    val airSeamInt = if (airMoving) 1.65f + 1.05f * sin(timeSec * 16f) else 1.25f
    for (ac in airlockCells) {
      if (!isVisibleFrom(cam, ac.x, ac.z, 1200f, cullByWalls = true)) continue
      val sideSign = if (ac.x < 0f) -1f else 1f
      stack.push()
      stack.translate(ac.x + sideSign * airSlide, StationMap.WALL_HEIGHT * 0.5f + airShudder, ac.z)
      setMaterial(
        baseColorHex = airlockColor,
        emissiveHex = airlockEmissive,
        emissiveIntensity = if (airMoving) 0.95f + 0.25f * sin(timeSec * 12f) else 0.65f,
        metallic = 0.85f,
        roughness = 0.28f,
      )
      drawMesh(airlockDoorMesh)
      // Mechanical center-seam locking deadbolt clamps retracting outward at start of opening
      setMaterial(baseColorHex = 0x37474f, metallic = 0.92f, roughness = 0.22f)
      for (boltY in floatArrayOf(-1.45f, 1.45f)) {
        stack.push()
        stack.translate(-sideSign * (StationMap.CELL_SIZE * 0.5f - 0.06f - airLockPinRetract * 0.24f), boltY, 0f)
        stack.scale(2.4f, 2.2f, 4.4f)
        drawMesh(readerLedMesh)
        stack.pop()
      }
      // Glowing vertical split-seam bar along the center parting edge of each blast slab
      setMaterial(
        baseColorHex = airSeamCol,
        emissiveHex = airSeamCol,
        emissiveIntensity = airSeamInt,
        unlit = true,
      )
      stack.push()
      stack.translate(-sideSign * (StationMap.CELL_SIZE * 0.5f - 0.045f), 0f, 0f)
      stack.scale(1.5f, (StationMap.WALL_HEIGHT - 0.16f) / 2.88f, 0.54f / 0.165f)
      drawMesh(doorSeamStripMesh)
      stack.pop()
      stack.pop()
    }

    // 5. Suspended Troffer Rods & Bulbs (culled by distance/frustum/walls)
    state.roomLights.forEachIndexed { idx, cfg ->
      if (!isVisibleFrom(cam, cfg.x, cfg.z, 950f, cullByWalls = true)) return@forEachIndexed
      stack.push()
      stack.translate(cfg.x, StationMap.WALL_HEIGHT, cfg.z)
      stack.rotateY(cfg.rotY)

      setMaterial(baseColorHex = 0x3b4852, metallic = 0.86f, roughness = 0.28f)
      stack.push(); stack.translate(-0.62f, -0.22f, 0f); drawMesh(rodMesh); stack.pop()
      stack.push(); stack.translate(0.62f, -0.22f, 0f); drawMesh(rodMesh); stack.pop()

      stack.push()
      stack.translate(0f, -0.44f, 0f)
      if (cfg.flicker) {
        val sway = sin(timeSec * 1.4f + cfg.phase) * 0.012f
        stack.rotateZ((if (idx % 2 == 0) 0.068f else -0.058f) + sway)
      }

      var tubeGlow = 1.15f
      if (cfg.flicker) {
        val wave = 0.5f + 0.5f * sin(timeSec * 16.5f + cfg.phase) * sin(timeSec * 6.8f + cfg.phase * 1.3f)
        tubeGlow = if (wave > 0.72f) 0.14f + 0.22f * wave else 0.78f + 0.44f * wave
      }
      setMaterial(baseColorHex = 0xeff5f2, emissiveHex = cfg.colorHex, emissiveIntensity = tubeGlow, unlit = true)
      stack.push(); stack.translate(0f, -0.035f, 0.09f); stack.rotateZ(GlMath.HALF_PI); drawMesh(tubeMesh); stack.pop()

      setMaterial(baseColorHex = 0x2d353b, emissiveHex = cfg.colorHex, emissiveIntensity = if (cfg.flicker) 0.18f else tubeGlow * 0.85f, unlit = !cfg.flicker)
      stack.push(); stack.translate(0f, -0.035f, -0.09f); stack.rotateZ(GlMath.HALF_PI); drawMesh(tubeMesh); stack.pop()

      stack.pop()
      stack.pop()
    }

    // 6. Wall Bulkhead Domes & Cages + Alarm Beacons (culled)
    for (bh in state.bulkheads) {
      if (!isVisibleFrom(cam, bh.x, bh.z, 850f, cullByWalls = true)) continue
      stack.push()
      stack.translate(bh.x, bh.y, bh.z)
      stack.rotateY(bh.rotY)

      val glow = if (bh.flicker) {
        val sputter = 0.5f + 0.5f * sin(timeSec * 18f + bh.phase) * cos(timeSec * 7.5f + bh.phase)
        0.20f + 1.15f * sputter * sputter
      } else {
        1.15f + 0.15f * sin(timeSec * 2.4f + bh.phase)
      }
      setMaterial(baseColorHex = 0xeeeeee, emissiveHex = bh.colorHex, emissiveIntensity = glow, unlit = true)
      stack.push(); stack.translate(0f, 0f, 0.05f); stack.scale(0.85f, 1.35f, 0.55f); drawMesh(bulkheadDomeMesh); stack.pop()

      setMaterial(baseColorHex = 0x3b4852, metallic = 0.88f, roughness = 0.25f)
      stack.push(); stack.translate(0f, 0f, 0.08f); stack.scale(0.9f, 1.38f, 1f); drawMesh(bulkheadCageMesh); stack.pop()
      stack.pop()
    }

    for (b in state.alarmBeacons) {
      if (!isVisibleFrom(cam, b.cx, b.cz, 950f, cullByWalls = true)) continue
      setMaterial(baseColorHex = 0x1e262d, metallic = 0.86f, roughness = 0.28f)
      stack.push(); stack.translate(b.cx, StationMap.WALL_HEIGHT - 0.06f, b.cz); drawMesh(beaconHousingMesh); stack.pop()

      val s = 0.5f + 0.5f * sin(timeSec * 7.8f)
      val strobe = if (state.serverActive) 0.35f + 1.55f * (s * s) else 0.22f
      setMaterial(baseColorHex = 0x3b0808, emissiveHex = 0xff1e1e, emissiveIntensity = strobe, unlit = state.serverActive)
      stack.push(); stack.translate(b.cx, StationMap.WALL_HEIGHT - 0.16f, b.cz); drawMesh(beaconDomeMesh); stack.pop()
    }

    // 7. Room Signage Plaques (single-sided quad)
    setCullFace(false)
    state.roomSigns.forEachIndexed { idx, s ->
      if (!isVisibleFrom(cam, s.x, s.z, 750f, cullByWalls = true)) return@forEachIndexed
      setMaterial(diffuse = signTextures.getOrNull(idx), unlit = false, emissiveHex = s.accentHex, emissiveIntensity = 0.25f)
      stack.push()
      stack.translate(s.x, 3.45f, s.z)
      stack.rotateY(s.rotY)
      drawMesh(signMesh)
      stack.pop()
    }

    // 8. Room Dynamic / Detail Props (CRTs, Beds, Autopsy, Bio Specimen, Rack LEDs, Terminal, Generator Turbine, Fuse Slots)
    setCullFace(true)
    if (isVisibleFrom(cam, state.secDeskPos.x, state.secDeskPos.z, 750f, cullByWalls = true)) {
      val crtGlow = 0.66f + 0.16f * sin(timeSec * 5.2f)
      setMaterial(baseColorHex = 0x121a1e, emissiveHex = 0x19994a, emissiveIntensity = crtGlow, roughness = 0.18f, metallic = 0.35f)
      stack.push(); stack.translate(state.secDeskPos.x - 0.38f, 1.1f, state.secDeskPos.z); drawMesh(crtMesh); stack.pop()
      stack.push(); stack.translate(state.secDeskPos.x + 0.38f, 1.1f, state.secDeskPos.z); drawMesh(crtMesh); stack.pop()
    }

    for (bp in state.hospitalBedPositions) {
      if (!isVisibleFrom(cam, bp.x, bp.z, 700f, cullByWalls = true)) continue
      stack.push()
      stack.translate(bp.x, 0f, bp.z)
      stack.rotateY(0.2f)
      setMaterial(baseColorHex = 0x45525c, metallic = 0.85f, roughness = 0.28f)
      stack.push(); stack.translate(0f, 0.55f, 0f); drawMesh(bedFrameMesh); stack.pop()
      setMaterial(baseColorHex = 0x767f7a, metallic = 0.08f, roughness = 0.88f)
      stack.push(); stack.translate(0f, 0.70f, 0f); drawMesh(bedMattressMesh); stack.pop()
      stack.pop()
    }

    if (isVisibleFrom(cam, state.morgTablePos.x, state.morgTablePos.z, 700f, cullByWalls = true)) {
      setMaterial(baseColorHex = 0x4b5963, metallic = 0.85f, roughness = 0.26f)
      stack.push(); stack.translate(state.morgTablePos.x, 0.45f, state.morgTablePos.z); drawMesh(autopsyMesh); stack.pop()
    }

    if (isVisibleFrom(cam, state.bioTankPos.x, state.bioTankPos.z, 700f, cullByWalls = true)) {
      setMaterial(baseColorHex = 0x0b1d14, roughness = 0.65f)
      stack.push()
      stack.translate(state.bioTankPos.x - 0.65f, 1.5f + sin(timeSec * 1.4f) * 0.08f, state.bioTankPos.z)
      stack.rotateY(sin(timeSec * 0.55f) * 0.45f)
      stack.rotateZ(cos(timeSec * 0.85f) * 0.08f)
      drawMesh(specimenMesh)
      stack.pop()
    }

    state.serverRackPositions.forEachIndexed { idx, rp ->
      if (!isVisibleFrom(cam, rp.x, rp.z, 700f, cullByWalls = true)) return@forEachIndexed
      val ledHex = if (idx == 0 || state.serverActive) 0x2de074 else 0xc62828
      val blinkInt = if (state.serverActive) {
        0.72f + 0.48f * abs(sin(timeSec * (7.5f + idx * 3.1f)))
      } else {
        0.55f + 0.45f * sin(timeSec * 2.8f + idx * 1.7f)
      }
      setMaterial(baseColorHex = ledHex, emissiveHex = ledHex, emissiveIntensity = blinkInt, unlit = true)
      stack.push(); stack.translate(rp.x, 1.95f, rp.z + 0.44f); drawMesh(rackLedMesh); stack.pop()
    }

    if (isVisibleFrom(cam, state.serverTerminalPos.x, state.serverTerminalPos.z, 800f, cullByWalls = true)) {
      setMaterial(baseColorHex = 0x202b34, metallic = 0.82f, roughness = 0.28f)
      stack.push(); stack.translate(state.serverTerminalPos.x, 0.625f, state.serverTerminalPos.z); drawMesh(termConsoleMesh); stack.pop()
      val termTex = if (state.serverActive) texPack.termActiveTex else texPack.termIdleTex
      setCullFace(false)
      setMaterial(diffuse = termTex, unlit = true)
      stack.push(); stack.translate(state.serverTerminalPos.x, 1.56f, state.serverTerminalPos.z + 0.16f); drawMesh(termScreenMesh); stack.pop()
      setCullFace(true)
    }

    if (isVisibleFrom(cam, state.genTurbinePos.x, state.genTurbinePos.z, 850f, cullByWalls = true)) {
      val spinAngle = timeSec * (0.4f + state.fusesInstalled * 1.85f)
      val vibY = if (state.fusesInstalled > 0) sin(timeSec * 44f) * (0.002f * state.fusesInstalled) else 0f
      setMaterial(baseColorHex = 0x4b5963, metallic = 0.85f, roughness = 0.26f)
      stack.push()
      stack.translate(state.genTurbinePos.x, 1.05f + vibY, state.genTurbinePos.z)
      stack.rotateZ(GlMath.HALF_PI)
      stack.rotateY(spinAngle)
      drawMesh(turbineMesh)
      stack.pop()
    }

    if (isVisibleFrom(cam, state.panelPos.x, state.panelPos.z, 800f, cullByWalls = true)) {
      for (i in 0 until 3) {
        val installed = i < state.fusesInstalled
        val col = if (installed) 0x2de074 else 0xc62828
        val fuseGlow = if (installed) 1.05f + 0.20f * sin(timeSec * 4.5f + i) else 0.65f + 0.45f * sin(timeSec * 6f + i)
        setMaterial(baseColorHex = 0x111111, emissiveHex = col, emissiveIntensity = fuseGlow, unlit = true)
        stack.push()
        stack.translate(state.panelPos.x + (i - 1) * 0.28f, 1.62f, state.panelPos.z + 0.26f)
        drawMesh(fuseSlotMesh)
        stack.pop()
      }
    }

    // 9. Bi-Parting Sliding Armored Security Doors (hydraulic lock pins, damped settle & animated scanner)
    state.doors.forEachIndexed { idx, d ->
      if (!isVisibleFrom(cam, d.x, d.z, 900f, cullByWalls = true)) return@forEachIndexed
      stack.push()
      stack.translate(d.x, 0f, d.z)
      stack.rotateY(d.rotY)

      val p = d.openProgress.coerceIn(0f, 1f)
      val isSliding = p in 0.01f..0.98f
      val ledHex = when {
        d.unlocked -> 0x2de074
        d.reqKeycard == 1 -> 0x29b6f6
        else -> 0xff3b30
      }
      val readerGlow = if (isSliding) {
        1.45f + 1.15f * abs(sin(timeSec * 22f))
      } else if (d.unlocked) {
        0.92f + 0.36f * sin(timeSec * 4.2f + idx)
      } else {
        0.85f + 0.45f * sin(timeSec * 6.5f + idx)
      }
      for (zOff in floatArrayOf(-0.33f, 0.33f)) {
        setMaterial(baseColorHex = ledHex, emissiveHex = ledHex, emissiveIntensity = readerGlow, unlit = true)
        stack.push(); stack.translate(1.58f, 1.48f, zOff); drawMesh(readerLedMesh); stack.pop()
      }

      val slideEase = p * p * (3f - 2f * p)
      val endSettle = if (p > 0.84f && p < 0.999f) sin((p - 0.84f) * 32f) * (1f - p) * 0.055f else 0f
      val shudder = if (isSliding) sin(timeSec * 54f + idx) * 0.0045f else 0f
      val slideOffset = (slideEase + endSettle) * 1.32f + shudder
      val boltRetract = (p / 0.22f).coerceIn(0f, 1f) * 0.14f
      val seamGlow = if (isSliding) 1.65f + 1.15f * abs(sin(timeSec * 16f + idx)) else 1.15f

      // Left leaf: closed center at -0.705f, splits outward to -X
      setMaterial(
        diffuse = doorLeafTextures.getOrNull(idx),
        normal = if (useNormals) texPack.doorNormalTex else null,
        metallic = 0.78f,
        roughness = 0.34f,
      )
      stack.push()
      stack.translate(-0.705f - slideOffset, 1.47f, 0f)
      drawMesh(doorLeafMesh)
      // Mechanical hydraulic locking clamps retracting inside leaf edge before/while parting
      setMaterial(baseColorHex = 0x37474f, metallic = 0.90f, roughness = 0.24f)
      for (ly in floatArrayOf(-1.12f, 1.12f)) {
        stack.push(); stack.translate(0.62f - boltRetract, ly, 0f); stack.scale(1.3f, 1.8f, 2.75f); drawMesh(readerLedMesh); stack.pop()
      }
      setMaterial(
        baseColorHex = ledHex,
        emissiveHex = ledHex,
        emissiveIntensity = seamGlow,
        unlit = true,
      )
      stack.push(); stack.translate(0.692f, 0f, 0f); drawMesh(doorSeamStripMesh); stack.pop()
      stack.pop()

      // Right leaf: closed center at +0.705f, splits outward to +X
      setMaterial(
        diffuse = doorLeafTextures.getOrNull(idx),
        normal = if (useNormals) texPack.doorNormalTex else null,
        metallic = 0.78f,
        roughness = 0.34f,
      )
      stack.push()
      stack.translate(0.705f + slideOffset, 1.47f, 0f)
      drawMesh(doorLeafMesh)
      setMaterial(baseColorHex = 0x37474f, metallic = 0.90f, roughness = 0.24f)
      for (ly in floatArrayOf(-1.12f, 1.12f)) {
        stack.push(); stack.translate(-0.62f + boltRetract, ly, 0f); stack.scale(1.3f, 1.8f, 2.75f); drawMesh(readerLedMesh); stack.pop()
      }
      setMaterial(
        baseColorHex = ledHex,
        emissiveHex = ledHex,
        emissiveIntensity = seamGlow,
        unlit = true,
      )
      stack.push(); stack.translate(-0.692f, 0f, 0f); drawMesh(doorSeamStripMesh); stack.pop()
      stack.pop()

      stack.pop()
    }

    // 10. Interactive Locker Doors (damped hinge swing)
    for (lk in state.lockers) {
      if (!isVisibleFrom(cam, lk.x, lk.z, 680f, cullByWalls = true)) continue
      stack.push()
      stack.translate(lk.x, 0f, lk.z)
      stack.rotateY(lk.yaw)
      setMaterial(diffuse = texPack.lockerTex, metallic = 0.72f, roughness = 0.34f)
      stack.push()
      stack.translate(-0.42f, 1.12f, 0.40f)
      stack.rotateY(-lk.openProgress * 1.45f)
      stack.translate(0.42f, 0f, 0f)
      drawMesh(lockerFrontMesh)
      stack.pop()
      stack.pop()
    }

    // 11. Collectibles (Lore Boxes, Fuses, Clue Notes, Keycards, Supplies — subtle eerie glints)
    for (lore in state.loreItems) {
      if (lore.collected || !isVisibleFrom(cam, lore.x, lore.z, 520f, cullByWalls = true)) continue
      setMaterial(baseColorHex = 0x168092, emissiveHex = 0x0b5260, emissiveIntensity = 0.45f + 0.16f * sin(timeSec * 3.1f), metallic = 0.55f, roughness = 0.3f)
      stack.push()
      stack.translate(lore.x, 0.96f + sin(timeSec * 2.2f) * 0.045f, lore.z)
      stack.rotateY(timeSec * 0.85f)
      stack.rotateX(sin(timeSec * 1.7f) * 0.10f)
      drawMesh(loreBoxMesh)
      stack.pop()
    }

    for (fuse in state.fuseItems) {
      if (fuse.collected || !isVisibleFrom(cam, fuse.x, fuse.z, 520f, cullByWalls = true)) continue
      setMaterial(baseColorHex = 0xc68214, emissiveHex = 0x8c5206, emissiveIntensity = 0.50f + 0.18f * sin(timeSec * 4.0f), metallic = 0.65f, roughness = 0.25f)
      stack.push()
      stack.translate(fuse.x, 0.72f + sin(timeSec * 2.6f) * 0.055f, fuse.z)
      stack.rotateY(timeSec * 1.25f)
      stack.rotateZ(GlMath.HALF_PI + sin(timeSec * 2.0f) * 0.10f)
      drawMesh(fuseItemMesh)
      stack.pop()
    }

    setCullFace(false)
    state.clueItems.forEachIndexed { idx, c ->
      if (c.discovered || !isVisibleFrom(cam, c.x, c.z, 480f, cullByWalls = true)) return@forEachIndexed
      setMaterial(diffuse = clueTextures.getOrNull(idx), emissiveHex = 0x3b321f, emissiveIntensity = 0.35f + 0.12f * sin(timeSec * 2.6f + idx))
      stack.push()
      stack.translate(c.x, 1.35f + sin(timeSec * 1.9f + idx) * 0.025f, c.z)
      stack.rotateY(sin(timeSec * 1.1f + idx) * 0.25f)
      drawMesh(clueMesh)
      stack.pop()
    }

    setCullFace(true)
    state.keycards.forEachIndexed { idx, k ->
      if (k.collected || !isVisibleFrom(cam, k.x, k.z, 480f, cullByWalls = true)) return@forEachIndexed
      setMaterial(diffuse = keycardTextures.getOrNull(idx), emissiveHex = k.colorHex, emissiveIntensity = 0.42f + 0.20f * sin(timeSec * 4.2f + idx), metallic = 0.45f, roughness = 0.25f)
      stack.push()
      stack.translate(k.x, k.y + sin(timeSec * 2.8f + idx) * 0.045f, k.z)
      stack.rotateY(timeSec * 1.45f)
      stack.rotateX(sin(timeSec * 2.1f + idx) * 0.14f)
      drawMesh(keycardMesh)
      stack.pop()
    }

    for (s in state.supplyItems) {
      if (s.collected || !isVisibleFrom(cam, s.x, s.z, 480f, cullByWalls = true)) continue
      val col: Int
      val emi: Int
      val mesh: GpuMesh
      when (s.type) {
        SupplyType.BATTERY -> { col = 0x28995a; emi = 0x165e34; mesh = supplyBattMesh }
        SupplyType.MEDKIT -> { col = 0xb22d2d; emi = 0x6e1414; mesh = supplyMedMesh }
        SupplyType.FLARE -> { col = 0xbf4d28; emi = 0x7a240a; mesh = supplyBattMesh }
        SupplyType.TASER -> { col = 0x168da8; emi = 0x0b5268; mesh = supplyTaserMesh }
        SupplyType.PILL -> { col = 0x3b76a8; emi = 0x1e4366; mesh = supplyPillMesh }
      }
      setMaterial(baseColorHex = col, emissiveHex = emi, emissiveIntensity = 0.45f + 0.15f * sin(timeSec * 3.4f + s.x), roughness = 0.28f)
      stack.push()
      stack.translate(s.x, 0.62f + sin(timeSec * 2.4f + s.x) * 0.045f, s.z)
      stack.rotateY(timeSec * 1.15f)
      stack.rotateZ(sin(timeSec * 1.8f + s.z) * 0.08f)
      drawMesh(mesh)
      stack.pop()
    }
    setCullFace(false)
  }

  private fun drawTransparentWorld(
    timeSec: Float,
    cam: CameraRenderState,
    texPack: BunkerTexturePack,
    settings: GraphicsSettings,
  ) {
    setCullFace(false)
    // Blood Floor Stains
    setMaterial(diffuse = texPack.stainTex, alpha = 0.88f, unlit = false)
    for ((pos, rotZ) in state.stainPositions) {
      if (!isVisibleFrom(cam, pos.x, pos.z, 620f, cullByWalls = true)) continue
      stack.push()
      stack.translate(pos.x, 0.015f, pos.z)
      stack.rotateX(-GlMath.HALF_PI)
      stack.rotateZ(rotZ)
      drawMesh(stainPlaneMesh)
      stack.pop()
    }

    // Wet Puddles
    setMaterial(
      baseColorHex = 0x091015,
      alpha = 0.68f,
      metallic = if (settings.reflectionsEnabled) 0.90f else 0.45f,
      roughness = 0.05f,
    )
    for (p in state.puddleZones) {
      if (!isVisibleFrom(cam, p.x, p.z, 680f, cullByWalls = true)) continue
      stack.push()
      stack.translate(p.x, 0.01f, p.z)
      stack.rotateX(-GlMath.HALF_PI)
      stack.rotateZ(p.rotY)
      stack.scale(p.radius * 1.25f, p.radius * 0.82f, 1f)
      drawMesh(puddleDiscMesh)
      stack.pop()
    }

    // Bio-containment green tank cylinder
    if (isVisibleFrom(cam, state.bioTankPos.x, state.bioTankPos.z, 720f, cullByWalls = true)) {
      setMaterial(
        baseColorHex = 0x1e8449,
        alpha = 0.52f,
        emissiveHex = 0x11522b,
        emissiveIntensity = 0.55f,
        roughness = 0.12f,
      )
      stack.push()
      stack.translate(state.bioTankPos.x - 0.65f, 1.45f, state.bioTankPos.z)
      drawMesh(tankGlassMesh)
      stack.pop()
    }

    // Wall Blood Graffiti & UV Clues
    state.wallDecals.forEachIndexed { idx, dc ->
      if (!isVisibleFrom(cam, dc.x, dc.z, 620f, cullByWalls = true)) return@forEachIndexed
      setMaterial(
        diffuse = decalTextures.getOrNull(idx),
        alpha = if (dc.isUv) 0.95f else 0.88f,
        unlit = false,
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
        if (!isVisibleFrom(cam, rl.x, rl.z, 720f, cullByWalls = true)) return@forEachIndexed
        if (idx % 2 == 0 || !rl.flicker) {
          setMaterial(baseColorHex = rl.colorHex, alpha = 0.028f, unlit = true)
          stack.push()
          stack.translate(rl.x, StationMap.WALL_HEIGHT - 1.98f, rl.z)
          drawMesh(shaftMesh)
          stack.pop()
        }
        setMaterial(diffuse = texPack.haloTex, baseColorHex = rl.colorHex, alpha = 0.16f, unlit = true)
        stack.push()
        stack.translate(rl.x, StationMap.WALL_HEIGHT - 0.50f, rl.z)
        stack.rotateY(GlMath.atan2Yaw(cam.pos.x - rl.x, cam.pos.z - rl.z))
        stack.scale(2.7f, 1.15f, 1f)
        drawMesh(haloMesh)
        stack.pop()
      }
    }

    // Floating dust motes (skipped on PERFORMANCE preset)
    if (settings.preset != GraphicsQualityPreset.PERFORMANCE) {
      setMaterial(diffuse = texPack.haloTex, baseColorHex = 0xc6d4cc, alpha = 0.24f, unlit = true)
      val count = if (settings.preset == GraphicsQualityPreset.LOW) 40 else 95
      val dust = state.dustPositions
      for (i in 0 until count) {
        val dx = dust[i * 3]
        val dy = dust[i * 3 + 1] + sin(timeSec * 0.7f + i) * 0.12f
        val dz = dust[i * 3 + 2]
        val dSq = (dx - cam.pos.x) * (dx - cam.pos.x) + (dz - cam.pos.z) * (dz - cam.pos.z)
        if (dSq > 120f) continue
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
    glbCache.disposeAll()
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

  @Volatile var farPlane: Float = 64f
  @Volatile var fogDensityOverride: Float? = null
  @Volatile var ambientScale: Float = 1f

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
  @Volatile private var pendingReinit = false
  private var avgRenderMs = 15f
  private var adaptiveMul = 1.0f
  private var adaptiveCooldown = 0
  private var cachedEffectiveSettings: GraphicsSettings = graphicsSettings
  private var cachedSourceSettings: GraphicsSettings = graphicsSettings
  private var cachedAdaptiveMul = 1.0f

  fun requestGlReinit() {
    pendingReinit = true
  }

  private fun reportGlFailure(phase: String, t: Throwable) {
    Log.e("BunkerGlRenderer", "GL error during $phase", t)
    if (!glFailed) {
      glFailed = true
      glReady = false
      val msg = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
      onError?.invoke("3D grafik motoru başlatılamadı ($phase): $msg")
    }
  }

  private fun performGlInit() {
    avgRenderMs = 15f
    adaptiveMul = 1.0f
    adaptiveCooldown = 45
    if (hubRenderer != null) {
      hubRenderer.initGlResources(graphicsSettings)
    } else {
      worldRenderer.initGlResources(graphicsSettings)
    }
    onInitExtraGl?.invoke(worldRenderer)
  }

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    try {
      glFailed = false
      pendingReinit = false
      performGlInit()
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

  private fun resolveAdaptiveSettings(): GraphicsSettings {
    val src = graphicsSettings
    val canAdapt = src.preset != GraphicsQualityPreset.PERFORMANCE &&
      src.preset != GraphicsQualityPreset.EXTREME_4K &&
      src.preset != GraphicsQualityPreset.CUSTOM
    val mul = if (canAdapt) adaptiveMul else 1.0f
    if (src != cachedSourceSettings || mul != cachedAdaptiveMul) {
      cachedSourceSettings = src
      cachedAdaptiveMul = mul
      cachedEffectiveSettings = if (mul >= 0.999f) {
        src
      } else {
        src.copy(resolutionScale = (src.resolutionScale * mul).coerceAtLeast(0.54f))
      }
    }
    return cachedEffectiveSettings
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
      if (pendingReinit) {
        pendingReinit = false
        performGlInit()
      }
      val now = System.nanoTime()
      val dt = ((now - lastNanos) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.08f)
      lastNanos = now
      elapsedSec += dt

      frameExtraLights.clear()
      onUpdateFrame?.invoke(dt, elapsedSec, this)

      val effSettings = resolveAdaptiveSettings()
      val renderStartNs = System.nanoTime()
      if (hubRenderer != null) {
        hubRenderer.renderFrame(
          screenW = surfaceW,
          screenH = surfaceH,
          timeSec = elapsedSec,
          cam = camera,
          settings = effSettings,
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
          settings = effSettings,
          extraPointLights = frameExtraLights,
          farPlane = farPlane,
          fogDensityOverride = fogDensityOverride,
          ambientScale = ambientScale,
          onDrawExtraOpaque = onDrawExtraOpaque,
          onDrawExtraTransparent = onDrawExtraTransparent,
        )
      }
      val renderMs = (System.nanoTime() - renderStartNs) / 1_000_000f
      avgRenderMs = avgRenderMs * 0.90f + renderMs * 0.10f
      if (adaptiveCooldown > 0) {
        adaptiveCooldown--
      } else {
        if (avgRenderMs > 26.0f && adaptiveMul > 0.78f) {
          adaptiveMul = if (adaptiveMul > 0.92f) 0.88f else 0.78f
          adaptiveCooldown = 140
          avgRenderMs = 19.0f
        } else if (avgRenderMs < 13.5f && adaptiveMul < 1.0f) {
          adaptiveMul = if (adaptiveMul < 0.84f) 0.88f else 1.0f
          adaptiveCooldown = 180
          avgRenderMs = 15.5f
        }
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
