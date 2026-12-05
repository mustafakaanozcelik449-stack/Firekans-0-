package com.example.gles.core

import android.app.ActivityManager
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.GLUtils
import com.example.model.GraphicsQualityPreset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

enum class DeviceMemoryTier {
  LOW,
  MID,
  HIGH,
  ;

  companion object {
    fun detect(context: Context): DeviceMemoryTier = runCatching {
      val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
      val mi = ActivityManager.MemoryInfo()
      am?.getMemoryInfo(mi)
      val totalMb = mi.totalMem / (1024L * 1024L)
      val lowRam = am?.isLowRamDevice == true
      when {
        lowRam || totalMb in 1L..3400L -> LOW
        totalMb in 3401L..5600L -> MID
        else -> HIGH
      }
    }.getOrDefault(MID)
  }
}

class GlTexture(
  bitmap: Bitmap,
  repeat: Boolean = true,
  anisotropyLevel: Int = 4,
  recycleBitmap: Boolean = true,
) {
  val id: Int
  private var disposed = false

  init {
    val ids = IntArray(1)
    GLES30.glGenTextures(1, ids, 0)
    id = ids[0]

    if (id != 0 && !bitmap.isRecycled) {
      GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
      val wrap = if (repeat) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
      GLES30.glTexParameteri(
        GLES30.GL_TEXTURE_2D,
        GLES30.GL_TEXTURE_MIN_FILTER,
        GLES30.GL_LINEAR_MIPMAP_LINEAR,
      )
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)

      GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
      GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)

      if (anisotropyLevel > 1 && supportsAnisotropy()) {
        val hwMax = maxSupportedAnisotropy()
        GLES30.glTexParameterf(
          GLES30.GL_TEXTURE_2D,
          0x84FE,
          anisotropyLevel.toFloat().coerceIn(1f, hwMax),
        )
      }

      GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }
    if (recycleBitmap && !bitmap.isRecycled) {
      bitmap.recycle()
    }
  }

  fun bind(unit: Int) {
    if (disposed || id == 0) return
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
  }

  fun dispose() {
    if (disposed) return
    disposed = true
    if (id != 0) {
      GLES30.glDeleteTextures(1, intArrayOf(id), 0)
    }
  }

  companion object {
    @Volatile private var cachedAnisoSupport: Boolean? = null
    @Volatile private var cachedMaxAniso: Float = 8f

    fun supportsAnisotropy(): Boolean {
      cachedAnisoSupport?.let { return it }
      val supported = runCatching {
        (GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: "")
          .contains("GL_EXT_texture_filter_anisotropic")
      }.getOrDefault(false)
      if (supported) {
        val maxArr = FloatArray(1)
        runCatching { GLES30.glGetFloatv(0x84FF, maxArr, 0) }
        if (maxArr[0] >= 1f) cachedMaxAniso = maxArr[0].coerceIn(1f, 16f)
      }
      cachedAnisoSupport = supported
      return supported
    }

    fun maxSupportedAnisotropy(): Float {
      supportsAnisotropy()
      return cachedMaxAniso
    }

    fun resolveWorldTexSize(preset: GraphicsQualityPreset, tier: DeviceMemoryTier): Int = when {
      tier == DeviceMemoryTier.LOW -> if (preset == GraphicsQualityPreset.PERFORMANCE) 256 else 384
      preset == GraphicsQualityPreset.PERFORMANCE -> 256
      preset == GraphicsQualityPreset.LOW -> 384
      preset == GraphicsQualityPreset.MEDIUM -> if (tier == DeviceMemoryTier.HIGH) 768 else 512
      preset == GraphicsQualityPreset.HIGH ||
        preset == GraphicsQualityPreset.ULTRA ||
        preset == GraphicsQualityPreset.EXTREME_4K -> if (tier == DeviceMemoryTier.HIGH) 1024 else 768
      else -> 512
    }

    fun resolveEntityTexSize(preset: GraphicsQualityPreset, tier: DeviceMemoryTier): Int = when {
      tier == DeviceMemoryTier.LOW -> 256
      preset == GraphicsQualityPreset.PERFORMANCE -> 256
      preset == GraphicsQualityPreset.LOW -> 384
      preset == GraphicsQualityPreset.MEDIUM -> 512
      else -> if (tier == DeviceMemoryTier.HIGH) 768 else 512
    }
  }
}

class TextureRegistry {
  private val textures = ArrayList<GlTexture>(32)

  fun track(tex: GlTexture): GlTexture {
    textures.add(tex)
    return tex
  }

  fun disposeAll() {
    for (t in textures) t.dispose()
    textures.clear()
  }
}

data class BunkerTexturePack(
  val floorTex: GlTexture,
  val floorNormalTex: GlTexture,
  val wallTex: GlTexture,
  val wallNormalTex: GlTexture,
  val ceilTex: GlTexture,
  val ceilNormalTex: GlTexture,
  val lockerTex: GlTexture,
  val stainTex: GlTexture,
  val haloTex: GlTexture,
  val contactShadowTex: GlTexture,
  val flashlightCookieTex: GlTexture,
  val doorNormalTex: GlTexture,
  val sparkTex: GlTexture,
  val termIdleTex: GlTexture,
  val termActiveTex: GlTexture,
)

