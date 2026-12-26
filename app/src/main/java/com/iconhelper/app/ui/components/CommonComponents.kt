package com.iconhelper.app.ui.components

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File

object AppPalette {
    val AccentBlue = Color(0xFF3478F6)
    val AccentIndigo = Color(0xFF5E5CE6)
    val AccentEmerald = Color(0xFF14B87A)
    val AccentAmber = Color(0xFFF59E0B)
    val AccentRed = Color(0xFFEF4444)
    val AccentCyan = Color(0xFF0EA5E9)
    val AccentViolet = Color(0xFF8B5CF6)
}

private val appIconCache = mutableMapOf<String, ImageBitmap>()

@Composable
fun isAppDarkTheme(): Boolean = MiuixTheme.colorScheme.surface.luminance() < 0.45f

/**
 * Luminous HyperOS 4 ambient mesh background so liquid-glass bars, cards, and sheets
 * have subtle chromatic depth to refract as content scrolls beneath them.
 */
@Composable
fun AmbientMeshBackground(modifier: Modifier = Modifier) {
    val dark = isAppDarkTheme()
    val base = if (dark) Color(0xFF0B0E17) else Color(0xFFF2F5FC)
    val c1 = if (dark) Color(0xFF1E3A8A).copy(alpha = 0.34f) else Color(0xFF7CB4FF).copy(alpha = 0.24f)
    val c2 = if (dark) Color(0xFF4C1D95).copy(alpha = 0.28f) else Color(0xFFC4B5FD).copy(alpha = 0.24f)
    val c3 = if (dark) Color(0xFF0F766E).copy(alpha = 0.22f) else Color(0xFF67E8F9).copy(alpha = 0.18f)
    val c4 = if (dark) Color(0xFF312E81).copy(alpha = 0.26f) else Color(0xFFFBCFE8).copy(alpha = 0.16f)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(base),
    ) {
        val w = size.width
        val h = size.height
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c1, Color.Transparent),
                center = Offset(w * 0.12f, h * 0.08f),
                radius = w * 0.85f,
            ),
            center = Offset(w * 0.12f, h * 0.08f),
            radius = w * 0.85f,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c2, Color.Transparent),
                center = Offset(w * 0.92f, h * 0.18f),
                radius = w * 0.78f,
            ),
            center = Offset(w * 0.92f, h * 0.18f),
            radius = w * 0.78f,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c3, Color.Transparent),
                center = Offset(w * 0.18f, h * 0.76f),
                radius = w * 0.82f,
            ),
            center = Offset(w * 0.18f, h * 0.76f),
            radius = w * 0.82f,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c4, Color.Transparent),
                center = Offset(w * 0.86f, h * 0.88f),
                radius = w * 0.76f,
            ),
            center = Offset(w * 0.86f, h * 0.88f),
            radius = w * 0.76f,
        )
    }
}

@Composable
fun SymbolIcon(
    symbol: VariableSymbol,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MiuixTheme.colorScheme.onSurface,
) {
    Icon(
        painter = rememberSymbolPainter(symbol),
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
    )
}

/**
 * Crisp HyperOS / iOS Settings-style colored rounded-square icon tile.
 */
@Composable
fun SettingsIconBadge(
    symbol: VariableSymbol,
    accent: Color,
    size: Dp = 32.dp,
    iconSize: Dp = 18.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(9.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = 0.92f),
                        accent.copy(alpha = 0.72f),
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        SymbolIcon(
            symbol = symbol,
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = Color.White,
        )
    }
}

/**
 * Displays the installed Android app's launcher icon asynchronously with memory caching.
 */
