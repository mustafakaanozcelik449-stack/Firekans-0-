package com.example.gles.core

import android.opengl.Matrix
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(var x: Float = 0f, var y: Float = 0f, var z: Float = 0f) {
  fun set(nx: Float, ny: Float, nz: Float): Vec3 {
    x = nx
    y = ny
    z = nz
    return this
  }

  fun set(other: Vec3): Vec3 {
    x = other.x
    y = other.y
    z = other.z
    return this
  }

  fun copyVal(): Vec3 = Vec3(x, y, z)

  fun length(): Float = sqrt(x * x + y * y + z * z)

  fun normalize(): Vec3 {
    val len = length()
    if (len > 1e-6f) {
      val inv = 1f / len
      x *= inv
      y *= inv
      z *= inv
    }
    return this
  }

  fun distSq(ox: Float, oy: Float, oz: Float): Float {
    val dx = x - ox
    val dy = y - oy
    val dz = z - oz
    return dx * dx + dy * dy + dz * dz
  }

  fun distXZ(ox: Float, oz: Float): Float = hypot(x - ox, z - oz)
}

data class Color3(val r: Float, val g: Float, val b: Float) {
  companion object {
    fun fromHex(hex: Int): Color3 {
      val r = ((hex ushr 16) and 0xFF) / 255f
      val g = ((hex ushr 8) and 0xFF) / 255f
      val b = (hex and 0xFF) / 255f
      return Color3(r, g, b)
    }

    val WHITE = Color3(1f, 1f, 1f)
    val BLACK = Color3(0f, 0f, 0f)
  }
}

object GlMath {
  const val RAD_TO_DEG = (180.0 / PI).toFloat()
  const val DEG_TO_RAD = (PI / 180.0).toFloat()
  const val TWO_PI = (PI * 2.0).toFloat()
  const val HALF_PI = (PI * 0.5).toFloat()

  fun clamp(v: Float, min: Float, max: Float): Float =
    if (v < min) min else if (v > max) max else v

  fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

  fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = clamp((x - edge0) / (edge1 - edge0), 0f, 1f)
    return t * t * (3f - 2f * t)
  }

  fun wrapAngle(rad: Float): Float {
    var a = rad % TWO_PI
    if (a > PI.toFloat()) a -= TWO_PI
    if (a < -PI.toFloat()) a += TWO_PI
    return a
  }

  fun lerpAngle(a: Float, b: Float, t: Float): Float {
    val diff = wrapAngle(b - a)
    return a + diff * t
  }

  fun atan2Yaw(dx: Float, dz: Float): Float = atan2(dx, dz)

  fun setIdentity(m: FloatArray) {
    Matrix.setIdentityM(m, 0)
  }

  fun setLookAt(
    out: FloatArray,
    eyeX: Float,
    eyeY: Float,
    eyeZ: Float,
    centerX: Float,
    centerY: Float,
    centerZ: Float,
    upX: Float = 0f,
    upY: Float = 1f,
    upZ: Float = 0f,
  ) {
    Matrix.setLookAtM(out, 0, eyeX, eyeY, eyeZ, centerX, centerY, centerZ, upX, upY, upZ)
  }

  fun setPerspective(
    out: FloatArray,
    fovYDeg: Float,
    aspect: Float,
    near: Float,
    far: Float,
  ) {
    Matrix.perspectiveM(out, 0, fovYDeg, aspect, near, far)
  }
}

/**
 * Fixed-capacity zero-GC matrix stack for hierarchical 3D scene rendering (doors, limbs, rigs).
 */
class MatrixStack(maxDepth: Int = 32) {
  private val stack = Array(maxDepth) { FloatArray(16) }
  private val tmp = FloatArray(16)
  private var topIndex = 0

  init {
    Matrix.setIdentityM(stack[0], 0)
  }

  val current: FloatArray
    get() = stack[topIndex]

  fun reset() {
    topIndex = 0
    Matrix.setIdentityM(stack[0], 0)
  }

  fun push() {
    if (topIndex + 1 >= stack.size) return
    System.arraycopy(stack[topIndex], 0, stack[topIndex + 1], 0, 16)
    topIndex++
  }

  fun pop() {
    if (topIndex > 0) {
      topIndex--
    }
  }

  fun translate(x: Float, y: Float, z: Float) {
    Matrix.translateM(stack[topIndex], 0, x, y, z)
  }

  fun rotateY(rad: Float) {
    if (rad == 0f) return
    Matrix.rotateM(stack[topIndex], 0, rad * GlMath.RAD_TO_DEG, 0f, 1f, 0f)
  }

  fun rotateX(rad: Float) {
    if (rad == 0f) return
    Matrix.rotateM(stack[topIndex], 0, rad * GlMath.RAD_TO_DEG, 1f, 0f, 0f)
  }

  fun rotateZ(rad: Float) {
    if (rad == 0f) return
    Matrix.rotateM(stack[topIndex], 0, rad * GlMath.RAD_TO_DEG, 0f, 0f, 1f)
  }

  fun scale(sx: Float, sy: Float, sz: Float) {
    Matrix.scaleM(stack[topIndex], 0, sx, sy, sz)
  }

  fun mul(mat: FloatArray) {
    Matrix.multiplyMM(tmp, 0, stack[topIndex], 0, mat, 0)
    System.arraycopy(tmp, 0, stack[topIndex], 0, 16)
  }

  fun mul(mat: FloatArray, offset: Int) {
    Matrix.multiplyMM(tmp, 0, stack[topIndex], 0, mat, offset)
    System.arraycopy(tmp, 0, stack[topIndex], 0, 16)
  }
}

/**
 * Deterministic 32-bit PRNG matching Mulberry32 from map.js so seeds produce identical layouts.
 */
class Mulberry32(seed: Int) {
  private var state: Long = seed.toLong() and 0xFFFFFFFFL

  fun nextFloat(): Float {
    state = (state + 0x6D2B79F5L) and 0xFFFFFFFFL
    var t = state
    t = ((t xor (t ushr 15)) * (t or 1L)) and 0xFFFFFFFFL
    t = (t xor ((t + (((t xor (t ushr 7)) * (t or 61L)) and 0xFFFFFFFFL)) and 0xFFFFFFFFL)) and 0xFFFFFFFFL
    val out = (t xor (t ushr 14)) and 0xFFFFFFFFL
    return out.toFloat() / 4294967296f
  }

  fun nextInt(bound: Int): Int = (nextFloat() * bound).toInt().coerceIn(0, bound - 1)

  fun <T> shuffle(items: List<T>): List<T> {
    val list = items.toMutableList()
    for (i in list.size - 1 downTo 1) {
      val j = nextInt(i + 1)
      val tmp = list[i]
      list[i] = list[j]
      list[j] = tmp
    }
    return list
  }
}
