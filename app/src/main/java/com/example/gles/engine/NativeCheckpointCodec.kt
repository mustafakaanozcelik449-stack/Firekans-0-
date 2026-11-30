package com.example.gles.engine

import android.opengl.GLES30
import com.example.gles.core.GlMath
import com.example.gles.core.GpuMesh
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.entities.BaseMonster
import com.example.gles.world.StationMap
import com.example.gles.world.StationWorldRenderer
import com.example.gles.world.StationWorldState
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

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
  private lateinit var bodyMesh: GpuMesh
  private lateinit var headMesh: GpuMesh
  private lateinit var visorMesh: GpuMesh
  private lateinit var coneMesh: GpuMesh

  fun initGl(meshes: MeshRegistry) {
    bodyMesh = meshes.track(MeshBuilders.createCapsule(0.24f, 0.96f, 6, 10))
    headMesh = meshes.track(MeshBuilders.createSphere(0.18f, 8, 10))
    visorMesh = meshes.track(MeshBuilders.createBox(0.24f, 0.08f, 0.12f))
    coneMesh = meshes.track(MeshBuilders.createCylinder(0.02f, 0.85f, 3.8f, 14, openEnded = true))
  }

  fun drawOpaque(renderer: StationWorldRenderer, remotes: Collection<RemoteAvatarState>) {
    if (remotes.isEmpty()) return
    val st = renderer.stack
    for (r in remotes) {
      if (!r.alive || r.hiding) continue
      val scaleY = if (r.crouching) 0.66f else 1.0f
      st.push()
      st.translate(r.x, 0f, r.z)
      st.rotateY(r.yaw)
      st.scale(1f, scaleY, 1f)

      renderer.setMaterial(baseColorHex = 0x263844, roughness = 0.65f, metallic = 0.25f)
      st.push(); st.translate(0f, 0.92f, 0f); renderer.drawMesh(bodyMesh); st.pop()

      renderer.setMaterial(baseColorHex = 0x1d262f, roughness = 0.45f, metallic = 0.4f)
      st.push(); st.translate(0f, 1.56f, 0f); renderer.drawMesh(headMesh); st.pop()

      val visorHex = if (r.uvMode) 0xa864ff else 0x56e0c8
      renderer.setMaterial(baseColorHex = visorHex, emissiveHex = visorHex, emissiveIntensity = 1.8f, unlit = true)
      st.push(); st.translate(0f, 1.58f, -0.15f); renderer.drawMesh(visorMesh); st.pop()

      st.pop()
    }
  }

  fun drawTransparent(
    renderer: StationWorldRenderer,
    remotes: Collection<RemoteAvatarState>,
    camX: Float = 0f,
    camZ: Float = 0f,
  ) {
    if (remotes.isEmpty()) return
    val visibleCones = remotes
      .asSequence()
      .filter { it.alive && !it.hiding && it.flashlightOn }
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
      val beamY = if (r.crouching) 1.02f else 1.52f
      val hex = if (r.uvMode) 0x8a4fff else 0xfff0d0
      renderer.setMaterial(baseColorHex = hex, alpha = 0.09f, unlit = true)
      st.push()
      st.translate(r.x, beamY, r.z)
      st.rotateY(r.yaw)
      st.translate(0f, 0f, -2.0f)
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
