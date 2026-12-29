package com.yashit.drivedeck.ui

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.ui.views.GaugeArcView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Sport cockpit screen:
 *  - Big GPS/OBD speed readout & themed radial Sport dial.
 *  - Optional timed 0–60 / 0–80 / 0–100 km/h run with Result Card & remembered best times.
 *  - Persistent Track / closed-road safety warning.
 *  - Never invents speed — shows "--" with plain reason if no GPS/OBD signal.
 */
class SportActivity : AppCompatActivity() {

    private enum class TimerState { IDLE, ARMED, RUNNING, DONE }

    private lateinit var app: DriveDeckApp
    private lateinit var theme: ResolvedTheme
    private lateinit var speedGauge: GaugeArcView
    private lateinit var tvSourceChip: TextView
    private lateinit var tvTimerStatus: TextView
    private lateinit var tvStopwatch: TextView
    private lateinit var btnArm: TextView
    private lateinit var resultCard: LinearLayout
    private lateinit var tvResultTitle: TextView
    private lateinit var tvResultValue: TextView
    private lateinit var tvResultSub: TextView
    private lateinit var bestContainer: LinearLayout
    private val targetChips = mutableMapOf<Int, TextView>()

    private var selectedTargetKmh = 100
    private var timerState = TimerState.IDLE
    private var runStartMs = 0L
    private var peakSpeedKmh = 0
    private var lastElapsedSec = 0.0
    private val handler = Handler(Looper.getMainLooper())

