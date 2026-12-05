package com.example.gles.core

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.Matrix
import android.util.Log
import com.example.gles.world.StationWorldRenderer
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "GlbModelLoader"

/**
 * Interleaved vertex buffer (16 floats / 64 bytes per vertex) for OpenGL ES 3.0 GPU skinning:
 * [pos(3), norm(3), uv(2), joints(4), weights(4)] at locations 0..4.
 */
class SkinnedGpuMesh(
  vertices: FloatArray,
  indices: IntArray,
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

    val vBuf = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    vBuf.put(vertices).position(0)

    val iBuf = ByteBuffer.allocateDirect(indices.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
    iBuf.put(indices).position(0)

    GLES30.glBindVertexArray(vaoId)
    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
    GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

    GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, eboId)
    GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

    val stride = 16 * 4
    GLES30.glEnableVertexAttribArray(0)
    GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
    GLES30.glEnableVertexAttribArray(1)
    GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
    GLES30.glEnableVertexAttribArray(2)
    GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)
    GLES30.glEnableVertexAttribArray(3)
    GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, stride, 8 * 4)
    GLES30.glEnableVertexAttribArray(4)
    GLES30.glVertexAttribPointer(4, 4, GLES30.GL_FLOAT, false, stride, 12 * 4)

    GLES30.glBindVertexArray(0)
  }

  fun draw() {
    if (disposed || indexCount <= 0) return
    GLES30.glBindVertexArray(vaoId)
    GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
  }

  fun dispose() {
    if (disposed) return
    disposed = true
    GLES30.glDeleteBuffers(2, intArrayOf(vboId, eboId), 0)
    GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
  }
}

data class GlbMaterial(
  val name: String,
  val baseR: Float,
  val baseG: Float,
  val baseB: Float,
  val baseA: Float,
  val metallic: Float,
  val roughness: Float,
  val emissiveR: Float,
  val emissiveG: Float,
  val emissiveB: Float,
  val diffuse: GlTexture?,
  val normal: GlTexture?,
  val doubleSided: Boolean = false,
)

data class GlbMatOverride(
  val r: Float,
  val g: Float,
  val b: Float,
  val alpha: Float = 1f,
  val emissiveHex: Int = 0x000000,
  val emissiveIntensity: Float = 0f,
  val metallic: Float = 0.25f,
  val roughness: Float = 0.7f,
  val unlit: Boolean = false,
  val horrorSkin: Float = 0f,
  val diffuseOverride: GlTexture? = null,
  val normalOverride: GlTexture? = null,
)

data class GlbPrimitive(
  val mesh: SkinnedGpuMesh,
  val materialIndex: Int,
  val hasSkinningAttrs: Boolean,
)

class GlbNode(
  val index: Int,
  val name: String,
  var parentIndex: Int,
  val baseT: FloatArray,
  val baseR: FloatArray,
  val baseS: FloatArray,
  val meshIndex: Int,
  val skinIndex: Int,
)

class GlbSkin(
  val jointNodeIndices: IntArray,
  val inverseBindMatrices: FloatArray, // jointCount * 16
)

class GlbAnimSampler(
  val times: FloatArray,
  val values: FloatArray,
  val stride: Int,
  val interpolation: String, // "LINEAR" | "STEP" | "CUBICSPLINE"
)

class GlbAnimChannel(
  val targetNode: Int,
  val path: String, // "translation" | "rotation" | "scale"
  val sampler: GlbAnimSampler,
)

class GlbAnimClip(
  val name: String,
  val duration: Float,
  val channels: List<GlbAnimChannel>,
)

class GlbModelAsset(
  val nodes: List<GlbNode>,
  val topologicalOrder: IntArray,
  val primitivesByMesh: List<List<GlbPrimitive>>,
  val materials: List<GlbMaterial>,
  val skins: List<GlbSkin>,
  val animations: List<GlbAnimClip>,
  val meshNodeIndices: IntArray,
) {
  private val animByLowerName = animations.associateBy { it.name.lowercase() }

  fun findClip(vararg candidates: String): GlbAnimClip? {
    for (c in candidates) {
      val exact = animByLowerName[c.lowercase()]
      if (exact != null) return exact
    }
    for (c in candidates) {
      val lc = c.lowercase()
      val partial = animations.firstOrNull { it.name.lowercase().contains(lc) }
      if (partial != null) return partial
    }
    return animations.firstOrNull()
  }

  fun dispose() {
    for (prims in primitivesByMesh) {
      for (p in prims) p.mesh.dispose()
    }
  }
}

class GlbModelCache {
  private val loaded = HashMap<String, GlbModelAsset?>()

  fun getOrLoad(
    assetPath: String,
    assets: AssetManager?,
    textures: TextureRegistry,
    lowMemoryMode: Boolean,
  ): GlbModelAsset? {
    if (loaded.containsKey(assetPath)) return loaded[assetPath]
    if (assets == null) return null
    val parsed = runCatching {
      GlbModelLoader.loadFromAssets(assets, assetPath, textures, lowMemoryMode)
    }.onFailure {
      Log.e(TAG, "Failed loading GLB $assetPath", it)
    }.getOrNull()
    loaded[assetPath] = parsed
    return parsed
  }

  fun disposeAll() {
    for (a in loaded.values) {
      a?.dispose()
    }
    loaded.clear()
  }
}

class GlbAnimator(private val asset: GlbModelAsset) {
  private val nCount = asset.nodes.size
  private val localT = FloatArray(nCount * 3)
  private val localR = FloatArray(nCount * 4)
  private val localS = FloatArray(nCount * 3)
  private val prevT = FloatArray(nCount * 3)
  private val prevR = FloatArray(nCount * 4)
  private val prevS = FloatArray(nCount * 3)
  private val localMat = FloatArray(16)
  private val worldMats = FloatArray(nCount * 16)
  private val invMeshMat = FloatArray(16)
  private val boneBuf = FloatArray(BunkerWorldShader.MAX_BONES * 16)
  private val tmpQ = FloatArray(4)

