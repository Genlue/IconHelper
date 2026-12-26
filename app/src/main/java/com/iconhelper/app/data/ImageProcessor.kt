package com.iconhelper.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

object ImageProcessor {
    const val TARGET_SIZE = 1024

    // Liquid-glass edge gloss parameters tuned for crisp visibility at launcher sizes (312px–1024px)
    private const val ICONFORGE_REF_SIZE = 256f
    private const val MACOS27_RIM_WIDTH = 2.6f
    private const val MACOS27_STRENGTH = 0.94f
    private const val MACOS27_TOP_STRENGTH = 0.86f
    private const val MACOS27_BOTTOM_STRENGTH = 0.62f
    private const val MACOS27_SIDE_FLOOR = 0.15f
    private const val MACOS27_TOP_DECAY = 50.0f
    private const val MACOS27_BOTTOM_DECAY = 30.0f
    private const val MACOS27_ANGLE_DEG = 0.0f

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
     * applying the exact HQ-ICON iOS official squircle mask when needed.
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
        val squareRect = Rect(srcLeft, srcTop, srcLeft + srcSize, srcTop + srcSize)
        val cleanRect = trimOuterEdgeArtifacts(source, squareRect, allowThinWhiteFrameTrim = true)
        val trimmedEdges = cleanRect != squareRect
        val dstRect = Rect(0, 0, TARGET_SIZE, TARGET_SIZE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val hasTransCorners = preserveExistingAlpha && hasTransparentCorners(source)
        val shouldMask = if (trimmedEdges) true else (applySquircleMask && !hasTransCorners)

        canvas.drawBitmap(source, cleanRect, dstRect, paint)
        if (shouldMask) {
            applySquircleMaskInPlace(canvas, TARGET_SIZE)
        }
        if (applyIosHighlight) {
            applyEdgeGlossInPlace(output)
        }
        return output
    }

