package com.iconhelper.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure local image-processing detector for App Store promotional badges ("牛皮藓"):
 * - Bottom horizontal / curved marketing banner strips of ANY color (white, red, yellow, gold,
 *   purple, dark, gradient) — even on icons with large centered white logos like Taobao / Bilibili / JD
 * - Bottom floating pill badges and stamped bottom promotional text with no solid background bar
 * - Corner promo ribbons / stickers (e.g. "618", "双11", "周年", "限定", red/orange/yellow tags)
 * - Top promotional strip
 */
object BadgeDetector {

    private const val SAMPLE_SIZE = 128

    private data class RegionMetrics(
        val total: Int = 0,
        val horizEdgeDensity: Float = 0f,
        val vertEdgeDensity: Float = 0f,
        val strongBgDiffRatio: Float = 0f,
        val midBgDiffRatio: Float = 0f,
        val promoRatio: Float = 0f,
        val avgRowRuns: Float = 0f,
    )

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

        // 1. Estimate TRUE icon background color from upper margin & side flanks using median RGB.
        //    Unlike the center mean, this is NOT polluted by big white centered logos (Taobao / Bilibili / JD).
        val bgRs = ArrayList<Int>(2048)
        val bgGs = ArrayList<Int>(2048)
        val bgBs = ArrayList<Int>(2048)
        var warmPromoBg = 0

        fun addBgSample(c: Int) {
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            bgRs.add(r)
            bgGs.add(g)
            bgBs.add(b)
            Color.colorToHSV(c, hsv)
            if (isPromoHue(hsv)) warmPromoBg++
        }

        for (y in (h * 0.06f).toInt() until (h * 0.22f).toInt()) {
            val row = y * w
            for (x in (w * 0.22f).toInt() until (w * 0.78f).toInt()) {
                val c = pixels[row + x]
                if (Color.alpha(c) >= 180) addBgSample(c)
            }
        }
        val lx0 = (w * 0.04f).toInt()
        val lx1 = (w * 0.16f).toInt()
        val rx0 = (w * 0.84f).toInt()
        val rx1 = (w * 0.96f).toInt()
        for (y in (h * 0.22f).toInt() until (h * 0.62f).toInt()) {
            val row = y * w
            for (x in lx0 until lx1) {
                val c = pixels[row + x]
                if (Color.alpha(c) >= 180) addBgSample(c)
            }
            for (x in rx0 until rx1) {
                val c = pixels[row + x]
                if (Color.alpha(c) >= 180) addBgSample(c)
            }
        }

        val bgCount = bgRs.size
        val bgR: Double
        val bgG: Double
        val bgB: Double
        if (bgCount > 0) {
            bgRs.sort()
            bgGs.sort()
            bgBs.sort()
            val mid = bgCount / 2
            bgR = bgRs[mid].toDouble()
            bgG = bgGs[mid].toDouble()
            bgB = bgBs[mid].toDouble()
        } else {
            bgR = 128.0
            bgG = 128.0
            bgB = 128.0
        }

        var bgUniformHits = 0
        for (i in 0 until bgCount) {
            if (abs(bgRs[i] - bgR) + abs(bgGs[i] - bgG) + abs(bgBs[i] - bgB) < 95.0) {
                bgUniformHits++
            }
        }
        val bgUniformRatio = if (bgCount > 0) bgUniformHits.toFloat() / bgCount else 0f
        val bgPromoRatio = if (bgCount > 0) warmPromoBg.toFloat() / bgCount else 0f

        // Detect smooth vertical-gradient clean icons (e.g. Calendar, metallic Settings)
        val isSmoothGradient = detectSmoothVerticalGradient(pixels, w, h)