  private var hasCachedPose = false
  private var lastClip: GlbAnimClip? = null
  private var lastTime: Float = Float.NaN
  private var lastLoop: Boolean = true
  private var lastPrevClip: GlbAnimClip? = null
  private var lastPrevTime: Float = Float.NaN
  private var lastPrevLoop: Boolean = true
  private var lastBlendAlpha: Float = Float.NaN
  private var lastHadOverlay: Boolean = false

  private val baseTFlat = FloatArray(nCount * 3).also { arr ->
    for (i in 0 until nCount) {
      val b = asset.nodes[i].baseT
      arr[i * 3] = b[0]; arr[i * 3 + 1] = b[1]; arr[i * 3 + 2] = b[2]
    }
  }
  private val baseRFlat = FloatArray(nCount * 4).also { arr ->
    for (i in 0 until nCount) {
      val b = asset.nodes[i].baseR
      arr[i * 4] = b[0]; arr[i * 4 + 1] = b[1]; arr[i * 4 + 2] = b[2]; arr[i * 4 + 3] = b[3]
    }
  }
  private val baseSFlat = FloatArray(nCount * 3).also { arr ->
    for (i in 0 until nCount) {
      val b = asset.nodes[i].baseS
      arr[i * 3] = b[0]; arr[i * 3 + 1] = b[1]; arr[i * 3 + 2] = b[2]
    }
  }

  private fun sampleClipInto(
    clip: GlbAnimClip?,
    timeSec: Float,
    loop: Boolean,
    outT: FloatArray,
    outR: FloatArray,
    outS: FloatArray,
  ) {
    System.arraycopy(baseTFlat, 0, outT, 0, baseTFlat.size)
    System.arraycopy(baseRFlat, 0, outR, 0, baseRFlat.size)
    System.arraycopy(baseSFlat, 0, outS, 0, baseSFlat.size)
    if (clip != null && clip.duration > 1e-4f) {
      val t = if (loop) {
        val m = timeSec % clip.duration
        if (m < 0f) m + clip.duration else m
      } else {
        timeSec.coerceIn(0f, clip.duration)
      }
      for (ch in clip.channels) {
        val ni = ch.targetNode
        if (ni !in 0 until nCount) continue
        val smp = ch.sampler
        when (ch.path) {
          "translation" -> sampleVec3(smp, t, outT, ni * 3)
          "scale" -> sampleVec3(smp, t, outS, ni * 3)
          "rotation" -> sampleQuat(smp, t, outR, ni * 4)
        }
      }
    }
  }

  fun evaluate(
    clip: GlbAnimClip?,
    timeSec: Float,
    loop: Boolean = true,
    prevClip: GlbAnimClip? = null,
    prevTimeSec: Float = 0f,
    prevLoop: Boolean = true,
    blendAlpha: Float = 1f,
    jointOverlay: ((nodeName: String, rotQuat: FloatArray, rotOff: Int, transVec: FloatArray, transOff: Int) -> Unit)? = null,
  ) {
    val hasOverlay = jointOverlay != null
    if (hasCachedPose && !hasOverlay && !lastHadOverlay &&
      clip === lastClip && timeSec == lastTime && loop == lastLoop &&
      prevClip === lastPrevClip && prevTimeSec == lastPrevTime && prevLoop == lastPrevLoop &&
      blendAlpha == lastBlendAlpha
    ) {
      return
    }
    sampleClipInto(clip, timeSec, loop, localT, localR, localS)

    val w = blendAlpha.coerceIn(0f, 1f)
    if (prevClip != null && w < 0.999f) {
      sampleClipInto(prevClip, prevTimeSec, prevLoop, prevT, prevR, prevS)
      val oneMinusW = 1f - w
      for (i in 0 until nCount) {
        val ti = i * 3
        localT[ti] = prevT[ti] * oneMinusW + localT[ti] * w
        localT[ti + 1] = prevT[ti + 1] * oneMinusW + localT[ti + 1] * w
        localT[ti + 2] = prevT[ti + 2] * oneMinusW + localT[ti + 2] * w
        localS[ti] = prevS[ti] * oneMinusW + localS[ti] * w
        localS[ti + 1] = prevS[ti + 1] * oneMinusW + localS[ti + 1] * w
        localS[ti + 2] = prevS[ti + 2] * oneMinusW + localS[ti + 2] * w

        val ri = i * 4
        slerpInto(
          prevR[ri], prevR[ri + 1], prevR[ri + 2], prevR[ri + 3],
          localR[ri], localR[ri + 1], localR[ri + 2], localR[ri + 3],
          w,
          localR,
          ri,
        )
      }
    }

    if (jointOverlay != null) {
      for (i in 0 until nCount) {
        jointOverlay.invoke(asset.nodes[i].name, localR, i * 4, localT, i * 3)
      }
    }

    for (ni in asset.topologicalOrder) {
      composeTrs(
        tx = localT[ni * 3], ty = localT[ni * 3 + 1], tz = localT[ni * 3 + 2],
        qx = localR[ni * 4], qy = localR[ni * 4 + 1], qz = localR[ni * 4 + 2], qw = localR[ni * 4 + 3],
        sx = localS[ni * 3], sy = localS[ni * 3 + 1], sz = localS[ni * 3 + 2],
        out = localMat,
      )
      val parent = asset.nodes[ni].parentIndex
      if (parent >= 0) {
        Matrix.multiplyMM(worldMats, ni * 16, worldMats, parent * 16, localMat, 0)
      } else {
        System.arraycopy(localMat, 0, worldMats, ni * 16, 16)
      }
    }
    hasCachedPose = true
    lastClip = clip
    lastTime = timeSec
    lastLoop = loop
    lastPrevClip = prevClip
    lastPrevTime = prevTimeSec
    lastPrevLoop = prevLoop
    lastBlendAlpha = blendAlpha
    lastHadOverlay = hasOverlay
  }

  fun draw(
    renderer: StationWorldRenderer,
    clip: GlbAnimClip?,
    timeSec: Float,
    loop: Boolean = true,
    matResolver: ((GlbMaterial) -> GlbMatOverride?)? = null,
  ) {
    drawBlended(
      renderer = renderer,
      clip = clip,
      timeSec = timeSec,
      loop = loop,
      prevClip = null,
      prevTimeSec = 0f,
      prevLoop = true,
      blendAlpha = 1f,
      jointOverlay = null,
      matResolver = matResolver,
    )
  }

