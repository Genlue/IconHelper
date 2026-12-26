package com.iconhelper.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class DynamicIconKind(
    val displayName: String,
    val primaryPackage: String,
    val aliasPackages: List<String>,
    val isDynamic: Boolean = false,
) {
    CALENDAR("动态日历", "com.android.calendar", listOf("com.miui.calendar", "com.google.android.calendar"), isDynamic = true),
    CLOCK("动态时钟", "com.android.deskclock", listOf("com.miui.clock", "com.google.android.deskclock"), isDynamic = true),
    APP_STORE("应用商店", "com.xiaomi.market", listOf("com.xiaomi.market.ui.DefaultLauncherIcon"), isDynamic = false),
    SETTINGS("设置", "com.android.settings", listOf("com.xiaomi.misettings"), isDynamic = false),
}

/**
 * Manages all 4 special HyperOS 4 system icons using the EXACT bundled assets from the user's
 * reference theme pack (`assets/special_icons/<pkg>/`):
 * - Calendar (`com.android.calendar`): `1.png`/`2.png` + `1/d_0..9.png` + `2/d_0..9.png` + live `<DateTime>` weekday & `#date`
 * - Clock (`com.android.deskclock`): `1.png`/`2.png` + `hora[_claro].png` + `minutero[_claro].png` + `segundero.png` + live hand rotations
 * - App Store (`com.xiaomi.market`): `1.png`/`2.png` with `#__darkmode` switch
 * - Settings (`com.android.settings`): `1.png`/`2.png` with `#__darkmode` switch
 */
object DynamicIconEngine {

    fun kindForPackage(packageName: String): DynamicIconKind? {
        return DynamicIconKind.entries.firstOrNull { kind ->
            packageName == kind.primaryPackage || kind.aliasPackages.contains(packageName)
        }
    }

    fun isDynamicEnabled(packageName: String, cfg: DynamicIconConfig): Boolean {
        val kind = kindForPackage(packageName) ?: return false
        return isKindEnabled(kind, cfg)
    }

    fun isKindEnabled(kind: DynamicIconKind, cfg: DynamicIconConfig): Boolean = when (kind) {
        DynamicIconKind.CALENDAR -> cfg.calendarEnabled
        DynamicIconKind.CLOCK -> cfg.clockEnabled
        DynamicIconKind.APP_STORE -> cfg.marketEnabled
        DynamicIconKind.SETTINGS -> cfg.settingsEnabled
    }

    fun activeDynamicCount(cfg: DynamicIconConfig): Int {
        return DynamicIconKind.entries.count { isKindEnabled(it, cfg) }
    }

    /**
     * Loads the exact `fancy_icons/<pkg>/` asset bundle for any of the 4 special system icons,
     * applying user toggles (auto dark mode, weekday accent color, bounce animation, second hand).
     */
    fun buildFancyFiles(
        context: Context,
        kind: DynamicIconKind,
        cfg: DynamicIconConfig,
    ): Map<String, ByteArray> {
        val files = linkedMapOf<String, ByteArray>()
        val base = "special_icons/${kind.primaryPackage}"

        when (kind) {
            DynamicIconKind.CALENDAR -> {
                files["manifest.xml"] = buildCalendarManifest(cfg).toByteArray(Charsets.UTF_8)
                copyAsset(context, "$base/1.png")?.let { files["1.png"] = it }
                copyAsset(context, "$base/2.png")?.let { files["2.png"] = it }
                for (d in 0..9) {
                    copyAsset(context, "$base/1/d_$d.png")?.let { files["1/d_$d.png"] = it }
                    copyAsset(context, "$base/2/d_$d.png")?.let { files["2/d_$d.png"] = it }
                }
            }

            DynamicIconKind.CLOCK -> {
                files["manifest.xml"] = buildClockManifest(cfg).toByteArray(Charsets.UTF_8)
                listOf("1.png", "2.png", "hora.png", "hora_claro.png", "minutero.png", "minutero_claro.png").forEach { f ->
                    copyAsset(context, "$base/$f")?.let { files[f] = it }
                }
                if (cfg.clockShowSecondHand) {
                    copyAsset(context, "$base/segundero.png")?.let { files["segundero.png"] = it }
                }
            }

            DynamicIconKind.APP_STORE -> {
                files["manifest.xml"] = buildStaticDualModeManifest(cfg.marketAutoDark).toByteArray(Charsets.UTF_8)
                copyAsset(context, "$base/1.png")?.let { files["1.png"] = it }
                copyAsset(context, "$base/2.png")?.let { files["2.png"] = it }
            }

            DynamicIconKind.SETTINGS -> {
                files["manifest.xml"] = buildStaticDualModeManifest(cfg.settingsAutoDark).toByteArray(Charsets.UTF_8)
                copyAsset(context, "$base/1.png")?.let { files["1.png"] = it }
                copyAsset(context, "$base/2.png")?.let { files["2.png"] = it }
            }
        }
        return files
    }

