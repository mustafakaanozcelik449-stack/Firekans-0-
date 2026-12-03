package com.example.gles.engine

import android.opengl.GLES30
import com.example.gles.core.CharacterTextures
import com.example.gles.core.Color3
import com.example.gles.core.EntityAnimState
import com.example.gles.core.GlMath
import com.example.gles.core.GlbAnimator
import com.example.gles.core.GlbMatOverride
import com.example.gles.core.GlbModelAsset
import com.example.gles.core.GpuMesh
import com.example.gles.core.MaterialTexPair
import com.example.gles.core.MeshBuilders
import com.example.gles.core.SculptedMeshes
import com.example.gles.entities.BaseMonster
import com.example.gles.world.StationMap
import com.example.gles.world.StationWorldRenderer
import com.example.gles.world.StationWorldState
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class RemoteAvatarState(
  val id: String,
  var name: String,
  var x: Float = 0f,
  var z: Float = 0f,
  var yaw: Float = 0f,
  var crouching: Boolean = false,
  var flashlightOn: Boolean = true,
  var uvMode: Boolean = false,
  var alive: Boolean = true,
  var hiding: Boolean = false,
  var sprinting: Boolean = false,
  var sanity: Float = 100f,
  var micLevel: Float = 0f,
  var targetX: Float = 0f,
  var targetZ: Float = 0f,
  var targetYaw: Float = 0f,
)

class RemotePlayerGlRenderer {
  private lateinit var torsoMesh: GpuMesh
  private lateinit var vestMesh: GpuMesh
  private lateinit var craniumMesh: GpuMesh
  private lateinit var limbMesh: GpuMesh
  private lateinit var roundedBox: GpuMesh
  private lateinit var sphereMesh: GpuMesh
  private lateinit var cylMesh: GpuMesh
  private lateinit var torusMesh: GpuMesh
  private lateinit var coneMesh: GpuMesh
  private lateinit var suitPair: MaterialTexPair
  private lateinit var armorPair: MaterialTexPair

  private var soldierAsset: GlbModelAsset? = null
  private var soldierAnimator: GlbAnimator? = null
  private val prevPositions = HashMap<String, Pair<Float, Float>>()
  private val stridePhases = HashMap<String, Float>()
  private val animStates = HashMap<String, EntityAnimState>()
  private val accentPalette = intArrayOf(0x00e5ff, 0x39ff88, 0xffab00, 0xff5252, 0x448aff, 0xb388ff)

  fun initGl(renderer: StationWorldRenderer) {
    val meshes = renderer.meshes
    val textures = renderer.textures
    val texSize = renderer.entityTexSize.coerceIn(192, 512)
    val aniso = if (renderer.lowMemoryMode) 1 else 4

    soldierAsset = renderer.loadGlbModel("models/npc_soldier_m.glb")
    soldierAnimator = soldierAsset?.let { GlbAnimator(it) }

    try {
      suitPair = CharacterTextures.createTacticalSuitPair(textures, 0x22303a, 0x0e141a, size = texSize, anisotropy = aniso)
      armorPair = CharacterTextures.createRustedArmorPair(textures, size = texSize, anisotropy = aniso)
    } catch (_: OutOfMemoryError) {
      suitPair = CharacterTextures.createTacticalSuitPair(textures, 0x22303a, 0x0e141a, size = 192, anisotropy = 1)
      armorPair = CharacterTextures.createRustedArmorPair(textures, size = 192, anisotropy = 1)
    }

    torsoMesh = meshes.track(SculptedMeshes.createHumanTorso(female = false))
    vestMesh = meshes.track(SculptedMeshes.createTacticalVest(female = false))
    craniumMesh = meshes.track(SculptedMeshes.createHumanCranium())
    limbMesh = meshes.track(SculptedMeshes.createTaperedLimb(0.92f, 1.08f, 0.72f, sectors = 18))
    roundedBox = meshes.track(SculptedMeshes.createRoundedBox(1f, 1f, 1f, power = 0.25f, rings = 10, sectors = 18))
    sphereMesh = meshes.track(MeshBuilders.createSphere(1f, 14, 18))
    cylMesh = meshes.track(MeshBuilders.createCylinder(1f, 1f, 1f, 16))
    torusMesh = meshes.track(MeshBuilders.createTorus(1f, 0.22f, 8, 18))
    coneMesh = meshes.track(MeshBuilders.createCylinder(0.02f, 0.85f, 3.8f, 18, openEnded = true))
  }