  fun drawBlended(
    renderer: StationWorldRenderer,
    clip: GlbAnimClip?,
    timeSec: Float,
    loop: Boolean = true,
    prevClip: GlbAnimClip? = null,
    prevTimeSec: Float = 0f,
    prevLoop: Boolean = true,
    blendAlpha: Float = 1f,
    jointOverlay: ((nodeName: String, rotQuat: FloatArray, rotOff: Int, transVec: FloatArray, transOff: Int) -> Unit)? = null,
    matResolver: ((GlbMaterial) -> GlbMatOverride?)? = null,
  ) {
    evaluate(clip, timeSec, loop, prevClip, prevTimeSec, prevLoop, blendAlpha, jointOverlay)
    val st = renderer.stack
    val wasCulled = renderer.cullFaceEnabled

    for (ni in asset.meshNodeIndices) {
      val node = asset.nodes[ni]
      val prims = asset.primitivesByMesh.getOrNull(node.meshIndex) ?: continue
      val skin = if (node.skinIndex >= 0) asset.skins.getOrNull(node.skinIndex) else null

      var boneCount = 0
      if (skin != null) {
        if (!Matrix.invertM(invMeshMat, 0, worldMats, ni * 16)) {
          Matrix.setIdentityM(invMeshMat, 0)
        }
        boneCount = skin.jointNodeIndices.size.coerceAtMost(BunkerWorldShader.MAX_BONES)
        for (ji in 0 until boneCount) {
          val jNode = skin.jointNodeIndices[ji]
          if (jNode in 0 until nCount) {
            Matrix.multiplyMM(localMat, 0, worldMats, jNode * 16, skin.inverseBindMatrices, ji * 16)
            Matrix.multiplyMM(boneBuf, ji * 16, invMeshMat, 0, localMat, 0)
          } else {
            Matrix.setIdentityM(boneBuf, ji * 16)
          }
        }
      }

      st.push()
      st.mul(worldMats, ni * 16)

      var skinBoundForNode = false
      for (pi in 0 until prims.size) {
        val p = prims[pi]
        val mat = asset.materials.getOrNull(p.materialIndex) ?: DEFAULT_MATERIAL
        renderer.setCullFace(!mat.doubleSided)

        val ov = matResolver?.invoke(mat)
        if (ov != null) {
          renderer.setMaterialLinear(
            diffuse = ov.diffuseOverride ?: mat.diffuse,
            normal = ov.normalOverride ?: mat.normal,
            r = ov.r,
            g = ov.g,
            b = ov.b,
            alpha = ov.alpha,
            emissiveHex = ov.emissiveHex,
            emissiveIntensity = ov.emissiveIntensity,
            metallic = ov.metallic,
            roughness = ov.roughness,
            unlit = ov.unlit,
            horrorSkin = ov.horrorSkin,
          )
        } else {
          renderer.setMaterialLinear(
            diffuse = mat.diffuse,
            normal = mat.normal,
            r = mat.baseR,
            g = mat.baseG,
            b = mat.baseB,
            alpha = mat.baseA,
            emissiveR = mat.emissiveR,
            emissiveG = mat.emissiveG,
            emissiveB = mat.emissiveB,
            emissiveIntensity = if (mat.emissiveR + mat.emissiveG + mat.emissiveB > 0.01f) 1.0f else 0f,
            metallic = mat.metallic,
            roughness = mat.roughness,
          )
        }

        val useSkin = skin != null && p.hasSkinningAttrs && boneCount > 0
        if (useSkin) {
          if (!skinBoundForNode) {
            renderer.beginSkinnedNode(boneBuf, boneCount)
            skinBoundForNode = true
          }
          renderer.drawSkinnedPrimitiveOnly(p.mesh)
        } else {
          if (skinBoundForNode) {
            renderer.endSkinnedNode()
            skinBoundForNode = false
          }
          renderer.drawSkinnedMeshStatic(p.mesh)
        }
      }

      if (skinBoundForNode) {
        renderer.endSkinnedNode()
      }
      st.pop()
    }
    renderer.setCullFace(wasCulled)
  }

  fun getNodePosition(nodeName: String, outPos: Vec3): Boolean {
    for (i in 0 until nCount) {
      if (asset.nodes[i].name == nodeName) {
        val off = i * 16
        outPos.set(worldMats[off + 12], worldMats[off + 13], worldMats[off + 14])
        return true
      }
    }
    return false
  }

  private fun findKeyPair(times: FloatArray, t: Float): Int {
    val n = times.size
    if (n <= 1 || t <= times[0]) return 0
    if (t >= times[n - 1]) return n - 1
    var lo = 0
    var hi = n - 1
    while (hi - lo > 1) {
      val mid = (lo + hi) ushr 1
      if (times[mid] <= t) lo = mid else hi = mid
    }
    return lo
  }

  private fun sampleVec3(smp: GlbAnimSampler, t: Float, out: FloatArray, outOff: Int) {
    val times = smp.times
    val vals = smp.values
    if (times.isEmpty()) return
    val k0 = findKeyPair(times, t)
    val cubic = smp.interpolation == "CUBICSPLINE"
    val step = if (cubic) 9 else 3
    val vOff0 = if (cubic) k0 * step + 3 else k0 * step
    if (k0 >= times.size - 1 || smp.interpolation == "STEP") {
      out[outOff] = vals[vOff0]
      out[outOff + 1] = vals[vOff0 + 1]
      out[outOff + 2] = vals[vOff0 + 2]
      return
    }
    val k1 = k0 + 1
    val dt = (times[k1] - times[k0]).coerceAtLeast(1e-6f)
    val u = ((t - times[k0]) / dt).coerceIn(0f, 1f)
    if (cubic) {
      val u2 = u * u
      val u3 = u2 * u
      val h00 = 2f * u3 - 3f * u2 + 1f
      val h10 = u3 - 2f * u2 + u
      val h01 = -2f * u3 + 3f * u2
      val h11 = u3 - u2
      val outTan0 = k0 * step + 6
      val inTan1 = k1 * step
      val vOff1 = k1 * step + 3
      for (c in 0..2) {
        out[outOff + c] = h00 * vals[vOff0 + c] + h10 * dt * vals[outTan0 + c] +
          h01 * vals[vOff1 + c] + h11 * dt * vals[inTan1 + c]
      }
    } else {
      val vOff1 = k1 * step
      out[outOff] = vals[vOff0] + (vals[vOff1] - vals[vOff0]) * u
      out[outOff + 1] = vals[vOff0 + 1] + (vals[vOff1 + 1] - vals[vOff0 + 1]) * u
      out[outOff + 2] = vals[vOff0 + 2] + (vals[vOff1 + 2] - vals[vOff0 + 2]) * u
    }
  }

