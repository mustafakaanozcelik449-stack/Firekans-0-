package com.example.gles.entities

import android.opengl.GLES30
import com.example.gles.core.GlMath
import com.example.gles.core.GlTexture
import com.example.gles.core.GpuMesh
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.core.ProceduralTextures
import com.example.gles.core.TextureRegistry
import com.example.gles.world.DoorEntity
import com.example.gles.world.DynamicPointLight
import com.example.gles.world.StationMap
import com.example.gles.world.StationWorldRenderer
import com.example.gles.world.StationWorldState
import com.example.gles.world.WorldXZ
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

data class PlayerTargetInfo(
  val id: String,
  val name: String,
  val x: Float,
  val z: Float,
  val alive: Boolean,
  val hiding: Boolean,
  val crouching: Boolean,
  val sprinting: Boolean,
  val flashlightOn: Boolean,
  val micLevel: Float,
)

data class DifficultyTuning(
  val speedMult: Float = 1f,
  val detectMult: Float = 1f,
  val damageMult: Float = 1f,
)

data class ActiveFlarePos(val x: Float, val z: Float)

class MonsterGpuAssets(
  meshes: MeshRegistry,
  textures: TextureRegistry,
) {
  val redVeinTex: GlTexture = textures.track(GlTexture(ProceduralTextures.createMonsterSkinBitmap(0xff1e1e), repeat = true))
  val cyanVeinTex: GlTexture = textures.track(GlTexture(ProceduralTextures.createMonsterSkinBitmap(0x00e5ff), repeat = true))
  val acidVeinTex: GlTexture = textures.track(GlTexture(ProceduralTextures.createMonsterSkinBitmap(0x76ff03), repeat = true))
  val orangeVeinTex: GlTexture = textures.track(GlTexture(ProceduralTextures.createMonsterSkinBitmap(0xff6d00), repeat = true))
  val rustedArmorTex: GlTexture = textures.track(GlTexture(ProceduralTextures.createRustedArmorBitmap(), repeat = true))

  val unitCyl: GpuMesh = meshes.track(MeshBuilders.createCylinder(1f, 1f, 1f, 10))
  val unitBox: GpuMesh = meshes.track(MeshBuilders.createBox(1f, 1f, 1f))
  val unitSphere: GpuMesh = meshes.track(MeshBuilders.createSphere(1f, 10, 12))
  val unitCone: GpuMesh = meshes.track(MeshBuilders.createCone(1f, 1f, 6))
  val ribTorus: GpuMesh = meshes.track(MeshBuilders.createTorus(0.21f, 0.024f, 6, 14))
  val sonarRing: GpuMesh = meshes.track(MeshBuilders.createRing(0.32f, 0.42f, 22))
}