  fun drawOpaque(renderer: StationWorldRenderer, remotes: Collection<RemoteAvatarState>, timeSec: Float = 0f) {
    if (remotes.isEmpty()) return
    val st = renderer.stack
    val glb = soldierAsset
    val anim = soldierAnimator
    for (r in remotes) {
      if (!r.alive || r.hiding) continue
      if (!renderer.isVisibleNow(r.x, r.z, maxDistSq = 950f, marginCos = -0.22f, cullByWalls = true)) continue

      val prev = prevPositions[r.id]
      val moveDist = if (prev != null) hypot(r.x - prev.first, r.z - prev.second) else 0f
      prevPositions[r.id] = r.x to r.z
      val moving = moveDist > 0.002f
      val nextPhase = (stridePhases[r.id] ?: 0f) + if (moving) (if (r.sprinting) 0.28f else 0.16f) else 0f
      stridePhases[r.id] = nextPhase
      val stride = if (moving) sin(nextPhase) * (if (r.sprinting) 0.58f else 0.40f) else 0f

      val scaleY = if (r.crouching) 0.72f else 1.0f
      val accentHex = accentPalette[abs(r.id.hashCode()) % accentPalette.size]
      val visorHex = if (r.uvMode) 0xa864ff else 0x56e0c8

      if (glb != null && anim != null) {
        val state = animStates.getOrPut(r.id) { EntityAnimState() }
        val dt = state.updateSpatial(r.x, r.z, r.yaw, timeSec)
        val glbMoving = state.smoothedSpeed > 0.18f || moving
        val clipName = when {
          glbMoving && r.sprinting -> "Run"
          glbMoving -> "Walk"
          else -> "Idle"
        }
        val rate = when {
          glbMoving && r.sprinting -> (state.smoothedSpeed / 4.2f).coerceIn(0.85f, 1.30f)
          glbMoving -> (state.smoothedSpeed / 2.5f).coerceIn(0.85f, 1.25f)
          else -> 1.0f
        }
        val clip = glb.findClip(clipName, "Idle")
        val ac = Color3.fromHex(accentHex)
        val vc = Color3.fromHex(visorHex)
        st.push()
        st.translate(r.x, 0f, r.z)
        st.rotateY(r.yaw + kotlin.math.PI.toFloat())
        st.scale(0.98f, scaleY, 0.98f)
        state.stepAndDraw(
          animator = anim,
          renderer = renderer,
          clip = clip,
          dt = dt,
          loop = true,
          rate = rate,
          transitionSec = 0.18f,
          matResolver = { mat ->
            if (mat.name == "Vanguard_VisorMat") {
              GlbMatOverride(
                r = vc.r, g = vc.g, b = vc.b,
                emissiveHex = visorHex, emissiveIntensity = 0.85f,
                roughness = 0.16f, metallic = 0.60f,
              )
            } else {
              GlbMatOverride(
                r = 0.58f + ac.r * 0.24f,
                g = 0.62f + ac.g * 0.24f,
                b = 0.68f + ac.b * 0.24f,
                roughness = 0.42f,
                metallic = 0.48f,
              )
            }
          },
        )
        if (r.flashlightOn) {
          val lCol = if (r.uvMode) 0xb388ff else 0xfff5de
          renderer.setMaterial(baseColorHex = lCol, emissiveHex = lCol, emissiveIntensity = 2.0f, unlit = true)
          st.push(); st.translate(0.24f, 1.32f, 0.36f); st.scale(0.036f, 0.036f, 0.022f); renderer.drawMesh(sphereMesh); st.pop()
        }
        st.pop()
        continue
      }

      st.push()
      st.translate(r.x, 0f, r.z)
      st.rotateY(r.yaw)
      st.scale(1f, scaleY, 1f)

      // Articulated legs + knee pads + tactical boots (facing -Z)
      for (side in intArrayOf(-1, 1)) {
        val hipRot = stride * side
        val kneeRot = -max(0f, -hipRot * 0.85f)
        st.push()
        st.translate(side * 0.105f, 0.86f, 0f)
        st.rotateX(hipRot)
        renderer.setMaterial(diffuse = suitPair.diffuse, normal = suitPair.normal, baseColorHex = 0x263844, roughness = 0.60f, metallic = 0.16f)
        st.push(); st.scale(0.072f, 0.072f, 0.072f); renderer.drawMesh(sphereMesh); st.pop()
        st.push(); st.translate(0f, -0.22f, 0f); st.scale(0.082f, 0.44f, 0.086f); renderer.drawMesh(limbMesh); st.pop()

        st.push()
        st.translate(0f, -0.43f, 0f)
        st.rotateX(kneeRot)
        renderer.setMaterial(baseColorHex = 0x101418, roughness = 0.36f, metallic = 0.35f)
        st.push(); st.scale(0.064f, 0.064f, 0.064f); renderer.drawMesh(sphereMesh); st.pop()
        st.push(); st.translate(0f, 0.01f, -0.06f); st.scale(0.11f, 0.11f, 0.06f); renderer.drawMesh(roundedBox); st.pop()

        renderer.setMaterial(diffuse = suitPair.diffuse, normal = suitPair.normal, baseColorHex = 0x263844, roughness = 0.60f)
        st.push(); st.translate(0f, -0.21f, 0f); st.scale(0.064f, 0.42f, 0.068f); renderer.drawMesh(limbMesh); st.pop()

        renderer.setMaterial(baseColorHex = 0x12171d, roughness = 0.34f, metallic = 0.30f)
        st.push(); st.translate(0f, -0.405f, -0.032f); st.scale(0.112f, 0.082f, 0.20f); renderer.drawMesh(roundedBox); st.pop()
        st.push(); st.translate(0f, -0.415f, -0.118f); st.scale(0.054f, 0.038f, 0.068f); renderer.drawMesh(sphereMesh); st.pop()
        st.pop()
        st.pop()
      }

      // Sculpted torso + tactical vest + backpack + belt
      st.push()
      st.translate(0f, 1.24f + abs(stride) * 0.03f, 0f)
      st.rotateY(kotlin.math.PI.toFloat()) // orient createHumanTorso/Cranium (+Z front) to remote player -Z forward

      renderer.setMaterial(diffuse = suitPair.diffuse, normal = suitPair.normal, baseColorHex = 0x263844, roughness = 0.64f, metallic = 0.14f)
      renderer.drawMesh(torsoMesh)
      renderer.setMaterial(diffuse = armorPair.diffuse, normal = armorPair.normal, baseColorHex = 0x2a3945, roughness = 0.44f, metallic = 0.45f)
      st.push(); st.translate(0f, 0.07f, 0.008f); renderer.drawMesh(vestMesh); st.pop()

      // Tactical backpack + subdued per-player beacon stripe
      renderer.setMaterial(baseColorHex = 0x182028, roughness = 0.52f, metallic = 0.28f)
      st.push(); st.translate(0f, 0.06f, -0.19f); st.scale(0.28f, 0.38f, 0.15f); renderer.drawMesh(roundedBox); st.pop()
      renderer.setMaterial(baseColorHex = accentHex, emissiveHex = accentHex, emissiveIntensity = 0.65f, roughness = 0.30f)
      st.push(); st.translate(0f, 0.18f, -0.268f); st.scale(0.16f, 0.032f, 0.02f); renderer.drawMesh(roundedBox); st.pop()

      // Shoulder accent stripes
      for (sx in floatArrayOf(-0.24f, 0.24f)) {
        st.push(); st.translate(sx, 0.26f, 0f); st.scale(0.045f, 0.075f, 0.095f); renderer.drawMesh(roundedBox); st.pop()
      }

      // Belt & buckle
      renderer.setMaterial(baseColorHex = 0x101418, roughness = 0.38f, metallic = 0.30f)
      st.push(); st.translate(0f, -0.255f, 0f); st.scale(0.42f, 0.068f, 0.28f); renderer.drawMesh(roundedBox); st.pop()

      // Neck & Tactical Helmet + Curved Tactical Visor
      renderer.setMaterial(baseColorHex = 0x182026, roughness = 0.58f)
      st.push(); st.translate(0f, 0.40f, 0f); st.scale(0.062f, 0.14f, 0.062f); renderer.drawMesh(limbMesh); st.pop()

      st.push()
      st.translate(0f, 0.55f, 0f)
      renderer.setMaterial(diffuse = armorPair.diffuse, normal = armorPair.normal, baseColorHex = 0x26333e, roughness = 0.36f, metallic = 0.52f)
      renderer.drawMesh(craniumMesh)
      st.push(); st.translate(0f, 0.052f, -0.008f); st.scale(0.152f, 0.125f, 0.158f); renderer.drawMesh(sphereMesh); st.pop()
      st.push(); st.translate(0f, 0.015f, -0.01f); st.rotateX(GlMath.HALF_PI); st.scale(0.135f, 0.142f, 0.08f); renderer.drawMesh(torusMesh); st.pop()
      // Curved dual-plane visor + cheek respirator
      renderer.setMaterial(baseColorHex = visorHex, emissiveHex = visorHex, emissiveIntensity = 0.85f, roughness = 0.18f, metallic = 0.40f)
      st.push(); st.translate(0f, 0.032f, 0.122f); st.scale(0.20f, 0.066f, 0.075f); renderer.drawMesh(roundedBox); st.pop()
      renderer.setMaterial(baseColorHex = 0x10151a, metallic = 0.6f, roughness = 0.35f)
      st.push(); st.translate(0f, -0.065f, 0.115f); st.scale(0.095f, 0.075f, 0.075f); renderer.drawMesh(roundedBox); st.pop()
      st.pop() // head

      // Articulated Arms (Right arm aims forward +Z in rotated torso space, holding flashlight!)
      for (side in intArrayOf(-1, 1)) {
        val isFlashArm = side < 0 // torso is rotated PI around Y so -X here is player's right side
        val sRotX = if (isFlashArm) -1.18f else stride * 0.65f
        val eRotX = if (isFlashArm) -0.35f else -0.45f
        st.push()
        st.translate(side * 0.255f, 0.27f, 0f)
        st.rotateX(sRotX)
        renderer.setMaterial(diffuse = suitPair.diffuse, normal = suitPair.normal, baseColorHex = 0x263844, roughness = 0.62f)
        st.push(); st.scale(0.062f, 0.062f, 0.062f); renderer.drawMesh(sphereMesh); st.pop()
        st.push(); st.translate(0f, -0.135f, 0f); st.scale(0.052f, 0.27f, 0.052f); renderer.drawMesh(limbMesh); st.pop()

        st.push()
        st.translate(0f, -0.27f, 0f)
        st.rotateX(eRotX)
        st.push(); st.scale(0.046f, 0.046f, 0.046f); renderer.drawMesh(sphereMesh); st.pop()
        st.push(); st.translate(0f, -0.13f, 0f); st.scale(0.044f, 0.26f, 0.044f); renderer.drawMesh(limbMesh); st.pop()
        renderer.setMaterial(baseColorHex = 0x14191f, roughness = 0.48f)
        st.push(); st.translate(0f, -0.27f, 0f); st.scale(0.058f, 0.075f, 0.046f); renderer.drawMesh(roundedBox); st.pop()

        if (isFlashArm) {
          renderer.setMaterial(baseColorHex = 0x2b353f, metallic = 0.88f, roughness = 0.22f)
          st.push(); st.translate(0f, -0.28f, 0.10f); st.rotateX(GlMath.HALF_PI); st.scale(0.026f, 0.20f, 0.026f); renderer.drawMesh(cylMesh); st.pop()
          if (r.flashlightOn) {
            val lCol = if (r.uvMode) 0xb388ff else 0xfff5de
            renderer.setMaterial(baseColorHex = lCol, emissiveHex = lCol, emissiveIntensity = 2.2f, unlit = true)
            st.push(); st.translate(0f, -0.28f, 0.21f); st.scale(0.032f, 0.032f, 0.018f); renderer.drawMesh(sphereMesh); st.pop()
          }
        }
        st.pop()
        st.pop()
      }

      st.pop() // torso
      st.pop() // player root
    }
  }