  private fun sampleQuat(smp: GlbAnimSampler, t: Float, out: FloatArray, outOff: Int) {
    val times = smp.times
    val vals = smp.values
    if (times.isEmpty()) return
    val k0 = findKeyPair(times, t)
    val cubic = smp.interpolation == "CUBICSPLINE"
    val step = if (cubic) 12 else 4
    val vOff0 = if (cubic) k0 * step + 4 else k0 * step
    if (k0 >= times.size - 1 || smp.interpolation == "STEP") {
      out[outOff] = vals[vOff0]
      out[outOff + 1] = vals[vOff0 + 1]
      out[outOff + 2] = vals[vOff0 + 2]
      out[outOff + 3] = vals[vOff0 + 3]
      return
    }
    val k1 = k0 + 1
    val dt = (times[k1] - times[k0]).coerceAtLeast(1e-6f)
    val u = ((t - times[k0]) / dt).coerceIn(0f, 1f)
    if (cubic) {
      val u2 = u * u
      val u3 = u2 * u
      val h00 = 2f * u3 - 3f * u2 + 1f
      val h10 = u3 - 2f * u2 + u
      val h01 = -2f * u3 + 3f * u2
      val h11 = u3 - u2
      val outTan0 = k0 * step + 8
      val inTan1 = k1 * step
      val vOff1 = k1 * step + 4
      for (c in 0..3) {
        tmpQ[c] = h00 * vals[vOff0 + c] + h10 * dt * vals[outTan0 + c] +
          h01 * vals[vOff1 + c] + h11 * dt * vals[inTan1 + c]
      }
      val len = sqrt(tmpQ[0] * tmpQ[0] + tmpQ[1] * tmpQ[1] + tmpQ[2] * tmpQ[2] + tmpQ[3] * tmpQ[3]).coerceAtLeast(1e-6f)
      out[outOff] = tmpQ[0] / len
      out[outOff + 1] = tmpQ[1] / len
      out[outOff + 2] = tmpQ[2] / len
      out[outOff + 3] = tmpQ[3] / len
      return
    }
    val vOff1 = k1 * step
    slerpInto(
      vals[vOff0], vals[vOff0 + 1], vals[vOff0 + 2], vals[vOff0 + 3],
      vals[vOff1], vals[vOff1 + 1], vals[vOff1 + 2], vals[vOff1 + 3],
      u,
      out,
      outOff,
    )
  }

  private fun slerpInto(
    ax: Float, ay: Float, az: Float, aw: Float,
    bx0: Float, by0: Float, bz0: Float, bw0: Float,
    u: Float,
    out: FloatArray,
    outOff: Int,
  ) {
    var bx = bx0; var by = by0; var bz = bz0; var bw = bw0
    var dot = ax * bx + ay * by + az * bz + aw * bw
    if (dot < 0f) {
      dot = -dot; bx = -bx; by = -by; bz = -bz; bw = -bw
    }
    val s0: Float
    val s1: Float
    if (dot > 0.9995f) {
      s0 = 1f - u
      s1 = u
    } else {
      val theta0 = acos(dot.coerceIn(-1f, 1f))
      val sin0 = sin(theta0)
      val theta = theta0 * u
      val sinT = sin(theta)
      s0 = kotlin.math.cos(theta) - dot * sinT / sin0
      s1 = sinT / sin0
    }
    tmpQ[0] = s0 * ax + s1 * bx
    tmpQ[1] = s0 * ay + s1 * by
    tmpQ[2] = s0 * az + s1 * bz
    tmpQ[3] = s0 * aw + s1 * bw
    val len = sqrt(tmpQ[0] * tmpQ[0] + tmpQ[1] * tmpQ[1] + tmpQ[2] * tmpQ[2] + tmpQ[3] * tmpQ[3]).coerceAtLeast(1e-6f)
    out[outOff] = tmpQ[0] / len
    out[outOff + 1] = tmpQ[1] / len
    out[outOff + 2] = tmpQ[2] / len
    out[outOff + 3] = tmpQ[3] / len
  }

  private fun composeTrs(
    tx: Float, ty: Float, tz: Float,
    qx: Float, qy: Float, qz: Float, qw: Float,
    sx: Float, sy: Float, sz: Float,
    out: FloatArray,
  ) {
    val x2 = qx + qx; val y2 = qy + qy; val z2 = qz + qz
    val xx = qx * x2; val xy = qx * y2; val xz = qx * z2
    val yy = qy * y2; val yz = qy * z2; val zz = qz * z2
    val wx = qw * x2; val wy = qw * y2; val wz = qw * z2

    out[0] = (1f - (yy + zz)) * sx
    out[1] = (xy + wz) * sx
    out[2] = (xz - wy) * sx
    out[3] = 0f

    out[4] = (xy - wz) * sy
    out[5] = (1f - (xx + zz)) * sy
    out[6] = (yz + wx) * sy
    out[7] = 0f

    out[8] = (xz + wy) * sz
    out[9] = (yz - wx) * sz
    out[10] = (1f - (xx + yy)) * sz
    out[11] = 0f

    out[12] = tx
    out[13] = ty
    out[14] = tz
    out[15] = 1f
  }

