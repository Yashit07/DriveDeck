package com.yashit.drivedeck.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.data.BadgeStyle
import com.yashit.drivedeck.data.DayNightMode
import com.yashit.drivedeck.data.HeadlightMode
import com.yashit.drivedeck.data.PillMetric
import com.yashit.drivedeck.data.PrefsStore
import com.yashit.drivedeck.data.SoundType
import com.yashit.drivedeck.data.ThemeId
import com.yashit.drivedeck.ui.views.MiniHomePreviewView

/**
 * 8-Step Setup Wizard with progress bar, Back / Next / Skip, and live Home miniature preview:
 *  1. Welcome
 *  2. You and your car
 *  3. Car picture
 *  4. Sound and logo
 *  5. Permissions
 *  6. CarPlay / Android Auto & Phone
 *  7. Home widgets & Theme
 *  8. Finish + safety check
 */
class SetupWizardActivity : AppCompatActivity() {

    private lateinit var app: DriveDeckApp
    private lateinit var theme: ResolvedTheme
    private var step = 0 // 0..7
    private lateinit var progressBar: ProgressBar
    private lateinit var tvStepLabel: TextView
    private lateinit var tvStepTitle: TextView
    private lateinit var contentBox: LinearLayout
    private lateinit var miniPreview: MiniHomePreviewView
    private lateinit var btnBack: TextView
    private lateinit var btnSkip: TextView
    private lateinit var btnNext: TextView