  fun drawTransparent(
    renderer: StationWorldRenderer,
    remotes: Collection<RemoteAvatarState>,
    camX: Float = 0f,
    camZ: Float = 0f,
  ) {
    if (remotes.isEmpty()) return
    for (r in remotes) {
      if (!r.alive || r.hiding) continue
      if (!renderer.isVisibleNow(r.x, r.z, maxDistSq = 950f, marginCos = -0.22f, cullByWalls = true)) continue
      renderer.drawContactShadow(r.x, r.z, 0.92f, 0.92f, 0.50f)
    }

    val visibleCones = remotes
      .asSequence()
      .filter { it.alive && !it.hiding && it.flashlightOn && renderer.isVisibleNow(it.x, it.z, maxDistSq = 950f, marginCos = -0.22f, cullByWalls = true) }
      .sortedBy { r ->
        val dx = r.x - camX
        val dz = r.z - camZ
        dx * dx + dz * dz
      }
      .take(5)
      .toList()
    if (visibleCones.isEmpty()) return

    val st = renderer.stack
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
    for (r in visibleCones) {
      val beamY = if (r.crouching) 1.02f else 1.48f
      val hex = if (r.uvMode) 0x8a4fff else 0xfff0d0
      renderer.setMaterial(baseColorHex = hex, alpha = 0.09f, unlit = true)
      st.push()
      st.translate(r.x, beamY, r.z)
      st.rotateY(r.yaw)
      st.translate(0.24f, -0.05f, -2.05f)
      st.rotateX(GlMath.HALF_PI)
      renderer.drawMesh(coneMesh)
      st.pop()
    }
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
  }
}