    private fun applySquircleMaskInPlace(canvas: Canvas, size: Int) {
        val maskPath = SquirclePath.createForSize(size.toFloat())
        val maskBitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(maskBitmap)
        maskCanvas.drawPath(maskPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        val xferPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawBitmap(maskBitmap, 0f, 0f, xferPaint)
        maskBitmap.recycle()
    }

    /**
     * Source bundle for an installed Android app so both live interactive preview
     * and 1024px export share the exact same clean rendering pipeline.
     */
    data class InstalledIconSource(
        val isAdaptive: Boolean,
        val fullBitmap: Bitmap,
        val backgroundBitmap: Bitmap? = null,
        val foregroundBitmap: Bitmap? = null,
    ) {
        fun recycle() {
            if (!fullBitmap.isRecycled) fullBitmap.recycle()
            backgroundBitmap?.takeIf { !it.isRecycled }?.recycle()
            foregroundBitmap?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    fun extractInstalledIconSource(
        context: Context,
        packageName: String,
        size: Int = 512,
    ): InstalledIconSource? {
        val drawable = InstalledAppsScanner.loadLauncherDrawable(context, packageName) ?: return null
        return if (drawable is AdaptiveIconDrawable) {
            val bg = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val bgCanvas = Canvas(bg)
            val bgOverscan = (size * 0.25f).toInt()
            drawable.background?.let {
                it.bounds = Rect(-bgOverscan, -bgOverscan, size + bgOverscan, size + bgOverscan)
                it.draw(bgCanvas)
            } ?: bgCanvas.drawColor(Color.WHITE)

            val fg = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val fgCanvas = Canvas(fg)
            val fgOverscan = (size * 0.25f).toInt()
            drawable.foreground?.let {
                it.bounds = Rect(-fgOverscan, -fgOverscan, size + fgOverscan, size + fgOverscan)
                it.draw(fgCanvas)
            }

            val combined = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val cCanvas = Canvas(combined)
            cCanvas.drawBitmap(bg, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            cCanvas.drawBitmap(fg, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

            InstalledIconSource(
                isAdaptive = true,
                fullBitmap = combined,
                backgroundBitmap = bg,
                foregroundBitmap = fg,
            )
        } else {
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            InstalledIconSource(
                isAdaptive = false,
                fullBitmap = bmp,
            )
        }
    }

    /**
     * Clean, predictable local icon renderer — NO artificial filled backdrop, NO shrunk 72% box,
     * NO fake drop shadow, and NO forced gloss!
     * - [LocalFillMode.AUTO_COVER]: trims ONLY empty outer transparent margin, then scales to fill
     *   the squircle cleanly (`cover`), preserving the original icon's full visual presence.
     * - [LocalFillMode.ADAPTIVE_FULL]: keeps AdaptiveIconDrawable background filling edge-to-edge
     *   while scaling/panning only the foreground layer!
     * - [LocalFillMode.ORIGINAL_FIT]: preserves the full original aspect/bounds without cropping in.
     * - [LocalFillMode.SOLID_BG]: places the icon on a clean solid color chosen by the user.
     */
    fun renderWithTransform(
        source: InstalledIconSource,
        transform: LocalIconTransform,
        outSize: Int = TARGET_SIZE,
    ): Bitmap {
        val output = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val userScale = transform.scale.coerceIn(0.55f, 2.4f)
        val dx = transform.offsetX.coerceIn(-0.5f, 0.5f) * outSize
        val dy = transform.offsetY.coerceIn(-0.5f, 0.5f) * outSize

        when (transform.fillMode) {
            LocalFillMode.ADAPTIVE_FULL if (source.isAdaptive && source.backgroundBitmap != null && source.foregroundBitmap != null) -> {
                // Background always fills edge-to-edge cleanly
                canvas.drawBitmap(source.backgroundBitmap, null, RectF(0f, 0f, outSize.toFloat(), outSize.toFloat()), paint)
                // Foreground follows user zoom & pan
                val fgSize = outSize * userScale
                val left = (outSize - fgSize) / 2f + dx
                val top = (outSize - fgSize) / 2f + dy
                canvas.drawBitmap(source.foregroundBitmap, null, RectF(left, top, left + fgSize, top + fgSize), paint)
            }

            LocalFillMode.SOLID_BG -> {
                val bgColor = parseHexSafe(transform.bgColorHex, Color.WHITE)
                canvas.drawColor(bgColor)
                val crop = findTrimmedContentBounds(source.fullBitmap)
                drawBitmapScaledCentered(canvas, source.fullBitmap, crop, outSize, userScale * 0.88f, dx, dy, fitInside = true, paint = paint)
            }

            LocalFillMode.ORIGINAL_FIT -> {
                val crop = Rect(0, 0, source.fullBitmap.width, source.fullBitmap.height)
                drawBitmapScaledCentered(canvas, source.fullBitmap, crop, outSize, userScale, dx, dy, fitInside = true, paint = paint)
            }

            else -> {
                // AUTO_COVER (default): trim transparent outer padding AND any hairline contrasting
                // white border, then scale slightly past the squircle clip so zero white/transparent
                // seam can appear on the launcher.
                val trimmed = findTrimmedContentBounds(source.fullBitmap)
                val crop = trimOuterEdgeArtifacts(source.fullBitmap, trimmed, allowThinWhiteFrameTrim = true)
                val hasTrans = hasTransparentCorners(source.fullBitmap)
                val cornerBleedBoost = when {
                    !source.isAdaptive && hasTrans -> 1.07f
                    crop != trimmed -> 1.02f
                    else -> 1.015f
                }
                drawBitmapScaledCentered(
                    canvas = canvas,
                    src = source.fullBitmap,
                    srcRect = crop,
                    outSize = outSize,
                    scale = userScale * cornerBleedBoost,
                    dx = dx,
                    dy = dy,
                    fitInside = false,
                    paint = paint,
                )
            }
        }

        if (transform.applySquircle) {
            applySquircleMaskInPlace(canvas, outSize)
        }
        if (transform.applyEdgeGloss) {
            applyEdgeGlossInPlace(output)
        }
        return output
    }

    /**
     * Renders any standalone Bitmap (e.g. from local image picker) with the same crop/zoom/pan transform.
     */
    fun renderBitmapWithTransform(
        bitmap: Bitmap,
        transform: LocalIconTransform,
        outSize: Int = TARGET_SIZE,
    ): Bitmap {
        val wrapper = InstalledIconSource(isAdaptive = false, fullBitmap = bitmap)
        return renderWithTransform(wrapper, transform, outSize)
    }

    private fun drawBitmapScaledCentered(
        canvas: Canvas,
        src: Bitmap,
        srcRect: Rect,
        outSize: Int,
        scale: Float,
        dx: Float,
        dy: Float,
        fitInside: Boolean,
        paint: Paint,
    ) {
        val cw = srcRect.width().coerceAtLeast(1).toFloat()
        val ch = srcRect.height().coerceAtLeast(1).toFloat()
        val baseRatio = if (fitInside) {
            min(outSize / cw, outSize / ch)
        } else {
            max(outSize / cw, outSize / ch)
        }
        val finalScale = baseRatio * scale
        val dw = cw * finalScale
        val dh = ch * finalScale
        val left = (outSize - dw) / 2f + dx
        val top = (outSize - dh) / 2f + dy
        canvas.drawBitmap(src, srcRect, RectF(left, top, left + dw, top + dh), paint)
    }

    /**
     * Finds the tight bounding box of opaque content pixels (`alpha > 200`) at high enough
     * sampling resolution (up to 256px) so faint semi-transparent outer halos never survive.
     */
    private fun findTrimmedContentBounds(bmp: Bitmap): Rect {
        val w = bmp.width
        val h = bmp.height
        val s = min(max(w, h), 256).coerceAtLeast(1)
        val small = if (w == s && h == s) bmp else Bitmap.createScaledBitmap(bmp, s, s, true)
        var minX = s
        var minY = s
        var maxX = -1
        var maxY = -1
        val pixels = IntArray(s * s)
        small.getPixels(pixels, 0, s, 0, 0, s, s)
        for (y in 0 until s) {
            val row = y * s
            for (x in 0 until s) {
                if ((pixels[row + x] ushr 24) > 200) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
        }
        if (small !== bmp) small.recycle()
        if (maxX <= minX || maxY <= minY) return Rect(0, 0, w, h)

        val sx = w.toFloat() / s.toFloat()
        val sy = h.toFloat() / s.toFloat()
        val leftInset = if (minX > 0) 1 else 0
        val topInset = if (minY > 0) 1 else 0
        val rightInset = if (maxX < s - 1) 1 else 0
        val bottomInset = if (maxY < s - 1) 1 else 0
        val l = (minX * sx).toInt() + leftInset
        val t = (minY * sy).toInt() + topInset
        val r = ((maxX + 1) * sx).toInt() - rightInset
        val b = ((maxY + 1) * sy).toInt() - bottomInset
        if (r <= l || b <= t) return Rect(0, 0, w, h)
        return Rect(
            l.coerceIn(0, w - 1),
            t.coerceIn(0, h - 1),
            r.coerceIn(1, w),
            b.coerceIn(1, h),
        )
    }

    /**
     * Trims two common sources of hairline white/transparent borders on icons:
     * 1. Outer transparent/semi-transparent edge padding (along side midpoints / quarter-points).
     * 2. Thin contrasting near-white frame around an otherwise non-white icon (leaves genuinely
     *    white icons like Calendar / Settings completely untouched).
     */
    private fun trimOuterEdgeArtifacts(
        bmp: Bitmap,
        base: Rect,
        allowThinWhiteFrameTrim: Boolean,
    ): Rect {
        val bw = base.width()
        val bh = base.height()
        if (bw < 64 || bh < 64) return base

        val cx = base.centerX().coerceIn(0, bmp.width - 1)
        val cy = base.centerY().coerceIn(0, bmp.height - 1)
        val qx1 = (base.left + bw * 0.3f).toInt().coerceIn(0, bmp.width - 1)
        val qx2 = (base.left + bw * 0.7f).toInt().coerceIn(0, bmp.width - 1)
        val qy1 = (base.top + bh * 0.3f).toInt().coerceIn(0, bmp.height - 1)
        val qy2 = (base.top + bh * 0.7f).toInt().coerceIn(0, bmp.height - 1)
        val maxAlphaPad = (min(bw, bh) * 0.08f).toInt().coerceAtLeast(1)

        fun isOpaqueRow(y: Int): Boolean {
            val yy = y.coerceIn(0, bmp.height - 1)
            return Color.alpha(bmp.getPixel(qx1, yy)) >= 245 &&
                Color.alpha(bmp.getPixel(cx, yy)) >= 245 &&
                Color.alpha(bmp.getPixel(qx2, yy)) >= 245
        }

        fun isOpaqueCol(x: Int): Boolean {
            val xx = x.coerceIn(0, bmp.width - 1)
            return Color.alpha(bmp.getPixel(xx, qy1)) >= 245 &&
                Color.alpha(bmp.getPixel(xx, cy)) >= 245 &&
                Color.alpha(bmp.getPixel(xx, qy2)) >= 245
        }

        var top = base.top
        var bottom = base.bottom
        var left = base.left
        var right = base.right

        while (top - base.top < maxAlphaPad && top < bottom - 32 && !isOpaqueRow(top)) top++
        while (base.bottom - bottom < maxAlphaPad && bottom - 1 > top + 32 && !isOpaqueRow(bottom - 1)) bottom--
        while (left - base.left < maxAlphaPad && left < right - 32 && !isOpaqueCol(left)) left++
        while (base.right - right < maxAlphaPad && right - 1 > left + 32 && !isOpaqueCol(right - 1)) right--

        // Extra 1px guard when an edge actually had transparent padding so no AA seam remains
        val maxTrim = max(max(top - base.top, base.bottom - bottom), max(left - base.left, base.right - right))
        if (maxTrim > 0) {
            val guard = if (min(bw, bh) >= 256) 2 else 1
            val uni = (maxTrim + guard).coerceAtMost(maxAlphaPad)
            top = (base.top + uni).coerceAtMost(base.bottom - 32)
            bottom = (base.bottom - uni).coerceAtLeast(top + 32)
            left = (base.left + uni).coerceAtMost(base.right - 32)
            right = (base.right - uni).coerceAtLeast(left + 32)
        }

        if (allowThinWhiteFrameTrim) {
            val curW = right - left
            val curH = bottom - top
            val probeDepth = max(4, (min(curW, curH) * 0.04f).toInt())
            val maxWhiteStrip = max(2, (min(curW, curH) * 0.022f).toInt())

            fun isNearWhite(c: Int): Boolean {
                val a = Color.alpha(c)
                if (a < 235) return false
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                return r >= 232 && g >= 232 && b >= 232
            }

            fun lum(c: Int): Float =
                0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)

            fun rowWhite(y: Int): Boolean {
                val yy = y.coerceIn(0, bmp.height - 1)
                return isNearWhite(bmp.getPixel(qx1, yy)) &&
                    isNearWhite(bmp.getPixel(cx, yy)) &&
                    isNearWhite(bmp.getPixel(qx2, yy))
            }

            fun colWhite(x: Int): Boolean {
                val xx = x.coerceIn(0, bmp.width - 1)
                return isNearWhite(bmp.getPixel(xx, qy1)) &&
                    isNearWhite(bmp.getPixel(xx, cy)) &&
                    isNearWhite(bmp.getPixel(xx, qy2))
            }

            val allEdgesWhite = rowWhite(top) && rowWhite(bottom - 1) && colWhite(left) && colWhite(right - 1)
            if (allEdgesWhite) {
                val nonWhiteSides = listOf(
                    lum(bmp.getPixel(cx, (top + probeDepth).coerceIn(0, bmp.height - 1))) < 195f,
                    lum(bmp.getPixel(cx, (bottom - 1 - probeDepth).coerceIn(0, bmp.height - 1))) < 195f,
                    lum(bmp.getPixel((left + probeDepth).coerceIn(0, bmp.width - 1), cy)) < 195f,
                    lum(bmp.getPixel((right - 1 - probeDepth).coerceIn(0, bmp.width - 1), cy)) < 195f,
                ).count { it }
                if (nonWhiteSides >= 3) {
                    var wt = 0
                    while (wt < maxWhiteStrip && rowWhite(top + wt)) wt++
                    var wb = 0
                    while (wb < maxWhiteStrip && rowWhite(bottom - 1 - wb)) wb++
                    var wl = 0
                    while (wl < maxWhiteStrip && colWhite(left + wl)) wl++
                    var wr = 0
                    while (wr < maxWhiteStrip && colWhite(right - 1 - wr)) wr++
                    val cut = min(max(max(wt, wb), max(wl, wr)) + 1, maxWhiteStrip + 1)
                    if (wt > 0 && wb > 0 && wl > 0 && wr > 0) {
                        top = (top + cut).coerceAtMost(bottom - 32)
                        bottom = (bottom - cut).coerceAtLeast(top + 32)
                        left = (left + cut).coerceAtMost(right - 32)
                        right = (right - cut).coerceAtLeast(left + 32)
                    }
                }
            }
        }

        return Rect(
            left.coerceIn(0, bmp.width - 1),
            top.coerceIn(0, bmp.height - 1),
            right.coerceIn(1, bmp.width),
            bottom.coerceIn(1, bmp.height),
        )
    }

    /**
     * Renders an installed Android app icon at 1024x1024 using the clean transform pipeline.
     * Defaults to AUTO_COVER (no artificial background fill, no fake drop shadow, no forced gloss).
     */
    fun renderInstalledAppAsIosPng1024(
        context: Context,
        packageName: String,
        transform: LocalIconTransform = LocalIconTransform(),
    ): ByteArray? {
        val source = extractInstalledIconSource(context, packageName, TARGET_SIZE) ?: return null
        return try {
            val rendered = renderWithTransform(source, transform, TARGET_SIZE)
            try {
                encodePng(rendered)
            } finally {
                rendered.recycle()
            }
        } finally {
            source.recycle()
        }
    }

    /**
     * Liquid-glass linear-space edge gloss bevel.
     * Shared by local crop, image import, and built-in source icons.
     */
    internal fun applyEdgeGlossInPlace(bitmap: Bitmap) {
        val size = bitmap.width
        val total = size * size
        val pixels = IntArray(total)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)

        val scale = size.toFloat() / ICONFORGE_REF_SIZE
        val inf = 1.0e9f
        val dist = FloatArray(total)

        for (i in 0 until total) {
            val a = (pixels[i] ushr 24) and 0xFF
            dist[i] = if (a < 195) 0f else inf
        }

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
                // Fade smoothly across anti-aliased boundary pixels to avoid chalky white halos
                // while keeping opaque edge pixels crisp and luminous.
                val edgeFade = ((a - 185f) / 70f).coerceIn(0f, 1f)
                if (edgeFade <= 0f) continue
                val px = (x + 0.5f) * invScale - centre
                val s = px * ax + py * ay
                val lit = MACOS27_TOP_STRENGTH * exp(-(reach - s).coerceAtLeast(0f) * invTop)
                val shade = MACOS27_BOTTOM_STRENGTH * exp(-(reach + s).coerceAtLeast(0f) * invBottom)
                val band = lit + shade + MACOS27_SIDE_FLOOR
                if (band <= 0f) continue
                // Start rim falloff at 0 on the outermost opaque edge (don't penalize by exp(-1))
                val dRef = (dist[i] * invScale - 1.0f).coerceAtLeast(0f)
                val rim = exp(-dRef * invRim)
                if (rim < 1.0e-4f) continue
                val t = (band * rim * MACOS27_STRENGTH * edgeFade).coerceIn(0f, 1f)
                if (t <= 0f) continue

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
     * Resizes a PNG file cleanly for MTZ export (`312` matching reference, `512`, or `1024`).
     * Skips decoding/re-encoding if the file is already at or below [targetSize] and is a PNG.
     */
    fun resizePngForExport(file: File, targetSize: Int): ByteArray {
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return ByteArray(0)
        if (raw.isEmpty()) return raw
        return resizePngBytesForExport(raw, targetSize)
    }

    fun resizePngBytesForExport(raw: ByteArray, targetSize: Int): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        val isPng = raw.size >= 8 && raw[0] == 0x89.toByte() && raw[1] == 0x50.toByte() &&
            raw[2] == 0x4E.toByte() && raw[3] == 0x47.toByte()
        if (isPng && bounds.outWidth in 1..targetSize && bounds.outHeight in 1..targetSize) {
            return raw
        }
        val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return raw
        return try {
            val scaled = if (decoded.width != targetSize || decoded.height != targetSize) {
                Bitmap.createScaledBitmap(decoded, targetSize, targetSize, true)
            } else {
                decoded
            }
            try {
                encodePng(scaled)
            } finally {
                if (scaled !== decoded) scaled.recycle()
            }
        } finally {
            decoded.recycle()
        }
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
     * Generates a clean neutral Miuix-style preview collage JPEG for HyperOS Theme Manager.
     */
    fun generatePreviewCollage(
        iconFiles: List<File>,
        width: Int = 1080,
        height: Int = 2400,
        columns: Int = 4,
        rows: Int = 7,
    ): ByteArray {
        val canvasBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBmp)
        canvas.drawColor(Color.rgb(244, 245, 247))

        val padX = width * 0.08f
        val padTop = height * 0.10f
        val padBottom = height * 0.08f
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

    /**
     * Generates a clean, minimal light-toned 1080×2400 wallpaper JPEG so HyperOS Theme Manager
     * recognizes the exported `.mtz` as a complete theme with wallpaper + launcher/lockscreen covers.
     */
    fun generateMinimalWallpaperJpeg(
        width: Int = 1080,
        height: Int = 2400,
        lockscreenStyle: Boolean = false,
    ): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawMinimalWallpaperBackdrop(canvas, width.toFloat(), height.toFloat(), lockscreenStyle)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        bmp.recycle()
        return out.toByteArray()
    }

    /**
     * Generates `preview/preview_launcher_0.jpg` (1080×2400): the main cover displayed inside
     * HyperOS Theme Manager's 「主题」 tab, rendering the user's real icons over the theme wallpaper
     * with a clean frosted dock at the bottom.
     */
    fun generateLauncherPreviewJpeg(
        iconFiles: List<File>,
        width: Int = 1080,
        height: Int = 2400,
    ): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawMinimalWallpaperBackdrop(canvas, width.toFloat(), height.toFloat(), lockscreenStyle = false)

        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val cols = 4
        val mainRows = 5
        val padX = width * 0.08f
        val padTop = height * 0.09f
        val gridW = width - padX * 2f
        val cellW = gridW / cols
        val cellH = height * 0.118f
        val iconSize = min(cellW, cellH) * 0.68f

        val mainIcons = iconFiles.take(cols * mainRows)
        mainIcons.forEachIndexed { idx, file ->
            val r = idx / cols
            val c = idx % cols
            val cx = padX + c * cellW + cellW / 2f
            val cy = padTop + r * cellH + cellH / 2f
            val dst = RectF(cx - iconSize / 2f, cy - iconSize / 2f, cx + iconSize / 2f, cy + iconSize / 2f)
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                val iconBmp = BitmapFactory.decodeFile(file.absolutePath, opts)
                if (iconBmp != null) {
                    canvas.drawBitmap(iconBmp, null, dst, imgPaint)
                    iconBmp.recycle()
                }
            }
        }

        // Frosted glass dock pill at the bottom
        val dockHeight = height * 0.105f
        val dockBottom = height - height * 0.036f
        val dockTop = dockBottom - dockHeight
        val dockMarginX = width * 0.055f
        val dockRect = RectF(dockMarginX, dockTop, width - dockMarginX, dockBottom)
        val dockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 255, 255, 255)
        }
        canvas.drawRoundRect(dockRect, dockHeight * 0.36f, dockHeight * 0.36f, dockPaint)
        val dockStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(120, 255, 255, 255)
        }
        canvas.drawRoundRect(dockRect, dockHeight * 0.36f, dockHeight * 0.36f, dockStroke)

