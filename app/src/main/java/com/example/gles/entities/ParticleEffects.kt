package com.example.gles.entities

import android.opengl.GLES30
import com.example.gles.core.Color3
import com.example.gles.core.GlMath
import com.example.gles.core.GpuMesh
import com.example.gles.core.MeshBuilders
import com.example.gles.core.MeshRegistry
import com.example.gles.core.Vec3
import com.example.gles.world.DynamicPointLight
import com.example.gles.world.FloorSurface
import com.example.gles.world.StationWorldRenderer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class ParticleGpuAssets(meshes: MeshRegistry) {
  val quadMesh: GpuMesh = meshes.track(MeshBuilders.createPlane(1f, 1f))
  val ringMesh: GpuMesh = meshes.track(MeshBuilders.createRing(0.14f, 0.24f, 22))
  val cylMesh: GpuMesh = meshes.track(MeshBuilders.createCylinder(1f, 1f, 1f, 8))
  val boxMesh: GpuMesh = meshes.track(MeshBuilders.createBox(1f, 1f, 1f))
  val sphereMesh: GpuMesh = meshes.track(MeshBuilders.createSphere(1f, 8, 10))
  val footprintMesh: GpuMesh = meshes.track(MeshBuilders.createPlane(0.18f, 0.32f))
}

data class SteamEmitter(
  val x: Float,
  val y: Float,
  val z: Float,
  val colorHex: Int,
  var cooldown: Float,
)

data class SparkEmitter(
  val x: Float,
  val y: Float,
  val z: Float,
  val colorHex: Int,
  var cooldown: Float,
)

data class EffectParticle(
  var x: Float,
  var y: Float,
  var z: Float,
  var vx: Float,
  var vy: Float,
  var vz: Float,
  val gravity: Float,
  val bounce: Float,
  var life: Float,
  val maxLife: Float,
  var size: Float,
  val grow: Float,
  val colorHex: Int,
  val baseAlpha: Float,
  val additive: Boolean,
)

data class SurfaceRipple(
  val x: Float,
  val y: Float,
  val z: Float,
  val colorHex: Int,
  var life: Float,
  val maxLife: Float,
  val scaleSpeed: Float,
  val additive: Boolean,
)

data class FootprintDecal(
  val x: Float,
  val z: Float,
  val yaw: Float,
  val colorHex: Int,
  var life: Float,
  val maxLife: Float,
)

data class DebrisProp(
  val kind: String,
  var x: Float,
  var y: Float,
  var z: Float,
  var vx: Float,
  var vy: Float,
  var vz: Float,
  var rotX: Float,
  var rotY: Float,
  var life: Float,
  var bounces: Int,
  val collisionFn: (Float, Float, Float) -> Boolean,
  val onBounce: ((String, Float, Float, Float) -> Unit)?,
)

data class ActiveFlare(
  var x: Float,
  var y: Float,
  var z: Float,
  var vx: Float,
  var vy: Float,
  var vz: Float,
  var rotY: Float,
  var life: Float,
  var smokeCooldown: Float,
  var bounces: Int,
  var lightIntensity: Float,
  val collisionFn: (Float, Float, Float) -> Boolean,
  val onBounce: ((String, Float, Float, Float) -> Unit)?,
)

data class BeamSegment(
  val mx: Float,
  val my: Float,
  val mz: Float,
  val yaw: Float,
  val pitch: Float,
  val length: Float,
  val radius: Float,
  val colorHex: Int,
)

data class ActiveBeamFlash(
  val segments: List<BeamSegment>,
  val flashX: Float,
  val flashY: Float,
  val flashZ: Float,
  val flashColorHex: Int,
  var life: Float,
  val maxLife: Float,
)

class ParticleEffectsManager {
  private var assets: ParticleGpuAssets? = null

  private val steamVents = ArrayList<SteamEmitter>(6)
  private val sparkPoints = ArrayList<SparkEmitter>(6)
  private val particles = ArrayList<EffectParticle>(160)
  private val ripples = ArrayList<SurfaceRipple>(24)
  private val footprints = ArrayList<FootprintDecal>(32)
  private val debrisProps = ArrayList<DebrisProp>(16)
  val activeFlares = ArrayList<ActiveFlare>(8)
  private val beamFlashes = ArrayList<ActiveBeamFlash>(12)

  var performanceMode: Boolean = false
    private set
  private var maxParticles = 140
  private val maxFootprints = 28

