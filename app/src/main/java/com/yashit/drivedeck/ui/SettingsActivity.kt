package com.yashit.drivedeck.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.yashit.drivedeck.BuildConfig
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.BackupManager
import com.yashit.drivedeck.core.MediaFileProcessor
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.data.AnimationLevel
import com.yashit.drivedeck.data.BadgeStyle
import com.yashit.drivedeck.data.DayNightMode
import com.yashit.drivedeck.data.HeadlightMode
import com.yashit.drivedeck.data.SoundType
import com.yashit.drivedeck.data.ThemeId

/**
 * Complete Settings screen organized by section:
 *  Identity & Car / Theme & Display / Headlights & Indicators / Welcome & Goodbye /
 *  Apps & Navigation / Network & Weather / Safety & Driving / Backup & Reset / About & Privacy.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var app: DriveDeckApp
    private lateinit var theme: ResolvedTheme
    private lateinit var container: LinearLayout
    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = DriveDeckApp.instance
        rebuild()
        UiHelpers.applyImmersiveMode(this)
    }

    private fun rebuild() {
        theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        UiHelpers.applyWindowDim(this, app.prefs.screenDimLevel)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bg)
            val p = UiHelpers.dp(this@SettingsActivity, 16)
            setPadding(p, UiHelpers.dp(this@SettingsActivity, 12), p, p)
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        val btnBack = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            val pad = UiHelpers.dp(this@SettingsActivity, 12)
            setPadding(pad, pad, pad, pad)
            ThemeManager.styleIcon(this, theme.textPrimary)
            background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@SettingsActivity, 16).toFloat())
            setOnClickListener { finish() }
        }
        topBar.addView(btnBack, LinearLayout.LayoutParams(UiHelpers.dp(this, 48), UiHelpers.dp(this, 48)))
        topBar.addView(TextView(this).apply {
            text = "SETTINGS"
            textSize = 20f; paint.isFakeBoldText = true; letterSpacing = 0.08f; setTextColor(theme.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = UiHelpers.dp(this@SettingsActivity, 12) })

        val btnDiag = makeBtn("Diagnostics") { startActivity(Intent(this, DiagnosticsActivity::class.java)) }
        val btnWizard = makeBtn("Setup Wizard") { startActivity(Intent(this, SetupWizardActivity::class.java)) }
        val btnStock = makeBtn("Stock Home") {
            app.apps.launchStockLauncher()?.let { UiHelpers.showStyledInfo(this, theme, "Return to Stock Launcher", it) }
        }
        listOf(btnDiag, btnWizard, btnStock).forEach { b ->
            topBar.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(this, 42)).apply {
                marginStart = UiHelpers.dp(this@SettingsActivity, 8)
            })
        }
        root.addView(topBar)

        val scroll = ScrollView(this).apply { setPadding(0, UiHelpers.dp(this@SettingsActivity, 10), 0, 0) }
        container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(container)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        populateSections()
    }

    private fun populateSections() {
        val prefs = app.prefs

        // 1. Theme & Display
        addCard("Theme & Display (Applies Everywhere)") {
            addLabel(it, "Colour Theme (7 Themes)")
            ThemeId.values().toList().chunked(4).forEach { chunk ->
                addChipRow(it, chunk.map { t -> t.label to (prefs.themeId == t) }) { idx ->
                    prefs.themeId = chunk[idx]; rebuild()
                }
            }
            addLabel(it, "Day / Night Mode")
            addChipRow(it, DayNightMode.values().map { m -> m.label to (prefs.dayNightMode == m) }) { idx ->
                prefs.dayNightMode = DayNightMode.values()[idx]; rebuild()
            }
            addLabel(it, "Animation Level")
            addChipRow(it, AnimationLevel.values().map { a -> a.label to (prefs.animationLevel == a) }) { idx ->
                prefs.animationLevel = AnimationLevel.values()[idx]; rebuild()
            }
            addToggleRow(it, "24-hour clock format", prefs.use24HourClock) { prefs.use24HourClock = it; rebuild() }
            addToggleRow(it, "Use km/h (off = mph)", prefs.useKmh) { prefs.useKmh = it; rebuild() }
        }

        // 2. Identity & Car
        addCard("Identity, Car & Studio") {
            addInputRow(it, "Driver Name", prefs.driverName) { prefs.driverName = it }
            addInputRow(it, "Car Title (Home)", prefs.homeTitleOverride) { prefs.homeTitleOverride = it }
            addInputRow(it, "Small Line (Home)", prefs.homeSmallLineOverride) { prefs.homeSmallLineOverride = it }
            addInputRow(it, "Full Variant", prefs.carSmallLine) { prefs.carSmallLine = it }
            addInputRow(it, "Greeting Text", prefs.greetingText) { prefs.greetingText = it }
            addLabel(it, "Badge Style")
            addChipRow(it, BadgeStyle.values().map { b -> b.label to (prefs.badgeStyle == b) }) { idx ->
                prefs.badgeStyle = BadgeStyle.values()[idx]; rebuild()
            }
            addChipRow(it, listOf("Open Car Studio & Photo Tools" to false, "One-Time QR Upload" to false)) { idx ->
                startActivity(Intent(this, if (idx == 0) CarEditorActivity::class.java else QrUploadActivity::class.java))
            }
        }

        // 3. Headlights & Indicators
        addCard("Headlights & Blinkers / Indicators") {
            addLabel(it, "Headlight Source")
            addChipRow(it, HeadlightMode.values().map { m -> m.label to (prefs.headlightMode == m) }) { idx ->
                prefs.headlightMode = HeadlightMode.values()[idx]; app.signals.refreshHeadlightState(); rebuild()
            }
            addToggleRow(it, "Manual Headlights ON", prefs.manualHeadlightsOn) {
                prefs.headlightMode = HeadlightMode.MANUAL
                prefs.manualHeadlightsOn = it
                app.signals.refreshHeadlightState()
                rebuild()
            }
            addToggleRow(it, "Indicator Glow Demo Toggle (not live car signal!)", prefs.indicatorDemoEnabled) {
                prefs.indicatorDemoEnabled = it
                app.signals.syncBlinkerDemoFromPrefs()
                rebuild()
            }
            it.addView(TextView(this).apply {
                text = "Live turn-signal blinkers are NOT exposed by public Android APIs, CarLetter/iMotor docs, or standard SAE J1979 OBD-II PIDs. DriveDeck never fakes live blinkers — only welcome/goodbye lock flashes and this clearly labelled Demo toggle."
                textSize = 11.5f; setTextColor(theme.textSecondary)
                setPadding(0, UiHelpers.dp(this@SettingsActivity, 4), 0, 0)
            })
        }

        // 4. Welcome & Goodbye Sequences + Audio
        addCard("Welcome & Goodbye Animation + Sound") {
            addToggleRow(it, "Play Welcome sequence on start", prefs.welcomeEnabled) { prefs.welcomeEnabled = it; rebuild() }
            addToggleRow(it, "Play Goodbye sequence on key-off", prefs.goodbyeEnabled) { prefs.goodbyeEnabled = it; rebuild() }
            addToggleRow(it, "Greet on cold boot", prefs.greetOnColdBoot) { prefs.greetOnColdBoot = it; rebuild() }
            addToggleRow(it, "Greet on wake from sleep", prefs.greetOnWake) { prefs.greetOnWake = it; rebuild() }
            addToggleRow(it, "Mute greeting during phone call", prefs.muteGreetingDuringCall) { prefs.muteGreetingDuringCall = it; rebuild() }
            addToggleRow(it, "Mute greeting while media plays", prefs.muteGreetingDuringMedia) { prefs.muteGreetingDuringMedia = it; rebuild() }
            addLabel(it, "Greeting Sound")
            addChipRow(it, SoundType.values().map { s -> s.label to (prefs.soundType == s) }) { idx ->
                prefs.soundType = SoundType.values()[idx]; rebuild()
            }
            addSliderRow(it, "Welcome Volume (${(prefs.greetingVolume * 100).toInt()}%)", (prefs.greetingVolume * 100).toInt(), 100) { prefs.greetingVolume = it / 100f }
            addSliderRow(it, "Boot Delay (${prefs.greetingDelaySec} s)", prefs.greetingDelaySec, 15) { prefs.greetingDelaySec = it }
            addSliderRow(it, "Minimum Gap Cooldown (${prefs.greetingMinGapMin} min)", prefs.greetingMinGapMin, 60) { prefs.greetingMinGapMin = it }
            addSliderRow(it, "Custom Audio Fade (${prefs.customAudioFadeMs} ms)", prefs.customAudioFadeMs, 2500) { prefs.customAudioFadeMs = it }
            addChipRow(it, listOf("Import Audio (≤20s)" to false, "Preview Welcome" to false, "Preview Goodbye" to false)) { idx ->
                when (idx) {
                    0 -> launchAudioPicker()
                    1 -> app.audio.playWelcome(bypassMuteGuard = true) { n -> runOnUiThread { Toast.makeText(this, n, Toast.LENGTH_LONG).show() } }
                    2 -> startActivity(Intent(this, GoodbyeActivity::class.java))
                }
            }
        }

        // 5. Apps, Navigation & Music
        addCard("CarPlay, Bluetooth, Nav & Music") {
            addInputRow(it, "CarPlay / Android Auto App", prefs.carPlayPackage) { prefs.carPlayPackage = it }
            addInputRow(it, "Navigation App", prefs.navPackage) { prefs.navPackage = it }
            addInputRow(it, "Bluetooth / Phone App", prefs.phoneBtPackage) { prefs.phoneBtPackage = it }
            addInputRow(it, "Music Source Preference (optional)", prefs.musicSourcePreference) { prefs.musicSourcePreference = it }
            addChipRow(it, listOf("Song-Info Access Settings" to false, "Default Home App Settings" to false, "Return to Stock Launcher" to false)) { idx ->
                when (idx) {
                    0 -> runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    1 -> runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
                    2 -> app.apps.launchStockLauncher()?.let { e -> UiHelpers.showStyledInfo(this, theme, "Stock Launcher", e) }
                }
            }
        }

        // 6. Network, Map & Weather + Safety
        addCard("Map, Weather & Safety") {
            addToggleRow(it, "Enable online OpenStreetMap tiles", prefs.onlineMapTilesEnabled) { prefs.onlineMapTilesEnabled = it; rebuild() }
            addToggleRow(it, "Enable online Open-Meteo weather", prefs.onlineWeatherEnabled) { prefs.onlineWeatherEnabled = it; app.locationWeather.refreshWeatherNow(); rebuild() }
            addToggleRow(it, "Driving Lock (parked confirmation > 5 km/h)", prefs.drivingLockEnabled) { prefs.drivingLockEnabled = it; rebuild() }
            addToggleRow(it, "OBD auto-reconnect on startup", prefs.obdAutoReconnect) { prefs.obdAutoReconnect = it; rebuild() }
        }

        // 7. Updates (GitHub Releases — no account / no token)
        addCard("Updates (GitHub Releases)") {
            val upd = app.updates.state.value
            val statusTv = TextView(this).apply {
                text = "Current: v${app.updates.currentInstalledVersion()} (code ${BuildConfig.VERSION_CODE})\n" +
                    "Last checked: ${app.updates.formatLastChecked()}\n" +
                    "Status: ${upd.lastResultMessage}"
                textSize = 12f; setTextColor(theme.textSecondary)
                setLineSpacing(UiHelpers.dp(this@SettingsActivity, 3).toFloat(), 1f)
                setPadding(0, 0, 0, UiHelpers.dp(this@SettingsActivity, 6))
            }
            it.addView(statusTv)
            addToggleRow(it, "Auto-check every 6 hours (Wi-Fi / hotspot)", prefs.autoUpdateCheckEnabled) { enabled ->
                prefs.autoUpdateCheckEnabled = enabled
                if (enabled) app.updates.startPeriodicChecks() else app.updates.stopPeriodicChecks()
                rebuild()
            }
            addChipRow(it, listOf("Check for updates now" to true)) {
                app.updates.checkForUpdates(manual = true) { st ->
                    runOnUiThread {
                        val rel = st.availableRelease
                        if (rel != null) {
                            app.updates.showUpdateDialog(this@SettingsActivity, theme, rel)
                        } else if (st.lastError != null) {
                            UiHelpers.showStyledConfirm(
                                this@SettingsActivity, theme,
                                "Update Check Failed",
                                st.lastError,
                                "Retry", "Close"
                            ) { app.updates.checkForUpdates(manual = true) }
                        } else {
                            Toast.makeText(this@SettingsActivity, st.lastResultMessage, Toast.LENGTH_LONG).show()
                        }
                        rebuild()
                    }
                }
            }
        }

        // 8. Backup, Restore & Separate Resets
        addCard("Backup, Restore & Safe Reset") {
            addChipRow(it, listOf("Export Settings JSON" to false, "Import Backup JSON" to false)) { idx ->
                if (idx == 0) {
                    val f = BackupManager.exportSettingsFile(this, prefs)
                    BackupManager.shareFile(this, f, "application/json", "Export DriveDeck Backup")
                } else {
                    launchBackupPicker()
                }
            }
            addChipRow(it, listOf("Reset Layout Only" to false, "Reset Appearance Only" to false, "Reset All Settings" to false)) { idx ->
                when (idx) {
                    0 -> UiHelpers.showStyledConfirm(this, theme, "Reset Layout?", "Resets bottom pills, dock slots, and drawer order. Keeps your photo and audio.", "Reset Layout") {
                        prefs.resetLayoutOnly(); Toast.makeText(this, "Layout reset.", Toast.LENGTH_SHORT).show()
                    }
                    1 -> UiHelpers.showStyledConfirm(this, theme, "Reset Appearance?", "Resets theme, colours, rims, and animation level. Keeps your photo and audio.", "Reset Appearance") {
                        prefs.resetAppearanceOnly(); rebuild()
                    }
                    2 -> UiHelpers.showStyledConfirm(this, theme, "Reset All Settings?", "Restores factory defaults. Your imported photo & audio files are preserved safely on disk.", "Reset All") {
                        prefs.resetAllSettings(deleteImportedMedia = false); rebuild()
                    }
                }
            }
        }

        // 8. About & Privacy (documented network endpoints!)
        addCard("About & Privacy") {
            it.addView(TextView(this).apply {
                text = "DriveDeck v${BuildConfig.VERSION_NAME} (API ${android.os.Build.VERSION.SDK_INT}, compileSdk 30)\n" +
                    "Completely free personal app — no trial, no licence check, no account, no ads, no analytics.\n\n" +
                    "Local-only data: names, car photo, audio, trip log, best times, and preferences never leave this head unit.\n\n" +
                    "Optional Network Endpoints (only if enabled above):\n" +
                    "• https://tile.openstreetmap.org — map card tiles (no Google Play Services)\n" +
                    "• https://nominatim.openstreetmap.org — street label lookup\n" +
                    "• https://api.open-meteo.com — outside temperature & condition\n" +
                    "• https://api.github.com/repos/Yashit07/DriveDeck/releases/latest — optional update check (no auth token)\n" +
                    "• Local LAN only (while QR Upload screen is open) — phone photo/audio upload"
                textSize = 12f; setTextColor(theme.textSecondary)
                setLineSpacing(UiHelpers.dp(this@SettingsActivity, 3).toFloat(), 1f)
            })
        }
    }

    private fun addCard(title: String, build: (LinearLayout) -> Unit) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiHelpers.dp(this@SettingsActivity, 14)
            setPadding(p, p, p, p)
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@SettingsActivity, 18).toFloat())
        }
        card.addView(TextView(this).apply {
            text = title.uppercase()
            textSize = 11f; letterSpacing = 0.10f; paint.isFakeBoldText = true; setTextColor(theme.accentGlow)
            setPadding(0, 0, 0, UiHelpers.dp(this@SettingsActivity, 8))
        })
        build(card)
        container.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = UiHelpers.dp(this@SettingsActivity, 10)
        })
    }

    private fun addLabel(parent: LinearLayout, text: String) {
        parent.addView(TextView(this).apply {
            this.text = text; textSize = 12f; setTextColor(theme.textSecondary)
            setPadding(0, UiHelpers.dp(this@SettingsActivity, 6), 0, UiHelpers.dp(this@SettingsActivity, 3))
        })
    }

    private fun addChipRow(parent: LinearLayout, items: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEachIndexed { idx, (lbl, sel) ->
            val tv = TextView(this).apply {
                text = lbl; textSize = 11.5f; gravity = Gravity.CENTER; maxLines = 1
                minHeight = UiHelpers.dp(this@SettingsActivity, 38)
                ThemeManager.styleChip(this, sel, theme, UiHelpers.dp(this@SettingsActivity, 12).toFloat())
                setOnClickListener { onPick(idx) }
            }
            row.addView(tv, LinearLayout.LayoutParams(0, UiHelpers.dp(this, 38), 1f).apply {
                if (idx > 0) marginStart = UiHelpers.dp(this@SettingsActivity, 6)
            })
        }
        parent.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = UiHelpers.dp(this@SettingsActivity, 6)
        })
    }

    private fun addToggleRow(parent: LinearLayout, label: String, value: Boolean, onToggle: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            minimumHeight = UiHelpers.dp(this@SettingsActivity, 44)
        }
        row.addView(TextView(this).apply {
            text = label; textSize = 13f; setTextColor(theme.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = if (value) "ON" else "OFF"
            textSize = 12f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
            minWidth = UiHelpers.dp(this@SettingsActivity, 68); minHeight = UiHelpers.dp(this@SettingsActivity, 34)
            ThemeManager.styleChip(this, value, theme, UiHelpers.dp(this@SettingsActivity, 12).toFloat())
            setOnClickListener { onToggle(!value) }
        })
        parent.addView(row)
    }

    private fun addInputRow(parent: LinearLayout, label: String, initial: String, onChanged: (String) -> Unit) {
        addLabel(parent, label)
        parent.addView(EditText(this).apply {
            setText(initial); textSize = 13.5f; setTextColor(theme.textPrimary)
            setPadding(UiHelpers.dp(this@SettingsActivity, 12), UiHelpers.dp(this@SettingsActivity, 8), UiHelpers.dp(this@SettingsActivity, 12), UiHelpers.dp(this@SettingsActivity, 8))
            background = ThemeManager.roundedCard(theme.surfaceElevated, theme.border, 1, UiHelpers.dp(this@SettingsActivity, 10).toFloat())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { onChanged(s?.toString() ?: "") }
            })
        })
    }

    private fun addSliderRow(parent: LinearLayout, label: String, cur: Int, max: Int, onChange: (Int) -> Unit) {
        val lblTv = TextView(this).apply {
            text = label; textSize = 12f; setTextColor(theme.textSecondary)
            setPadding(0, UiHelpers.dp(this@SettingsActivity, 6), 0, 0)
        }
        parent.addView(lblTv)
        parent.addView(SeekBar(this).apply {
            this.max = max; progress = cur.coerceIn(0, max)
            ThemeManager.styleSeekBar(this, theme)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) onChange(p)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
    }

    private fun makeBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label; textSize = 12f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
        setTextColor(theme.textPrimary)
        setPadding(UiHelpers.dp(this@SettingsActivity, 14), 0, UiHelpers.dp(this@SettingsActivity, 14), 0)
        background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@SettingsActivity, 14).toFloat())
        setOnClickListener { onClick() }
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
                    rebuild()
                    Toast.makeText(this, "Audio imported (${res.durationMs / 1000}s, normalized).", Toast.LENGTH_SHORT).show()
                } else {
                    UiHelpers.showStyledInfo(this, theme, "Audio Import Failed", "Could not decode this audio file. Supported: MP3/M4A/WAV/OGG/OPUS up to 20s.")
                }
            }
            REQ_BACKUP -> {
                val text = runCatching { contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }.getOrNull()
                if (text.isNullOrBlank()) {
                    UiHelpers.showStyledInfo(this, theme, "Restore Failed", "Could not read backup file.")
                    return
                }
                val warnings = BackupManager.importFromJsonText(app.prefs, text)
                rebuild()
                val msg = if (warnings.isEmpty()) "All settings restored successfully." else "Restored with notes:\n• " + warnings.joinToString("\n• ")
                UiHelpers.showStyledInfo(this, theme, "Restore Complete", msg)
            }
        }
    }

    companion object {
        private const val REQ_AUDIO = 6101
        private const val REQ_BACKUP = 6102
    }
}