        // Center edge baseline for corner spike comparison
        var centerEdgeSum = 0.0
        var centerEdgeCount = 0
        for (y in (h * 0.25f).toInt() until (h * 0.72f).toInt()) {
            val row = y * w
            for (x in (w * 0.25f).toInt() until (w * 0.75f).toInt()) {
                val c = pixels[row + x]
                if (Color.alpha(c) < 128) continue
                if (x + 1 < w && y + 1 < h) {
                    val cr = pixels[row + x + 1]
                    val cd = pixels[(y + 1) * w + x]
                    if (Color.alpha(cr) > 128 && Color.alpha(cd) > 128) {
                        centerEdgeSum += colorDiff(c, cr) + colorDiff(c, cd)
                        centerEdgeCount++
                    }
                }
            }
        }
        val avgCenterEdge = if (centerEdgeCount > 0) centerEdgeSum / centerEdgeCount else 20.0

        val tags = mutableListOf<String>()
        var score = 0

        // 1. Bottom horizontal / curved banner strip, pill badge, or stamped bottom text
        val (bannerScore, bannerTag) = detectBottomBanner(
            pixels = pixels,
            w = w,
            h = h,
            bgR = bgR,
            bgG = bgG,
            bgB = bgB,
            bgUniformRatio = bgUniformRatio,
            isSmoothGradient = isSmoothGradient,
            hsv = hsv,
        )
        if (bannerScore >= 28) {
            score += bannerScore.coerceAtMost(68)
            tags += bannerTag
        }

