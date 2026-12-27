package com.iconhelper.app.util

import androidx.core.graphics.PathParser
import android.graphics.Matrix
import android.graphics.Path

/**
 * Exact iOS official squircle path used by HQ-ICON (icon.yukonga.top) and HyperOS transform_config.xml.
 */
object SquirclePath {
    /** Exact 1024x1024 iOS squircle SVG path from HQ-ICON drawOutline.jsx */
    private const val IOS_1024_PATH =
        "m1024,703.67c0,12.24,0,24.46-.08,36.68-.06,10.3-.18,20.62-.44,30.9" +
            "-.28,22.54-2.26,45.02-5.92,67.26-3.8,22.26-10.9,43.82-21.08,63.96" +
            "-20.62,40.48-53.52,73.4-94,94.02-20.14,10.16-41.68,17.26-63.92,21.06" +
            "-22.26,3.68-44.74,5.66-67.28,5.92-10.3.26-20.6.42-30.9.46" +
            "-12.24.06-24.46.06-36.68.06h-383.39c-12.22,0-24.44,0-36.68-.06" +
            "-10.3-.04-20.6-.18-30.9-.44-22.54-.28-45.02-2.28-67.28-5.94" +
            "-22.24-3.78-43.78-10.9-63.92-21.06-40.48-20.62-73.38-53.52-94-93.98" +
            "-10.18-20.16-17.28-41.72-21.08-63.98-3.66-22.22-5.64-44.7-5.92-67.24" +
            "-.26-10.3-.4-20.62-.44-30.92-.08-12.24-.08-24.44-.08-36.68v-383.35" +
            "c0-12.24,0-24.48.08-36.74.04-10.28.18-20.6.44-30.88" +
            ".28-22.52,2.26-45,5.92-67.24,3.8-22.26,10.9-43.82,21.08-63.98" +
            ",20.62-40.48,53.52-73.4,94-94.02,20.14-10.16,41.66-17.26,63.88-21.06" +
            ",22.26-3.66,44.74-5.64,67.28-5.92,10.3-.26,20.62-.4,30.9-.44" +
            ",12.24-.06,24.48-.06,36.68-.06h383.39c12.24,0,24.48,0,36.7.06" +
            ",10.3.04,20.6.18,30.9.44,22.52.28,45.02,2.28,67.26,5.92" +
            ",22.26,3.8,43.78,10.9,63.94,21.06,40.48,20.62,73.4,53.52,94.02,94.02" +
            ",10.16,20.16,17.26,41.72,21.06,63.98,3.66,22.24,5.64,44.72,5.92,67.26" +
            ",.26,10.3.38,20.62.44,30.9.08,12.24.08,24.48.08,36.68v383.37Z"

    /**
     * HyperOS transform_config.xml 100x100 mask path fitted directly to [IOS_1024_PATH]
     * (C1-smooth symmetric, diagonal corner inset ~6.55%, max error 0.23%) so un-themed
     * adaptive icons (including IconHelper itself) match themed iOS icons on the desktop.
     */
    const val HYPEROS_TRANSFORM_MASK =
        "M 0 31.3 C 0 22.00 0.10 13.00 6.55 6.55 C 13.00 0.10 22.00 0 31.3 0 " +
            "H 68.7 C 78.00 0 87.00 0.10 93.45 6.55 C 99.90 13.00 100 22.00 100 31.3 " +
            "V 68.7 C 100 78.00 99.90 87.00 93.45 93.45 C 87.00 99.90 78.00 100 68.7 100 " +
            "H 31.3 C 22.00 100 13.00 99.90 6.55 93.45 C 0.10 87.00 0 78.00 0 68.7 Z"

    private val basePath: Path by lazy {
        runCatching { PathParser.createPathFromPathData(IOS_1024_PATH) }.getOrNull() ?: Path().apply {
            addRoundRect(0f, 0f, 1024f, 1024f, 229f, 229f, Path.Direction.CW)
        }
    }

    fun createForSize(sizePx: Float): Path {
        val result = Path(basePath)
        if (sizePx != 1024f) {
            val matrix = Matrix()
            val scale = sizePx / 1024f
            matrix.setScale(scale, scale)
            result.transform(matrix)
        }
        return result
    }
}
