package com.iconhelper.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure local image-processing detector for App Store promotional badges ("牛皮藓"):
 * - Corner promo ribbons / stickers (e.g. "618", "双11", "周年", "限定", red/orange/yellow tags)
 * - Bottom horizontal marketing banner strips
 * - Corner edge-density spikes caused by stamped badge text or shapes
 */
object BadgeDetector {

    private const val SAMPLE_SIZE = 128

    fun analyzeFile(file: File, sensitivity: Int = 55): BadgeAnalysis {
        if (!file.exists()) return BadgeAnalysis()
        val opts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        val rawMax = max(opts.outWidth, opts.outHeight)
        val sample = (rawMax / SAMPLE_SIZE).coerceAtLeast(1)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return BadgeAnalysis()
        val scaled = if (raw.width != SAMPLE_SIZE || raw.height != SAMPLE_SIZE) {
            Bitmap.createScaledBitmap(raw, SAMPLE_SIZE, SAMPLE_SIZE, true).also {
                if (it !== raw) raw.recycle()
            }
        } else {
            raw
        }
        return try {
            analyzeBitmap(scaled, sensitivity)
        } finally {
            scaled.recycle()
        }
    }

    fun analyzeBitmap(bmp: Bitmap, sensitivity: Int = 55): BadgeAnalysis {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        val hsv = FloatArray(3)
        // Compute dominant center color (30%..70% box) as reference body
        var centerR = 0.0
        var centerG = 0.0
        var centerB = 0.0
        var centerCount = 0
        var centerEdgeSum = 0.0
        var centerEdgeCount = 0
        var warmPromoCenter = 0

        for (y in (h * 0.25f).toInt() until (h * 0.72f).toInt()) {
            for (x in (w * 0.25f).toInt() until (w * 0.75f).toInt()) {
                val c = pixels[y * w + x]
                if (Color.alpha(c) < 128) continue
                centerR += Color.red(c)
                centerG += Color.green(c)
                centerB += Color.blue(c)
                centerCount++
                Color.colorToHSV(c, hsv)
                if (isPromoHue(hsv)) warmPromoCenter++

                if (x + 1 < w && y + 1 < h) {
                    val cr = pixels[y * w + x + 1]
                    val cd = pixels[(y + 1) * w + x]
                    if (Color.alpha(cr) > 128 && Color.alpha(cd) > 128) {
                        centerEdgeSum += colorDiff(c, cr) + colorDiff(c, cd)
                        centerEdgeCount++
                    }
                }
            }
        }

        val avgR = if (centerCount > 0) centerR / centerCount else 128.0
        val avgG = if (centerCount > 0) centerG / centerCount else 128.0
        val avgB = if (centerCount > 0) centerB / centerCount else 128.0
        val centerPromoRatio = if (centerCount > 0) warmPromoCenter.toFloat() / centerCount else 0f
        val avgCenterEdge = if (centerEdgeCount > 0) centerEdgeSum / centerEdgeCount else 20.0

        val tags = mutableListOf<String>()
        var score = 0

        // 1. Check bottom horizontal banner strip (common in CN apps: "双11", "618", "周年庆", "大促")
        val bannerScore = detectBottomBanner(pixels, w, h, avgR, avgG, avgB, hsv)
        if (bannerScore >= 28) {
            score += bannerScore.coerceAtMost(58)
            tags += "底部疑似活动横幅"
        }

        // 2. Check 4 corner triangles for high-contrast promotional stickers / ribbons
        data class CornerSpec(val label: String, val xRange: IntRange, val yRange: IntRange, val triCheck: (Int, Int) -> Boolean)
        val corners = listOf(
            CornerSpec("左上角", (w * 0.08f).toInt()..(w * 0.42f).toInt(), (h * 0.08f).toInt()..(h * 0.42f).toInt()) { x, y ->
                (x + y) < (w * 0.56f)
            },
            CornerSpec("右上角", (w * 0.58f).toInt()..(w * 0.92f).toInt(), (h * 0.08f).toInt()..(h * 0.42f).toInt()) { x, y ->
                ((w - x) + y) < (w * 0.56f)
            },
            CornerSpec("左下角", (w * 0.08f).toInt()..(w * 0.42f).toInt(), (h * 0.58f).toInt()..(h * 0.92f).toInt()) { x, y ->
                (x + (h - y)) < (w * 0.56f)
            },
            CornerSpec("右下角", (w * 0.58f).toInt()..(w * 0.92f).toInt(), (h * 0.58f).toInt()..(h * 0.92f).toInt()) { x, y ->
                ((w - x) + (h - y)) < (w * 0.56f)
            },
        )

        var maxCornerScore = 0
        val flaggedCorners = mutableListOf<String>()

        for (corner in corners) {
            var count = 0
            var promoHits = 0
            var contrastHits = 0
            var edgeSum = 0.0
            var edgeCount = 0

            for (y in corner.yRange) {
                for (x in corner.xRange) {
                    if (!corner.triCheck(x, y)) continue
                    val c = pixels[y * w + x]
                    if (Color.alpha(c) < 160) continue
                    count++
                    Color.colorToHSV(c, hsv)
                    val diff = abs(Color.red(c) - avgR) + abs(Color.green(c) - avgG) + abs(Color.blue(c) - avgB)
                    if (diff > 150) contrastHits++
                    if (isPromoHue(hsv) && diff > 125) promoHits++

                    if (x + 1 < w && y + 1 < h) {
                        val cr = pixels[y * w + x + 1]
                        val cd = pixels[(y + 1) * w + x]
                        if (Color.alpha(cr) > 160 && Color.alpha(cd) > 160) {
                            edgeSum += colorDiff(c, cr) + colorDiff(c, cd)
                            edgeCount++
                        }
                    }
                }
            }

            if (count < 40) continue
            val promoRatio = promoHits.toFloat() / count
            val contrastRatio = contrastHits.toFloat() / count
            val cornerEdge = if (edgeCount > 0) edgeSum / edgeCount else 0.0
            val edgeSpike = cornerEdge > max(42.0, avgCenterEdge * 1.45)

            var cScore = 0
            // Ignore warm promo hues when the whole center is already red/orange/yellow
            if (promoRatio > 0.22f && centerPromoRatio < 0.45f) {
                cScore += ((promoRatio - 0.14f) * 140f).toInt().coerceIn(0, 48)
            }
            if (contrastRatio > 0.30f && edgeSpike) {
                cScore += 28
            } else if (edgeSpike && cornerEdge > 60.0) {
                cScore += 20
            }

            if (cScore >= 26) {
                flaggedCorners += corner.label
                if (cScore > maxCornerScore) maxCornerScore = cScore
            }
        }

        if (flaggedCorners.isNotEmpty()) {
            score += maxCornerScore
            if (flaggedCorners.size == 1) {
                tags += "${flaggedCorners.first()}疑似角标贴纸"
            } else {
                tags += "${flaggedCorners.joinToString("/")}疑似角标"
            }
        }

        // 3. Top promotional ribbon / bar check (rare but happens for "年度" / "618" top strip)
        val topBannerScore = detectTopStrip(pixels, w, h, avgR, avgG, avgB, centerPromoRatio, hsv)
        if (topBannerScore >= 24) {
            score += topBannerScore.coerceAtMost(36)
            tags += "顶部疑似活动条"
        }

        // Adjust threshold by user sensitivity (higher sensitivity => lower threshold)
        val threshold = (85 - (sensitivity * 0.55f)).toInt().coerceIn(30, 75)
        val finalScore = score.coerceIn(0, 100)
        return BadgeAnalysis(
            score = finalScore,
            isSuspected = finalScore >= threshold && tags.isNotEmpty(),
            tags = tags,
            analyzedAt = System.currentTimeMillis(),
        )
    }