object ProceduralTextures {
  fun heightToNormalBitmap(heightBmp: Bitmap, strength: Float): Bitmap {
    val w = heightBmp.width
    val h = heightBmp.height
    val pixels = IntArray(w * h)
    heightBmp.getPixels(pixels, 0, w, 0, 0, w, h)

    val heights = FloatArray(w * h)
    for (i in pixels.indices) {
      heights[i] = (pixels[i] and 0xFF) * (1f / 255f)
    }

    for (y in 0 until h) {
      val ym1 = ((y - 1 + h) % h) * w
      val y0 = y * w
      val yp1 = ((y + 1) % h) * w
      for (x in 0 until w) {
        val xm1 = (x - 1 + w) % w
        val xp1 = (x + 1) % w

        val tl = heights[ym1 + xm1]
        val t = heights[ym1 + x]
        val tr = heights[ym1 + xp1]
        val l = heights[y0 + xm1]
        val r = heights[y0 + xp1]
        val bl = heights[yp1 + xm1]
        val b = heights[yp1 + x]
        val br = heights[yp1 + xp1]

        val dx = (tr + 2f * r + br) - (tl + 2f * l + bl)
        val dy = (bl + 2f * b + br) - (tl + 2f * t + tr)

        var nx = -dx * strength
        var ny = -dy * strength
        var nz = 1f
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
        nx /= len; ny /= len; nz /= len

        val rByte = ((nx * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
        val gByte = ((ny * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
        val bByte = ((nz * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
        pixels[y0 + x] = Color.rgb(rByte, gByte, bByte)
      }
    }

    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
  }

  fun loadAssetBitmap(
    assetManager: AssetManager?,
    assetPath: String,
    maxDimension: Int? = null,
  ): Bitmap? {
    if (assetManager == null) return null
    return runCatching {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      assetManager.open(assetPath).use { BitmapFactory.decodeStream(it, null, bounds) }
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

      var sampleSize = 1
      if (maxDimension != null && maxDimension > 0) {
        val halfW = bounds.outWidth / 2
        val halfH = bounds.outHeight / 2
        while ((halfW / sampleSize) >= maxDimension && (halfH / sampleSize) >= maxDimension) {
          sampleSize *= 2
        }
      }

      val opts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
      val decoded = assetManager.open(assetPath).use {
        BitmapFactory.decodeStream(it, null, opts)
      } ?: return null

      if (maxDimension != null && maxDimension > 0 &&
        (decoded.width > maxDimension || decoded.height > maxDimension)
      ) {
        val scale = maxDimension.toFloat() / maxOf(decoded.width, decoded.height)
        val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
        val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
        if (scaled !== decoded) decoded.recycle()
        scaled
      } else {
        decoded
      }
    }.getOrNull()
  }

  fun createBunkerPack(
    registry: TextureRegistry,
    lowMemoryMode: Boolean,
    anisotropy: Int,
    worldTexSize: Int = if (lowMemoryMode) 256 else 768,
    assetManager: AssetManager? = null,
  ): BunkerTexturePack {
    val rng = Mulberry32(0x5A17B001)
    val s = worldTexSize.coerceIn(256, 1024)
    val sc = s / 512f
    val ceilS = if (s >= 512) 512 else 256

    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val hp = Paint(Paint.ANTI_ALIAS_FLAG)

    // 1. Survival-Horror Concrete Floor + Normal (prefer pre-baked assets)
    val floorBmp = loadAssetBitmap(assetManager, "textures/bunker_floor.jpg", s) ?: run {
      val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
      val fCanvas = Canvas(bmp)
      fCanvas.drawColor(Color.rgb(34, 41, 46))
      val grainCount = (4800 * sc).toInt().coerceIn(2000, 12000)
      for (i in 0 until grainCount) {
        val v = 24 + rng.nextInt(32)
        val x = rng.nextFloat() * s
        val y = rng.nextFloat() * s
        val sz = (1.1f + rng.nextFloat() * 3.4f) * sc
        p.color = Color.rgb(v, v + 4, v + 7)
        fCanvas.drawRect(x, y, x + sz, y + sz, p)
      }
      p.style = Paint.Style.STROKE
      p.color = Color.argb(175, 10, 13, 16)
      p.strokeWidth = 1.8f * sc
      for (c in 0 until 20) {
        var cx = rng.nextFloat() * s
        var cy = rng.nextFloat() * s
        val path = Path().apply { moveTo(cx, cy) }
        for (seg in 0 until 6) {
          cx += (rng.nextFloat() - 0.5f) * (s * 0.14f)
          cy += (rng.nextFloat() - 0.5f) * (s * 0.14f)
          path.lineTo(cx, cy)
        }
        fCanvas.drawPath(path, p)
      }
      p.style = Paint.Style.FILL
      for (wIdx in 0 until 10) {
        val px = rng.nextFloat() * s
        val py = rng.nextFloat() * s
        val rad = (s * 0.06f) + rng.nextFloat() * (s * 0.15f)
        val col = if (wIdx == 2 || wIdx == 7) Color.argb(95, 58, 12, 14) else Color.argb(165, 11, 16, 20)
        p.shader = RadialGradient(px, py, rad, col, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        fCanvas.drawCircle(px, py, rad, p)
      }
      p.shader = null
      val step = s / 4f
      p.style = Paint.Style.STROKE
      p.color = Color.argb(230, 8, 11, 14)
      p.strokeWidth = s / 86f
      for (i in 0..4) {
        val pos = i * step
        fCanvas.drawLine(pos, 0f, pos, s.toFloat(), p)
        fCanvas.drawLine(0f, pos, s.toFloat(), pos, p)
      }
      bmp
    }

    val floorNormalBmp = loadAssetBitmap(assetManager, "textures/bunker_floor_n.png", s.coerceAtMost(1024)) ?: run {
      val floorH = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
      val fhCanvas = Canvas(floorH)
      fhCanvas.drawColor(Color.rgb(156, 156, 156))
      val grainCount = (4800 * sc).toInt().coerceIn(2000, 12000)
      for (i in 0 until grainCount) {
        val x = rng.nextFloat() * s
        val y = rng.nextFloat() * s
        val sz = (1.1f + rng.nextFloat() * 3.4f) * sc
        val hv = 128 + rng.nextInt(54)
        hp.color = Color.rgb(hv, hv, hv)
        fhCanvas.drawRect(x, y, x + sz, y + sz, hp)
      }
      hp.style = Paint.Style.STROKE
      hp.color = Color.rgb(38, 38, 38)
      hp.strokeWidth = 2.6f * sc
      for (c in 0 until 20) {
        var cx = rng.nextFloat() * s
        var cy = rng.nextFloat() * s
        val path = Path().apply { moveTo(cx, cy) }
        for (seg in 0 until 6) {
          cx += (rng.nextFloat() - 0.5f) * (s * 0.14f)
          cy += (rng.nextFloat() - 0.5f) * (s * 0.14f)
          path.lineTo(cx, cy)
        }
        fhCanvas.drawPath(path, hp)
      }
      val step = s / 4f
      hp.color = Color.rgb(18, 18, 18)
      hp.strokeWidth = s / 64f
      for (i in 0..4) {
        val pos = i * step
        fhCanvas.drawLine(pos, 0f, pos, s.toFloat(), hp)
        fhCanvas.drawLine(0f, pos, s.toFloat(), pos, hp)
      }
      heightToNormalBitmap(floorH, 4.2f).also { floorH.recycle() }
    }

    // 2. Industrial Bunker Wall + Normal (prefer pre-baked assets)
    val wallBmp = loadAssetBitmap(assetManager, "textures/bunker_wall.jpg", s) ?: run {
      val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
      val wCanvas = Canvas(bmp)
      val splitY = s * 0.664f
      p.style = Paint.Style.FILL
      p.color = Color.rgb(54, 64, 71)
      wCanvas.drawRect(0f, 0f, s.toFloat(), splitY, p)
      p.color = Color.rgb(32, 38, 44)
      wCanvas.drawRect(0f, splitY, s.toFloat(), s.toFloat(), p)
      for (i in 0 until (2600 * sc).toInt().coerceIn(900, 6000)) {
        val gx = rng.nextFloat() * s
        val gy = rng.nextFloat() * s
        p.color = if (i % 2 == 0) Color.argb(26, 0, 0, 0) else Color.argb(14, 185, 200, 210)
        wCanvas.drawRect(gx, gy, gx + 4f * sc, gy + 1.8f * sc, p)
      }
      val seamStep = s / 8f
      for (xi in 0 until 8) {
        val x = xi * seamStep
        p.color = Color.argb(95, 0, 0, 0)
        wCanvas.drawRect(x, 0f, x + s / 72f, s.toFloat(), p)
        var ry = s * 0.04f
        while (ry < s) {
          p.color = Color.rgb(86, 98, 108)
          wCanvas.drawCircle(x + s * 0.025f, ry, s * 0.006f, p)
          ry += s * 0.082f
        }
      }
      for (r in 0 until 48) {
        val rx = rng.nextFloat() * s
        val ry = s * 0.12f + rng.nextFloat() * (s * 0.65f)
        val rh = s * 0.08f + rng.nextFloat() * (s * 0.28f)
        val rw = s * 0.007f + rng.nextFloat() * (s * 0.022f)
        val col = if (r % 3 == 0) Color.argb(120, 14, 18, 15) else Color.argb(96, 102, 42, 16)
        p.shader = LinearGradient(rx, ry, rx, ry + rh, col, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        wCanvas.drawRect(rx, ry, rx + rw, ry + rh, p)
      }
      p.shader = null
      val stripeTop = s * 0.63f
      val stripeBot = s * 0.674f
      p.color = Color.rgb(162, 108, 22)
      wCanvas.drawRect(0f, stripeTop, s.toFloat(), stripeBot, p)
      p.color = Color.rgb(16, 19, 22)
      val bandStep = s / 14f
      var bx = -bandStep
      while (bx < s + bandStep) {
        val slant = Path().apply {
          moveTo(bx, stripeTop)
          lineTo(bx + bandStep * 0.5f, stripeTop)
          lineTo(bx + bandStep * 0.16f, stripeBot)
          lineTo(bx - bandStep * 0.34f, stripeBot)
          close()
        }
        wCanvas.drawPath(slant, p)
        bx += bandStep
      }
      bmp
    }

    val wallNormalBmp = loadAssetBitmap(assetManager, "textures/bunker_wall_n.png", s.coerceAtMost(1024)) ?: run {
      val wallH = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
      val whCanvas = Canvas(wallH)
      val splitY = s * 0.664f
      hp.style = Paint.Style.FILL
      hp.color = Color.rgb(140, 140, 140)
      whCanvas.drawRect(0f, 0f, s.toFloat(), splitY, hp)
      hp.color = Color.rgb(184, 184, 184)
      whCanvas.drawRect(0f, splitY, s.toFloat(), s.toFloat(), hp)
      val seamStep = s / 8f
      for (xi in 0 until 8) {
        val x = xi * seamStep
        hp.color = Color.rgb(42, 42, 42)
        whCanvas.drawRect(x, 0f, x + s / 72f, s.toFloat(), hp)
        var ry = s * 0.04f
        while (ry < s) {
          hp.color = Color.rgb(242, 242, 242)
          whCanvas.drawCircle(x + s * 0.025f, ry, s * 0.006f, hp)
          ry += s * 0.082f
        }
      }
      hp.color = Color.rgb(212, 212, 212)
      whCanvas.drawRect(0f, s * 0.63f, s.toFloat(), s * 0.674f, hp)
      heightToNormalBitmap(wallH, 4.0f).also { wallH.recycle() }
    }

    // 3. Coffered Ceiling + Normal (prefer pre-baked assets)
    val ceilSc = ceilS / 256f
    val ceilBmp = loadAssetBitmap(assetManager, "textures/bunker_ceiling.jpg", ceilS) ?: run {
      val bmp = Bitmap.createBitmap(ceilS, ceilS, Bitmap.Config.ARGB_8888)
      val cCanvas = Canvas(bmp)
      cCanvas.drawColor(Color.rgb(21, 27, 32))
      p.style = Paint.Style.STROKE
      p.color = Color.rgb(38, 47, 56)
      p.strokeWidth = 8f * ceilSc
      cCanvas.drawRect(6f * ceilSc, 6f * ceilSc, ceilS - 6f * ceilSc, ceilS - 6f * ceilSc, p)
      p.style = Paint.Style.FILL
      var cy = (28 * ceilSc).toInt()
      val cyStep = (26 * ceilSc).toInt().coerceAtLeast(14)
      while (cy < ceilS) {
        p.color = Color.rgb(29, 37, 45)
        cCanvas.drawRect(14f * ceilSc, cy.toFloat(), ceilS - 14f * ceilSc, cy + 6f * ceilSc, p)
        cy += cyStep
      }
      bmp
    }

    val ceilNormalBmp = loadAssetBitmap(assetManager, "textures/bunker_ceiling_n.png", ceilS) ?: run {
      val ceilH = Bitmap.createBitmap(ceilS, ceilS, Bitmap.Config.ARGB_8888)
      val chCanvas = Canvas(ceilH)
      chCanvas.drawColor(Color.rgb(80, 80, 80))
      hp.style = Paint.Style.STROKE
      hp.color = Color.rgb(224, 224, 224)
      hp.strokeWidth = 8f * ceilSc
      chCanvas.drawRect(6f * ceilSc, 6f * ceilSc, ceilS - 6f * ceilSc, ceilS - 6f * ceilSc, hp)
      hp.style = Paint.Style.FILL
      var cy = (28 * ceilSc).toInt()
      val cyStep = (26 * ceilSc).toInt().coerceAtLeast(14)
      while (cy < ceilS) {
        hp.color = Color.rgb(160, 160, 160)
        chCanvas.drawRect(14f * ceilSc, cy.toFloat(), ceilS - 14f * ceilSc, cy + 6f * ceilSc, hp)
        cy += cyStep
      }
      heightToNormalBitmap(ceilH, 2.6f).also { ceilH.recycle() }
    }

    // 4. Locker Door
    val lockerBmp = loadAssetBitmap(assetManager, "textures/locker.png") ?: run {
      val bmp = Bitmap.createBitmap(128, 256, Bitmap.Config.ARGB_8888)
      val lCanvas = Canvas(bmp)
      lCanvas.drawColor(Color.rgb(38, 48, 56))
      p.style = Paint.Style.STROKE
      p.color = Color.rgb(18, 24, 29)
      p.strokeWidth = 6f
      lCanvas.drawRect(3f, 3f, 125f, 253f, p)
      p.style = Paint.Style.FILL
      p.color = Color.rgb(10, 14, 18)
      for (ly in 32..88 step 9) {
        lCanvas.drawRect(24f, ly.toFloat(), 104f, (ly + 4).toFloat(), p)
      }
      p.color = Color.rgb(96, 114, 126)
      lCanvas.drawRect(102f, 120f, 111f, 142f, p)
      bmp
    }

    // 5. Blood Stain Floor Decal
    val stainBmp = loadAssetBitmap(assetManager, "textures/blood_stain.png") ?: run {
      val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
      val sCanvas = Canvas(bmp)
      p.style = Paint.Style.FILL
      for (i in 0 until 16) {
        val sx = 28f + rng.nextFloat() * 72f
        val sy = 28f + rng.nextFloat() * 72f
        val sr = 6f + rng.nextFloat() * 20f
        p.shader = RadialGradient(
          sx, sy, sr,
          Color.argb(225, 92, 6, 10),
          Color.argb(0, 45, 3, 5),
          Shader.TileMode.CLAMP,
        )
        sCanvas.drawCircle(sx, sy, sr, p)
      }
      p.shader = null
      bmp
    }

    // 6. Optical Halo
    val haloBmp = loadAssetBitmap(assetManager, "textures/optical_halo.png") ?: run {
      val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
      val hCanvas = Canvas(bmp)
      p.shader = RadialGradient(
        64f, 64f, 62f,
        intArrayOf(
          Color.argb(235, 255, 255, 255),
          Color.argb(115, 255, 255, 255),
          Color.argb(30, 255, 255, 255),
          Color.argb(0, 255, 255, 255),
        ),
        floatArrayOf(0f, 0.24f, 0.58f, 1f),
        Shader.TileMode.CLAMP,
      )
      hCanvas.drawRect(0f, 0f, 128f, 128f, p)
      p.shader = null
      bmp
    }

    // 6b. Grounded Character Contact Shadow Disc
    val shadowBmp = loadAssetBitmap(assetManager, "textures/contact_shadow.png") ?: run {
      val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
      val shCanvas = Canvas(bmp)
      p.shader = RadialGradient(
        64f, 64f, 62f,
        intArrayOf(
          Color.argb(225, 0, 0, 0),
          Color.argb(150, 0, 0, 0),
          Color.argb(48, 0, 0, 0),
          Color.argb(0, 0, 0, 0),
        ),
        floatArrayOf(0f, 0.42f, 0.74f, 1f),
        Shader.TileMode.CLAMP,
      )
      shCanvas.drawRect(0f, 0f, 128f, 128f, p)
      p.shader = null
      bmp
    }

    // 7. Optical Tactical Flashlight Cookie
    val cookieBmp = loadAssetBitmap(assetManager, "textures/flashlight_cookie.png") ?: run {
      val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
      val kCanvas = Canvas(bmp)
      kCanvas.drawColor(Color.BLACK)
      p.shader = RadialGradient(
        128f, 128f, 124f,
        intArrayOf(
          Color.argb(255, 255, 253, 248),
          Color.argb(245, 255, 249, 236),
          Color.argb(158, 255, 240, 214),
          Color.argb(72, 220, 212, 198),
          Color.argb(112, 255, 232, 192),
          Color.argb(56, 205, 198, 190),
          Color.argb(16, 130, 130, 130),
          Color.argb(0, 0, 0, 0),
        ),
        floatArrayOf(0f, 0.18f, 0.36f, 0.54f, 0.68f, 0.79f, 0.92f, 1f),
        Shader.TileMode.CLAMP,
      )
      kCanvas.drawRect(0f, 0f, 256f, 256f, p)
      p.shader = null
      bmp
    }

    // 8. Door Normal Map
    val doorNormalBmp = loadAssetBitmap(assetManager, "textures/door_normal.png") ?: run {
      val doorH = Bitmap.createBitmap(128, 256, Bitmap.Config.ARGB_8888)
      val dhCanvas = Canvas(doorH)
      dhCanvas.drawColor(Color.rgb(128, 128, 128))
      hp.style = Paint.Style.STROKE
      hp.color = Color.rgb(48, 48, 48)
      hp.strokeWidth = 6f
      dhCanvas.drawRect(3f, 3f, 125f, 253f, hp)
      hp.style = Paint.Style.FILL
      hp.color = Color.rgb(82, 82, 82)
      dhCanvas.drawRect(9f, 12f, 119f, 97f, hp)
      dhCanvas.drawRect(9f, 115f, 119f, 212f, hp)
      heightToNormalBitmap(doorH, 3.2f).also { doorH.recycle() }
    }

    // 9. Spark Sprite
    val sparkBmp = loadAssetBitmap(assetManager, "textures/spark.png") ?: run {
      val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
      val spCanvas = Canvas(bmp)
      p.shader = RadialGradient(
        32f, 32f, 30f,
        intArrayOf(
          Color.argb(255, 255, 255, 240),
          Color.argb(215, 255, 215, 120),
          Color.argb(64, 255, 120, 30),
          Color.argb(0, 0, 0, 0),
        ),
        floatArrayOf(0f, 0.3f, 0.7f, 1f),
        Shader.TileMode.CLAMP,
      )
      spCanvas.drawRect(0f, 0f, 64f, 64f, p)
      p.shader = null
      bmp
    }

    return BunkerTexturePack(
      floorTex = registry.track(GlTexture(floorBmp, repeat = true, anisotropyLevel = anisotropy)),
      floorNormalTex = registry.track(GlTexture(floorNormalBmp, repeat = true, anisotropyLevel = anisotropy)),
      wallTex = registry.track(GlTexture(wallBmp, repeat = true, anisotropyLevel = anisotropy)),
      wallNormalTex = registry.track(GlTexture(wallNormalBmp, repeat = true, anisotropyLevel = anisotropy)),
      ceilTex = registry.track(GlTexture(ceilBmp, repeat = true, anisotropyLevel = anisotropy)),
      ceilNormalTex = registry.track(GlTexture(ceilNormalBmp, repeat = true, anisotropyLevel = anisotropy)),
      lockerTex = registry.track(GlTexture(lockerBmp, repeat = false, anisotropyLevel = anisotropy)),
      stainTex = registry.track(GlTexture(stainBmp, repeat = false, anisotropyLevel = 1)),
      haloTex = registry.track(GlTexture(haloBmp, repeat = false, anisotropyLevel = 1)),
      contactShadowTex = registry.track(GlTexture(shadowBmp, repeat = false, anisotropyLevel = 1)),
      flashlightCookieTex = registry.track(GlTexture(cookieBmp, repeat = false, anisotropyLevel = 1)),
      doorNormalTex = registry.track(GlTexture(doorNormalBmp, repeat = false, anisotropyLevel = anisotropy)),
      sparkTex = registry.track(GlTexture(sparkBmp, repeat = false, anisotropyLevel = 1)),
      termIdleTex = registry.track(GlTexture(createTerminalScreenBitmap(false), repeat = false, anisotropyLevel = 1)),
      termActiveTex = registry.track(GlTexture(createTerminalScreenBitmap(true), repeat = false, anisotropyLevel = 1)),
    )
  }

  fun createRoomSignBitmap(title: String, accentHex: Int): Bitmap {
    val bmp = Bitmap.createBitmap(512, 128, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(14, 20, 25))
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = accentHex or (0xFF shl 24)
      style = Paint.Style.STROKE
      strokeWidth = 6f
    }
    c.drawRect(6f, 6f, 506f, 122f, p)
    p.style = Paint.Style.FILL
    p.typeface = Typeface.MONOSPACE
    p.isFakeBoldText = true
    p.textSize = 36f
    p.textAlign = Paint.Align.CENTER
    c.drawText(title, 256f, 76f, p)
    return bmp
  }

  fun createTerminalScreenBitmap(active: Boolean): Bitmap {
    val bmp = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(7, 17, 21))
    val accent = if (active) Color.rgb(57, 255, 136) else Color.rgb(245, 166, 35)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = accent
      style = Paint.Style.STROKE
      strokeWidth = 6f
    }
    c.drawRect(8f, 8f, 504f, 248f, p)
    p.style = Paint.Style.FILL
    p.typeface = Typeface.MONOSPACE
    p.isFakeBoldText = true
    p.textAlign = Paint.Align.CENTER
    p.textSize = 24f
    c.drawText(
      if (active) "FREKANS-0 // SİSTEM ÇEVRİMİÇİ" else "KARANTİNA SUNUCUSU // KİLİTLİ",
      256f,
      96f,
      p,
    )
    p.isFakeBoldText = false
    p.color = if (active) Color.rgb(185, 255, 214) else Color.rgb(255, 209, 128)
    p.textSize = 20f
    c.drawText(
      if (active) "TAHLİYE KİLİDİNE GÜÇ AKTARILDI" else "3 SİGORTA TAKILDIKTAN SONRA AÇIN",
      256f,
      158f,
      p,
    )
    return bmp
  }

  fun createNoteBitmap(slotIndex: Int, digit: Char): Bitmap {
    val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(230, 219, 185))
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(92, 75, 55)
      style = Paint.Style.STROKE
      strokeWidth = 10f
    }
    c.drawRect(5f, 5f, 251f, 251f, p)
    p.style = Paint.Style.FILL
    p.color = Color.argb(64, 130, 18, 18)
    c.drawCircle(210f, 46f, 28f, p)
    p.typeface = Typeface.MONOSPACE
    p.isFakeBoldText = true
    p.textAlign = Paint.Align.CENTER
    p.color = Color.rgb(29, 28, 26)
    p.textSize = 22f
    c.drawText("TAHLİYE NOTU", 128f, 54f, p)
    p.color = Color.rgb(153, 28, 28)
    p.textSize = 32f
    c.drawText("${slotIndex + 1}. HANE", 128f, 112f, p)
    p.color = Color.rgb(10, 10, 10)
    p.textSize = 90f
    c.drawText(digit.toString(), 128f, 212f, p)
    return bmp
  }

  fun createDoorBitmap(title: String, accentHex: Int, lockLevel: Int): Bitmap {
    val w = 256
    val h = 512
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(42, 52, 61))
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.style = Paint.Style.STROKE
    p.color = Color.rgb(18, 24, 30)
    p.strokeWidth = 12f
    c.drawRect(6f, 6f, w - 6f, h - 6f, p)

    p.style = Paint.Style.FILL
    p.color = Color.rgb(30, 39, 47)
    c.drawRect(18f, 24f, w - 18f, 194f, p)
    c.drawRect(18f, 230f, w - 18f, 425f, p)

    p.style = Paint.Style.STROKE
    p.color = Color.rgb(71, 88, 102)
    p.strokeWidth = 3f
    c.drawRect(18f, 24f, w - 18f, 194f, p)
    c.drawRect(18f, 230f, w - 18f, 425f, p)

    // Armored window
    p.style = Paint.Style.FILL
    p.color = Color.rgb(9, 16, 22)
    c.drawRect(54f, 54f, w - 54f, 159f, p)
    p.style = Paint.Style.STROKE
    p.color = Color.rgb(92, 111, 126)
    p.strokeWidth = 6f
    c.drawRect(54f, 54f, w - 54f, 159f, p)

    // Accent strip + label
    p.style = Paint.Style.FILL
    p.color = Color.rgb(17, 23, 28)
    c.drawRect(18f, 199f, w - 18f, 225f, p)
    p.color = accentHex or (0xFF shl 24)
    c.drawRect(18f, 199f, 28f, 225f, p)
    p.typeface = Typeface.MONOSPACE
    p.isFakeBoldText = true
    p.textSize = 14f
    p.textAlign = Paint.Align.CENTER
    val label = if (lockLevel > 0) "SVY-$lockLevel // KİLİTLİ" else title.take(18)
    c.drawText(label, w * 0.53f, 217f, p)

    // Kickplate hazard stripe
    p.color = Color.rgb(200, 140, 30)
    c.drawRect(12f, h - 75f, w - 12f, h - 32f, p)
    p.color = Color.rgb(20, 25, 30)
    var x = -30f
    while (x < w + 30f) {
      val path = Path().apply {
        moveTo(x, h - 75f)
        lineTo(x + 16f, h - 75f)
        lineTo(x + 2f, h - 32f)
        lineTo(x - 14f, h - 32f)
        close()
      }
      c.drawPath(path, p)
      x += 32f
    }
    return bmp
  }

  fun createKeycardBitmap(level: Int, accentHex: Int): Bitmap {
    val bmp = Bitmap.createBitmap(256, 160, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(15, 23, 32))
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = accentHex or (0xFF shl 24)
    c.drawRect(0f, 0f, 256f, 36f, p)
    c.drawRect(0f, 128f, 256f, 142f, p)
    p.color = Color.rgb(245, 197, 66)
    c.drawRect(24f, 58f, 66f, 90f, p)
    p.typeface = Typeface.MONOSPACE
    p.isFakeBoldText = true
    p.color = Color.rgb(9, 16, 22)
    p.textSize = 19f
    c.drawText("FREKANS-0 // SVY-$level", 14f, 25f, p)
    p.color = Color.rgb(230, 236, 239)
    p.textSize = 22f
    c.drawText(if (level == 1) "MAVİ ERİŞİM" else "KIRMIZI YETKİ", 76f, 80f, p)
    p.color = accentHex or (0xFF shl 24)
    p.textSize = 15f
    c.drawText(if (level == 1) "MORG SEKTÖRÜ" else "JENERATÖR ÇEKİRDEĞİ", 76f, 108f, p)
    return bmp
  }

  fun createGraffitiBitmap(mainText: String, subText: String, isUv: Boolean): Bitmap {
    val bmp = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.TRANSPARENT)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      typeface = Typeface.MONOSPACE
      isFakeBoldText = true
      textAlign = Paint.Align.CENTER
    }
    if (isUv) {
      p.style = Paint.Style.STROKE
      p.strokeWidth = 4f
      p.color = Color.argb(230, 130, 255, 210)
      c.drawRect(16f, 16f, 496f, 240f, p)
      p.style = Paint.Style.FILL
      p.color = Color.rgb(168, 255, 224)
      p.textSize = 40f
      c.drawText(mainText, 256f, 112f, p)
      if (subText.isNotEmpty()) {
        p.color = Color.rgb(200, 158, 255)
        p.textSize = 26f
        c.drawText(subText, 256f, 178f, p)
      }
    } else {
      val rng = Mulberry32(mainText.hashCode())
      p.color = Color.argb(122, 120, 12, 16)
      for (i in 0 until 8) {
        val gx = 60f + rng.nextFloat() * 380f
        c.drawRect(gx, 40f, gx + 8f + rng.nextFloat() * 8f, 120f + rng.nextFloat() * 100f, p)
      }
      p.color = Color.argb(235, 165, 18, 22)
      p.textSize = 42f
      c.drawText(mainText, 256f, 116f, p)
      if (subText.isNotEmpty()) {
        p.color = Color.argb(215, 210, 45, 45)
        p.textSize = 25f
        c.drawText(subText, 256f, 176f, p)
      }
    }
    return bmp
  }

