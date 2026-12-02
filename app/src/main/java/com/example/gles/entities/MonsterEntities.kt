package com.example.gles.entities

import com.example.gles.core.GlMath
import com.example.gles.world.DoorEntity
import com.example.gles.world.DynamicPointLight
import com.example.gles.world.StationMap
import com.example.gles.world.StationWorldRenderer
import com.example.gles.world.StationWorldState
import com.example.gles.world.WorldXZ
import kotlin.math.abs
import kotlin.math.atan2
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

  val animState = com.example.gles.core.EntityAnimState()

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
    MonsterModelRenderer.drawYanki(this, renderer, assets, t)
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
    MonsterModelRenderer.drawGolge(this, renderer, assets, t)
  }

  override fun drawTransparent(renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    if (grabActive || state == "PATROL") return
    val pulse = 1f + ((t * (if (state == "CHASE") 2.6f else 1.1f)) % 1f) * 2.2f
    val alpha = max(0.03f, 0.22f - (pulse - 1f) * 0.09f)
    renderer.setMaterial(baseColorHex = 0x3b6c76, alpha = alpha, emissiveHex = 0x2c5660, emissiveIntensity = 0.55f, unlit = true)
    val st = renderer.stack
    st.push()
    st.translate(x, 0.06f, z)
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
    MonsterModelRenderer.drawSurungen(this, renderer, assets, t)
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
    MonsterModelRenderer.drawNobetci(this, renderer, assets, t)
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
    assets = MonsterGpuAssets(
      meshes = renderer.meshes,
      textures = renderer.textures,
      lowMemoryMode = renderer.lowMemoryMode,
      requestedTexSize = renderer.entityTexSize,
      renderer = renderer,
    )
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
      if (m.auraIntensity <= 0.02f) continue
      val c = com.example.gles.core.Color3.fromHex(m.auraColorHex)
      val mx = if (m.grabActive) m.grabX else m.x
      val mz = if (m.grabActive) m.grabZ else m.z
      val my = if (m.grabActive) m.grabY + m.auraHeight else m.auraHeight
      outLights.add(DynamicPointLight(mx, my, mz, c.r, c.g, c.b, m.auraIntensity, m.auraRange))
    }
  }

  fun drawOpaque(renderer: StationWorldRenderer, timeSec: Float) {
    val a = assets ?: return
    for (m in all) {
      val mx = if (m.grabActive) m.grabX else m.x
      val mz = if (m.grabActive) m.grabZ else m.z
      if (!m.grabActive && !renderer.isVisibleNow(mx, mz, maxDistSq = 950f)) continue
      m.drawOpaque(renderer, a, timeSec)
    }
  }

  fun drawTransparent(renderer: StationWorldRenderer, timeSec: Float) {
    val a = assets ?: return
    for (m in all) {
      val mx = if (m.grabActive) m.grabX else m.x
      val mz = if (m.grabActive) m.grabZ else m.z
      if (!m.grabActive && !renderer.isVisibleNow(mx, mz, maxDistSq = 950f)) continue
      if (!m.grabActive) {
        val (sx, sz) = when (m) {
          is SurungenMonster -> 1.45f to 1.85f
          is NobetciMonster -> 1.65f to 1.65f
          else -> 1.25f to 1.25f
        }
        renderer.drawContactShadow(mx, mz, sx, sz, 0.64f)
      }
      m.drawTransparent(renderer, a, timeSec)
    }
  }
}
