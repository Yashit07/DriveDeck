package com.yashit.drivedeck.core

import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.yashit.drivedeck.data.HeadlightMode
import com.yashit.drivedeck.data.PrefsStore
import com.yashit.drivedeck.data.SignalState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Passive, zero-root, zero-Accessibility vehicle signal observer for Rockchip auto_rk_t20:
 *  - Headlights: watches `carletter_night_mode` across Settings.Global, Settings.System,
 *    and Settings.Secure, plus common CarLetter / Rockchip / MTC / FYT / iMotor night-mode
 *    broadcast actions, with offline astronomical Sunset and Manual fallbacks.
 *  - Blinkers/indicators: passively listens for optional known vendor broadcasts, reports
 *    honestly that live blinkers are unreachable via standard Android APIs / SAE J1979 OBD-II
 *    Mode 01, and never fakes live blinker state (only welcome/goodbye/demo animations).
 *  - Key-off / ACC / Sleep: watches ACTION_SCREEN_OFF/ON, ACTION_SHUTDOWN,
 *    ACTION_POWER_DISCONNECTED/CONNECTED, and common Rockchip ACC broadcasts.
 */
class VehicleSignalMonitor(
    private val context: Context,
    private val prefs: PrefsStore
) {
    private val handler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(SignalState())
    val state: StateFlow<SignalState> = _state.asStateFlow()

    var onKeyOffListener: (() -> Unit)? = null
    var onWakeListener: (() -> Unit)? = null

    private var started = false
    private var lastLat: Double = 28.6139 // Fallback India latitude used only if GPS absent & sunset mode selected
    private var lastLon: Double = 77.2090
    private var lastHasRealGps: Boolean = false
    private var lastBroadcastNight: Boolean? = null
    private var lastBroadcastAction: String? = null
    private var simulatedHeadlight: Boolean? = null
    private var blinkerDemoRunnable: Runnable? = null
    private var blinkerDemoPhase = 0

    private val settingsObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            refreshHeadlightState()
        }
    }

    private val powerAndVendorReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val now = System.currentTimeMillis()
            when (action) {
                Intent.ACTION_SCREEN_OFF -> {
                    updateState {
                        it.copy(
                            keyOffState = "Screen off / Sleep signal received",
                            lastPowerEvent = "ACTION_SCREEN_OFF",
                            lastPowerEventMs = now
                        )
                    }
                    onKeyOffListener?.invoke()
                }
                Intent.ACTION_SCREEN_ON -> {
                    updateState {
                        it.copy(
                            keyOffState = "Awake (resumed from sleep)",
                            lastPowerEvent = "ACTION_SCREEN_ON",
                            lastPowerEventMs = now
                        )
                    }
                    onWakeListener?.invoke()
                }
                Intent.ACTION_SHUTDOWN,
                "android.intent.action.ACTION_REQUEST_SHUTDOWN",
                "autochips.intent.action.QB_POWEROFF",
                "com.imotor.acc_off",
                "com.carletter.acc_off",
                "com.yf.acc_off" -> {
                    updateState {
                        it.copy(
                            keyOffState = "Key-off / Shutdown reported",
                            lastPowerEvent = action,
                            lastPowerEventMs = now
                        )
                    }
                    onKeyOffListener?.invoke()
                }
                "autochips.intent.action.QB_POWERON",
                "com.imotor.acc_on",
                "com.carletter.acc_on",
                "com.yf.acc_on",
                "com.microntek.bootcheck" -> {
                    updateState {
                        it.copy(
                            keyOffState = "ACC ON / Wake reported",
                            lastPowerEvent = action,
                            lastPowerEventMs = now
                        )
                    }
                    onWakeListener?.invoke()
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    updateState {
                        it.copy(
                            lastPowerEvent = "ACTION_POWER_DISCONNECTED",
                            lastPowerEventMs = now
                        )
                    }
                }
                Intent.ACTION_POWER_CONNECTED -> {
                    updateState {
                        it.copy(
                            lastPowerEvent = "ACTION_POWER_CONNECTED",
                            lastPowerEventMs = now
                        )
                    }
                }
                in HEADLIGHT_BROADCAST_ACTIONS -> {
                    val parsed = parseBooleanExtra(intent)
                    if (parsed != null) {
                        lastBroadcastNight = parsed
                        lastBroadcastAction = action
                        refreshHeadlightState()
                    }
                }
                in BLINKER_BROADCAST_ACTIONS -> {
                    parseBlinkerIntent(intent, action)
                }
            }
        }
    }

    private val periodicCheckRunnable = object : Runnable {
        override fun run() {
            refreshHeadlightState()
            handler.postDelayed(this, 15_000L)
        }
    }

    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    fun start() {
        if (started) return
        started = true
        val cr = context.contentResolver
        tryRegisterObserver(cr, Settings.Global.getUriFor(CARLETTER_NIGHT_KEY))
        tryRegisterObserver(cr, Settings.System.getUriFor(CARLETTER_NIGHT_KEY))
        tryRegisterObserver(cr, Settings.Secure.getUriFor(CARLETTER_NIGHT_KEY))

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SHUTDOWN)
            addAction("android.intent.action.ACTION_REQUEST_SHUTDOWN")
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction("autochips.intent.action.QB_POWEROFF")
            addAction("autochips.intent.action.QB_POWERON")
            addAction("com.microntek.bootcheck")
            addAction("com.imotor.acc_off")
            addAction("com.imotor.acc_on")
            addAction("com.carletter.acc_off")
            addAction("com.carletter.acc_on")
            addAction("com.yf.acc_off")
            addAction("com.yf.acc_on")
            HEADLIGHT_BROADCAST_ACTIONS.forEach { addAction(it) }
            BLINKER_BROADCAST_ACTIONS.forEach { addAction(it) }
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                // Invoke registerReceiver(BroadcastReceiver, IntentFilter, int) with RECEIVER_EXPORTED (0x2)
                // via reflection so compileSdk stays strictly 30 while Android 13+/14+ stays compliant.
                val method = Context::class.java.getMethod(
                    "registerReceiver",
                    BroadcastReceiver::class.java,
                    IntentFilter::class.java,
                    Int::class.javaPrimitiveType
                )
                method.invoke(context, powerAndVendorReceiver, filter, 0x2)
            } else {
                context.registerReceiver(powerAndVendorReceiver, filter)
            }
        } catch (_: Exception) {
            runCatching { context.registerReceiver(powerAndVendorReceiver, filter) }
        }

        refreshHeadlightState()
        handler.postDelayed(periodicCheckRunnable, 15_000L)
        syncBlinkerDemoFromPrefs()
    }

    fun stop() {
        if (!started) return
        started = false
        handler.removeCallbacks(periodicCheckRunnable)
        stopBlinkerDemoLoop()
        try {
            context.contentResolver.unregisterContentObserver(settingsObserver)
        } catch (_: Exception) {
        }
        try {
            context.unregisterReceiver(powerAndVendorReceiver)
        } catch (_: Exception) {
        }
    }

    fun updateLocation(lat: Double, lon: Double) {
        lastLat = lat
        lastLon = lon
        lastHasRealGps = true
        if (prefs.headlightMode == HeadlightMode.SUNSET) {
            refreshHeadlightState()
        }
    }

    fun setSimulatedHeadlight(on: Boolean?) {
        simulatedHeadlight = on
        refreshHeadlightState()
    }

    fun syncBlinkerDemoFromPrefs() {
        if (prefs.indicatorDemoEnabled) {
            startBlinkerDemoLoop()
        } else {
            stopBlinkerDemoLoop()
            updateState {
                it.copy(
                    blinkerDemoActive = false,
                    blinkerLeftOn = false,
                    blinkerRightOn = false,
                    blinkerSource = BLINKER_HONEST_SOURCE
                )
            }
        }
    }

    private fun startBlinkerDemoLoop() {
        if (blinkerDemoRunnable != null) return
        val r = object : Runnable {
            override fun run() {
                blinkerDemoPhase = (blinkerDemoPhase + 1) % 6
                val left = blinkerDemoPhase == 0 || blinkerDemoPhase == 4
                val right = blinkerDemoPhase == 2 || blinkerDemoPhase == 4
                updateState {
                    it.copy(
                        blinkerDemoActive = true,
                        blinkerLeftOn = left,
                        blinkerRightOn = right,
                        blinkerSource = "Demo toggle active (not live car signal)"
                    )
                }
                handler.postDelayed(this, 520L)
            }
        }
        blinkerDemoRunnable = r
        handler.post(r)
    }

    private fun stopBlinkerDemoLoop() {
        blinkerDemoRunnable?.let { handler.removeCallbacks(it) }
        blinkerDemoRunnable = null
    }

    fun refreshHeadlightState() {
        val now = System.currentTimeMillis()
        simulatedHeadlight?.let { sim ->
            updateState {
                it.copy(
                    headlightsOn = sim,
                    headlightSource = "Simulated (test)",
                    headlightRawValue = if (sim) "1 (simulated)" else "0 (simulated)",
                    headlightUpdatedMs = now,
                    carLetterNightModeDetected = true
                )
            }
            return
        }

        val (carLetterVal, carLetterTable) = readCarLetterNightSetting()
        val foundCarLetter = carLetterVal != null || lastBroadcastNight != null

        when (prefs.headlightMode) {
            HeadlightMode.MANUAL -> {
                val on = prefs.manualHeadlightsOn
                updateState {
                    it.copy(
                        headlightsOn = on,
                        headlightSource = "Manual toggle",
                        headlightRawValue = if (on) "ON" else "OFF",
                        headlightUpdatedMs = now,
                        carLetterNightModeDetected = foundCarLetter
                    )
                }
            }
            HeadlightMode.SUNSET -> {
                val isDark = SunsetCalc.isAfterSunsetOrBeforeSunrise(lastLat, lastLon, now)
                val locNote = if (lastHasRealGps) "GPS sunset" else "Default-region sunset (no GPS)"
                updateState {
                    it.copy(
                        headlightsOn = isDark,
                        headlightSource = "Fallback: $locNote",
                        headlightRawValue = if (isDark) "After sunset" else "Daytime",
                        headlightUpdatedMs = now,
                        carLetterNightModeDetected = foundCarLetter
                    )
                }
            }
            HeadlightMode.LINKED -> {
                when {
                    carLetterVal != null -> {
                        val on = interpretNightSetting(carLetterVal)
                        updateState {
                            it.copy(
                                headlightsOn = on,
                                headlightSource = "carletter_night_mode ($carLetterTable)",
                                headlightRawValue = carLetterVal,
                                headlightUpdatedMs = now,
                                carLetterNightModeDetected = true
                            )
                        }
                    }
                    lastBroadcastNight != null -> {
                        updateState {
                            it.copy(
                                headlightsOn = lastBroadcastNight == true,
                                headlightSource = "Broadcast: ${lastBroadcastAction ?: "vendor"}",
                                headlightRawValue = lastBroadcastNight.toString(),
                                headlightUpdatedMs = now,
                                carLetterNightModeDetected = true
                            )
                        }
                    }
                    else -> {
                        // Also check standard Android UI night mode before falling back to sunset
                        val uiModeNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                        val sunsetNight = SunsetCalc.isAfterSunsetOrBeforeSunrise(lastLat, lastLon, now)
                        updateState {
                            it.copy(
                                headlightsOn = sunsetNight,
                                headlightSource = "Linked unavailable — using sunset fallback (OS uiNight=$uiModeNight)",
                                headlightRawValue = "carletter_night_mode not found",
                                headlightUpdatedMs = now,
                                carLetterNightModeDetected = false
                            )
                        }
                    }
                }
            }
        }
    }

    private fun readCarLetterNightSetting(): Pair<String?, String> {
        val cr = context.contentResolver
        runCatching { Settings.System.getString(cr, CARLETTER_NIGHT_KEY) }.getOrNull()?.let {
            return it to "Settings.System"
        }
        runCatching { Settings.Global.getString(cr, CARLETTER_NIGHT_KEY) }.getOrNull()?.let {
            return it to "Settings.Global"
        }
        runCatching { Settings.Secure.getString(cr, CARLETTER_NIGHT_KEY) }.getOrNull()?.let {
            return it to "Settings.Secure"
        }
        return null to "None"
    }

    private fun interpretNightSetting(raw: String): Boolean {
        val clean = raw.trim().lowercase()
        return clean == "1" || clean == "true" || clean == "yes" || clean == "on" || clean == "night"
    }

    private fun parseBooleanExtra(intent: Intent): Boolean? {
        val keys = listOf(CARLETTER_NIGHT_KEY, "night_mode", "night", "state", "status", "value", "mode", "lamp", "ill", "on")
        for (k in keys) {
            if (!intent.hasExtra(k)) continue
            val extras = intent.extras ?: continue
            val v = extras.get(k) ?: continue
            when (v) {
                is Boolean -> return v
                is Int -> return v > 0
                is Long -> return v > 0L
                is String -> return interpretNightSetting(v)
            }
        }
        return null
    }

    private fun parseBlinkerIntent(intent: Intent, action: String) {
        val left = intent.getBooleanExtra("left", false) || intent.getIntExtra("state", 0) == 1
        val right = intent.getBooleanExtra("right", false) || intent.getIntExtra("state", 0) == 2
        val hazard = intent.getBooleanExtra("hazard", false) || intent.getIntExtra("state", 0) == 3
        updateState {
            it.copy(
                blinkerLeftOn = left || hazard,
                blinkerRightOn = right || hazard,
                blinkerSource = "Passive broadcast: $action",
                blinkerDemoActive = false
            )
        }
    }

    private fun tryRegisterObserver(cr: ContentResolver, uri: Uri?) {
        if (uri == null) return
        try {
            cr.registerContentObserver(uri, false, settingsObserver)
        } catch (_: Exception) {
        }
    }

    private inline fun updateState(transform: (SignalState) -> SignalState) {
        _state.value = transform(_state.value)
    }

    companion object {
        const val CARLETTER_NIGHT_KEY = "carletter_night_mode"
        const val BLINKER_HONEST_SOURCE =
            "Unavailable via public Android API / CarLetter / iMotor / SAE J1979 OBD-II Mode 01 (welcome/goodbye + demo fallback only)"

        val HEADLIGHT_BROADCAST_ACTIONS = listOf(
            "carletter_night_mode",
            "com.carletter.night_mode",
            "com.carletter.car.NIGHT_MODE",
            "com.carletter.ACTION_NIGHT_MODE",
            "com.imotor.night_mode",
            "com.android.car.NIGHT_MODE",
            "android.intent.action.HEADLIGHT_STATE_CHANGED",
            "com.microntek.lamp",
            "com.microntek.backlight",
            "com.syu.ms.light",
            "com.tw.light"
        )

        val BLINKER_BROADCAST_ACTIONS = listOf(
            "com.android.car.broadcast.TURNSIGNAL",
            "com.syu.canbus.turn",
            "com.imotor.turn_signal",
            "com.carletter.turn_signal"
        )
    }
}