@Composable
fun InstalledAppIcon(
    packageName: String,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var bitmap by remember(packageName) { mutableStateOf(appIconCache[packageName]) }

    LaunchedEffect(packageName) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val d: Drawable = context.packageManager.getApplicationIcon(packageName)
                    d.toBitmap(width = 144, height = 144).asImageBitmap()
                }.getOrNull()
            }
            if (loaded != null) {
                appIconCache[packageName] = loaded
                bitmap = loaded
            }
        }
    }

    val shape = RoundedCornerShape((size.value * 0.23f).dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center,
    ) {
        val current = bitmap
        if (current != null) {
            Image(
                bitmap = current,
                contentDescription = packageName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = packageName.substringAfterLast('.').take(1).uppercase(),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * Displays a fetched / local / styled 1024px PNG icon from the workspace directory.
 */
@Composable
fun WorkspaceIconPreview(
    iconFilePath: String?,
    updatedAt: Long,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape((size.value * 0.23f).dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .border(0.6.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.24f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (!iconFilePath.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(iconFilePath))
                    .memoryCacheKey("$iconFilePath-$updatedAt")
                    .diskCacheKey("$iconFilePath-$updatedAt")
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        } else {
            Text(
                text = "待补",
                fontSize = 10.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
fun StatusTag(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isAppDarkTheme()
    val bg = when {
        selected -> AppPalette.AccentBlue
        dark -> Color.White.copy(alpha = 0.10f)
        else -> Color.White.copy(alpha = 0.74f)
    }
    val borderColor = when {
        selected -> Color.White.copy(alpha = 0.28f)
        dark -> Color.White.copy(alpha = 0.12f)
        else -> Color.Black.copy(alpha = 0.05f)
    }
    val fg = if (selected) Color.White else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.80f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(0.6.dp, borderColor, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun StatMetricCard(
    title: String,
    value: String,
    subtitle: String,
    symbol: VariableSymbol,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    SymbolIcon(
                        symbol = symbol,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = accent,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = value,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

object NavIcons {
    val Home: ImageVector by lazy {
        ImageVector.Builder("NavHome", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3.5f, 10.5f)
                lineTo(12f, 3.5f)
                lineTo(20.5f, 10.5f)
                moveTo(5.5f, 9.5f)
                lineTo(5.5f, 19f)
                curveTo(5.5f, 19.8f, 6.2f, 20.5f, 7f, 20.5f)
                lineTo(17f, 20.5f)
                curveTo(17.8f, 20.5f, 18.5f, 19.8f, 18.5f, 19f)
                lineTo(18.5f, 9.5f)
                moveTo(10f, 20.5f)
                lineTo(10f, 14.5f)
                lineTo(14f, 14.5f)
                lineTo(14f, 20.5f)
            }
        }.build()
    }

    val Grid: ImageVector by lazy {
        ImageVector.Builder("NavGrid", 24.dp, 24.dp, 24f, 24f).apply {
            val s = 7f
            listOf(3.5f to 3.5f, 13.5f to 3.5f, 3.5f to 13.5f, 13.5f to 13.5f).forEach { (x, y) ->
                path(
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.9f,
                    strokeLineJoin = StrokeJoin.Round,
                ) {
                    moveTo(x + 2f, y)
                    lineTo(x + s - 2f, y)
                    curveTo(x + s, y, x + s, y, x + s, y + 2f)
                    lineTo(x + s, y + s - 2f)
                    curveTo(x + s, y + s, x + s, y + s, x + s - 2f, y + s)
                    lineTo(x + 2f, y + s)
                    curveTo(x, y + s, x, y + s, x, y + s - 2f)
                    lineTo(x, y + 2f)
                    curveTo(x, y, x, y, x + 2f, y)
                    close()
                }
            }
        }.build()
    }

    val Alert: ImageVector by lazy {
        ImageVector.Builder("NavAlert", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3.5f)
                lineTo(21f, 19.5f)
                lineTo(3f, 19.5f)
                close()
                moveTo(12f, 9.5f)
                lineTo(12f, 13.8f)
                moveTo(12f, 16.7f)
                lineTo(12f, 16.9f)
            }
        }.build()
    }

    val Package: ImageVector by lazy {
        ImageVector.Builder("NavPackage", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3f)
                lineTo(20f, 7.5f)
                lineTo(20f, 16.5f)
                lineTo(12f, 21f)
                lineTo(4f, 16.5f)
                lineTo(4f, 7.5f)
                close()
                moveTo(4f, 7.5f)
                lineTo(12f, 12f)
                lineTo(20f, 7.5f)
                moveTo(12f, 12f)
                lineTo(12f, 21f)
            }
        }.build()
    }
}