    /**
     * Composites a live preview bitmap directly from the exact reference theme pack assets:
     * - Calendar: real base card + real `d_0..9` digit images + real today weekday
     * - Clock: real dial + real hour/minute/second hands rotated to current time
     * - App Store / Settings: real light or dark bundled icon
     */
    fun renderPreviewBitmap(
        context: Context,
        kind: DynamicIconKind,
        cfg: DynamicIconConfig,
        darkMode: Boolean,
        size: Int,
    ): Bitmap? {
        val base = "special_icons/${kind.primaryPackage}"
        return when (kind) {
            DynamicIconKind.CALENDAR -> renderCalendarFromAssets(context, base, cfg, darkMode, size)
            DynamicIconKind.CLOCK -> renderClockFromAssets(context, base, cfg, darkMode, size)
            DynamicIconKind.APP_STORE, DynamicIconKind.SETTINGS -> {
                decodeAssetScaled(context, "$base/${if (darkMode) "2.png" else "1.png"}", size)
            }
        }
    }

    fun renderPreviewPng1024(
        context: Context,
        kind: DynamicIconKind,
        cfg: DynamicIconConfig,
        darkMode: Boolean = false,
    ): ByteArray? {
        val raw = renderPreviewBitmap(context, kind, cfg, darkMode, 1024) ?: return null
        return try {
            val normalized = ImageProcessor.normalizeTo1024(
                source = raw,
                applySquircleMask = false,
                preserveExistingAlpha = true,
                applyIosHighlight = false,
            )
            try {
                ImageProcessor.encodePng(normalized)
            } finally {
                normalized.recycle()
            }
        } finally {
            raw.recycle()
        }
    }

    private fun renderCalendarFromAssets(
        context: Context,
        base: String,
        cfg: DynamicIconConfig,
        darkMode: Boolean,
        size: Int,
    ): Bitmap? {
        val bg = decodeAssetScaled(context, "$base/${if (darkMode) "2.png" else "1.png"}", size) ?: return null
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bg, 0f, 0f, paint)
        bg.recycle()

        val cal = Calendar.getInstance()
        val weekday = SimpleDateFormat("EEE", Locale.getDefault()).format(cal.time)
        val day = cal.get(Calendar.DAY_OF_MONTH)

        // Draw weekday matching manifest.xml (y=58 on 256px canvas, size=48)
        val scale = size / 256f
        val accent = parseColorSafe(cfg.calendarAccentHex, Color.parseColor("#FF3A2E"))
        val weekPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 48f * scale
            typeface = Typeface.create("sans-serif", if (cfg.calendarBoldWeekday) Typeface.BOLD else Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val wFm = weekPaint.fontMetrics
        canvas.drawText(weekday, size / 2f, 58f * scale - (wFm.ascent + wFm.descent) / 2f, weekPaint)

        // Draw real reference digit PNGs (y=155 on 256px canvas, gap=10)
        val dir = if (darkMode) "2" else "1"
        val digits = if (day > 9) listOf(day / 10, day % 10) else listOf(day)
        val digitBmps = digits.mapNotNull { decodeAssetRaw(context, "$base/$dir/d_$it.png") }
        if (digitBmps.isNotEmpty()) {
            val gap = 10f * scale
            val totalW = digitBmps.sumOf { it.width } * scale + gap * (digitBmps.size - 1)
            var curX = size / 2f - totalW / 2f
            val centerY = 155f * scale
            for (dBmp in digitBmps) {
                val dw = dBmp.width * scale
                val dh = dBmp.height * scale
                val dst = android.graphics.RectF(curX, centerY - dh / 2f, curX + dw, centerY + dh / 2f)
                canvas.drawBitmap(dBmp, null, dst, paint)
                curX += dw + gap
                dBmp.recycle()
            }
        }
        return out
    }

    private fun renderClockFromAssets(
        context: Context,
        base: String,
        cfg: DynamicIconConfig,
        darkMode: Boolean,
        size: Int,
    ): Bitmap? {
        val dial = decodeAssetScaled(context, "$base/${if (darkMode) "2.png" else "1.png"}", size) ?: return null
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(dial, 0f, 0f, paint)
        dial.recycle()

        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR)
        val min = cal.get(Calendar.MINUTE)
        val sec = cal.get(Calendar.SECOND)

