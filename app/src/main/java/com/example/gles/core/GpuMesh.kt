package com.example.gles.core

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Indexed OpenGL ES 3.0 mesh stored in a VAO with interleaved vertex format:
 * [posX, posY, posZ, normX, normY, normZ, u, v] = 8 floats (32 bytes) per vertex.
 */
class GpuMesh(
  vertices: FloatArray,
  indices: IntArray,
  val drawMode: Int = GLES30.GL_TRIANGLES,
) {
  private val vaoId: Int
  private val vboId: Int
  private val eboId: Int
  val indexCount: Int = indices.size
  private var disposed = false

  init {
    val vaos = IntArray(1)
    val buffers = IntArray(2)
    GLES30.glGenVertexArrays(1, vaos, 0)
    GLES30.glGenBuffers(2, buffers, 0)
    vaoId = vaos[0]
    vboId = buffers[0]
    eboId = buffers[1]

    val vBuf =
      ByteBuffer.allocateDirect(vertices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
    vBuf.put(vertices).position(0)

    val iBuf =
      ByteBuffer.allocateDirect(indices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asIntBuffer()
    iBuf.put(indices).position(0)

    GLES30.glBindVertexArray(vaoId)

    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
    GLES30.glBufferData(
      GLES30.GL_ARRAY_BUFFER,
      vertices.size * 4,
      vBuf,
      GLES30.GL_STATIC_DRAW,
    )

    GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, eboId)
    GLES30.glBufferData(
      GLES30.GL_ELEMENT_ARRAY_BUFFER,
      indices.size * 4,
      iBuf,
      GLES30.GL_STATIC_DRAW,
    )

    val stride = 8 * 4
    // location 0: vec3 position
    GLES30.glEnableVertexAttribArray(0)
    GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
    // location 1: vec3 normal
    GLES30.glEnableVertexAttribArray(1)
    GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
    // location 2: vec2 uv
    GLES30.glEnableVertexAttribArray(2)
    GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)

    GLES30.glBindVertexArray(0)
  }

  fun draw() {
    if (disposed || indexCount <= 0) return
    GLES30.glBindVertexArray(vaoId)
    GLES30.glDrawElements(drawMode, indexCount, GLES30.GL_UNSIGNED_INT, 0)
  }

  fun dispose() {
    if (disposed) return
    disposed = true
    GLES30.glDeleteBuffers(2, intArrayOf(vboId, eboId), 0)
    GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
  }
}

object MeshBuilders {
  private class Builder {
    val verts = ArrayList<Float>(512)
    val idx = ArrayList<Int>(256)

    fun addVertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float): Int {
      val id = verts.size / 8
      verts.add(x); verts.add(y); verts.add(z)
      verts.add(nx); verts.add(ny); verts.add(nz)
      verts.add(u); verts.add(v)
      return id
    }

    fun addQuad(a: Int, b: Int, c: Int, d: Int) {
      idx.add(a); idx.add(b); idx.add(c)
      idx.add(a); idx.add(c); idx.add(d)
    }