    private fun detectBottomBanner(
        pixels: IntArray,
        w: Int,
        h: Int,
        avgR: Double,
        avgG: Double,
        avgB: Double,
        hsv: FloatArray,
    ): Int {
        val yStart = (h * 0.76f).toInt()
        val yEnd = (h * 0.94f).toInt()
        val xStart = (w * 0.16f).toInt()
        val xEnd = (w * 0.84f).toInt()

        var total = 0
        var promoCount = 0
        var strongDiffCount = 0
        var sharpHorizTransition = 0
        var horizChecks = 0

        for (y in yStart until yEnd) {
            for (x in xStart until xEnd) {
                val c = pixels[y * w + x]
                if (Color.alpha(c) < 160) continue
                total++
                Color.colorToHSV(c, hsv)
                val diff = abs(Color.red(c) - avgR) + abs(Color.green(c) - avgG) + abs(Color.blue(c) - avgB)
                if (diff > 140) strongDiffCount++
                if (isPromoHue(hsv) && diff > 105) promoCount++
            }
        }
        if (total < 120) return 0

        // Detect a crisp horizontal divider line between y=0.66..0.82 where a banner starts
        var bestRowJump = 0.0
        for (y in (h * 0.66f).toInt()..(h * 0.84f).toInt()) {
            var rowDiffSum = 0.0
            var rowCount = 0
            for (x in xStart until xEnd) {
                val cAbove = pixels[(y - 2) * w + x]
                val cBelow = pixels[(y + 2) * w + x]
                if (Color.alpha(cAbove) > 160 && Color.alpha(cBelow) > 160) {
                    rowDiffSum += colorDiff(cAbove, cBelow)
                    rowCount++
                }
            }
            if (rowCount > 30) {
                val avgJump = rowDiffSum / rowCount
                if (avgJump > bestRowJump) bestRowJump = avgJump
            }
        }

        // Edge density inside bottom band (text on banner)
        for (y in yStart until (yEnd - 1)) {
            for (x in xStart until (xEnd - 1)) {
                val c = pixels[y * w + x]
                val cr = pixels[y * w + x + 1]
                if (Color.alpha(c) > 160 && Color.alpha(cr) > 160) {
                    horizChecks++
                    if (colorDiff(c, cr) > 90) sharpHorizTransition++
                }
            }
        }

        val promoRatio = promoCount.toFloat() / total
        val diffRatio = strongDiffCount.toFloat() / total
        val textDensity = if (horizChecks > 0) sharpHorizTransition.toFloat() / horizChecks else 0f

        var score = 0
        if (bestRowJump > 125 && diffRatio > 0.38f) score += 34
        else if (bestRowJump > 95 && diffRatio > 0.45f) score += 22
        if (promoRatio > 0.35f && textDensity > 0.06f) score += 28
        else if (promoRatio > 0.50f) score += 20
        if (bestRowJump > 110 && textDensity > 0.08f) score += 14
        return score
    }

