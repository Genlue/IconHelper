package com.iconhelper.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import com.iconhelper.app.util.SquirclePath
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

object ImageProcessor {
    const val TARGET_SIZE = 1024

    // Exact default "macOS27 风格" gloss parameters from https://github.com/Genlue/IconForge
    // (ui/src/defaults.rs -> fn macos27() & src-tauri/src/renderer/gloss.rs)
    private const val ICONFORGE_REF_SIZE = 256f
    private const val MACOS27_RIM_WIDTH = 1.0f        // px on 256x256 ref (4px on 1024)
    private const val MACOS27_STRENGTH = 1.0f
    private const val MACOS27_TOP_STRENGTH = 0.8f
    private const val MACOS27_BOTTOM_STRENGTH = 0.6f
    private const val MACOS27_TOP_DECAY = 25.0f       // px on 256x256 ref
    private const val MACOS27_BOTTOM_DECAY = 10.0f    // px on 256x256 ref
    private const val MACOS27_ANGLE_DEG = 0.0f        // 0° = straight top light

    private val srgbToLinearLut = FloatArray(256) { i ->
        val c = i / 255f
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
    }

    private fun linearToSrgbByte(lin: Float): Int {
        val c = lin.coerceIn(0f, 1f)
        val srgb = if (c <= 0.0031308f) c * 12.92f else (1.055f * c.toDouble().pow(1.0 / 2.4).toFloat() - 0.055f)
        return (srgb * 255f + 0.5f).toInt().coerceIn(0, 255)
    }

    /**
     * Checks whether the image already has transparent rounded corners (e.g., Apple's `ia` artwork).
     */
    fun hasTransparentCorners(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val w = bitmap.width
        val h = bitmap.height
        val coords = listOf(
            4 to 4,
            w - 5 to 4,
            4 to h - 5,
            w - 5 to h - 5,
        )
        return coords.count { (x, y) ->
            Color.alpha(bitmap.getPixel(x.coerceIn(0, w - 1), y.coerceIn(0, h - 1))) < 200
        } >= 3
    }