  companion object {
    private val DEFAULT_MATERIAL = GlbMaterial("default", 0.7f, 0.7f, 0.7f, 1f, 0.1f, 0.7f, 0f, 0f, 0f, null, null, false)

    /** Multiplies target local quaternion `localR[off..off+3]` by an incremental Euler XYZ rotation (radians). */
    fun rotateJointEuler(rotQuat: FloatArray, off: Int, rx: Float, ry: Float, rz: Float) {
      val cx = kotlin.math.cos(rx * 0.5f); val sx = kotlin.math.sin(rx * 0.5f)
      val cy = kotlin.math.cos(ry * 0.5f); val sy = kotlin.math.sin(ry * 0.5f)
      val cz = kotlin.math.cos(rz * 0.5f); val sz = kotlin.math.sin(rz * 0.5f)
      val bx = sx * cy * cz + cx * sy * sz
      val by = cx * sy * cz - sx * cy * sz
      val bz = cx * cy * sz + sx * sy * cz
      val bw = cx * cy * cz - sx * sy * sz

      val ax = rotQuat[off]; val ay = rotQuat[off + 1]; val az = rotQuat[off + 2]; val aw = rotQuat[off + 3]
      val nx = aw * bx + ax * bw + ay * bz - az * by
      val ny = aw * by - ax * bz + ay * bw + az * bx
      val nz = aw * bz + ax * by - ay * bx + az * bw
      val nw = aw * bw - ax * bx - ay * by - az * bz
      val len = sqrt(nx * nx + ny * ny + nz * nz + nw * nw).coerceAtLeast(1e-6f)
      rotQuat[off] = nx / len
      rotQuat[off + 1] = ny / len
      rotQuat[off + 2] = nz / len
      rotQuat[off + 3] = nw / len
    }
  }
}

/**
 * Per-entity animation clock, velocity tracker, and smoothstep SLERP clip crossfader.
 * Eliminates time*speed phase jumps and one-frame pose snapping across all GLB entities.
 */
class EntityAnimState(
  initialPhase: Float = (kotlin.math.abs(System.nanoTime().toInt()) % 314) / 100f,
) {
  private var lastWallTime: Float = -1f
  private var currentClip: GlbAnimClip? = null
  private var currentTime: Float = initialPhase
  private var currentLoop: Boolean = true
  private var prevClip: GlbAnimClip? = null
  private var prevTime: Float = 0f
  private var prevLoop: Boolean = true
  private var blendElapsed: Float = 1f
  private var blendDuration: Float = 0.22f

  private var lastX: Float = Float.NaN
  private var lastZ: Float = Float.NaN
  private var lastYaw: Float = Float.NaN

  var smoothedSpeed: Float = 0f
    private set
  var turnRate: Float = 0f
    private set

  fun updateSpatial(x: Float, z: Float, yaw: Float, nowSec: Float): Float {
    val dt = if (lastWallTime < 0f) 0.016f else (nowSec - lastWallTime).coerceIn(0f, 0.1f)
    if (lastWallTime >= 0f && !lastX.isNaN() && dt > 1e-4f) {
      val dist = hypot(x - lastX, z - lastZ)
      val instSpeed = (dist / dt).coerceIn(0f, 12f)
      val alpha = (dt * 11f).coerceIn(0.05f, 1f)
      smoothedSpeed += (instSpeed - smoothedSpeed) * alpha
      val dYaw = GlMath.wrapAngle(yaw - lastYaw)
      val instTurn = (dYaw / dt).coerceIn(-6f, 6f)
      turnRate += (instTurn - turnRate) * alpha
    }
    lastX = x
    lastZ = z
    lastYaw = yaw
    lastWallTime = nowSec
    return dt
  }

  fun stepAndDraw(
    animator: GlbAnimator,
    renderer: StationWorldRenderer,
    clip: GlbAnimClip?,
    dt: Float,
    loop: Boolean = true,
    rate: Float = 1f,
    transitionSec: Float = 0.22f,
    jointOverlay: ((nodeName: String, rotQuat: FloatArray, rotOff: Int, transVec: FloatArray, transOff: Int) -> Unit)? = null,
    matResolver: ((GlbMaterial) -> GlbMatOverride?)? = null,
  ) {
    if (clip !== currentClip) {
      prevClip = currentClip
      prevTime = currentTime
      prevLoop = currentLoop
      currentClip = clip
      currentLoop = loop
      currentTime = if (!loop) {
        0f
      } else if (prevLoop && prevClip != null && prevClip!!.duration > 0.12f && clip != null && clip.duration > 0.12f) {
        val normPhase = ((prevTime % prevClip!!.duration) + prevClip!!.duration) % prevClip!!.duration / prevClip!!.duration
        normPhase * clip.duration
      } else {
        0f
      }
      blendElapsed = 0f
      blendDuration = transitionSec.coerceAtLeast(0.05f)
    } else if (loop != currentLoop) {
      currentLoop = loop
      if (!loop) currentTime = 0f
    }

    currentTime += dt * rate
    if (!currentLoop && currentClip != null && currentClip!!.duration > 1e-4f && currentTime > currentClip!!.duration) {
      currentTime = currentClip!!.duration
    }
    if (prevClip != null && prevLoop) {
      prevTime += dt * rate
    }
    blendElapsed += dt

    val blendAlpha = if (prevClip == null || blendElapsed >= blendDuration) {
      prevClip = null
      1f
    } else {
      val u = (blendElapsed / blendDuration).coerceIn(0f, 1f)
      u * u * (3f - 2f * u)
    }

    animator.drawBlended(
      renderer = renderer,
      clip = currentClip,
      timeSec = currentTime,
      loop = currentLoop,
      prevClip = prevClip,
      prevTimeSec = prevTime,
      prevLoop = prevLoop,
      blendAlpha = blendAlpha,
      jointOverlay = jointOverlay,
      matResolver = matResolver,
    )
  }
}

object GlbModelLoader {

  fun loadFromAssets(
    assets: AssetManager,
    assetPath: String,
    textures: TextureRegistry,
    lowMemoryMode: Boolean,
  ): GlbModelAsset {
    val rawBytes = assets.open(assetPath).use { it.readBytes() }
    val buf = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)

    val magic = buf.int
    val version = buf.int
    buf.int // total length
    require(magic == 0x46546C67 && version == 2) { "Invalid GLB header in $assetPath" }