  fun createMonsterSkinBitmap(veinColorHex: Int): Bitmap {
    val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(14, 8, 10))
    val rng = Mulberry32(veinColorHex)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)

    for (i in 0 until 130) {
      val x = rng.nextFloat() * 256f
      val y = rng.nextFloat() * 256f
      val w = 14f + rng.nextFloat() * 36f
      val h = 2f + rng.nextFloat() * 4f
      p.color = if (i % 3 == 0) Color.argb(108, 58, 16, 20) else Color.argb(140, 28, 18, 22)
      c.save()
      c.translate(x, y)
      c.rotate((rng.nextFloat() - 0.5f) * 26f)
      c.drawRect(-w * 0.5f, -h * 0.5f, w * 0.5f, h * 0.5f, p)
      c.restore()
    }

    p.style = Paint.Style.STROKE
    p.strokeCap = Paint.Cap.ROUND
    for (i in 0 until 24) {
      var vx = rng.nextFloat() * 256f
      var vy = rng.nextFloat() * 256f
      p.color = (veinColorHex and 0xFFFFFF) or ((178 + rng.nextInt(76)) shl 24)
      p.strokeWidth = 1.2f + rng.nextFloat() * 2.2f
      val path = Path().apply { moveTo(vx, vy) }
      for (seg in 0 until 4) {
        vx += (rng.nextFloat() - 0.5f) * 50f
        vy += (rng.nextFloat() - 0.5f) * 50f
        path.lineTo(vx, vy)
      }
      c.drawPath(path, p)
    }
    return bmp
  }

  fun createHumanSkinBitmap(baseColorHex: Int, shadeColorHex: Int): Bitmap {
    val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = RadialGradient(
      64f, 59f, 67f,
      intArrayOf(baseColorHex or (0xFF shl 24), shadeColorHex or (0xFF shl 24), Color.rgb(86, 56, 46)),
      floatArrayOf(0f, 0.72f, 1f),
      Shader.TileMode.CLAMP,
    )
    c.drawRect(0f, 0f, 128f, 128f, p)
    p.shader = null
    val rng = Mulberry32(baseColorHex xor 0x91E)
    for (i in 0 until 220) {
      p.color = if (i % 2 == 0) Color.argb(14, 255, 225, 210) else Color.argb(20, 48, 22, 18)
      c.drawCircle(rng.nextFloat() * 128f, rng.nextFloat() * 128f, 1.1f, p)
    }
    return bmp
  }

  fun createFabricBitmap(baseColorHex: Int, grimeColorHex: Int): Bitmap {
    val bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(baseColorHex or (0xFF shl 24))
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = Color.argb(22, 0, 0, 0)
    for (y in 0 until 192 step 4) c.drawRect(0f, y.toFloat(), 192f, y + 1f, p)
    for (x in 0 until 192 step 4) c.drawRect(x.toFloat(), 0f, x + 1f, 192f, p)
    p.shader = LinearGradient(
      0f, 96f, 0f, 192f,
      Color.TRANSPARENT,
      (grimeColorHex and 0xFFFFFF) or (130 shl 24),
      Shader.TileMode.CLAMP,
    )
    c.drawRect(0f, 96f, 192f, 192f, p)
    p.shader = null
    p.style = Paint.Style.STROKE
    p.color = Color.argb(72, 16, 22, 26)
    p.pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f)
    c.drawRect(12f, 8f, 180f, 184f, p)
    return bmp
  }

  fun createRustedArmorBitmap(): Bitmap {
    val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(24, 31, 38))
    val rng = Mulberry32(0xA44099)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    for (i in 0 until 180) {
      p.color = if (i % 2 == 0) Color.argb(12, 255, 255, 255) else Color.argb(32, 0, 0, 0)
      val x = rng.nextFloat() * 256f
      val y = rng.nextFloat() * 256f
      c.drawRect(x, y, x + 8f + rng.nextFloat() * 24f, y + 1.5f, p)
    }
    p.style = Paint.Style.STROKE
    p.color = Color.rgb(10, 14, 18)
    p.strokeWidth = 5f
    c.drawRect(4f, 4f, 252f, 252f, p)

    p.style = Paint.Style.FILL
    for (r in 0 until 12) {
      val rx = rng.nextFloat() * 256f
      val ry = rng.nextFloat() * 256f
      val rad = 10f + rng.nextFloat() * 24f
      val col = if (r % 3 == 0) Color.argb(165, 92, 10, 14) else Color.argb(140, 114, 48, 16)
      p.shader = RadialGradient(rx, ry, rad, col, Color.TRANSPARENT, Shader.TileMode.CLAMP)
      c.drawCircle(rx, ry, rad, p)
    }
    p.shader = null
    p.color = Color.argb(200, 196, 130, 20)
    c.drawRect(0f, 198f, 256f, 220f, p)
    p.color = Color.rgb(16, 20, 24)
    var hx = -24f
    while (hx < 280f) {
      val path = Path().apply {
        moveTo(hx, 198f)
        lineTo(hx + 18f, 198f)
        lineTo(hx + 6f, 220f)
        lineTo(hx - 12f, 220f)
        close()
      }
      c.drawPath(path, p)
      hx += 36f
    }
    return bmp
  }

  fun createHairBitmap(baseColorHex: Int): Bitmap {
    val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(baseColorHex or (0xFF shl 24))
    val p = Paint()
    for (x in 0 until 128 step 2) {
      p.color = if (x % 4 == 0) Color.argb(14, 255, 255, 255) else Color.argb(52, 0, 0, 0)
      c.drawRect(x.toFloat(), 0f, x + 1f, 128f, p)
    }
    return bmp
  }
}