    /**
     * Center-crops and scales any bitmap into a 1024x1024 ARGB_8888 bitmap,
     * applying the exact HQ-ICON iOS official squircle mask and optionally
     * the exact `macOS27 风格` linear-space edge gloss from Genlue/IconForge.
     */
    fun normalizeTo1024(
        source: Bitmap,
        applySquircleMask: Boolean,
        preserveExistingAlpha: Boolean = true,
        applyIosHighlight: Boolean = false,
    ): Bitmap {
        val output = Bitmap.createBitmap(TARGET_SIZE, TARGET_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        val srcSize = min(source.width, source.height)
        val srcLeft = (source.width - srcSize) / 2
        val srcTop = (source.height - srcSize) / 2
        val srcRect = Rect(srcLeft, srcTop, srcLeft + srcSize, srcTop + srcSize)
        val dstRect = Rect(0, 0, TARGET_SIZE, TARGET_SIZE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shouldMask = applySquircleMask && !(preserveExistingAlpha && hasTransparentCorners(source))

        if (shouldMask) {
            val maskPath = SquirclePath.createForSize(TARGET_SIZE.toFloat())
            val maskBitmap = Bitmap.createBitmap(TARGET_SIZE, TARGET_SIZE, Bitmap.Config.ARGB_8888)
            val maskCanvas = Canvas(maskBitmap)
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            maskCanvas.drawPath(maskPath, maskPaint)

            canvas.drawBitmap(source, srcRect, dstRect, paint)

            val xferPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            canvas.drawBitmap(maskBitmap, 0f, 0f, xferPaint)
            maskBitmap.recycle()
        } else {
            canvas.drawBitmap(source, srcRect, dstRect, paint)
        }

        if (applyIosHighlight) {
            applyIconForgeMacOs27GlossInPlace(output)
        }
        return output
    }

    /**
     * Exact port of `apply_edge_gloss` + `edge_glow_field` + `distance_inside`
     * from https://github.com/Genlue/IconForge (`src-tauri/src/renderer/gloss.rs`)
     * using the default `macOS27 风格` preset (`ui/src/defaults.rs`).
     */
    private fun applyIconForgeMacOs27GlossInPlace(bitmap: Bitmap) {
        val size = bitmap.width
        val total = size * size
        val pixels = IntArray(total)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)

        val scale = size.toFloat() / ICONFORGE_REF_SIZE
        val inf = 1.0e9f
        val dist = FloatArray(total)

        // Initialize distance field from alpha mask (m < 0.5 -> 0.0, else INF)
        for (i in 0 until total) {
            val a = (pixels[i] ushr 24) and 0xFF
            dist[i] = if (a < 128) 0f else inf
        }

        // Everything outside the canvas counts as uncovered (distance 1.0 on canvas border)
        val borderD = 1.0f * scale
        for (x in 0 until size) {
            if (dist[x] > 0f) dist[x] = borderD
            val bi = (size - 1) * size + x
            if (dist[bi] > 0f) dist[bi] = borderD
        }
        for (y in 0 until size) {
            val li = y * size
            if (dist[li] > 0f) dist[li] = borderD
            val ri = y * size + (size - 1)
            if (dist[ri] > 0f) dist[ri] = borderD
        }

        // Two-pass Chamfer Euclidean distance transform matching IconForge's `distance_inside`
        val sqrt2 = 1.4142135f
        for (y in 0 until size) {
            val row = y * size
            for (x in 0 until size) {
                val i = row + x
                var best = dist[i]
                if (best == 0f) continue
                if (y > 0) {
                    val up = i - size
                    var cand = dist[up] + 1f
                    if (cand < best) best = cand
                    if (x > 0) {
                        cand = dist[up - 1] + sqrt2
                        if (cand < best) best = cand
                    }
                    if (x + 1 < size) {
                        cand = dist[up + 1] + sqrt2
                        if (cand < best) best = cand
                    }
                }
                if (x > 0) {
                    val cand = dist[i - 1] + 1f
                    if (cand < best) best = cand
                }
                dist[i] = best
            }
        }
        for (y in size - 1 downTo 0) {
            val row = y * size
            for (x in size - 1 downTo 0) {
                val i = row + x
                var best = dist[i]
                if (best == 0f) continue
                if (y + 1 < size) {
                    val dn = i + size
                    var cand = dist[dn] + 1f
                    if (cand < best) best = cand
                    if (x > 0) {
                        cand = dist[dn - 1] + sqrt2
                        if (cand < best) best = cand
                    }
                    if (x + 1 < size) {
                        cand = dist[dn + 1] + sqrt2
                        if (cand < best) best = cand
                    }
                }
                if (x + 1 < size) {
                    val cand = dist[i + 1] + 1f
                    if (cand < best) best = cand
                }
                dist[i] = best
            }
        }

        // Light axis projection & screen blend in linear RGB (1:1 with IconForge gloss.rs)
        val theta = Math.toRadians(MACOS27_ANGLE_DEG.toDouble())
        val ax = sin(theta).toFloat()
        val ay = -cos(theta).toFloat()
        val centre = ICONFORGE_REF_SIZE / 2f
        val halfExtent = ICONFORGE_REF_SIZE / 2f
        val reach = halfExtent * (abs(ax) + abs(ay))
        val invRim = 1f / MACOS27_RIM_WIDTH
        val invTop = 1f / MACOS27_TOP_DECAY
        val invBottom = 1f / MACOS27_BOTTOM_DECAY
        val invScale = 1f / scale

        for (y in 0 until size) {
            val py = (y + 0.5f) * invScale - centre
            val row = y * size
            for (x in 0 until size) {
                val i = row + x
                val c = pixels[i]
                val a = (c ushr 24) and 0xFF
                if (a < 128) continue

                val px = (x + 0.5f) * invScale - centre
                val s = px * ax + py * ay
                val lit = MACOS27_TOP_STRENGTH * exp(-(reach - s).coerceAtLeast(0f) * invTop)
                val shade = MACOS27_BOTTOM_STRENGTH * exp(-(reach + s).coerceAtLeast(0f) * invBottom)
                val band = lit + shade
                if (band <= 0f) continue

                val dRef = dist[i] * invScale
                val rim = exp(-dRef * invRim)
                if (rim < 1.0e-4f) continue

                val t = (band * rim * MACOS27_STRENGTH).coerceIn(0f, 1f)
                if (t <= 0f) continue

                // Linear-space screen blend with white (#FFFFFFFF)
                val dstR = srgbToLinearLut[(c ushr 16) and 0xFF]
                val dstG = srgbToLinearLut[(c ushr 8) and 0xFF]
                val dstB = srgbToLinearLut[c and 0xFF]
                val outR = linearToSrgbByte(1f - (1f - dstR) * (1f - t))
                val outG = linearToSrgbByte(1f - (1f - dstG) * (1f - t))
                val outB = linearToSrgbByte(1f - (1f - dstB) * (1f - t))
                pixels[i] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
    }

    /**
     * Renders an installed Android app icon at 1024x1024 with:
     * - Full-bleed AdaptiveIconDrawable layers (no double-masking)
     * - Edge-median flattening for legacy transparent icons (matching `make_icons_batch12.py`)
     * - Exact `edge_glow` rim highlight from `图标处理/处理工具/darkify_v3.py`
     * - Exact HQ-ICON iOS official squircle rounded-corner crop
     */
    fun renderInstalledAppAsIosPng1024(
        context: Context,
        packageName: String,
    ): ByteArray? {
        val pm = context.packageManager
        val drawable = runCatching { pm.getApplicationIcon(packageName) }.getOrNull() ?: return null
        val rawSquare = renderDrawableFullBleed(drawable, TARGET_SIZE)
        return try {
            val styled = normalizeTo1024(
                source = rawSquare,
                applySquircleMask = true,
                preserveExistingAlpha = false,
                applyIosHighlight = true,
            )
            try {
                encodePng(styled)
            } finally {
                styled.recycle()
            }
        } finally {
            rawSquare.recycle()
        }
    }

    private fun renderDrawableFullBleed(drawable: Drawable, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        if (drawable is AdaptiveIconDrawable) {
            val overscan = (size * 0.22f).toInt()
            val layerBounds = Rect(-overscan, -overscan, size + overscan, size + overscan)
            drawable.background?.let { bg ->
                bg.bounds = layerBounds
                bg.draw(canvas)
            } ?: canvas.drawColor(Color.WHITE)

            drawable.foreground?.let { fg ->
                val fgOverscan = (size * 0.20f).toInt()
                fg.bounds = Rect(-fgOverscan, -fgOverscan, size + fgOverscan, size + fgOverscan)
                fg.draw(canvas)
            }
            return bmp
        }

        // Legacy / non-adaptive icon: render at native or target resolution to analyze real coverage & sharpness
        val intrinsicMax = maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight)
        val isLowRes = intrinsicMax in 1..220
        val tmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val tmpCanvas = Canvas(tmp)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(tmpCanvas)

        val stats = analyzeIconCoverage(tmp)
        val needsBackdropCompose = stats.transparentCornerCount >= 2 ||
            stats.transparentBorderRatio > 0.14f ||
            stats.contentFillRatio < 0.80f ||
            isLowRes

        if (needsBackdropCompose) {
            // Build a seamless, cohesive macOS27-style ambient backdrop (zero harsh seam!)
            drawSeamlessBackdrop(canvas, tmp, size, stats)

            // Crop tightly to actual visible content bbox so tiny/padded icons never float awkwardly
            val contentRect = stats.contentBounds
            val cw = contentRect.width().coerceAtLeast(1)
            val ch = contentRect.height().coerceAtLeast(1)
            val maxDim = maxOf(cw, ch)
            val targetGlyphRatio = if (stats.looksCircularOrShaped || isLowRes) 0.72f else 0.82f
            val scale = (size * targetGlyphRatio) / maxDim.toFloat()
            val drawW = cw * scale
            val drawH = ch * scale
            val left = (size - drawW) / 2f
            val top = (size - drawH) / 2f
            val dst = RectF(left, top, left + drawW, top + drawH)

            // Subtle soft elevation shadow beneath the centered glyph for cohesive depth
            val alphaMask = runCatching {
                val cropped = Bitmap.createBitmap(tmp, contentRect.left, contentRect.top, cw, ch)
                cropped.extractAlpha().also { cropped.recycle() }
            }.getOrNull()
            if (alphaMask != null) {
                val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    color = Color.argb(38, 12, 18, 32)
                }
                val shadowDst = RectF(dst.left, dst.top + size * 0.016f, dst.right, dst.bottom + size * 0.016f)
                canvas.drawBitmap(alphaMask, null, shadowDst, shadowPaint)
                alphaMask.recycle()
            }

            canvas.drawBitmap(tmp, contentRect, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawBitmap(tmp, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        tmp.recycle()
        return bmp
    }

    private data class CoverageStats(
        val transparentCornerCount: Int,
        val transparentBorderRatio: Float,
        val contentFillRatio: Float,
        val contentBounds: Rect,
        val looksCircularOrShaped: Boolean,
        val meanLuma: Float,
        val edgeMedianColor: Int,
        val hasStrongEdgeColor: Boolean,
    )

    private fun analyzeIconCoverage(bmp: Bitmap): CoverageStats {
        val s = 96
        val small = Bitmap.createScaledBitmap(bmp, s, s, true)
        var minX = s
        var minY = s
        var maxX = 0
        var maxY = 0
        var borderTotal = 0
        var borderTrans = 0
        var lumaSum = 0.0
        var lumaCount = 0

        val edgeRs = mutableListOf<Int>()
        val edgeGs = mutableListOf<Int>()
        val edgeBs = mutableListOf<Int>()

        for (y in 0 until s) {
            for (x in 0 until s) {
                val c = small.getPixel(x, y)
                val a = Color.alpha(c)
                if (a > 24) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                    lumaSum += 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
                    lumaCount++
                }
                val isBorder = x < 6 || x >= s - 6 || y < 6 || y >= s - 6
                if (isBorder) {
                    borderTotal++
                    if (a < 210) borderTrans++
                    else if (a > 235) {
                        edgeRs += Color.red(c)
                        edgeGs += Color.green(c)
                        edgeBs += Color.blue(c)
                    }
                }
            }
        }

        val corners = listOf(4 to 4, s - 5 to 4, 4 to s - 5, s - 5 to s - 5)
        val transCorners = corners.count { (x, y) -> Color.alpha(small.getPixel(x, y)) < 200 }
        small.recycle()

        val scaleBack = bmp.width.toFloat() / s.toFloat()
        val rect = if (maxX > minX && maxY > minY) {
            Rect(
                (minX * scaleBack).toInt().coerceIn(0, bmp.width - 1),
                (minY * scaleBack).toInt().coerceIn(0, bmp.height - 1),
                ((maxX + 1) * scaleBack).toInt().coerceIn(1, bmp.width),
                ((maxY + 1) * scaleBack).toInt().coerceIn(1, bmp.height),
            )
        } else {
            Rect(0, 0, bmp.width, bmp.height)
        }

        val fillRatio = maxOf(rect.width(), rect.height()).toFloat() / bmp.width.toFloat()
        val transBorderRatio = if (borderTotal > 0) borderTrans.toFloat() / borderTotal else 0f
        val meanLuma = if (lumaCount > 0) (lumaSum / lumaCount).toFloat() else 200f

        val hasEdgeColor = edgeRs.size > 40
        val medianColor = if (hasEdgeColor) {
            edgeRs.sort(); edgeGs.sort(); edgeBs.sort()
            val mid = edgeRs.size / 2
            Color.rgb(edgeRs[mid], edgeGs[mid], edgeBs[mid])
        } else {
            Color.WHITE
        }

        return CoverageStats(
            transparentCornerCount = transCorners,
            transparentBorderRatio = transBorderRatio,
            contentFillRatio = fillRatio,
            contentBounds = rect,
            looksCircularOrShaped = transCorners >= 3,
            meanLuma = meanLuma,
            edgeMedianColor = medianColor,
            hasStrongEdgeColor = hasEdgeColor,
        )
    }

    /**
     * Generates a seamless full-bleed background behind low-res / circular / padded legacy icons:
     * - If the icon has a solid opaque outer edge color -> extend with a very soft vertical tone shift
     * - If the icon is a floating transparent logo or circle -> pick a harmonious light pearl or
     *   dark slate gradient matching the icon's luminance so there is NEVER a harsh seam.
     */
    private fun drawSeamlessBackdrop(canvas: Canvas, src: Bitmap, size: Int, stats: CoverageStats) {
        if (stats.hasStrongEdgeColor && stats.transparentBorderRatio < 0.45f) {
            val base = stats.edgeMedianColor
            val topCol = shiftColorBrightness(base, 1.04f)
            val botCol = shiftColorBrightness(base, 0.94f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.LinearGradient(
                    0f, 0f, 0f, size.toFloat(),
                    topCol, botCol,
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
            return
        }

        // Floating/circular icon: clean studio white-pearl (or deep graphite if glyph is very bright)
        val useDarkCard = stats.meanLuma > 222f
        val topCol = if (useDarkCard) Color.rgb(44, 46, 54) else Color.rgb(252, 253, 255)
        val botCol = if (useDarkCard) Color.rgb(24, 26, 32) else Color.rgb(235, 240, 248)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, 0f, size.toFloat(),
                topCol, botCol,
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
    }

    private fun shiftColorBrightness(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    fun decodeBytesToPng1024(
        bytes: ByteArray,
        applySquircleMaskIfOpaque: Boolean,
        applyIosHighlight: Boolean = false,
    ): ByteArray? {
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        return try {
            val normalized = normalizeTo1024(
                source = decoded,
                applySquircleMask = applySquircleMaskIfOpaque,
                preserveExistingAlpha = true,
                applyIosHighlight = applyIosHighlight,
            )
            try {
                encodePng(normalized)
            } finally {
                if (normalized !== decoded) normalized.recycle()
            }
        } finally {
            decoded.recycle()
        }
    }

    fun encodePng(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    fun savePngFile(target: File, pngBytes: ByteArray) {
        target.parentFile?.mkdirs()
        FileOutputStream(target).use { it.write(pngBytes) }
    }

    /**
     * Generates a clean preview collage JPEG for HyperOS Theme Manager (`preview/preview_icons_*.jpg`).
     */
    fun generatePreviewCollage(
        iconFiles: List<File>,
        width: Int = 1080,
        height: Int = 1920,
        columns: Int = 4,
        rows: Int = 6,
    ): ByteArray {
        val canvasBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBmp)
        // Soft light HyperOS-inspired background gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    Color.rgb(236, 243, 255),
                    Color.rgb(245, 246, 252),
                    Color.rgb(232, 238, 255),
                ),
                null,
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val padX = width * 0.08f
        val padTop = height * 0.14f
        val padBottom = height * 0.10f
        val gridW = width - padX * 2
        val gridH = height - padTop - padBottom
        val cellW = gridW / columns
        val cellH = gridH / rows
        val iconSize = min(cellW, cellH) * 0.76f
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val sample = iconFiles.take(columns * rows)
        sample.forEachIndexed { idx, file ->
            val r = idx / columns
            val c = idx % columns
            val cx = padX + c * cellW + cellW / 2f
            val cy = padTop + r * cellH + cellH / 2f
            val dst = RectF(
                cx - iconSize / 2f,
                cy - iconSize / 2f,
                cx + iconSize / 2f,
                cy + iconSize / 2f,
            )
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
                if (bmp != null) {
                    canvas.drawBitmap(bmp, null, dst, imgPaint)
                    bmp.recycle()
                }
            }
        }

        val out = ByteArrayOutputStream()
        canvasBmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
        canvasBmp.recycle()
        return out.toByteArray()
    }
}
