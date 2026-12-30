package com.yashit.drivedeck.core

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import com.yashit.drivedeck.BuildConfig
import com.yashit.drivedeck.R
import com.yashit.drivedeck.data.PrefsStore
import com.yashit.drivedeck.ui.UiHelpers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"
}

/** Pure Kotlin SemVer parser & comparator — unit tested directly. */
object VersionComparator {
    private val SEMVER_REGEX = Regex("^[vV]?(\\d+)\\.(\\d+)\\.(\\d+)(?:-[A-Za-z0-9._-]+)?$")

    fun parse(raw: String?): SemVer? {
        if (raw.isNullOrBlank()) return null
        val match = SEMVER_REGEX.matchEntire(raw.trim()) ?: return null
        val maj = match.groupValues[1].toIntOrNull() ?: return null
        val min = match.groupValues[2].toIntOrNull() ?: return null
        val pat = match.groupValues[3].toIntOrNull() ?: return null
        return SemVer(maj, min, pat)
    }

    /**
     * Returns:
     *  - `true` if `remoteTag` is strictly newer than `installedVersion`
     *  - `false` if equal, older, or either version string is malformed.
     */
    fun isNewer(remoteTag: String?, installedVersion: String?): Boolean {
        val remote = parse(remoteTag) ?: return false
        val local = parse(installedVersion) ?: return false
        return remote > local
    }
}

data class ReleaseInfo(
    val tag: String,
    val versionName: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val isSimulated: Boolean = false
)

data class UpdateState(
    val isChecking: Boolean = false,
    val availableRelease: ReleaseInfo? = null,
    val lastCheckMs: Long = 0L,
    val lastResultMessage: String = "Not checked yet",
    val lastError: String? = null,
    val latestTagSeen: String? = null,
    val justUpdatedToVersion: String? = null
)

/**
 * Pure JSON parser for GitHub `/repos/<owner>/<repo>/releases/latest` responses.
 * Returns null if malformed or missing a safe GitHub HTTPS `.apk` asset.
 */
object GitHubReleaseParser {
    fun parseLatest(jsonText: String): Result<ReleaseInfo> {
        return try {
            val root = JSONObject(jsonText)
            val tag = root.optString("tag_name", "").trim()
            val parsed = VersionComparator.parse(tag)
                ?: return Result.failure(IllegalArgumentException("Release tag '$tag' is malformed."))
            val notes = root.optString("body", "").trim().ifBlank { "No release notes provided." }
            val assets = root.optJSONArray("assets")
                ?: return Result.failure(IllegalArgumentException("Release $tag has no APK attachment yet."))
            var chosen: ReleaseInfo? = null
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name", "")
                val url = a.optString("browser_download_url", "")
                val size = a.optLong("size", 0L)
                if (name.lowercase(Locale.US).endsWith(".apk") && isAllowedDownloadUrl(url)) {
                    val info = ReleaseInfo(
                        tag = tag,
                        versionName = parsed.toString(),
                        notes = notes,
                        apkName = name,
                        apkUrl = url,
                        apkSizeBytes = size
                    )
                    if (name == "app-release.apk") {
                        chosen = info
                        break
                    }
                    if (chosen == null) chosen = info
                }
            }
            if (chosen == null) {
                Result.failure(IllegalArgumentException("Release $tag does not include an .apk download asset."))
            } else {
                Result.success(chosen)
            }
        } catch (e: Throwable) {
            Result.failure(IllegalArgumentException("Could not parse update info from GitHub (${e.javaClass.simpleName})."))
        }
    }

    fun isAllowedDownloadUrl(url: String): Boolean {
        return url.startsWith("https://github.com/") ||
            url.startsWith("https://objects.githubusercontent.com/") ||
            url.startsWith("https://release-assets.githubusercontent.com/")
    }
}

/**
 * In-app self-updater using public GitHub Releases API (no auth token, no secrets, free forever).
 * Never auto-installs without explicit user tap; respects driving lock on Home.
 */
