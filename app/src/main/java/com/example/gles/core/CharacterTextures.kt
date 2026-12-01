package com.example.gles.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class MaterialTexPair(
  val diffuse: GlTexture,
  val normal: GlTexture,
)

/**
 * High-resolution procedural diffuse + normal map generators for monsters, NPCs,
 * remote co-op operators, and Saçmalık Modu characters.
 */
object CharacterTextures {

  fun createMonsterSkinPair(
    registry: TextureRegistry,
    veinColorHex: Int,
    fleshBaseRgb: Int = Color.rgb(28, 13, 16),
    size: Int = 512,
    anisotropy: Int = 4,
  ): MaterialTexPair {
    val diff = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val hBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val dc = Canvas(diff)
    val hc = Canvas(hBmp)
    dc.drawColor(fleshBaseRgb)
    hc.drawColor(Color.rgb(122, 122, 122))

    val rng = Mulberry32(veinColorHex xor 0x3F12A7)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val hp = Paint(Paint.ANTI_ALIAS_FLAG)
    val sc = size / 512f

    // Mottled necrotic blotches
    for (i in 0 until 24) {
      val cx = rng.nextFloat() * size
      val cy = rng.nextFloat() * size
      val rad = (34f + rng.nextFloat() * 72f) * sc
      val dark = i % 2 == 0
      p.shader = RadialGradient(
        cx, cy, rad,
        if (dark) Color.argb(120, 8, 4, 6) else Color.argb(95, 72, 22, 26),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
      )
      dc.drawCircle(cx, cy, rad, p)
      hp.shader = RadialGradient(
        cx, cy, rad,
        if (dark) Color.argb(90, 64, 64, 64) else Color.argb(90, 178, 178, 178),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
      )
      hc.drawCircle(cx, cy, rad, hp)
    }
    p.shader = null
    hp.shader = null

    // Layered striated muscle fiber bundles (diffuse + height ridges)
    for (i in 0 until 320) {
      val x = rng.nextFloat() * size
      val y = rng.nextFloat() * size
      val len = (32f + rng.nextFloat() * 88f) * sc
      val thick = (3f + rng.nextFloat() * 7f) * sc
      val ang = (rng.nextFloat() - 0.5f) * 22f
      val bright = i % 3 == 0
      p.color = if (bright) Color.argb(115, 92, 26, 30) else Color.argb(145, 42, 14, 18)
      hp.color = if (bright) Color.argb(120, 215, 215, 215) else Color.argb(120, 78, 78, 78)
      dc.save(); dc.translate(x, y); dc.rotate(ang); dc.drawRoundRect(-len * 0.5f, -thick * 0.5f, len * 0.5f, thick * 0.5f, thick, thick, p); dc.restore()
      hc.save(); hc.translate(x, y); hc.rotate(ang); hc.drawRoundRect(-len * 0.5f, -thick * 0.5f, len * 0.5f, thick * 0.5f, thick, thick, hp); hc.restore()
    }

    // Branching pulsing veins with raised height bump
    p.style = Paint.Style.STROKE
    p.strokeCap = Paint.Cap.ROUND
    hp.style = Paint.Style.STROKE
    hp.strokeCap = Paint.Cap.ROUND
    for (i in 0 until 42) {
      var vx = rng.nextFloat() * size
      var vy = rng.nextFloat() * size
      val w = (2.0f + rng.nextFloat() * 3.6f) * sc
      p.color = (veinColorHex and 0xFFFFFF) or ((185 + rng.nextInt(65)) shl 24)
      p.strokeWidth = w
      hp.color = Color.argb(200, 245, 245, 245)
      hp.strokeWidth = w * 1.4f
      val path = Path().apply { moveTo(vx, vy) }
      for (seg in 0 until 6) {
        vx += (rng.nextFloat() - 0.5f) * 86f * sc
        vy += (rng.nextFloat() - 0.5f) * 86f * sc
        path.lineTo(vx, vy)
      }
      dc.drawPath(path, p)
      hc.drawPath(path, hp)
    }

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 3.6f)
    hBmp.recycle()
    return MaterialTexPair(
      diffuse = registry.track(GlTexture(diff, repeat = true, anisotropyLevel = anisotropy)),
      normal = registry.track(GlTexture(nBmp, repeat = true, anisotropyLevel = anisotropy)),
    )
  }

  fun createChitinPair(
    registry: TextureRegistry,
    baseHex: Int,
    accentHex: Int,
    size: Int = 512,
    anisotropy: Int = 4,
  ): MaterialTexPair {
    val diff = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val hBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val dc = Canvas(diff)
    val hc = Canvas(hBmp)
    dc.drawColor(baseHex or (0xFF shl 24))
    hc.drawColor(Color.rgb(140, 140, 140))

    val rng = Mulberry32(baseHex xor accentHex)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val hp = Paint(Paint.ANTI_ALIAS_FLAG)
    val sc = size / 512f

    // Segmented chitin plate bands
    val bands = 6
    val bandH = size.toFloat() / bands
    for (b in 0 until bands) {
      val y0 = b * bandH
      p.shader = LinearGradient(
        0f, y0, 0f, y0 + bandH,
        intArrayOf(Color.argb(95, 255, 255, 255), Color.TRANSPARENT, Color.argb(150, 0, 0, 0)),
        floatArrayOf(0f, 0.35f, 1f),
        Shader.TileMode.CLAMP,
      )
      dc.drawRect(0f, y0, size.toFloat(), y0 + bandH, p)

      hp.shader = LinearGradient(
        0f, y0, 0f, y0 + bandH,
        intArrayOf(Color.rgb(220, 220, 220), Color.rgb(155, 155, 155), Color.rgb(55, 55, 55)),
        floatArrayOf(0f, 0.65f, 1f),
        Shader.TileMode.CLAMP,
      )
      hc.drawRect(0f, y0, size.toFloat(), y0 + bandH, hp)
    }
    p.shader = null
    hp.shader = null

    // Pore pits & glowing chitin flecks
    for (i in 0 until 260) {
      val px = rng.nextFloat() * size
      val py = rng.nextFloat() * size
      val r = (1.5f + rng.nextFloat() * 4.5f) * sc
      p.color = if (i % 7 == 0) ((accentHex and 0xFFFFFF) or (170 shl 24)) else Color.argb(75, 0, 0, 0)
      dc.drawCircle(px, py, r, p)
      hp.color = Color.rgb(75, 75, 75)
      hc.drawCircle(px, py, r, hp)
    }

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 3.8f)
    hBmp.recycle()
    return MaterialTexPair(
      diffuse = registry.track(GlTexture(diff, repeat = true, anisotropyLevel = anisotropy)),
      normal = registry.track(GlTexture(nBmp, repeat = true, anisotropyLevel = anisotropy)),
    )
  }

  fun createRustedArmorPair(
    registry: TextureRegistry,
    size: Int = 512,
    anisotropy: Int = 4,
  ): MaterialTexPair {
    val diff = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val hBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val dc = Canvas(diff)
    val hc = Canvas(hBmp)
    dc.drawColor(Color.rgb(38, 48, 56))
    hc.drawColor(Color.rgb(155, 155, 155))

    val rng = Mulberry32(0xA44099)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val hp = Paint(Paint.ANTI_ALIAS_FLAG)
    val sc = size / 512f

    // Brushed steel micro-scratches
    for (i in 0 until 320) {
      val x = rng.nextFloat() * size
      val y = rng.nextFloat() * size
      val len = (18f + rng.nextFloat() * 64f) * sc
      val bright = i % 3 == 0
      p.color = if (bright) Color.argb(26, 220, 235, 245) else Color.argb(36, 0, 0, 0)
      dc.drawRect(x, y, x + len, y + 2.2f * sc, p)
      hp.color = if (bright) Color.rgb(190, 190, 190) else Color.rgb(112, 112, 112)
      hc.drawRect(x, y, x + len, y + 2.2f * sc, hp)
    }

    // Welded armor panel grooves & rivets
    p.style = Paint.Style.STROKE
    p.color = Color.rgb(14, 18, 22)
    p.strokeWidth = 7f * sc
    dc.drawRect(8f * sc, 8f * sc, size - 8f * sc, size - 8f * sc, p)
    dc.drawLine(0f, size * 0.5f, size.toFloat(), size * 0.5f, p)

    hp.style = Paint.Style.STROKE
    hp.color = Color.rgb(38, 38, 38)
    hp.strokeWidth = 8f * sc
    hc.drawRect(8f * sc, 8f * sc, size - 8f * sc, size - 8f * sc, hp)
    hc.drawLine(0f, size * 0.5f, size.toFloat(), size * 0.5f, hp)

    p.style = Paint.Style.FILL
    hp.style = Paint.Style.FILL
    val step = 64f * sc
    var rx = 32f * sc
    while (rx < size) {
      for (ry in floatArrayOf(24f * sc, size * 0.45f, size * 0.55f, size - 24f * sc)) {
        p.color = Color.rgb(108, 122, 134)
        dc.drawCircle(rx, ry, 5.5f * sc, p)
        hp.color = Color.rgb(245, 245, 245)
        hc.drawCircle(rx, ry, 5.5f * sc, hp)
      }
      rx += step
    }

    // Rust & dried blood patina
    for (r in 0 until 20) {
      val px = rng.nextFloat() * size
      val py = rng.nextFloat() * size
      val rad = (20f + rng.nextFloat() * 48f) * sc
      val col = if (r % 3 == 0) Color.argb(155, 118, 14, 18) else Color.argb(135, 135, 62, 22)
      p.shader = RadialGradient(px, py, rad, col, Color.TRANSPARENT, Shader.TileMode.CLAMP)
      dc.drawCircle(px, py, rad, p)
    }
    p.shader = null

    // Caution hazard band
    val yTop = size * 0.77f
    val yBot = size * 0.86f
    p.color = Color.argb(220, 224, 152, 28)
    dc.drawRect(0f, yTop, size.toFloat(), yBot, p)
    p.color = Color.rgb(20, 25, 30)
    var hx = -48f * sc
    while (hx < size + 48f * sc) {
      val path = Path().apply {
        moveTo(hx, yTop); lineTo(hx + 34f * sc, yTop)
        lineTo(hx + 12f * sc, yBot); lineTo(hx - 22f * sc, yBot); close()
      }
      dc.drawPath(path, p)
      hx += 68f * sc
    }

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 3.6f)
    hBmp.recycle()
    return MaterialTexPair(
      diffuse = registry.track(GlTexture(diff, repeat = true, anisotropyLevel = anisotropy)),
      normal = registry.track(GlTexture(nBmp, repeat = true, anisotropyLevel = anisotropy)),
    )
  }

  fun createTacticalSuitPair(
    registry: TextureRegistry,
    baseHex: Int,
    accentHex: Int,
    size: Int = 256,
    anisotropy: Int = 4,
  ): MaterialTexPair {
    val diff = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val hBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val dc = Canvas(diff)
    val hc = Canvas(hBmp)
    dc.drawColor(baseHex or (0xFF shl 24))
    hc.drawColor(Color.rgb(128, 128, 128))

    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val hp = Paint(Paint.ANTI_ALIAS_FLAG)
    val sc = size / 256f

    // Ripstop kevlar grid weave
    p.color = Color.argb(24, 0, 0, 0)
    hp.color = Color.rgb(108, 108, 108)
    val gStep = (6f * sc).toInt().coerceAtLeast(3)
    for (i in 0 until size step gStep) {
      dc.drawRect(0f, i.toFloat(), size.toFloat(), i + sc, p)
      dc.drawRect(i.toFloat(), 0f, i + sc, size.toFloat(), p)
      hc.drawRect(0f, i.toFloat(), size.toFloat(), i + sc, hp)
      hc.drawRect(i.toFloat(), 0f, i + sc, size.toFloat(), hp)
    }

    // MOLLE webbing + pocket seams + dirt gradient
    p.color = (accentHex and 0xFFFFFF) or (115 shl 24)
    hp.color = Color.rgb(205, 205, 205)
    for (row in 0 until 3) {
      val ry = size * (0.28f + row * 0.14f)
      dc.drawRect(18f * sc, ry, size - 18f * sc, ry + 12f * sc, p)
      hc.drawRect(18f * sc, ry, size - 18f * sc, ry + 12f * sc, hp)
    }

    p.style = Paint.Style.STROKE
    p.color = Color.argb(120, 12, 16, 20)
    p.strokeWidth = 2f * sc
    p.pathEffect = DashPathEffect(floatArrayOf(7f * sc, 5f * sc), 0f)
    dc.drawRect(14f * sc, 12f * sc, size - 14f * sc, size - 12f * sc, p)
    p.pathEffect = null

    p.style = Paint.Style.FILL
    p.shader = LinearGradient(0f, size * 0.55f, 0f, size.toFloat(), Color.TRANSPARENT, Color.argb(110, 12, 16, 18), Shader.TileMode.CLAMP)
    dc.drawRect(0f, size * 0.55f, size.toFloat(), size.toFloat(), p)
    p.shader = null

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 2.8f)
    hBmp.recycle()
    return MaterialTexPair(
      diffuse = registry.track(GlTexture(diff, repeat = true, anisotropyLevel = anisotropy)),
      normal = registry.track(GlTexture(nBmp, repeat = true, anisotropyLevel = anisotropy)),
    )
  }

  fun createDetailedSkinPair(
    registry: TextureRegistry,
    baseHex: Int,
    shadeHex: Int,
    size: Int = 256,
  ): MaterialTexPair {
    val diff = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val hBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val dc = Canvas(diff)
    val hc = Canvas(hBmp)

    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = RadialGradient(
      size * 0.5f, size * 0.46f, size * 0.56f,
      intArrayOf(baseHex or (0xFF shl 24), shadeHex or (0xFF shl 24), Color.rgb(95, 58, 45)),
      floatArrayOf(0f, 0.72f, 1f),
      Shader.TileMode.CLAMP,
    )
    dc.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
    p.shader = null

    hc.drawColor(Color.rgb(128, 128, 128))
    val rng = Mulberry32(baseHex xor shadeHex)
    val hp = Paint()
    for (i in 0 until 450) {
      val x = rng.nextFloat() * size
      val y = rng.nextFloat() * size
      p.color = if (i % 2 == 0) Color.argb(12, 255, 220, 200) else Color.argb(16, 65, 32, 24)
      dc.drawCircle(x, y, 1.4f, p)
      hp.color = if (i % 2 == 0) Color.rgb(138, 138, 138) else Color.rgb(118, 118, 118)
      hc.drawCircle(x, y, 1.4f, hp)
    }

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 1.4f)
    hBmp.recycle()
    return MaterialTexPair(
      diffuse = registry.track(GlTexture(diff, repeat = false, anisotropyLevel = 2)),
      normal = registry.track(GlTexture(nBmp, repeat = false, anisotropyLevel = 2)),
    )
  }

  fun createWoodBarkPair(
    registry: TextureRegistry,
    baseHex: Int = 0x7c4a21,
    size: Int = 256,
  ): MaterialTexPair {
    val diff = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val hBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val dc = Canvas(diff)
    val hc = Canvas(hBmp)
    dc.drawColor(baseHex or (0xFF shl 24))
    hc.drawColor(Color.rgb(140, 140, 140))

    val rng = Mulberry32(baseHex)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val hp = Paint(Paint.ANTI_ALIAS_FLAG)
    p.style = Paint.Style.STROKE
    hp.style = Paint.Style.STROKE
    for (i in 0 until 54) {
      val x = rng.nextFloat() * size
      p.color = if (i % 3 == 0) Color.argb(95, 42, 22, 8) else Color.argb(70, 168, 116, 68)
      p.strokeWidth = 2f + rng.nextFloat() * 4f
      hp.color = if (i % 3 == 0) Color.rgb(70, 70, 70) else Color.rgb(195, 195, 195)
      hp.strokeWidth = p.strokeWidth
      val path = Path().apply {
        moveTo(x, 0f)
        quadTo(x + (rng.nextFloat() - 0.5f) * 18f, size * 0.5f, x + (rng.nextFloat() - 0.5f) * 10f, size.toFloat())
      }
      dc.drawPath(path, p)
      hc.drawPath(path, hp)
    }

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 3.0f)
    hBmp.recycle()
    return MaterialTexPair(
      diffuse = registry.track(GlTexture(diff, repeat = true, anisotropyLevel = 4)),
      normal = registry.track(GlTexture(nBmp, repeat = true, anisotropyLevel = 4)),
    )
  }

  fun createCactusPair(registry: TextureRegistry, size: Int = 256): MaterialTexPair {
    val diff = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val hBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val dc = Canvas(diff)
    val hc = Canvas(hBmp)
    dc.drawColor(Color.rgb(46, 125, 50))
    hc.drawColor(Color.rgb(128, 128, 128))

    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val hp = Paint(Paint.ANTI_ALIAS_FLAG)
    val ribs = 12
    val rw = size.toFloat() / ribs
    for (r in 0 until ribs) {
      val rx = r * rw
      p.shader = LinearGradient(
        rx, 0f, rx + rw, 0f,
        intArrayOf(Color.rgb(26, 86, 32), Color.rgb(86, 178, 78), Color.rgb(26, 86, 32)),
        null, Shader.TileMode.CLAMP,
      )
      dc.drawRect(rx, 0f, rx + rw, size.toFloat(), p)
      hp.shader = LinearGradient(
        rx, 0f, rx + rw, 0f,
        intArrayOf(Color.rgb(60, 60, 60), Color.rgb(235, 235, 235), Color.rgb(60, 60, 60)),
        null, Shader.TileMode.CLAMP,
      )
      hc.drawRect(rx, 0f, rx + rw, size.toFloat(), hp)
      p.shader = null
      hp.shader = null
      // Spine tufts along crest
      p.color = Color.rgb(236, 230, 195)
      for (y in 18 until size step 32) {
        dc.drawCircle(rx + rw * 0.5f, y.toFloat(), 2.2f, p)
      }
    }

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 3.2f)
    hBmp.recycle()
    return MaterialTexPair(
      diffuse = registry.track(GlTexture(diff, repeat = true, anisotropyLevel = 2)),
      normal = registry.track(GlTexture(nBmp, repeat = true, anisotropyLevel = 2)),
    )
  }

  fun createWingMembraneBitmap(accentHex: Int, size: Int = 256): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(212, 238, 244))
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 2.6f
      color = (accentHex and 0xFFFFFF) or (190 shl 24)
    }
    for (i in 0 until 8) {
      val y = size * (0.12f + i * 0.11f)
      c.drawLine(0f, size * 0.5f, size.toFloat(), y, p)
    }
    p.strokeWidth = 1.4f
    p.color = Color.argb(120, 40, 70, 80)
    for (x in 32 until size step 32) {
      c.drawLine(x.toFloat(), 16f, x + 12f, size - 16f, p)
    }
    return bmp
  }
}
