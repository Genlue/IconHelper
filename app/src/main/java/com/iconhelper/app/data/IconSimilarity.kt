package com.iconhelper.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Lightweight local perceptual icon similarity comparator (zero cloud APIs).
 * Combines:
 * 1. Soft circular chromatic hue histogram (avoids hard bin-boundary drops & separates white/gray/black
 *    from red hue bucket so white-background icons never falsely collide!)
 * 2. Full chromatic+achromatic HSV histogram cosine similarity
 * 3. 16x16 zero-mean RGB spatial layout similarity (catches red-vs-blue logos with identical shapes!)
 * 4. 16x16 structural luminance vector cosine similarity
 * 5. Outer border background color match (down-weighted when both icons share a generic white backdrop)
 * 6. Alpha-bbox trimming so round/adaptive Android icons compare fairly against iOS squircles
 */
object IconSimilarity {

    private const val STRUCT_SIZE = 16
    private const val HUE_BINS = 12
    private const val SAT_BINS = 3
    private const val ACHROMA_BINS = 4
    private const val CHROMA_HIST_SIZE = HUE_BINS * SAT_BINS
    private const val FULL_HIST_SIZE = CHROMA_HIST_SIZE + ACHROMA_BINS

    data class IconSignature(
        val fullHistogram: FloatArray,
        val hueHistogram: FloatArray,
        val chromaRatio: Float,
        val luma: FloatArray,
        val rgbLayout: FloatArray,
        val borderRgb: FloatArray,
    )

    fun extractFromInstalledApp(context: Context, packageName: String): IconSignature? {
        if (packageName.isBlank()) return null
        val drawable: Drawable = InstalledAppsScanner.loadLauncherDrawable(context, packageName)
            ?: return null
        val bmp = runCatching { drawable.toBitmap(width = 96, height = 96) }.getOrNull() ?: return null
        return try {
            extractFromBitmap(bmp)
        } finally {
            bmp.recycle()
        }
    }

    fun extractFromBytes(bytes: ByteArray): IconSignature? {
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        return try {
            extractFromBitmap(raw)
        } finally {
            raw.recycle()
        }
    }

    fun extractFromBitmap(source: Bitmap): IconSignature {
        val trimmed = trimTransparentBounds(source)
        val scaled = if (trimmed.width != 64 || trimmed.height != 64) {
            Bitmap.createScaledBitmap(trimmed, 64, 64, true)
        } else {
            trimmed
        }

        val pixels = IntArray(64 * 64)
        scaled.getPixels(pixels, 0, 64, 0, 0, 64, 64)

        val fullHist = FloatArray(FULL_HIST_SIZE)
        val hueHist = FloatArray(HUE_BINS)
        val hsv = FloatArray(3)
        var br = 0f; var bg = 0f; var bb = 0f; var bCount = 0
        var total = 0f
        var hueTotal = 0f

        for (y in 0 until 64) {
            val row = y * 64
            for (x in 0 until 64) {
                val c = pixels[row + x]
                val a = Color.alpha(c)
                if (a < 140) continue
                Color.colorToHSV(c, hsv)
                val h = (hsv[0] / 360f).coerceIn(0f, 1f)
                val s = hsv[1]
                val v = hsv[2]

                if (s < 0.18f || v < 0.12f) {
                    val vBin = (v * ACHROMA_BINS).toInt().coerceIn(0, ACHROMA_BINS - 1)
                    fullHist[CHROMA_HIST_SIZE + vBin] += 1f
                } else {
                    // Soft circular hue binning eliminates discontinuities at 30° boundaries
                    val hf = (h * HUE_BINS) % HUE_BINS
                    val h0 = hf.toInt().coerceIn(0, HUE_BINS - 1)
                    val frac = hf - h0
                    val h1 = (h0 + 1) % HUE_BINS
                    val w0 = 1f - frac
                    val w1 = frac
                    val sBin = (((s - 0.18f) / 0.82f) * SAT_BINS).toInt().coerceIn(0, SAT_BINS - 1)

                    fullHist[h0 * SAT_BINS + sBin] += w0
                    fullHist[h1 * SAT_BINS + sBin] += w1

                    val sw = 0.5f + 0.5f * s
                    hueHist[h0] += w0 * sw
                    hueHist[h1] += w1 * sw
                    hueTotal += sw
                }
                total += 1f

                // Sample inner ring (margin 6..12) to avoid rounded transparent corners
                val isRing = (x in 6..57 && y in 6..57) && (x < 12 || x > 51 || y < 12 || y > 51)
                if (isRing) {
                    br += Color.red(c) / 255f
                    bg += Color.green(c) / 255f
                    bb += Color.blue(c) / 255f
                    bCount++
                }
            }
        }
        var chromaMass = 0f
        if (total > 0f) {
            for (i in fullHist.indices) fullHist[i] /= total
            for (i in 0 until CHROMA_HIST_SIZE) chromaMass += fullHist[i]
        }
        if (hueTotal > 0f) {
            for (i in hueHist.indices) hueHist[i] /= hueTotal
        }

        val structBmp = Bitmap.createScaledBitmap(scaled, STRUCT_SIZE, STRUCT_SIZE, true)
        val cellCount = STRUCT_SIZE * STRUCT_SIZE
        val luma = FloatArray(cellCount)
        val rgb = FloatArray(cellCount * 3)
        var sumL = 0f
        var sumR = 0f
        var sumG = 0f
        var sumB = 0f

        for (y in 0 until STRUCT_SIZE) {
            for (x in 0 until STRUCT_SIZE) {
                val idx = y * STRUCT_SIZE + x
                val c = structBmp.getPixel(x, y)
                val opaque = Color.alpha(c) >= 100
                val r = if (opaque) Color.red(c) / 255f else 0.5f
                val g = if (opaque) Color.green(c) / 255f else 0.5f
                val b = if (opaque) Color.blue(c) / 255f else 0.5f
                val lv = if (opaque) (0.299f * r + 0.587f * g + 0.114f * b) else 0f

                luma[idx] = lv
                sumL += lv

                val ri = idx * 3
                rgb[ri] = r
                rgb[ri + 1] = g
                rgb[ri + 2] = b
                sumR += r
                sumG += g
                sumB += b
            }
        }
        structBmp.recycle()
        if (scaled !== trimmed) scaled.recycle()
        if (trimmed !== source) trimmed.recycle()

        val meanL = sumL / cellCount
        val meanR = sumR / cellCount
        val meanG = sumG / cellCount
        val meanB = sumB / cellCount
        for (i in 0 until cellCount) {
            luma[i] -= meanL
            val ri = i * 3
            rgb[ri] -= meanR
            rgb[ri + 1] -= meanG
            rgb[ri + 2] -= meanB
        }

        val border = if (bCount > 0) {
            floatArrayOf(br / bCount, bg / bCount, bb / bCount)
        } else {
            floatArrayOf(1f, 1f, 1f)
        }
        return IconSignature(
            fullHistogram = fullHist,
            hueHistogram = hueHist,
            chromaRatio = chromaMass,
            luma = luma,
            rgbLayout = rgb,
            borderRgb = border,
        )
    }

