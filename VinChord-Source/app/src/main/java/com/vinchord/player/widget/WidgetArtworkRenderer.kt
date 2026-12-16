package com.vinchord.player.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.net.Uri
import androidx.palette.graphics.Palette
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal data class WidgetPalette(
    val accentPillBg: Int,
    val accentPillIcon: Int,
    val primaryText: Int,
    val secondaryText: Int,
    val tertiaryText: Int,
    val cardFill: Int,
    val cardBorder: Int
)

internal object WidgetArtworkRenderer {

    @Volatile
    private var cachedVinylTexture: Bitmap? = null

    /**
     * Generates and caches VinChord's authentic in-app 180g pressed-black LP vinyl texture
     * (matching `VinylDiscBitmapCache` in `VinylDiscBitmapRenderer.kt`): multi-band pressed PVC
     * tonal gradient, 128 dual-bevel micro-grooves, mastered inter-track silence rings, organic
     * specular groove arcs, fine PVC grain, glossy dead-wax run-out groove, and thick 180g outer lip.
     */
    private fun getOrCreateVinylTexture(sizePx: Int = 420): Bitmap {
        cachedVinylTexture?.takeIf { !it.isRecycled }?.let { return it }
        synchronized(this) {
            cachedVinylTexture?.takeIf { !it.isRecycled }?.let { return it }
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val cx = sizePx * 0.5f
            val cy = sizePx * 0.5f
            val radius = sizePx * 0.49f

            // 1. Pressed-black 180g PVC radial base with realistic tonal track-band depth
            val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, radius,
                    intArrayOf(
                        0xFF14151B.toInt(),
                        0xFF08090C.toInt(),
                        0xFF161820.toInt(),
                        0xFF0A0B0F.toInt(),
                        0xFF191B24.toInt(),
                        0xFF07080B.toInt(),
                        0xFF2B2E3A.toInt()
                    ),
                    floatArrayOf(0f, 0.38f, 0.56f, 0.72f, 0.87f, 0.965f, 1.0f),
                    Shader.TileMode.CLAMP
                )
            }
            c.drawCircle(cx, cy, radius, basePaint)

