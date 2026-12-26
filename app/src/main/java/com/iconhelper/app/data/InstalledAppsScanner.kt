package com.iconhelper.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scans all launchable apps visible on the desktop, including common HyperOS / Android system apps.
 */
object InstalledAppsScanner {

    suspend fun scan(context: Context, includeSystemApps: Boolean = true): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveList = runCatching {
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }.getOrDefault(emptyList())

            val seen = linkedMapOf<String, InstalledAppInfo>()
            for (ri in resolveList) {
                val ai = ri.activityInfo?.applicationInfo ?: continue
                val pkg = ai.packageName
                if (pkg == context.packageName) continue
                val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                    (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                if (!includeSystemApps && isSystem) continue

                if (!seen.containsKey(pkg)) {
                    val label = runCatching { pm.getApplicationLabel(ai).toString() }
                        .getOrDefault(pkg)
                        .trim()
                        .ifEmpty { pkg }
                    seen[pkg] = InstalledAppInfo(
                        packageName = pkg,
                        label = label,
                        isSystemApp = isSystem,
                    )
                }
            }

            // Ensure well-known HyperOS desktop system packages are also picked up if installed
            if (includeSystemApps) {
                val extraSystemPkgs = listOf(
                    "com.android.settings",
                    "com.android.camera",
                    "com.miui.gallery",
                    "com.android.calendar",
                    "com.android.deskclock",
                    "com.miui.weather2",
                    "com.miui.calculator",
                    "com.android.contacts",
                    "com.android.mms",
                    "com.android.browser",
                    "com.android.fileexplorer",
                    "com.miui.notes",
                    "com.android.soundrecorder",
                    "com.miui.securitycenter",
                    "com.android.thememanager",
                    "com.xiaomi.market",
                )
                for (pkg in extraSystemPkgs) {
                    if (seen.containsKey(pkg)) continue
                    val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
                    val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg).trim()
                    seen[pkg] = InstalledAppInfo(
                        packageName = pkg,
                        label = label.ifEmpty { pkg },
                        isSystemApp = true,
                    )
                }
            }

            seen.values.sortedWith(compareBy<InstalledAppInfo> { it.isSystemApp }.thenBy { it.label.lowercase() })
        }
}
