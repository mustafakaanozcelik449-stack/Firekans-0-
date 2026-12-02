package com.example.gles.core

import android.opengl.GLES30
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High-detail sculpted procedural mesh builders (lathe silhouettes, superellipsoid beveled
 * armor/organic forms, anatomical limbs, curved claws/mandibles, arched carapaces, and wings).
 */
object SculptedMeshes {
  private class Builder {
    val verts = ArrayList<Float>(1024)
    val idx = ArrayList<Int>(1024)

    fun addVertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float): Int {
      val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
      val id = verts.size / 8
      verts.add(x); verts.add(y); verts.add(z)
      verts.add(nx / len); verts.add(ny / len); verts.add(nz / len)
      verts.add(u); verts.add(v)
      return id
    }

    fun addTri(a: Int, b: Int, c: Int) {
      idx.add(a); idx.add(b); idx.add(c)
    }

    fun build(): GpuMesh = GpuMesh(verts.toFloatArray(), idx.toIntArray(), GLES30.GL_TRIANGLES)
  }

  /**
   * Revolves a (radius, y) profile from bottom-to-top with optional elliptical breadth (xScale, zScale)
   * and front bulge offset (zShift) for realistic chests, skulls, limbs, and organic torsos.
   */
  fun createLathe(
    profile: List<Triple<Float, Float, Float>>, // (radius, y, zOffset)
    sectors: Int = 22,
    xScale: Float = 1f,
    zScale: Float = 1f,
  ): GpuMesh {
    val b = Builder()
    val n = profile.size
    val rings = Array(n) { IntArray(sectors + 1) }

    for (r in 0 until n) {
      val (rad, y, zOff) = profile[r]
      val prev = profile[(r - 1).coerceAtLeast(0)]
      val next = profile[(r + 1).coerceAtMost(n - 1)]
      val dy = (next.second - prev.second)
      val dr = (next.first - prev.first)
      val v = r.toFloat() / (n - 1).coerceAtLeast(1)

      for (s in 0..sectors) {
        val u = s.toFloat() / sectors
        val theta = u * (PI * 2.0).toFloat()
        val sx = sin(theta)
        val cz = cos(theta)
        val px = sx * rad * xScale
        val pz = cz * rad * zScale + zOff

        // Analytic outward normal adjusted for elliptical scale & slope
        val nxBase = sx / xScale.coerceAtLeast(0.1f)
        val nzBase = cz / zScale.coerceAtLeast(0.1f)
        val nySlope = if (abs(dy) > 1e-4f) -dr / dy else if (r == 0) -1f else 1f
        b.addVertex(px, y, pz, nxBase, nySlope, nzBase, u, 1f - v).also {
          rings[r][s] = it
        }
      }
    }

    for (r in 0 until n - 1) {
      for (s in 0 until sectors) {
        val a = rings[r][s]
        val bIdx = rings[r][s + 1]
        val c = rings[r + 1][s + 1]
        val d = rings[r + 1][s]
        b.addTri(a, bIdx, c)
        b.addTri(a, c, d)
      }
    }
    return b.build()
  }

  /**
   * Superellipsoid beveled box / organic block with smooth corner highlights.
   * power = 0.25 -> crisp chamfered tactical armor; power = 0.65 -> organic cushion/muscle.
   */
  fun createRoundedBox(
    w: Float,
    h: Float,
    d: Float,
    power: Float = 0.28f,
    rings: Int = 14,
    sectors: Int = 22,
  ): GpuMesh {
    val b = Builder()
    val hx = w * 0.5f
    val hy = h * 0.5f
    val hz = d * 0.5f
    val p = power.coerceIn(0.12f, 1.0f)

    fun spow(v: Float, e: Float): Float = sign(v) * abs(v).pow(e)

    val grid = Array(rings + 1) { IntArray(sectors + 1) }
    for (r in 0..rings) {
      val v = r.toFloat() / rings
      val phi = (v - 0.5f) * PI.toFloat() // -PI/2 .. +PI/2
      val cp = cos(phi)
      val sp = sin(phi)
      for (s in 0..sectors) {
        val u = s.toFloat() / sectors
        val theta = u * (PI * 2.0).toFloat()
        val ct = cos(theta)
        val st = sin(theta)

        val ux = cp * st
        val uy = sp
        val uz = cp * ct

        val px = spow(ux, p) * hx
        val py = spow(uy, p) * hy
        val pz = spow(uz, p) * hz

        // Gradient normal of superellipsoid: sign(u) * |u|^(2-p) / axis
        val np = (2f - p).coerceAtLeast(0.4f)
        val nx = spow(ux, np) / hx.coerceAtLeast(0.01f)
        val ny = spow(uy, np) / hy.coerceAtLeast(0.01f)
        val nz = spow(uz, np) / hz.coerceAtLeast(0.01f)

        grid[r][s] = b.addVertex(px, py, pz, nx, ny, nz, u, 1f - v)
      }
    }

    for (r in 0 until rings) {
      for (s in 0 until sectors) {
        val a = grid[r][s]
        val bIdx = grid[r][s + 1]
        val c = grid[r + 1][s + 1]
        val dIdx = grid[r + 1][s]
        b.addTri(a, bIdx, c)
        b.addTri(a, c, dIdx)
      }
    }
    return b.build()
  }

  /**
   * Sculpted anatomical human torso centered at Y=0 (height ~0.78m, from pelvis -0.38 to collar +0.40).
   */
  fun createHumanTorso(female: Boolean = false): GpuMesh {
    val shoulder = if (female) 0.195f else 0.228f
    val chest = if (female) 0.180f else 0.205f
    val waist = if (female) 0.132f else 0.162f
    val hip = if (female) 0.175f else 0.176f
    return createLathe(
      profile = listOf(
        Triple(0.001f, -0.39f, 0f),
        Triple(hip * 0.78f, -0.35f, 0f),
        Triple(hip, -0.26f, 0.006f),
        Triple(waist, -0.08f, 0.008f),
        Triple(chest, 0.12f, 0.024f),
        Triple(shoulder, 0.27f, 0.012f),
        Triple(shoulder * 0.62f, 0.36f, 0.0f),
        Triple(0.078f, 0.40f, 0f),
        Triple(0.001f, 0.41f, 0f),
      ),
      sectors = 24,
      xScale = 1.08f,
      zScale = 0.66f,
    )
  }

  /**
   * Sculpted armored vest / jacket shell slightly larger than torso with beveled shoulder/chest profile.
   */
  fun createTacticalVest(female: Boolean = false): GpuMesh {
    val shoulder = if (female) 0.208f else 0.242f
    val chest = if (female) 0.194f else 0.222f
    val waist = if (female) 0.155f else 0.184f
    return createLathe(
      profile = listOf(
        Triple(0.001f, -0.25f, 0f),
        Triple(waist * 0.94f, -0.23f, 0.005f),
        Triple(waist, -0.10f, 0.012f),
        Triple(chest, 0.10f, 0.028f),
        Triple(shoulder, 0.24f, 0.014f),
        Triple(shoulder * 0.72f, 0.32f, 0.004f),
        Triple(0.095f, 0.33f, 0f),
        Triple(0.001f, 0.33f, 0f),
      ),
      sectors = 22,
      xScale = 1.12f,
      zScale = 0.72f,
    )
  }

  /**
   * Sculpted human cranium with tapered jawline, brow/cheekbone fullness, and rounded occiput.
   */
  fun createHumanCranium(): GpuMesh =
    createLathe(
      profile = listOf(
        Triple(0.001f, -0.145f, 0.018f),
        Triple(0.058f, -0.125f, 0.024f),
        Triple(0.088f, -0.075f, 0.022f),
        Triple(0.112f, -0.015f, 0.014f),
        Triple(0.124f, 0.042f, 0.005f),
        Triple(0.118f, 0.095f, -0.006f),
        Triple(0.090f, 0.135f, -0.010f),
        Triple(0.044f, 0.154f, -0.010f),
        Triple(0.001f, 0.158f, -0.010f),
      ),
      sectors = 24,
      xScale = 0.96f,
      zScale = 1.08f,
    )

  /**
   * Gaunt, elongated predatory horror cranium with pinched temples, sunken cheeks,
   * protruding heavy brow overhang, and deep shadowed eye-socket depressions.
   */
  fun createHorrorSkull(): GpuMesh =
    createLathe(
      profile = listOf(
        Triple(0.001f, -0.155f, 0.028f),
        Triple(0.042f, -0.138f, 0.036f),
        Triple(0.068f, -0.085f, 0.024f),
        Triple(0.098f, -0.025f, 0.012f),
        Triple(0.086f, 0.026f, -0.008f), // sunken orbital band
        Triple(0.116f, 0.068f, 0.018f),  // heavy protruding brow ridge
        Triple(0.114f, 0.112f, -0.014f),
        Triple(0.084f, 0.150f, -0.022f),
        Triple(0.038f, 0.170f, -0.022f),
        Triple(0.001f, 0.175f, -0.022f),
      ),
      sectors = 24,
      xScale = 0.88f,
      zScale = 1.18f,
    )

  /**
   * Sculpted anatomical limb segment (thigh/calf/bicep/forearm) centered at Y=0 with length 1.0
   * and normalized radius ~1.0 at thickest point so caller scales cleanly.
   */
  fun createTaperedLimb(rTop: Float = 0.92f, rMid: Float = 1.08f, rBot: Float = 0.68f, sectors: Int = 18): GpuMesh =
    createLathe(
      profile = listOf(
        Triple(0.001f, -0.52f, 0f),
        Triple(rBot * 0.85f, -0.49f, 0f),
        Triple(rBot, -0.40f, 0f),
        Triple(rMid * 0.94f, -0.12f, 0.04f),
        Triple(rMid, 0.14f, 0.05f),
        Triple(rTop, 0.40f, 0f),
        Triple(rTop * 0.84f, 0.49f, 0f),
        Triple(0.001f, 0.52f, 0f),
      ),
      sectors = sectors,
      xScale = 0.96f,
      zScale = 1.04f,
    )

  /**
   * Sculpted curved horn / claw / mandible tapering from base (0,0,0) forward/upward into a sharp curved tip.
   */
  fun createCurvedClaw(length: Float = 0.4f, baseRadius: Float = 0.045f, bendAngle: Float = 0.72f, segs: Int = 12, sectors: Int = 12): GpuMesh {
    val b = Builder()
    val rings = Array(segs + 1) { IntArray(sectors + 1) }

    for (i in 0..segs) {
      val t = i.toFloat() / segs
      val rad = baseRadius * (1f - t * 0.94f).pow(0.75f)
      val ang = t * bendAngle
      val cy = sin(ang) * (length / bendAngle.coerceAtLeast(0.1f)) * 0.85f + t * length * 0.25f
      val cz = (1f - cos(ang)) * (length / bendAngle.coerceAtLeast(0.1f)) * 0.9f
      // Tangent along claw
      val ty = cos(ang) * 0.85f + 0.25f
      val tz = sin(ang) * 0.9f
      val tLen = sqrt(ty * ty + tz * tz).coerceAtLeast(1e-4f)
      val fy = ty / tLen
      val fz = tz / tLen
      // Orthonormal frame: right=(1,0,0), up=(0, fz, -fy)
      val uy = fz
      val uz = -fy

      for (s in 0..sectors) {
        val u = s.toFloat() / sectors
        val th = u * (PI * 2.0).toFloat()
        val ct = cos(th)
        val st = sin(th)
        val nx = ct
        val ny = st * uy
        val nz = st * uz
        rings[i][s] = b.addVertex(
          nx * rad,
          cy + ny * rad,
          cz + nz * rad,
          nx, ny, nz,
          u, t,
        )
      }
    }

    for (i in 0 until segs) {
      for (s in 0 until sectors) {
        val a = rings[i][s]
        val bIdx = rings[i][s + 1]
        val c = rings[i + 1][s + 1]
        val d = rings[i + 1][s]
        b.addTri(a, bIdx, c)
        b.addTri(a, c, d)
      }
    }
    return b.build()
  }

  /**
   * Curved airfoil wing blade extending along +X from root X=0 to tip X=span, cambered slightly in Y/Z.
   */
  fun createWingBlade(span: Float = 0.72f, chord: Float = 0.28f, segs: Int = 8): GpuMesh {
    val b = Builder()
    val halfC = chord * 0.5f
    val top = Array(segs + 1) { IntArray(3) } // leading, mid, trailing

    for (i in 0..segs) {
      val t = i.toFloat() / segs
      val x = t * span
      val widthScale = sin((0.18f + t * 0.78f) * PI.toFloat()).coerceAtLeast(0.18f)
      val sweepZ = -t * t * chord * 0.55f
      val camberY = sin(t * PI.toFloat()) * 0.045f
      val thick = 0.016f * (1f - t * 0.7f)

      val zLead = sweepZ + halfC * widthScale
      val zMid = sweepZ
      val zTrail = sweepZ - halfC * widthScale

      top[i][0] = b.addVertex(x, camberY, zLead, 0f, 0.9f, 0.4f, t, 0f)
      top[i][1] = b.addVertex(x, camberY + thick, zMid, 0f, 1f, 0f, t, 0.5f)
      top[i][2] = b.addVertex(x, camberY - thick * 0.4f, zTrail, 0f, 0.9f, -0.4f, t, 1f)
    }

    for (i in 0 until segs) {
      // Top faces
      b.addTri(top[i][0], top[i + 1][0], top[i + 1][1])
      b.addTri(top[i][0], top[i + 1][1], top[i][1])
      b.addTri(top[i][1], top[i + 1][1], top[i + 1][2])
      b.addTri(top[i][1], top[i + 1][2], top[i][2])
      // Bottom faces (double-sided for thin wing membrane)
      b.addTri(top[i][0], top[i + 1][1], top[i + 1][0])
      b.addTri(top[i][0], top[i][1], top[i + 1][1])
      b.addTri(top[i][1], top[i + 1][2], top[i + 1][1])
      b.addTri(top[i][1], top[i][2], top[i + 1][2])
    }
    return b.build()
  }

  /**
   * Arched insect/monster dorsal carapace shell segment with smooth beveled ridge.
   */
  fun createCarapaceShell(w: Float = 0.48f, h: Float = 0.24f, d: Float = 0.34f): GpuMesh =
    createLathe(
      profile = listOf(
        Triple(0.001f, -h * 0.35f, 0f),
        Triple(0.46f, -h * 0.30f, 0f),
        Triple(0.52f, -h * 0.05f, 0.01f),
        Triple(0.49f, h * 0.28f, 0.02f),
        Triple(0.36f, h * 0.52f, 0f),
        Triple(0.001f, h * 0.60f, 0f),
      ),
      sectors = 20,
      xScale = w,
      zScale = d,
    )
}
