package com.iconhelper.app.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scans all launchable apps visible on the desktop, including HyperOS / MIUI split-activity
 * system apps such as Dialer (`com.android.contacts.activities.TwelveKeyDialer`), which shares
 * the `com.android.contacts` package with Contacts!
 */
object InstalledAppsScanner {

    data class SplitActivitySpec(
        val key: String,
        val packageName: String,
        val activityName: String,
        val defaultLabel: String,
    )

    /**
     * System apps whose desktop launcher icon is tied to a specific Activity name inside a shared
     * package — matching HyperOS/MIUI theme icon naming (`res/drawable-xxhdpi/<activityName>.png`).
     */
    val splitActivities: Map<String, SplitActivitySpec> = mapOf(
        "com.android.contacts.activities.TwelveKeyDialer" to SplitActivitySpec(
            key = "com.android.contacts.activities.TwelveKeyDialer",
            packageName = "com.android.contacts",
            activityName = "com.android.contacts.activities.TwelveKeyDialer",
            defaultLabel = "拨号",
        ),
    )

    private val splitByActivityKey: Map<String, SplitActivitySpec> = splitActivities

    fun isSplitActivityKey(key: String): Boolean = splitByActivityKey.containsKey(key)

    /**
     * Loads the real launcher Drawable for either a regular package name or a split-activity key
     * (e.g. `com.android.contacts.activities.TwelveKeyDialer`).
     */
    fun loadLauncherDrawable(context: Context, key: String): Drawable? {
        val pm = context.packageManager
        val split = splitByActivityKey[key]
        if (split != null) {
            val comp = ComponentName(split.packageName, split.activityName)
            runCatching { pm.getActivityIcon(comp) }.getOrNull()?.let { return it }
            return runCatching { pm.getApplicationIcon(split.packageName) }.getOrNull()
        }
        return runCatching { pm.getApplicationIcon(key) }.getOrNull()
    }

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
                val activityInfo = ri.activityInfo ?: continue
                val ai = activityInfo.applicationInfo ?: continue
                val pkg = ai.packageName
                val actName = activityInfo.name.orEmpty()
                if (pkg == context.packageName) continue
                val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                    (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                if (!includeSystemApps && isSystem) continue

                val splitSpec = splitByActivityKey[actName]
                val key = splitSpec?.key ?: pkg
                if (!seen.containsKey(key)) {
                    val label = if (splitSpec != null) {
                        runCatching { ri.loadLabel(pm)?.toString() }
                            .getOrNull()
                            ?.trim()
                            ?.ifEmpty { splitSpec.defaultLabel }
                            ?: splitSpec.defaultLabel
                    } else {
                        runCatching { pm.getApplicationLabel(ai).toString() }
                            .getOrDefault(pkg)
                            .trim()
                            .ifEmpty { pkg }
                    }
                    seen[key] = InstalledAppInfo(
                        packageName = key,
                        label = label,
                        isSystemApp = isSystem,
                    )
                }
            }

            // Ensure well-known HyperOS desktop system packages (including split Dialer) are picked up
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

                // Always expose split-activity entries (like Dialer inside com.android.contacts)
                // when their host package is installed, matching HyperOS theme structure!
                for ((key, spec) in splitActivities) {
                    if (seen.containsKey(key)) continue
                    val hostExists = runCatching { pm.getApplicationInfo(spec.packageName, 0) }.isSuccess
                    if (!hostExists) continue
                    val actInfo = runCatching {
                        pm.getActivityInfo(ComponentName(spec.packageName, spec.activityName), 0)
                    }.getOrNull()
                    if (actInfo != null || spec.key == "com.android.contacts.activities.TwelveKeyDialer") {
                        val label = actInfo?.let {
                            runCatching { it.loadLabel(pm)?.toString()?.trim() }.getOrNull()
                        }?.ifBlank { null } ?: spec.defaultLabel
                        seen[key] = InstalledAppInfo(
                            packageName = key,
                            label = label,
                            isSystemApp = true,
                        )
                    }
                }
            }

            seen.values.sortedWith(compareBy<InstalledAppInfo> { it.isSystemApp }.thenBy { it.label.lowercase() })
        }
}