    var jsonStr: String? = null
    var binOffset = 0
    var binLength = 0
    while (buf.remaining() >= 8) {
      val chunkLen = buf.int
      val chunkType = buf.int
      val chunkStart = buf.position()
      if (chunkType == 0x4E4F534A) { // JSON
        jsonStr = String(rawBytes, chunkStart, chunkLen, Charsets.UTF_8)
      } else if (chunkType == 0x004E4942) { // BIN
        binOffset = chunkStart
        binLength = chunkLen
      }
      buf.position(chunkStart + chunkLen)
    }

    val root = JSONObject(requireNotNull(jsonStr) { "Missing GLB JSON chunk in $assetPath" })
    val bin = ByteBuffer.wrap(rawBytes, binOffset, binLength).order(ByteOrder.LITTLE_ENDIAN)

    val bufferViews = root.optJSONArray("bufferViews") ?: JSONArray()
    val accessors = root.optJSONArray("accessors") ?: JSONArray()
    val imagesArr = root.optJSONArray("images") ?: JSONArray()
    val texturesArr = root.optJSONArray("textures") ?: JSONArray()
    val materialsArr = root.optJSONArray("materials") ?: JSONArray()
    val meshesArr = root.optJSONArray("meshes") ?: JSONArray()
    val nodesArr = root.optJSONArray("nodes") ?: JSONArray()
    val skinsArr = root.optJSONArray("skins") ?: JSONArray()
    val animsArr = root.optJSONArray("animations") ?: JSONArray()

    // 1. Decode embedded textures (WebP / PNG / JPEG)
    val glImages = arrayOfNulls<GlTexture>(imagesArr.length())
    val opts = BitmapFactory.Options().apply {
      inSampleSize = if (lowMemoryMode) 2 else 1
    }
    for (i in 0 until imagesArr.length()) {
      val im = imagesArr.getJSONObject(i)
      val bvIdx = im.optInt("bufferView", -1)
      if (bvIdx < 0) continue
      val bv = bufferViews.getJSONObject(bvIdx)
      val off = binOffset + bv.optInt("byteOffset", 0)
      val len = bv.getInt("byteLength")
      val bmp = try {
        BitmapFactory.decodeByteArray(rawBytes, off, len, opts)
      } catch (_: OutOfMemoryError) {
        val fallbackOpts = BitmapFactory.Options().apply { inSampleSize = 2 }
        BitmapFactory.decodeByteArray(rawBytes, off, len, fallbackOpts)
      }
      if (bmp != null) {
        glImages[i] = textures.track(GlTexture(bmp, repeat = true, anisotropyLevel = if (lowMemoryMode) 1 else 4))
      }
    }

    fun resolveTex(texObj: JSONObject?): GlTexture? {
      if (texObj == null) return null
      val texIdx = texObj.optInt("index", -1)
      if (texIdx !in 0 until texturesArr.length()) return null
      val t = texturesArr.getJSONObject(texIdx)
      var srcIdx = t.optInt("source", -1)
      if (srcIdx < 0) {
        srcIdx = t.optJSONObject("extensions")?.optJSONObject("EXT_texture_webp")?.optInt("source", -1) ?: -1
      }
      return if (srcIdx in glImages.indices) glImages[srcIdx] else null
    }

    // 2. Parse materials
    val materials = ArrayList<GlbMaterial>(materialsArr.length())
    for (i in 0 until materialsArr.length()) {
      val m = materialsArr.getJSONObject(i)
      val pbr = m.optJSONObject("pbrMetallicRoughness")
      val bc = pbr?.optJSONArray("baseColorFactor")
      val r = bc?.optDouble(0, 1.0)?.toFloat() ?: 1f
      val g = bc?.optDouble(1, 1.0)?.toFloat() ?: 1f
      val b = bc?.optDouble(2, 1.0)?.toFloat() ?: 1f
      var a = bc?.optDouble(3, 1.0)?.toFloat() ?: 1f
      if (a < 0.05f && m.optString("alphaMode", "OPAQUE") == "OPAQUE") a = 1f
      val ec = m.optJSONArray("emissiveFactor")
      materials.add(
        GlbMaterial(
          name = m.optString("name", "mat_$i"),
          baseR = r,
          baseG = g,
          baseB = b,
          baseA = a,
          metallic = pbr?.optDouble("metallicFactor", 0.2)?.toFloat() ?: 0.2f,
          roughness = pbr?.optDouble("roughnessFactor", 0.7)?.toFloat() ?: 0.7f,
          emissiveR = ec?.optDouble(0, 0.0)?.toFloat() ?: 0f,
          emissiveG = ec?.optDouble(1, 0.0)?.toFloat() ?: 0f,
          emissiveB = ec?.optDouble(2, 0.0)?.toFloat() ?: 0f,
          diffuse = resolveTex(pbr?.optJSONObject("baseColorTexture")),
          normal = resolveTex(m.optJSONObject("normalTexture")),
          doubleSided = m.optBoolean("doubleSided", false),
        )
      )
    }

    // Helper for reading glTF accessors
    val reader = AccessorReader(rawBytes, binOffset, bufferViews, accessors)