class UpdateManager(
    private val context: Context,
    private val prefs: PrefsStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var periodicJob: Job? = null
    private var downloadJob: Job? = null

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private fun loadInitialState(): UpdateState {
        val current = currentInstalledVersion()
        val prev = prefs.lastSeenInstalledVersionName
        val justUpdated = if (!prev.isNullOrBlank() && VersionComparator.isNewer(current, prev)) {
            current
        } else null
        prefs.lastSeenInstalledVersionName = current

        val cachedTag = prefs.lastUpdateLatestTag
        val cachedInfo = if (!cachedTag.isNullOrBlank() &&
            !prefs.lastUpdateApkUrl.isNullOrBlank() &&
            VersionComparator.isNewer(cachedTag, current)
        ) {
            ReleaseInfo(
                tag = cachedTag,
                versionName = VersionComparator.parse(cachedTag)?.toString() ?: cachedTag.removePrefix("v"),
                notes = prefs.lastUpdateNotes.orEmpty(),
                apkName = prefs.lastUpdateApkName.ifBlank { "app-release.apk" },
                apkUrl = prefs.lastUpdateApkUrl.orEmpty(),
                apkSizeBytes = prefs.lastUpdateApkSizeBytes
            )
        } else null

        return UpdateState(
            availableRelease = cachedInfo,
            lastCheckMs = prefs.lastUpdateCheckMs,
            lastResultMessage = prefs.lastUpdateStatusText.ifBlank { "Not checked yet" },
            latestTagSeen = cachedTag,
            justUpdatedToVersion = justUpdated
        )
    }

    fun currentInstalledVersion(): String =
        BuildConfig.VERSION_NAME.substringBefore("-debug")

    fun dismissUpdatedBanner() {
        _state.value = _state.value.copy(justUpdatedToVersion = null)
    }

    fun startPeriodicChecks() {
        if (!prefs.autoUpdateCheckEnabled || periodicJob?.isActive == true) return
        periodicJob = scope.launch {
            while (true) {
                val elapsed = System.currentTimeMillis() - prefs.lastUpdateCheckMs
                if (elapsed >= CHECK_INTERVAL_MS || prefs.lastUpdateCheckMs == 0L) {
                    checkForUpdates(manual = false)
                }
                kotlinx.coroutines.delay(CHECK_INTERVAL_MS)
            }
        }
    }

    fun stopPeriodicChecks() {
        periodicJob?.cancel()
        periodicJob = null
    }

    fun checkForUpdates(manual: Boolean, onComplete: ((UpdateState) -> Unit)? = null) {
        if (_state.value.isChecking) return
        if (!isNetworkAvailable()) {
            val msg = "Offline — connect to Wi-Fi or hotspot to check for updates."
            saveStatus(msg, error = msg)
            onComplete?.invoke(_state.value)
            return
        }
        if (!manual && !prefs.autoUpdateCheckEnabled) return

        _state.value = _state.value.copy(isChecking = true, lastError = null)
        scope.launch {
            val urlStr = LATEST_RELEASE_URL
            val outcome = try {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 7000
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "DriveDeck/${currentInstalledVersion()} (Personal-HeadUnit)")
                }
                val code = conn.responseCode
                val body = when (code) {
                    200 -> conn.inputStream.bufferedReader().readText()
                    404 -> {
                        conn.disconnect()
                        throw IllegalStateException("No releases published yet on GitHub.")
                    }
                    403 -> {
                        conn.disconnect()
                        throw IllegalStateException("GitHub rate limit reached. Try again later.")
                    }
                    else -> {
                        conn.disconnect()
                        throw IllegalStateException("GitHub returned HTTP $code. Try again later.")
                    }
                }
                conn.disconnect()
                GitHubReleaseParser.parseLatest(body)
            } catch (e: Throwable) {
                Result.failure(e)
            }

            withContext(Dispatchers.Main) {
                val now = System.currentTimeMillis()
                outcome.onSuccess { info ->
                    val current = currentInstalledVersion()
                    prefs.lastUpdateCheckMs = now
                    prefs.lastUpdateLatestTag = info.tag
                    prefs.lastUpdateNotes = info.notes
                    prefs.lastUpdateApkUrl = info.apkUrl
                    prefs.lastUpdateApkSizeBytes = info.apkSizeBytes
                    prefs.lastUpdateApkName = info.apkName
                    if (VersionComparator.isNewer(info.tag, current)) {
                        val msg = "Update available: ${info.tag} (installed v$current)"
                        prefs.lastUpdateStatusText = msg
                        _state.value = _state.value.copy(
                            isChecking = false,
                            availableRelease = info,
                            lastCheckMs = now,
                            lastResultMessage = msg,
                            lastError = null,
                            latestTagSeen = info.tag
                        )
                    } else {
                        val msg = "Up to date (v$current; latest ${info.tag})"
                        prefs.lastUpdateStatusText = msg
                        _state.value = _state.value.copy(
                            isChecking = false,
                            availableRelease = null,
                            lastCheckMs = now,
                            lastResultMessage = msg,
                            lastError = null,
                            latestTagSeen = info.tag
                        )
                    }
                }.onFailure { err ->
                    val msg = err.message ?: "Unable to check for updates right now."
                    prefs.lastUpdateCheckMs = now
                    prefs.lastUpdateStatusText = "Failed: $msg"
                    _state.value = _state.value.copy(
                        isChecking = false,
                        lastCheckMs = now,
                        lastResultMessage = "Failed: $msg",
                        lastError = msg
                    )
                }
                onComplete?.invoke(_state.value)
            }
        }
    }

    /** Parses a raw JSON payload directly (used by Debug tests for malformed JSON simulation). */
    fun processRawResponseForTest(jsonText: String): UpdateState {
        val now = System.currentTimeMillis()
        GitHubReleaseParser.parseLatest(jsonText).onSuccess { info ->
            val current = currentInstalledVersion()
            val newer = VersionComparator.isNewer(info.tag, current)
            val msg = if (newer) "Update available: ${info.tag} (simulated)" else "Up to date (v$current)"
            _state.value = _state.value.copy(
                isChecking = false,
                availableRelease = if (newer) info.copy(isSimulated = true) else null,
                lastCheckMs = now,
                lastResultMessage = msg,
                lastError = null,
                latestTagSeen = info.tag
            )
        }.onFailure { err ->
            val msg = err.message ?: "Malformed update response."
            _state.value = _state.value.copy(
                isChecking = false,
                lastCheckMs = now,
                lastResultMessage = "Failed: $msg",
                lastError = msg
            )
        }
        return _state.value
    }

    fun simulateUpdateForDebug(
        tag: String = "v1.2.0",
        notes: String = "• Sample simulated release notes for UI verification.\n• Improves headlight glow rendering.\n• Keeps all settings and car photo intact.",
        sizeBytes: Long = 4_480_000L
    ) {
        if (!BuildConfig.DEBUG) return
        val info = ReleaseInfo(
            tag = tag,
            versionName = tag.removePrefix("v"),
            notes = notes,
            apkName = "app-release.apk",
            apkUrl = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$tag/app-release.apk",
            apkSizeBytes = sizeBytes,
            isSimulated = true
        )
        _state.value = _state.value.copy(
            isChecking = false,
            availableRelease = info,
            lastCheckMs = System.currentTimeMillis(),
            lastResultMessage = "Update available: $tag (simulated)",
            lastError = null,
            latestTagSeen = tag
        )
    }

    fun simulateOfflineForDebug() {
        if (!BuildConfig.DEBUG) return
        val msg = "Offline — connect to Wi-Fi or hotspot to check for updates."
        _state.value = _state.value.copy(
            isChecking = false,
            lastCheckMs = System.currentTimeMillis(),
            lastResultMessage = "Failed: $msg",
            lastError = msg
        )
    }

    fun simulateJustUpdatedForDebug(version: String = BuildConfig.VERSION_NAME.substringBefore("-debug")) {
        if (!BuildConfig.DEBUG) return
        _state.value = _state.value.copy(justUpdatedToVersion = version)
    }

    private fun saveStatus(status: String, error: String?) {
        val now = System.currentTimeMillis()
        prefs.lastUpdateCheckMs = now
        prefs.lastUpdateStatusText = status
        _state.value = _state.value.copy(
            isChecking = false,
            lastCheckMs = now,
            lastResultMessage = status,
            lastError = error
        )
    }

    fun canInstallUnknownApps(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else true
    }

    fun showUpdateDialog(activity: Activity, theme: ResolvedTheme, release: ReleaseInfo) {
        val sizeMb = if (release.apkSizeBytes > 0) String.format(Locale.US, "%.2f MB", release.apkSizeBytes / (1024.0 * 1024.0)) else "Unknown size"
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiHelpers.dp(activity, 20)
            setPadding(p, p, p, UiHelpers.dp(activity, 16))
            background = ThemeManager.roundedCard(theme.surface, theme.borderAccent, 2, UiHelpers.dp(activity, 20).toFloat())
        }
        container.addView(TextView(activity).apply {
            text = "Update Available — ${release.tag}"
            textSize = 18f; paint.isFakeBoldText = true; setTextColor(theme.textPrimary)
        })
        container.addView(TextView(activity).apply {
            text = "Installed: v${currentInstalledVersion()}  •  New: ${release.tag}  •  ${release.apkName} ($sizeMb)" +
                if (release.isSimulated) "  •  SIMULATED" else ""
            textSize = 12f; setTextColor(theme.accentGlow)
            setPadding(0, UiHelpers.dp(activity, 6), 0, UiHelpers.dp(activity, 10))
        })
        val scroll = ScrollView(activity)
        scroll.addView(TextView(activity).apply {
            text = release.notes
            textSize = 13.5f; setTextColor(theme.textSecondary)
            setLineSpacing(UiHelpers.dp(activity, 3).toFloat(), 1f)
        })
        container.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, UiHelpers.dp(activity, 130)
        ))

        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = 0; visibility = android.view.View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(theme.accent)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(theme.border)
        }
        val statusTv = TextView(activity).apply {
            textSize = 12f; setTextColor(theme.textSecondary); visibility = android.view.View.GONE
            setPadding(0, UiHelpers.dp(activity, 6), 0, 0)
        }
        container.addView(progressBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, UiHelpers.dp(activity, 10)
        ).apply { topMargin = UiHelpers.dp(activity, 12) })
        container.addView(statusTv)

        val btnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END
            setPadding(0, UiHelpers.dp(activity, 14), 0, 0)
        }
        val dialog = AlertDialog.Builder(activity, R.style.Theme_DriveDeck_Dialog)
            .setView(container)
            .create()

        val btnLater = TextView(activity).apply {
            text = "Later"; textSize = 14f; gravity = Gravity.CENTER; minHeight = UiHelpers.dp(activity, 48)
            setTextColor(theme.textPrimary)
            setPadding(UiHelpers.dp(activity, 18), 0, UiHelpers.dp(activity, 18), 0)
            background = ThemeManager.rippleButton(theme.surfaceElevated, theme.accent, theme.border, 1, UiHelpers.dp(activity, 14).toFloat())
            setOnClickListener {
                downloadJob?.cancel()
                dialog.dismiss()
            }
        }
        val btnInstall = TextView(activity).apply {
            text = "Install"; textSize = 14f; paint.isFakeBoldText = true; gravity = Gravity.CENTER; minHeight = UiHelpers.dp(activity, 48)
            setTextColor(theme.onAccent)
            setPadding(UiHelpers.dp(activity, 22), 0, UiHelpers.dp(activity, 22), 0)
            background = ThemeManager.rippleButton(theme.accent, theme.accentGlow, android.graphics.Color.TRANSPARENT, 0, UiHelpers.dp(activity, 14).toFloat())
        }
        btnInstall.setOnClickListener {
            if (!release.isSimulated && !canInstallUnknownApps()) {
                dialog.dismiss()
                showInstallPermissionWalkthrough(activity, theme)
                return@setOnClickListener
            }
            btnInstall.isEnabled = false
            btnInstall.text = "Downloading…"
            btnLater.text = "Cancel"
            progressBar.visibility = android.view.View.VISIBLE
            statusTv.visibility = android.view.View.VISIBLE

            if (release.isSimulated) {
                runSimulatedDownloadAndInstaller(progressBar, statusTv, btnInstall, btnLater, dialog, release)
            } else {
                startRealDownload(activity, theme, release, progressBar, statusTv, btnInstall, btnLater, dialog)
            }
        }
        btnRow.addView(btnLater, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(activity, 48)).apply {
            marginEnd = UiHelpers.dp(activity, 10)
        })
        btnRow.addView(btnInstall, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(activity, 48)))
        container.addView(btnRow)
        dialog.show()
    }

    private fun showInstallPermissionWalkthrough(activity: Activity, theme: ResolvedTheme) {
        UiHelpers.showStyledConfirm(
            activity = activity,
            theme = theme,
            title = "Allow DriveDeck Updates",
            message = "One-time setup:\n1. Tap Open Settings below.\n2. Turn ON \"Allow from this source\" for DriveDeck only.\n3. Return here and tap Update available → Install.\n\nNo system-wide setting is changed.",
            positiveLabel = "Open Settings",
            negativeLabel = "Later"
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching {
                    activity.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${activity.packageName}")
                        )
                    )
                }.onFailure {
                    UiHelpers.showStyledInfo(activity, theme, "Open Settings Manually", "Go to Android Settings → Apps → DriveDeck → Install unknown apps → Allow.")
                }
            }
        }
    }

    private fun startRealDownload(
        activity: Activity,
        theme: ResolvedTheme,
        release: ReleaseInfo,
        bar: ProgressBar,
        statusTv: TextView,
        btnInstall: TextView,
        btnLater: TextView,
        dialog: AlertDialog
    ) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(updatesDir, release.apkName.replace(Regex("[^A-Za-z0-9._-]"), "_"))
            try {
                val conn = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    setRequestProperty("User-Agent", "DriveDeck/${currentInstalledVersion()}")
                }
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP ${conn.responseCode}).")
                }
                val expectedTotal = if (release.apkSizeBytes > 0) release.apkSizeBytes else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) conn.contentLengthLong else conn.contentLength.toLong()
                }
                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        var downloaded = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            val pct = if (expectedTotal > 0) ((downloaded * 100L) / expectedTotal).toInt().coerceIn(0, 100) else 0
                            mainHandler.post {
                                bar.progress = pct
                                statusTv.text = String.format(
                                    Locale.US,
                                    "Downloading %d%% (%.2f / %.2f MB)…",
                                    pct, downloaded / (1024.0 * 1024.0), expectedTotal.coerceAtLeast(1L) / (1024.0 * 1024.0)
                                )
                            }
                        }
                    }
                }
                conn.disconnect()

                // Verify byte count matches GitHub metadata
                if (release.apkSizeBytes > 0 && outFile.length() != release.apkSizeBytes) {
                    outFile.delete()
                    throw IllegalStateException("Download size mismatch (incomplete download). Please retry.")
                }

                withContext(Dispatchers.Main) {
                    dialog.dismiss()
                    launchSystemInstaller(activity, theme, outFile)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                outFile.delete()
                withContext(Dispatchers.Main) {
                    statusTv.text = "Download cancelled."
                }
            } catch (e: Throwable) {
                outFile.delete()
                withContext(Dispatchers.Main) {
                    bar.progress = 0
                    statusTv.text = e.message ?: "Download interrupted. Check Wi-Fi and retry."
                    btnInstall.isEnabled = true
                    btnInstall.text = "Retry"
                    btnLater.text = "Later"
                }
            }
        }
    }

    private fun runSimulatedDownloadAndInstaller(
        bar: ProgressBar,
        statusTv: TextView,
        btnInstall: TextView,
        btnLater: TextView,
        dialog: AlertDialog,
        release: ReleaseInfo
    ) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            for (pct in listOf(15, 38, 64, 88, 100)) {
                kotlinx.coroutines.delay(180L)
                mainHandler.post {
                    bar.progress = pct
                    val gotMb = (release.apkSizeBytes * pct / 100.0) / (1024.0 * 1024.0)
                    val totMb = release.apkSizeBytes / (1024.0 * 1024.0)
                    statusTv.text = String.format(Locale.US, "Simulated download %d%% (%.2f / %.2f MB)…", pct, gotMb, totMb)
                }
            }
            withContext(Dispatchers.Main) {
                statusTv.text = "Size verified (simulated). Installer intent ready — real APK not launched in sim."
                btnInstall.isEnabled = true
                btnInstall.text = "Simulated OK"
                btnLater.text = "Close"
                // Build real FileProvider URI / intent check so intent construction is verified without throwing
                lastSimulatedInstallerIntentAction = buildInstallerIntentPreview().action
                dialog.setCancelable(true)
            }
        }
    }

    @Volatile
    var lastSimulatedInstallerIntentAction: String? = null
        private set

    fun buildInstallerIntentPreview(): Intent {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val dummy = File(dir, "sim_check.apk")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dummy)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun launchSystemInstaller(activity: Activity, theme: ResolvedTheme, apkFile: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        } catch (e: Throwable) {
            UiHelpers.showStyledInfo(
                activity, theme,
                "Could Not Launch Installer",
                "The system installer could not be opened (${e.message ?: "error"}). Your current version is unaffected — retry when ready."
            )
        }
    }

    fun formatLastChecked(): String {
        val ts = _state.value.lastCheckMs
        if (ts <= 0L) return "Never"
        return SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date(ts))
    }

    private fun isNetworkAvailable(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        // === Single config constant for GitHub Releases updater (NO auth token ever) ===
        const val GITHUB_OWNER = "Yashit07"
        const val GITHUB_REPO = "DriveDeck"
        const val LATEST_RELEASE_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
        const val CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L // 6 hours
    }
}