  fun initGl(renderer: StationWorldRenderer) {
    assets = ParticleGpuAssets(renderer.meshes)
  }

  fun setPerformanceMode(enabled: Boolean) {
    performanceMode = enabled
    maxParticles = if (enabled) 20 else 140
    if (enabled) {
      footprints.clear()
      ripples.clear()
      while (particles.size > 20) particles.removeAt(0)
    }
  }

  fun registerSteamVent(x: Float, y: Float, z: Float, colorHex: Int) {
    steamVents.add(SteamEmitter(x, y, z, colorHex, Random.nextFloat() * 0.6f))
  }

  fun registerSparkSource(x: Float, y: Float, z: Float, colorHex: Int) {
    sparkPoints.add(SparkEmitter(x, y, z, colorHex, 1.5f + Random.nextFloat() * 3.5f))
  }

  fun emitSparks(
    x: Float,
    y: Float,
    z: Float,
    colorHex: Int = 0xffb84d,
    count: Int = 12,
    speedScale: Float = 1.0f,
  ) {
    val actualCount = if (performanceMode) min(3, count) else count
    for (i in 0 until actualCount) {
      if (particles.size >= maxParticles) particles.removeAt(0)
      val ang = Random.nextFloat() * GlMath.TWO_PI
      val spd = (1.1f + Random.nextFloat() * 2.8f) * speedScale
      val maxLife = 0.35f + Random.nextFloat() * 0.45f
      particles.add(
        EffectParticle(
          x = x,
          y = y,
          z = z,
          vx = cos(ang) * spd,
          vy = (1.0f + Random.nextFloat() * 2.4f) * speedScale,
          vz = sin(ang) * spd,
          gravity = 9.2f,
          bounce = 0.42f,
          life = maxLife,
          maxLife = maxLife,
          size = (0.09f + Random.nextFloat() * 0.11f) * speedScale,
          grow = 0f,
          colorHex = colorHex,
          baseAlpha = 1.0f,
          additive = true,
        )
      )
    }
  }

  fun emitSmoke(
    x: Float,
    y: Float,
    z: Float,
    colorHex: Int = 0xb8d4e0,
    size: Float = 0.55f,
    vy: Float = 0.65f,
  ) {
    if (performanceMode && particles.size >= 10) return
    if (particles.size >= maxParticles) particles.removeAt(0)
    val maxLife = 1.35f + Random.nextFloat() * 0.65f
    particles.add(
      EffectParticle(
        x = x,
        y = y,
        z = z,
        vx = (Random.nextFloat() - 0.5f) * 0.28f,
        vy = vy,
        vz = (Random.nextFloat() - 0.5f) * 0.28f,
        gravity = -0.15f,
        bounce = 0f,
        life = maxLife,
        maxLife = maxLife,
        size = size * 0.5f,
        grow = size * 0.9f,
        colorHex = colorHex,
        baseAlpha = 0.24f,
        additive = false,
      )
    )
  }

  fun emitWaterSplash(x: Float, z: Float, intensity: Float = 1.0f) {
    if (performanceMode) return
    val clamped = intensity.coerceIn(0.6f, 1.5f)
    val count = (7f * clamped).toInt()
    for (i in 0 until count) {
      if (particles.size >= maxParticles) particles.removeAt(0)
      val ang = Random.nextFloat() * GlMath.TWO_PI
      val spd = (0.55f + Random.nextFloat() * 1.15f) * clamped
      val maxLife = 0.28f + Random.nextFloat() * 0.22f
      particles.add(
        EffectParticle(
          x = x + (Random.nextFloat() - 0.5f) * 0.25f,
          y = 0.04f,
          z = z + (Random.nextFloat() - 0.5f) * 0.25f,
          vx = cos(ang) * spd,
          vy = (0.9f + Random.nextFloat() * 1.35f) * clamped,
          vz = sin(ang) * spd,
          gravity = 8.6f,
          bounce = 0f,
          life = maxLife,
          maxLife = maxLife,
          size = 0.06f + Random.nextFloat() * 0.06f,
          grow = 0f,
          colorHex = 0x7fd8ff,
          baseAlpha = 0.85f,
          additive = false,
        )
      )
    }
    ripples.add(SurfaceRipple(x, 0.022f, z, 0x9ce2ff, 0.55f, 0.55f, 2.8f * clamped, false))
  }

