package com.iconhelper.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iconhelper.app.BuildConfig
import com.iconhelper.app.data.ReleaseInfo
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun UpdateDialog(
    show: Boolean,
    release: ReleaseInfo?,
    downloading: Boolean,
    progress: Float,
    downloadedBytes: Long,
    totalBytes: Long,
    hasDownloadedFile: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallNow: () -> Unit,
    onOpenBrowser: () -> Unit,
) {
    if (release == null) return
    OverlayDialog(
        show = show,
        title = if (release.isNewer) "发现新版本 v${release.versionName}" else "当前已是最新版本",
        summary = "当前 v${BuildConfig.VERSION_NAME} · 发布于 ${release.publishedAt.ifBlank { "-" }}",
        onDismissRequest = {
            if (!downloading) onDismiss()
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (release.body.isNotBlank()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = release.body,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    )
                }
            }

            if (release.apkSizeBytes > 0L) {
                val mb = String.format("%.1f", release.apkSizeBytes / (1024.0 * 1024.0))
                Text(
                    text = "安装包：${release.apkName ?: "IconHelper-${release.versionName}.apk"}（$mb MB）",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }

            if (downloading) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = progress.coerceIn(0f, 1f),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val curMb = String.format("%.1f", downloadedBytes / (1024.0 * 1024.0))
                    val totMb = if (totalBytes > 0L) String.format("%.1f", totalBytes / (1024.0 * 1024.0)) else "?"
                    val pct = (progress * 100).toInt().coerceIn(0, 100)
                    Text(
                        text = "正在下载：$curMb / $totMb MB（$pct%）",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }

            if (!errorText.isNullOrBlank()) {
                Text(
                    text = errorText,
                    fontSize = 12.sp,
                    color = AppPalette.Danger,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    text = "浏览器打开",
                    onClick = onOpenBrowser,
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (downloading) {
                        Button(
                            onClick = onCancelDownload,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text("取消下载", fontSize = 13.sp, color = AppPalette.Danger)
                        }
                    } else {
                        TextButton(
                            text = "稍后",
                            onClick = onDismiss,
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        when {
                            hasDownloadedFile -> {
                                Button(
                                    onClick = onInstallNow,
                                    insideMargin = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                ) {
                                    Text(
                                        "立即安装",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onPrimary,
                                    )
                                }
                            }
                            release.isNewer && !release.apkDownloadUrl.isNullOrBlank() -> {
                                Button(
                                    onClick = onStartDownload,
                                    insideMargin = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                ) {
                                    Text(
                                        "立即更新",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onPrimary,
                                    )
                                }
                            }
                            else -> {
                                Button(
                                    onClick = onDismiss,
                                    insideMargin = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                ) {
                                    Text(
                                        "确定",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