    private fun detectTopStrip(
        pixels: IntArray,
        w: Int,
        h: Int,
        avgR: Double,
        avgG: Double,
        avgB: Double,
        centerPromoRatio: Float,
        hsv: FloatArray,
    ): Int {
        if (centerPromoRatio > 0.45f) return 0
        val yStart = (h * 0.06f).toInt()
        val yEnd = (h * 0.22f).toInt()
        val xStart = (w * 0.20f).toInt()
        val xEnd = (w * 0.80f).toInt()
        var total = 0
        var promo = 0
        for (y in yStart until yEnd) {
            for (x in xStart until xEnd) {
                val c = pixels[y * w + x]
                if (Color.alpha(c) < 160) continue
                total++
                Color.colorToHSV(c, hsv)
                val diff = abs(Color.red(c) - avgR) + abs(Color.green(c) - avgG) + abs(Color.blue(c) - avgB)
                if (isPromoHue(hsv) && diff > 130) promo++
            }
        }
        if (total < 100) return 0
        val promoRatio = promo.toFloat() / total
        return if (promoRatio > 0.42f) 28 else 0
    }

    private fun isPromoHue(hsv: FloatArray): Boolean {
        val h = hsv[0]
        val s = hsv[1]
        val v = hsv[2]
        // Bright saturated reds, oranges, and promo gold/yellows
        val isRedOrOrange = (h <= 38f || h >= 338f) && s >= 0.58f && v >= 0.55f
        val isGoldYellow = (h in 38f..62f) && s >= 0.65f && v >= 0.72f
        return isRedOrOrange || isGoldYellow
    }

    private fun colorDiff(c1: Int, c2: Int): Int {
        return abs(Color.red(c1) - Color.red(c2)) +
            abs(Color.green(c1) - Color.green(c2)) +
            abs(Color.blue(c1) - Color.blue(c2))
    }
}