  fun spawnFootprint(x: Float, z: Float, yaw: Float, isLeft: Boolean, surface: FloorSurface) {
    if (performanceMode || surface == FloorSurface.PUDDLE) return
    if (footprints.size >= maxFootprints) footprints.removeAt(0)
    val rightX = cos(yaw)
    val rightZ = -sin(yaw)
    val sideOffset = if (isLeft) -0.14f else 0.14f
    val col = if (surface == FloorSurface.METAL) 0x16242b else 0x09131a
    footprints.add(
      FootprintDecal(
        x = x + rightX * sideOffset,
        z = z + rightZ * sideOffset,
        yaw = yaw,
        colorHex = col,
        life = 6.5f,
        maxLife = 6.5f,
      )
    )
  }

  fun dropDebrisProp(
    kind: String,
    origin: Vec3,
    dir: Vec3,
    collisionFn: (Float, Float, Float) -> Boolean,
    onBounce: ((String, Float, Float, Float) -> Unit)? = null,
  ) {
    if (performanceMode) {
      onBounce?.invoke(kind, 0.85f, origin.x, origin.z)
      return
    }
    val speed = if (kind == "TASER") 5.2f else 3.2f
    debrisProps.add(
      DebrisProp(
        kind = kind,
        x = origin.x,
        y = max(0.45f, origin.y),
        z = origin.z,
        vx = dir.x * speed + (Random.nextFloat() - 0.5f) * 1.1f,
        vy = 1.4f + Random.nextFloat() * 0.9f,
        vz = dir.z * speed + (Random.nextFloat() - 0.5f) * 1.1f,
        rotX = 0f,
        rotY = 0f,
        life = 10.0f,
        bounces = 0,
        collisionFn = collisionFn,
        onBounce = onBounce,
      )
    )
  }

  fun throwFlare(
    origin: Vec3,
    dir: Vec3,
    collisionFn: (Float, Float, Float) -> Boolean,
    onBounce: ((String, Float, Float, Float) -> Unit)? = null,
  ): ActiveFlare {
    val speed = 9.5f
    val flare = ActiveFlare(
      x = origin.x,
      y = max(0.25f, origin.y),
      z = origin.z,
      vx = dir.x * speed,
      vy = max(1.2f, dir.y * speed + 2.4f),
      vz = dir.z * speed,
      rotY = 0f,
      life = 13.0f,
      smokeCooldown = 0f,
      bounces = 0,
      lightIntensity = 5.8f,
      collisionFn = collisionFn,
      onBounce = onBounce,
    )
    activeFlares.add(flare)
    return flare
  }

  fun triggerTaserArc(startVec: Vec3, endVec: Vec3) {
    val segs = ArrayList<BeamSegment>(16)
    val boltCount = if (performanceMode) 1 else 3
    val steps = 6
    for (b in 0 until boltCount) {
      var px = startVec.x
      var py = startVec.y
      var pz = startVec.z
      val col = if (b == 0) 0xffffff else 0x00e5ff
      for (i in 1..steps) {
        val t = i.toFloat() / steps
        var nx = GlMath.lerp(startVec.x, endVec.x, t)
        var ny = GlMath.lerp(startVec.y, endVec.y, t)
        var nz = GlMath.lerp(startVec.z, endVec.z, t)
        if (i < steps) {
          nx += (Random.nextFloat() - 0.5f) * 0.24f
          ny += (Random.nextFloat() - 0.5f) * 0.24f
          nz += (Random.nextFloat() - 0.5f) * 0.24f
        }
        segs.add(makeSegment(px, py, pz, nx, ny, nz, 0.016f, col))
        px = nx; py = ny; pz = nz
      }
    }
    emitSparks(endVec.x, endVec.y, endVec.z, 0x40e8ff, 18, 1.3f)
    beamFlashes.add(
      ActiveBeamFlash(
        segments = segs,
        flashX = GlMath.lerp(startVec.x, endVec.x, 0.55f),
        flashY = GlMath.lerp(startVec.y, endVec.y, 0.55f),
        flashZ = GlMath.lerp(startVec.z, endVec.z, 0.55f),
        flashColorHex = 0x28f0ff,
        life = 0.24f,
        maxLife = 0.24f,
      )
    )
  }

