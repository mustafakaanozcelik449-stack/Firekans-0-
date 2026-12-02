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
    fleshBaseRgb: Int = Color.rgb(22, 10, 12),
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

    // Deep necrotic bruising, clotted lesions & wet pale fascia patches
    for (i in 0 until 34) {
      val cx = rng.nextFloat() * size
      val cy = rng.nextFloat() * size
      val rad = (28f + rng.nextFloat() * 78f) * sc
      val col = when (i % 3) {
        0 -> Color.argb(145, 7, 3, 5)
        1 -> Color.argb(105, 58, 14, 17)
        else -> Color.argb(72, 68, 52, 48)
      }
      p.shader = RadialGradient(cx, cy, rad, col, Color.TRANSPARENT, Shader.TileMode.CLAMP)
      dc.drawCircle(cx, cy, rad, p)
      hp.shader = RadialGradient(
        cx, cy, rad,
        if (i % 3 == 0) Color.argb(95, 54, 54, 54) else Color.argb(95, 188, 188, 188),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
      )
      hc.drawCircle(cx, cy, rad, hp)
    }
    p.shader = null
    hp.shader = null

    // Torn sinew bundles & wet muscle striations
    for (i in 0 until 420) {
      val x = rng.nextFloat() * size
      val y = rng.nextFloat() * size
      val len = (26f + rng.nextFloat() * 88f) * sc
      val thick = (2.2f + rng.nextFloat() * 5.8f) * sc
      val ang = (rng.nextFloat() - 0.5f) * 26f
      val bright = i % 4 == 0
      p.color = if (bright) Color.argb(105, 78, 22, 24) else Color.argb(150, 32, 10, 13)
      hp.color = if (bright) Color.argb(135, 222, 222, 222) else Color.argb(120, 72, 72, 72)
      dc.save(); dc.translate(x, y); dc.rotate(ang); dc.drawRoundRect(-len * 0.5f, -thick * 0.5f, len * 0.5f, thick * 0.5f, thick, thick, p); dc.restore()
      hc.save(); hc.translate(x, y); hc.rotate(ang); hc.drawRoundRect(-len * 0.5f, -thick * 0.5f, len * 0.5f, thick * 0.5f, thick, thick, hp); hc.restore()
    }

    // Subtle dark-clotted capillaries & sunken bone-scar fissures (no cartoon neon glow)
    val darkVein = Color.rgb(
      ((Color.red(veinColorHex) * 0.35f) + 28f).toInt().coerceIn(0, 140),
      ((Color.green(veinColorHex) * 0.25f) + 8f).toInt().coerceIn(0, 95),
      ((Color.blue(veinColorHex) * 0.28f) + 10f).toInt().coerceIn(0, 105),
    )
    p.style = Paint.Style.STROKE
    p.strokeCap = Paint.Cap.ROUND
    hp.style = Paint.Style.STROKE
    hp.strokeCap = Paint.Cap.ROUND
    for (i in 0 until 58) {
      var vx = rng.nextFloat() * size
      var vy = rng.nextFloat() * size
      val w = (1.3f + rng.nextFloat() * 2.6f) * sc
      p.color = (darkVein and 0xFFFFFF) or ((145 + rng.nextInt(70)) shl 24)
      p.strokeWidth = w
      hp.color = if (i % 4 == 0) Color.argb(210, 40, 40, 40) else Color.argb(190, 232, 232, 232)
      hp.strokeWidth = w * 1.35f
      val path = Path().apply { moveTo(vx, vy) }
      for (seg in 0 until 7) {
        vx += (rng.nextFloat() - 0.5f) * 76f * sc
        vy += (rng.nextFloat() - 0.5f) * 76f * sc
        path.lineTo(vx, vy)
      }
      dc.drawPath(path, p)
      hc.drawPath(path, hp)
    }

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 4.1f)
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

    val bands = 8
    val bandH = size.toFloat() / bands
    for (b in 0 until bands) {
      val y0 = b * bandH
      p.shader = LinearGradient(
        0f, y0, 0f, y0 + bandH,
        intArrayOf(Color.argb(62, 165, 175, 165), Color.TRANSPARENT, Color.argb(175, 0, 0, 0)),
        floatArrayOf(0f, 0.35f, 1f),
        Shader.TileMode.CLAMP,
      )
      dc.drawRect(0f, y0, size.toFloat(), y0 + bandH, p)

      hp.shader = LinearGradient(
        0f, y0, 0f, y0 + bandH,
        intArrayOf(Color.rgb(228, 228, 228), Color.rgb(152, 152, 152), Color.rgb(42, 42, 42)),
        floatArrayOf(0f, 0.65f, 1f),
        Shader.TileMode.CLAMP,
      )
      hc.drawRect(0f, y0, size.toFloat(), y0 + bandH, hp)
    }
    p.shader = null
    hp.shader = null

    val subtleAccent = Color.rgb(
      (Color.red(accentHex) * 0.42f).toInt().coerceIn(0, 120),
      (Color.green(accentHex) * 0.42f).toInt().coerceIn(0, 125),
      (Color.blue(accentHex) * 0.42f).toInt().coerceIn(0, 110),
    )
    for (i in 0 until 320) {
      val px = rng.nextFloat() * size
      val py = rng.nextFloat() * size
      val r = (1.4f + rng.nextFloat() * 4.2f) * sc
      p.color = if (i % 9 == 0) ((subtleAccent and 0xFFFFFF) or (115 shl 24)) else Color.argb(95, 0, 0, 0)
      dc.drawCircle(px, py, r, p)
      hp.color = Color.rgb(66, 66, 66)
      hc.drawCircle(px, py, r, hp)
    }

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 4.2f)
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
    dc.drawColor(Color.rgb(30, 38, 45))
    hc.drawColor(Color.rgb(155, 155, 155))

    val rng = Mulberry32(0xA44099)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val hp = Paint(Paint.ANTI_ALIAS_FLAG)
    val sc = size / 512f

    // Brushed steel micro-scratches & battle gouges
    for (i in 0 until 400) {
      val x = rng.nextFloat() * size
      val y = rng.nextFloat() * size
      val len = (16f + rng.nextFloat() * 72f) * sc
      val bright = i % 3 == 0
      p.color = if (bright) Color.argb(24, 210, 224, 232) else Color.argb(42, 0, 0, 0)
      dc.drawRect(x, y, x + len, y + 2.0f * sc, p)
      hp.color = if (bright) Color.rgb(192, 192, 192) else Color.rgb(104, 104, 104)
      hc.drawRect(x, y, x + len, y + 2.0f * sc, hp)
    }

    // Welded armor panel grooves & rivets
    p.style = Paint.Style.STROKE
    p.color = Color.rgb(11, 15, 18)
    p.strokeWidth = 7f * sc
    dc.drawRect(8f * sc, 8f * sc, size - 8f * sc, size - 8f * sc, p)
    dc.drawLine(0f, size * 0.5f, size.toFloat(), size * 0.5f, p)

    hp.style = Paint.Style.STROKE
    hp.color = Color.rgb(36, 36, 36)
    hp.strokeWidth = 8f * sc
    hc.drawRect(8f * sc, 8f * sc, size - 8f * sc, size - 8f * sc, hp)
    hc.drawLine(0f, size * 0.5f, size.toFloat(), size * 0.5f, hp)

    p.style = Paint.Style.FILL
    hp.style = Paint.Style.FILL
    val step = 64f * sc
    var rx = 32f * sc
    while (rx < size) {
      for (ry in floatArrayOf(24f * sc, size * 0.45f, size * 0.55f, size - 24f * sc)) {
        p.color = Color.rgb(96, 108, 118)
        dc.drawCircle(rx, ry, 5.5f * sc, p)
        hp.color = Color.rgb(245, 245, 245)
        hc.drawCircle(rx, ry, 5.5f * sc, hp)
      }
      rx += step
    }

    // Rust & dried blood patina + downward streaks
    for (r in 0 until 26) {
      val px = rng.nextFloat() * size
      val py = rng.nextFloat() * size
      val rad = (18f + rng.nextFloat() * 52f) * sc
      val col = if (r % 3 == 0) Color.argb(165, 95, 10, 14) else Color.argb(145, 118, 52, 18)
      p.shader = RadialGradient(px, py, rad, col, Color.TRANSPARENT, Shader.TileMode.CLAMP)
      dc.drawCircle(px, py, rad, p)
    }
    p.shader = null

    // Worn industrial hazard band
    val yTop = size * 0.77f
    val yBot = size * 0.86f
    p.color = Color.argb(190, 198, 132, 22)
    dc.drawRect(0f, yTop, size.toFloat(), yBot, p)
    p.color = Color.rgb(18, 22, 26)
    var hx = -48f * sc
    while (hx < size + 48f * sc) {
      val path = Path().apply {
        moveTo(hx, yTop); lineTo(hx + 34f * sc, yTop)
        lineTo(hx + 12f * sc, yBot); lineTo(hx - 22f * sc, yBot); close()
      }
      dc.drawPath(path, p)
      hx += 68f * sc
    }

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 3.8f)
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

    val rng = Mulberry32(baseHex xor accentHex xor 0x77A)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val hp = Paint(Paint.ANTI_ALIAS_FLAG)
    val sc = size / 256f

    // Ripstop kevlar grid weave
    p.color = Color.argb(28, 0, 0, 0)
    hp.color = Color.rgb(104, 104, 104)
    val gStep = (6f * sc).toInt().coerceAtLeast(3)
    for (i in 0 until size step gStep) {
      dc.drawRect(0f, i.toFloat(), size.toFloat(), i + sc, p)
      dc.drawRect(i.toFloat(), 0f, i + sc, size.toFloat(), p)
      hc.drawRect(0f, i.toFloat(), size.toFloat(), i + sc, hp)
      hc.drawRect(i.toFloat(), 0f, i + sc, size.toFloat(), hp)
    }

    // Worn grime smudges & soot marks
    for (i in 0 until 12) {
      val gx = rng.nextFloat() * size
      val gy = rng.nextFloat() * size
      val gr = (16f + rng.nextFloat() * 34f) * sc
      p.shader = RadialGradient(
        gx, gy, gr,
        if (i % 4 == 0) Color.argb(65, 76, 12, 14) else Color.argb(70, 10, 14, 16),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
      )
      dc.drawCircle(gx, gy, gr, p)
    }
    p.shader = null

    // MOLLE webbing + pocket seams + dirt gradient
    p.color = (accentHex and 0xFFFFFF) or (115 shl 24)
    hp.color = Color.rgb(205, 205, 205)
    for (row in 0 until 3) {
      val ry = size * (0.28f + row * 0.14f)
      dc.drawRect(18f * sc, ry, size - 18f * sc, ry + 12f * sc, p)
      hc.drawRect(18f * sc, ry, size - 18f * sc, ry + 12f * sc, hp)
    }

    p.style = Paint.Style.STROKE
    p.color = Color.argb(128, 12, 16, 20)
    p.strokeWidth = 2f * sc
    p.pathEffect = DashPathEffect(floatArrayOf(7f * sc, 5f * sc), 0f)
    dc.drawRect(14f * sc, 12f * sc, size - 14f * sc, size - 12f * sc, p)
    p.pathEffect = null

    p.style = Paint.Style.FILL
    p.shader = LinearGradient(0f, size * 0.52f, 0f, size.toFloat(), Color.TRANSPARENT, Color.argb(125, 10, 14, 16), Shader.TileMode.CLAMP)
    dc.drawRect(0f, size * 0.52f, size.toFloat(), size.toFloat(), p)
    p.shader = null

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 3.0f)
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
    val sc = size / 256f

    // Pale, cold survival-horror skin gradient with deeper periphery shadows
    val paleR = ((Color.red(baseHex) * 0.88f) + 8f).toInt().coerceIn(0, 235)
    val paleG = ((Color.green(baseHex) * 0.86f) + 6f).toInt().coerceIn(0, 225)
    val paleB = ((Color.blue(baseHex) * 0.90f) + 10f).toInt().coerceIn(0, 225)
    val centerCol = Color.rgb(paleR, paleG, paleB)

    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = RadialGradient(
      size * 0.5f, size * 0.45f, size * 0.54f,
      intArrayOf(centerCol, shadeHex or (0xFF shl 24), Color.rgb(74, 46, 38)),
      floatArrayOf(0f, 0.70f, 1f),
      Shader.TileMode.CLAMP,
    )
    dc.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
    p.shader = null

    // Tired bruise/soot smudges on skin
    val rng = Mulberry32(baseHex xor shadeHex)
    for (s in 0 until 6) {
      val sx = size * (0.25f + rng.nextFloat() * 0.5f)
      val sy = size * (0.25f + rng.nextFloat() * 0.5f)
      val sr = (18f + rng.nextFloat() * 26f) * sc
      p.shader = RadialGradient(sx, sy, sr, Color.argb(42, 46, 26, 24), Color.TRANSPARENT, Shader.TileMode.CLAMP)
      dc.drawCircle(sx, sy, sr, p)
    }
    p.shader = null

    hc.drawColor(Color.rgb(128, 128, 128))
    val hp = Paint()
    val poreCount = (450 * sc).toInt().coerceAtMost(900)
    for (i in 0 until poreCount) {
      val x = rng.nextFloat() * size
      val y = rng.nextFloat() * size
      p.color = if (i % 2 == 0) Color.argb(12, 245, 215, 200) else Color.argb(18, 52, 26, 20)
      dc.drawCircle(x, y, 1.3f * sc, p)
      hp.color = if (i % 2 == 0) Color.rgb(138, 138, 138) else Color.rgb(116, 116, 116)
      hc.drawCircle(x, y, 1.3f * sc, hp)
    }

    val nBmp = ProceduralTextures.heightToNormalBitmap(hBmp, 1.6f)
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
