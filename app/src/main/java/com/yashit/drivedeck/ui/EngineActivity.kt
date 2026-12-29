package com.yashit.drivedeck.ui

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.yashit.drivedeck.BuildConfig
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.FakeElm327Source
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.data.DtcDictionary
import com.yashit.drivedeck.data.ObdSnapshot
import com.yashit.drivedeck.data.ObdState
import com.yashit.drivedeck.ui.views.GaugeArcView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Engine (OBD-II) screen — ELM327 Bluetooth or Wi-Fi, read-only, never tunes, never fakes values.
 *  - 6 live radial gauges: RPM, Coolant °C, Battery V, Fuel %, Speed km/h, Engine Load %.
 *  - Overheat / not-charging warning banners.
 *  - Fault codes (DTCs) explained in plain words + parked-only confirmed Mode 04 clear.
 *  - Trip Log view.
 */
class EngineActivity : AppCompatActivity() {

    private lateinit var app: DriveDeckApp
    private lateinit var theme: ResolvedTheme
    private lateinit var tvStatus: TextView
    private lateinit var btnConnect: TextView
    private lateinit var warnBanner: TextView
    private lateinit var gaugesGrid: LinearLayout
    private lateinit var dtcContainer: LinearLayout
    private lateinit var btnClearDtcs: TextView
    private lateinit var gRpm: GaugeArcView
    private lateinit var gCoolant: GaugeArcView
    private lateinit var gBattery: GaugeArcView
    private lateinit var gFuel: GaugeArcView
    private lateinit var gSpeed: GaugeArcView
    private lateinit var gLoad: GaugeArcView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = DriveDeckApp.instance
        theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        UiHelpers.applyImmersiveMode(this)
        UiHelpers.applyWindowDim(this, app.prefs.screenDimLevel)
        buildUi()

        if (BuildConfig.DEBUG && intent.getBooleanExtra("sim_obd", false)) {
            val overheat = intent.getBooleanExtra("sim_overheat", false)
            app.obd.connectSimulatedForTest(
                FakeElm327Source(
                    rpm = 2150,
                    coolantC = if (overheat) 111 else 89,
                    batteryV = if (overheat) 11.7 else 14.1,
                    fuelPct = if (overheat) null else 64,
                    speedKmh = if (overheat) 0 else 48,
                    engineLoadPct = 36
                )
            )
        }

