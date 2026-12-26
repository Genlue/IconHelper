package com.iconhelper.app.ui.components

import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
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
import com.iconhelper.app.data.InstalledAppsScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File

/**
 * Disciplined HyperOS / Miuix semantic color palette.
 */
object AppPalette {
    val Success = Color(0xFF1A9E65)
    val Warning = Color(0xFFD9820B)
    val Danger = Color(0xFFD93F3C)
}

private val appIconCache = mutableMapOf<String, ImageBitmap>()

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
                    val d: Drawable = InstalledAppsScanner.loadLauncherDrawable(context, packageName)
                        ?: return@runCatching null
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
            .background(MiuixTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val current = bitmap
        if (current != null) {
            ImageIconBitmap(bitmap = current, description = packageName)
        } else {
            Text(
                text = packageName.substringAfterLast('.').take(1).uppercase(),
                fontSize = (size.value * 0.34f).sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun ImageIconBitmap(bitmap: ImageBitmap, description: String) {
    androidx.compose.foundation.Image(
        bitmap = bitmap,
        contentDescription = description,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
    )
}

/**
 * Displays a fetched / local / cropped workspace PNG icon.
 */
@Composable
fun WorkspaceIconPreview(
    iconFilePath: String?,
    updatedAt: Long,
    size: Dp = 46.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape((size.value * 0.23f).dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .border(0.5.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.25f), shape),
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
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
            .background(color.copy(alpha = 0.12f))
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
    horizontalPadding: Dp = 11.dp,
) {
    val bg = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.surfaceContainerHigh
    }
    val fg = if (selected) {
        MiuixTheme.colorScheme.onPrimary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            softWrap = false,
        )
    }
}

object NavIcons {
    val Apps: ImageVector by lazy {
        ImageVector.Builder("NavApps", 24.dp, 24.dp, 24f, 24f).apply {
            val s = 7f
            listOf(3.5f to 3.5f, 13.5f to 3.5f, 3.5f to 13.5f, 13.5f to 13.5f).forEach { (x, y) ->
                path(
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.85f,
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

    val Review: ImageVector by lazy {
        ImageVector.Builder("NavReview", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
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

    val Theme: ImageVector by lazy {
        ImageVector.Builder("NavTheme", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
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