    private val tickRunnable = object : Runnable {
        override fun run() {
            updateTelemetry()
            handler.postDelayed(this, 80L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = DriveDeckApp.instance
        theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        UiHelpers.applyImmersiveMode(this)
        UiHelpers.applyWindowDim(this, app.prefs.screenDimLevel)
        buildUi()
        renderBestTimes()
        lifecycleScope.launch {
            app.obd.snapshot.collectLatest { updateTelemetry() }
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bg)
            val p = UiHelpers.dp(this@SportActivity, 16)
            setPadding(p, UiHelpers.dp(this@SportActivity, 12), p, p)
        }

        // Top Bar with Track Warning
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnBack = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            val pad = UiHelpers.dp(this@SportActivity, 12)
            setPadding(pad, pad, pad, pad)
            ThemeManager.styleIcon(this, theme.textPrimary)
            background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@SportActivity, 16).toFloat())
            setOnClickListener { finish() }
        }
        topBar.addView(btnBack, LinearLayout.LayoutParams(UiHelpers.dp(this, 48), UiHelpers.dp(this, 48)))

        val titleTv = TextView(this).apply {
            text = "SPORT TELEMETRY"
            textSize = 20f
            paint.isFakeBoldText = true
            letterSpacing = 0.08f
            setTextColor(theme.textPrimary)
        }
        topBar.addView(titleTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = UiHelpers.dp(this@SportActivity, 14)
        })

        val warnPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiHelpers.dp(this@SportActivity, 12), UiHelpers.dp(this@SportActivity, 6), UiHelpers.dp(this@SportActivity, 12), UiHelpers.dp(this@SportActivity, 6))
            background = ThemeManager.roundedCard(Color.parseColor("#2B1F0B"), theme.warn, 1, UiHelpers.dp(this@SportActivity, 16).toFloat())
        }
        val warnIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_warning)
            ThemeManager.styleIcon(this, theme.warn)
        }
        val warnTv = TextView(this).apply {
            text = getString(R.string.track_warning)
            textSize = 11f
            setTextColor(Color.parseColor("#FDE68A"))
        }
        warnPill.addView(warnIcon, LinearLayout.LayoutParams(UiHelpers.dp(this, 16), UiHelpers.dp(this, 16)).apply { marginEnd = UiHelpers.dp(this@SportActivity, 6) })
        warnPill.addView(warnTv)
        topBar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        topBar.addView(warnPill)
        root.addView(topBar)

        // Main Split Row: Big Dial Left, Acceleration Timer + Result + Best Times Right
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiHelpers.dp(this@SportActivity, 14), 0, 0)
        }

        // Left: Giant Speed Gauge
        val gaugeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@SportActivity, 24).toFloat())
            setPadding(UiHelpers.dp(this@SportActivity, 14), UiHelpers.dp(this@SportActivity, 12), UiHelpers.dp(this@SportActivity, 14), UiHelpers.dp(this@SportActivity, 12))
        }
        tvSourceChip = TextView(this).apply {
            text = "NO SIGNAL"
            textSize = 11f
            paint.isFakeBoldText = true
            letterSpacing = 0.10f
            setTextColor(theme.accentGlow)
            setPadding(UiHelpers.dp(this@SportActivity, 12), UiHelpers.dp(this@SportActivity, 5), UiHelpers.dp(this@SportActivity, 12), UiHelpers.dp(this@SportActivity, 5))
            background = ThemeManager.roundedCard(theme.accentSoft, theme.borderAccent, 1, UiHelpers.dp(this@SportActivity, 14).toFloat())
        }
        gaugeCard.addView(tvSourceChip)

        speedGauge = GaugeArcView(this).apply {
            bigMode = true
            label = "SPEED"
            unit = if (app.prefs.useKmh) "km/h" else "mph"
            accentColor = theme.accent
            trackColor = theme.border
            textPrimary = theme.textPrimary
            textSecondary = theme.textSecondary
            dangerColor = theme.danger
            warnThreshold = 0.80f
        }
        gaugeCard.addView(speedGauge, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        body.addView(gaugeCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.05f))

        // Right: Timed 0-60 / 0-80 / 0-100 Panel
        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiHelpers.dp(this@SportActivity, 14), 0, 0, 0)
        }

        val timerCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@SportActivity, 22).toFloat())
            val p = UiHelpers.dp(this@SportActivity, 16)
            setPadding(p, p, p, p)
        }

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        listOf(60, 80, 100).forEach { target ->
            val chip = TextView(this).apply {
                text = "0–$target"
                textSize = 14f
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                minHeight = UiHelpers.dp(this@SportActivity, 44)
                ThemeManager.styleChip(this, target == selectedTargetKmh, theme, UiHelpers.dp(this@SportActivity, 14).toFloat())
                setOnClickListener {
                    selectedTargetKmh = target
                    timerState = TimerState.IDLE
                    updateTargetChips()
                }
            }
            targetChips[target] = chip
            modeRow.addView(chip, LinearLayout.LayoutParams(0, UiHelpers.dp(this, 44), 1f).apply {
                if (target != 60) marginStart = UiHelpers.dp(this@SportActivity, 8)
            })
        }
        timerCard.addView(modeRow)

        tvStopwatch = TextView(this).apply {
            text = "0.00 s"
            textSize = 44f
            paint.isFakeBoldText = true
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
            setTextColor(theme.textPrimary)
            setPadding(0, UiHelpers.dp(this@SportActivity, 14), 0, UiHelpers.dp(this@SportActivity, 4))
        }
        tvTimerStatus = TextView(this).apply {
            text = "Tap Arm when stopped on a closed track."
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(theme.textSecondary)
        }
        timerCard.addView(tvStopwatch)
        timerCard.addView(tvTimerStatus)

        btnArm = TextView(this).apply {
            text = "ARM 0–100 RUN"
            textSize = 15f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            minHeight = UiHelpers.dp(this@SportActivity, 50)
            setTextColor(theme.onAccent)
            background = ThemeManager.rippleButton(theme.accent, theme.accentGlow, Color.TRANSPARENT, 0, UiHelpers.dp(this@SportActivity, 16).toFloat())
            setOnClickListener { onArmOrResetTapped() }
        }
        timerCard.addView(btnArm, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiHelpers.dp(this, 50)).apply {
            topMargin = UiHelpers.dp(this@SportActivity, 14)
        })
        rightCol.addView(timerCard)

        // Result Card (shown after completing run)
        resultCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.roundedCard(theme.accentSoft, theme.accent, 2, UiHelpers.dp(this@SportActivity, 20).toFloat())
            val p = UiHelpers.dp(this@SportActivity, 14)
            setPadding(p, p, p, p)
            visibility = View.GONE
        }
        tvResultTitle = TextView(this).apply {
            text = "RUN RESULT"
            textSize = 11f; letterSpacing = 0.12f; paint.isFakeBoldText = true; setTextColor(theme.accentGlow)
        }
        tvResultValue = TextView(this).apply {
            text = "--"; textSize = 28f; paint.isFakeBoldText = true; fontFeatureSettings = "tnum"; setTextColor(theme.textPrimary)
        }
        tvResultSub = TextView(this).apply {
            text = ""; textSize = 12f; setTextColor(theme.textSecondary)
        }
        resultCard.addView(tvResultTitle)
        resultCard.addView(tvResultValue)
        resultCard.addView(tvResultSub)
        rightCol.addView(resultCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiHelpers.dp(this@SportActivity, 12)
        })

        // Remembered Best Times Card
        val bestCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@SportActivity, 20).toFloat())
            val p = UiHelpers.dp(this@SportActivity, 14)
            setPadding(p, p, p, p)
        }
        val bestHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bestHeader.addView(TextView(this).apply {
            text = "BEST TIMES (SAVED LOCALLY)"
            textSize = 11f; letterSpacing = 0.10f; paint.isFakeBoldText = true; setTextColor(theme.textSecondary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bestHeader.addView(TextView(this).apply {
            text = "Clear"
            textSize = 11f
            setTextColor(theme.accentGlow)
            setPadding(UiHelpers.dp(this@SportActivity, 10), UiHelpers.dp(this@SportActivity, 4), UiHelpers.dp(this@SportActivity, 10), UiHelpers.dp(this@SportActivity, 4))
            setOnClickListener {
                UiHelpers.showStyledConfirm(this@SportActivity, theme, "Clear Best Times?", "Remove saved 0–60, 0–80, and 0–100 best times?", "Clear", "Cancel") {
                    app.prefs.clearAccelBests()
                    renderBestTimes()
                }
            }
        })
        bestCard.addView(bestHeader)
        bestContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiHelpers.dp(this@SportActivity, 8), 0, 0)
        }
        bestCard.addView(bestContainer)
        rightCol.addView(bestCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiHelpers.dp(this@SportActivity, 12)
        })

        body.addView(rightCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        root.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun updateTargetChips() {
        targetChips.forEach { (k, tv) ->
            ThemeManager.styleChip(tv, k == selectedTargetKmh, theme, UiHelpers.dp(this, 14).toFloat())
        }
        if (timerState == TimerState.IDLE) {
            btnArm.text = "ARM 0–$selectedTargetKmh RUN"
            tvTimerStatus.text = "Tap Arm when stopped on a closed track."
        }
    }

    private fun onArmOrResetTapped() {
        val (spd, src) = readSpeedAndSource()
        when (timerState) {
            TimerState.IDLE, TimerState.DONE -> {
                resultCard.visibility = View.GONE
                if (spd == null) {
                    Toast.makeText(this, "No GPS or OBD speed signal yet.", Toast.LENGTH_SHORT).show()
                    return
                }
                if (spd > 3f) {
                    tvTimerStatus.text = "Stop completely (< 2 km/h) before launching 0–$selectedTargetKmh."
                    timerState = TimerState.ARMED
                    btnArm.text = "CANCEL ARMED"
                } else {
                    timerState = TimerState.ARMED
                    peakSpeedKmh = 0
                    tvStopwatch.text = "0.00 s"
                    tvTimerStatus.text = "READY ($src) — timer starts automatically on launch!"
                    btnArm.text = "CANCEL ARMED"
                }
            }
            TimerState.ARMED, TimerState.RUNNING -> {
                timerState = TimerState.IDLE
                btnArm.text = "ARM 0–$selectedTargetKmh RUN"
                tvTimerStatus.text = "Run cancelled."
            }
        }
    }

    private fun readSpeedAndSource(): Pair<Float?, String> {
        val obdSpd = app.obd.snapshot.value.speedKmh
        if (obdSpd != null) return obdSpd.toFloat() to if (app.obd.snapshot.value.isSimulated) "OBD SIM" else "OBD"
        val gpsSpd = app.locationWeather.currentSpeedKmh()
        if (gpsSpd != null) return gpsSpd to "GPS"
        return null to "NO SIGNAL"
    }

    private fun updateTelemetry() {
        val (rawKmh, src) = readSpeedAndSource()
        tvSourceChip.text = src
        if (rawKmh != null) {
            val disp = if (app.prefs.useKmh) rawKmh else rawKmh * 0.621371f
            val maxDisp = if (app.prefs.useKmh) 180f else 120f
            speedGauge.hasValue = true
            speedGauge.valueText = "${disp.toInt()}"
            speedGauge.unit = if (app.prefs.useKmh) "km/h" else "mph"
            speedGauge.progress = (disp / maxDisp).coerceIn(0f, 1f)
            speedGauge.reasonText = null

            when (timerState) {
                TimerState.ARMED -> {
                    if (rawKmh >= 2.5f && peakSpeedKmh == 0) {
                        timerState = TimerState.RUNNING
                        runStartMs = System.currentTimeMillis()
                        peakSpeedKmh = rawKmh.toInt()
                        btnArm.text = "ABORT RUN"
                        tvTimerStatus.text = "Timing 0–$selectedTargetKmh km/h…"
                    }
                }
                TimerState.RUNNING -> {
                    val elapsed = (System.currentTimeMillis() - runStartMs) / 1000.0
                    lastElapsedSec = elapsed
                    if (rawKmh.toInt() > peakSpeedKmh) peakSpeedKmh = rawKmh.toInt()
                    tvStopwatch.text = String.format("%.2f s", elapsed)
                    if (rawKmh >= selectedTargetKmh) {
                        timerState = TimerState.DONE
                        val isBest = app.prefs.recordAccelRunIfBest(selectedTargetKmh, elapsed, src)
                        resultCard.visibility = View.VISIBLE
                        tvResultTitle.text = if (isBest) "NEW BEST • 0–$selectedTargetKmh KM/H" else "RESULT • 0–$selectedTargetKmh KM/H"
                        tvResultValue.text = String.format("%.2f s", elapsed)
                        tvResultSub.text = "Source: $src • Peak: $peakSpeedKmh km/h"
                        tvTimerStatus.text = "Complete! Tap to arm again."
                        btnArm.text = "ARM 0–$selectedTargetKmh RUN"
                        renderBestTimes()
                    }
                }
                else -> {}
            }
        } else {
            speedGauge.hasValue = false
            speedGauge.valueText = "--"
            speedGauge.progress = 0f
            speedGauge.reasonText = if (app.locationWeather.hasLocationPermission()) "Waiting GPS/OBD" else "GPS permission off"
        }
    }

    private fun renderBestTimes() {
        bestContainer.removeAllViews()
        listOf(60, 80, 100).forEachIndexed { idx, t ->
            val rec = app.prefs.getBestAccel(t)
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(UiHelpers.dp(this@SportActivity, 8), UiHelpers.dp(this@SportActivity, 10), UiHelpers.dp(this@SportActivity, 8), UiHelpers.dp(this@SportActivity, 10))
                background = ThemeManager.roundedCard(theme.surfaceElevated, theme.border, 1, UiHelpers.dp(this@SportActivity, 14).toFloat())
            }
            cell.addView(TextView(this).apply {
                text = "0–$t km/h"
                textSize = 10f; setTextColor(theme.textSecondary)
            })
            cell.addView(TextView(this).apply {
                text = if (rec != null) String.format("%.2f s", rec.seconds) else "--"
                textSize = 18f; paint.isFakeBoldText = true; fontFeatureSettings = "tnum"
                setTextColor(if (rec != null) theme.textPrimary else theme.textSecondary)
            })
            cell.addView(TextView(this).apply {
                text = rec?.source ?: "No run yet"
                textSize = 10f; setTextColor(theme.accentGlow)
            })
            bestContainer.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx > 0) marginStart = UiHelpers.dp(this@SportActivity, 8)
            })
        }
    }

    override fun onResume() {
        super.onResume()
        app.locationWeather.start()
        handler.post(tickRunnable)
    }

    override fun onPause() {
        handler.removeCallbacks(tickRunnable)
        super.onPause()
    }
}
