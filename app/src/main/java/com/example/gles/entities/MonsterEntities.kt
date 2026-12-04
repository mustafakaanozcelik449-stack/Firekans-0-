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
  var y: Float = 0f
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

  open fun applyTaserStun(duration: Float = 4.5f) {
    stunTimer = max(stunTimer, duration)
    shockTimer = max(shockTimer, duration)
    state = "STUNNED"
  }

  open fun interpolateHeightRemote(dt: Float) {}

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

  // Cached BFS next-step state to avoid running BFS every frame
  private var cachedCurGx: Int = Int.MIN_VALUE
  private var cachedCurGz: Int = Int.MIN_VALUE
  private var cachedTgtGx: Int = Int.MIN_VALUE
  private var cachedTgtGz: Int = Int.MIN_VALUE
  private var cachedNextPacked: Int = -1
  private var bfsCooldown: Float = 0f

  protected fun reactToFlares(flares: List<ActiveFlarePos>, repel: Boolean): Boolean {
    if (flares.isEmpty()) return false
    for (i in 0 until flares.size) {
      val f = flares[i]
      val fx = f.x - x
      val fz = f.z - z
      val dSq = fx * fx + fz * fz
      if (repel && dSq < 27.04f) { // 5.2f^2
        val ax = x - f.x
        val az = z - f.z
        val len = hypot(ax, az).coerceAtLeast(1e-3f)
        state = "FLARE_RECOIL"
        targetX = x + (ax / len) * 5.0f
        targetZ = z + (az / len) * 5.0f
        stateTimer = 1.6f
        return true
      } else if (!repel && dSq < 156.25f && state != "CHASE") { // 12.5f^2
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
    bfsCooldown = max(0f, bfsCooldown - dt)

    var lockedDoorNearby = false
    if (doors != null) {
      for (i in 0 until doors.size) {
        val d = doors[i]
        val dxDoor = d.x - x
        val dzDoor = d.z - z
        val dSqDoor = dxDoor * dxDoor + dzDoor * dzDoor
        if (!d.unlocked && dSqDoor < 64f) {
          lockedDoorNearby = true
        }
        if (d.openProgress < 0.72f && dSqDoor < 4.84f) { // 2.2f^2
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

    val toTgtDx = targetX - x
    val toTgtDz = targetZ - z
    val toTgtDistSq = toTgtDx * toTgtDx + toTgtDz * toTgtDz

    val destX: Float
    val destZ: Float
    if (toTgtDistSq < 81f && !lockedDoorNearby &&
      StationMap.hasFastWallLos(x, z, targetX, targetZ, startPad = 0.25f, endPad = 0.25f)
    ) {
      destX = targetX
      destZ = targetZ
    } else {
      val curGx = StationMap.worldToGridX(x)
      val curGz = StationMap.worldToGridZ(z)
      val tgtGx = StationMap.worldToGridX(targetX)
      val tgtGz = StationMap.worldToGridZ(targetZ)
      if (curGx != cachedCurGx || curGz != cachedCurGz || tgtGx != cachedTgtGx || tgtGz != cachedTgtGz || bfsCooldown <= 0f) {
        cachedCurGx = curGx
        cachedCurGz = curGz
        cachedTgtGx = tgtGx
        cachedTgtGz = tgtGz
        cachedNextPacked = StationMap.findNextStepBfsPacked(curGx, curGz, tgtGx, tgtGz, doors)
        bfsCooldown = 0.28f
      }
      if (cachedNextPacked >= 0) {
        val nextGx = cachedNextPacked % StationMap.GRID_COLS
        val nextGz = cachedNextPacked / StationMap.GRID_COLS
        destX = StationMap.gridToWorldX(nextGx)
        destZ = StationMap.gridToWorldZ(nextGz)
      } else {
        destX = targetX
        destZ = targetZ
      }
    }

    val dx = destX - x
    val dz = destZ - z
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

    var anyAlive = false
    var nonSafeAlarmTarget: PlayerTargetInfo? = null
    var mimicLureTarget: PlayerTargetInfo? = null
    var firstDead: PlayerTargetInfo? = null
    for (i in 0 until players.size) {
      val p = players[i]
      if (!p.alive) {
        if (firstDead == null) firstDead = p
      } else {
        anyAlive = true
      }
    }
    if (!anyAlive) return

    val recoiling = reactToFlares(flares, true)
    var closestTarget: PlayerTargetInfo? = null
    var closestDist = Float.MAX_VALUE

    for (i in 0 until players.size) {
      val p = players[i]
      if (!p.alive) continue
      val pgx = StationMap.worldToGridX(p.x)
      val pgz = StationMap.worldToGridZ(p.z)
      if (StationMap.isSafeZoneCell(pgx, pgz)) continue
      if (alarmActive && nonSafeAlarmTarget == null && !p.hiding) {
        nonSafeAlarmTarget = p
      }

      val dist = hypot(p.x - x, p.z - z)
      if (state == "PATROL" && mimicCooldown <= 0f && mimicLureTarget == null && dist in 5.0f..22.0f) {
        mimicLureTarget = p
      }

      if (recoiling) continue
      if (p.hiding && !p.flashlightOn && p.micLevel < 0.25f) continue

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

    if (alarmActive && state == "PATROL" && nonSafeAlarmTarget != null) {
      state = "INVESTIGATE_SOUND"
      targetX = nonSafeAlarmTarget.x
      targetZ = nonSafeAlarmTarget.z
      stateTimer = 5.0f
    }

    if (state == "PATROL" && mimicCooldown <= 0f && mimicLureTarget != null) {
      var otherAlive: PlayerTargetInfo? = null
      for (i in 0 until players.size) {
        val cand = players[i]
        if (cand.id != mimicLureTarget.id) {
          otherAlive = cand
          break
        }
      }
      val mimicSrc = firstDead ?: otherAlive ?: mimicLureTarget
      state = "MIMIC_LURE"
      stateTimer = 3.0f
      mimicCooldown = 16f + (abs(sin(x + z)) * 8f)
      onMimicTrigger?.invoke(mimicSrc.name)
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
    var anyAlive = false
    for (i in 0 until players.size) {
      if (players[i].alive) {
        anyAlive = true
        break
      }
    }
    if (!anyAlive) return

    reactToFlares(flares, false)
    var closestTarget: PlayerTargetInfo? = null
    var closestDist = Float.MAX_VALUE
    var nonSafeAlarmTarget: PlayerTargetInfo? = null

    for (i in 0 until players.size) {
      val p = players[i]
      if (!p.alive) continue
      val pgx = StationMap.worldToGridX(p.x)
      val pgz = StationMap.worldToGridZ(p.z)
      if (StationMap.isSafeZoneCell(pgx, pgz)) continue
      if (alarmActive && nonSafeAlarmTarget == null && !p.hiding) {
        nonSafeAlarmTarget = p
      }
      if (p.hiding && p.micLevel < 0.28f) continue

      val dist = hypot(p.x - x, p.z - z)
      val los = dist < 24f && StationMap.hasLineOfSight(x, z, p.x, p.z, doors)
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

    if (alarmActive && state == "PATROL" && nonSafeAlarmTarget != null) {
      state = "CHASE"
      targetX = nonSafeAlarmTarget.x
      targetZ = nonSafeAlarmTarget.z
      stateTimer = 4.5f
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
    var anyAlive = false
    for (i in 0 until players.size) {
      if (players[i].alive) {
        anyAlive = true
        break
      }
    }
    if (!anyAlive) return

    val recoiling = reactToFlares(flares, true)
    var closestTarget: PlayerTargetInfo? = null
    var closestDist = Float.MAX_VALUE
    var nonSafeAlarmTarget: PlayerTargetInfo? = null

    for (i in 0 until players.size) {
      val p = players[i]
      if (!p.alive) continue
      val pgx = StationMap.worldToGridX(p.x)
      val pgz = StationMap.worldToGridZ(p.z)
      if (StationMap.isSafeZoneCell(pgx, pgz)) continue
      if (alarmActive && nonSafeAlarmTarget == null && !p.hiding) {
        nonSafeAlarmTarget = p
      }
      if (recoiling) continue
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

    if (alarmActive && state == "PATROL" && nonSafeAlarmTarget != null) {
      state = "CHASE"
      targetX = nonSafeAlarmTarget.x
      targetZ = nonSafeAlarmTarget.z
      stateTimer = 4.0f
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
    var anyAlive = false
    for (i in 0 until players.size) {
      if (players[i].alive) {
        anyAlive = true
        break
      }
    }
    if (!anyAlive) return

    reactToFlares(flares, false)
    var closestTarget: PlayerTargetInfo? = null
    var closestDist = Float.MAX_VALUE
    var nonSafeAlarmTarget: PlayerTargetInfo? = null

    for (i in 0 until players.size) {
      val p = players[i]
      if (!p.alive) continue
      val pgx = StationMap.worldToGridX(p.x)
      val pgz = StationMap.worldToGridZ(p.z)
      if (StationMap.isSafeZoneCell(pgx, pgz)) continue
      if (alarmActive && nonSafeAlarmTarget == null && !p.hiding) {
        nonSafeAlarmTarget = p
      }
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

    if (alarmActive && state == "PATROL" && nonSafeAlarmTarget != null) {
      state = "INVESTIGATE_SOUND"
      targetX = nonSafeAlarmTarget.x
      targetZ = nonSafeAlarmTarget.z
      stateTimer = 5.0f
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

class TavanAvcisiMonster(waypoints: List<WorldXZ>) : BaseMonster(
  name = "TAVAN-11",
  waypoints = waypoints,
  startX = (waypoints.getOrNull(0) ?: StationMap.gridToWorld(10.5f, 8.5f)).x,
  startZ = (waypoints.getOrNull(0) ?: StationMap.gridToWorld(10.5f, 8.5f)).z,
) {
  companion object {
    const val CEILING_Y = StationMap.WALL_HEIGHT - 0.34f
  }

  var ceilingDropBurstPending: Boolean = false
  var stalkTelegraphTimer: Float = 0f
  var flinchCooldown: Float = 0f
  var bugWalkPhase: Float = 0f
  private var dropTargetX: Float = x
  private var dropTargetZ: Float = z

  init {
    y = CEILING_Y
    state = "CEILING_PATROL"
  }

  fun applyFlashlightDeterrent(uvMode: Boolean, fromX: Float, fromZ: Float): Boolean {
    if (y < 2.2f || flinchCooldown > 0f || stunTimer > 0f) return false
    if (state == "CEILING_DROP" || state == "CEILING_RETREAT") return false
    flinchCooldown = if (uvMode) 3.4f else 2.2f
    val ax = x - fromX
    val az = z - fromZ
    val len = hypot(ax, az).coerceAtLeast(1e-3f)
    if (uvMode) {
      state = "CEILING_RETREAT"
      stateTimer = 3.2f
      targetX = x + (ax / len) * 6.0f
      targetZ = z + (az / len) * 6.0f
      return true
    } else if (state == "CEILING_STALK") {
      // Bright upward flashlight briefly delays ambush drop
      stalkTelegraphTimer = max(stalkTelegraphTimer, 0.85f)
      return true
    }
    return false
  }

  override fun interpolateHeightRemote(dt: Float) {
    val tgtY = when (state) {
      "CEILING_PATROL", "CEILING_STALK", "CEILING_RETREAT", "CEILING_CLIMB" -> CEILING_Y
      else -> 0f
    }
    val speed = if (state == "CEILING_DROP" || state == "STUNNED") 11.5f else 4.2f
    if (y < tgtY) {
      y = minOf(tgtY, y + speed * dt)
    } else if (y > tgtY) {
      y = max(tgtY, y - speed * dt)
    }
  }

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
    flinchCooldown = max(0f, flinchCooldown - dt)

    if (stunTimer > 0f) {
      stunTimer = max(0f, stunTimer - dt)
      if (y > 0f) {
        y = max(0f, y - 10.8f * dt)
        if (y <= 0.01f) {
          y = 0f
          ceilingDropBurstPending = true
        }
      }
      if (stunTimer <= 0f && state == "STUNNED") {
        state = "CEILING_CLIMB"
        stateTimer = 2.5f
      }
      return
    }

    var anyAlive = false
    for (i in 0 until players.size) {
      if (players[i].alive) {
        anyAlive = true
        break
      }
    }
    if (!anyAlive) return

    val recoiling = reactToFlares(flares, true)
    if (recoiling) {
      if (y > 2.0f) {
        state = "CEILING_RETREAT"
        stateTimer = 2.6f
      }
    }

    if (state == "CEILING_DROP") {
      y = max(0f, y - 12.0f * dt)
      x += (dropTargetX - x) * minOf(1f, dt * 4.5f)
      z += (dropTargetZ - z) * minOf(1f, dt * 4.5f)
      if (y <= 0.01f) {
        y = 0f
        ceilingDropBurstPending = true
        state = "CHASE"
        stateTimer = 6.8f
      }
      return
    }

    if (state == "CEILING_CLIMB") {
      y = minOf(CEILING_Y, y + 3.8f * dt)
      if (y >= CEILING_Y - 0.02f) {
        y = CEILING_Y
        state = "CEILING_PATROL"
      }
      return
    }

    var closestTarget: PlayerTargetInfo? = null
    var closestDist = Float.MAX_VALUE
    var nonSafeAlarmTarget: PlayerTargetInfo? = null

    for (i in 0 until players.size) {
      val p = players[i]
      if (!p.alive) continue
      val pgx = StationMap.worldToGridX(p.x)
      val pgz = StationMap.worldToGridZ(p.z)
      if (StationMap.isSafeZoneCell(pgx, pgz)) continue
      if (alarmActive && nonSafeAlarmTarget == null && !p.hiding) {
        nonSafeAlarmTarget = p
      }
      if (recoiling || state == "CEILING_RETREAT") continue
      if (p.hiding && !p.flashlightOn && p.micLevel < 0.25f) continue

      val dist = hypot(p.x - x, p.z - z)
      val los = dist < 19f * diffCfg.detectMult && StationMap.hasLineOfSight(x, z, p.x, p.z, doors)

      // Attack only when on the ground/low lunge height
      if (y < 1.2f && dist < 1.44f && los && attackCooldown <= 0f) {
        attackCooldown = 3.2f
        stunTimer = 1.6f
        onPlayerHit(p.id, name)
        state = "CEILING_CLIMB"
        stateTimer = 2.2f
        return
      }

      val detectRange = (if (p.flashlightOn || p.sprinting) 15.5f else 9.0f) * diffCfg.detectMult
      if (los && dist < detectRange && dist < closestDist) {
        closestDist = dist
        closestTarget = p
      }
    }

    if (state != "CEILING_RETREAT" && state != "FLARE_RECOIL") {
      if (closestTarget != null) {
        targetX = closestTarget.x
        targetZ = closestTarget.z
        if (y > 2.2f) {
          if (state != "CEILING_STALK") {
            state = "CEILING_STALK"
            stalkTelegraphTimer = 1.15f
          }
          stateTimer = 4.8f
          stalkTelegraphTimer = max(0f, stalkTelegraphTimer - dt)
          if (closestDist < 2.45f && stalkTelegraphTimer <= 0f && attackCooldown <= 0f) {
            state = "CEILING_DROP"
            dropTargetX = closestTarget.x
            dropTargetZ = closestTarget.z
            return
          }
        } else {
          state = "CHASE"
          stateTimer = 5.5f
        }
      } else if (alarmActive && (state == "CEILING_PATROL" || state == "PATROL") && nonSafeAlarmTarget != null) {
        state = if (y > 2.2f) "CEILING_STALK" else "CHASE"
        targetX = nonSafeAlarmTarget.x
        targetZ = nonSafeAlarmTarget.z
        stateTimer = 4.6f
        stalkTelegraphTimer = 1.1f
      } else if (stateTimer <= 0f) {
        if (y < 2.2f) {
          state = "CEILING_CLIMB"
          stateTimer = 2.4f
          return
        } else {
          state = "CEILING_PATROL"
        }
      }
    } else if (stateTimer <= 0f) {
      state = if (y > 2.2f) "CEILING_PATROL" else "CEILING_CLIMB"
    }

    if (state == "CEILING_PATROL" || state == "PATROL") {
      if (y < CEILING_Y) y = minOf(CEILING_Y, y + 3.5f * dt)
      val wp = waypoints[waypointIndex]
      targetX = wp.x
      targetZ = wp.z
      if (hypot(targetX - x, targetZ - z) < 1.0f) {
        waypointIndex = (waypointIndex + 1) % waypoints.size
      }
    }

    val baseSpeed = when (state) {
      "CHASE" -> 4.65f
      "CEILING_RETREAT", "FLARE_RECOIL" -> 4.25f
      "CEILING_STALK" -> 3.85f
      else -> 2.75f
    }
    stepToward(baseSpeed * diffCfg.speedMult, dt, doors, onMonsterDoor)
  }

  override fun drawOpaque(renderer: StationWorldRenderer, assets: MonsterGpuAssets, t: Float) {
    MonsterModelRenderer.drawTavan(this, renderer, assets, t)
  }
}

class MonsterSystem(worldState: StationWorldState) {
  val yanki = YankiMonster(worldState.patrolWaypoints)
  val golge = GolgeStalker(worldState.stalkerWaypoints)
  val surungen = SurungenMonster(worldState.crawlerWaypoints)
  val nobetci = NobetciMonster(worldState.enforcerWaypoints)
  val tavan = TavanAvcisiMonster(worldState.ceilingWaypoints)

  val all: List<BaseMonster> = listOf(yanki, golge, surungen, nobetci, tavan)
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
      val my = if (m.grabActive) m.grabY + m.auraHeight else m.y + m.auraHeight
      outLights.add(DynamicPointLight(mx, my, mz, c.r, c.g, c.b, m.auraIntensity, m.auraRange))
    }
  }

  fun drawOpaque(renderer: StationWorldRenderer, timeSec: Float) {
    val a = assets ?: return
    for (i in 0 until all.size) {
      val m = all[i]
      val mx = if (m.grabActive) m.grabX else m.x
      val mz = if (m.grabActive) m.grabZ else m.z
      if (!m.grabActive && !renderer.isVisibleNow(mx, mz, maxDistSq = 950f, marginCos = -0.22f, cullByWalls = true)) continue
      m.drawOpaque(renderer, a, timeSec)
    }
  }

  fun drawTransparent(renderer: StationWorldRenderer, timeSec: Float) {
    val a = assets ?: return
    for (i in 0 until all.size) {
      val m = all[i]
      val mx = if (m.grabActive) m.grabX else m.x
      val mz = if (m.grabActive) m.grabZ else m.z
      if (!m.grabActive && !renderer.isVisibleNow(mx, mz, maxDistSq = 950f, marginCos = -0.22f, cullByWalls = true)) continue
      if (!m.grabActive) {
        val hFrac = (m.y / TavanAvcisiMonster.CEILING_Y).coerceIn(0f, 1f)
        val (baseSx, baseSz) = when (m) {
          is SurungenMonster -> 1.45f to 1.85f
          is TavanAvcisiMonster -> (1.60f - hFrac * 0.45f) to (1.95f - hFrac * 0.55f)
          is NobetciMonster -> 1.65f to 1.65f
          else -> 1.25f to 1.25f
        }
        val shadowAlpha = if (m is TavanAvcisiMonster) (0.64f - hFrac * 0.24f) else 0.64f
        renderer.drawContactShadow(mx, mz, baseSx, baseSz, shadowAlpha)
      }
      m.drawTransparent(renderer, a, timeSec)
    }
  }
}