internal data class SavedCheckpointData(
  val playerX: Float,
  val playerZ: Float,
  val yaw: Float,
  val pitch: Float,
  val health: Float,
  val sanity: Float,
  val battery: Float,
  val stamina: Float,
  val keycardLevel: Int,
  val crouching: Boolean,
  val flashlightOn: Boolean,
  val uvMode: Boolean,
  val elapsedSec: Float,
  val fusesCarried: Int,
  val fusesInstalled: Int,
  val discoveredDigits: CharArray,
  val inv: NativeInventoryCounts,
  val guardInspected: Boolean,
  val serverBooted: Boolean,
  val airlockOpen: Boolean,
)

internal object NativeCheckpointCodec {

  fun encode(
    worldState: StationWorldState,
    monsters: List<BaseMonster>,
    talkedNpcIds: Set<String>,
    fallenNpcIds: Set<String>,
    playerX: Float,
    playerZ: Float,
    yaw: Float,
    pitch: Float,
    health: Float,
    sanity: Float,
    battery: Float,
    stamina: Float,
    keycardLevel: Int,
    crouching: Boolean,
    flashlightOn: Boolean,
    uvMode: Boolean,
    elapsedSec: Float,
    fusesCarried: Int,
    fusesInstalled: Int,
    discoveredDigits: CharArray,
    inv: NativeInventoryCounts,
    guardInspected: Boolean,
  ): String {
    val g = StationMap.worldToGrid(playerX, playerZ)
    val roomName = StationMap.getRoomNameAt(g.gx, g.gz)

    return JSONObject().apply {
      put("version", 3)
      put("seed", worldState.seed)
      put("elapsedSeconds", elapsedSec.toInt().coerceAtLeast(0))
      put("fusesInstalled", fusesInstalled)
      put("fusesCarried", fusesCarried)
      put("discoveredDigits", JSONArray(discoveredDigits.map { it.toString() }))
      put("roomName", roomName)
      put("savedAtMs", System.currentTimeMillis())
      put("player", JSONObject().apply {
        put("x", playerX.toDouble())
        put("z", playerZ.toDouble())
        put("yaw", yaw.toDouble())
        put("pitch", pitch.toDouble())
        put("health", health.toInt())
        put("sanity", sanity.toInt())
        put("battery", battery.toInt())
        put("stamina", stamina.toInt())
        put("keycardLevel", keycardLevel)
        put("crouching", crouching)
        put("flashlightOn", flashlightOn)
        put("uvMode", uvMode)
      })
      put("inv", JSONObject().apply {
        put("battery", inv.battery)
        put("medkit", inv.medkit)
        put("flare", inv.flare)
        put("taser", inv.taser)
        put("pill", inv.pill)
      })
      put("collected", JSONObject().apply {
        put("fuses", JSONArray(worldState.fuseItems.filter { it.collected }.map { it.id }))
        put("supplies", JSONArray(worldState.supplyItems.filter { it.collected }.map { it.id }))
        put("keycards", JSONArray(worldState.keycards.filter { it.collected }.map { it.id }))
        put("lore", JSONArray(worldState.loreItems.filter { it.collected }.map { it.id }))
        put("clues", JSONArray(worldState.clueItems.filter { it.discovered }.map { it.id }))
      })
      put("unlockedDoors", JSONArray(worldState.doors.filter { it.unlocked }.map { it.id }))
      put("openDoors", JSONArray(worldState.doors.filter { it.isOpen }.map { it.id }))
      put("talkedNpcs", JSONArray(talkedNpcIds.toList()))
      put("fallenNpcs", JSONArray(fallenNpcIds.toList()))
      put("guardInspected", guardInspected)
      put("serverBooted", worldState.serverActive)
      put("airlockOpen", worldState.airlockOpen)
      put("monsters", JSONArray().apply {
        for (m in monsters) {
          put(JSONObject().apply {
            put("name", m.name)
            put("x", m.x.toDouble())
            put("z", m.z.toDouble())
            put("yaw", m.yaw.toDouble())
          })
        }
      })
    }.toString()
  }