    fun build(drawMode: Int = GLES30.GL_TRIANGLES): GpuMesh =
      GpuMesh(verts.toFloatArray(), idx.toIntArray(), drawMode)
  }

  fun createBox(w: Float, h: Float, d: Float, uScale: Float = 1f, vScale: Float = 1f): GpuMesh {
    val b = Builder()
    val hx = w * 0.5f
    val hy = h * 0.5f
    val hz = d * 0.5f

    fun face(
      x0: Float, y0: Float, z0: Float,
      x1: Float, y1: Float, z1: Float,
      x2: Float, y2: Float, z2: Float,
      x3: Float, y3: Float, z3: Float,
      nx: Float, ny: Float, nz: Float,
    ) {
      val v0 = b.addVertex(x0, y0, z0, nx, ny, nz, 0f, vScale)
      val v1 = b.addVertex(x1, y1, z1, nx, ny, nz, uScale, vScale)
      val v2 = b.addVertex(x2, y2, z2, nx, ny, nz, uScale, 0f)
      val v3 = b.addVertex(x3, y3, z3, nx, ny, nz, 0f, 0f)
      b.addQuad(v0, v1, v2, v3)
    }

    // Front (+Z)
    face(-hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz, 0f, 0f, 1f)
    // Back (-Z)
    face(hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz, 0f, 0f, -1f)
    // Right (+X)
    face(hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz, 1f, 0f, 0f)
    // Left (-X)
    face(-hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz, -1f, 0f, 0f)
    // Top (+Y)
    face(-hx, hy, hz, hx, hy, hz, hx, hy, -hz, -hx, hy, -hz, 0f, 1f, 0f)
    // Bottom (-Y)
    face(-hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz, 0f, -1f, 0f)

    return b.build()
  }

  /**
   * Plane facing +Z centered at origin (rotate X by -PI/2 for floor facing +Y).
   */
  fun createPlane(w: Float, h: Float, uScale: Float = 1f, vScale: Float = 1f): GpuMesh {
    val b = Builder()
    val hx = w * 0.5f
    val hy = h * 0.5f
    val v0 = b.addVertex(-hx, -hy, 0f, 0f, 0f, 1f, 0f, vScale)
    val v1 = b.addVertex(hx, -hy, 0f, 0f, 0f, 1f, uScale, vScale)
    val v2 = b.addVertex(hx, hy, 0f, 0f, 0f, 1f, uScale, 0f)
    val v3 = b.addVertex(-hx, hy, 0f, 0f, 0f, 1f, 0f, 0f)
    b.addQuad(v0, v1, v2, v3)
    return b.build()
  }

  /**
   * Disc facing +Z centered at origin.
   */
  fun createCircle(radius: Float, segments: Int = 18): GpuMesh {
    val b = Builder()
    val center = b.addVertex(0f, 0f, 0f, 0f, 0f, 1f, 0.5f, 0.5f)
    val ring = IntArray(segments + 1)
    for (i in 0..segments) {
      val a = (i.toFloat() / segments) * (PI * 2.0).toFloat()
      val cx = cos(a)
      val sy = sin(a)
      ring[i] = b.addVertex(cx * radius, sy * radius, 0f, 0f, 0f, 1f, 0.5f + cx * 0.5f, 0.5f - sy * 0.5f)
    }
    for (i in 0 until segments) {
      b.idx.add(center); b.idx.add(ring[i]); b.idx.add(ring[i + 1])
    }
    return b.build()
  }

  fun createCylinder(
    radiusTop: Float,
    radiusBottom: Float,
    height: Float,
    segments: Int = 16,
    openEnded: Boolean = false,
  ): GpuMesh {
    val b = Builder()
    val halfH = height * 0.5f
    val slope = (radiusBottom - radiusTop) / height.coerceAtLeast(0.001f)

    val topRing = IntArray(segments + 1)
    val botRing = IntArray(segments + 1)
    for (i in 0..segments) {
      val u = i.toFloat() / segments
      val theta = u * (PI * 2.0).toFloat()
      val sx = sin(theta)
      val cz = cos(theta)
      var nx = sx
      var ny = slope
      var nz = cz
      val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
      nx /= len; ny /= len; nz /= len
      topRing[i] = b.addVertex(sx * radiusTop, halfH, cz * radiusTop, nx, ny, nz, u, 0f)
      botRing[i] = b.addVertex(sx * radiusBottom, -halfH, cz * radiusBottom, nx, ny, nz, u, 1f)
    }

    for (i in 0 until segments) {
      b.idx.add(botRing[i]); b.idx.add(botRing[i + 1]); b.idx.add(topRing[i + 1])
      b.idx.add(botRing[i]); b.idx.add(topRing[i + 1]); b.idx.add(topRing[i])
    }

    if (!openEnded) {
      if (radiusTop > 0.0001f) {
        val tc = b.addVertex(0f, halfH, 0f, 0f, 1f, 0f, 0.5f, 0.5f)
        val capTop = IntArray(segments + 1)
        for (i in 0..segments) {
          val theta = (i.toFloat() / segments) * (PI * 2.0).toFloat()
          val sx = sin(theta)
          val cz = cos(theta)
          capTop[i] = b.addVertex(sx * radiusTop, halfH, cz * radiusTop, 0f, 1f, 0f, 0.5f + sx * 0.5f, 0.5f + cz * 0.5f)
        }
        for (i in 0 until segments) {
          b.idx.add(tc); b.idx.add(capTop[i]); b.idx.add(capTop[i + 1])
        }
      }
      if (radiusBottom > 0.0001f) {
        val bc = b.addVertex(0f, -halfH, 0f, 0f, -1f, 0f, 0.5f, 0.5f)
        val capBot = IntArray(segments + 1)
        for (i in 0..segments) {
          val theta = (i.toFloat() / segments) * (PI * 2.0).toFloat()
          val sx = sin(theta)
          val cz = cos(theta)
          capBot[i] = b.addVertex(sx * radiusBottom, -halfH, cz * radiusBottom, 0f, -1f, 0f, 0.5f + sx * 0.5f, 0.5f + cz * 0.5f)
        }
        for (i in 0 until segments) {
          b.idx.add(bc); b.idx.add(capBot[i + 1]); b.idx.add(capBot[i])
        }
      }
    }
    return b.build()
  }

  fun createSphere(radius: Float, rings: Int = 12, sectors: Int = 16): GpuMesh {
    val b = Builder()
    val grid = Array(rings + 1) { IntArray(sectors + 1) }
    for (r in 0..rings) {
      val v = r.toFloat() / rings
      val phi = v * PI.toFloat()
      val sp = sin(phi)
      val cp = cos(phi)
      for (s in 0..sectors) {
        val u = s.toFloat() / sectors
        val theta = u * (PI * 2.0).toFloat()
        val nx = sp * cos(theta)
        val ny = cp
        val nz = sp * sin(theta)
        grid[r][s] = b.addVertex(nx * radius, ny * radius, nz * radius, nx, ny, nz, u, v)
      }
    }
    for (r in 0 until rings) {
      for (s in 0 until sectors) {
        val a = grid[r][s]
        val c = grid[r + 1][s]
        val d = grid[r + 1][s + 1]
        val e = grid[r][s + 1]
        b.idx.add(a); b.idx.add(c); b.idx.add(e)
        b.idx.add(e); b.idx.add(c); b.idx.add(d)
      }
    }
    return b.build()
  }

  fun createCapsule(radius: Float, cylinderLen: Float, halfRings: Int = 6, sectors: Int = 14): GpuMesh {
    val b = Builder()
    val halfCyl = cylinderLen * 0.5f
    val totalRings = halfRings * 2 + 1
    val grid = Array(totalRings + 1) { IntArray(sectors + 1) }

    for (r in 0..totalRings) {
      val isTop = r <= halfRings
      val t = if (isTop) {
        (r.toFloat() / halfRings) * (PI * 0.5).toFloat()
      } else {
        (PI * 0.5).toFloat() + ((r - halfRings - 1).toFloat() / halfRings) * (PI * 0.5).toFloat()
      }
      val sp = sin(t)
      val cp = cos(t)
      val yOffset = if (isTop) halfCyl else -halfCyl
      val v = r.toFloat() / totalRings
      for (s in 0..sectors) {
        val u = s.toFloat() / sectors
        val theta = u * (PI * 2.0).toFloat()
        val nx = sp * cos(theta)
        val ny = cp
        val nz = sp * sin(theta)
        grid[r][s] = b.addVertex(nx * radius, ny * radius + yOffset, nz * radius, nx, ny, nz, u, v)
      }
    }
    for (r in 0 until totalRings) {
      for (s in 0 until sectors) {
        val a = grid[r][s]
        val c = grid[r + 1][s]
        val d = grid[r + 1][s + 1]
        val e = grid[r][s + 1]
        b.idx.add(a); b.idx.add(c); b.idx.add(e)
        b.idx.add(e); b.idx.add(c); b.idx.add(d)
      }
    }
    return b.build()
  }

  fun createTorus(radius: Float, tube: Float, radialSegs: Int = 10, tubularSegs: Int = 18): GpuMesh {
    val b = Builder()
    val grid = Array(radialSegs + 1) { IntArray(tubularSegs + 1) }
    for (j in 0..radialSegs) {
      val v = (j.toFloat() / radialSegs) * (PI * 2.0).toFloat()
      val cv = cos(v)
      val sv = sin(v)
      for (i in 0..tubularSegs) {
        val u = (i.toFloat() / tubularSegs) * (PI * 2.0).toFloat()
        val cu = cos(u)
        val su = sin(u)
        val x = (radius + tube * cv) * cu
        val y = (radius + tube * cv) * su
        val z = tube * sv
        val nx = cv * cu
        val ny = cv * su
        val nz = sv
        grid[j][i] = b.addVertex(x, y, z, nx, ny, nz, i.toFloat() / tubularSegs, j.toFloat() / radialSegs)
      }
    }
    for (j in 0 until radialSegs) {
      for (i in 0 until tubularSegs) {
        val a = grid[j][i]
        val c = grid[j + 1][i]
        val d = grid[j + 1][i + 1]
        val e = grid[j][i + 1]
        b.idx.add(a); b.idx.add(c); b.idx.add(e)
        b.idx.add(e); b.idx.add(c); b.idx.add(d)
      }
    }
    return b.build()
  }

  fun createCone(radius: Float, height: Float, segments: Int = 8): GpuMesh =
    createCylinder(0.0001f, radius, height, segments, openEnded = false)

  fun createRing(innerRadius: Float, outerRadius: Float, segments: Int = 24): GpuMesh {
    val b = Builder()
    val inner = IntArray(segments + 1)
    val outer = IntArray(segments + 1)
    for (i in 0..segments) {
      val a = (i.toFloat() / segments) * (PI * 2.0).toFloat()
      val cx = cos(a)
      val sy = sin(a)
      inner[i] = b.addVertex(cx * innerRadius, sy * innerRadius, 0f, 0f, 0f, 1f, 0.5f + cx * 0.3f, 0.5f - sy * 0.3f)
      outer[i] = b.addVertex(cx * outerRadius, sy * outerRadius, 0f, 0f, 0f, 1f, 0.5f + cx * 0.5f, 0.5f - sy * 0.5f)
    }
    for (i in 0 until segments) {
      b.addQuad(inner[i], outer[i], outer[i + 1], inner[i + 1])
    }
    return b.build()
  }

  fun createScreenQuad(): GpuMesh {
    val b = Builder()
    val v0 = b.addVertex(-1f, -1f, 0f, 0f, 0f, 1f, 0f, 0f)
    val v1 = b.addVertex(1f, -1f, 0f, 0f, 0f, 1f, 1f, 0f)
    val v2 = b.addVertex(1f, 1f, 0f, 0f, 0f, 1f, 1f, 1f)
    val v3 = b.addVertex(-1f, 1f, 0f, 0f, 0f, 1f, 0f, 1f)
    b.addQuad(v0, v1, v2, v3)
    return b.build()
  }
}

