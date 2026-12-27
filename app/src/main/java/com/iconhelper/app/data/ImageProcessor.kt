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
import kotlin.math.sqrt

object ImageProcessor {
    const val TARGET_SIZE = 1024

    // Active customizable edge gloss configuration (synced from AppConfig.edgeGlossConfig; F default)
    @Volatile
    var activeGlossConfig: EdgeGlossConfig = EdgeGlossConfig()

    // Exact 1024x1024 bottom-right corner polyline sampled from SquirclePath.IOS_1024_PATH (0.03px accuracy)
    private const val GLOSS_REF_SIZE = 312.0
    private const val IOS_CORNER_START = 703.67 // 512 + 191.67
    private const val IOS_CORNER_START_REL = 191.67 // 703.67 - 512
    private const val GLOSS_SOFT_GAIN = 0.52
    private const val GLOSS_SOFT_WIDTH_FACTOR = 1.6
    private const val GLOSS_SOFT_SHARPNESS = 1.8
    private const val GLOSS_CORE_GAIN = 0.72
    private const val GLOSS_CORE_WIDTH_FACTOR = 0.65
    private const val GLOSS_CORE_SHARPNESS_ADD = 0.2
    private const val GLOSS_SIDE_WIDTH_PX_312 = 2.3
    private const val GLOSS_SIDE_SHARPNESS = 1.9
    private const val GLOSS_BOT_NORMAL_FACTOR = 1.05
    private const val GLOSS_SIDE_NORMAL_POWER = 4.0

    /**
     * Exact sampled polyline (x, y) along the bottom-right corner of [SquirclePath.IOS_1024_PATH]
     * in 1024x1024 coordinates, going clockwise from (1024, 703.67) to (703.70, 1023.99).
     * Guarantees 0.00px corner alignment between the highlight/side-shadow bevel and actual masked icons.
     */
    private val iosCornerPolyX: DoubleArray
    private val iosCornerPolyY: DoubleArray
    private val iosCornerSegNx: DoubleArray
    private val iosCornerSegNy: DoubleArray

    init {
        val segs = arrayOf(
            doubleArrayOf(0.0, 12.24, 0.0, 24.46, -0.08, 36.68),
            doubleArrayOf(-0.06, 10.3, -0.18, 20.62, -0.44, 30.9),
            doubleArrayOf(-0.28, 22.54, -2.26, 45.02, -5.92, 67.26),
            doubleArrayOf(-3.8, 22.26, -10.9, 43.82, -21.08, 63.96),
            doubleArrayOf(-20.62, 40.48, -53.52, 73.4, -94.0, 94.02),
            doubleArrayOf(-20.14, 10.16, -41.68, 17.26, -63.92, 21.06),
            doubleArrayOf(-22.26, 3.68, -44.74, 5.66, -67.28, 5.92),
            doubleArrayOf(-10.3, 0.26, -20.6, 0.42, -30.9, 0.46),
            doubleArrayOf(-12.24, 0.06, -24.46, 0.06, -36.68, 0.06),
        )
        val stepsPerSeg = 6
        val count = segs.size * stepsPerSeg + 1
        val px = DoubleArray(count)
        val py = DoubleArray(count)
        var curX = 1024.0
        var curY = IOS_CORNER_START
        var idx = 0
        px[idx] = curX
        py[idx] = curY
        idx++
        for (s in segs) {
            val c1x = curX + s[0]; val c1y = curY + s[1]
            val c2x = curX + s[2]; val c2y = curY + s[3]
            val ex = curX + s[4]; val ey = curY + s[5]
            for (step in 1..stepsPerSeg) {
                val t = step.toDouble() / stepsPerSeg
                val u = 1.0 - t
                val b0 = u * u * u
                val b1 = 3.0 * u * u * t
                val b2 = 3.0 * u * t * t
                val b3 = t * t * t
                px[idx] = b0 * curX + b1 * c1x + b2 * c2x + b3 * ex
                py[idx] = b0 * curY + b1 * c1y + b2 * c2y + b3 * ey
                idx++
            }
            curX = ex
            curY = ey
        }
        iosCornerPolyX = px
        iosCornerPolyY = py
        val segCount = count - 1
        iosCornerSegNx = DoubleArray(segCount)
        iosCornerSegNy = DoubleArray(segCount)
        for (i in 0 until segCount) {
            // Clockwise curve from (+x, 0) toward (0, +y): tangent is (dx, dy) with dx<=0, dy>=0
            // Outward normal is (dy, -dx) normalized!
            val dx = px[i + 1] - px[i]
            val dy = py[i + 1] - py[i]
            val len = max(sqrt(dx * dx + dy * dy), 1e-9)
            iosCornerSegNx[i] = dy / len
            iosCornerSegNy[i] = -dx / len
        }
    }