  fun decodeAndApply(
    json: String,
    worldState: StationWorldState,
    monsters: List<BaseMonster>,
    talkedNpcIds: MutableSet<String>,
    fallenNpcIds: MutableSet<String>,
  ): SavedCheckpointData? = runCatching {
    val obj = JSONObject(json)
    if (obj.optInt("version", 0) != 3) return null
    val p = obj.optJSONObject("player") ?: return null
    var px = p.optDouble("x", 0.0).toFloat()
    var pz = p.optDouble("z", 0.0).toFloat()
    if (StationMap.checkCollision(px, pz, 0.34f, worldState.airlockOpen, worldState.doors)) {
      val sp = StationMap.gridToWorld(4f, 3f)
      px = sp.x
      pz = sp.z
    }

    val col = obj.optJSONObject("collected")
    if (col != null) {
      val fuseSet = jsonArrayToSet(col.optJSONArray("fuses"))
      worldState.fuseItems.forEach { if (it.id in fuseSet) it.collected = true }

      val supSet = jsonArrayToSet(col.optJSONArray("supplies"))
      worldState.supplyItems.forEach { if (it.id in supSet) it.collected = true }

      val cardSet = jsonArrayToSet(col.optJSONArray("keycards"))
      worldState.keycards.forEach { if (it.id in cardSet) it.collected = true }

      val loreSet = jsonArrayToSet(col.optJSONArray("lore"))
      worldState.loreItems.forEach { if (it.id in loreSet) it.collected = true }

      val clueSet = jsonArrayToSet(col.optJSONArray("clues"))
      worldState.clueItems.forEach { if (it.id in clueSet) it.discovered = true }
    }

    val unlocked = jsonArrayToSet(obj.optJSONArray("unlockedDoors"))
    val openSet = jsonArrayToSet(obj.optJSONArray("openDoors"))
    worldState.doors.forEach { d ->
      if (d.id in unlocked) d.unlocked = true
      if (d.id in openSet) {
        d.isOpen = true
        d.openProgress = 1f
      }
    }

    talkedNpcIds.clear()
    talkedNpcIds.addAll(jsonArrayToSet(obj.optJSONArray("talkedNpcs")))
    fallenNpcIds.clear()
    fallenNpcIds.addAll(jsonArrayToSet(obj.optJSONArray("fallenNpcs")))

    val serverBooted = obj.optBoolean("serverBooted", false)
    val airlockOpen = obj.optBoolean("airlockOpen", false)
    worldState.serverActive = serverBooted
    worldState.airlockOpen = airlockOpen
    worldState.airlockProgress = if (airlockOpen) 1f else 0f

    val monArr = obj.optJSONArray("monsters")
    if (monArr != null) {
      for (i in 0 until monArr.length()) {
        val mObj = monArr.optJSONObject(i) ?: continue
        val target = monsters.firstOrNull { it.name.equals(mObj.optString("name"), ignoreCase = true) } ?: continue
        var mx = mObj.optDouble("x", target.x.toDouble()).toFloat()
        var mz = mObj.optDouble("z", target.z.toDouble()).toFloat()
        if (hypot(mx - px, mz - pz) < 9.0f) {
          val fallback = target.waypoints.firstOrNull { hypot(it.x - px, it.z - pz) >= 12f } ?: target.waypoints.first()
          mx = fallback.x
          mz = fallback.z
        }
        target.x = mx
        target.z = mz
        target.yaw = mObj.optDouble("yaw", target.yaw.toDouble()).toFloat()
      }
    }

    val digitsArr = obj.optJSONArray("discoveredDigits")
    val digits = CharArray(4) { '?' }
    if (digitsArr != null) {
      for (i in 0 until min(4, digitsArr.length())) {
        val s = digitsArr.optString(i, "?")
        digits[i] = s.firstOrNull() ?: '?'
      }
    }

    val invObj = obj.optJSONObject("inv")
    val inv = NativeInventoryCounts(
      battery = invObj?.optInt("battery", 1)?.coerceIn(0, 5) ?: 1,
      medkit = invObj?.optInt("medkit", 0)?.coerceIn(0, 5) ?: 0,
      flare = invObj?.optInt("flare", 1)?.coerceIn(0, 5) ?: 1,
      taser = invObj?.optInt("taser", 1)?.coerceIn(0, 5) ?: 1,
      pill = invObj?.optInt("pill", 1)?.coerceIn(0, 5) ?: 1,
    )

    SavedCheckpointData(
      playerX = px,
      playerZ = pz,
      yaw = p.optDouble("yaw", 0.0).toFloat(),
      pitch = p.optDouble("pitch", 0.0).toFloat(),
      health = p.optDouble("health", 100.0).toFloat().coerceIn(5f, 100f),
      sanity = p.optDouble("sanity", 100.0).toFloat().coerceIn(5f, 100f),
      battery = p.optDouble("battery", 100.0).toFloat().coerceIn(0f, 100f),
      stamina = p.optDouble("stamina", 100.0).toFloat().coerceIn(0f, 100f),
      keycardLevel = p.optInt("keycardLevel", 0).coerceIn(0, 2),
      crouching = p.optBoolean("crouching", false),
      flashlightOn = p.optBoolean("flashlightOn", true),
      uvMode = p.optBoolean("uvMode", false),
      elapsedSec = max(0f, obj.optDouble("elapsedSeconds", 0.0).toFloat()),
      fusesCarried = obj.optInt("fusesCarried", 0).coerceIn(0, 3),
      fusesInstalled = obj.optInt("fusesInstalled", 0).coerceIn(0, 3),
      discoveredDigits = digits,
      inv = inv,
      guardInspected = obj.optBoolean("guardInspected", false),
      serverBooted = serverBooted,
      airlockOpen = airlockOpen,
    )
  }.getOrNull()

  private fun jsonArrayToSet(arr: JSONArray?): Set<String> {
    if (arr == null) return emptySet()
    val out = HashSet<String>(arr.length())
    for (i in 0 until arr.length()) {
      val s = arr.optString(i)
      if (s.isNotBlank()) out.add(s)
    }
    return out
  }
}