    /** Returns perceptual similarity in 0..100. */
    fun compare(a: IconSignature, b: IconSignature): Int {
        val histAll = cosineSimilarity(a.fullHistogram, b.fullHistogram).coerceIn(0f, 1f)
        val bothChroma = a.chromaRatio >= 0.08f && b.chromaRatio >= 0.08f
        val neitherChroma = a.chromaRatio < 0.08f && b.chromaRatio < 0.08f
        val chromaSim = when {
            bothChroma -> cosineSimilarity(a.hueHistogram, b.hueHistogram).coerceIn(0f, 1f)
            neitherChroma -> histAll
            else -> 0.15f // one icon is colorful, the other is monochrome
        }

        val lumaSim = ((cosineSimilarity(a.luma, b.luma) + 1f) * 0.5f).coerceIn(0f, 1f)
        // Clamp negative RGB layout cosine to 0 so opposite brand colors don't get free points
        val rgbSim = cosineSimilarity(a.rgbLayout, b.rgbLayout).coerceIn(0f, 1f)

        val dr = a.borderRgb[0] - b.borderRgb[0]
        val dg = a.borderRgb[1] - b.borderRgb[1]
        val db = a.borderRgb[2] - b.borderRgb[2]
        val borderDist = sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat() / sqrt(3.0).toFloat()
        val borderSim = (1f - borderDist).coerceIn(0f, 1f)

        val bothWhiteBorder = isNearWhite(a.borderRgb) && isNearWhite(b.borderRgb)
        var score = if (bothWhiteBorder) {
            chromaSim * 0.48f + rgbSim * 0.24f + lumaSim * 0.18f + borderSim * 0.10f
        } else {
            histAll * 0.18f + chromaSim * 0.28f + rgbSim * 0.22f + lumaSim * 0.12f + borderSim * 0.20f
        }

        // Guardrail: when BOTH icons have distinct brand colors that clash sharply, cap similarity
        // so same-name colliding apps (e.g., red icon on white vs blue icon on white) are flagged!
        if (bothChroma && chromaSim < 0.20f) {
            val cap = 0.36f + borderSim * 0.08f
            if (score > cap) score = cap
        }

        return (score * 100f + 0.5f).toInt().coerceIn(0, 100)
    }

    private fun isNearWhite(rgb: FloatArray): Boolean {
        val mn = minOf(rgb[0], rgb[1], rgb[2])
        val mx = maxOf(rgb[0], rgb[1], rgb[2])
        return mn > 0.85f && abs(mx - mn) < 0.12f
    }

    private fun trimTransparentBounds(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 4 || h <= 4 || !source.hasAlpha()) return source
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((pixels[row + x] ushr 24) > 32) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX <= minX || maxY <= minY) return source
        val cropW = maxX - minX + 1
        val cropH = maxY - minY + 1
        if (cropW >= w - 2 && cropH >= h - 2) return source
        return runCatching { Bitmap.createBitmap(source, minX, minY, cropW, cropH) }.getOrDefault(source)
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        if (na < 1e-6f || nb < 1e-6f) return 0f
        return dot / (sqrt(na) * sqrt(nb))
    }
}