        val dockIcons = iconFiles.drop(cols * mainRows).ifEmpty { iconFiles }.take(4)
        val dockCellW = (dockRect.width() - width * 0.06f) / 4f
        val dockIconSize = min(dockCellW, dockHeight) * 0.72f
        val dockCy = dockRect.centerY()
        dockIcons.forEachIndexed { idx, file ->
            val cx = dockRect.left + width * 0.03f + idx * dockCellW + dockCellW / 2f
            val dst = RectF(
                cx - dockIconSize / 2f,
                dockCy - dockIconSize / 2f,
                cx + dockIconSize / 2f,
                dockCy + dockIconSize / 2f,
            )
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                val iconBmp = BitmapFactory.decodeFile(file.absolutePath, opts)
                if (iconBmp != null) {
                    canvas.drawBitmap(iconBmp, null, dst, imgPaint)
                    iconBmp.recycle()
                }
            }
        }

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
        bmp.recycle()
        return out.toByteArray()
    }

    /**
     * Generates `preview/preview_lockscreen_0.jpg` (1080×2400) so HyperOS Theme Manager displays
     * a clean lockscreen cover in the full-theme preview carousel.
     */
    fun generateLockscreenPreviewJpeg(
        title: String,
        width: Int = 1080,
        height: Int = 2400,
    ): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawMinimalWallpaperBackdrop(canvas, width.toFloat(), height.toFloat(), lockscreenStyle = true)

        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 28, 34, 46)
            textSize = width * 0.21f
            typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("09:41", width / 2f, height * 0.23f, timePaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 48, 58, 76)
            textSize = width * 0.044f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(title.ifBlank { "IconHelper" }, width / 2f, height * 0.275f, labelPaint)

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun drawMinimalWallpaperBackdrop(
        canvas: Canvas,
        w: Float,
        h: Float,
        lockscreenStyle: Boolean,
    ) {
        val topColor = if (lockscreenStyle) Color.rgb(220, 232, 248) else Color.rgb(228, 236, 248)
        val midColor = if (lockscreenStyle) Color.rgb(236, 241, 249) else Color.rgb(240, 244, 250)
        val bottomColor = Color.rgb(214, 224, 240)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, w * 0.35f, h,
                intArrayOf(topColor, midColor, bottomColor),
                floatArrayOf(0f, 0.52f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Subtle soft luminous radial wash for depth without distracting from icons
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                w * 0.78f,
                h * 0.24f,
                w * 0.85f,
                Color.argb(120, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, glowPaint)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                w * 0.22f,
                h * 0.78f,
                w * 0.90f,
                Color.argb(72, 168, 198, 245),
                Color.argb(0, 168, 198, 245),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, accentPaint)
    }

    private fun parseHexSafe(hex: String, fallback: Int): Int =
        runCatching { Color.parseColor(hex.trim()) }.getOrDefault(fallback)
}