class MeshRegistry {
  private val meshes = ArrayList<GpuMesh>(64)

  fun track(mesh: GpuMesh): GpuMesh {
    meshes.add(mesh)
    return mesh
  }

  fun disposeAll() {
    for (m in meshes) m.dispose()
    meshes.clear()
  }
}

/**
 * Merges hundreds of static world boxes/cylinders into single VAO/VBO/EBO meshes,
 * eliminating redundant glDrawElements + uniform state switches for massive FPS gains.
 */
class StaticMeshBatchBuilder(initialCapacityVerts: Int = 4096) {
  private val verts = ArrayList<Float>(initialCapacityVerts * 8)
  private val idx = ArrayList<Int>(initialCapacityVerts * 2)
  private val tmpMat = FloatArray(16)
  private val tmpRot = FloatArray(16)

  private fun addTransformedVert(
    mat: FloatArray,
    lx: Float, ly: Float, lz: Float,
    lnx: Float, lny: Float, lnz: Float,
    u: Float, v: Float,
  ): Int {
    val id = verts.size / 8
    val wx = mat[0] * lx + mat[4] * ly + mat[8] * lz + mat[12]
    val wy = mat[1] * lx + mat[5] * ly + mat[9] * lz + mat[13]
    val wz = mat[2] * lx + mat[6] * ly + mat[10] * lz + mat[14]

    var nx = mat[0] * lnx + mat[4] * lny + mat[8] * lnz
    var ny = mat[1] * lnx + mat[5] * lny + mat[9] * lnz
    var nz = mat[2] * lnx + mat[6] * lny + mat[10] * lnz
    val nLen = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
    nx /= nLen; ny /= nLen; nz /= nLen

    verts.add(wx); verts.add(wy); verts.add(wz)
    verts.add(nx); verts.add(ny); verts.add(nz)
    verts.add(u); verts.add(v)
    return id
  }