  fun emitCompanionBolt(startVec: Vec3, endVec: Vec3, colorHex: Int = 0x39ff88) {
    val core = makeSegment(startVec.x, startVec.y, startVec.z, endVec.x, endVec.y, endVec.z, 0.0065f, 0xf2fbff)
    val halo = makeSegment(startVec.x, startVec.y, startVec.z, endVec.x, endVec.y, endVec.z, 0.014f, colorHex)
    emitSparks(startVec.x, startVec.y, startVec.z, 0xffd180, 4, 0.55f)
    emitSparks(endVec.x, endVec.y, endVec.z, colorHex, if (performanceMode) 4 else 12, 1.15f)
    beamFlashes.add(
      ActiveBeamFlash(
        segments = listOf(core, halo),
        flashX = startVec.x,
        flashY = startVec.y,
        flashZ = startVec.z,
        flashColorHex = colorHex,
        life = 0.085f,
        maxLife = 0.085f,
      )
    )
  }

  fun emitShockwaveRing(x: Float, y: Float, z: Float, colorHex: Int = 0x00e5ff, speed: Float = 10.5f) {
    if (performanceMode) return
    ripples.add(SurfaceRipple(x, max(0.05f, y), z, colorHex, 0.45f, 0.45f, speed, true))
  }

  private fun makeSegment(
    x1: Float, y1: Float, z1: Float,
    x2: Float, y2: Float, z2: Float,
    radius: Float,
    colorHex: Int,
  ): BeamSegment {
    val dx = x2 - x1
    val dy = y2 - y1
    val dz = z2 - z1
    val horiz = hypot(dx, dz)
    val len = hypot(horiz, dy).coerceAtLeast(0.01f)
    val yaw = atan2(dx, dz)
    val pitch = -atan2(dy, horiz)
    return BeamSegment(
      mx = (x1 + x2) * 0.5f,
      my = (y1 + y2) * 0.5f,
      mz = (z1 + z2) * 0.5f,
      yaw = yaw,
      pitch = pitch,
      length = len,
      radius = radius,
      colorHex = colorHex,
    )
  }