    private val srgbToLinearLut = FloatArray(256) { i ->
        val c = i / 255f
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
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
     * Exact [SquirclePath.IOS_1024_PATH] SDF edge gloss supporting all 5 blend modes and
     * customizable parameters ([EdgeGlossConfig]). Zero corner misalignment, zero binary-threshold
     * jaggies, zero unwanted side white bleed.
     */
    internal fun applyEdgeGlossInPlace(
        bitmap: Bitmap,
        config: EdgeGlossConfig = activeGlossConfig,
    ) {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return
        val total = w * h
        val pixels = IntArray(total)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val topS = config.topStrength.coerceIn(0f, 1f).toDouble()
        val botS = config.bottomStrength.coerceIn(0f, 1f).toDouble()
        val width = config.widthPxAt312.coerceIn(0.6f, 8.0f).toDouble()
        val sharp = config.sharpness.coerceIn(0.8f, 4.0f).toDouble()
        val normalPow = config.normalPower.coerceIn(0.8f, 10.0f).toDouble()
        val sideDark = config.sideShadow.coerceIn(0f, 0.6f).toDouble()
        val sideGlow = config.sideGlow.coerceIn(0f, 0.5f).toDouble()
        val adapt = config.darkBoostAdapt.coerceIn(0f, 1f).toDouble()
        val blend = config.blend

        val softWidth = width * GLOSS_SOFT_WIDTH_FACTOR
        val coreWidth = max(0.8, width * GLOSS_CORE_WIDTH_FACTOR)
        val coreSharp = sharp + GLOSS_CORE_SHARPNESS_ADD
        val dBotPow = normalPow * GLOSS_BOT_NORMAL_FACTOR
        val topSoftScale = topS * GLOSS_SOFT_GAIN
        val botSoftScale = botS * GLOSS_SOFT_GAIN
        val topCoreScale = topS * GLOSS_CORE_GAIN
        val botCoreScale = botS * GLOSS_CORE_GAIN

        val rad = Math.toRadians(config.angleDeg.toDouble())
        val lx = sin(rad)
        val ly = -cos(rad)
        val sx = abs(ly)
        val sy = abs(lx)

        val maxCutoffRef = when (blend) {
            EdgeGlossBlend.DUAL_OPTICAL -> max(softWidth * 3.1, max(coreWidth * 2.8, GLOSS_SIDE_WIDTH_PX_312 * 3.0))
            else -> max(width * 2.9, GLOSS_SIDE_WIDTH_PX_312 * 3.0)
        }
        val refTo1024 = 1024.0 / GLOSS_REF_SIZE
        val maxCutoff1024 = maxCutoffRef * refTo1024
        val innerEdge1024 = 512.0 - maxCutoff1024
        val scaleXTo1024 = 1024.0 / w
        val scaleYTo1024 = 1024.0 / h
        val polyCount = iosCornerPolyX.size - 1
        val polyX = iosCornerPolyX
        val polyY = iosCornerPolyY
        val segNx = iosCornerSegNx
        val segNy = iosCornerSegNy

        for (y in 0 until h) {
            val y1024 = (y + 0.5) * scaleYTo1024
            val dyC = y1024 - 512.0
            val absY = abs(dyC)
            val signY = if (dyC < 0.0) -1.0 else 1.0
            val skipRow = absY < innerEdge1024
            val row = y * w

            for (x in 0 until w) {
                val x1024 = (x + 0.5) * scaleXTo1024
                val dxC = x1024 - 512.0
                val absX = abs(dxC)
                if (skipRow && absX < innerEdge1024) continue

                val i = row + x
                val c = pixels[i]
                val a = (c ushr 24) and 0xFF
                if (a == 0) continue

                val signX = if (dxC < 0.0) -1.0 else 1.0

                val distIn1024: Double
                val nx: Double
                val ny: Double

                if (absX <= IOS_CORNER_START_REL) {
                    // Straight top/bottom edge (exact O(1))
                    distIn1024 = 512.0 - absY
                    nx = 0.0
                    ny = signY
                } else if (absY <= IOS_CORNER_START_REL) {
                    // Straight left/right edge (exact O(1))
                    distIn1024 = 512.0 - absX
                    nx = signX
                    ny = 0.0
                } else {
                    // Exact IOS_1024_PATH corner zone (bottom-right folded quadrant)
                    val qx = absX + 512.0
                    val qy = absY + 512.0
                    var bestD2 = Double.MAX_VALUE
                    var bestSigned = 0.0
                    var bestNx = 0.0
                    var bestNy = 0.0
                    for (k in 0 until polyCount) {
                        val ax = polyX[k]
                        val ay = polyY[k]
                        val bx = polyX[k + 1]
                        val by = polyY[k + 1]
                        val vx = bx - ax
                        val vy = by - ay
                        val vv = vx * vx + vy * vy
                        val t = if (vv > 1e-12) (((qx - ax) * vx + (qy - ay) * vy) / vv).coerceIn(0.0, 1.0) else 0.0
                        val cxp = ax + vx * t
                        val cyp = ay + vy * t
                        val ex = qx - cxp
                        val ey = qy - cyp
                        val d2 = ex * ex + ey * ey
                        if (d2 < bestD2) {
                            bestD2 = d2
                            val snx = segNx[k]
                            val sny = segNy[k]
                            // Positive when inside (opposite outward normal)
                            val dotOut = ex * snx + ey * sny
                            bestSigned = -dotOut
                            bestNx = snx
                            bestNy = sny
                        }
                    }
                    distIn1024 = if (bestSigned >= 0.0) sqrt(bestD2) else -sqrt(bestD2)
                    nx = bestNx * signX
                    ny = bestNy * signY
                }

                val d = if (distIn1024 > 0.0) distIn1024 / refTo1024 else 0.0
                if (d > maxCutoffRef) continue

                val dotTop = nx * lx + ny * ly
                val dTop = if (dotTop > 0.0) dotTop.pow(normalPow) else 0.0
                val dBot = if (dotTop < 0.0) (-dotTop).pow(dBotPow) else 0.0
                val dSide = abs(nx * sx + ny * sy).pow(GLOSS_SIDE_NORMAL_POWER)

                var r = ((c ushr 16) and 0xFF) / 255.0
                var g = ((c ushr 8) and 0xFF) / 255.0
                var b = (c and 0xFF) / 255.0

                val lum = 0.2126 * r + 0.7152 * g + 0.0722 * b
                val adaptFactor = if (adapt > 1e-4) {
                    (1.0 - adapt) + adapt * (0.32 + 0.68 * (1.0 - lum).coerceIn(0.0, 1.0).pow(1.4))
                } else {
                    1.0
                }

                val sideGlowTerm = if (sideGlow > 1e-4) {
                    sideGlow * dSide * exp(-(d / 1.6).pow(2.0))
                } else {
                    0.0
                }

                if (blend == EdgeGlossBlend.DUAL_OPTICAL) {
                    // Layer 1: Soft OKLab perceptual lightness bloom
                    val softRim = exp(-(d / softWidth).pow(GLOSS_SOFT_SHARPNESS))
                    val tSoft = ((topSoftScale * dTop + botSoftScale * dBot) * softRim * adaptFactor).coerceIn(0.0, 1.0)
                    if (tSoft > 1e-4) {
                        val res = oklabLightenRgb(r, g, b, tSoft)
                        r = res[0]; g = res[1]; b = res[2]
                    }
                    // Layer 2: Crisp sRGB Screen white specular core
                    val coreRim = exp(-(d / coreWidth).pow(coreSharp))
                    val tCore = (((topCoreScale * dTop + botCoreScale * dBot) * coreRim + sideGlowTerm) * adaptFactor).coerceIn(0.0, 1.0)
                    if (tCore > 1e-4) {
                        r += (1.0 - r) * tCore
                        g += (1.0 - g) * tCore
                        b += (1.0 - b) * tCore
                    }
                } else {
                    val rim = exp(-(d / width).pow(sharp))
                    val tGlow = (((topS * dTop + botS * dBot) * rim + sideGlowTerm) * adaptFactor).coerceIn(0.0, 1.0)
                    if (tGlow > 1e-4) {
                        when (blend) {
                            EdgeGlossBlend.SRGB_SCREEN -> {
                                r += (1.0 - r) * tGlow
                                g += (1.0 - g) * tGlow
                                b += (1.0 - b) * tGlow
                            }
                            EdgeGlossBlend.LIN_SCREEN -> {
                                val lr = srgbToLinearDouble(r)
                                val lg = srgbToLinearDouble(g)
                                val lb = srgbToLinearDouble(b)
                                r = linearToSrgbFloat((lr + (1.0 - lr) * tGlow).toFloat())
                                g = linearToSrgbFloat((lg + (1.0 - lg) * tGlow).toFloat())
                                b = linearToSrgbFloat((lb + (1.0 - lb) * tGlow).toFloat())
                            }
                            EdgeGlossBlend.OKLAB_LIGHTEN -> {
                                val res = oklabLightenRgb(r, g, b, tGlow)
                                r = res[0]; g = res[1]; b = res[2]
                            }
                            EdgeGlossBlend.HSL_LIGHTEN -> {
                                val res = hslLightenRgb(r, g, b, tGlow)
                                r = res[0]; g = res[1]; b = res[2]
                            }
                            EdgeGlossBlend.DUAL_OPTICAL -> Unit
                        }
                    }
                }

                // Layer 3: Side dark refraction bevel
                if (sideDark > 1e-4 && dSide > 1e-4) {
                    val sideRim = exp(-(d / GLOSS_SIDE_WIDTH_PX_312).pow(GLOSS_SIDE_SHARPNESS))
                    val tDark = (sideDark * dSide * sideRim).coerceIn(0.0, 1.0)
                    val mul = 1.0 - tDark
                    r *= mul
                    g *= mul
                    b *= mul
                }

                val outR = (r.coerceIn(0.0, 1.0) * 255.0 + 0.5).toInt().coerceIn(0, 255)
                val outG = (g.coerceIn(0.0, 1.0) * 255.0 + 0.5).toInt().coerceIn(0, 255)
                val outB = (b.coerceIn(0.0, 1.0) * 255.0 + 0.5).toInt().coerceIn(0, 255)
                pixels[i] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun srgbToLinearDouble(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun oklabLightenRgb(r: Double, g: Double, b: Double, t: Double): DoubleArray {
        val lr = srgbToLinearDouble(r)
        val lg = srgbToLinearDouble(g)
        val lb = srgbToLinearDouble(b)
        val l = 0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb
        val m = 0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb
        val s = 0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb
        val lC = Math.cbrt(max(0.0, l))
        val mC = Math.cbrt(max(0.0, m))
        val sC = Math.cbrt(max(0.0, s))
        val okL = 0.2104542553 * lC + 0.7936177850 * mC - 0.0040720468 * sC
        val okA = 1.9779984951 * lC - 2.4285922050 * mC + 0.4505937099 * sC
        val okB = 0.0259040371 * lC + 0.7827717662 * mC - 0.8086757660 * sC
        val okL2 = okL + (1.0 - okL) * t
        val cs = ((1.0 - okL2) / max(1.0 - okL, 1e-4)).coerceIn(0.0, 1.0).pow(0.45)
        val okA2 = okA * cs
        val okB2 = okB * cs
        val lo = okL2 + 0.3963377774 * okA2 + 0.2158037573 * okB2
        val mo = okL2 - 0.1055613458 * okA2 - 0.0638541728 * okB2
        val so = okL2 - 0.0894841775 * okA2 - 1.2914855480 * okB2
        val ll = lo * lo * lo
        val mm = mo * mo * mo
        val ss = so * so * so
        val outLr = (4.0767416621 * ll - 3.3077115913 * mm + 0.2309699292 * ss).toFloat()
        val outLg = (-1.2684380046 * ll + 2.6097574011 * mm - 0.3413193965 * ss).toFloat()
        val outLb = (-0.0041960863 * ll - 0.7034186147 * mm + 1.7076147010 * ss).toFloat()
        return doubleArrayOf(linearToSrgbFloat(outLr), linearToSrgbFloat(outLg), linearToSrgbFloat(outLb))
    }

    private fun hslLightenRgb(r: Double, g: Double, b: Double, t: Double): DoubleArray {
        val mx = max(max(r, g), b)
        val mn = min(min(r, g), b)
        val d = mx - mn
        val l = (mx + mn) * 0.5
        if (d < 1e-9) {
            val v = l + (1.0 - l) * t
            return doubleArrayOf(v, v, v)
        }
        val s = (d / max(1.0 - abs(2.0 * l - 1.0), 1e-6)).coerceIn(0.0, 1.0)
        val hRaw = when (mx) {
            r -> ((g - b) / d) % 6.0
            g -> (b - r) / d + 2.0
            else -> (r - g) / d + 4.0
        }
        val h = (hRaw / 6.0 + 1.0) % 1.0
        val l2 = l + (1.0 - l) * t
        val s2 = s * (1.0 - max(0.0, l2 - 0.85) * 1.8).coerceIn(0.74, 1.0)
        val c = (1.0 - abs(2.0 * l2 - 1.0)) * s2
        val h6 = h * 6.0
        val x = c * (1.0 - abs(h6 % 2.0 - 1.0))
        val m = l2 - c * 0.5
        return when {
            h6 < 1.0 -> doubleArrayOf(c + m, x + m, m)
            h6 < 2.0 -> doubleArrayOf(x + m, c + m, m)
            h6 < 3.0 -> doubleArrayOf(m, c + m, x + m)
            h6 < 4.0 -> doubleArrayOf(m, x + m, c + m)
            h6 < 5.0 -> doubleArrayOf(x + m, m, c + m)
            else -> doubleArrayOf(c + m, m, x + m)
        }
    }

    /**
     * Generates a clean masked sample icon bitmap for live gloss preview inside settings.
     */
    fun createGlossSampleIcon(styleKey: String, size: Int, config: EdgeGlossConfig): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val (topColor, botColor) = when (styleKey) {
            "black" -> Color.rgb(28, 28, 32) to Color.rgb(8, 8, 10)
            "green" -> Color.rgb(56, 224, 128) to Color.rgb(22, 168, 88)
            "blue" -> Color.rgb(28, 162, 255) to Color.rgb(0, 106, 245)
            else -> Color.rgb(248, 72, 66) to Color.rgb(206, 32, 30)
        }
        val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, 0f, size.toFloat(),
                topColor, botColor,
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), gradPaint)
        val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(246, 248, 252) }
        val cx = size * 0.5f
        val cy = size * 0.5f
        val r = size * 0.22f
        when (styleKey) {
            "green" -> canvas.drawOval(RectF(cx - r * 1.15f, cy - r * 0.88f, cx + r * 1.15f, cy + r * 0.78f), glyphPaint)
            "blue" -> canvas.drawRoundRect(RectF(cx - r * 0.78f, cy - r * 0.55f, cx + r * 0.78f, cy + r * 0.82f), size * 0.08f, size * 0.08f, glyphPaint)
            "red" -> {
                val p = android.graphics.Path().apply {
                    moveTo(cx - r * 0.55f, cy - r * 0.82f)
                    lineTo(cx - r * 0.55f, cy + r * 0.82f)
                    lineTo(cx + r * 0.88f, cy)
                    close()
                }
                canvas.drawPath(p, glyphPaint)
            }
            else -> canvas.drawCircle(cx, cy, r * 0.75f, glyphPaint)
        }
        applySquircleMaskInPlace(canvas, size)
        applyEdgeGlossInPlace(bmp, config)
        return bmp
    }

    private fun linearToSrgbFloat(lin: Float): Double {
        val c = lin.coerceIn(0f, 1f).toDouble()
        return if (c <= 0.0031308) c * 12.92 else 1.055 * c.pow(1.0 / 2.4) - 0.055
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