  fun addTransformedBox(
    m: FloatArray,
    w: Float, h: Float, d: Float,
    uScale: Float = 1f, vScale: Float = 1f,
    drawPosZ: Boolean = true,
    drawNegZ: Boolean = true,
    drawPosX: Boolean = true,
    drawNegX: Boolean = true,
    drawTop: Boolean = true,
    drawBottom: Boolean = true,
  ) {
    val hx = w * 0.5f
    val hy = h * 0.5f
    val hz = d * 0.5f

    fun face(
      x0: Float, y0: Float, z0: Float,
      x1: Float, y1: Float, z1: Float,
      x2: Float, y2: Float, z2: Float,
      x3: Float, y3: Float, z3: Float,
      nx: Float, ny: Float, nz: Float,
    ) {
      val v0 = addTransformedVert(m, x0, y0, z0, nx, ny, nz, 0f, vScale)
      val v1 = addTransformedVert(m, x1, y1, z1, nx, ny, nz, uScale, vScale)
      val v2 = addTransformedVert(m, x2, y2, z2, nx, ny, nz, uScale, 0f)
      val v3 = addTransformedVert(m, x3, y3, z3, nx, ny, nz, 0f, 0f)
      idx.add(v0); idx.add(v1); idx.add(v2)
      idx.add(v0); idx.add(v2); idx.add(v3)
    }

    if (drawPosZ) face(-hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz, 0f, 0f, 1f)
    if (drawNegZ) face(hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz, 0f, 0f, -1f)
    if (drawPosX) face(hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz, 1f, 0f, 0f)
    if (drawNegX) face(-hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz, -1f, 0f, 0f)
    if (drawTop) face(-hx, hy, hz, hx, hy, hz, hx, hy, -hz, -hx, hy, -hz, 0f, 1f, 0f)
    if (drawBottom) face(-hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz, 0f, -1f, 0f)
  }