        val hourFile = if (darkMode) "hora.png" else "hora_claro.png"
        val minFile = if (darkMode) "minutero.png" else "minutero_claro.png"
        val cx = size / 2f
        val cy = size / 2f

        decodeAssetScaled(context, "$base/$hourFile", size)?.let { hBmp ->
            canvas.save()
            canvas.rotate(hour * 30f + min * 0.5f, cx, cy)
            canvas.drawBitmap(hBmp, 0f, 0f, paint)
            canvas.restore()
            hBmp.recycle()
        }
        decodeAssetScaled(context, "$base/$minFile", size)?.let { mBmp ->
            canvas.save()
            canvas.rotate(min * 6f, cx, cy)
            canvas.drawBitmap(mBmp, 0f, 0f, paint)
            canvas.restore()
            mBmp.recycle()
        }
        if (cfg.clockShowSecondHand) {
            decodeAssetScaled(context, "$base/segundero.png", size)?.let { sBmp ->
                canvas.save()
                canvas.rotate(sec * 6f, cx, cy)
                canvas.drawBitmap(sBmp, 0f, 0f, paint)
                canvas.restore()
                sBmp.recycle()
            }
        }
        return out
    }

    private fun buildCalendarManifest(cfg: DynamicIconConfig): String {
        val accent = safeHex(cfg.calendarAccentHex, "#FF3A2E")
        val boldAttr = if (cfg.calendarBoldWeekday) "true" else "false"
        val bgExpr = if (cfg.calendarAutoDark) "ifelse(#__darkmode==1,'2.png','1.png')" else "'1.png'"
        val digitExpr = if (cfg.calendarAutoDark) "ifelse(#__darkmode==1,'2/d.png','1/d.png')" else "'1/d.png'"

        return if (cfg.calendarBackHomeAnim) {
            """<?xml version="1.0" encoding="UTF-8" standalone="no"?>
<Icon version="2" width="256" height="256" screenWidth="1080" resDensity="480" useHardwareCanvas="true">
    <FramerateController name="panel_framerate_controller" loop="false">
        <ControlPoint frameRate="0" time="0"/>
        <ControlPoint frameRate="144" time="1"/>
        <ControlPoint frameRate="144" time="2000"/>
        <ControlPoint frameRate="0" time="2001"/>
    </FramerateController>
    <ExternalCommands>
        <Trigger action="init,present,back_home_cancel,back_home_start">
            <AnimationCommand target="panel_framerate_controller" command="play"/>
            <AnimationCommand target="iconAni1" command="play(0,0)"/>
            <AnimationCommand target="iconAni2" command="play(0,0)"/>
        </Trigger>
        <Trigger action="back_home_finish">
            <AnimationCommand target="iconAni1" command="play"/>
            <AnimationCommand target="iconAni2" command="play"/>
            <AnimationCommand target="panel_framerate_controller" command="play"/>
        </Trigger>
    </ExternalCommands>
    <Var name="iconAni1">
        <VariableAnimation initPause="true" loop="false">
            <AniFrame value="1" time="0"/>
            <AniFrame value="0" time="1" easeType="BackEaseOut"/>
            <AniFrame value="1" time="800"/>
        </VariableAnimation>
    </Var>
    <Var name="iconAni2">
        <VariableAnimation initPause="true" loop="false">
            <AniFrame value="1" time="0"/>
            <AniFrame value="0" time="1" easeType="BackEaseOut"/>
            <AniFrame value="1" time="1000"/>
        </VariableAnimation>
    </Var>
    <Var name="Szhi" expression="$digitExpr" type="string"/>
    <Var name="Zzz" expression="$bgExpr" type="string"/>
    <Image align="center" alignV="center" x="128" y="128" w="256" h="256" srcExp="@Zzz"/>
    <DateTime align="center" alignV="center" x="128" y="0+58*#iconAni2" size="50" bold="$boldAttr" width="240" marqueeSpeed="30" color="$accent" format="EEE"/>
    <Group align="center" alignV="center" y="0+155*#iconAni1" x="ifelse(#date}9, 128-(#rq1.bmp_width+10+#rq2.bmp_width)/2, 128-#rq2.bmp_width/2)">
        <Image name="rq1" alignV="center" srcExp="@Szhi" srcid="#date/10" visibility="#date}9"/>
        <Image name="rq2" alignV="center" srcExp="@Szhi" srcid="#date%10" x="ifelse(#date}9,#rq1.bmp_width+10,0)"/>
    </Group>
</Icon>
"""
        } else {
            """<?xml version="1.0" encoding="UTF-8" standalone="no"?>
<Icon version="2" width="256" height="256" screenWidth="1080" resDensity="480" useHardwareCanvas="true">
    <Var name="Szhi" expression="$digitExpr" type="string"/>
    <Var name="Zzz" expression="$bgExpr" type="string"/>
    <Image align="center" alignV="center" x="128" y="128" w="256" h="256" srcExp="@Zzz"/>
    <DateTime align="center" alignV="center" x="128" y="58" size="50" bold="$boldAttr" width="240" color="$accent" format="EEE"/>
    <Group align="center" alignV="center" y="155" x="ifelse(#date}9, 128-(#rq1.bmp_width+10+#rq2.bmp_width)/2, 128-#rq2.bmp_width/2)">
        <Image name="rq1" alignV="center" srcExp="@Szhi" srcid="#date/10" visibility="#date}9"/>
        <Image name="rq2" alignV="center" srcExp="@Szhi" srcid="#date%10" x="ifelse(#date}9,#rq1.bmp_width+10,0)"/>
    </Group>
</Icon>
"""
        }
    }

    private fun buildClockManifest(cfg: DynamicIconConfig): String {
        val dialExpr = if (cfg.clockAutoDark) "ifelse(#__darkmode==1,'2.png','1.png')" else "'1.png'"
        val hourExpr = if (cfg.clockAutoDark) "ifelse(#__darkmode==1,'hora.png','hora_claro.png')" else "'hora_claro.png'"
        val minExpr = if (cfg.clockAutoDark) "ifelse(#__darkmode==1,'minutero.png','minutero_claro.png')" else "'minutero_claro.png'"
        val frameRate = if (cfg.clockShowSecondHand) "60" else "1"
        val secNode = if (cfg.clockShowSecondHand) {
            """
  <Image align="center" alignV="center" x="256" y="256" w="512" h="512"
         pivotX="256" pivotY="256"
         src="segundero.png"
         rotation="#second*6" />"""
        } else {
            ""
        }

        return """<?xml version="1.0" encoding="utf-8"?>
<Clock version="2" frameRate="$frameRate" width="512" height="512" screenWidth="1080" useHardwareCanvas="true">
  <Image align="center" alignV="center" x="256" y="256" w="512" h="512" srcExp="$dialExpr" />
  <Image align="center" alignV="center" x="256" y="256" w="512" h="512"
         pivotX="256" pivotY="256"
         srcExp="$hourExpr"
         rotation="#hour12*30+#minute*0.5" />
  <Image align="center" alignV="center" x="256" y="256" w="512" h="512"
         pivotX="256" pivotY="256"
         srcExp="$minExpr"
         rotation="#minute*6" />$secNode
</Clock>
"""
    }

    private fun buildStaticDualModeManifest(autoDark: Boolean): String {
        return if (autoDark) {
            """<?xml version="1.0" encoding="UTF-8" standalone="no"?>
<Icon version="1" frameRate="0" width="312" height="312" screenWidth="1080">
    <Image x="0" y="0" w="312" h="312" src="1.png" visibility="#__darkmode==0"/>
    <Image x="0" y="0" w="312" h="312" src="2.png" visibility="#__darkmode==1"/>
</Icon>
"""
        } else {
            """<?xml version="1.0" encoding="UTF-8" standalone="no"?>
<Icon version="1" frameRate="0" width="312" height="312" screenWidth="1080">
    <Image x="0" y="0" w="312" h="312" src="1.png"/>
</Icon>
"""
        }
    }

    private fun copyAsset(context: Context, path: String): ByteArray? =
        runCatching { context.assets.open(path).use { it.readBytes() } }.getOrNull()

    private fun decodeAssetRaw(context: Context, path: String): Bitmap? =
        runCatching { context.assets.open(path).use { BitmapFactory.decodeStream(it) } }.getOrNull()

    private fun decodeAssetScaled(context: Context, path: String, size: Int): Bitmap? {
        val raw = decodeAssetRaw(context, path) ?: return null
        return if (raw.width != size || raw.height != size) {
            Bitmap.createScaledBitmap(raw, size, size, true).also {
                if (it !== raw) raw.recycle()
            }
        } else {
            raw
        }
    }

    private fun safeHex(hex: String, fallback: String): String {
        val clean = hex.trim()
        return if (Regex("^#[0-9A-Fa-f]{6}$").matches(clean)) clean.uppercase() else fallback
    }

    private fun parseColorSafe(hex: String, fallback: Int): Int {
        return runCatching { Color.parseColor(safeHex(hex, "")) }.getOrDefault(fallback)
    }
}