abstract class BaseMonster(
  val name: String,
  val waypoints: List<WorldXZ>,
  startX: Float,
  startZ: Float,
) {
  var x: Float = startX
  var z: Float = startZ
  var yaw: Float = 0f
  var state: String = "PATROL"
  var waypointIndex: Int = 0
  var targetX: Float = startX
  var targetZ: Float = startZ
  var stateTimer: Float = 0f
  var attackCooldown: Float = 0f
  var stunTimer: Float = 0f
  var shockTimer: Float = 0f
  var auraColorHex: Int = 0xe53935
  var auraIntensity: Float = 1.2f
  var auraRange: Float = 7.5f
  var auraHeight: Float = 1.8f

  // Grab override coordinates (used during GRAB_STRUGGLE / GRAB_KILL cinematics)
  var grabActive: Boolean = false
  var grabX: Float = 0f
  var grabY: Float = 0f
  var grabZ: Float = 0f
  var grabYaw: Float = 0f
  var grabBiteProgress: Float = 0f

  fun applyTaserStun(duration: Float = 4.5f) {
    stunTimer = max(stunTimer, duration)
    shockTimer = max(shockTimer, duration)
    state = "STUNNED"
  }

  fun applyNetworkState(nx: Float, nz: Float, nYaw: Float, nState: String) {
    x += (nx - x) * 0.35f
    z += (nz - z) * 0.35f
    yaw = nYaw
    state = nState
  }

  fun setGrabPose(gx: Float, gy: Float, gz: Float, gYaw: Float, biteProgress: Float) {
    grabActive = true
    grabX = gx
    grabY = gy
    grabZ = gz
    grabYaw = gYaw
    grabBiteProgress = biteProgress
  }

  fun clearGrabPose() {
    grabActive = false
  }

  protected fun reactToFlares(flares: List<ActiveFlarePos>, repel: Boolean): Boolean {
    for (f in flares) {
      val d = hypot(f.x - x, f.z - z)
      if (repel && d < 5.2f) {
        val ax = x - f.x
        val az = z - f.z
        val len = hypot(ax, az).coerceAtLeast(1e-3f)
        state = "FLARE_RECOIL"
        targetX = x + (ax / len) * 5.0f
        targetZ = z + (az / len) * 5.0f
        stateTimer = 1.6f
        return true
      } else if (!repel && d < 12.5f && state != "CHASE") {
        state = "INVESTIGATE_SOUND"
        targetX = f.x
        targetZ = f.z
        stateTimer = 3.5f
        return false
      }
    }
    return false
  }

  protected fun stepToward(
    speed: Float,
    dt: Float,
    doors: List<DoorEntity>?,
    onMonsterDoor: ((DoorEntity, Boolean) -> Unit)?,
  ) {
    val curG = StationMap.worldToGrid(x, z)
    val tgtG = StationMap.worldToGrid(targetX, targetZ)
    val nextCell = StationMap.findNextStepBFS(curG.gx, curG.gz, tgtG.gx, tgtG.gz, doors)
    val dest = if (nextCell != null) StationMap.gridToWorld(nextCell.gx, nextCell.gz) else WorldXZ(targetX, targetZ)

    if (doors != null) {
      for (d in doors) {
        if (d.openProgress < 0.72f && hypot(d.x - x, d.z - z) < 2.2f) {
          if (d.unlocked) {
            onMonsterDoor?.invoke(d, false)
          } else if (d.breachCooldown <= 0f) {
            d.breachCooldown = 2.4f
            onMonsterDoor?.invoke(d, true)
            stunTimer = max(stunTimer, 0.7f)
            return
          }
        }
      }
    }

    val dx = dest.x - x
    val dz = dest.z - z
    val len = hypot(dx, dz)
    if (len > 0.05f) {
      val step = minOf(len, speed * dt)
      x += (dx / len) * step
      z += (dz / len) * step
      yaw = atan2(dx, dz)
    }
  }

  abstract fun updateHost(
    dt: Float,
    players: List<PlayerTargetInfo>,
    alarmActive: Boolean,
    doors: List<DoorEntity>?,
    flares: List<ActiveFlarePos>,
    diffCfg: DifficultyTuning,
    onPlayerHit: (String, String) -> Unit,
    onMimicTrigger: ((String) -> Unit)?,
    onMonsterDoor: ((DoorEntity, Boolean) -> Unit)?,
  )

  abstract fun drawOpaque(renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float)

  open fun drawTransparent(renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {}
}

class YankiMonster(waypoints: List<WorldXZ>) : BaseMonster(
  name = "YANKI-01",
  waypoints = waypoints,
  startX = (waypoints.getOrNull(1) ?: StationMap.gridToWorld(12, 3)).x,
  startZ = (waypoints.getOrNull(1) ?: StationMap.gridToWorld(12, 3)).z,
) {
  private var mimicCooldown = 12f

  override fun updateHost(
    dt: Float,
    players: List<PlayerTargetInfo>,
    alarmActive: Boolean,
    doors: List<DoorEntity>?,
    flares: List<ActiveFlarePos>,
    diffCfg: DifficultyTuning,
    onPlayerHit: (String, String) -> Unit,
    onMimicTrigger: ((String) -> Unit)?,
    onMonsterDoor: ((DoorEntity, Boolean) -> Unit)?,
  ) {
    stateTimer = max(0f, stateTimer - dt)
    mimicCooldown = max(0f, mimicCooldown - dt)
    attackCooldown = max(0f, attackCooldown - dt)
    shockTimer = max(0f, shockTimer - dt)

    if (stunTimer > 0f) {
      stunTimer = max(0f, stunTimer - dt)
      if (stunTimer <= 0f && state == "STUNNED") state = "PATROL"
      return
    }

    val alivePlayers = players.filter { it.alive }
    if (alivePlayers.isEmpty()) return

    val recoiling = reactToFlares(flares, true)
    var closestTarget: PlayerTargetInfo? = null
    var closestDist = Float.MAX_VALUE

    if (!recoiling) {
      for (p in alivePlayers) {
        val pg = StationMap.worldToGrid(p.x, p.z)
        if (StationMap.isSafeZoneCell(pg.gx, pg.gz)) continue
        if (p.hiding && !p.flashlightOn && p.micLevel < 0.25f) continue

        val dist = hypot(p.x - x, p.z - z)
        val los = dist < 21f * diffCfg.detectMult && StationMap.hasLineOfSight(x, z, p.x, p.z, doors)
        if (dist < 1.44f && los && attackCooldown <= 0f) {
          attackCooldown = 3.2f
          stunTimer = 2.4f
          onPlayerHit(p.id, name)
          state = "PATROL"
          stateTimer = 0f
          return
        }

        val detectRange = (if (p.flashlightOn) 17.5f else 8.0f) * diffCfg.detectMult
        if (los && dist < detectRange) {
          if (dist < closestDist) {
            closestDist = dist
            closestTarget = p
          }
          state = "CHASE"
          targetX = p.x
          targetZ = p.z
          stateTimer = 5.4f
        } else if (state != "CHASE") {
          val loudVoice = p.micLevel > 0.22f && dist < 18.0f * diffCfg.detectMult
          val loudSprint = p.sprinting && dist < 13.5f * diffCfg.detectMult
          if (loudVoice || loudSprint) {
            state = "INVESTIGATE_SOUND"
            targetX = p.x
            targetZ = p.z
            stateTimer = 6.0f
          } else if (p.flashlightOn && dist < 12.0f * diffCfg.detectMult && state == "PATROL") {
            state = "STALK_LIGHT"
            targetX = p.x
            targetZ = p.z
            stateTimer = 4.5f
          }
        }
      }
    }

    if (alarmActive && state == "PATROL") {
      val nonSafe = alivePlayers.firstOrNull {
        val g = StationMap.worldToGrid(it.x, it.z)
        !StationMap.isSafeZoneCell(g.gx, g.gz) && !it.hiding
      }
      if (nonSafe != null) {
        state = "INVESTIGATE_SOUND"
        targetX = nonSafe.x
        targetZ = nonSafe.z
        stateTimer = 5.0f
      }
    }

    if (state == "PATROL" && mimicCooldown <= 0f) {
      val lure = alivePlayers.firstOrNull {
        val d = hypot(it.x - x, it.z - z)
        val g = StationMap.worldToGrid(it.x, it.z)
        !StationMap.isSafeZoneCell(g.gx, g.gz) && d in 5.0f..22.0f
      }
      if (lure != null) {
        val mimicSrc = players.firstOrNull { !it.alive } ?: players.firstOrNull { it.id != lure.id } ?: lure
        state = "MIMIC_LURE"
        stateTimer = 3.0f
        mimicCooldown = 16f + (abs(sin(x + z)) * 8f)
        onMimicTrigger?.invoke(mimicSrc.name)
      }
    }

    if (state != "PATROL" && stateTimer <= 0f) state = "PATROL"
    if (state == "PATROL") {
      val wp = waypoints[waypointIndex]
      targetX = wp.x
      targetZ = wp.z
      if (hypot(targetX - x, targetZ - z) < 1.0f) {
        waypointIndex = (waypointIndex + 1) % waypoints.size
      }
    } else if (state == "CHASE" && closestTarget != null) {
      targetX = closestTarget.x
      targetZ = closestTarget.z
    }

    if (state != "MIMIC_LURE") {
      val baseSpeed = when (state) {
        "CHASE" -> 4.25f
        "FLARE_RECOIL" -> 3.8f
        "INVESTIGATE_SOUND", "STALK_LIGHT" -> 3.35f
        else -> 2.45f
      }
      val spd = (if (alarmActive) baseSpeed * 1.12f else baseSpeed) * diffCfg.speedMult
      stepToward(spd, dt, doors, onMonsterDoor)
    }
  }

  override fun drawOpaque(renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (grabActive) grabX else x
    val py = if (grabActive) grabY else 0f
    val pz = if (grabActive) grabZ else z
    val pYaw = if (grabActive) grabYaw else yaw

    val shocked = shockTimer > 0f
    auraColorHex = when {
      shocked -> 0x00e5ff
      grabActive -> 0xff1818
      else -> 0xe53935
    }
    auraIntensity = when {
      shocked -> 3.2f * (0.5f + 0.5f * sin(t * 50f))
      grabActive -> 3.6f + sin(t * 24f) * 0.8f
      state == "CHASE" -> 2.6f
      else -> 1.15f
    }
    auraHeight = 2.0f

    val chaseMult = if (state == "CHASE") 2.6f else 1.0f
    val jawOpen = when {
      grabActive -> 0.65f - grabBiteProgress * 0.45f + abs(sin(t * 16f)) * 0.28f
      shocked -> 0.55f
      state == "CHASE" -> 0.38f + abs(sin(t * 14f)) * 0.36f
      else -> 0.10f + sin(t * 2.5f) * 0.06f
    }
    val headRoll = when {
      grabActive -> sin(t * 22f) * 0.22f
      shocked -> cos(t * 54f) * 0.55f
      else -> sin(t * 7.5f * chaseMult) * 0.26f
    }
    val armL = when {
      grabActive -> -1.55f + sin(t * 18f) * 0.28f
      shocked -> -0.7f + sin(t * 40f) * 0.45f
      state == "CHASE" -> -1.15f + sin(t * 11f) * 0.38f
      else -> sin(t * 4.8f) * 0.45f
    }
    val armR = when {
      grabActive -> -1.55f - sin(t * 18f) * 0.28f
      shocked -> -0.7f - sin(t * 40f) * 0.45f
      state == "CHASE" -> -1.15f - sin(t * 11f) * 0.38f
      else -> -sin(t * 4.8f) * 0.45f
    }

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    if (grabActive) st.rotateZ(sin(t * 28f) * 0.09f) else if (shocked) st.rotateZ(sin(t * 48f) * 0.16f)

    // Torso & Hunched Spine
    st.push()
    st.translate(0f, 1.0f, 0f)
    if (grabActive) st.rotateX(0.25f + grabBiteProgress * 0.28f)

    renderer.setMaterial(diffuse = assets.redVeinTex, baseColorHex = 0x261217, emissiveHex = 0x780c0c, emissiveIntensity = 1.15f, metallic = 0.32f, roughness = 0.28f)
    st.push(); st.scale(0.17f, 0.28f, 0.16f); renderer.drawMesh(assets.unitCyl); st.pop()
    st.push(); st.translate(0f, 0.62f, 0.06f); st.rotateX(0.24f); st.scale(0.15f, 1.18f, 0.14f); renderer.drawMesh(assets.unitCyl); st.pop()

    // Dorsal vertebrae spikes & exposed ribcage
    renderer.setMaterial(baseColorHex = 0xc2b6a6, roughness = 0.52f)
    for (v in 0 until 7) {
      st.push()
      st.translate(0f, 0.25f + v * 0.15f, -0.10f + v * 0.025f)
      st.rotateX(-PI.toFloat() * 0.58f)
      st.scale(0.036f, 0.18f, 0.036f)
      renderer.drawMesh(assets.unitCone)
      st.pop()
    }
    for (r in 0 until 5) {
      st.push()
      st.translate(0f, 0.92f - r * 0.13f, 0.14f)
      st.rotateX(GlMath.HALF_PI)
      st.scale(1f - r * 0.07f, 1f - r * 0.07f, 1f)
      renderer.drawMesh(assets.ribTorus)
      st.pop()
    }

    // Pulsing exposed heart core
    val heartPulse = 0.11f * (1f + sin(t * (if (state == "CHASE") 14f else 5f)) * 0.16f)
    renderer.setMaterial(baseColorHex = 0xff1e2d, emissiveHex = 0xff1e2d, emissiveIntensity = 2.0f, unlit = true)
    st.push(); st.translate(0f, 0.72f, 0.12f); st.scale(heartPulse, heartPulse, heartPulse); renderer.drawMesh(assets.unitSphere); st.pop()
    st.pop() // end torso

    // Elongated skull + 3 blazing eyes + articulated jaw + jagged fangs
    st.push()
    st.translate(0f, 2.24f, 0.24f)
    st.rotateZ(headRoll)
    st.rotateX(if (grabActive) -0.14f + grabBiteProgress * 0.24f else cos(t * 4.5f) * 0.14f)

    renderer.setMaterial(baseColorHex = 0xc2b6a6, roughness = 0.52f)
    st.push(); st.scale(0.19f, 0.28f, 0.25f); renderer.drawMesh(assets.unitSphere); st.pop()

    renderer.setMaterial(baseColorHex = 0x5c0a12, emissiveHex = 0x3b0408, emissiveIntensity = 0.7f, roughness = 0.24f)
    st.push(); st.translate(0f, -0.06f, 0.11f); st.scale(0.24f, 0.14f, 0.22f); renderer.drawMesh(assets.unitBox); st.pop()

    // Upper teeth
    renderer.setMaterial(baseColorHex = 0xd6ccb8, roughness = 0.4f)
    for (ti in 0 until 6) {
      val tt = (ti / 5f) * 2f - 1f
      st.push()
      st.translate(tt * 0.095f, -0.14f, 0.19f + (1f - abs(tt)) * 0.028f)
      st.rotateX(PI.toFloat())
      st.scale(0.015f, 0.07f, 0.015f)
      renderer.drawMesh(assets.unitCone)
      st.pop()
    }

    // 3 red blazing eyes
    renderer.setMaterial(baseColorHex = 0xff2424, emissiveHex = 0xff2424, emissiveIntensity = 2.4f, unlit = true)
    val eyes = arrayOf(
      floatArrayOf(-0.08f, 0.05f, 0.20f, 0.042f),
      floatArrayOf(0.08f, 0.05f, 0.20f, 0.042f),
      floatArrayOf(0.01f, 0.13f, 0.21f, 0.026f),
    )
    for (e in eyes) {
      st.push(); st.translate(e[0], e[1], e[2]); st.scale(e[3], e[3], e[3]); renderer.drawMesh(assets.unitSphere); st.pop()
    }

    // Articulated Jaw
    st.push()
    st.translate(0f, -0.12f, 0.04f)
    st.rotateX(jawOpen)
    renderer.setMaterial(baseColorHex = 0xc2b6a6, roughness = 0.52f)
    st.push(); st.translate(0f, -0.05f, 0.10f); st.scale(0.18f, 0.11f, 0.25f); renderer.drawMesh(assets.unitBox); st.pop()
    renderer.setMaterial(baseColorHex = 0x700c18, roughness = 0.22f)
    st.push(); st.translate(0f, -0.02f, 0.16f); st.rotateX(PI.toFloat() * 0.42f); st.scale(0.026f, 0.24f, 0.026f); renderer.drawMesh(assets.unitCyl); st.pop()
    renderer.setMaterial(baseColorHex = 0xd6ccb8, roughness = 0.4f)
    for (ti in 0 until 5) {
      val tt = (ti / 4f) * 2f - 1f
      st.push()
      st.translate(tt * 0.08f, 0.01f, 0.18f + (1f - abs(tt)) * 0.024f)
      st.scale(0.015f, 0.075f, 0.015f)
      renderer.drawMesh(assets.unitCone)
      st.pop()
    }
    st.pop() // jaw
    st.pop() // head

    // Multi-jointed clawed arms
    for (side in intArrayOf(-1, 1)) {
      val rot = if (side < 0) armL else armR
      st.push()
      st.translate(side * 0.36f, 1.94f, 0.16f)
      st.rotateX(rot)
      if (grabActive) st.rotateZ(if (side < 0) 0.25f else -0.25f)
      renderer.setMaterial(diffuse = assets.redVeinTex, baseColorHex = 0x261217, emissiveHex = 0x780c0c, emissiveIntensity = 1.0f)
      st.push(); st.translate(0f, -0.36f, 0f); st.scale(0.06f, 0.78f, 0.06f); renderer.drawMesh(assets.unitCyl); st.pop()
      st.push()
      st.translate(0f, -0.74f, 0f)
      st.rotateX(-0.38f)
      st.push(); st.translate(0f, -0.40f, 0f); st.scale(0.044f, 0.86f, 0.044f); renderer.drawMesh(assets.unitCyl); st.pop()
      renderer.setMaterial(baseColorHex = 0x5c0a12, roughness = 0.25f)
      st.push(); st.translate(0f, -0.84f, 0.02f); st.scale(0.11f, 0.13f, 0.07f); renderer.drawMesh(assets.unitBox); st.pop()
      renderer.setMaterial(baseColorHex = 0x26080c, metallic = 0.8f, roughness = 0.2f)
      for (ci in -1..1) {
        st.push(); st.translate(ci * 0.036f, -1.02f, 0.09f); st.rotateX(PI.toFloat() * 0.78f); st.scale(0.018f, 0.34f, 0.018f); renderer.drawMesh(assets.unitCone); st.pop()
      }
      st.pop()
      st.pop()
    }

    // Legs
    for (side in intArrayOf(-1, 1)) {
      val legSwing = sin(t * 5.6f * chaseMult) * 0.42f * side
      st.push()
      st.translate(side * 0.17f, 0.96f, 0f)
      st.rotateX(legSwing)
      renderer.setMaterial(diffuse = assets.redVeinTex, baseColorHex = 0x261217, emissiveHex = 0x780c0c, emissiveIntensity = 0.9f)
      st.push(); st.translate(0f, -0.24f, 0f); st.scale(0.075f, 0.52f, 0.075f); renderer.drawMesh(assets.unitCyl); st.pop()
      st.push(); st.translate(0f, -0.70f, -0.04f); st.scale(0.052f, 0.52f, 0.052f); renderer.drawMesh(assets.unitCyl); st.pop()
      st.pop()
    }

    st.pop() // monster root
  }
}

class GolgeStalker(waypoints: List<WorldXZ>) : BaseMonster(
  name = "GÖLGE-04",
  waypoints = waypoints,
  startX = (waypoints.getOrNull(0) ?: StationMap.gridToWorld(10, 13)).x,
  startZ = (waypoints.getOrNull(0) ?: StationMap.gridToWorld(10, 13)).z,
) {
  override fun updateHost(
    dt: Float,
    players: List<PlayerTargetInfo>,
    alarmActive: Boolean,
    doors: List<DoorEntity>?,
    flares: List<ActiveFlarePos>,
    diffCfg: DifficultyTuning,
    onPlayerHit: (String, String) -> Unit,
    onMimicTrigger: ((String) -> Unit)?,
    onMonsterDoor: ((DoorEntity, Boolean) -> Unit)?,
  ) {
    stateTimer = max(0f, stateTimer - dt)
    attackCooldown = max(0f, attackCooldown - dt)
    shockTimer = max(0f, shockTimer - dt)
    if (stunTimer > 0f) {
      stunTimer = max(0f, stunTimer - dt)
      if (stunTimer <= 0f && state == "STUNNED") state = "PATROL"
      return
    }
    val alivePlayers = players.filter { it.alive }
    if (alivePlayers.isEmpty()) return

    reactToFlares(flares, false)
    var closestTarget: PlayerTargetInfo? = null
    var closestDist = Float.MAX_VALUE

    for (p in alivePlayers) {
      val pg = StationMap.worldToGrid(p.x, p.z)
      if (StationMap.isSafeZoneCell(pg.gx, pg.gz)) continue
      if (p.hiding && p.micLevel < 0.28f) continue

      val dist = hypot(p.x - x, p.z - z)
      val los = StationMap.hasLineOfSight(x, z, p.x, p.z, doors)
      if (dist < 1.38f && los && attackCooldown <= 0f) {
        attackCooldown = 3.2f
        stunTimer = 2.6f
        onPlayerHit(p.id, name)
        state = "PATROL"
        return
      }
      val heard = (p.micLevel > 0.16f && dist < 19.0f * diffCfg.detectMult) ||
        (p.sprinting && dist < 16.0f * diffCfg.detectMult) ||
        (!p.crouching && dist < 5.5f * diffCfg.detectMult)
      if (heard && dist < closestDist) {
        closestDist = dist
        closestTarget = p
        state = if (dist < 8.8f * diffCfg.detectMult) "CHASE" else "INVESTIGATE_SOUND"
        targetX = p.x
        targetZ = p.z
        stateTimer = 5.0f
      }
    }

    if (alarmActive && state == "PATROL") {
      val nonSafe = alivePlayers.firstOrNull {
        val g = StationMap.worldToGrid(it.x, it.z)
        !StationMap.isSafeZoneCell(g.gx, g.gz) && !it.hiding
      }
      if (nonSafe != null) {
        state = "CHASE"
        targetX = nonSafe.x
        targetZ = nonSafe.z
        stateTimer = 4.5f
      }
    }

    if (state != "PATROL" && stateTimer <= 0f) state = "PATROL"
    if (state == "PATROL") {
      val wp = waypoints[waypointIndex]
      targetX = wp.x
      targetZ = wp.z
      if (hypot(targetX - x, targetZ - z) < 1.0f) {
        waypointIndex = (waypointIndex + 1) % waypoints.size
      }
    } else if (closestTarget != null) {
      targetX = closestTarget.x
      targetZ = closestTarget.z
    }

    val baseSpeed = when (state) {
      "CHASE" -> 4.4f
      "INVESTIGATE_SOUND" -> 3.45f
      else -> 2.2f
    }
    stepToward(baseSpeed * diffCfg.speedMult, dt, doors, onMonsterDoor)
  }

  override fun drawOpaque(renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (grabActive) grabX else x
    val py = if (grabActive) grabY + 0.18f else 0f
    val pz = if (grabActive) grabZ else z
    val pYaw = if (grabActive) grabYaw else yaw
    val shocked = shockTimer > 0f

    auraColorHex = 0x00e5ff
    auraIntensity = if (shocked) 3.5f else if (grabActive) 3.5f else if (state == "CHASE") 2.4f else 1.2f
    auraHeight = 1.65f

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    if (grabActive) st.rotateZ(sin(t * 30f) * 0.1f) else if (shocked) st.rotateZ(sin(t * 52f) * 0.2f)

    // Torso
    renderer.setMaterial(diffuse = assets.cyanVeinTex, baseColorHex = 0x1e2c38, emissiveHex = 0x005e70, emissiveIntensity = 1.3f, roughness = 0.24f)
    st.push(); st.translate(0f, 1.24f, 0f); st.rotateX(0.45f); st.scale(0.20f, 1.05f, 0.20f); renderer.drawMesh(assets.unitCyl); st.pop()

    // Glowing cyan vocal sac
    val sac = 0.16f * (1f + sin(t * (if (state == "CHASE") 14f else 4.5f)) * 0.18f)
    renderer.setMaterial(baseColorHex = 0x00e5ff, emissiveHex = 0x00e5ff, emissiveIntensity = 1.9f, unlit = true)
    st.push(); st.translate(0f, 1.48f, 0.26f); st.scale(sac, sac, sac); renderer.drawMesh(assets.unitSphere); st.pop()

    // Eyeless split vertical maw head + tendrils
    st.push()
    st.translate(0f, 1.82f, 0.38f)
    st.rotateY(if (shocked) cos(t * 44f) * 0.7f else sin(t * 5.0f) * 0.35f)
    renderer.setMaterial(baseColorHex = 0x9ab0bd, roughness = 0.5f)
    st.push(); st.translate(0f, 0f, -0.05f); st.scale(0.19f, 0.20f, 0.27f); renderer.drawMesh(assets.unitSphere); st.pop()

    val split = when {
      grabActive -> 0.42f - grabBiteProgress * 0.25f + abs(sin(t * 18f)) * 0.28f
      state == "CHASE" -> 0.22f + abs(sin(t * 14f)) * 0.26f
      else -> 0.06f
    }
    for (side in intArrayOf(-1, 1)) {
      st.push()
      st.translate(side * 0.07f, -0.02f, 0.14f)
      st.rotateY(side * split)
      renderer.setMaterial(baseColorHex = 0x9ab0bd, roughness = 0.5f)
      st.push(); st.scale(0.11f, 0.26f, 0.16f); renderer.drawMesh(assets.unitBox); st.pop()
      for (ft in -2..2) {
        st.push()
        st.translate(-side * 0.06f, ft * 0.048f, 0.05f)
        st.rotateZ(side * GlMath.HALF_PI)
        st.scale(0.015f, 0.085f, 0.015f)
        renderer.drawMesh(assets.unitCone)
        st.pop()
      }
      st.pop()
    }
    renderer.setMaterial(baseColorHex = 0x00f0ff, emissiveHex = 0x00f0ff, emissiveIntensity = 1.6f, unlit = true)
    for (i in -3..3) {
      st.push()
      st.translate(i * 0.05f, 0.18f, -0.08f)
      st.rotateZ(-i * 0.2f)
      st.rotateX(-0.4f)
      st.scale(0.015f, 0.44f, 0.015f)
      renderer.drawMesh(assets.unitCyl)
      st.pop()
    }
    st.pop() // head

    // Scythe-clawed gaunt arms
    val spd = if (state == "CHASE") 12f else 5.5f
    for (side in intArrayOf(-1, 1)) {
      val rot = if (grabActive) -1.45f + sin(t * 20f) * 0.35f * (-side)
      else if (state == "CHASE") -0.9f + sin(t * spd) * 0.45f * (-side)
      else sin(t * spd) * 0.3f * (-side)
      st.push()
      st.translate(side * 0.30f, 1.56f, 0.16f)
      st.rotateX(rot)
      renderer.setMaterial(diffuse = assets.cyanVeinTex, baseColorHex = 0x1e2c38, emissiveHex = 0x005e70, emissiveIntensity = 1.1f)
      st.push(); st.translate(0f, -0.34f, 0f); st.scale(0.045f, 0.72f, 0.045f); renderer.drawMesh(assets.unitCyl); st.pop()
      renderer.setMaterial(baseColorHex = 0x9ab0bd, roughness = 0.45f)
      st.push(); st.translate(0f, -0.88f, 0.18f); st.rotateX(PI.toFloat() * 0.68f); st.scale(0.045f, 0.65f, 0.045f); renderer.drawMesh(assets.unitCone); st.pop()
      st.pop()
    }

    // Legs
    renderer.setMaterial(diffuse = assets.cyanVeinTex, baseColorHex = 0x1e2c38, emissiveHex = 0x005e70, emissiveIntensity = 1.0f)
    for (side in intArrayOf(-1, 1)) {
      st.push()
      st.translate(side * 0.14f, 0.45f, -0.06f)
      st.rotateX(sin(t * spd) * 0.38f * (-side))
      st.scale(0.055f, 0.92f, 0.055f)
      renderer.drawMesh(assets.unitCyl)
      st.pop()
    }

    st.pop()
  }

  override fun drawTransparent(renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    if (grabActive) return
    val pulse = 1f + ((t * (if (state == "CHASE") 3.2f else 1.2f)) % 1f) * 2.6f
    val alpha = max(0.05f, 0.55f - (pulse - 1f) * 0.2f)
    renderer.setMaterial(baseColorHex = 0x00f0ff, alpha = alpha, emissiveHex = 0x00f0ff, emissiveIntensity = 1.5f, unlit = true)
    val st = renderer.stack
    st.push()
    st.translate(x, 0.08f, z)
    st.rotateX(-GlMath.HALF_PI)
    st.scale(pulse, pulse, 1f)
    renderer.drawMesh(assets.sonarRing)
    st.pop()
  }
}

class SurungenMonster(waypoints: List<WorldXZ>) : BaseMonster(
  name = "SÜRÜNGEN-07",
  waypoints = waypoints,
  startX = (waypoints.getOrNull(0) ?: StationMap.gridToWorld(11, 17)).x,
  startZ = (waypoints.getOrNull(0) ?: StationMap.gridToWorld(11, 17)).z,
) {
  override fun updateHost(
    dt: Float,
    players: List<PlayerTargetInfo>,
    alarmActive: Boolean,
    doors: List<DoorEntity>?,
    flares: List<ActiveFlarePos>,
    diffCfg: DifficultyTuning,
    onPlayerHit: (String, String) -> Unit,
    onMimicTrigger: ((String) -> Unit)?,
    onMonsterDoor: ((DoorEntity, Boolean) -> Unit)?,
  ) {
    stateTimer = max(0f, stateTimer - dt)
    attackCooldown = max(0f, attackCooldown - dt)
    shockTimer = max(0f, shockTimer - dt)
    if (stunTimer > 0f) {
      stunTimer = max(0f, stunTimer - dt)
      if (stunTimer <= 0f && state == "STUNNED") state = "PATROL"
      return
    }
    val alivePlayers = players.filter { it.alive }
    if (alivePlayers.isEmpty()) return

    val recoiling = reactToFlares(flares, true)
    var closestTarget: PlayerTargetInfo? = null
    var closestDist = Float.MAX_VALUE

    if (!recoiling) {
      for (p in alivePlayers) {
        val pg = StationMap.worldToGrid(p.x, p.z)
        if (StationMap.isSafeZoneCell(pg.gx, pg.gz)) continue
        if (p.hiding && !p.flashlightOn) continue
        val dist = hypot(p.x - x, p.z - z)
        val los = dist < 17f * diffCfg.detectMult && StationMap.hasLineOfSight(x, z, p.x, p.z, doors)
        if (dist < 1.32f && los && attackCooldown <= 0f) {
          attackCooldown = 2.6f
          stunTimer = 2.0f
          onPlayerHit(p.id, name)
          state = "PATROL"
          return
        }
        val detectRange = (if (p.flashlightOn) 14.5f else 8.5f) * diffCfg.detectMult
        if (los && dist < detectRange && dist < closestDist) {
          closestDist = dist
          closestTarget = p
          state = "CHASE"
          targetX = p.x
          targetZ = p.z
          stateTimer = 4.6f
        }
      }
    }

    if (alarmActive && state == "PATROL") {
      val nonSafe = alivePlayers.firstOrNull {
        val g = StationMap.worldToGrid(it.x, it.z)
        !StationMap.isSafeZoneCell(g.gx, g.gz) && !it.hiding
      }
      if (nonSafe != null) {
        state = "CHASE"
        targetX = nonSafe.x
        targetZ = nonSafe.z
        stateTimer = 4.0f
      }
    }

    if (state != "PATROL" && stateTimer <= 0f) state = "PATROL"
    if (state == "PATROL") {
      val wp = waypoints[waypointIndex]
      targetX = wp.x
      targetZ = wp.z
      if (hypot(targetX - x, targetZ - z) < 1.0f) {
        waypointIndex = (waypointIndex + 1) % waypoints.size
      }
    } else if (closestTarget != null) {
      targetX = closestTarget.x
      targetZ = closestTarget.z
    }

    val baseSpeed = when (state) {
      "CHASE" -> 4.8f
      "FLARE_RECOIL" -> 4.4f
      else -> 2.95f
    }
    stepToward(baseSpeed * diffCfg.speedMult, dt, doors, onMonsterDoor)
  }

  override fun drawOpaque(renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (grabActive) grabX else x
    val py = if (grabActive) grabY + 0.72f else 0f
    val pz = if (grabActive) grabZ else z
    val pYaw = if (grabActive) grabYaw else yaw
    val shocked = shockTimer > 0f

    auraColorHex = if (shocked) 0x00e5ff else 0x76ff03
    auraIntensity = if (shocked) 3.2f else if (grabActive) 3.2f else if (state == "CHASE") 2.4f else 1.1f
    auraHeight = 0.72f
    auraRange = 6.4f

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    if (grabActive) st.rotateX(-0.35f + grabBiteProgress * 0.25f) else if (shocked) st.rotateZ(sin(t * 58f) * 0.25f)

    // Body thorax + abdomen
    st.push()
    st.translate(0f, 0.48f, 0f)
    if (grabActive) st.rotateX(-0.25f)
    renderer.setMaterial(diffuse = assets.acidVeinTex, baseColorHex = 0x16261b, emissiveHex = 0x1e5c10, emissiveIntensity = 1.4f, metallic = 0.5f, roughness = 0.25f)
    st.push(); st.scale(0.46f, 0.24f, 0.68f); renderer.drawMesh(assets.unitBox); st.pop()
    st.push(); st.translate(0f, 0.04f, -0.52f); st.scale(0.27f, 0.22f, 0.40f); renderer.drawMesh(assets.unitSphere); st.pop()

    // 3 glowing acid sacs
    val sacScale = 1f + sin(t * 7f) * 0.14f
    renderer.setMaterial(baseColorHex = 0x76ff03, emissiveHex = 0x76ff03, emissiveIntensity = 2.0f, unlit = true)
    for (s in 0 until 3) {
      val rad = (0.11f - s * 0.015f) * sacScale
      st.push(); st.translate(0f, 0.20f, 0.08f - s * 0.28f); st.scale(rad, rad, rad); renderer.drawMesh(assets.unitSphere); st.pop()
    }

    // Tail
    renderer.setMaterial(diffuse = assets.acidVeinTex, baseColorHex = 0x16261b, emissiveHex = 0x1e5c10, emissiveIntensity = 1.2f)
    st.push()
    st.translate(0f, 0.08f, -0.82f)
    st.rotateY(sin(t * (if (state == "CHASE") 12f else 4f)) * 0.35f)
    st.push(); st.translate(0f, 0.12f, -0.22f); st.rotateX(-PI.toFloat() * 0.58f); st.scale(0.06f, 0.55f, 0.06f); renderer.drawMesh(assets.unitCone); st.pop()
    st.pop()

    // Head + 6 eyes + snapping mandibles
    st.push()
    st.translate(0f, 0.06f, 0.52f)
    st.rotateZ(sin(t * 10f) * 0.18f)
    st.push(); st.scale(0.38f, 0.22f, 0.36f); renderer.drawMesh(assets.unitBox); st.pop()

    renderer.setMaterial(baseColorHex = 0x9cff2e, emissiveHex = 0x9cff2e, emissiveIntensity = 2.2f, unlit = true)
    val eyes = arrayOf(-0.12f to 0.05f, 0.12f to 0.05f, -0.06f to 0.07f, 0.06f to 0.07f, -0.09f to -0.02f, 0.09f to -0.02f)
    for ((ex, ey) in eyes) {
      st.push(); st.translate(ex, ey, 0.185f); st.scale(0.026f, 0.026f, 0.026f); renderer.drawMesh(assets.unitSphere); st.pop()
    }

    val snap = if (grabActive) abs(sin(t * 22f)) * 0.46f else if (state == "CHASE") abs(sin(t * 16f)) * 0.35f else 0.08f
    renderer.setMaterial(baseColorHex = 0xcfd6c6, roughness = 0.4f)
    st.push(); st.translate(-0.11f, -0.05f, 0.26f); st.rotateX(PI.toFloat() * 0.52f); st.rotateZ(-0.22f - snap); st.scale(0.036f, 0.28f, 0.036f); renderer.drawMesh(assets.unitCone); st.pop()
    st.push(); st.translate(0.11f, -0.05f, 0.26f); st.rotateX(PI.toFloat() * 0.52f); st.rotateZ(0.22f + snap); st.scale(0.036f, 0.28f, 0.036f); renderer.drawMesh(assets.unitCone); st.pop()
    st.pop() // head
    st.pop() // body

    // 6 articulated spider legs
    val legCoords = arrayOf(
      -0.24f to 0.34f, 0.24f to 0.34f,
      -0.26f to 0.0f, 0.26f to 0.0f,
      -0.24f to -0.34f, 0.24f to -0.34f,
    )
    val legSpd = if (state == "CHASE") 19f else 9.5f
    legCoords.forEachIndexed { idx, (lx, lz) ->
      val side = if (lx > 0f) 1f else -1f
      val swing = if (grabActive) sin(t * 28f + idx) * 0.55f else sin(t * legSpd + idx * 1.05f) * 0.42f
      st.push()
      st.translate(lx, 0.48f, lz)
      st.rotateX(swing)
      renderer.setMaterial(diffuse = assets.acidVeinTex, baseColorHex = 0x16261b, emissiveHex = 0x1e5c10, emissiveIntensity = 1.0f)
      st.push(); st.translate(side * 0.18f, 0.08f, 0f); st.rotateZ(side * -1.1f); st.scale(0.028f, 0.42f, 0.028f); renderer.drawMesh(assets.unitCyl); st.pop()
      renderer.setMaterial(baseColorHex = 0xcfd6c6, roughness = 0.4f)
      st.push(); st.translate(side * 0.34f, -0.22f, 0f); st.rotateZ(side * 0.22f); st.scale(0.018f, 0.52f, 0.018f); renderer.drawMesh(assets.unitCyl); st.pop()
      st.pop()
    }

    st.pop()
  }
}

class NobetciMonster(waypoints: List<WorldXZ>) : BaseMonster(
  name = "NÖBETÇİ-09",
  waypoints = waypoints,
  startX = (waypoints.getOrNull(0) ?: StationMap.gridToWorld(15, 8)).x,
  startZ = (waypoints.getOrNull(0) ?: StationMap.gridToWorld(15, 8)).z,
) {
  override fun updateHost(
    dt: Float,
    players: List<PlayerTargetInfo>,
    alarmActive: Boolean,
    doors: List<DoorEntity>?,
    flares: List<ActiveFlarePos>,
    diffCfg: DifficultyTuning,
    onPlayerHit: (String, String) -> Unit,
    onMimicTrigger: ((String) -> Unit)?,
    onMonsterDoor: ((DoorEntity, Boolean) -> Unit)?,
  ) {
    stateTimer = max(0f, stateTimer - dt)
    attackCooldown = max(0f, attackCooldown - dt)
    shockTimer = max(0f, shockTimer - dt)
    if (stunTimer > 0f) {
      stunTimer = max(0f, stunTimer - dt)
      if (stunTimer <= 0f && state == "STUNNED") state = "PATROL"
      return
    }
    val alivePlayers = players.filter { it.alive }
    if (alivePlayers.isEmpty()) return

    reactToFlares(flares, false)
    var closestTarget: PlayerTargetInfo? = null
    var closestDist = Float.MAX_VALUE

    for (p in alivePlayers) {
      val pg = StationMap.worldToGrid(p.x, p.z)
      if (StationMap.isSafeZoneCell(pg.gx, pg.gz)) continue
      if (p.hiding && !p.flashlightOn) continue
      val dist = hypot(p.x - x, p.z - z)
      val los = dist < 18f * diffCfg.detectMult && StationMap.hasLineOfSight(x, z, p.x, p.z, doors)
      if (dist < 1.55f && los && attackCooldown <= 0f) {
        attackCooldown = 3.5f
        stunTimer = 2.6f
        onPlayerHit(p.id, name)
        state = "PATROL"
        return
      }
      if ((los && dist < (if (p.flashlightOn) 15.5f else 7.5f) * diffCfg.detectMult) ||
        (p.sprinting && dist < 12.0f * diffCfg.detectMult)
      ) {
        if (dist < closestDist) {
          closestDist = dist
          closestTarget = p
        }
        state = "CHASE"
        targetX = p.x
        targetZ = p.z
        stateTimer = 5.2f
      }
    }

    if (alarmActive && state == "PATROL") {
      val nonSafe = alivePlayers.firstOrNull {
        val g = StationMap.worldToGrid(it.x, it.z)
        !StationMap.isSafeZoneCell(g.gx, g.gz) && !it.hiding
      }
      if (nonSafe != null) {
        state = "INVESTIGATE_SOUND"
        targetX = nonSafe.x
        targetZ = nonSafe.z
        stateTimer = 5.0f
      }
    }

    if (state != "PATROL" && stateTimer <= 0f) state = "PATROL"
    if (state == "PATROL") {
      val wp = waypoints[waypointIndex]
      targetX = wp.x
      targetZ = wp.z
      if (hypot(targetX - x, targetZ - z) < 1.0f) {
        waypointIndex = (waypointIndex + 1) % waypoints.size
      }
    } else if (closestTarget != null) {
      targetX = closestTarget.x
      targetZ = closestTarget.z
    }

    val baseSpeed = when (state) {
      "CHASE" -> 3.55f
      "INVESTIGATE_SOUND" -> 2.75f
      else -> 2.05f
    }
    stepToward(baseSpeed * diffCfg.speedMult, dt, doors, onMonsterDoor)
  }

  override fun drawOpaque(renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    val st = renderer.stack
    val px = if (grabActive) grabX else x
    val py = if (grabActive) grabY - 0.1f else 0f
    val pz = if (grabActive) grabZ else z
    val pYaw = if (grabActive) grabYaw else yaw
    val shocked = shockTimer > 0f

    auraColorHex = when {
      shocked -> 0x00e5ff
      grabActive -> 0xff5500
      else -> 0xffab00
    }
    auraIntensity = if (shocked) 3.4f else if (grabActive) 3.5f else if (state == "CHASE") 2.6f else 1.3f
    auraHeight = 2.2f
    auraRange = 8.2f

    st.push()
    st.translate(px, py, pz)
    st.rotateY(pYaw)
    if (grabActive) st.rotateZ(sin(t * 16f) * 0.07f) else if (shocked) st.rotateZ(sin(t * 42f) * 0.14f)

    // Armored Chest + Power Backpack + Pauldrons
    renderer.setMaterial(diffuse = assets.rustedArmorTex, baseColorHex = 0x3b4852, metallic = 0.82f, roughness = 0.34f)
    st.push(); st.translate(0f, 1.48f, 0f); st.scale(0.88f, 1.06f, 0.56f); renderer.drawMesh(assets.unitBox); st.pop()
    st.push(); st.translate(0f, 1.56f, -0.36f); st.scale(0.56f, 0.66f, 0.28f); renderer.drawMesh(assets.unitBox); st.pop()
    st.push(); st.translate(-0.54f, 1.90f, 0f); st.scale(0.26f, 0.26f, 0.26f); renderer.drawMesh(assets.unitSphere); st.pop()
    st.push(); st.translate(0.54f, 1.90f, 0f); st.scale(0.26f, 0.26f, 0.26f); renderer.drawMesh(assets.unitSphere); st.pop()
    for (sx in floatArrayOf(-0.6f, 0.6f)) {
      st.push()
      st.translate(sx, 2.15f, 0f)
      st.rotateZ(if (sx > 0f) -0.45f else 0.45f)
      st.scale(0.055f, 0.32f, 0.055f)
      renderer.drawMesh(assets.unitCone)
      st.pop()
    }

    // Power core & visor amber glow
    renderer.setMaterial(baseColorHex = 0xffab00, emissiveHex = 0xffab00, emissiveIntensity = 2.2f, unlit = true)
    st.push(); st.translate(0f, 1.56f, -0.49f); st.scale(0.09f, 0.48f, 0.09f); renderer.drawMesh(assets.unitCyl); st.pop()

    // Mutated flesh burst ribs
    renderer.setMaterial(diffuse = assets.orangeVeinTex, baseColorHex = 0x561d1d, emissiveHex = 0x702200, emissiveIntensity = 1.0f)
    for (r in 0 until 3) {
      st.push(); st.translate(0.22f, 1.62f - r * 0.14f, 0.25f); st.rotateY(0.4f); st.scale(0.75f, 0.75f, 0.75f); renderer.drawMesh(assets.ribTorus); st.pop()
    }

    // Head: Shattered riot helmet + cyclops eye + iron-toothed jaw
    st.push()
    st.translate(0f, 2.24f, 0.08f)
    renderer.setMaterial(diffuse = assets.rustedArmorTex, baseColorHex = 0x3b4852, metallic = 0.82f, roughness = 0.34f)
    st.push(); st.translate(0f, 0.05f, 0f); st.scale(0.25f, 0.36f, 0.25f); renderer.drawMesh(assets.unitCyl); st.pop()
    renderer.setMaterial(diffuse = assets.orangeVeinTex, baseColorHex = 0x561d1d, emissiveHex = 0x702200, emissiveIntensity = 0.9f)
    st.push(); st.translate(0.02f, -0.02f, 0.08f); st.scale(0.20f, 0.20f, 0.20f); renderer.drawMesh(assets.unitSphere); st.pop()
    renderer.setMaterial(baseColorHex = 0xffab00, emissiveHex = 0xffab00, emissiveIntensity = 2.4f, unlit = true)
    st.push(); st.translate(-0.04f, 0.04f, 0.23f); st.scale(0.068f, 0.068f, 0.068f); renderer.drawMesh(assets.unitSphere); st.pop()
    st.push(); st.translate(0.09f, 0.08f, 0.21f); st.rotateZ(-0.22f); st.scale(0.22f, 0.06f, 0.10f); renderer.drawMesh(assets.unitBox); st.pop()

    val jawOpen = if (grabActive) 0.45f - grabBiteProgress * 0.35f + abs(sin(t * 12f)) * 0.25f
    else if (state == "CHASE") 0.28f + abs(sin(t * 9f)) * 0.24f else 0.05f
    st.push()
    st.translate(0f, -0.14f, 0.08f)
    st.rotateX(jawOpen)
    renderer.setMaterial(baseColorHex = 0x2a343d, metallic = 0.82f)
    st.push(); st.translate(0f, -0.04f, 0.08f); st.scale(0.24f, 0.10f, 0.22f); renderer.drawMesh(assets.unitBox); st.pop()
    renderer.setMaterial(baseColorHex = 0xb0a594, roughness = 0.5f)
    for (ti in 0 until 4) {
      val tt = (ti / 3f) * 2f - 1f
      st.push(); st.translate(tt * 0.09f, 0.02f, 0.17f); st.scale(0.015f, 0.08f, 0.015f); renderer.drawMesh(assets.unitCone); st.pop()
    }
    st.pop() // jaw
    st.pop() // head

    val spd = if (state == "CHASE") 7.5f else 4.2f
    // Right arm + Spiked Mace
    val rRot = if (grabActive) -1.1f - grabBiteProgress * 0.65f else if (state == "CHASE") -0.55f + sin(t * spd) * 0.38f else sin(t * spd) * 0.15f
    st.push()
    st.translate(0.56f, 1.82f, 0.04f)
    st.rotateX(rRot)
    renderer.setMaterial(diffuse = assets.orangeVeinTex, baseColorHex = 0x561d1d, emissiveHex = 0x702200, emissiveIntensity = 0.9f)
    st.push(); st.translate(0f, -0.45f, 0f); st.scale(0.10f, 0.96f, 0.10f); renderer.drawMesh(assets.unitCyl); st.pop()
    renderer.setMaterial(diffuse = assets.rustedArmorTex, baseColorHex = 0x3b4852, metallic = 0.85f)
    st.push(); st.translate(0f, -0.88f, 0.44f); st.rotateX(PI.toFloat() / 2.3f); st.scale(0.052f, 1.45f, 0.052f); renderer.drawMesh(assets.unitCyl); st.pop()
    st.push(); st.translate(0f, -1.04f, 0.95f); st.scale(0.22f, 0.22f, 0.34f); renderer.drawMesh(assets.unitBox); st.pop()
    st.pop()

    // Left hydraulic claw arm
    val lRot = if (grabActive) -1.5f + sin(t * 15f) * 0.25f else if (state == "CHASE") -0.95f - sin(t * spd) * 0.32f else -sin(t * spd) * 0.25f
    st.push()
    st.translate(-0.56f, 1.82f, 0.04f)
    st.rotateX(lRot)
    renderer.setMaterial(diffuse = assets.rustedArmorTex, baseColorHex = 0x3b4852, metallic = 0.85f)
    st.push(); st.translate(0f, -0.44f, 0f); st.scale(0.10f, 0.94f, 0.10f); renderer.drawMesh(assets.unitCyl); st.pop()
    renderer.setMaterial(baseColorHex = 0xb0a594)
    for (c in -1..1) {
      st.push(); st.translate(c * 0.05f, -0.98f, 0.08f); st.rotateX(PI.toFloat() * 0.8f); st.scale(0.032f, 0.28f, 0.032f); renderer.drawMesh(assets.unitCone); st.pop()
    }
    st.pop()

    // Heavy armored legs
    renderer.setMaterial(diffuse = assets.rustedArmorTex, baseColorHex = 0x3b4852, metallic = 0.82f)
    for (side in intArrayOf(-1, 1)) {
      st.push()
      st.translate(side * 0.23f, 0.48f, 0f)
      st.rotateX(sin(t * spd) * 0.35f * (-side))
      st.scale(0.13f, 0.96f, 0.13f)
      renderer.drawMesh(assets.unitCyl)
      st.pop()
    }

    st.pop()
  }
}

class MonsterSystem(worldState: StationWorldState) {
  val yanki = YankiMonster(worldState.patrolWaypoints)
  val golge = GolgeStalker(worldState.stalkerWaypoints)
  val surungen = SurungenMonster(worldState.crawlerWaypoints)
  val nobetci = NobetciMonster(worldState.enforcerWaypoints)

  val all: List<BaseMonster> = listOf(yanki, golge, surungen, nobetci)
  var assets: MonsterGpuAssets? = null
    private set

  fun initGl(renderer: StationWorldRenderer) {
    assets = MonsterGpuAssets(renderer.meshes, renderer.textures)
  }

  fun findByName(name: String): BaseMonster? =
    all.firstOrNull { it.name.equals(name, ignoreCase = true) }

  fun updateAllHost(
    dt: Float,
    players: List<PlayerTargetInfo>,
    alarmActive: Boolean,
    doors: List<DoorEntity>?,
    flares: List<ActiveFlarePos>,
    diffCfg: DifficultyTuning,
    onPlayerHit: (String, String) -> Unit,
    onMimicTrigger: ((String) -> Unit)?,
    onMonsterDoor: ((DoorEntity, Boolean) -> Unit)?,
  ) {
    for (m in all) {
      m.updateHost(dt, players, alarmActive, doors, flares, diffCfg, onPlayerHit, onMimicTrigger, onMonsterDoor)
    }
  }

  fun updateOwnedHost(
    ownedIndices: Set<Int>,
    dt: Float,
    players: List<PlayerTargetInfo>,
    alarmActive: Boolean,
    doors: List<DoorEntity>?,
    flares: List<ActiveFlarePos>,
    diffCfg: DifficultyTuning,
    onPlayerHit: (String, String) -> Unit,
    onMimicTrigger: ((String) -> Unit)?,
    onMonsterDoor: ((DoorEntity, Boolean) -> Unit)?,
  ) {
    all.forEachIndexed { idx, m ->
      if (idx in ownedIndices) {
        m.updateHost(dt, players, alarmActive, doors, flares, diffCfg, onPlayerHit, onMimicTrigger, onMonsterDoor)
      }
    }
  }

  fun collectAuraLights(outLights: MutableList<DynamicPointLight>) {
    for (m in all) {
      val c = com.example.gles.core.Color3.fromHex(m.auraColorHex)
      val mx = if (m.grabActive) m.grabX else m.x
      val mz = if (m.grabActive) m.grabZ else m.z
      val my = if (m.grabActive) m.grabY + m.auraHeight else m.auraHeight
      outLights.add(DynamicPointLight(mx, my, mz, c.r, c.g, c.b, m.auraIntensity, m.auraRange))
    }
  }

  fun drawOpaque(renderer: StationWorldRenderer, timeSec: Float) {
    val a = assets ?: return
    for (m in all) m.drawOpaque(renderer, a, timeSec)
  }

  fun drawTransparent(renderer: StationWorldRenderer, timeSec: Float) {
    val a = assets ?: return
    for (m in all) m.drawTransparent(renderer, a, timeSec)
  }
}