  fun addBox(
    cx: Float, cy: Float, cz: Float,
    w: Float, h: Float, d: Float,
    rotX: Float = 0f, rotY: Float = 0f, rotZ: Float = 0f,
    uScale: Float = 1f, vScale: Float = 1f,
    drawPosZ: Boolean = true,
    drawNegZ: Boolean = true,
    drawPosX: Boolean = true,
    drawNegX: Boolean = true,
    drawTop: Boolean = true,
    drawBottom: Boolean = true,
  ) {
    android.opengl.Matrix.setIdentityM(tmpMat, 0)
    android.opengl.Matrix.translateM(tmpMat, 0, cx, cy, cz)
    if (rotY != 0f) android.opengl.Matrix.rotateM(tmpMat, 0, rotY * 57.29578f, 0f, 1f, 0f)
    if (rotX != 0f) android.opengl.Matrix.rotateM(tmpMat, 0, rotX * 57.29578f, 1f, 0f, 0f)
    if (rotZ != 0f) android.opengl.Matrix.rotateM(tmpMat, 0, rotZ * 57.29578f, 0f, 0f, 1f)
    addTransformedBox(tmpMat, w, h, d, uScale, vScale, drawPosZ, drawNegZ, drawPosX, drawNegX, drawTop, drawBottom)
  }