        lifecycleScope.launch {
            app.obd.snapshot.collectLatest { renderSnapshot(it) }
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bg)
            val p = UiHelpers.dp(this@EngineActivity, 14)
            setPadding(p, UiHelpers.dp(this@EngineActivity, 12), p, p)
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnBack = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            val pad = UiHelpers.dp(this@EngineActivity, 12)
            setPadding(pad, pad, pad, pad)
            ThemeManager.styleIcon(this, theme.textPrimary)
            background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@EngineActivity, 16).toFloat())
            setOnClickListener { finish() }
        }
        topBar.addView(btnBack, LinearLayout.LayoutParams(UiHelpers.dp(this, 48), UiHelpers.dp(this, 48)))

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiHelpers.dp(this@EngineActivity, 12), 0, 0, 0)
        }
        titleCol.addView(TextView(this).apply {
            text = "ENGINE & OBD"
            textSize = 18f; paint.isFakeBoldText = true; letterSpacing = 0.08f; setTextColor(theme.textPrimary)
        })
        tvStatus = TextView(this).apply {
            text = "Disconnected — reads only, never tunes."
            textSize = 11f; setTextColor(theme.textSecondary)
        }
        titleCol.addView(tvStatus)
        topBar.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val btnTripLog = TextView(this).apply {
            text = "Trip Log"
            textSize = 12f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
            setTextColor(theme.textPrimary)
            setPadding(UiHelpers.dp(this@EngineActivity, 14), 0, UiHelpers.dp(this@EngineActivity, 14), 0)
            background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@EngineActivity, 14).toFloat())
            setOnClickListener { showTripLogDialog() }
        }
        topBar.addView(btnTripLog, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(this, 44)).apply {
            marginEnd = UiHelpers.dp(this@EngineActivity, 8)
        })

        btnConnect = TextView(this).apply {
            text = "Connect OBD"
            textSize = 12f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
            setTextColor(theme.onAccent)
            setPadding(UiHelpers.dp(this@EngineActivity, 16), 0, UiHelpers.dp(this@EngineActivity, 16), 0)
            background = ThemeManager.rippleButton(theme.accent, theme.accentGlow, Color.TRANSPARENT, 0, UiHelpers.dp(this@EngineActivity, 14).toFloat())
            setOnClickListener { showConnectDialog() }
        }
        topBar.addView(btnConnect, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(this, 44)))
        root.addView(topBar)

        // Overheat / Not-charging warning banner
        warnBanner = TextView(this).apply {
            visibility = View.GONE
            textSize = 13f
            paint.isFakeBoldText = true
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(UiHelpers.dp(this@EngineActivity, 12), UiHelpers.dp(this@EngineActivity, 8), UiHelpers.dp(this@EngineActivity, 12), UiHelpers.dp(this@EngineActivity, 8))
            background = ThemeManager.roundedCard(Color.parseColor("#7F1D1D"), theme.danger, 2, UiHelpers.dp(this@EngineActivity, 14).toFloat())
        }
        root.addView(warnBanner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiHelpers.dp(this@EngineActivity, 8)
        })

        // Main Split: Left 6 Live Gauges (3x2), Right Fault Codes Panel
        val mainRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiHelpers.dp(this@EngineActivity, 10), 0, 0)
        }

        gaugesGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        gRpm = makeGauge("RPM", "rpm", 0.78f)
        gCoolant = makeGauge("COOLANT", "°C", 0.80f)
        gBattery = makeGauge("BATTERY", "V", 0.90f)
        gFuel = makeGauge("FUEL", "%", 0.95f)
        gSpeed = makeGauge("OBD SPD", "km/h", 0.85f)
        gLoad = makeGauge("LOAD", "%", 0.88f)

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(gRpm, gCoolant, gBattery).forEachIndexed { i, g ->
            row1.addView(wrapGauge(g), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                if (i > 0) marginStart = UiHelpers.dp(this@EngineActivity, 8)
            })
        }
        listOf(gFuel, gSpeed, gLoad).forEachIndexed { i, g ->
            row2.addView(wrapGauge(g), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                if (i > 0) marginStart = UiHelpers.dp(this@EngineActivity, 8)
            })
        }
        gaugesGrid.addView(row1, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        gaugesGrid.addView(row2, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = UiHelpers.dp(this@EngineActivity, 8)
        })
        mainRow.addView(gaugesGrid, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.55f))

        // Right: Fault Codes (DTCs) Card
        val dtcCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiHelpers.dp(this@EngineActivity, 14)
            setPadding(p, p, p, p)
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@EngineActivity, 20).toFloat())
        }
        val dtcHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        dtcHeader.addView(TextView(this).apply {
            text = "FAULT CODES (DTC)"
            textSize = 12f; letterSpacing = 0.08f; paint.isFakeBoldText = true; setTextColor(theme.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val btnScan = TextView(this).apply {
            text = "Read"
            textSize = 11f; paint.isFakeBoldText = true; setTextColor(theme.accentGlow)
            setPadding(UiHelpers.dp(this@EngineActivity, 10), UiHelpers.dp(this@EngineActivity, 6), UiHelpers.dp(this@EngineActivity, 10), UiHelpers.dp(this@EngineActivity, 6))
            background = ThemeManager.rippleButton(theme.accentSoft, theme.accent, theme.borderAccent, 1, UiHelpers.dp(this@EngineActivity, 10).toFloat())
            setOnClickListener {
                app.obd.readDtcsNow { _, _ -> runOnUiThread { Toast.makeText(this@EngineActivity, "Fault codes refreshed", Toast.LENGTH_SHORT).show() } }
            }
        }
        dtcHeader.addView(btnScan)
        dtcCard.addView(dtcHeader)

        val scroll = ScrollView(this).apply { scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY }
        dtcContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, UiHelpers.dp(this@EngineActivity, 8), 0, 0)
        }
        scroll.addView(dtcContainer)
        dtcCard.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        btnClearDtcs = TextView(this).apply {
            text = "Clear Codes (Parked Only)"
            textSize = 12f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
            minHeight = UiHelpers.dp(this@EngineActivity, 44)
            setTextColor(theme.textPrimary)
            background = ThemeManager.rippleButton(theme.surfaceElevated, theme.danger, theme.border, 1, UiHelpers.dp(this@EngineActivity, 12).toFloat())
            setOnClickListener { attemptClearCodes() }
        }
        dtcCard.addView(btnClearDtcs, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiHelpers.dp(this, 44)).apply {
            topMargin = UiHelpers.dp(this@EngineActivity, 8)
        })

        mainRow.addView(dtcCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
            marginStart = UiHelpers.dp(this@EngineActivity, 12)
        })
        root.addView(mainRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun makeGauge(label: String, unit: String, warnFrac: Float): GaugeArcView = GaugeArcView(this).apply {
        this.label = label
        this.unit = unit
        this.warnThreshold = warnFrac
        this.accentColor = theme.accent
        this.trackColor = theme.border
        this.textPrimary = theme.textPrimary
        this.textSecondary = theme.textSecondary
        this.dangerColor = theme.danger
    }

    private fun wrapGauge(gauge: GaugeArcView): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        setPadding(UiHelpers.dp(this@EngineActivity, 6), UiHelpers.dp(this@EngineActivity, 6), UiHelpers.dp(this@EngineActivity, 6), UiHelpers.dp(this@EngineActivity, 6))
        background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@EngineActivity, 18).toFloat())
        addView(gauge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
    }

    private fun renderSnapshot(s: ObdSnapshot) {
        val connected = s.state == ObdState.CONNECTED || s.state == ObdState.SIMULATED
        tvStatus.text = "${s.state.label} • ${s.statusDetail}"
        btnConnect.text = if (connected) "Disconnect" else "Connect OBD"

        val noConnReason = if (connected) "Unread" else "No OBD"

        setGauge(gRpm, s.rpm?.toString(), s.rpm?.let { it / 6000f }, noConnReason, (s.rpm ?: 0) >= 4800)
        setGauge(gCoolant, s.coolantC?.toString(), s.coolantC?.let { (it + 20) / 140f }, noConnReason, (s.coolantC ?: 0) >= app.prefs.overheatThresholdC)
        setGauge(
            gBattery,
            s.batteryV?.let { String.format("%.1f", it) },
            s.batteryV?.let { ((it - 10.0) / 6.0).toFloat() },
            noConnReason,
            s.batteryV != null && ((s.rpm ?: 0) > 400 && s.batteryV < app.prefs.lowBatteryThresholdV || s.batteryV > 15.2)
        )
        val fuelReason = if (connected && "FUEL" in s.unsupportedPids) "Unsupported" else noConnReason
        setGauge(gFuel, s.fuelPct?.toString(), s.fuelPct?.let { it / 100f }, fuelReason, (s.fuelPct ?: 100) <= 12)
        setGauge(gSpeed, s.speedKmh?.toString(), s.speedKmh?.let { it / 180f }, noConnReason, false)
        setGauge(gLoad, s.engineLoadPct?.toString(), s.engineLoadPct?.let { it / 100f }, noConnReason, (s.engineLoadPct ?: 0) >= 92)

        // Health warning banner
        val warnings = mutableListOf<String>()
        if (s.coolantC != null && s.coolantC >= app.prefs.overheatThresholdC) {
            warnings.add("OVERHEAT WARNING: ${s.coolantC}°C (threshold ${app.prefs.overheatThresholdC}°C) — Pull over safely!")
        }
        if (s.batteryV != null && (s.rpm ?: 0) > 400 && s.batteryV < app.prefs.lowBatteryThresholdV) {
            warnings.add("NOT CHARGING: ${String.format("%.1fV", s.batteryV)} while running — Check alternator!")
        } else if (s.batteryV != null && s.batteryV > 15.2) {
            warnings.add("OVER-VOLTAGE: ${String.format("%.1fV", s.batteryV)} — Check regulator!")
        }
        if (warnings.isNotEmpty()) {
            warnBanner.visibility = View.VISIBLE
            warnBanner.text = warnings.joinToString("  •  ")
        } else {
            warnBanner.visibility = View.GONE
        }

        // DTCs list
        dtcContainer.removeAllViews()
        val allCodes = (s.dtcCodes.map { it to "STORED" } + s.pendingDtcCodes.map { it to "PENDING" })
        if (!connected) {
            dtcContainer.addView(emptyDtcText("No ELM327 adapter connected.\n\nEverything in DriveDeck works without one. Tap Connect OBD to pair Bluetooth or Wi-Fi adapter."))
        } else if (allCodes.isEmpty()) {
            dtcContainer.addView(emptyDtcText("No fault codes reported by the ECU.\n\nAll emissions/engine monitors queried read-only."))
        } else {
            allCodes.forEach { (code, kind) ->
                val info = DtcDictionary.lookup(code)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    val p = UiHelpers.dp(this@EngineActivity, 10)
                    setPadding(p, p, p, p)
                    val borderCol = when (info.severity) {
                        "URGENT" -> theme.danger
                        "CAUTION" -> theme.warn
                        else -> theme.border
                    }
                    background = ThemeManager.roundedCard(theme.surfaceElevated, borderCol, 1, UiHelpers.dp(this@EngineActivity, 12).toFloat())
                }
                row.addView(TextView(this).apply {
                    text = "${info.code} • $kind • ${info.title}"
                    textSize = 13f; paint.isFakeBoldText = true; setTextColor(theme.textPrimary)
                })
                row.addView(TextView(this).apply {
                    text = info.explanation
                    textSize = 11.5f; setTextColor(theme.textSecondary)
                    setPadding(0, UiHelpers.dp(this@EngineActivity, 3), 0, 0)
                })
                row.addView(TextView(this).apply {
                    text = "Next step: ${info.advice}"
                    textSize = 11f; setTextColor(theme.accentGlow)
                    setPadding(0, UiHelpers.dp(this@EngineActivity, 3), 0, 0)
                })
                dtcContainer.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = UiHelpers.dp(this@EngineActivity, 8)
                })
            }
        }
    }

    private fun setGauge(g: GaugeArcView, value: String?, progress: Float?, reason: String, warn: Boolean) {
        if (value != null && progress != null) {
            g.hasValue = true
            g.valueText = value
            g.progress = progress
            g.reasonText = null
            g.isWarning = warn
        } else {
            g.hasValue = false
            g.valueText = "--"
            g.progress = 0f
            g.reasonText = reason
            g.isWarning = false
        }
    }

    private fun emptyDtcText(msg: String): TextView = TextView(this).apply {
        text = msg
        textSize = 12.5f
        setTextColor(theme.textSecondary)
        setLineSpacing(UiHelpers.dp(this@EngineActivity, 3).toFloat(), 1f)
        setPadding(0, UiHelpers.dp(this@EngineActivity, 12), 0, 0)
    }

    private fun attemptClearCodes() {
        val speed = maxOf(app.locationWeather.currentSpeedKmh() ?: 0f, (app.obd.snapshot.value.speedKmh ?: 0).toFloat())
        if (speed > 1f) {
            UiHelpers.showStyledInfo(this, theme, "Vehicle Moving", "Fault codes can ONLY be cleared while parked (speed 0 km/h). Pull over and stop safely first.")
            return
        }
        UiHelpers.showStyledConfirm(
            this, theme,
            "Confirm Clear Fault Codes?",
            "This sends read-only standard Mode 04 clear. Only clear codes if you understand the cause — underlying faults will return until repaired. Engine should be ignition ON, parked.",
            "Clear Codes Now", "Cancel"
        ) {
            app.obd.clearDtcsIfParked(speed) { _, msg ->
                runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun showConnectDialog() {
        val cur = app.obd.snapshot.value.state
        if (cur == ObdState.CONNECTED || cur == ObdState.SIMULATED || cur == ObdState.CONNECTING) {
            app.obd.disconnect()
            return
        }
        val items = mutableListOf("Wi-Fi ELM327 (192.168.0.10:35000)…", "Pair / Select Bluetooth ELM327…")
        if (BuildConfig.DEBUG) items.add("Simulated ELM327 (Debug Test Only)")

        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
            .setTitle("Connect ELM327 OBD-II")
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> showWifiDialog()
                    1 -> showBluetoothPicker()
                    2 -> app.obd.connectSimulatedForTest(FakeElm327Source())
                }
            }
            .show()
    }

    private fun showWifiDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiHelpers.dp(this@EngineActivity, 20)
            setPadding(p, p, p, p)
            background = ThemeManager.roundedCard(theme.surface, theme.borderAccent, 2, UiHelpers.dp(this@EngineActivity, 18).toFloat())
        }
        val hostEt = EditText(this).apply {
            setText(app.prefs.obdWifiHost); hint = "IP address (e.g. 192.168.0.10)"; setTextColor(theme.textPrimary); setHintTextColor(theme.textSecondary)
        }
        val portEt = EditText(this).apply {
            setText(app.prefs.obdWifiPort.toString()); hint = "Port (default 35000)"; setTextColor(theme.textPrimary); setHintTextColor(theme.textSecondary)
        }
        box.addView(TextView(this).apply { text = "Wi-Fi ELM327 Host & Port"; textSize = 16f; paint.isFakeBoldText = true; setTextColor(theme.textPrimary) })
        box.addView(hostEt)
        box.addView(portEt)
        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
            .setView(box)
            .setPositiveButton("Connect") { _, _ ->
                app.obd.connectWifi(hostEt.text.toString(), portEt.text.toString().toIntOrNull() ?: 35000)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showBluetoothPicker() {
        val devs = app.obd.getPairedDevices()
        if (devs.isEmpty()) {
            UiHelpers.showStyledInfo(this, theme, "No Paired Bluetooth Devices", "Pair your ELM327 adapter in Android Bluetooth settings first, then return here.")
            return
        }
        val names = devs.map { runCatching { "${it.name ?: "Device"} (${it.address})" }.getOrDefault(it.address) }.toTypedArray()
        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
            .setTitle("Choose Paired ELM327")
            .setItems(names) { _, which -> app.obd.connectBluetooth(devs[which]) }
            .show()
    }

    private fun showTripLogDialog() {
        val trips = app.prefs.getTripLog()
        val msg = if (trips.isEmpty()) {
            "No completed trips logged yet. Drive with GPS active (or OBD connected) and DriveDeck saves real trip summaries locally."
        } else {
            val fmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
            trips.take(15).joinToString("\n\n") { t ->
                val cool = t.maxCoolantC?.let { " • Max ${it}°C" } ?: ""
                val bat = t.minBatteryV?.let { " • Min ${String.format("%.1fV", it)}" } ?: ""
                "${fmt.format(Date(t.startTimeMs))}\n${UiHelpers.formatDurationCompact(t.durationSec)} • ${String.format("%.1f km", t.distanceKm)} • Max ${t.maxSpeedKmh} km/h$cool$bat"
            }
        }
        UiHelpers.showStyledInfo(this, theme, "Trip Log (Local Only)", msg)
    }
}