    private val stepTitles = listOf(
        "Welcome to DriveDeck",
        "You and Your Car",
        "Car Picture & Lights",
        "Sound and Badge",
        "Permissions",
        "CarPlay & Bluetooth",
        "Home Widgets & Theme",
        "Finish & Safety Check"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = DriveDeckApp.instance
        step = intent.getIntExtra("start_step", 0).coerceIn(0, 7)
        theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        UiHelpers.applyImmersiveMode(this)
        buildUi()
        renderStep()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bg)
            val p = UiHelpers.dp(this@SetupWizardActivity, 16)
            setPadding(p, UiHelpers.dp(this@SetupWizardActivity, 12), p, p)
        }

        // Top Header + Progress Bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvStepLabel = TextView(this).apply {
            textSize = 11f; letterSpacing = 0.14f; paint.isFakeBoldText = true; setTextColor(theme.accentGlow)
        }
        tvStepTitle = TextView(this).apply {
            textSize = 20f; paint.isFakeBoldText = true; setTextColor(theme.textPrimary)
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tvStepLabel)
            addView(tvStepTitle)
        }
        header.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        btnSkip = TextView(this).apply {
            text = "Skip Setup"
            textSize = 12f; setTextColor(theme.textSecondary)
            gravity = Gravity.CENTER
            minHeight = UiHelpers.dp(this@SetupWizardActivity, 40)
            setPadding(UiHelpers.dp(this@SetupWizardActivity, 14), 0, UiHelpers.dp(this@SetupWizardActivity, 14), 0)
            background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@SetupWizardActivity, 12).toFloat())
            setOnClickListener { finishSetup() }
        }
        header.addView(btnSkip)
        root.addView(header)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 8
            progressTintList = android.content.res.ColorStateList.valueOf(theme.accent)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(theme.border)
        }
        root.addView(progressBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiHelpers.dp(this, 6)).apply {
            topMargin = UiHelpers.dp(this@SetupWizardActivity, 8)
            bottomMargin = UiHelpers.dp(this@SetupWizardActivity, 10)
        })

        // Middle split: Step controls left, Live Mini Home Preview right
        val body = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val leftCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@SetupWizardActivity, 20).toFloat())
            val p = UiHelpers.dp(this@SetupWizardActivity, 16)
            setPadding(p, p, p, p)
        }
        val scroll = ScrollView(this)
        contentBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(contentBox)
        leftCard.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        body.addView(leftCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.38f))

        val previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@SetupWizardActivity, 20).toFloat())
            val p = UiHelpers.dp(this@SetupWizardActivity, 12)
            setPadding(p, p, p, p)
        }
        previewCard.addView(TextView(this).apply {
            text = "LIVE PREVIEW"
            textSize = 10.5f; letterSpacing = 0.14f; paint.isFakeBoldText = true; setTextColor(theme.textSecondary)
            setPadding(0, 0, 0, UiHelpers.dp(this@SetupWizardActivity, 8))
        })
        miniPreview = MiniHomePreviewView(this)
        previewCard.addView(miniPreview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        previewCard.addView(TextView(this).apply {
            text = "Free personal launcher • No ads • No account"
            textSize = 10.5f; setTextColor(theme.textSecondary)
            setPadding(0, UiHelpers.dp(this@SetupWizardActivity, 8), 0, 0)
        })
        body.addView(previewCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.92f).apply {
            marginStart = UiHelpers.dp(this@SetupWizardActivity, 12)
        })
        root.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Bottom Navigation: Back / Next
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiHelpers.dp(this@SetupWizardActivity, 10), 0, 0)
        }
        btnBack = TextView(this).apply {
            text = "← Back"
            textSize = 14f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
            minHeight = UiHelpers.dp(this@SetupWizardActivity, 48)
            setPadding(UiHelpers.dp(this@SetupWizardActivity, 22), 0, UiHelpers.dp(this@SetupWizardActivity, 22), 0)
            setTextColor(theme.textPrimary)
            background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@SetupWizardActivity, 14).toFloat())
            setOnClickListener { if (step > 0) { step--; renderStep() } }
        }
        btnNext = TextView(this).apply {
            text = "Next →"
            textSize = 14f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
            minHeight = UiHelpers.dp(this@SetupWizardActivity, 48)
            setPadding(UiHelpers.dp(this@SetupWizardActivity, 28), 0, UiHelpers.dp(this@SetupWizardActivity, 28), 0)
            setTextColor(theme.onAccent)
            background = ThemeManager.rippleButton(theme.accent, theme.accentGlow, Color.TRANSPARENT, 0, UiHelpers.dp(this@SetupWizardActivity, 14).toFloat())
            setOnClickListener { if (step < 7) { step++; renderStep() } else finishSetup() }
        }
        footer.addView(btnBack)
        footer.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        footer.addView(btnNext)
        root.addView(footer)
        setContentView(root)
    }

    private fun renderStep() {
        theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        tvStepLabel.text = "STEP ${step + 1} OF 8"
        tvStepTitle.text = stepTitles[step]
        progressBar.progress = step + 1
        btnBack.visibility = if (step == 0) View.INVISIBLE else View.VISIBLE
        btnNext.text = if (step == 7) "Launch DriveDeck ✓" else "Next →"
        btnNext.background = ThemeManager.rippleButton(theme.accent, theme.accentGlow, Color.TRANSPARENT, 0, UiHelpers.dp(this, 14).toFloat())
        btnNext.setTextColor(theme.onAccent)
        progressBar.progressTintList = android.content.res.ColorStateList.valueOf(theme.accent)

        syncMiniPreview()
        contentBox.removeAllViews()

        when (step) {
            0 -> addParagraph("Built specifically for your Rockchip auto_rk_t20 head unit (API 30, 1280×720, 4 GB RAM).\n\n• Completely free personal app — no trial, no licence check, no account, no ads, no analytics.\n• Pre-filled for Yashit's Mahindra XUV300 W6 Diesel (everything editable).\n• Reverse camera, steering controls, radio, and Bluetooth calls stay firmware-controlled.")
            1 -> {
                addInput("Driver Name", app.prefs.driverName) { app.prefs.driverName = it; syncMiniPreview() }
                addInput("Car Name", app.prefs.carName) { app.prefs.carName = it; app.prefs.homeTitleOverride = it.uppercase(); syncMiniPreview() }
                addInput("Small Line (e.g. W6 Diesel)", app.prefs.carSmallLine) { app.prefs.carSmallLine = it; app.prefs.homeSmallLineOverride = it.split(" ").firstOrNull() ?: it; syncMiniPreview() }
                addInput("Greeting Text", app.prefs.greetingText) { app.prefs.greetingText = it }
                addInput("License Plate Text", app.prefs.plateText) { app.prefs.plateText = it }
            }
            2 -> {
                addParagraph("Choose a built-in original SUV/car illustration with custom paint, rim finish and plate — OR import your own black XUV300 studio photo from USB/storage or directly from your phone via one-time local QR upload.\n\nYou can also tap directly on the photo to place the two headlight glow points.")
                addButton("Open Car Studio & Photo Editor") { startActivity(Intent(this, CarEditorActivity::class.java)) }
                addButton("One-Time Phone QR Upload") { startActivity(Intent(this, QrUploadActivity::class.java)) }
            }
            3 -> {
                addSubLabel("Badge Style")
                addWrapChips(BadgeStyle.values().map { it.label to (app.prefs.badgeStyle == it) }) { i ->
                    app.prefs.badgeStyle = BadgeStyle.values()[i]; syncMiniPreview(); renderStep()
                }
                addSubLabel("Welcome Sound (plays over music without pausing)")
                addWrapChips(SoundType.values().map { it.label to (app.prefs.soundType == it) }) { i ->
                    app.prefs.soundType = SoundType.values()[i]; renderStep()
                }
                addSubLabel("Welcome Volume")
                addSeekRow((app.prefs.greetingVolume * 100).toInt(), 100) { app.prefs.greetingVolume = it / 100f }
                addButton("Preview Welcome Sound") {
                    app.audio.playWelcome(bypassMuteGuard = true) { notice ->
                        runOnUiThread { Toast.makeText(this, notice, Toast.LENGTH_LONG).show() }
                    }
                }
                addButton("Check Offline TTS Voice") {
                    app.audio.ensureTtsInitialized { _, msg ->
                        runOnUiThread { UiHelpers.showStyledInfo(this, theme, "Offline TTS Status", msg) }
                    }
                }
            }
            4 -> {
                val locOk = app.locationWeather.hasLocationPermission()
                val storOk = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                val songOk = app.media.isNotificationAccessEnabled()
                addPermRow("Location (GPS speed, map, sunset, weather)", locOk) {
                    ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 201)
                }
                addPermRow("Storage / USB (import photo & audio)", storOk) {
                    ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 202)
                }
                addPermRow("Song Info (Notification Access)", songOk) {
                    runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                }
                addParagraph("Microphone is NOT requested here — only if you explicitly enable Live Mic Beat inside the Music screen.")
            }
            5 -> {
                val clOk = app.apps.isPackageInstalled(app.prefs.carPlayPackage)
                val btOk = app.apps.isPackageInstalled(app.prefs.phoneBtPackage)
                addParagraph("CarPlay / Projection app: ${app.prefs.carPlayPackage} (${if (clOk) "INSTALLED" else "NOT FOUND"})\nBluetooth / Phone app: ${app.prefs.phoneBtPackage} (${if (btOk) "INSTALLED" else "NOT FOUND"})\nDiPlay is NOT required.")
                addInput("CarPlay Package", app.prefs.carPlayPackage) { app.prefs.carPlayPackage = it; app.prefs.navPackage = it }
                addInput("Phone / Bluetooth Package", app.prefs.phoneBtPackage) { app.prefs.phoneBtPackage = it }
                addButton("Test Open CarPlay (CarLetter)") {
                    app.apps.openCarPlay()?.let { UiHelpers.showStyledInfo(this, theme, "Missing App", it) }
                }
                addButton("Test Open Bluetooth / Phone") {
                    app.apps.openBluetoothPhone()?.let { UiHelpers.showStyledInfo(this, theme, "Missing App", it) }
                }
            }
            6 -> {
                addSubLabel("Colour Theme (applies everywhere)")
                ThemeId.values().toList().chunked(2).forEach { pair ->
                    addWrapChips(pair.map { it.label to (app.prefs.themeId == it) }) { i ->
                        app.prefs.themeId = pair[i]; syncMiniPreview(); renderStep()
                    }
                }
                addSubLabel("Day / Night & Headlight Mode")
                addWrapChips(DayNightMode.values().map { it.label to (app.prefs.dayNightMode == it) }) { i ->
                    app.prefs.dayNightMode = DayNightMode.values()[i]; syncMiniPreview(); renderStep()
                }
                addWrapChips(HeadlightMode.values().map { it.label to (app.prefs.headlightMode == it) }) { i ->
                    app.prefs.headlightMode = HeadlightMode.values()[i]; renderStep()
                }
                addSubLabel("Default Home Pills (${app.prefs.bottomPills.size} tiles — hold any pill on Home to change)")
                addWrapChips(listOf(
                    "Drive • Date • Temp" to (app.prefs.bottomPills == PrefsStore.DEFAULT_PILLS),
                    "GPS • Drive • Date" to (app.prefs.bottomPills.firstOrNull() == PillMetric.GPS_SPEED)
                )) { i ->
                    app.prefs.bottomPills = if (i == 0) PrefsStore.DEFAULT_PILLS else listOf(PillMetric.GPS_SPEED, PillMetric.DRIVE_TIME, PillMetric.DATE)
                    syncMiniPreview(); renderStep()
                }
            }
            7 -> {
                addParagraph(
                    "Safety Check Summary:\n\n" +
                        "✓ Driving Lock: ${if (app.prefs.drivingLockEnabled) "ON" else "OFF"} (guards deep editing while moving)\n" +
                        "✓ Reverse Camera / Calls / Steering Controls: completely untouched\n" +
                        "✓ Overlay (draw-over-apps): NOT requested\n" +
                        "✓ Accessibility / Device Admin / Root: NONE\n" +
                        "✓ Stock Launcher return: always accessible in App Drawer & Settings (${PrefsStore.STOCK_LAUNCHER_PKG})\n" +
                        "✓ Privacy: local-only data; zero ads, tracking, or account"
                )
                addButton("Open Diagnostics Check") { startActivity(Intent(this, DiagnosticsActivity::class.java)) }
                addButton("Set as Default Home Launcher") {
                    runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
                }
            }
        }
    }

    private fun syncMiniPreview() {
        miniPreview.driverName = app.prefs.driverName
        miniPreview.carTitle = app.prefs.homeTitleOverride.ifBlank { app.prefs.carName }
        miniPreview.smallLine = app.prefs.homeSmallLineOverride.ifBlank { app.prefs.carSmallLine }
        miniPreview.themeId = app.prefs.themeId
        miniPreview.pillCount = app.prefs.bottomPills.size
        miniPreview.headlightsOn = app.signals.state.value.headlightsOn
        miniPreview.badgeInitial = app.prefs.driverName.firstOrNull()?.toString() ?: "Y"
        miniPreview.refresh()
    }

    private fun addParagraph(text: String) {
        contentBox.addView(TextView(this).apply {
            this.text = text; textSize = 13.5f; setTextColor(theme.textSecondary)
            setLineSpacing(UiHelpers.dp(this@SetupWizardActivity, 4).toFloat(), 1f)
            setPadding(0, UiHelpers.dp(this@SetupWizardActivity, 4), 0, UiHelpers.dp(this@SetupWizardActivity, 10))
        })
    }

    private fun addSubLabel(text: String) {
        contentBox.addView(TextView(this).apply {
            this.text = text.uppercase(); textSize = 10.5f; letterSpacing = 0.08f; paint.isFakeBoldText = true
            setTextColor(theme.accentGlow)
            setPadding(0, UiHelpers.dp(this@SetupWizardActivity, 8), 0, UiHelpers.dp(this@SetupWizardActivity, 4))
        })
    }

    private fun addInput(label: String, initial: String, onChanged: (String) -> Unit) {
        addSubLabel(label)
        contentBox.addView(EditText(this).apply {
            setText(initial); textSize = 14f; setTextColor(theme.textPrimary)
            setPadding(UiHelpers.dp(this@SetupWizardActivity, 12), UiHelpers.dp(this@SetupWizardActivity, 9), UiHelpers.dp(this@SetupWizardActivity, 12), UiHelpers.dp(this@SetupWizardActivity, 9))
            background = ThemeManager.roundedCard(theme.surfaceElevated, theme.border, 1, UiHelpers.dp(this@SetupWizardActivity, 12).toFloat())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { onChanged(s?.toString() ?: "") }
            })
        })
    }

    private fun addButton(label: String, onClick: () -> Unit) {
        val btn = TextView(this).apply {
            text = label; textSize = 13f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
            minHeight = UiHelpers.dp(this@SetupWizardActivity, 44); setTextColor(theme.textPrimary)
            background = ThemeManager.rippleButton(theme.surfaceElevated, theme.accent, theme.borderAccent, 1, UiHelpers.dp(this@SetupWizardActivity, 12).toFloat())
            setOnClickListener { onClick() }
        }
        contentBox.addView(btn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiHelpers.dp(this, 44)).apply {
            topMargin = UiHelpers.dp(this@SetupWizardActivity, 6)
        })
    }

    private fun addWrapChips(items: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEachIndexed { idx, (label, sel) ->
            val tv = TextView(this).apply {
                text = label; textSize = 11.5f; gravity = Gravity.CENTER; maxLines = 1
                minHeight = UiHelpers.dp(this@SetupWizardActivity, 38)
                ThemeManager.styleChip(this, sel, theme, UiHelpers.dp(this@SetupWizardActivity, 12).toFloat())
                setOnClickListener { onPick(idx) }
            }
            row.addView(tv, LinearLayout.LayoutParams(0, UiHelpers.dp(this, 38), 1f).apply {
                if (idx > 0) marginStart = UiHelpers.dp(this@SetupWizardActivity, 6)
            })
        }
        contentBox.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = UiHelpers.dp(this@SetupWizardActivity, 6)
        })
    }

    private fun addSeekRow(cur: Int, max: Int, onChange: (Int) -> Unit) {
        contentBox.addView(SeekBar(this).apply {
            this.max = max; progress = cur.coerceIn(0, max)
            ThemeManager.styleSeekBar(this, theme)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) onChange(p) }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
    }

    private fun addPermRow(title: String, granted: Boolean, onRequest: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            val p = UiHelpers.dp(this@SetupWizardActivity, 12)
            setPadding(p, p, p, p)
            background = ThemeManager.roundedCard(theme.surfaceElevated, if (granted) theme.ok else theme.warn, 1, UiHelpers.dp(this@SetupWizardActivity, 12).toFloat())
        }
        row.addView(TextView(this).apply {
            text = title; textSize = 13f; setTextColor(theme.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = if (granted) "Allowed" else "Allow"
            textSize = 12f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
            minHeight = UiHelpers.dp(this@SetupWizardActivity, 36)
            setPadding(UiHelpers.dp(this@SetupWizardActivity, 14), 0, UiHelpers.dp(this@SetupWizardActivity, 14), 0)
            ThemeManager.styleChip(this, !granted, theme, UiHelpers.dp(this@SetupWizardActivity, 10).toFloat())
            if (!granted) setOnClickListener { onRequest() }
        })
        contentBox.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = UiHelpers.dp(this@SetupWizardActivity, 8)
        })
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        renderStep()
    }

    private fun finishSetup() {
        app.prefs.setupCompleted = true
        finish()
    }
}