  fun update(dt: Float, tSec: Float) {
    if (!performanceMode) {
      for (v in steamVents) {
        v.cooldown -= dt
        if (v.cooldown <= 0f) {
          v.cooldown = 0.22f + Random.nextFloat() * 0.24f
          emitSmoke(
            v.x + (Random.nextFloat() - 0.5f) * 0.2f,
            v.y,
            v.z + (Random.nextFloat() - 0.5f) * 0.2f,
            v.colorHex,
            0.62f,
            0.75f + Random.nextFloat() * 0.45f,
          )
        }
      }
      for (s in sparkPoints) {
        s.cooldown -= dt
        if (s.cooldown <= 0f) {
          s.cooldown = 2.6f + Random.nextFloat() * 4.2f
          emitSparks(s.x, s.y, s.z, s.colorHex, 7, 0.78f)
        }
      }
    }

    for (i in activeFlares.size - 1 downTo 0) {
      val f = activeFlares[i]
      f.life -= dt
      if (f.life <= 0f) {
        activeFlares.removeAt(i)
        continue
      }
      if (f.y > 0.06f || abs(f.vy) > 0.2f) {
        f.vy -= 11.5f * dt
        val nx = f.x + f.vx * dt
        val nz = f.z + f.vz * dt
        var hitWall = false
        if (f.collisionFn(nx, f.z, 0.14f)) {
          f.vx *= -0.42f
          hitWall = true
        } else {
          f.x = nx
        }
        if (f.collisionFn(f.x, nz, 0.14f)) {
          f.vz *= -0.42f
          hitWall = true
        } else {
          f.z = nz
        }
        if (hitWall && f.bounces < 4) {
          f.bounces++
          f.onBounce?.invoke("FLARE", 0.75f, f.x, f.z)
        }
        f.y += f.vy * dt
        if (f.y <= 0.05f) {
          f.y = 0.05f
          if (abs(f.vy) > 1.2f) {
            val strength = min(1.2f, abs(f.vy) / 5.5f)
            f.vy = -f.vy * 0.32f
            emitSparks(f.x, 0.08f, f.z, 0xff5252, 6, 0.7f)
            if (f.bounces < 4) {
              f.bounces++
              f.onBounce?.invoke("FLARE", strength, f.x, f.z)
            }
          } else {
            f.vy = 0f
          }
          f.vx *= 0.65f
          f.vz *= 0.65f
        }
        f.rotY += dt * 4.5f
      } else {
        f.vx *= 0.9f
        f.vz *= 0.9f
      }

      val fade = min(1f, f.life / 2.0f)
      val flicker = 0.78f + 0.28f * sin(tSec * 36f + i * 2f) + (Random.nextFloat() - 0.5f) * 0.22f
      f.lightIntensity = max(0.2f, 5.8f * fade * flicker)

      if (!performanceMode) {
        f.smokeCooldown -= dt
        if (f.smokeCooldown <= 0f) {
          f.smokeCooldown = 0.09f
          emitSmoke(f.x, f.y + 0.12f, f.z, 0xff6e6e, 0.45f, 0.95f)
          if (Random.nextFloat() < 0.45f) {
            emitSparks(f.x, f.y + 0.06f, f.z, 0xff4444, 2, 0.55f)
          }
        }
      }
    }

    for (i in debrisProps.size - 1 downTo 0) {
      val d = debrisProps[i]
      d.life -= dt
      if (d.life <= 0f) {
        debrisProps.removeAt(i)
        continue
      }
      if (d.y > 0.05f || abs(d.vy) > 0.15f) {
        d.vy -= 10.8f * dt
        val nx = d.x + d.vx * dt
        val nz = d.z + d.vz * dt
        if (d.collisionFn(nx, d.z, 0.08f)) d.vx *= -0.45f else d.x = nx
        if (d.collisionFn(d.x, nz, 0.08f)) d.vz *= -0.45f else d.z = nz
        d.y += d.vy * dt
        if (d.y <= 0.04f) {
          d.y = 0.04f
          if (abs(d.vy) > 0.95f) {
            val amp = min(1.0f, abs(d.vy) / 4.2f)
            d.vy = -d.vy * 0.38f
            if (d.bounces < 3) {
              d.bounces++
              d.onBounce?.invoke(d.kind, amp, d.x, d.z)
            }
          } else {
            d.vy = 0f
          }
          d.vx *= 0.62f
          d.vz *= 0.62f
        }
        d.rotX += dt * 7.0f
        d.rotY += dt * 5.2f
      }
    }

    for (i in ripples.size - 1 downTo 0) {
      val r = ripples[i]
      r.life -= dt
      if (r.life <= 0f) ripples.removeAt(i)
    }

    for (i in footprints.size - 1 downTo 0) {
      val fp = footprints[i]
      fp.life -= dt
      if (fp.life <= 0f) footprints.removeAt(i)
    }

    for (i in beamFlashes.size - 1 downTo 0) {
      val bf = beamFlashes[i]
      bf.life -= dt
      if (bf.life <= 0f) beamFlashes.removeAt(i)
    }

    for (i in particles.size - 1 downTo 0) {
      val p = particles[i]
      p.life -= dt
      if (p.life <= 0f) {
        particles.removeAt(i)
        continue
      }
      p.vy -= p.gravity * dt
      p.x += p.vx * dt
      p.y += p.vy * dt
      p.z += p.vz * dt
      if (p.bounce > 0f && p.y < 0.03f) {
        p.y = 0.03f
        p.vy = abs(p.vy) * p.bounce
        p.vx *= 0.75f
        p.vz *= 0.75f
      }
      if (p.grow > 0f) p.size += p.grow * dt
    }
  }

  fun collectLights(outLights: MutableList<DynamicPointLight>) {
    for (f in activeFlares) {
      outLights.add(DynamicPointLight(f.x, f.y + 0.12f, f.z, 1f, 0.18f, 0.18f, f.lightIntensity, 16f))
    }
    for (bf in beamFlashes) {
      val k = (bf.life / bf.maxLife).coerceIn(0f, 1f)
      val c = Color3.fromHex(bf.flashColorHex)
      outLights.add(DynamicPointLight(bf.flashX, bf.flashY, bf.flashZ, c.r, c.g, c.b, 8.5f * k, 11f))
    }
  }