            // 2. 128 dual-bevel micro-grooves with mastered LP inter-track silence bands
            val rng = Random(42L)
            val ridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
            val troughPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 0.95f
            }
            val silenceBands = listOf(0.545f..0.560f, 0.695f..0.710f, 0.842f..0.856f)
            val grooveCount = 128
            for (i in 0 until grooveCount) {
                val frac = 0.415f + (i.toFloat() / grooveCount) * 0.548f
                val r = radius * frac
                if (silenceBands.any { frac in it }) {
                    troughPaint.color = Color.argb(122, 4, 5, 8)
                    c.drawCircle(cx, cy, r, troughPaint)
                } else {
                    val troughAlpha = 46 + rng.nextInt(40)
                    troughPaint.color = Color.argb(troughAlpha, 0, 0, 0)
                    c.drawCircle(cx, cy, r - 0.65f, troughPaint)

                    val modulation = (sin(i * 0.55) * 0.5 + 0.5).toFloat()
                    val ridgeAlpha = (12 + rng.nextInt(16) + (modulation * 14f).toInt()).coerceAtMost(46)
                    ridgePaint.color = Color.argb(ridgeAlpha, 238, 242, 255)
                    ridgePaint.strokeWidth = 0.7f + modulation * 0.3f
                    c.drawCircle(cx, cy, r, ridgePaint)
                }
            }

            // Glossy sheen rings along inter-track silence band edges
            ridgePaint.strokeWidth = 1.1f
            for (band in silenceBands) {
                ridgePaint.color = Color.argb(26, 255, 255, 255)
                c.drawCircle(cx, cy, radius * band.start, ridgePaint)
                ridgePaint.color = Color.argb(20, 255, 255, 255)
                c.drawCircle(cx, cy, radius * band.endInclusive, ridgePaint)
            }

            // 3. Organic micro-groove specular arcs
            val arcRect = RectF()
            for (k in 0 until 36) {
                val r = radius * (0.42f + rng.nextFloat() * 0.53f)
                arcRect.set(cx - r, cy - r, cx + r, cy + r)
                val startDeg = rng.nextFloat() * 360f
                val sweepDeg = 8f + rng.nextFloat() * 20f
                ridgePaint.color = Color.argb(14 + rng.nextInt(20), 255, 255, 255)
                ridgePaint.strokeWidth = 0.9f
                c.drawArc(arcRect, startDeg, sweepDeg, false, ridgePaint)
            }

            // 4. Fine analog PVC micro-grain
            val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (g in 0 until 220) {
                val a = rng.nextDouble() * Math.PI * 2.0
                val rr = radius * (0.40f + rng.nextFloat() * 0.56f)
                val gx = cx + (cos(a) * rr).toFloat()
                val gy = cy + (sin(a) * rr).toFloat()
                grainPaint.color = Color.argb(8 + rng.nextInt(12), 255, 255, 255)
                c.drawCircle(gx, gy, 0.55f + rng.nextFloat() * 0.4f, grainPaint)
            }

            // 5. Glossy dead-wax run-out zone + locked run-out groove
            ridgePaint.color = Color.argb(38, 255, 255, 255)
            ridgePaint.strokeWidth = 1.6f
            c.drawCircle(cx, cy, radius * 0.405f, ridgePaint)
            ridgePaint.color = Color.argb(26, 255, 255, 255)
            ridgePaint.strokeWidth = 0.9f
            c.drawCircle(cx, cy, radius * 0.376f, ridgePaint)

            // 6. Thick 180g beveled outer PVC lip
            ridgePaint.color = Color.argb(72, 255, 255, 255)
            ridgePaint.strokeWidth = 1.6f
            c.drawCircle(cx, cy, radius - 1.0f, ridgePaint)
            troughPaint.color = Color.argb(150, 0, 0, 0)
            troughPaint.strokeWidth = 2.0f
            c.drawCircle(cx, cy, radius - 2.8f, troughPaint)
            ridgePaint.color = Color.argb(30, 255, 255, 255)
            ridgePaint.strokeWidth = 1.0f
            c.drawCircle(cx, cy, radius * 0.968f, ridgePaint)

            cachedVinylTexture = bmp
            return bmp
        }
    }

    fun loadScaledArtwork(context: Context, uriStr: String, targetSizePx: Int = 360): Bitmap? {
        if (uriStr.isBlank()) return null
        return runCatching {
            val uri = Uri.parse(uriStr)
            when {
                uri.scheme.equals("http", ignoreCase = true) ||
                    uri.scheme.equals("https", ignoreCase = true) -> null
                uri.scheme.isNullOrBlank() || uri.scheme.equals("file", ignoreCase = true) -> {
                    val path = if (uri.scheme.equals("file", ignoreCase = true)) uri.path else uriStr
                    if (path.isNullOrBlank()) return null
                    val file = File(path)
                    if (!file.exists() || !file.canRead()) return null
                    decodeFileScaled(file.absolutePath, targetSizePx)
                }
                else -> {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, bounds)
                    }
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
                    val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, targetSizePx)
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, opts)
                    }
                }
            }
        }.getOrNull()
    }

    private fun decodeFileScaled(path: String, targetSizePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, targetSizePx)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun computeInSampleSize(width: Int, height: Int, target: Int): Int {
        var sample = 1
        while (width / sample > target * 2 && height / sample > target * 2) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    fun extractPalette(artBitmap: Bitmap?, isDark: Boolean): WidgetPalette {
        val defaultLightAccent = Color.parseColor("#8E3E1F")
        val defaultDarkAccent = Color.parseColor("#E6A06C")

        val chosen = if (artBitmap != null) {
            val palette = runCatching {
                Palette.from(artBitmap)
                    .maximumColorCount(12)
                    .resizeBitmapArea(64 * 64)
                    .generate()
            }.getOrNull()
            if (isDark) {
                palette?.getLightVibrantColor(0)?.takeIf { it != 0 }
                    ?: palette?.getVibrantColor(0)?.takeIf { it != 0 }
                    ?: palette?.getLightMutedColor(0)?.takeIf { it != 0 }
                    ?: defaultDarkAccent
            } else {
                palette?.getDarkVibrantColor(0)?.takeIf { it != 0 }
                    ?: palette?.getVibrantColor(0)?.takeIf { it != 0 }
                    ?: palette?.getDarkMutedColor(0)?.takeIf { it != 0 }
                    ?: defaultLightAccent
            }
        } else {
            if (isDark) defaultDarkAccent else defaultLightAccent
        }

        val hsl = FloatArray(3)
        colorToHsl(chosen, hsl)
        val tunedAccent = if (isDark) {
            hsl[1] = hsl[1].coerceIn(0.28f, 0.72f)
            hsl[2] = hsl[2].coerceIn(0.66f, 0.80f)
            hslToColor(hsl)
        } else {
            hsl[1] = hsl[1].coerceIn(0.26f, 0.68f)
            hsl[2] = hsl[2].coerceIn(0.26f, 0.42f)
            hslToColor(hsl)
        }

        return if (isDark) {
            WidgetPalette(
                accentPillBg = tunedAccent,
                accentPillIcon = Color.parseColor("#141518"),
                primaryText = Color.parseColor("#F4F1EA"),
                secondaryText = Color.argb(165, 244, 241, 234),
                tertiaryText = Color.argb(110, 244, 241, 234),
                cardFill = Color.parseColor("#17171A"),
                cardBorder = Color.argb(26, 255, 255, 255)
            )
        } else {
            WidgetPalette(
                accentPillBg = tunedAccent,
                accentPillIcon = Color.parseColor("#FAF8F4"),
                primaryText = Color.parseColor("#161514"),
                secondaryText = Color.argb(150, 22, 21, 20),
                tertiaryText = Color.argb(100, 22, 21, 20),
                cardFill = Color.parseColor("#F7F5F0"),
                cardBorder = Color.argb(20, 22, 21, 20)
            )
        }
    }

    /**
     * Pure opaque minimal floating card with toned-down architectural corners and soft floating
     * drop shadow. Supports optional gallery inset frame (Editorial Plaque) or studio index
     * hairlines (Studio Index) so typography-only widgets have unmistakable visual identity.
     */
    fun renderFloatingCard(
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
        palette: WidgetPalette,
        isDark: Boolean,
        leftInsetPx: Float = 8f,
        topInsetPx: Float = 6f,
        rightInsetPx: Float = 8f,
        bottomInsetPx: Float = 12f,
        galleryInsetFrame: Boolean = false,
        studioIndexHairlines: Boolean = false
    ): Bitmap {
        val w = widthPx.coerceAtLeast(120)
        val h = heightPx.coerceAtLeast(72)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cardRect = RectF(leftInsetPx, topInsetPx, w - rightInsetPx, h - bottomInsetPx)

        drawCardShadowAndBase(canvas, cardRect, radiusPx, palette.cardFill, isDark, bottomInsetPx)

        if (galleryInsetFrame) {
            val inset = 6.5f
            val innerRect = RectF(
                cardRect.left + inset,
                cardRect.top + inset,
                cardRect.right - inset,
                cardRect.bottom - inset
            )
            val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.0f
                color = if (isDark) Color.argb(34, 244, 241, 234) else Color.argb(28, 22, 21, 20)
            }
            canvas.drawRoundRect(innerRect, max(4f, radiusPx - 5f), max(4f, radiusPx - 5f), framePaint)
        }

        if (studioIndexHairlines) {
            val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.4f
                color = palette.accentPillBg
            }
            // Subtle architectural left & right vertical index bars
            val barInsetX = 11f
            val barPadY = cardRect.height() * 0.28f
            canvas.drawLine(cardRect.left + barInsetX, cardRect.top + barPadY, cardRect.left + barInsetX, cardRect.bottom - barPadY, rulePaint)
            canvas.drawLine(cardRect.right - barInsetX, cardRect.top + barPadY, cardRect.right - barInsetX, cardRect.bottom - barPadY, rulePaint)
        }

        drawCardBorder(canvas, cardRect, radiusPx, palette.cardBorder)
        return out
    }

    /**
     * Seamless 2x2 (scalable up to 4x4) Top-Pocket Disc Card:
     * Composites the printed disc cleanly inside the card's exact top boundary with a tight,
     * crisp contact shadow (zero muddy halo) and realistic metallic polycarbonate hub.
     * Static position — zero jarring slide animations on play/pause.
     */
    fun renderPocketDiscCard(
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
        palette: WidgetPalette,
        isDark: Boolean,
        artBitmap: Bitmap?
    ): Bitmap {
        val w = widthPx.coerceAtLeast(180)
        val h = heightPx.coerceAtLeast(180)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cardRect = RectF(8f, 6f, w - 8f, h - 12f)

        drawCardShadowAndBase(canvas, cardRect, radiusPx, palette.cardFill, isDark, 12f)

        val clip = Path().apply { addRoundRect(cardRect, radiusPx, radiusPx, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)

        val discRadius = min(cardRect.width() * 0.39f, cardRect.height() * 0.38f)
        val cx = cardRect.centerX()
        val cy = cardRect.top + discRadius * 0.14f

        // Crisp tight contact shadow directly under the disc rim (no wide grey smudge halo)
        val contactShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (isDark) 115 else 52, 0, 0, 0)
            maskFilter = BlurMaskFilter(max(3.5f, discRadius * 0.055f), BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawCircle(cx, cy + max(2.5f, discRadius * 0.03f), discRadius * 1.005f, contactShadow)

        // Crisp printed album-art disc
        if (artBitmap != null) {
            val discShader = BitmapShader(artBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val matrix = Matrix()
            val diameter = discRadius * 2f
            val scale = max(diameter / artBitmap.width.toFloat(), diameter / artBitmap.height.toFloat())
            matrix.setScale(scale, scale)
            matrix.postTranslate(cx - (artBitmap.width * scale) / 2f, cy - (artBitmap.height * scale) / 2f)
            discShader.setLocalMatrix(matrix)
            canvas.drawCircle(cx, cy, discRadius, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = discShader })
        } else {
            val fallbackGrad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, discRadius,
                    intArrayOf(Color.parseColor("#2A2B32"), Color.parseColor("#141519")),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, discRadius, fallbackGrad)
        }

        // Subtle polycarbonate specular sheen + crisp outer bevel rim
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = SweepGradient(
                cx, cy,
                intArrayOf(
                    Color.argb(34, 255, 255, 255), Color.TRANSPARENT, Color.TRANSPARENT,
                    Color.argb(26, 255, 255, 255), Color.TRANSPARENT, Color.argb(34, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.12f, 0.45f, 0.56f, 0.72f, 1f)
            )
        }
        canvas.drawCircle(cx, cy, discRadius, sheenPaint)

        val outerRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = Color.argb(65, 255, 255, 255)
        }
        canvas.drawCircle(cx, cy, discRadius - 0.6f, outerRim)

        // Realistic multi-ring brushed-silver & iridescent polycarbonate center hub
        val hubOuter = discRadius * 0.34f
        val hubClamp = discRadius * 0.27f
        val hubRing = discRadius * 0.19f
        val hubHole = discRadius * 0.145f

        val holoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = SweepGradient(
                cx, cy,
                intArrayOf(
                    Color.argb(220, 214, 186, 134),
                    Color.argb(225, 162, 178, 212),
                    Color.argb(232, 224, 226, 232),
                    Color.argb(215, 182, 166, 140),
                    Color.argb(220, 214, 186, 134)
                ),
                null
            )
        }
        canvas.drawCircle(cx, cy, hubOuter, holoPaint)

        val clampPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - hubClamp, cy - hubClamp, cx + hubClamp, cy + hubClamp,
                intArrayOf(Color.parseColor("#CFD2DA"), Color.parseColor("#8F94A0"), Color.parseColor("#E3E5EC")),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, hubClamp, clampPaint)

        val hubStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
            color = Color.argb(120, 20, 22, 28)
        }
        canvas.drawCircle(cx, cy, hubOuter, hubStroke)
        canvas.drawCircle(cx, cy, hubRing, hubStroke)

        // Crisp center cutout showing the card's matte surface underneath
        canvas.drawCircle(cx, cy, hubHole, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.cardFill })
        canvas.drawCircle(cx, cy, hubHole, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = Color.argb(if (isDark) 70 else 45, 0, 0, 0)
        })

        canvas.restore()
        drawCardBorder(canvas, cardRect, radiusPx, palette.cardBorder)
        return out
    }

    /**
     * Seamless 4x2 (scalable up to 4x4) Split Gatefold Card:
     * Matches the chosen editorial gatefold architecture — matte embossed-groove left paper half,
     * authentic in-app 180g grooved vinyl peeking out cleanly from the sleeve spine, and a
     * full-bleed edge-to-edge album cover flush with the card's right/top/bottom corners.
     * Static position — zero ugly slide animations on play/pause.
     */
    fun renderSplitGatefoldCard(
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
        palette: WidgetPalette,
        isDark: Boolean,
        artBitmap: Bitmap?
    ): Bitmap {
        val w = widthPx.coerceAtLeast(240)
        val h = heightPx.coerceAtLeast(120)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cardRect = RectF(8f, 6f, w - 8f, h - 12f)

        drawCardShadowAndBase(canvas, cardRect, radiusPx, palette.cardFill, isDark, 12f)

        val clip = Path().apply { addRoundRect(cardRect, radiusPx, radiusPx, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)

        // 1. Subtle embossed concentric groove arcs on the left matte paper panel
        val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
            color = if (isDark) Color.argb(14, 255, 255, 255) else Color.argb(13, 22, 21, 20)
        }
        val sleeveW = min(cardRect.height(), cardRect.width() * 0.43f)
        val sleeveLeft = cardRect.right - sleeveW
        val discCy = cardRect.centerY()
        val discR = cardRect.height() * 0.46f
        val discCx = sleeveLeft - discR * 0.04f

        var r = discR + 10f
        val maxR = cardRect.width() * 0.72f
        while (r < maxR) {
            canvas.drawCircle(discCx, discCy, r, groovePaint)
            r += 11f
        }

        // 2. Authentic in-app 180g grooved vinyl disc peeking from behind the sleeve spine
        drawRealisticVinylPlatter(canvas, discCx, discCy, discR, artBitmap, includeShadow = true)

        // 3. Soft vertical fold shadow cast by the right sleeve onto the vinyl
        val foldShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                sleeveLeft - 14f, discCy, sleeveLeft + 1f, discCy,
                Color.TRANSPARENT,
                Color.argb(if (isDark) 140 else 95, 0, 0, 0),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(sleeveLeft - 14f, cardRect.top, sleeveLeft + 1f, cardRect.bottom, foldShadow)

        // 4. Full-bleed edge-to-edge album cover flush with the card's top, right, and bottom
        val sleeveRect = RectF(sleeveLeft, cardRect.top, cardRect.right, cardRect.bottom)
        drawFullBleedCover(canvas, sleeveRect, artBitmap)

        // Subtle thumb-notch semicircular cutout at the sleeve's left center edge (classic LP gatefold)
        val notchR = cardRect.height() * 0.055f
        canvas.drawCircle(sleeveLeft, discCy, notchR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(185, 8, 9, 12) })

        canvas.restore()
        drawCardBorder(canvas, cardRect, radiusPx, palette.cardBorder)
        return out
    }

    /**
     * Seamless 4x2 (scalable up to 4x4) Live Lyrics Floating Card:
     * Places the authentic in-app 180g grooved vinyl disc tucked behind the top-left corner of
     * the floating card with GUARANTEED canvas clearance so the circular disc arc is 100%
     * intact and NEVER clipped flat at the top or left edge.
     */
    fun renderLiveLyricsCard(
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
        palette: WidgetPalette,
        isDark: Boolean,
        artBitmap: Bitmap?
    ): Bitmap {
        val w = widthPx.coerceAtLeast(240)
        val h = heightPx.coerceAtLeast(150)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Guarantee full unclipped circular disc geometry inside bitmap bounds
        val shadowMargin = 7f
        val discR = (min(w, h) * 0.21f).coerceIn(30f, 58f)
        val discCx = shadowMargin + discR
        val discCy = shadowMargin + discR

        drawRealisticVinylPlatter(canvas, discCx, discCy, discR, artBitmap, includeShadow = true)

        val cardLeft = shadowMargin + discR * 0.72f
        val cardTop = shadowMargin + discR * 0.68f
        val cardRect = RectF(cardLeft, cardTop, w - 10f, h - 14f)

        drawCardShadowAndBase(canvas, cardRect, radiusPx, palette.cardFill, isDark, 14f)
        drawCardBorder(canvas, cardRect, radiusPx, palette.cardBorder)
        return out
    }

    /**
     * Renders a standalone circular authentic in-app 180g grooved vinyl platter with album-art
     * center label and soft floating shadow (for 4x1 Overhang Disc).
     */
    /**
     * Seamless 4x1 Overhang Disc Card where the authentic in-app 180g grooved vinyl disc spans the
     * full vertical height and literally forms the entire left edge of the widget (no card peeking
     * behind the left side of the disc).
     */
    fun renderOverhangDiscCard(
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
        palette: WidgetPalette,
        isDark: Boolean,
        artBitmap: Bitmap?
    ): Bitmap {
        val w = widthPx.coerceAtLeast(220)
        val h = heightPx.coerceAtLeast(80)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val discR = (h - 12f) * 0.485f
        val discCx = discR + 6f
        val discCy = h * 0.5f - 1.5f

        val cardHeight = discR * 1.68f
        val cardTop = (discCy - cardHeight * 0.5f).coerceAtLeast(6f)
        val cardBottom = (cardTop + cardHeight).coerceAtMost(h - 11f)
        // Card begins at the disc's vertical centerline so the vinyl completely forms the left edge
        val cardRect = RectF(discCx, cardTop, w - 9f, cardBottom)

        drawCardShadowAndBase(canvas, cardRect, radiusPx, palette.cardFill, isDark, 11f)
        drawCardBorder(canvas, cardRect, radiusPx, palette.cardBorder)

        // Draw authentic in-app 180g grooved vinyl ON TOP forming the full left edge
        drawRealisticVinylPlatter(canvas, discCx, discCy, discR, artBitmap, includeShadow = true)
        return out
    }

    fun renderVinylPlatterBitmap(sizePx: Int, artBitmap: Bitmap?): Bitmap {
        val s = sizePx.coerceAtLeast(96)
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val r = s * 0.43f
        drawRealisticVinylPlatter(canvas, s / 2f, s / 2f - s * 0.02f, r, artBitmap, includeShadow = true)
        return out
    }

    /**
     * Renders a crisp rounded square album sleeve with floating shadow (for 4x1 Floating Sleeve Bar
     * and 4x2 Live Lyrics thumbnail).
     */
    fun renderRoundedSleeveBitmap(sizePx: Int, cornerRadiusRatio: Float, artBitmap: Bitmap?, withShadow: Boolean = true): Bitmap {
        val s = sizePx.coerceAtLeast(64)
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val pad = if (withShadow) s * 0.08f else 0f
        val rect = RectF(pad, pad * 0.65f, s - pad, s - pad * 1.25f)
        val corner = rect.width() * cornerRadiusRatio

        if (withShadow) {
            val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(60, 0, 0, 0)
                maskFilter = BlurMaskFilter(max(3.5f, pad * 0.8f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawRoundRect(
                RectF(rect.left, rect.top + pad * 0.4f, rect.right, rect.bottom + pad * 0.4f),
                corner, corner, shadow
            )
        }

        drawRoundedCover(canvas, rect, corner, artBitmap)
        return out
    }

    /**
     * Renders the 4x4 Collector's Showcase hero stage: crisp floating album sleeve + static
     * authentic in-app 180g grooved vinyl peeking to the right (zero slide animation).
     */
    fun renderCollectorSleeveAndVinyl(widthPx: Int, heightPx: Int, artBitmap: Bitmap?): Bitmap {
        val w = widthPx.coerceAtLeast(240)
        val h = heightPx.coerceAtLeast(160)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val sleeveSize = min(h * 0.86f, w * 0.56f)
        val peekRatio = 0.42f
        val totalSpan = sleeveSize + sleeveSize * peekRatio
        val sleeveLeft = (w - totalSpan) / 2f
        val sleeveTop = (h - sleeveSize) / 2f
        val sleeveRect = RectF(sleeveLeft, sleeveTop, sleeveLeft + sleeveSize, sleeveTop + sleeveSize)

        val discR = sleeveSize * 0.465f
        val discCx = sleeveRect.right + sleeveSize * peekRatio - discR
        drawRealisticVinylPlatter(canvas, discCx, h / 2f, discR, artBitmap, includeShadow = true)

        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(72, 0, 0, 0)
            maskFilter = BlurMaskFilter(10f, BlurMaskFilter.Blur.NORMAL)
        }
        val sleeveCorner = sleeveSize * 0.08f
        canvas.drawRoundRect(
            RectF(sleeveRect.left + 2f, sleeveRect.top + 5f, sleeveRect.right + 4f, sleeveRect.bottom + 7f),
            sleeveCorner, sleeveCorner, shadow
        )
        drawRoundedCover(canvas, sleeveRect, sleeveCorner, artBitmap)
        return out
    }

    fun renderCirclePill(sizePx: Int, fillColor: Int): Bitmap {
        val s = sizePx.coerceAtLeast(36)
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
        canvas.drawCircle(s / 2f, s / 2f, s / 2f - 1f, paint)
        return out
    }

    fun renderRoundedBar(widthPx: Int, heightPx: Int, fillColor: Int): Bitmap {
        val w = widthPx.coerceAtLeast(16)
        val h = heightPx.coerceAtLeast(3)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val r = h / 2f
        canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor })
        return out
    }

    private fun drawCardShadowAndBase(
        canvas: Canvas,
        cardRect: RectF,
        radiusPx: Float,
        cardFill: Int,
        isDark: Boolean,
        bottomInsetPx: Float
    ) {
        val ambientShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (isDark) 128 else 42, 12, 13, 18)
            maskFilter = BlurMaskFilter(max(5.5f, bottomInsetPx * 0.85f), BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawRoundRect(
            RectF(cardRect.left, cardRect.top + bottomInsetPx * 0.30f, cardRect.right, cardRect.bottom + bottomInsetPx * 0.24f),
            radiusPx, radiusPx, ambientShadow
        )

        val contactShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (isDark) 88 else 26, 12, 13, 18)
            maskFilter = BlurMaskFilter(max(2.5f, bottomInsetPx * 0.35f), BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawRoundRect(
            RectF(cardRect.left, cardRect.top + 2f, cardRect.right, cardRect.bottom + 3f),
            radiusPx, radiusPx, contactShadow
        )

        canvas.drawRoundRect(cardRect, radiusPx, radiusPx, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardFill })
    }

    private fun drawCardBorder(canvas: Canvas, cardRect: RectF, radiusPx: Float, borderColor: Int) {
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = borderColor
        }
        canvas.drawRoundRect(cardRect, radiusPx, radiusPx, borderPaint)
    }

    /**
     * Draws VinChord's authentic in-app 180g grooved LP vinyl disc:
     * cached physical micro-groove texture + dual diagonal anisotropic light cones +
     * pressed circular album-art label with stamper ring + realistic spindle hole.
     */
    private fun drawRealisticVinylPlatter(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        artBitmap: Bitmap?,
        includeShadow: Boolean
    ) {
        if (includeShadow) {
            val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(90, 0, 0, 0)
                maskFilter = BlurMaskFilter(max(3.5f, radius * 0.10f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(cx, cy + max(2f, radius * 0.05f), radius * 0.99f, shadow)
        }

        // 1. Draw cached in-app 180g micro-groove vinyl texture
        val texture = getOrCreateVinylTexture(420)
        val dst = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawBitmap(texture, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        // 2. Signature in-app dual diagonal anisotropic specular light cones (-38° & 142°)
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = SweepGradient(
                cx, cy,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(42, 255, 255, 255),
                    Color.argb(14, 255, 255, 255),
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    Color.argb(38, 255, 255, 255),
                    Color.argb(12, 255, 255, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0.0f, 0.09f, 0.16f, 0.26f, 0.50f, 0.59f, 0.66f, 0.78f)
            )
        }
        canvas.save()
        canvas.rotate(-38f, cx, cy)
        canvas.drawCircle(cx, cy, radius * 0.97f, sheenPaint)
        canvas.restore()

        // 3. Pressed center album-art label with stamper press rings
        val labelR = radius * 0.34f
        if (artBitmap != null) {
            val shader = BitmapShader(artBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val matrix = Matrix()
            val scale = max((labelR * 2f) / artBitmap.width.toFloat(), (labelR * 2f) / artBitmap.height.toFloat())
            matrix.setScale(scale, scale)
            matrix.postTranslate(cx - (artBitmap.width * scale) / 2f, cy - (artBitmap.height * scale) / 2f)
            shader.setLocalMatrix(matrix)
            canvas.drawCircle(cx, cy, labelR, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
        } else {
            canvas.drawCircle(cx, cy, labelR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B5472A") })
        }

        val stamperRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(0.8f, radius * 0.015f)
            color = Color.argb(95, 0, 0, 0)
        }
        canvas.drawCircle(cx, cy, labelR, stamperRing)
        canvas.drawCircle(cx, cy, labelR * 0.44f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(0.7f, radius * 0.012f)
            color = Color.argb(65, 255, 255, 255)
        })

        // 4. Crisp dark spindle hole with metallic rim
        val holeR = max(2.2f, radius * 0.056f)
        canvas.drawCircle(cx, cy, holeR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A0B0E") })
        canvas.drawCircle(cx, cy, holeR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(0.8f, radius * 0.014f)
            color = Color.argb(120, 220, 224, 232)
        })
    }

    private fun drawFullBleedCover(canvas: Canvas, rect: RectF, artBitmap: Bitmap?) {
        if (artBitmap != null) {
            val src = centerCropRect(artBitmap.width, artBitmap.height, rect.width(), rect.height())
            canvas.drawBitmap(artBitmap, src, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawRect(rect, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A2827") })
        }
    }

    private fun drawRoundedCover(canvas: Canvas, rect: RectF, cornerRadius: Float, artBitmap: Bitmap?) {
        val clip = Path().apply { addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        if (artBitmap != null) {
            val src = centerCropRect(artBitmap.width, artBitmap.height, rect.width(), rect.height())
            canvas.drawBitmap(artBitmap, src, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawRect(rect, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A2827") })
        }
        canvas.restore()

        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
            color = Color.argb(32, 255, 255, 255)
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, rim)
    }

    private fun centerCropRect(srcW: Int, srcH: Int, dstW: Float, dstH: Float): Rect {
        val srcAspect = srcW.toFloat() / srcH.coerceAtLeast(1).toFloat()
        val dstAspect = dstW / dstH.coerceAtLeast(1f)
        return if (srcAspect > dstAspect) {
            val cropW = (srcH * dstAspect).toInt().coerceIn(1, srcW)
            val left = (srcW - cropW) / 2
            Rect(left, 0, left + cropW, srcH)
        } else {
            val cropH = (srcW / dstAspect).toInt().coerceIn(1, srcH)
            val top = (srcH - cropH) / 2
            Rect(0, top, srcW, top + cropH)
        }
    }

    private fun colorToHsl(color: Int, outHsl: FloatArray) {
        val r = Color.red(color) / 255f
        val g = Color.green(color) / 255f
        val b = Color.blue(color) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l = (maxC + minC) / 2f
        val s = if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f))
        var h = when {
            delta == 0f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        if (h < 0f) h += 360f
        outHsl[0] = h
        outHsl[1] = s.coerceIn(0f, 1f)
        outHsl[2] = l.coerceIn(0f, 1f)
    }

    private fun hslToColor(hsl: FloatArray): Int {
        val h = hsl[0]
        val s = hsl[1].coerceIn(0f, 1f)
        val l = hsl[2].coerceIn(0f, 1f)
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color.rgb(
            ((r1 + m) * 255f).toInt().coerceIn(0, 255),
            ((g1 + m) * 255f).toInt().coerceIn(0, 255),
            ((b1 + m) * 255f).toInt().coerceIn(0, 255)
        )
    }
}