    // 3. Parse meshes & upload SkinnedGpuMesh primitives
    val primitivesByMesh = ArrayList<List<GlbPrimitive>>(meshesArr.length())
    for (mi in 0 until meshesArr.length()) {
      val meshObj = meshesArr.getJSONObject(mi)
      val primsArr = meshObj.getJSONArray("primitives")
      val primList = ArrayList<GlbPrimitive>(primsArr.length())
      for (pi in 0 until primsArr.length()) {
        val p = primsArr.getJSONObject(pi)
        val attrs = p.getJSONObject("attributes")
        val posIdx = attrs.getInt("POSITION")
        val normIdx = attrs.optInt("NORMAL", -1)
        val uvIdx = attrs.optInt("TEXCOORD_0", -1)
        val jntIdx = attrs.optInt("JOINTS_0", -1)
        val wgtIdx = attrs.optInt("WEIGHTS_0", -1)

        val vCount = accessors.getJSONObject(posIdx).getInt("count")
        val posArr = reader.readFloats(posIdx, 3)
        val normArr = if (normIdx >= 0) reader.readFloats(normIdx, 3) else null
        val uvArr = if (uvIdx >= 0) reader.readFloats(uvIdx, 2) else null
        val hasSkin = jntIdx >= 0 && wgtIdx >= 0
        val jntArr = if (hasSkin) reader.readFloats(jntIdx, 4) else null
        val wgtArr = if (hasSkin) reader.readFloats(wgtIdx, 4) else null

        val interleaved = FloatArray(vCount * 16)
        for (vi in 0 until vCount) {
          val dst = vi * 16
          interleaved[dst] = posArr[vi * 3]
          interleaved[dst + 1] = posArr[vi * 3 + 1]
          interleaved[dst + 2] = posArr[vi * 3 + 2]
          if (normArr != null) {
            interleaved[dst + 3] = normArr[vi * 3]
            interleaved[dst + 4] = normArr[vi * 3 + 1]
            interleaved[dst + 5] = normArr[vi * 3 + 2]
          } else {
            interleaved[dst + 4] = 1f
          }
          if (uvArr != null) {
            interleaved[dst + 6] = uvArr[vi * 2]
            interleaved[dst + 7] = uvArr[vi * 2 + 1]
          }
          if (jntArr != null && wgtArr != null) {
            interleaved[dst + 8] = jntArr[vi * 4]
            interleaved[dst + 9] = jntArr[vi * 4 + 1]
            interleaved[dst + 10] = jntArr[vi * 4 + 2]
            interleaved[dst + 11] = jntArr[vi * 4 + 3]
            interleaved[dst + 12] = wgtArr[vi * 4]
            interleaved[dst + 13] = wgtArr[vi * 4 + 1]
            interleaved[dst + 14] = wgtArr[vi * 4 + 2]
            interleaved[dst + 15] = wgtArr[vi * 4 + 3]
          }
        }

        val indicesIdx = p.optInt("indices", -1)
        val indices = if (indicesIdx >= 0) reader.readIndices(indicesIdx) else IntArray(vCount) { it }
        primList.add(
          GlbPrimitive(
            mesh = SkinnedGpuMesh(interleaved, indices),
            materialIndex = p.optInt("material", -1),
            hasSkinningAttrs = hasSkin,
          )
        )
      }
      primitivesByMesh.add(primList)
    }