  fun drawOpaque(renderer: StationWorldRenderer) {
    val a = assets ?: return
    val st = renderer.stack

    for (f in activeFlares) {
      st.push()
      st.translate(f.x, f.y, f.z)
      st.rotateY(f.rotY)
      renderer.setMaterial(baseColorHex = 0xc62828, roughness = 0.35f, metallic = 0.3f)
      st.push(); st.rotateZ(GlMath.HALF_PI); st.scale(0.036f, 0.24f, 0.036f); renderer.drawMesh(a.cylMesh); st.pop()
      renderer.setMaterial(baseColorHex = 0xff5a5a, emissiveHex = 0xff4040, emissiveIntensity = 2.4f, unlit = true)
      st.push(); st.translate(0.12f, 0f, 0f); st.scale(0.055f, 0.055f, 0.055f); renderer.drawMesh(a.sphereMesh); st.pop()
      st.pop()
    }

    for (d in debrisProps) {
      st.push()
      st.translate(d.x, d.y, d.z)
      st.rotateX(d.rotX)
      st.rotateY(d.rotY)
      when (d.kind) {
        "BATTERY" -> {
          renderer.setMaterial(baseColorHex = 0x3b4954, metallic = 0.85f, roughness = 0.3f)
          st.rotateZ(GlMath.HALF_PI)
          st.scale(0.032f, 0.11f, 0.032f)
          renderer.drawMesh(a.cylMesh)
        }
        "PILL" -> {
          renderer.setMaterial(baseColorHex = 0xe67e22, metallic = 0.1f, roughness = 0.45f)
          st.rotateZ(GlMath.HALF_PI)
          st.scale(0.036f, 0.12f, 0.036f)
          renderer.drawMesh(a.cylMesh)
        }
        else -> {
          renderer.setMaterial(baseColorHex = 0x1e88e5, metallic = 0.45f, roughness = 0.35f)
          st.scale(0.075f, 0.045f, 0.095f)
          renderer.drawMesh(a.boxMesh)
        }
      }
      st.pop()
    }
  }

  fun drawTransparent(renderer: StationWorldRenderer, camPos: Vec3) {
    val a = assets ?: return
    val texPack = renderer.pack ?: return
    val st = renderer.stack

    // Wet Footprints
    for (fp in footprints) {
      val alpha = 0.52f * min(1f, fp.life / 3.0f)
      renderer.setMaterial(diffuse = texPack.haloTex, baseColorHex = fp.colorHex, alpha = alpha)
      st.push()
      st.translate(fp.x, 0.017f, fp.z)
      st.rotateY(fp.yaw)
      st.rotateX(-GlMath.HALF_PI)
      renderer.drawMesh(a.footprintMesh)
      st.pop()
    }

    // Water ripples & shockwaves
    for (r in ripples) {
      val progress = 1f - r.life / r.maxLife
      val sc = 1f + progress * r.scaleSpeed
      val alpha = (if (r.additive) 0.85f else 0.58f) * (r.life / r.maxLife)
      if (r.additive) GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
      else GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
      renderer.setMaterial(baseColorHex = r.colorHex, alpha = alpha, unlit = true)
      st.push()
      st.translate(r.x, r.y, r.z)
      st.rotateX(-GlMath.HALF_PI)
      st.scale(sc, sc, 1f)
      renderer.drawMesh(a.ringMesh)
      st.pop()
    }

    // Energy / Taser / Companion Weapon Beams
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
    for (bf in beamFlashes) {
      val alpha = (bf.life / bf.maxLife).coerceIn(0f, 1f)
      for (seg in bf.segments) {
        renderer.setMaterial(baseColorHex = seg.colorHex, alpha = alpha, emissiveHex = seg.colorHex, emissiveIntensity = 2.0f, unlit = true)
        st.push()
        st.translate(seg.mx, seg.my, seg.mz)
        st.rotateY(seg.yaw)
        st.rotateX(seg.pitch + GlMath.HALF_PI)
        st.scale(seg.radius, seg.length, seg.radius)
        renderer.drawMesh(a.cylMesh)
        st.pop()
      }
    }

    // Billboarded smoke & spark particles
    for (p in particles) {
      val ratio = (p.life / p.maxLife).coerceIn(0f, 1f)
      val alpha = p.baseAlpha * ratio
      if (p.additive) {
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        renderer.setMaterial(diffuse = texPack.sparkTex, baseColorHex = p.colorHex, alpha = alpha, unlit = true)
      } else {
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        renderer.setMaterial(diffuse = texPack.haloTex, baseColorHex = p.colorHex, alpha = alpha, unlit = true)
      }
      st.push()
      st.translate(p.x, p.y, p.z)
      st.rotateY(GlMath.atan2Yaw(camPos.x - p.x, camPos.z - p.z))
      st.scale(p.size, p.size, 1f)
      renderer.drawMesh(a.quadMesh)
      st.pop()
    }

    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
  }
}