        // 2. Check 4 corner triangles for high-contrast promotional stickers / ribbons
        data class CornerSpec(
            val label: String,
            val xRange: IntRange,
            val yRange: IntRange,
            val triCheck: (Int, Int) -> Boolean,
        )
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
                val row = y * w
                for (x in corner.xRange) {
                    if (!corner.triCheck(x, y)) continue
                    val c = pixels[row + x]
                    if (Color.alpha(c) < 160) continue
                    count++
                    Color.colorToHSV(c, hsv)
                    val diff = abs(Color.red(c) - bgR) + abs(Color.green(c) - bgG) + abs(Color.blue(c) - bgB)
                    if (diff > 150) contrastHits++
                    if (isPromoHue(hsv) && diff > 125) promoHits++

                    if (x + 1 < w && y + 1 < h) {
                        val cr = pixels[row + x + 1]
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
            // Ignore warm promo hues when the outer icon background is already red/orange/yellow
            if (promoRatio > 0.22f && bgPromoRatio < 0.45f) {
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
            tags += if (flaggedCorners.size == 1) {
                "${flaggedCorners.first()}疑似角标贴纸"
            } else {
                "${flaggedCorners.joinToString("/")}疑似角标"
            }
        }

        // 3. Top promotional ribbon / bar check
        val topBannerScore = detectTopStrip(pixels, w, h, bgR, bgG, bgB, bgPromoRatio, hsv)
        if (topBannerScore >= 24) {
            score += topBannerScore.coerceAtMost(36)
            tags += "顶部疑似活动条"
        }

        // Adjust threshold by user sensitivity (higher sensitivity => lower threshold)
        // Default sensitivity=55 => threshold=55
        val threshold = (85 - (sensitivity * 0.55f)).toInt().coerceIn(30, 75)
        val finalScore = score.coerceIn(0, 100)
        return BadgeAnalysis(
            score = finalScore,
            isSuspected = finalScore >= threshold && tags.isNotEmpty(),
            tags = tags,
            analyzedAt = System.currentTimeMillis(),
        )
    }

    private fun detectSmoothVerticalGradient(pixels: IntArray, w: Int, h: Int): Boolean {
        val xs = intArrayOf((w * 0.08f).toInt(), (w * 0.92f).toInt())
        var maxStep = 0
        var count = 0
        for (x in xs) {
            var prev = -1
            for (y in (h * 0.18f).toInt() until (h * 0.88f).toInt() step 4) {
                val c = pixels[y * w + x]
                if (Color.alpha(c) < 180) continue
                if (prev != -1) {
                    val d = colorDiff(prev, c)
                    if (d > maxStep) maxStep = d
                    count++
                }
                prev = c
            }
        }
        return count >= 12 && maxStep < 55
    }

    private fun computeRegionMetrics(
        pixels: IntArray,
        w: Int,
        h: Int,
        y0: Int,
        y1: Int,
        x0: Int,
        x1: Int,
        bgR: Double,
        bgG: Double,
        bgB: Double,
        hsv: FloatArray,
    ): RegionMetrics {
        var total = 0
        var hx = 0
        var vy = 0
        var strongBgDiff = 0
        var midBgDiff = 0
        var promo = 0
        var rowRunsSum = 0
        var rowCount = 0
        val rowLumas = ArrayList<Float>(x1 - x0)

        for (y in y0 until y1) {
            val row = y * w
            rowLumas.clear()
            for (x in x0 until x1) {
                val c = pixels[row + x]
                if (Color.alpha(c) >= 180) {
                    rowLumas.add(luma(c))
                }
            }
            if (rowLumas.size < 16) continue
            rowCount++
            rowLumas.sort()
            // Row-local median luminance so white-on-red, gold-on-purple, dark-on-yellow, etc.
            // all yield crisp stroke transitions independent of the main icon color.
            val medLuma = rowLumas[rowLumas.size / 2]

            var runs = 0
            var prevHi = -1
            for (x in x0 until x1) {
                val c = pixels[row + x]
                if (Color.alpha(c) < 180) continue
                total++
                val dBg = abs(Color.red(c) - bgR) + abs(Color.green(c) - bgG) + abs(Color.blue(c) - bgB)
                if (dBg > 130.0) strongBgDiff++
                if (dBg > 85.0) midBgDiff++
                Color.colorToHSV(c, hsv)
                if (isPromoHue(hsv) && dBg > 115.0) promo++

                if (x + 1 < w) {
                    val cr = pixels[row + x + 1]
                    if (Color.alpha(cr) >= 180 && colorDiff(c, cr) > 80) hx++
                }
                if (y + 1 < h) {
                    val cd = pixels[(y + 1) * w + x]
                    if (Color.alpha(cd) >= 180 && colorDiff(c, cd) > 80) vy++
                }

                val curHi = if (abs(luma(c) - medLuma) > 38f) 1 else 0
                if (prevHi != -1 && curHi != prevHi) runs++
                prevHi = curHi
            }
            rowRunsSum += runs
        }

        if (total < 40) return RegionMetrics()
        val fTotal = total.toFloat()
        return RegionMetrics(
            total = total,
            horizEdgeDensity = hx / fTotal,
            vertEdgeDensity = vy / fTotal,
            strongBgDiffRatio = strongBgDiff / fTotal,
            midBgDiffRatio = midBgDiff / fTotal,
            promoRatio = promo / fTotal,
            avgRowRuns = rowRunsSum.toFloat() / max(1, rowCount),
        )
    }

    private fun detectBottomBanner(
        pixels: IntArray,
        w: Int,
        h: Int,
        bgR: Double,
        bgG: Double,
        bgB: Double,
        bgUniformRatio: Float,
        isSmoothGradient: Boolean,
        hsv: FloatArray,
    ): Pair<Int, String> {
        val topM = computeRegionMetrics(
            pixels, w, h,
            (h * 0.06f).toInt(), (h * 0.22f).toInt(),
            (w * 0.16f).toInt(), (w * 0.84f).toInt(),
            bgR, bgG, bgB, hsv,
        )
        val botWide = computeRegionMetrics(
            pixels, w, h,
            (h * 0.72f).toInt(), (h * 0.96f).toInt(),
            (w * 0.14f).toInt(), (w * 0.86f).toInt(),
            bgR, bgG, bgB, hsv,
        )
        val botLow = computeRegionMetrics(
            pixels, w, h,
            (h * 0.80f).toInt(), (h * 0.96f).toInt(),
            (w * 0.14f).toInt(), (w * 0.86f).toInt(),
            bgR, bgG, bgB, hsv,
        )
        val botPill = computeRegionMetrics(
            pixels, w, h,
            (h * 0.76f).toInt(), (h * 0.95f).toInt(),
            (w * 0.22f).toInt(), (w * 0.78f).toInt(),
            bgR, bgG, bgB, hsv,
        )
        if (botLow.total < 40 && botWide.total < 80) return 0 to ""

        // Detect horizontal divider line (both crisp y±2 and soft/gradient y±4) in y=0.68..0.88
        var bestRowJump = 0.0
        val jx0 = (w * 0.16f).toInt()
        val jx1 = (w * 0.84f).toInt()
        for (y in (h * 0.68f).toInt() until (h * 0.88f).toInt()) {
            var sSum = 0.0
            var sCnt = 0
            var wSum = 0.0
            var wCnt = 0
            val rA2 = (y - 2) * w
            val rB2 = (y + 2) * w
            val rA4 = (y - 4) * w
            val rB4 = (y + 4) * w
            for (x in jx0 until jx1) {
                val ca = pixels[rA2 + x]
                val cb = pixels[rB2 + x]
                if (Color.alpha(ca) >= 180 && Color.alpha(cb) >= 180) {
                    sSum += colorDiff(ca, cb)
                    sCnt++
                }
                val ca4 = pixels[rA4 + x]
                val cb4 = pixels[rB4 + x]
                if (Color.alpha(ca4) >= 180 && Color.alpha(cb4) >= 180) {
                    wSum += colorDiff(ca4, cb4)
                    wCnt++
                }
            }
            val jSharp = if (sCnt > 30) sSum / sCnt else 0.0
            val jWide = if (wCnt > 30) wSum / wCnt else 0.0
            val j = max(jSharp, jWide)
            if (j > bestRowJump) bestRowJump = j
        }

        // Measure full-width contrasting strip coverage across y=0.78..0.96
        var bannerRows = 0
        var edgeDiffRows = 0
        var botTotalRows = 0
        val xl = (w * 0.18f).toInt()
        val xr = (w * 0.82f).toInt()
        for (y in (h * 0.78f).toInt() until (h * 0.96f).toInt()) {
            val row = y * w
            var cnt = 0
            var diffCnt = 0
            for (x in jx0 until jx1) {
                val c = pixels[row + x]
                if (Color.alpha(c) < 180) continue
                cnt++
                val dBg = abs(Color.red(c) - bgR) + abs(Color.green(c) - bgG) + abs(Color.blue(c) - bgB)
                if (dBg > 100.0) diffCnt++
            }
            if (cnt < 24) continue
            botTotalRows++
            if (diffCnt.toFloat() / cnt >= 0.55f) bannerRows++
            val lc = pixels[row + xl]
            val rc = pixels[row + xr]
            if (Color.alpha(lc) >= 180 && Color.alpha(rc) >= 180) {
                val dl = abs(Color.red(lc) - bgR) + abs(Color.green(lc) - bgG) + abs(Color.blue(lc) - bgB)
                val dr = abs(Color.red(rc) - bgR) + abs(Color.green(rc) - bgG) + abs(Color.blue(rc) - bgB)
                if (dl > 100.0 && dr > 100.0) edgeDiffRows++
            }
        }
        val bannerRowRatio = if (botTotalRows > 0) bannerRows.toFloat() / botTotalRows else 0f
        val edgeDiffRatio = if (botTotalRows > 0) edgeDiffRows.toFloat() / botTotalRows else 0f

        val botMaxHx = max(max(botWide.horizEdgeDensity, botLow.horizEdgeDensity), botPill.horizEdgeDensity)
        val botMaxRuns = max(max(botWide.avgRowRuns, botLow.avgRowRuns), botPill.avgRowRuns)
        val topBusy = topM.horizEdgeDensity + topM.vertEdgeDensity
        val lowBusy = botLow.horizEdgeDensity + botLow.vertEdgeDensity

        val lowHasText = (botLow.avgRowRuns >= 4.5f && botLow.horizEdgeDensity >= 0.055f) ||
            (botLow.horizEdgeDensity >= 0.075f && botLow.horizEdgeDensity > topM.horizEdgeDensity + 0.04f)
        val hasTextSig = lowHasText || (botPill.avgRowRuns >= 5.5f && botPill.horizEdgeDensity >= 0.065f)

        // Smooth vertical-gradient icons with no bottom text and no crisp horizontal divider are clean
        if (isSmoothGradient && !hasTextSig && bestRowJump < 85.0) {
            return 0 to ""
        }

        var score = 0
        var hasStrip = false

        // (A) Full-width contrasting bottom strip (any color: white, red, gold, purple, dark, curved arc)
        if (bgUniformRatio >= 0.55f && edgeDiffRatio >= 0.45f && bannerRowRatio >= 0.50f && (hasTextSig || bestRowJump >= 90.0)) {
            score += 36
            hasStrip = true
        } else if (bestRowJump >= 100.0 && botLow.strongBgDiffRatio >= 0.42f) {
            score += 32
            hasStrip = true
        } else if (bestRowJump >= 75.0 && botLow.midBgDiffRatio >= 0.48f && bgUniformRatio >= 0.55f && hasTextSig) {
            score += 24
            hasStrip = true
        }

        // (B) High-frequency horizontal text strokes inside bottom region (catches text-only stamps too!)
        if (botLow.avgRowRuns >= 7.0f && botLow.horizEdgeDensity >= 0.080f && botLow.horizEdgeDensity > topM.horizEdgeDensity + 0.045f) {
            score += 28
        } else if (botLow.avgRowRuns >= 5.0f && botLow.horizEdgeDensity >= 0.060f && botLow.horizEdgeDensity > topM.horizEdgeDensity + 0.035f) {
            score += 18
        } else if (botMaxRuns >= 7.5f && botMaxHx >= 0.085f && botMaxHx > topM.horizEdgeDensity + 0.055f && edgeDiffRatio >= 0.30f) {
            score += 22
        }

        // (C) Promo-colored bottom strip
        if (botLow.promoRatio >= 0.32f && botLow.horizEdgeDensity >= 0.055f) {
            score += 24
            hasStrip = true
        } else if (botLow.promoRatio >= 0.58f && bgUniformRatio >= 0.55f) {
            score += 20
            hasStrip = true
        }

        // (D) Sharp divider jump + bottom text
        if (bestRowJump >= 75.0 && botLow.horizEdgeDensity >= 0.065f) {
            score += 16
        }

        // (E) Complexity spike vs clean upper margin
        if (bgUniformRatio >= 0.58f && lowBusy >= 0.16f && lowBusy > topBusy + 0.10f) {
            score += 16
        }

        // (F) Centered floating pill / capsule badge at bottom
        if (botPill.midBgDiffRatio >= 0.42f && botPill.avgRowRuns >= 5.5f &&
            bgUniformRatio >= 0.62f && botPill.horizEdgeDensity >= 0.065f &&
            botLow.horizEdgeDensity >= 0.045f
        ) {
            score += 22
            hasStrip = true
        }

        val tag = if (hasStrip) "底部疑似活动横幅" else "底部疑似角标文字"
        return score to tag
    }

    private fun detectTopStrip(
        pixels: IntArray,
        w: Int,
        h: Int,
        bgR: Double,
        bgG: Double,
        bgB: Double,
        bgPromoRatio: Float,
        hsv: FloatArray,
    ): Int {
        if (bgPromoRatio > 0.45f) return 0
        val yStart = (h * 0.06f).toInt()
        val yEnd = (h * 0.22f).toInt()
        val xStart = (w * 0.20f).toInt()
        val xEnd = (w * 0.80f).toInt()
        var total = 0
        var promo = 0
        for (y in yStart until yEnd) {
            val row = y * w
            for (x in xStart until xEnd) {
                val c = pixels[row + x]
                if (Color.alpha(c) < 160) continue
                total++
                Color.colorToHSV(c, hsv)
                val diff = abs(Color.red(c) - bgR) + abs(Color.green(c) - bgG) + abs(Color.blue(c) - bgB)
                if (isPromoHue(hsv) && diff > 130.0) promo++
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
        val isRedOrOrange = (h <= 38f || h >= 338f) && s >= 0.55f && v >= 0.50f
        val isGoldYellow = (h in 38f..62f) && s >= 0.60f && v >= 0.68f
        return isRedOrOrange || isGoldYellow
    }

    private fun luma(c: Int): Float =
        0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)

    private fun colorDiff(c1: Int, c2: Int): Int {
        return abs(Color.red(c1) - Color.red(c2)) +
            abs(Color.green(c1) - Color.green(c2)) +
            abs(Color.blue(c1) - Color.blue(c2))
    }
}