    // 4. Parse node hierarchy
    val nodes = ArrayList<GlbNode>(nodesArr.length())
    for (ni in 0 until nodesArr.length()) {
      val n = nodesArr.getJSONObject(ni)
      val t = n.optJSONArray("translation")
      val r = n.optJSONArray("rotation")
      val s = n.optJSONArray("scale")
      val baseT = floatArrayOf(
        t?.optDouble(0, 0.0)?.toFloat() ?: 0f,
        t?.optDouble(1, 0.0)?.toFloat() ?: 0f,
        t?.optDouble(2, 0.0)?.toFloat() ?: 0f,
      )
      val baseR = floatArrayOf(
        r?.optDouble(0, 0.0)?.toFloat() ?: 0f,
        r?.optDouble(1, 0.0)?.toFloat() ?: 0f,
        r?.optDouble(2, 0.0)?.toFloat() ?: 0f,
        r?.optDouble(3, 1.0)?.toFloat() ?: 1f,
      )
      val baseS = floatArrayOf(
        s?.optDouble(0, 1.0)?.toFloat() ?: 1f,
        s?.optDouble(1, 1.0)?.toFloat() ?: 1f,
        s?.optDouble(2, 1.0)?.toFloat() ?: 1f,
      )
      val mat = n.optJSONArray("matrix")
      if (mat != null && mat.length() == 16) {
        val m = FloatArray(16) { mat.getDouble(it).toFloat() }
        baseT[0] = m[12]; baseT[1] = m[13]; baseT[2] = m[14]
        val sx = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]).coerceAtLeast(1e-6f)
        val sy = sqrt(m[4] * m[4] + m[5] * m[5] + m[6] * m[6]).coerceAtLeast(1e-6f)
        val sz = sqrt(m[8] * m[8] + m[9] * m[9] + m[10] * m[10]).coerceAtLeast(1e-6f)
        baseS[0] = sx; baseS[1] = sy; baseS[2] = sz
        val r00 = m[0] / sx; val r10 = m[1] / sx; val r20 = m[2] / sx
        val r01 = m[4] / sy; val r11 = m[5] / sy; val r21 = m[6] / sy
        val r02 = m[8] / sz; val r12 = m[9] / sz; val r22 = m[10] / sz
        val trace = r00 + r11 + r22
        if (trace > 0f) {
          val s = sqrt(trace + 1f) * 2f
          baseR[3] = 0.25f * s
          baseR[0] = (r21 - r12) / s
          baseR[1] = (r02 - r20) / s
          baseR[2] = (r10 - r01) / s
        } else if (r00 > r11 && r00 > r22) {
          val s = sqrt(1f + r00 - r11 - r22) * 2f
          baseR[3] = (r21 - r12) / s
          baseR[0] = 0.25f * s
          baseR[1] = (r01 + r10) / s
          baseR[2] = (r02 + r20) / s
        } else if (r11 > r22) {
          val s = sqrt(1f + r11 - r00 - r22) * 2f
          baseR[3] = (r02 - r20) / s
          baseR[0] = (r01 + r10) / s
          baseR[1] = 0.25f * s
          baseR[2] = (r12 + r21) / s
        } else {
          val s = sqrt(1f + r22 - r00 - r11) * 2f
          baseR[3] = (r10 - r01) / s
          baseR[0] = (r02 + r20) / s
          baseR[1] = (r12 + r21) / s
          baseR[2] = 0.25f * s
        }
      }
      nodes.add(
        GlbNode(
          index = ni,
          name = n.optString("name", "node_$ni"),
          parentIndex = -1,
          baseT = baseT,
          baseR = baseR,
          baseS = baseS,
          meshIndex = n.optInt("mesh", -1),
          skinIndex = n.optInt("skin", -1),
        )
      )
    }
    for (ni in 0 until nodesArr.length()) {
      val ch = nodesArr.getJSONObject(ni).optJSONArray("children") ?: continue
      for (ci in 0 until ch.length()) {
        val childIdx = ch.getInt(ci)
        if (childIdx in nodes.indices) {
          nodes[childIdx].parentIndex = ni
        }
      }
    }

    // Topological BFS from roots
    val topo = ArrayList<Int>(nodes.size)
    val childrenMap = Array(nodes.size) { ArrayList<Int>(2) }
    val roots = ArrayList<Int>()
    for (n in nodes) {
      if (n.parentIndex >= 0) childrenMap[n.parentIndex].add(n.index) else roots.add(n.index)
    }
    var head = 0
    topo.addAll(roots)
    while (head < topo.size) {
      val cur = topo[head++]
      topo.addAll(childrenMap[cur])
    }
    val meshNodes = nodes.filter { it.meshIndex >= 0 }.map { it.index }.toIntArray()

    // 5. Parse skins
    val skins = ArrayList<GlbSkin>(skinsArr.length())
    for (si in 0 until skinsArr.length()) {
      val s = skinsArr.getJSONObject(si)
      val jointsJa = s.getJSONArray("joints")
      val jIndices = IntArray(jointsJa.length()) { jointsJa.getInt(it) }
      val ibmIdx = s.optInt("inverseBindMatrices", -1)
      val ibms = if (ibmIdx >= 0) {
        reader.readFloats(ibmIdx, 16)
      } else {
        FloatArray(jIndices.size * 16).also { arr ->
          for (j in jIndices.indices) Matrix.setIdentityM(arr, j * 16)
        }
      }
      skins.add(GlbSkin(jIndices, ibms))
    }

    // 6. Parse animations
    val clips = ArrayList<GlbAnimClip>(animsArr.length())
    for (ai in 0 until animsArr.length()) {
      val a = animsArr.getJSONObject(ai)
      val chJa = a.optJSONArray("channels") ?: continue
      val smpJa = a.optJSONArray("samplers") ?: continue
      val parsedSamplers = arrayOfNulls<GlbAnimSampler>(smpJa.length())
      var maxDur = 0f
      val channels = ArrayList<GlbAnimChannel>(chJa.length())
      for (ci in 0 until chJa.length()) {
        val ch = chJa.getJSONObject(ci)
        val tgt = ch.optJSONObject("target") ?: continue
        val targetNode = tgt.optInt("node", -1)
        val path = tgt.optString("path", "")
        if (targetNode < 0 || (path != "translation" && path != "rotation" && path != "scale")) continue
        val smpIdx = ch.getInt("sampler")
        val sampler = parsedSamplers[smpIdx] ?: run {
          val sObj = smpJa.getJSONObject(smpIdx)
          val times = reader.readFloats(sObj.getInt("input"), 1)
          val outAcc = sObj.getInt("output")
          val comps = if (path == "rotation") 4 else 3
          val vals = reader.readFloats(outAcc, comps)
          val interp = sObj.optString("interpolation", "LINEAR")
          if (times.isNotEmpty() && times[times.size - 1] > maxDur) {
            maxDur = times[times.size - 1]
          }
          GlbAnimSampler(times, vals, comps, interp).also { parsedSamplers[smpIdx] = it }
        }
        channels.add(GlbAnimChannel(targetNode, path, sampler))
      }
      clips.add(GlbAnimClip(a.optString("name", "clip_$ai"), maxDur, channels))
    }

    return GlbModelAsset(
      nodes = nodes,
      topologicalOrder = topo.toIntArray(),
      primitivesByMesh = primitivesByMesh,
      materials = materials,
      skins = skins,
      animations = clips,
      meshNodeIndices = meshNodes,
    )
  }

  private class AccessorReader(
    private val raw: ByteArray,
    private val binOffset: Int,
    private val bufferViews: JSONArray,
    private val accessors: JSONArray,
  ) {
    private val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)

    fun readFloats(accessorIndex: Int, numComponents: Int): FloatArray {
      val acc = accessors.getJSONObject(accessorIndex)
      val bvIdx = acc.getInt("bufferView")
      val bv = bufferViews.getJSONObject(bvIdx)
      val count = acc.getInt("count")
      val compType = acc.getInt("componentType")
      val normalized = acc.optBoolean("normalized", false)
      val elemBytes = when (compType) {
        5126 -> 4
        5122, 5123 -> 2
        5120, 5121 -> 1
        else -> 4
      }
      val baseOff = binOffset + bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
      val stride = bv.optInt("byteStride", 0).let { if (it > 0) it else elemBytes * numComponents }
      val out = FloatArray(count * numComponents)

      for (i in 0 until count) {
        val row = baseOff + i * stride
        for (k in 0 until numComponents) {
          val p = row + k * elemBytes
          out[i * numComponents + k] = when (compType) {
            5126 -> bb.getFloat(p)
            5123 -> {
              val u = bb.getShort(p).toInt() and 0xFFFF
              if (normalized) u / 65535f else u.toFloat()
            }
            5122 -> {
              val s = bb.getShort(p).toInt()
              if (normalized) (s / 32767f).coerceAtLeast(-1f) else s.toFloat()
            }
            5121 -> {
              val u = raw[p].toInt() and 0xFF
              if (normalized) u / 255f else u.toFloat()
            }
            5120 -> {
              val s = raw[p].toInt()
              if (normalized) (s / 127f).coerceAtLeast(-1f) else s.toFloat()
            }
            else -> bb.getFloat(p)
          }
        }
      }
      return out
    }

    fun readIndices(accessorIndex: Int): IntArray {
      val acc = accessors.getJSONObject(accessorIndex)
      val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
      val count = acc.getInt("count")
      val compType = acc.getInt("componentType")
      val elemBytes = when (compType) {
        5125 -> 4
        5123 -> 2
        5121 -> 1
        else -> 2
      }
      val baseOff = binOffset + bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
      val stride = bv.optInt("byteStride", 0).let { if (it > 0) it else elemBytes }
      val out = IntArray(count)
      for (i in 0 until count) {
        val p = baseOff + i * stride
        out[i] = when (compType) {
          5125 -> bb.getInt(p)
          5123 -> bb.getShort(p).toInt() and 0xFFFF
          5121 -> raw[p].toInt() and 0xFF
          else -> bb.getShort(p).toInt() and 0xFFFF
        }
      }
      return out
    }
  }
}