  fun addCylinder(
    cx: Float, cy: Float, cz: Float,
    radiusTop: Float, radiusBottom: Float, height: Float,
    segments: Int = 10,
    rotX: Float = 0f, rotY: Float = 0f, rotZ: Float = 0f,
    openEnded: Boolean = false,
  ) {
    android.opengl.Matrix.setIdentityM(tmpMat, 0)
    android.opengl.Matrix.translateM(tmpMat, 0, cx, cy, cz)
    if (rotY != 0f) android.opengl.Matrix.rotateM(tmpMat, 0, rotY * 57.29578f, 0f, 1f, 0f)
    if (rotX != 0f) android.opengl.Matrix.rotateM(tmpMat, 0, rotX * 57.29578f, 1f, 0f, 0f)
    if (rotZ != 0f) android.opengl.Matrix.rotateM(tmpMat, 0, rotZ * 57.29578f, 0f, 0f, 1f)

    val halfH = height * 0.5f
    val slope = (radiusBottom - radiusTop) / height.coerceAtLeast(0.001f)
    val topRing = IntArray(segments + 1)
    val botRing = IntArray(segments + 1)
    for (i in 0..segments) {
      val u = i.toFloat() / segments
      val theta = u * (PI * 2.0).toFloat()
      val sx = sin(theta)
      val czp = cos(theta)
      var nx = sx
      var ny = slope
      var nz = czp
      val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
      nx /= len; ny /= len; nz /= len
      topRing[i] = addTransformedVert(tmpMat, sx * radiusTop, halfH, czp * radiusTop, nx, ny, nz, u, 0f)
      botRing[i] = addTransformedVert(tmpMat, sx * radiusBottom, -halfH, czp * radiusBottom, nx, ny, nz, u, 1f)
    }
    for (i in 0 until segments) {
      idx.add(botRing[i]); idx.add(botRing[i + 1]); idx.add(topRing[i + 1])
      idx.add(botRing[i]); idx.add(topRing[i + 1]); idx.add(topRing[i])
    }
    if (!openEnded) {
      if (radiusTop > 0.0001f) {
        val tc = addTransformedVert(tmpMat, 0f, halfH, 0f, 0f, 1f, 0f, 0.5f, 0.5f)
        val capTop = IntArray(segments + 1)
        for (i in 0..segments) {
          val theta = (i.toFloat() / segments) * (PI * 2.0).toFloat()
          val sx = sin(theta)
          val czp = cos(theta)
          capTop[i] = addTransformedVert(tmpMat, sx * radiusTop, halfH, czp * radiusTop, 0f, 1f, 0f, 0.5f + sx * 0.5f, 0.5f + czp * 0.5f)
        }
        for (i in 0 until segments) {
          idx.add(tc); idx.add(capTop[i]); idx.add(capTop[i + 1])
        }
      }
      if (radiusBottom > 0.0001f) {
        val bc = addTransformedVert(tmpMat, 0f, -halfH, 0f, 0f, -1f, 0f, 0.5f, 0.5f)
        val capBot = IntArray(segments + 1)
        for (i in 0..segments) {
          val theta = (i.toFloat() / segments) * (PI * 2.0).toFloat()
          val sx = sin(theta)
          val czp = cos(theta)
          capBot[i] = addTransformedVert(tmpMat, sx * radiusBottom, -halfH, czp * radiusBottom, 0f, -1f, 0f, 0.5f + sx * 0.5f, 0.5f + czp * 0.5f)
        }
        for (i in 0 until segments) {
          idx.add(bc); idx.add(capBot[i + 1]); idx.add(capBot[i])
        }
      }
    }
  }

  fun build(): GpuMesh {
    if (idx.isEmpty()) {
      return GpuMesh(floatArrayOf(0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f), intArrayOf())
    }
    return GpuMesh(verts.toFloatArray(), idx.toIntArray(), GLES30.GL_TRIANGLES)
  }
}

