package com.yashit.drivedeck.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.yashit.drivedeck.BuildConfig
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.BackupManager
import com.yashit.drivedeck.core.DiagnosticsBuilder
import com.yashit.drivedeck.core.MediaFileProcessor
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.data.AnimationLevel
import com.yashit.drivedeck.data.BadgeStyle
import com.yashit.drivedeck.data.DayNightMode
import com.yashit.drivedeck.data.HeadlightMode
import com.yashit.drivedeck.data.PillMetric
import com.yashit.drivedeck.data.PrefsStore
import com.yashit.drivedeck.data.SoundType
import com.yashit.drivedeck.data.ThemeId

/**
 * Two-column Settings screen modeled directly on the reference layout:
 *  - Left column: scrollable grouped plain-language rows (title + description + blue value)
 *  - Right column: always-visible scrollable monospace Diagnostics panel
 *  - Zero raw package-name EditTexts, zero red sliders, zero blue button bars.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var app: DriveDeckApp
    private lateinit var theme: ResolvedTheme
    private lateinit var rowsContainer: LinearLayout
    private lateinit var diagContainer: LinearLayout
    private lateinit var leftScroll: ScrollView
    private var showingAboutInPanel = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = DriveDeckApp.instance
        buildScreen()
        UiHelpers.applyImmersiveMode(this)
        handleSimScroll(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) handleSimScroll(intent)
    }

    private fun handleSimScroll(intent: Intent) {
        val pos = intent.getStringExtra("sim_scroll") ?: return
        leftScroll.postDelayed({
            val childH = rowsContainer.height
            when (pos) {
                "middle" -> leftScroll.scrollTo(0, (childH * 0.40f).toInt())
                "buttons" -> leftScroll.scrollTo(0, (childH * 0.56f).toInt())
                "bottom" -> leftScroll.scrollTo(0, childH)
                else -> leftScroll.scrollTo(0, 0)
            }
        }, 420L)
    }

    override fun onResume() {
        super.onResume()
        populateRows()
        refreshDiagnosticsPanel()
    }

    private fun buildScreen() {
        theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        UiHelpers.applyWindowDim(this, app.prefs.screenDimLevel)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(theme.bg, theme.bgCenterGlow, theme.bg)
            )
            setPadding(
                UiHelpers.dp(this@SettingsActivity, 20),
                UiHelpers.dp(this@SettingsActivity, 14),
                UiHelpers.dp(this@SettingsActivity, 20),
                UiHelpers.dp(this@SettingsActivity, 16)
            )
        }

        // Top Bar: Back + Settings title (left) | DIAGNOSTICS header (right)
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, UiHelpers.dp(this@SettingsActivity, 12))
        }
        val leftHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnBack = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            val pad = UiHelpers.dp(this@SettingsActivity, 11)
            setPadding(pad, pad, pad, pad)
            ThemeManager.styleIcon(this, theme.textPrimary)
            background = ThemeManager.rippleButton(
                theme.surfaceElevated, theme.accentGlow, theme.border, 1, UiHelpers.dp(this@SettingsActivity, 22).toFloat()
            )
            setOnClickListener { finish() }
        }
        leftHeader.addView(btnBack, LinearLayout.LayoutParams(UiHelpers.dp(this, 44), UiHelpers.dp(this, 44)))
        leftHeader.addView(TextView(this).apply {
            text = "Settings"
            textSize = 23f
            paint.isFakeBoldText = true
            setTextColor(theme.textPrimary)
            setPadding(UiHelpers.dp(this@SettingsActivity, 14), 0, 0, 0)
        })
        topBar.addView(leftHeader, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.48f))

        val rightHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiHelpers.dp(this@SettingsActivity, 18), 0, 0, 0)
        }
        rightHeader.addView(TextView(this).apply {
            text = "DIAGNOSTICS"
            textSize = 11.5f
            letterSpacing = 0.12f
            paint.isFakeBoldText = true
            setTextColor(theme.textSecondary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        rightHeader.addView(makeSmallHeaderLink("Refresh") {
            showingAboutInPanel = false
            refreshDiagnosticsPanel()
        })
        rightHeader.addView(makeSmallHeaderLink("Export") {
            val txt = DiagnosticsBuilder.buildScrubbedExport(this, app)
            val file = BackupManager.exportScrubbedDiagnosticsFile(this, txt)
            BackupManager.shareFile(this, file, "text/plain", "Share Scrubbed Diagnostics")
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = UiHelpers.dp(this@SettingsActivity, 10)
        })
        rightHeader.addView(makeSmallHeaderLink("Full") {
            startActivity(Intent(this, DiagnosticsActivity::class.java))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = UiHelpers.dp(this@SettingsActivity, 10)
        })
        topBar.addView(rightHeader, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f))
        root.addView(topBar)

        // Two-Column Body
        val body = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        // LEFT: Scrollable plain-language rows
        leftScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = true }
        rowsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, UiHelpers.dp(this@SettingsActivity, 8), UiHelpers.dp(this@SettingsActivity, 20))
        }
        leftScroll.addView(rowsContainer)
        body.addView(leftScroll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.48f))

        // RIGHT: Always-visible scrollable monospace Diagnostics panel
        val diagCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiHelpers.dp(this@SettingsActivity, 16)
            setPadding(p, p, p, p)
            background = ThemeManager.roundedCard(
                theme.surface, theme.border, 1, UiHelpers.dp(this@SettingsActivity, 22).toFloat()
            )
        }
        val diagScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
        }
        diagContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, UiHelpers.dp(this@SettingsActivity, 4), UiHelpers.dp(this@SettingsActivity, 8))
            setOnClickListener {
                if (showingAboutInPanel) {
                    showingAboutInPanel = false
                    refreshDiagnosticsPanel()
                }
            }
        }
        diagScroll.addView(diagContainer)
        diagCard.addView(diagScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))

        body.addView(diagCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f).apply {
            marginStart = UiHelpers.dp(this@SettingsActivity, 16)
        })

        root.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        populateRows()
        refreshDiagnosticsPanel()
    }

    private fun refreshAndRebuild() {
        val scrollY = if (::leftScroll.isInitialized) leftScroll.scrollY else 0
        buildScreen()
        leftScroll.post { leftScroll.scrollTo(0, scrollY) }
    }

    private fun populateRows() {
        rowsContainer.removeAllViews()
        val prefs = app.prefs
        val upd = app.updates.state.value
        val valueColor = if (theme.isNight) Color.parseColor("#7BA8FF") else theme.accent

        // 1. UPDATES
        addSectionHeader("UPDATES")
        addRow(
            "Updates",
            "DriveDeck v${app.updates.currentInstalledVersion()} • Last: ${app.updates.formatLastChecked()}",
            if (upd.availableRelease != null) "Update!" else "Check",
            valueColor
        ) {
            app.updates.checkForUpdates(manual = true) { st ->
                runOnUiThread {
                    val rel = st.availableRelease
                    if (rel != null) {
                        app.updates.showUpdateDialog(this, theme, rel)
                    } else if (st.lastError != null) {
                        UiHelpers.showStyledConfirm(
                            this, theme, "Update Check Failed", st.lastError, "Retry", "Close"
                        ) { app.updates.checkForUpdates(manual = true) }
                    } else {
                        Toast.makeText(this, st.lastResultMessage, Toast.LENGTH_LONG).show()
                    }
                    populateRows()
                    refreshDiagnosticsPanel()
                }
            }
        }
        addRow(
            "Auto-check updates",
            "Checks public GitHub Releases every 6 hours when online",
            if (prefs.autoUpdateCheckEnabled) "On" else "Off",
            valueColor
        ) {
            prefs.autoUpdateCheckEnabled = !prefs.autoUpdateCheckEnabled
            if (prefs.autoUpdateCheckEnabled) app.updates.startPeriodicChecks() else app.updates.stopPeriodicChecks()
            populateRows()
        }

        // 2. YOUR CAR
        addSectionHeader("YOUR CAR")
        addRow(
            "Owner and car",
            "Your name, title above car, variant, greeting, and plate",
            prefs.carName,
            valueColor
        ) { showOwnerAndCarDialog() }
        addRow(
            "Car photo & glow points",
            "Import photo, adjust framing, or tap headlamp glow positions",
            "Open",
            valueColor
        ) { startActivity(Intent(this, CarEditorActivity::class.java)) }
        addRow(
            "Phone QR upload",
            "Upload photo or welcome sound over local Wi-Fi hotspot",
            "Open",
            valueColor
        ) { startActivity(Intent(this, QrUploadActivity::class.java)) }
        addRow(
            "Setup guide",
            "Walk through every step again: car, sound, permissions, widgets",
            "Start",
            valueColor
        ) { startActivity(Intent(this, SetupWizardActivity::class.java)) }

        // 3. IGNITION GREETING
        addSectionHeader("IGNITION GREETING")
        addRow(
            "Greeting",
            "Plays your welcome screen and sound when you start the car",
            if (prefs.welcomeEnabled) "On" else "Off",
            valueColor
        ) { prefs.welcomeEnabled = !prefs.welcomeEnabled; populateRows() }
        addRow(
            "Sound delay",
            "Waits for speakers to switch on before playing welcome audio",
            "${prefs.greetingDelaySec} s",
            valueColor
        ) {
            showSliderDialog("Sound delay", "Seconds to wait before playing welcome audio.", prefs.greetingDelaySec, 15, "s") {
                prefs.greetingDelaySec = it; populateRows()
            }
        }
        addRow(
            "Greeting sound",
            "Choose chime, spoken voice, airline tone, or custom audio",
            prefs.soundType.label,
            valueColor
        ) { showSoundPicker() }
        addRow(
            "Import custom audio",
            "Pick an MP3/M4A/WAV/OGG clip (max 20s, normalized automatically)",
            "Import",
            valueColor
        ) { launchAudioPicker() }
        addRow(
            "Greeting volume",
            "Volume relative to your media stream during greeting playback",
            "${(prefs.greetingVolume * 100).toInt()}%",
            valueColor
        ) {
            showSliderDialog("Greeting volume", "Adjust welcome & goodbye playback volume.", (prefs.greetingVolume * 100).toInt(), 100, "%") {
                prefs.greetingVolume = it / 100f; populateRows()
            }
        }
        addRow(
            "Only after off for",
            "Skip repeat greeting during quick restarts",
            "${prefs.greetingMinGapMin} min",
            valueColor
        ) {
            showSliderDialog("Minimum gap", "Minutes off before playing welcome again.", prefs.greetingMinGapMin, 60, "min") {
                prefs.greetingMinGapMin = it; populateRows()
            }
        }
        addRow(
            "Startup logo",
            "The badge that glows in as the welcome sequence starts",
            prefs.badgeStyle.label,
            valueColor
        ) {
            val items = BadgeStyle.values()
            showChoiceDialog("Startup logo", items.map { it.label }, items.indexOf(prefs.badgeStyle)) { idx ->
                prefs.badgeStyle = items[idx]; populateRows()
            }
        }
        addRow(
            "Mute during call",
            "Silences greeting audio when a phone call is active",
            if (prefs.muteGreetingDuringCall) "On" else "Off",
            valueColor
        ) { prefs.muteGreetingDuringCall = !prefs.muteGreetingDuringCall; populateRows() }
        addRow(
            "Test greeting now",
            "Plays your welcome sound once right now",
            "Play",
            valueColor
        ) {
            app.audio.playWelcome(bypassMuteGuard = true) { n ->
                runOnUiThread { Toast.makeText(this, n, Toast.LENGTH_LONG).show() }
            }
        }

        // 4. GOODBYE
        addSectionHeader("GOODBYE")
        addRow(
            "Goodbye screen",
            "Shows today's drive summary when key-off/sleep event arrives",
            if (prefs.goodbyeEnabled) "On" else "Off",
            valueColor
        ) { prefs.goodbyeEnabled = !prefs.goodbyeEnabled; populateRows() }
        addRow(
            "Preview goodbye",
            "Plays the closing headlamp lock animation once",
            "Play",
            valueColor
        ) { startActivity(Intent(this, GoodbyeActivity::class.java)) }

        // 5. HEADLIGHTS
        addSectionHeader("HEADLIGHTS")
        addRow(
            "Car headlights on screen",
            "Watches carletter_night_mode or follows sunset / manual switch",
            prefs.headlightMode.label,
            valueColor
        ) {
            val items = HeadlightMode.values()
            showChoiceDialog("Headlight source", items.map { it.label }, items.indexOf(prefs.headlightMode)) { idx ->
                prefs.headlightMode = items[idx]
                app.signals.refreshHeadlightState()
                populateRows()
                refreshDiagnosticsPanel()
            }
        }
        addRow(
            "Manual headlights",
            "Switch screen headlights ON or OFF directly",
            if (prefs.manualHeadlightsOn) "On" else "Off",
            valueColor
        ) {
            prefs.headlightMode = HeadlightMode.MANUAL
            prefs.manualHeadlightsOn = !prefs.manualHeadlightsOn
            app.signals.refreshHeadlightState()
            populateRows()
            refreshDiagnosticsPanel()
        }
        addRow(
            "Indicator demo glow",
            "Demo only — live blinkers are unavailable on public APIs",
            if (prefs.indicatorDemoEnabled) "On" else "Off",
            valueColor
        ) {
            prefs.indicatorDemoEnabled = !prefs.indicatorDemoEnabled
            app.signals.syncBlinkerDemoFromPrefs()
            populateRows()
            refreshDiagnosticsPanel()
        }

        // 6. BUTTONS (plain friendly app names — zero raw package IDs!)
        addSectionHeader("BUTTONS")
        addRow(
            "Navigation button",
            "App launched by Navigation in the left dock",
            app.apps.getFriendlyAppName(prefs.navPackage, "CarLetter"),
            valueColor
        ) {
            UiHelpers.showAppPickerDialog(
                this, theme, "Navigation button", "Choose the app for Navigation.",
                extraOptions = listOf("Reset to CarLetter" to R.drawable.ic_refresh),
                onExtraPicked = { prefs.navPackage = PrefsStore.DEFAULT_CARLETTER_PKG; populateRows(); refreshDiagnosticsPanel() },
                onAppPicked = { prefs.navPackage = it.packageName; populateRows(); refreshDiagnosticsPanel() }
            )
        }
        addRow(
            "Music button",
            "App launched by Music in the left dock",
            app.apps.getFriendlyAppName(prefs.musicDockPackage, "BT Music"),
            valueColor
        ) {
            UiHelpers.showAppPickerDialog(
                this, theme, "Music button", "Opens BT Music or chosen app (falls back to DriveDeck Music).",
                extraOptions = listOf("Reset to BT Music" to R.drawable.ic_refresh),
                onExtraPicked = { prefs.musicDockPackage = PrefsStore.DEFAULT_BT_MUSIC_PKG; populateRows(); refreshDiagnosticsPanel() },
                onAppPicked = { prefs.musicDockPackage = it.packageName; populateRows(); refreshDiagnosticsPanel() }
            )
        }
        addRow(
            "Phone button",
            "App launched by Phone in the left dock",
            app.apps.getFriendlyAppName(prefs.phoneBtPackage, "Phone"),
            valueColor
        ) {
            UiHelpers.showAppPickerDialog(
                this, theme, "Phone button", "Choose your Bluetooth phone / dialer app.",
                extraOptions = listOf("Reset to unit Phone app" to R.drawable.ic_refresh),
                onExtraPicked = { prefs.phoneBtPackage = PrefsStore.DEFAULT_BT_PKG; populateRows(); refreshDiagnosticsPanel() },
                onAppPicked = { prefs.phoneBtPackage = it.packageName; populateRows(); refreshDiagnosticsPanel() }
            )
        }
        addRow(
            "Map card",
            "App launched when you tap the map card on Home",
            app.apps.getFriendlyAppName(prefs.mapCardPackage, "ApplePlay").let { if (it == "CarLetter") "ApplePlay" else it },
            valueColor
        ) {
            UiHelpers.showAppPickerDialog(
                this, theme, "Map card", "Choose which app opens when tapping the Home map.",
                extraOptions = listOf("Reset to ApplePlay (CarLetter)" to R.drawable.ic_refresh),
                onExtraPicked = { prefs.mapCardPackage = PrefsStore.DEFAULT_CARLETTER_PKG; populateRows(); refreshDiagnosticsPanel() },
                onAppPicked = { prefs.mapCardPackage = it.packageName; populateRows(); refreshDiagnosticsPanel() }
            )
        }
        addRow(
            "Music card",
            "App launched when tapping the Home music card",
            if (prefs.musicCardPackage.isBlank()) "DriveDeck Music" else app.apps.getFriendlyAppName(prefs.musicCardPackage),
            valueColor
        ) {
            UiHelpers.showAppPickerDialog(
                this, theme, "Music card", "Default opens DriveDeck's visualizer Music screen.",
                extraOptions = listOf("DriveDeck Music Screen (Default)" to R.drawable.ic_music),
                onExtraPicked = { prefs.musicCardPackage = ""; populateRows() },
                onAppPicked = { prefs.musicCardPackage = it.packageName; populateRows() }
            )
        }

        // 7. HOME WIDGETS
        addSectionHeader("HOME WIDGETS")
        val pills = prefs.bottomPills
        pills.forEachIndexed { idx, metric ->
            val customPkg = prefs.getPillPackage(idx)
            val valText = if (customPkg.isNotBlank()) app.apps.getFriendlyAppName(customPkg) else metric.label
            addRow(
                "Home pill ${idx + 1}",
                "Long-press on Home or tap here to change metric or app",
                valText,
                valueColor
            ) { showPillRowDialog(idx) }
        }
        addRow(
            "Online map tiles",
            "Uses OpenStreetMap tiles (no Google Play Services)",
            if (prefs.onlineMapTilesEnabled) "On" else "Off",
            valueColor
        ) { prefs.onlineMapTilesEnabled = !prefs.onlineMapTilesEnabled; populateRows() }
        addRow(
            "Outside weather",
            "Fetches local temperature from Open-Meteo when online",
            if (prefs.onlineWeatherEnabled) "On" else "Off",
            valueColor
        ) {
            prefs.onlineWeatherEnabled = !prefs.onlineWeatherEnabled
            app.locationWeather.refreshWeatherNow()
            populateRows()
        }

        // 8. CARPLAY & ANDROID AUTO
        addSectionHeader("CARPLAY & ANDROID AUTO")
        addRow(
            "CarPlay button",
            "Top-right CarPlay launcher button (default CarLetter)",
            app.apps.getFriendlyAppName(prefs.carPlayPackage, "CarLetter"),
            valueColor
        ) {
            UiHelpers.showAppPickerDialog(
                this, theme, "CarPlay button", "Choose the app launched by CarPlay.",
                extraOptions = listOf("Reset to CarLetter" to R.drawable.ic_refresh),
                onExtraPicked = { prefs.carPlayPackage = PrefsStore.DEFAULT_CARLETTER_PKG; populateRows(); refreshDiagnosticsPanel() },
                onAppPicked = { prefs.carPlayPackage = it.packageName; populateRows(); refreshDiagnosticsPanel() }
            )
        }
        addRow(
            "Android Auto button",
            "Top-right Android Auto launcher button (default CarLetter)",
            app.apps.getFriendlyAppName(prefs.androidAutoPackage, "CarLetter"),
            valueColor
        ) {
            UiHelpers.showAppPickerDialog(
                this, theme, "Android Auto button", "Choose the app launched by Android Auto.",
                extraOptions = listOf("Reset to CarLetter" to R.drawable.ic_refresh),
                onExtraPicked = { prefs.androidAutoPackage = PrefsStore.DEFAULT_CARLETTER_PKG; populateRows(); refreshDiagnosticsPanel() },
                onAppPicked = { prefs.androidAutoPackage = it.packageName; populateRows(); refreshDiagnosticsPanel() }
            )
        }

        // 9. ENGINE / OBD
        addSectionHeader("ENGINE")
        addRow(
            "Engine & OBD gauges",
            "Live readings, fault codes in plain words, and warnings",
            "Open",
            valueColor
        ) { startActivity(Intent(this, EngineActivity::class.java)) }
        addRow(
            "OBD auto-reconnect",
            "Reconnects to last paired ELM327 adapter on startup",
            if (prefs.obdAutoReconnect) "On" else "Off",
            valueColor
        ) { prefs.obdAutoReconnect = !prefs.obdAutoReconnect; populateRows() }

        // 10. PERMISSIONS
        addSectionHeader("PERMISSIONS")
        val songOk = app.media.isNotificationAccessEnabled()
        val locOk = app.locationWeather.hasLocationPermission()
        val storageOk = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        val isHome = app.apps.getCurrentDefaultHomePackage() == packageName
        addRow(
            "Song info on home screen",
            "Lets the music card show active track title & artwork",
            if (songOk) "Allowed" else "Allow",
            valueColor
        ) { runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
        addRow(
            "Location",
            "For map position, street label, sunset fallback, and weather",
            if (locOk) "Allowed" else "Allow",
            valueColor
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 302)
        }
        addRow(
            "Storage access",
            "For importing car photos and welcome audio from USB/files",
            if (storageOk) "Allowed" else "Allow",
            valueColor
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 301)
        }
        addRow(
            "Make DriveDeck home screen",
            "Opens Android Home chooser so you can pick DriveDeck",
            if (isHome) "Default" else "Tap to set",
            valueColor
        ) { runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) } }
        addRow(
            "Driving lock",
            "Asks for parked confirmation above 5 km/h before deep edits",
            if (prefs.drivingLockEnabled) "On" else "Off",
            valueColor
        ) { prefs.drivingLockEnabled = !prefs.drivingLockEnabled; populateRows() }
        addRow(
            "Android settings",
            "Open the head unit's normal system settings",
            "Open",
            valueColor
        ) { runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) } }

        // 11. DISPLAY
        addSectionHeader("DISPLAY")
        addRow(
            "Colour theme",
            "Deep Navy default, plus 7 optional accent themes",
            prefs.themeId.label,
            valueColor
        ) {
            val items = ThemeId.values()
            showChoiceDialog("Colour theme", items.map { it.label }, items.indexOf(prefs.themeId)) { idx ->
                prefs.themeId = items[idx]; refreshAndRebuild()
            }
        }
        addRow(
            "Day / night mode",
            "Always Night matches the deep-navy cockpit style",
            prefs.dayNightMode.label,
            valueColor
        ) {
            val items = DayNightMode.values()
            showChoiceDialog("Day / night mode", items.map { it.label }, items.indexOf(prefs.dayNightMode)) { idx ->
                prefs.dayNightMode = items[idx]; refreshAndRebuild()
            }
        }
        addRow(
            "Reduce motion",
            "Fewer animations for a smoother feel on slower units",
            prefs.animationLevel.label,
            valueColor
        ) {
            val items = AnimationLevel.values()
            showChoiceDialog("Animation level", items.map { it.label }, items.indexOf(prefs.animationLevel)) { idx ->
                prefs.animationLevel = items[idx]; populateRows()
            }
        }
        addRow(
            "24-hour clock",
            "Switch between 05:23 and 17:23 on the left dock rail",
            if (prefs.use24HourClock) "On" else "Off",
            valueColor
        ) { prefs.use24HourClock = !prefs.use24HourClock; populateRows() }
        addRow(
            "Screen brightness",
            "Soft window dimming for night driving",
            "${(prefs.screenDimLevel * 100).toInt()}%",
            valueColor
        ) {
            showSliderDialog("Screen brightness", "Dim level applied inside DriveDeck.", (prefs.screenDimLevel * 100).toInt().coerceIn(25, 100), 100, "%", minVal = 25) {
                prefs.screenDimLevel = it / 100f
                UiHelpers.applyWindowDim(this, prefs.screenDimLevel)
                populateRows()
            }
        }

        // 12. REMOVE & BACKUP
        addSectionHeader("REMOVE")
        addRow(
            "Export settings backup",
            "Save a local JSON copy of all preferences and button choices",
            "Export",
            valueColor
        ) {
            val f = BackupManager.exportSettingsFile(this, prefs)
            BackupManager.shareFile(this, f, "application/json", "Export DriveDeck Backup")
        }
        addRow(
            "Import settings backup",
            "Restore settings from a previously exported JSON file",
            "Import",
            valueColor
        ) { launchBackupPicker() }
        addRow(
            "Reset layout",
            "Restores default dock, pills, and drawer order (keeps photo/audio)",
            "Reset",
            valueColor
        ) {
            UiHelpers.showStyledConfirm(this, theme, "Reset Layout?", "Restores default dock buttons, bottom pills, and drawer order.", "Reset Layout") {
                prefs.resetLayoutOnly(); populateRows(); Toast.makeText(this, "Layout reset.", Toast.LENGTH_SHORT).show()
            }
        }
        addRow(
            "Reset appearance",
            "Restores Deep Navy theme and built-in style defaults (keeps photo/audio)",
            "Reset",
            valueColor
        ) {
            UiHelpers.showStyledConfirm(this, theme, "Reset Appearance?", "Restores Deep Navy theme and animation defaults.", "Reset") {
                prefs.resetAppearanceOnly(); refreshAndRebuild()
            }
        }
        addRow(
            "Return to stock launcher",
            "Switch back to your head unit's original home screen",
            "Open",
            valueColor
        ) {
            app.apps.launchStockLauncher()?.let { e -> UiHelpers.showStyledInfo(this, theme, "Stock Launcher", e) }
        }
        addRow(
            "Reset all settings",
            "Factory defaults (keeps your imported photo and audio files safe)",
            "Reset",
            Color.parseColor("#F59E0B")
        ) {
            UiHelpers.showStyledConfirm(this, theme, "Reset All Settings?", "Restores factory defaults. Imported photo & audio files stay on disk.", "Reset All") {
                prefs.resetAllSettings(deleteImportedMedia = false); refreshAndRebuild()
            }
        }

        // 13. ABOUT
        addSectionHeader("ABOUT")
        addRow(
            "About DriveDeck",
            "Version, privacy, and network endpoints — shown on the right panel",
            "Show",
            valueColor
        ) {
            showingAboutInPanel = true
            diagContainer.removeAllViews()
            diagContainer.addView(TextView(this).apply {
                typeface = Typeface.MONOSPACE
                textSize = 11.2f
                setTextColor(theme.textPrimary)
                setLineSpacing(UiHelpers.dp(this@SettingsActivity, 3).toFloat(), 1f)
                text = buildAboutText()
            })
        }
    }

    private fun shortDiagLabel(key: String, fallback: String): String = when (key) {
        "unit" -> "Unit"
        "android" -> "Android"
        "patch" -> "Patch"
        "build" -> "Build"
        "board" -> "Board"
        "cpu" -> "CPU"
        "ram" -> "RAM"
        "screen" -> "Screen"
        "layout" -> "Layout"
        "obd" -> "OBD"
        "projection" -> "CarPlay"
        "home" -> "Home app"
        "bt" -> "BT app"
        "volume" -> "Media vol"
        "storage" -> "Storage"
        "songinfo" -> "Song info"
        "headlights" -> "Headlights"
        "blinkers" -> "Blinkers"
        "overlay" -> "Overlay"
        "keyoff" -> "Key-off"
        "location" -> "Location"
        "mic" -> "Mic"
        "tts" -> "TTS"
        "media_assets" -> "Assets"
        "updates" -> "Updates"
        else -> fallback
    }

    private fun refreshDiagnosticsPanel() {
        if (showingAboutInPanel) return
        diagContainer.removeAllViews()
        val rows = DiagnosticsBuilder.buildRows(this, app)
        rows.forEach { r ->
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, UiHelpers.dp(this@SettingsActivity, 4))
            }
            val keyTv = TextView(this).apply {
                typeface = Typeface.MONOSPACE
                textSize = 10.8f
                text = shortDiagLabel(r.key, r.label)
                setTextColor(theme.textSecondary)
                maxLines = 1
            }
            val valTv = TextView(this).apply {
                typeface = Typeface.MONOSPACE
                textSize = 10.8f
                text = r.value.replace("\n", " • ")
                val tint = if (r.status.name == "WARN" || r.status.name == "ERROR") theme.warn else theme.textPrimary
                setTextColor(tint)
                setLineSpacing(UiHelpers.dp(this@SettingsActivity, 1).toFloat(), 1f)
            }
            line.addView(keyTv, LinearLayout.LayoutParams(UiHelpers.dp(this, 88), LinearLayout.LayoutParams.WRAP_CONTENT))
            line.addView(valTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            diagContainer.addView(line)
        }
    }

    private fun buildAboutText(): String = buildString {
        appendLine("DriveDeck v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
        appendLine("Android API ${Build.VERSION.SDK_INT} • compileSdk 30 • targetSdk 30")
        appendLine()
        appendLine("Free personal launcher — zero ads, zero analytics,")
        appendLine("zero trial or licence checks, zero accounts.")
        appendLine()
        appendLine("Local-only data:")
        appendLine("  • Driver name, car title, plate")
        appendLine("  • Car photo, custom logo, audio clip")
        appendLine("  • Trip logs, OBD readings, button choices")
        appendLine()
        appendLine("Optional network endpoints (only if enabled):")
        appendLine("  • https://tile.openstreetmap.org")
        appendLine("  • https://nominatim.openstreetmap.org")
        appendLine("  • https://api.open-meteo.com")
        appendLine("  • https://api.github.com/repos/Yashit07/DriveDeck/releases/latest")
        appendLine("  • Local LAN (only while QR Upload is open)")
        appendLine()
        appendLine("Tap anywhere here (or Refresh) to show Diagnostics.")
    }

    private fun addSectionHeader(title: String) {
        rowsContainer.addView(TextView(this).apply {
            text = title
            textSize = 11f
            letterSpacing = 0.12f
            paint.isFakeBoldText = true
            setTextColor(theme.textSecondary)
            setPadding(
                UiHelpers.dp(this@SettingsActivity, 4),
                UiHelpers.dp(this@SettingsActivity, 14),
                0,
                UiHelpers.dp(this@SettingsActivity, 7)
            )
        })
    }

    private fun addRow(
        title: String,
        description: String,
        valueText: String,
        valueColor: Int,
        onClick: () -> Unit
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = UiHelpers.dp(this@SettingsActivity, 62)
            setPadding(
                UiHelpers.dp(this@SettingsActivity, 18),
                UiHelpers.dp(this@SettingsActivity, 11),
                UiHelpers.dp(this@SettingsActivity, 18),
                UiHelpers.dp(this@SettingsActivity, 11)
            )
            background = ThemeManager.rippleButton(
                theme.surface, theme.accentGlow, theme.border, 1, UiHelpers.dp(this@SettingsActivity, 16).toFloat()
            )
            setOnClickListener { onClick() }
        }
        val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        textCol.addView(TextView(this).apply {
            text = title
            textSize = 14.5f
            paint.isFakeBoldText = true
            setTextColor(theme.textPrimary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        textCol.addView(TextView(this).apply {
            text = description
            textSize = 11.5f
            setTextColor(theme.textSecondary)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, UiHelpers.dp(this@SettingsActivity, 2), 0, 0)
        })
        card.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = UiHelpers.dp(this@SettingsActivity, 12)
        })
        card.addView(TextView(this).apply {
            text = valueText
            textSize = 13f
            paint.isFakeBoldText = true
            setTextColor(valueColor)
            gravity = Gravity.END
            maxWidth = UiHelpers.dp(this@SettingsActivity, 210)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        rowsContainer.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = UiHelpers.dp(this@SettingsActivity, 8)
        })
    }

    private fun makeSmallHeaderLink(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 11.5f
        paint.isFakeBoldText = true
        setTextColor(Color.parseColor("#7BA8FF"))
        setPadding(UiHelpers.dp(this@SettingsActivity, 6), UiHelpers.dp(this@SettingsActivity, 4), UiHelpers.dp(this@SettingsActivity, 6), UiHelpers.dp(this@SettingsActivity, 4))
        setOnClickListener { onClick() }
    }

    private fun showChoiceDialog(title: String, items: List<String>, checkedIdx: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
            .setTitle(title)
            .setSingleChoiceItems(items.toTypedArray(), checkedIdx) { d, which ->
                d.dismiss()
                onPick(which)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSoundPicker() {
        val items = SoundType.values()
        showChoiceDialog("Greeting sound", items.map { it.label }, items.indexOf(app.prefs.soundType)) { idx ->
            app.prefs.soundType = items[idx]
            populateRows()
        }
    }

    private fun showPillRowDialog(index: Int) {
        UiHelpers.showAppPickerDialog(
            this, theme, "Home pill ${index + 1}",
            "Pick an app to open on tap, or change the widget metric.",
            extraOptions = listOf(
                "Change widget metric…" to R.drawable.ic_engine,
                "Clear assigned app" to R.drawable.ic_refresh
            ),
            onExtraPicked = { opt ->
                if (opt == 0) {
                    val metrics = PillMetric.values()
                    showChoiceDialog("Pill ${index + 1} metric", metrics.map { it.label }, metrics.indexOf(app.prefs.bottomPills[index])) { which ->
                        val list = app.prefs.bottomPills.toMutableList()
                        if (index in list.indices) list[index] = metrics[which]
                        app.prefs.bottomPills = list
                        populateRows()
                        refreshDiagnosticsPanel()
                    }
                } else {
                    app.prefs.setPillPackage(index, "")
                    populateRows()
                }
            },
            onAppPicked = { entry ->
                app.prefs.setPillPackage(index, entry.packageName)
                populateRows()
            }
        )
    }

    private fun showOwnerAndCarDialog() {
        val prefs = app.prefs
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiHelpers.dp(this@SettingsActivity, 20)
            setPadding(p, p, p, p)
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@SettingsActivity, 20).toFloat())
        }
        col.addView(TextView(this).apply {
            text = "Owner and Car"
            textSize = 18f; paint.isFakeBoldText = true; setTextColor(theme.textPrimary)
            setPadding(0, 0, 0, UiHelpers.dp(this@SettingsActivity, 10))
        })
        val etDriver = makeInput(col, "Driver name", prefs.driverName)
        val etSmall = makeInput(col, "Small line above title", prefs.homeSmallLineOverride)
        val etTitle = makeInput(col, "Car title on Home", prefs.homeTitleOverride)
        val etGreeting = makeInput(col, "Greeting text", prefs.greetingText)
        val etPlate = makeInput(col, "Plate text (built-in car)", prefs.plateText)

        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
            .setView(col)
            .setPositiveButton("Save") { _, _ ->
                prefs.driverName = etDriver.text.toString()
                prefs.homeSmallLineOverride = etSmall.text.toString()
                prefs.homeTitleOverride = etTitle.text.toString()
                prefs.greetingText = etGreeting.text.toString()
                prefs.plateText = etPlate.text.toString()
                populateRows()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun makeInput(parent: LinearLayout, label: String, value: String): EditText {
        parent.addView(TextView(this).apply {
            text = label; textSize = 11.5f; setTextColor(theme.textSecondary)
            setPadding(0, UiHelpers.dp(this@SettingsActivity, 6), 0, UiHelpers.dp(this@SettingsActivity, 3))
        })
        val et = EditText(this).apply {
            setText(value); textSize = 14f; setTextColor(theme.textPrimary)
            setPadding(UiHelpers.dp(this@SettingsActivity, 12), UiHelpers.dp(this@SettingsActivity, 8), UiHelpers.dp(this@SettingsActivity, 12), UiHelpers.dp(this@SettingsActivity, 8))
            background = ThemeManager.roundedCard(theme.surfaceElevated, theme.border, 1, UiHelpers.dp(this@SettingsActivity, 10).toFloat())
        }
        parent.addView(et)
        return et
    }

    private fun showSliderDialog(
        title: String,
        subtitle: String,
        current: Int,
        max: Int,
        unit: String,
        minVal: Int = 0,
        onSave: (Int) -> Unit
    ) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiHelpers.dp(this@SettingsActivity, 22)
            setPadding(p, p, p, p)
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@SettingsActivity, 20).toFloat())
        }
        val valTv = TextView(this).apply {
            text = "$title: $current $unit"
            textSize = 17f; paint.isFakeBoldText = true; setTextColor(theme.textPrimary)
        }
        col.addView(valTv)
        col.addView(TextView(this).apply {
            text = subtitle; textSize = 12f; setTextColor(theme.textSecondary)
            setPadding(0, UiHelpers.dp(this@SettingsActivity, 4), 0, UiHelpers.dp(this@SettingsActivity, 12))
        })
        var chosen = current.coerceIn(minVal, max)
        val bar = SeekBar(this).apply {
            this.max = max
            progress = chosen
            ThemeManager.styleSeekBar(this, theme, cleanWhite = false)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    chosen = p.coerceAtLeast(minVal)
                    valTv.text = "$title: $chosen $unit"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        col.addView(bar)
        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
            .setView(col)
            .setPositiveButton("Done") { _, _ -> onSave(chosen) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun launchAudioPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        runCatching { startActivityForResult(intent, REQ_AUDIO) }
            .onFailure { Toast.makeText(this, "No audio picker found.", Toast.LENGTH_SHORT).show() }
    }

    private fun launchBackupPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        runCatching { startActivityForResult(intent, REQ_BACKUP) }
            .onFailure { Toast.makeText(this, "No file picker found.", Toast.LENGTH_SHORT).show() }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        populateRows()
        refreshDiagnosticsPanel()
    }

    @Deprecated("API 30 compat")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK) return
        val uri: Uri = data?.data ?: return
        when (requestCode) {
            REQ_AUDIO -> {
                val res = MediaFileProcessor.importAudioFromUri(this, uri)
                if (res != null) {
                    app.prefs.customAudioPath = res.file.absolutePath
                    app.prefs.customAudioTrimStartMs = 0
                    app.prefs.customAudioTrimEndMs = res.durationMs
                    app.prefs.customAudioNormalizeGain = res.normalizeGain
                    app.prefs.soundType = SoundType.CUSTOM_AUDIO
                    populateRows()
                    Toast.makeText(this, "Audio imported (${res.durationMs / 1000}s).", Toast.LENGTH_SHORT).show()
                } else {
                    UiHelpers.showStyledInfo(this, theme, "Audio Import Failed", "Supported: MP3/M4A/WAV/OGG/OPUS up to 20s.")
                }
            }
            REQ_BACKUP -> {
                val text = runCatching { contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }.getOrNull()
                if (text.isNullOrBlank()) {
                    UiHelpers.showStyledInfo(this, theme, "Restore Failed", "Could not read backup file.")
                    return
                }
                val warnings = BackupManager.importFromJsonText(app.prefs, text)
                refreshAndRebuild()
                val msg = if (warnings.isEmpty()) "All settings restored." else "Restored with notes:\n• " + warnings.joinToString("\n• ")
                UiHelpers.showStyledInfo(this, theme, "Restore Complete", msg)
            }
        }
    }

    companion object {
        private const val REQ_AUDIO = 6101
        private const val REQ_BACKUP = 6102
    }
}
