package com.iconhelper.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iconhelper.app.data.EdgeGlossBlend
import com.iconhelper.app.data.EdgeGlossConfig
import com.iconhelper.app.data.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun EdgeGlossEditorSheet(
    show: Boolean,
    initialConfig: EdgeGlossConfig,
    onDismiss: () -> Unit,
    onSave: (EdgeGlossConfig) -> Unit,
) {
    var draft by remember(show, initialConfig) { mutableStateOf(initialConfig) }
    var darkBackdrop by remember { mutableStateOf(true) }
    var previews by remember { mutableStateOf<List<Pair<String, ImageBitmap>>>(emptyList()) }

    val sampleSpecs = remember {
        listOf(
            "black" to "黑色",
            "green" to "亮绿",
            "blue" to "蓝色",
            "red" to "红色",
        )
    }

    LaunchedEffect(show, draft) {
        if (!show) return@LaunchedEffect
        val rendered = withContext(Dispatchers.Default) {
            sampleSpecs.map { (key, label) ->
                val bmp = ImageProcessor.createGlossSampleIcon(key, 192, draft)
                label to bmp.asImageBitmap()
            }
        }
        previews = rendered
    }

    OverlayBottomSheet(
        show = show,
        title = "自定义高光与压黑",
        backgroundColor = MiuixTheme.colorScheme.surface,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 650.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Live preview strip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (darkBackdrop) Color(0xFF14161B) else Color(0xFFE7EBF2))
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "实时预览（贴合 iOS 官方圆角）",
                            fontSize = 11.5.sp,
                            color = if (darkBackdrop) Color(0xFFB5BDCB) else Color(0xFF475569),
                        )
                        Text(
                            text = if (darkBackdrop) "切换浅底" else "切换深底",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.clickable { darkBackdrop = !darkBackdrop },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        if (previews.isEmpty()) {
                            repeat(4) {
                                Spacer(modifier = Modifier.size(64.dp))
                            }
                        } else {
                            previews.forEach { (label, bmp) ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = label,
                                        modifier = Modifier.size(64.dp),
                                        contentScale = ContentScale.Fit,
                                    )
                                    Text(
                                        text = label,
                                        fontSize = 10.5.sp,
                                        color = if (darkBackdrop) Color(0xFFCBD5E1) else Color(0xFF334155),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick presets (F default)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "快速预设",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val presets = listOf(
                        "F 双层默认" to EdgeGlossConfig.PRESET_F_DEFAULT,
                        "B 参考包" to EdgeGlossConfig.PRESET_B_REF,
                        "C 锐利" to EdgeGlossConfig.PRESET_C_RAZOR,
                        "D 45°斜向" to EdgeGlossConfig.PRESET_D_DIAGONAL,
                        "E OKLab保色" to EdgeGlossConfig.PRESET_E_OKLAB,
                        "G 自适应" to EdgeGlossConfig.PRESET_G_ADAPT,
                    )
                    items(presets) { (label, cfg) ->
                        FilterChipPill(
                            label = label,
                            selected = draft == cfg,
                            onClick = { draft = cfg },
                            horizontalPadding = 10.dp,
                        )
                    }
                }
            }

            // Blend mode
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "提亮混合模式",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(EdgeGlossBlend.entries) { mode ->
                        FilterChipPill(
                            label = mode.shortLabel,
                            selected = draft.blend == mode,
                            onClick = { draft = draft.copy(blend = mode) },
                            horizontalPadding = 10.dp,
                        )
                    }
                }
            }

            // Core sliders
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlossSliderRow(
                        label = "上方高光强度 (Top)",
                        valueText = "${(draft.topStrength * 100).roundToInt()}%",
                        value = draft.topStrength,
                        range = 0f..1f,
                        onValueChange = { draft = draft.copy(topStrength = roundStep(it, 0.01f)) },
                    )
                    GlossSliderRow(
                        label = "下方高光强度 (Bottom)",
                        valueText = "${(draft.bottomStrength * 100).roundToInt()}%",
                        value = draft.bottomStrength,
                        range = 0f..1f,
                        onValueChange = { draft = draft.copy(bottomStrength = roundStep(it, 0.01f)) },
                    )
                    GlossSliderRow(
                        label = "左右边缘压黑 (Side Shadow)",
                        valueText = "${(draft.sideShadow * 100).roundToInt()}%",
                        value = draft.sideShadow,
                        range = 0f..0.5f,
                        onValueChange = { draft = draft.copy(sideShadow = roundStep(it, 0.01f)) },
                    )
                    GlossSliderRow(
                        label = "高光宽度 (Width @ 312px)",
                        valueText = String.format("%.1f px", draft.widthPxAt312),
                        value = draft.widthPxAt312,
                        range = 0.8f..6.0f,
                        onValueChange = { draft = draft.copy(widthPxAt312 = roundStep(it, 0.1f)) },
                    )
                    GlossSliderRow(
                        label = "边缘锐利度 (Sharpness)",
                        valueText = String.format("%.1f", draft.sharpness),
                        value = draft.sharpness,
                        range = 1.0f..3.5f,
                        onValueChange = { draft = draft.copy(sharpness = roundStep(it, 0.1f)) },
                    )
                    GlossSliderRow(
                        label = "角度收窄 (Normal Power)",
                        valueText = String.format("%.1f", draft.normalPower),
                        value = draft.normalPower,
                        range = 1.0f..8.0f,
                        onValueChange = { draft = draft.copy(normalPower = roundStep(it, 0.2f)) },
                    )
                    GlossSliderRow(
                        label = "光源角度 (Angle)",
                        valueText = "${draft.angleDeg.roundToInt()}°",
                        value = draft.angleDeg,
                        range = -45f..45f,
                        onValueChange = { draft = draft.copy(angleDeg = it.roundToInt().toFloat()) },
                    )
                    GlossSliderRow(
                        label = "左右微白边 (Side Glow)",
                        valueText = "${(draft.sideGlow * 100).roundToInt()}%",
                        value = draft.sideGlow,
                        range = 0f..0.3f,
                        onValueChange = { draft = draft.copy(sideGlow = roundStep(it, 0.01f)) },
                    )
                    GlossSliderRow(
                        label = "深色自适应 (Dark Boost)",
                        valueText = "${(draft.darkBoostAdapt * 100).roundToInt()}%",
                        value = draft.darkBoostAdapt,
                        range = 0f..1f,
                        onValueChange = { draft = draft.copy(darkBoostAdapt = roundStep(it, 0.05f)) },
                    )
                }
            }

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    text = "恢复 F 默认",
                    onClick = { draft = EdgeGlossConfig.PRESET_F_DEFAULT },
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                )
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        onSave(draft)
                        onDismiss()
                    },
                    insideMargin = PaddingValues(horizontal = 24.dp, vertical = 11.dp),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = "保存参数",
                        fontSize = 13.5.sp,
                        color = MiuixTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun GlossSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, fontSize = 12.5.sp, color = MiuixTheme.colorScheme.onSurface)
            Text(valueText, fontSize = 12.sp, color = MiuixTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun roundStep(value: Float, step: Float): Float =
    ((value / step).roundToInt() * step)
