package com.iconhelper.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.sqrt

/**
 * Lightweight local perceptual icon similarity comparator (zero cloud APIs):
 * Combines:
 * 1. HSV color histogram cosine similarity (dominant brand color match)
 * 2. 16x16 structural luminance vector cosine similarity (shape/layout match)
 * 3. Outer border background color match (super decisive for flat/brand icons)
 */
object IconSimilarity {

    private const val STRUCT_SIZE = 16
    private const val HUE_BINS = 12
    private const val SAT_BINS = 3
    private const val VAL_BINS = 3
    private const val HIST_SIZE = HUE_BINS * SAT_BINS * VAL_BINS

    data class IconSignature(
        val histogram: FloatArray,
        val luma: FloatArray,
        val borderRgb: FloatArray,
    )

    fun extractFromInstalledApp(context: Context, packageName: String): IconSignature? {
        if (packageName.isBlank()) return null
        val drawable: Drawable = runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
            ?: return null
        val bmp = runCatching { drawable.toBitmap(width = 64, height = 64) }.getOrNull() ?: return null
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
        val scaled = if (source.width != 64 || source.height != 64) {
            Bitmap.createScaledBitmap(source, 64, 64, true)
        } else {
            source
        }

        val pixels = IntArray(64 * 64)
        scaled.getPixels(pixels, 0, 64, 0, 0, 64, 64)

        val hist = FloatArray(HIST_SIZE)
        val hsv = FloatArray(3)
        var br = 0f; var bg = 0f; var bb = 0f; var bCount = 0
        var total = 0f

        for (y in 0 until 64) {
            for (x in 0 until 64) {
                val c = pixels[y * 64 + x]
                val a = Color.alpha(c)
                if (a < 140) continue
                Color.colorToHSV(c, hsv)
                val hBin = ((hsv[0] / 360f) * HUE_BINS).toInt().coerceIn(0, HUE_BINS - 1)
                val sBin = (hsv[1] * SAT_BINS).toInt().coerceIn(0, SAT_BINS - 1)
                val vBin = (hsv[2] * VAL_BINS).toInt().coerceIn(0, VAL_BINS - 1)
                hist[hBin * SAT_BINS * VAL_BINS + sBin * VAL_BINS + vBin] += 1f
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
        if (total > 0f) {
            for (i in hist.indices) hist[i] /= total
        }

        val structBmp = Bitmap.createScaledBitmap(scaled, STRUCT_SIZE, STRUCT_SIZE, true)
        val luma = FloatArray(STRUCT_SIZE * STRUCT_SIZE)
        var sum = 0f
        for (y in 0 until STRUCT_SIZE) {
            for (x in 0 until STRUCT_SIZE) {
                val c = structBmp.getPixel(x, y)
                val v = if (Color.alpha(c) < 100) 0f
                else (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
                luma[y * STRUCT_SIZE + x] = v
                sum += v
            }
        }
        structBmp.recycle()
        if (scaled !== source) scaled.recycle()

        // Zero-mean luminance for illumination invariance
        val mean = sum / luma.size
        for (i in luma.indices) luma[i] -= mean

        val border = if (bCount > 0) floatArrayOf(br / bCount, bg / bCount, bb / bCount) else floatArrayOf(1f, 1f, 1f)
        return IconSignature(hist, luma, border)
    }

    /** Returns perceptual similarity in 0..100. */
    fun compare(a: IconSignature, b: IconSignature): Int {
        val histSim = cosineSimilarity(a.histogram, b.histogram).coerceIn(0f, 1f)
        val structSim = ((cosineSimilarity(a.luma, b.luma) + 1f) * 0.5f).coerceIn(0f, 1f)
        val dr = a.borderRgb[0] - b.borderRgb[0]
        val dg = a.borderRgb[1] - b.borderRgb[1]
        val db = a.borderRgb[2] - b.borderRgb[2]
        val borderDist = sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat() / sqrt(3.0).toFloat()
        val borderSim = (1f - borderDist).coerceIn(0f, 1f)
        return ((histSim * 0.45f + structSim * 0.30f + borderSim * 0.25f) * 100f).toInt().coerceIn(0, 100)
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
