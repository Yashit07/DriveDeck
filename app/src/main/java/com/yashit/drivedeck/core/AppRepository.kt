package com.yashit.drivedeck.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.yashit.drivedeck.data.AppEntry
import com.yashit.drivedeck.data.PrefsStore

/**
 * API 30-safe app discovery & launcher helper.
 * Uses `<queries>` visibility declared in AndroidManifest.xml.
 * Handles missing apps cleanly with plain-words errors — never crashes.
 */
class AppRepository(
    private val context: Context,
    private val prefs: PrefsStore
) {
    private val pm: PackageManager = context.packageManager
    private val iconCache = LruCache<String, Drawable>(64)

    fun loadLaunchableApps(includeHidden: Boolean = false): List<AppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        val favs = prefs.drawerFavourites
        val hidden = prefs.drawerHidden
        val order = prefs.drawerOrder.withIndex().associate { it.value to it.index }

        return resolved
            .filter { it.activityInfo.packageName != context.packageName }
            .map { ri ->
                val pkg = ri.activityInfo.packageName
                val act = ri.activityInfo.name
                val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
                AppEntry(
                    label = label,
                    packageName = pkg,
                    activityName = act,
                    isFavourite = pkg in favs,
                    isHidden = pkg in hidden,
                    customOrder = order[pkg] ?: Int.MAX_VALUE
                )
            }
            .distinctBy { "${it.packageName}/${it.activityName}" }
            .filter { includeHidden || !it.isHidden }
            .sortedWith(
                compareByDescending<AppEntry> { it.isFavourite }
                    .thenBy { it.customOrder }
                    .thenBy { it.label.lowercase() }
            )
    }

    fun getAppIcon(pkg: String, activityName: String? = null): Drawable? {
        val key = "$pkg/${activityName ?: ""}"
        iconCache.get(key)?.let { return it }
        val icon = runCatching {
            if (!activityName.isNullOrBlank()) {
                pm.getActivityIcon(ComponentName(pkg, activityName))
            } else {
                pm.getApplicationIcon(pkg)
            }
        }.getOrNull() ?: runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
        icon?.let { iconCache.put(key, it) }
        return icon
    }

    fun trimIconCache() {
        iconCache.evictAll()
    }

    fun isPackageInstalled(pkg: String): Boolean {
        if (pkg.isBlank()) return false
        return runCatching {
            pm.getPackageInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }

    fun getPackageVersion(pkg: String): String? = runCatching {
        pm.getPackageInfo(pkg, 0).versionName ?: "?"
    }.getOrNull()

    /** Friendly app display name for Settings rows & labels (never shows raw package IDs). */
    fun getFriendlyAppName(pkg: String?, fallback: String = "Not set"): String {
        if (pkg.isNullOrBlank()) return fallback
        runCatching {
            val ai = pm.getApplicationInfo(pkg, 0)
            val lbl = pm.getApplicationLabel(ai).toString()
            if (lbl.isNotBlank()) return lbl
        }
        return when (pkg) {
            PrefsStore.DEFAULT_CARLETTER_PKG -> "CarLetter"
            PrefsStore.DEFAULT_BT_PKG -> "Phone"
            PrefsStore.DEFAULT_BT_MUSIC_PKG -> "BT Music"
            PrefsStore.STOCK_LAUNCHER_PKG -> "Stock Home"
            else -> fallback
        }
    }

    fun getHomeApps(): List<Pair<String, String>> {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = runCatching { pm.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY) }
            .getOrDefault(emptyList())
        return resolved.map {
            it.activityInfo.packageName to runCatching { it.loadLabel(pm).toString() }.getOrDefault(it.activityInfo.packageName)
        }.distinctBy { it.first }
    }

    fun getCurrentDefaultHomePackage(): String? {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val ri = runCatching { pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
        return ri?.activityInfo?.packageName
    }

    /** Launches an app or explicit component safely. Returns null on success or plain-words error. */
    fun launchApp(pkg: String, activityName: String? = null): String? {
        if (pkg.isBlank()) return "No app configured for this button."
        return try {
            val intent = if (!activityName.isNullOrBlank()) {
                val cls = if (activityName.contains("/")) activityName.substringAfter("/") else activityName
                val resolvedCls = if (cls.startsWith(".")) pkg + cls else cls
                Intent(Intent.ACTION_MAIN).apply {
                    component = ComponentName(pkg, resolvedCls)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                pm.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (intent == null) {
                return "App \"$pkg\" is not installed on this unit."
            }
            context.startActivity(intent)
            null
        } catch (_: Throwable) {
            // Fallback to plain package launch if explicit activity fails
            try {
                val fallback = pm.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (fallback != null) {
                    context.startActivity(fallback)
                    null
                } else {
                    "App \"$pkg\" could not be opened or is missing."
                }
            } catch (_: Throwable) {
                "App \"$pkg\" could not be opened or is missing."
            }
        }
    }

    fun launchStockLauncher(): String? {
        if (isPackageInstalled(PrefsStore.STOCK_LAUNCHER_PKG)) {
            return launchApp(PrefsStore.STOCK_LAUNCHER_PKG)
        }
        val other = getHomeApps().firstOrNull { it.first != context.packageName && it.first != "android" }
        if (other != null) return launchApp(other.first)
        return try {
            context.startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        } catch (_: Throwable) {
            "Open Android Settings → Apps → Default apps → Home app to return to stock launcher."
        }
    }

    fun openCarPlay(): String? {
        val pkg = prefs.carPlayPackage.ifBlank { PrefsStore.DEFAULT_CARLETTER_PKG }
        return launchApp(pkg)
    }

    fun openAndroidAuto(): String? {
        val pkg = prefs.androidAutoPackage.ifBlank { PrefsStore.DEFAULT_CARLETTER_PKG }
        return launchApp(pkg)
    }

    fun openMapCard(): String? {
        val pkg = prefs.mapCardPackage.ifBlank { prefs.carPlayPackage.ifBlank { PrefsStore.DEFAULT_CARLETTER_PKG } }
        return launchApp(pkg)
    }

    fun openBluetoothPhone(): String? {
        val pkg = prefs.phoneBtPackage.ifBlank { PrefsStore.DEFAULT_BT_PKG }
        val act = prefs.phoneBtActivity
        return launchApp(pkg, if (pkg == PrefsStore.DEFAULT_BT_PKG) act else null)
    }

    fun openNavigation(): String? {
        val pkg = prefs.navPackage.ifBlank { prefs.carPlayPackage.ifBlank { PrefsStore.DEFAULT_CARLETTER_PKG } }
        return launchApp(pkg)
    }
}
