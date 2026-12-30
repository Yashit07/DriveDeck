package com.yashit.drivedeck.ui

import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.lifecycleScope
import com.yashit.drivedeck.BuildConfig
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.FakeElm327Source
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.data.DockActionType
import com.yashit.drivedeck.data.DockSlot
import com.yashit.drivedeck.data.PillMetric
import com.yashit.drivedeck.data.PrefsStore
import com.yashit.drivedeck.databinding.ActivityHomeBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private lateinit var app: DriveDeckApp
    private lateinit var seqController: WelcomeOverlayController
    private lateinit var theme: ResolvedTheme

    private val clockHandler = Handler(Looper.getMainLooper())
    private var welcomeTriggeredThisSession = false
    private var mapConfigured = false
    private var lastMapLat = Double.NaN
    private var lastMapLon = Double.NaN

    private val clockTick = object : Runnable {
        override fun run() {
            updateClockAndStatus()
            updatePillsValues()
            clockHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = DriveDeckApp.instance
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        UiHelpers.applyImmersiveMode(this)
        UiHelpers.applyWindowDim(this, app.prefs.screenDimLevel)

        seqController = WelcomeOverlayController(
            app = app,
            overlay = binding.sequenceOverlay,
            badgeView = binding.seqBadge,
            carView = binding.seqCarView,
            textGroup = binding.seqTextGroup,
            titleTv = binding.tvSeqTitle,
            subtitleTv = binding.tvSeqSubtitle,
            noticeTv = binding.tvSeqNotice
        )

        setupClicks()
        setupObservers()
        applyThemeAndContent()

        app.locationWeather.onLocationUpdatedForSunset = { lat, lon ->
            app.signals.updateLocation(lat, lon)
        }
        app.obd.onHealthSample = { coolant, bat ->
            app.locationWeather.noteObdHealth(coolant, bat)
        }
        app.signals.onKeyOffListener = {
            runOnUiThread {
                app.locationWeather.persistTripSnapshotIfMeaningful()
                if (app.prefs.goodbyeEnabled && !isFinishing) {
                    seqController.playGoodbye(theme.accent)
                }
            }
        }
        app.signals.onWakeListener = {
            runOnUiThread {
                if (app.audio.shouldGreetForStart(isColdBoot = false)) {
                    app.audio.markGreetingPlayed()
                    seqController.playWelcome(theme.accent, delayMs = app.prefs.greetingDelaySec * 1000L)
                }
            }
        }

        handleDebugLaunchExtras(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) handleDebugLaunchExtras(intent)
    }

    private fun handleDebugLaunchExtras(intent: Intent) {
        if (BuildConfig.DEBUG) {
            when (intent.getStringExtra("sim_mode")) {
                "welcome" -> {
                    welcomeTriggeredThisSession = true
                    seqController.playWelcome(theme.accent, playAudio = false, holdForScreenshot = true)
                    // Jump right to hero phase if requested for screenshot
                    if (intent.getBooleanExtra("jump_hero", false)) {
                        binding.seqBadge.alpha = 0f
                        binding.seqCarView.alpha = 1f
                        binding.seqCarView.translationY = 0f
                        binding.seqCarView.setHeadlightsOn(true, instant = true)
                        binding.seqTextGroup.alpha = 1f
                    }
                }
                "goodbye" -> {
                    welcomeTriggeredThisSession = true
                    seqController.playGoodbye(theme.accent, playAudio = false, holdForScreenshot = true)
                }
                "headlights_on" -> {
                    welcomeTriggeredThisSession = true
                    app.signals.setSimulatedHeadlight(true)
                }
                "headlights_off" -> {
                    welcomeTriggeredThisSession = true
                    app.signals.setSimulatedHeadlight(false)
                }
                "offline" -> {
                    welcomeTriggeredThisSession = true
                    app.prefs.onlineMapTilesEnabled = false
                    app.prefs.onlineWeatherEnabled = false
                    applyThemeAndContent()
                }
                "sim_obd" -> {
                    welcomeTriggeredThisSession = true
                    app.obd.connectSimulatedForTest(FakeElm327Source())
                }
                "update_available" -> {
                    welcomeTriggeredThisSession = true
                    app.updates.simulateUpdateForDebug()
                }
                "update_dialog" -> {
                    welcomeTriggeredThisSession = true
                    app.updates.simulateUpdateForDebug()
                    app.updates.state.value.availableRelease?.let { rel ->
                        window.decorView.post {
                            app.updates.showUpdateDialog(this, theme, rel)
                        }
                    }
                }
                "update_offline" -> {
                    welcomeTriggeredThisSession = true
                    app.updates.simulateOfflineForDebug()
                    window.decorView.post {
                        Toast.makeText(this, app.updates.state.value.lastError ?: "Offline", Toast.LENGTH_LONG).show()
                    }
                }
                "update_malformed" -> {
                    welcomeTriggeredThisSession = true
                    val st = app.updates.processRawResponseForTest("{not valid json!!!")
                    window.decorView.post {
                        Toast.makeText(this, st.lastError ?: "Malformed JSON", Toast.LENGTH_LONG).show()
                    }
                }
                "updated_banner" -> {
                    welcomeTriggeredThisSession = true
                    app.updates.simulateJustUpdatedForDebug(app.updates.currentInstalledVersion())
                }
                "clear_sim" -> {
                    welcomeTriggeredThisSession = true
                    app.signals.setSimulatedHeadlight(null)
                    app.prefs.onlineMapTilesEnabled = true
                    app.prefs.onlineWeatherEnabled = true
                    applyThemeAndContent()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        UiHelpers.applyImmersiveMode(this)
        UiHelpers.applyWindowDim(this, app.prefs.screenDimLevel)
        app.media.start()
        app.locationWeather.start()
        app.signals.refreshHeadlightState()
        applyThemeAndContent()
        clockHandler.post(clockTick)

        if (!welcomeTriggeredThisSession && !intent.hasExtra("sim_mode")) {
            welcomeTriggeredThisSession = true
            val isColdBoot = (SystemClock.elapsedRealtime() - app.processStartElapsedMs) < 12_000L
            if (app.audio.shouldGreetForStart(isColdBoot)) {
                app.audio.markGreetingPlayed()
                seqController.playWelcome(
                    accentColor = theme.accent,
                    playAudio = true,
                    delayMs = app.prefs.greetingDelaySec * 1000L
                )
            }
        }
        runCatching { binding.osmMapView.onResume() }
    }

    override fun onPause() {
        clockHandler.removeCallbacks(clockTick)
        app.media.stop()
        runCatching { binding.osmMapView.onPause() }
        super.onPause()
    }

    override fun onDestroy() {
        seqController.cancelAll()
        app.locationWeather.persistTripSnapshotIfMeaningful()
        super.onDestroy()
    }

    private fun setupClicks() {
        binding.btnSportPill.setOnClickListener {
            startActivity(Intent(this, SportActivity::class.java))
        }
        binding.btnUpdatePill.setOnClickListener {
            val rel = app.updates.state.value.availableRelease ?: return@setOnClickListener
            UiHelpers.guardParkedAction(this, theme, "App Update") {
                app.updates.showUpdateDialog(this, theme, rel)
            }
        }
        binding.btnUpdatedNote.setOnClickListener {
            app.updates.dismissUpdatedBanner()
            binding.btnUpdatedNote.visibility = View.GONE
        }
        binding.btnHeadlightToggle.setOnClickListener {
            // Cycle manual headlight state cleanly if in Manual, otherwise explain live link & offer toggle
            val prefs = app.prefs
            if (prefs.headlightMode.name == "MANUAL") {
                prefs.manualHeadlightsOn = !prefs.manualHeadlightsOn
                app.signals.refreshHeadlightState()
                Toast.makeText(
                    this,
                    if (prefs.manualHeadlightsOn) "Headlights ON (manual)" else "Headlights OFF (manual)",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                UiHelpers.showStyledConfirm(
                    this, theme,
                    "Headlights: ${if (app.signals.state.value.headlightsOn) "ON" else "OFF"}",
                    "Source: ${app.signals.state.value.headlightSource}\nSwitch to Manual headlight toggle?",
                    "Toggle Manually", "Open Settings"
                ) {
                    prefs.headlightMode = com.yashit.drivedeck.data.HeadlightMode.MANUAL
                    prefs.manualHeadlightsOn = !app.signals.state.value.headlightsOn
                    app.signals.refreshHeadlightState()
                }
            }
        }
        binding.btnEditLayout.setOnClickListener {
            UiHelpers.guardParkedAction(this, theme, "Home Edit Mode") { showEditLayoutDialog() }
        }
        binding.btnFinishSetupChip.setOnClickListener {
            UiHelpers.guardParkedAction(this, theme, "Setup Wizard") {
                startActivity(Intent(this, SetupWizardActivity::class.java))
            }
        }
        binding.carStudioView.setOnClickListener {
            UiHelpers.guardParkedAction(this, theme, "Car Studio") {
                startActivity(Intent(this, CarEditorActivity::class.java))
            }
        }
        binding.mapTapOverlay.setOnClickListener {
            val err = app.apps.openCarPlay()
            if (err != null) {
                showMissingAppDialog("CarPlay / CarLetter Not Found", err)
            }
        }
        binding.musicCardHeader.setOnClickListener {
            startActivity(Intent(this, MusicActivity::class.java))
        }
        binding.btnPrev.setOnClickListener { app.media.prev() }
        binding.btnPlayPause.setOnClickListener { app.media.playPause() }
        binding.btnNext.setOnClickListener { app.media.next() }
        binding.sbHomeVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    app.media.setMusicVolume(progress)
                    val max = (sb?.max ?: 15).coerceAtLeast(1)
                    binding.tvVolPct.text = "${(progress * 100) / max}%"
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    private fun setupObservers() {
        lifecycleScope.launch {
            app.signals.state.collectLatest { sig ->
                val newTheme = ThemeManager.resolve(app.prefs, sig.headlightsOn)
                theme = newTheme
                binding.carStudioView.animateTransitions =
                    app.prefs.animationLevel != com.yashit.drivedeck.data.AnimationLevel.OFF
                binding.carStudioView.setHeadlightsOn(sig.headlightsOn)
                binding.carStudioView.leftBlinkerOn = sig.blinkerLeftOn
                binding.carStudioView.rightBlinkerOn = sig.blinkerRightOn
                applyThemeColorsOnly(newTheme)
            }
        }
        lifecycleScope.launch {
            app.media.state.collectLatest { m ->
                binding.tvTrackTitle.text = m.title
                binding.tvTrackArtist.text = m.artist
                binding.tvMusicSource.text = m.sourceLabel.uppercase()
                if (m.albumArt != null) {
                    binding.ivAlbumArt.setPadding(0, 0, 0, 0)
                    binding.ivAlbumArt.setImageBitmap(m.albumArt)
                    binding.ivAlbumArt.imageTintList = null
                } else {
                    val p = UiHelpers.dp(this@HomeActivity, 12)
                    binding.ivAlbumArt.setPadding(p, p, p, p)
                    binding.ivAlbumArt.setImageResource(R.drawable.ic_music)
                    ThemeManager.styleIcon(binding.ivAlbumArt, theme.accent)
                }
                binding.btnPlayPause.setImageResource(if (m.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
                if (m.durationMs > 0) {
                    binding.pbMusicProgress.progress = ((m.positionMs * 1000L) / m.durationMs).toInt().coerceIn(0, 1000)
                    binding.tvMusicTime.text = UiHelpers.formatMsClock(m.positionMs)
                } else {
                    binding.pbMusicProgress.progress = 0
                    binding.tvMusicTime.text = "0:00"
                }
            }
        }
        lifecycleScope.launch {
            app.locationWeather.geo.collectLatest { geo ->
                binding.tvMapStreet.text = geo.streetLabel
                binding.tvMapHeading.text = bearingToCardinal(geo.bearingDeg)
                binding.offlineMapGrid.headingDeg = geo.bearingDeg
                binding.offlineMapGrid.hasGpsFix = geo.hasFix
                updateMapCardTileState(geo.hasFix, geo.lat, geo.lon)
                updatePillsValues()
            }
        }
        lifecycleScope.launch {
            app.locationWeather.weather.collectLatest { w ->
                binding.tvWeatherChip.text = if (w != null) {
                    val tag = if (w.isFromCache) "*" else ""
                    "${w.tempC.toInt()}°C$tag"
                } else {
                    if (app.prefs.onlineWeatherEnabled) "Offline" else "Off"
                }
                updatePillsValues()
            }
        }
        lifecycleScope.launch {
            app.obd.snapshot.collectLatest {
                updatePillsValues()
                updateUpdatePillVisibility()
            }
        }
        lifecycleScope.launch {
            app.updates.state.collectLatest { upd ->
                updateUpdatePillVisibility()
                val noteVer = upd.justUpdatedToVersion
                if (!noteVer.isNullOrBlank()) {
                    binding.btnUpdatedNote.text = "Updated to v$noteVer • Tap to dismiss"
                    binding.btnUpdatedNote.visibility = View.VISIBLE
                } else {
                    binding.btnUpdatedNote.visibility = View.GONE
                }
            }
        }
    }

    private fun updateUpdatePillVisibility() {
        val rel = app.updates.state.value.availableRelease
        val gpsSpeed = app.locationWeather.currentSpeedKmh() ?: 0f
        val obdSpeed = (app.obd.snapshot.value.speedKmh ?: 0).toFloat()
        val driving = app.prefs.drivingLockEnabled && maxOf(gpsSpeed, obdSpeed) >= 5f
        binding.btnUpdatePill.visibility = if (rel != null && !driving) View.VISIBLE else View.GONE
    }

    private fun applyThemeAndContent() {
        val prefs = app.prefs
        val sig = app.signals.state.value
        theme = ThemeManager.resolve(prefs, sig.headlightsOn)

        // Car text (zero trial badge anywhere)
        binding.tvCarSmallLine.text = prefs.homeSmallLineOverride.ifBlank { prefs.carSmallLine }.uppercase()
        binding.tvCarTitle.text = prefs.homeTitleOverride.ifBlank { prefs.carName }.uppercase()
        binding.btnFinishSetupChip.visibility = if (prefs.setupCompleted) View.GONE else View.VISIBLE

        // Car Studio View
        binding.carStudioView.bodyStyle = prefs.carBodyStyle
        binding.carStudioView.paintColor = prefs.carPaintColor
        binding.carStudioView.rimStyle = prefs.rimStyle
        binding.carStudioView.plateText = prefs.plateText
        binding.carStudioView.useCustomPhoto = prefs.useCustomCarPhoto
        binding.carStudioView.editConfig = prefs.photoEditConfig
        binding.carStudioView.setCustomPhotoPath(prefs.customCarPhotoPath)
        binding.carStudioView.setHeadlightsOn(sig.headlightsOn, instant = true)

        // Volume slider sync
        val (curVol, maxVol) = app.media.getMusicVolume()
        binding.sbHomeVolume.max = maxVol.coerceAtLeast(1)
        binding.sbHomeVolume.progress = curVol
        binding.tvVolPct.text = "${(curVol * 100) / maxVol.coerceAtLeast(1)}%"

        applyThemeColorsOnly(theme)
        rebuildDock()
        rebuildBottomPills()
        updateClockAndStatus()
        updatePillsValues()

        val geo = app.locationWeather.geo.value
        updateMapCardTileState(geo.hasFix, geo.lat, geo.lon)
    }

    private fun applyThemeColorsOnly(t: ResolvedTheme) {
        val rCard = UiHelpers.dp(this, 20).toFloat()
        val rPill = UiHelpers.dp(this, 18).toFloat()

        binding.homeRoot.setBackgroundColor(t.bg)
        binding.leftDockRail.background = ThemeManager.roundedCard(t.surface, t.border, 1, rCard)
        binding.mapCard.background = ThemeManager.roundedCard(t.surface, t.borderAccent, 2, rCard)
        binding.mapCard.clipToOutline = true
        binding.musicCard.background = ThemeManager.roundedCard(t.surface, t.border, 1, rCard)
        binding.albumArtFrame.background = ThemeManager.roundedCard(t.accentSoft, t.borderAccent, 1, UiHelpers.dp(this, 14).toFloat())

        binding.tvClock.setTextColor(t.textPrimary)
        binding.tvAmPm.setTextColor(t.textSecondary)
        binding.tvCarSmallLine.setTextColor(t.accentGlow)
        binding.tvCarTitle.setTextColor(t.textPrimary)
        binding.tvTrackTitle.setTextColor(t.textPrimary)
        binding.tvTrackArtist.setTextColor(t.textSecondary)
        binding.tvMusicSource.setTextColor(t.accent)
        binding.tvMusicTime.setTextColor(t.textSecondary)
        binding.tvVolPct.setTextColor(t.textSecondary)
        binding.tvMapStreet.setTextColor(t.textPrimary)
        binding.tvMapHeading.setTextColor(t.textPrimary)
        binding.tvTapCarPlayOverlay.setTextColor(t.textPrimary)

        val chipBg = ColorUtils.setAlphaComponent(t.surface, 215)
        binding.mapLabelPill.background = ThemeManager.roundedCard(chipBg, t.border, 1, rPill)
        binding.tvMapHeading.background = ThemeManager.roundedCard(chipBg, t.border, 1, UiHelpers.dp(this, 12).toFloat())
        binding.tvTapCarPlayOverlay.background = ThemeManager.roundedCard(chipBg, t.borderAccent, 2, rPill)
        binding.tvWeatherChip.background = ThemeManager.roundedCard(t.surfaceElevated, t.border, 1, UiHelpers.dp(this, 13).toFloat())
        binding.tvWeatherChip.setTextColor(t.textPrimary)

        // SPORT top pill
        binding.btnSportPill.background = ThemeManager.rippleButton(
            t.accentSoft, t.accentGlow, t.accent, 2, rPill
        )
        binding.btnSportPill.setTextColor(t.accentGlow)

        // Update available pill & one-time updated note
        binding.btnUpdatePill.background = ThemeManager.rippleButton(
            t.accent, t.accentGlow, Color.TRANSPARENT, 0, rPill
        )
        binding.btnUpdatePill.setTextColor(t.onAccent)
        binding.btnUpdatedNote.background = ThemeManager.rippleButton(
            t.surfaceElevated, t.ok, t.ok, 1, rPill
        )
        binding.btnUpdatedNote.setTextColor(t.ok)

        // Finish setup chip
        binding.btnFinishSetupChip.background = ThemeManager.rippleButton(
            t.accentSoft, t.accentGlow, t.borderAccent, 1, rPill
        )
        binding.btnFinishSetupChip.setTextColor(t.textPrimary)

        val hlOn = app.signals.state.value.headlightsOn
        binding.btnHeadlightToggle.background = ThemeManager.rippleButton(
            if (hlOn) t.accentSoft else t.surfaceElevated, t.accentGlow, if (hlOn) t.accent else t.border, 1, rPill
        )
        ThemeManager.styleIcon(binding.btnHeadlightToggle, if (hlOn) t.accentGlow else t.textSecondary)

        binding.btnEditLayout.background = ThemeManager.rippleButton(
            t.surfaceElevated, t.accent, t.border, 1, rPill
        )
        ThemeManager.styleIcon(binding.btnEditLayout, t.textSecondary)

        ThemeManager.styleIcon(binding.ivMapPin, t.accent)
        ThemeManager.styleIcon(binding.ivVolIcon, t.textSecondary)
        ThemeManager.styleIcon(binding.btnPrev, t.textPrimary)
        ThemeManager.styleIcon(binding.btnNext, t.textPrimary)
        ThemeManager.styleIcon(binding.btnPlayPause, t.onAccent)
        binding.btnPlayPause.background = ThemeManager.rippleButton(t.accent, t.accentGlow, Color.TRANSPARENT, 0, UiHelpers.dp(this, 18).toFloat())
        binding.btnPrev.background = ThemeManager.rippleButton(t.surfaceElevated, t.accent, t.border, 1, UiHelpers.dp(this, 14).toFloat())
        binding.btnNext.background = ThemeManager.rippleButton(t.surfaceElevated, t.accent, t.border, 1, UiHelpers.dp(this, 14).toFloat())

        ThemeManager.styleSeekBar(binding.sbHomeVolume, t)
        binding.pbMusicProgress.progressTintList = android.content.res.ColorStateList.valueOf(t.accent)
        binding.pbMusicProgress.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(t.border)

        binding.carStudioView.accentColor = t.accent
        binding.carStudioView.isNightSurface = t.isNight
        binding.offlineMapGrid.accentColor = t.accent
        binding.offlineMapGrid.isNightSurface = t.isNight

        // Apply active theme colour filter to live OSM map tiles
        runCatching {
            binding.osmMapView.overlayManager.tilesOverlay.setColorFilter(ThemeManager.createMapTileFilter(t))
            binding.osmMapView.invalidate()
        }
    }

    private fun updateMapCardTileState(hasFix: Boolean, lat: Double, lon: Double) {
        val online = isNetworkAvailable() && app.prefs.onlineMapTilesEnabled
        if (!online) {
            binding.osmMapView.visibility = View.GONE
            binding.offlineMapGrid.visibility = View.VISIBLE
            if (binding.tvMapStreet.text.toString().startsWith("Waiting")) {
                binding.tvMapStreet.text = if (!app.prefs.onlineMapTilesEnabled) "Offline map" else "No internet"
            }
            return
        }
        try {
            if (!mapConfigured) {
                mapConfigured = true
                binding.osmMapView.setTileSource(TileSourceFactory.MAPNIK)
                binding.osmMapView.setMultiTouchControls(false)
                binding.osmMapView.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                binding.osmMapView.controller.setZoom(15.0)
                binding.osmMapView.overlayManager.tilesOverlay.setColorFilter(ThemeManager.createMapTileFilter(theme))
                binding.osmMapView.setBackgroundColor(Color.TRANSPARENT)
                binding.osmMapView.overlayManager.tilesOverlay.loadingBackgroundColor = Color.TRANSPARENT
                binding.osmMapView.overlayManager.tilesOverlay.loadingLineColor = Color.TRANSPARENT
            }
            binding.offlineMapGrid.visibility = View.VISIBLE
            binding.osmMapView.visibility = View.VISIBLE
            val targetLat = if (hasFix) lat else 28.6139
            val targetLon = if (hasFix) lon else 77.2090
            if (lastMapLat != targetLat || lastMapLon != targetLon) {
                lastMapLat = targetLat
                lastMapLon = targetLon
                binding.osmMapView.controller.setCenter(GeoPoint(targetLat, targetLon))
            }
        } catch (_: Throwable) {
            binding.osmMapView.visibility = View.GONE
            binding.offlineMapGrid.visibility = View.VISIBLE
        }
    }

    private fun rebuildDock() {
        binding.dockContainer.removeAllViews()
        val slots = app.prefs.dockSlots
        slots.forEachIndexed { idx, slot ->
            val btn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumHeight = UiHelpers.dp(this@HomeActivity, 50)
                setPadding(0, UiHelpers.dp(this@HomeActivity, 6), 0, UiHelpers.dp(this@HomeActivity, 6))
                background = ThemeManager.rippleButton(
                    if (idx == 0) theme.accentSoft else Color.TRANSPARENT,
                    theme.accentGlow,
                    if (idx == 0) theme.borderAccent else Color.TRANSPARENT,
                    if (idx == 0) 1 else 0,
                    UiHelpers.dp(this@HomeActivity, 14).toFloat()
                )
            }
            val iv = ImageView(this).apply {
                val res = UiHelpers.iconResForKey(slot.iconKey)
                setImageResource(res)
                ThemeManager.styleIcon(this, if (idx == 0) theme.accentGlow else theme.textSecondary)
            }
            btn.addView(iv, LinearLayout.LayoutParams(UiHelpers.dp(this, 21), UiHelpers.dp(this, 21)))
            val tv = TextView(this).apply {
                text = slot.label
                textSize = 9.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(if (idx == 0) theme.accentGlow else theme.textSecondary)
                gravity = Gravity.CENTER
                setPadding(0, UiHelpers.dp(this@HomeActivity, 2), 0, 0)
            }
            btn.addView(tv)
            btn.setOnClickListener { handleDockClick(slot) }
            btn.setOnLongClickListener {
                UiHelpers.guardParkedAction(this, theme, "Dock Shortcut Edit") {
                    showEditDockSlotDialog(idx, slot)
                }
                true
            }
            binding.dockContainer.addView(
                btn,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = UiHelpers.dp(this@HomeActivity, 6)
                }
            )
        }
    }

    private fun handleDockClick(slot: DockSlot) {
        when (slot.actionType) {
            DockActionType.BUILTIN_NAV -> {
                val err = app.apps.openNavigation()
                if (err != null) showMissingAppDialog("Navigation App Missing", err)
            }
            DockActionType.BUILTIN_MUSIC -> startActivity(Intent(this, MusicActivity::class.java))
            DockActionType.BUILTIN_PHONE -> {
                val err = app.apps.openBluetoothPhone()
                if (err != null) showMissingAppDialog("Phone / Bluetooth App Missing", err)
            }
            DockActionType.BUILTIN_APPS -> startActivity(Intent(this, DrawerActivity::class.java))
            DockActionType.BUILTIN_SPORT -> startActivity(Intent(this, SportActivity::class.java))
            DockActionType.BUILTIN_ENGINE -> startActivity(Intent(this, EngineActivity::class.java))
            DockActionType.BUILTIN_DIAG -> startActivity(Intent(this, DiagnosticsActivity::class.java))
            DockActionType.BUILTIN_SETTINGS -> {
                UiHelpers.guardParkedAction(this, theme, "Settings") {
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
            }
            DockActionType.BUILTIN_BRIGHTNESS -> showBrightnessPopup()
            DockActionType.BUILTIN_HOME_CHOOSER -> {
                val err = app.apps.launchStockLauncher()
                if (err != null) UiHelpers.showStyledInfo(this, theme, "Return to Stock Launcher", err)
            }
            DockActionType.APP_PACKAGE -> {
                val err = app.apps.launchApp(slot.targetPackage.orEmpty(), slot.targetActivity)
                if (err != null) showMissingAppDialog("Shortcut Missing — Fix It", "$err\nLong-press this dock button to choose another app.")
            }
        }
    }

    private fun rebuildBottomPills() {
        binding.pillsContainer.removeAllViews()
        val pills = app.prefs.bottomPills
        pills.forEachIndexed { idx, metric ->
            val card = LinearLayout(this).apply {
                tag = metric
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumHeight = UiHelpers.dp(this@HomeActivity, 60)
                setPadding(UiHelpers.dp(this@HomeActivity, 10), UiHelpers.dp(this@HomeActivity, 6), UiHelpers.dp(this@HomeActivity, 10), UiHelpers.dp(this@HomeActivity, 6))
                background = ThemeManager.rippleButton(
                    theme.surface, theme.accentGlow, theme.border, 1, UiHelpers.dp(this@HomeActivity, 18).toFloat()
                )
            }
            val valTv = TextView(this).apply {
                id = View.generateViewId()
                tag = "val"
                text = "--"
                textSize = 18f
                paint.isFakeBoldText = true
                fontFeatureSettings = "tnum"
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.textPrimary)
            }
            val lblTv = TextView(this).apply {
                tag = "lbl"
                text = metric.shortLabel
                textSize = 10f
                letterSpacing = 0.08f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.textSecondary)
                setPadding(0, UiHelpers.dp(this@HomeActivity, 2), 0, 0)
            }
            card.addView(valTv)
            card.addView(lblTv)
            card.setOnLongClickListener {
                UiHelpers.guardParkedAction(this, theme, "Change Pill Tile") {
                    showPillPickerDialog(idx)
                }
                true
            }
            card.setOnClickListener {
                when (metric) {
                    PillMetric.RPM, PillMetric.COOLANT, PillMetric.BATTERY, PillMetric.FUEL,
                    PillMetric.OBD_SPEED, PillMetric.ENGINE_LOAD -> startActivity(Intent(this, EngineActivity::class.java))
                    PillMetric.GPS_SPEED -> startActivity(Intent(this, SportActivity::class.java))
                    else -> Toast.makeText(this, "Hold any pill to change what it shows", Toast.LENGTH_SHORT).show()
                }
            }
            binding.pillsContainer.addView(
                card,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (idx > 0) marginStart = UiHelpers.dp(this@HomeActivity, 10)
                }
            )
        }
    }

    private fun updatePillsValues() {
        val obd = app.obd.snapshot.value
        val geo = app.locationWeather.geo.value
        val w = app.locationWeather.weather.value
        val dateFmt = SimpleDateFormat("EEE d MMM", Locale.getDefault())

        for (i in 0 until binding.pillsContainer.childCount) {
            val card = binding.pillsContainer.getChildAt(i) as? LinearLayout ?: continue
            val metric = card.tag as? PillMetric ?: continue
            val valTv = card.findViewWithTag<TextView>("val") ?: continue
            val lblTv = card.findViewWithTag<TextView>("lbl") ?: continue

            val (value, reasonOrLabel) = when (metric) {
                PillMetric.DRIVE_TIME -> UiHelpers.formatDurationCompact(app.prefs.todayDriveSeconds) to "DRIVE TIME"
                PillMetric.DATE -> dateFmt.format(Date()) to "TODAY"
                PillMetric.OUTSIDE_TEMP -> if (w != null) "${w.tempC.toInt()}°C" to w.condition.uppercase() else "--" to if (app.prefs.onlineWeatherEnabled) "NO WEATHER" else "WEATHER OFF"
                PillMetric.WEATHER -> if (w != null) "${w.tempC.toInt()}° ${w.condition}" to "WEATHER" else "--" to "OFFLINE"
                PillMetric.GPS_SPEED -> {
                    val spd = app.locationWeather.currentSpeedKmh()
                    if (spd != null) "${spd.toInt()} km/h" to "GPS SPEED" else "--" to if (geo.hasPermission) "NO GPS" else "GPS OFF"
                }
                PillMetric.RPM -> if (obd.rpm != null) "${obd.rpm}" to "RPM" else "--" to "NO OBD"
                PillMetric.COOLANT -> if (obd.coolantC != null) "${obd.coolantC}°C" to "COOLANT" else "--" to "NO OBD"
                PillMetric.BATTERY -> if (obd.batteryV != null) String.format("%.1fV", obd.batteryV) to "BATTERY" else "--" to "NO OBD"
                PillMetric.FUEL -> if (obd.fuelPct != null) "${obd.fuelPct}%" to "FUEL" else "--" to if (obd.isSimulated || obd.rpm != null) "UNREAD" else "NO OBD"
                PillMetric.OBD_SPEED -> if (obd.speedKmh != null) "${obd.speedKmh} km/h" to "OBD SPEED" else "--" to "NO OBD"
                PillMetric.ENGINE_LOAD -> if (obd.engineLoadPct != null) "${obd.engineLoadPct}%" to "LOAD" else "--" to "NO OBD"
            }
            valTv.text = value
            valTv.setTextColor(if (value == "--") theme.textSecondary else theme.textPrimary)
            lblTv.text = reasonOrLabel
        }
    }

    private fun updateClockAndStatus() {
        val now = Date()
        val timePattern = if (app.prefs.use24HourClock) "HH:mm" else "hh:mm"
        binding.tvClock.text = SimpleDateFormat(timePattern, Locale.getDefault()).format(now)
        binding.tvAmPm.visibility = if (app.prefs.use24HourClock) View.GONE else View.VISIBLE
        if (!app.prefs.use24HourClock) {
            binding.tvAmPm.text = SimpleDateFormat("a", Locale.getDefault()).format(now).uppercase()
        }

        val wifiOk = isNetworkAvailable()
        val btOk = runCatching { BluetoothAdapter.getDefaultAdapter()?.isEnabled == true }.getOrDefault(false)
        val gpsOk = app.locationWeather.geo.value.hasFix
        ThemeManager.styleIcon(binding.ivStatusWifi, if (wifiOk) theme.textPrimary else ColorUtils.setAlphaComponent(theme.textSecondary, 90))
        ThemeManager.styleIcon(binding.ivStatusBt, if (btOk) theme.accentGlow else ColorUtils.setAlphaComponent(theme.textSecondary, 90))
        ThemeManager.styleIcon(binding.ivStatusGps, if (gpsOk) theme.ok else ColorUtils.setAlphaComponent(theme.textSecondary, 90))
    }

    private fun showPillPickerDialog(index: Int) {
        val metrics = PillMetric.values()
        val labels = metrics.map { it.label }.toTypedArray()
        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
            .setTitle("Choose Pill ${index + 1}")
            .setItems(labels) { _, which ->
                val list = app.prefs.bottomPills.toMutableList()
                if (index in list.indices) list[index] = metrics[which]
                app.prefs.bottomPills = list
                rebuildBottomPills()
                updatePillsValues()
            }
            .show()
    }

    private fun showEditDockSlotDialog(index: Int, current: DockSlot) {
        val options = arrayOf(
            "Navigation", "Music", "Phone / Bluetooth", "App Drawer",
            "Sport", "Engine (OBD)", "Diagnostics", "Settings",
            "Brightness", "Return to Stock Launcher", "Pick Installed App…"
        )
        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
            .setTitle("Configure Dock Slot (${current.label})")
            .setItems(options) { _, which ->
                val slots = app.prefs.dockSlots.toMutableList()
                val updated = when (which) {
                    0 -> DockSlot(current.id, "Nav", "ic_nav", DockActionType.BUILTIN_NAV)
                    1 -> DockSlot(current.id, "Music", "ic_music", DockActionType.BUILTIN_MUSIC)
                    2 -> DockSlot(current.id, "Phone", "ic_phone", DockActionType.BUILTIN_PHONE)
                    3 -> DockSlot(current.id, "Apps", "ic_apps", DockActionType.BUILTIN_APPS)
                    4 -> DockSlot(current.id, "Sport", "ic_sport", DockActionType.BUILTIN_SPORT)
                    5 -> DockSlot(current.id, "OBD", "ic_engine", DockActionType.BUILTIN_ENGINE)
                    6 -> DockSlot(current.id, "Diag", "ic_diag", DockActionType.BUILTIN_DIAG)
                    7 -> DockSlot(current.id, "Set", "ic_settings", DockActionType.BUILTIN_SETTINGS)
                    8 -> DockSlot(current.id, "Dim", "ic_brightness", DockActionType.BUILTIN_BRIGHTNESS)
                    9 -> DockSlot(current.id, "Stock", "ic_home", DockActionType.BUILTIN_HOME_CHOOSER)
                    else -> {
                        showInstalledAppDockPicker(index, current)
                        return@setItems
                    }
                }
                slots[index] = updated
                app.prefs.dockSlots = slots
                rebuildDock()
            }
            .show()
    }

    private fun showInstalledAppDockPicker(index: Int, current: DockSlot) {
        val allApps = app.apps.loadLaunchableApps(includeHidden = true)
        if (allApps.isEmpty()) {
            UiHelpers.showStyledInfo(this, theme, "No Apps Found", "No other launchable apps were detected.")
            return
        }
        val names = allApps.map { it.label }.toTypedArray()
        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
            .setTitle("Pick App for Dock")
            .setItems(names) { _, which ->
                val chosen = allApps[which]
                val slots = app.prefs.dockSlots.toMutableList()
                slots[index] = DockSlot(
                    current.id, chosen.label.take(6), "ic_apps",
                    DockActionType.APP_PACKAGE, chosen.packageName, chosen.activityName
                )
                app.prefs.dockSlots = slots
                rebuildDock()
            }
            .show()
    }

    private fun showEditLayoutDialog() {
        val options = arrayOf(
            "Add bottom pill (up to 4)",
            "Remove last bottom pill (min 1)",
            "Open Settings & Layout",
            "Reset Layout to Default",
            "Open Car Studio & Photo Tools",
            "Return to Stock Launcher"
        )
        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
            .setTitle("Edit Home Layout")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val list = app.prefs.bottomPills.toMutableList()
                        if (list.size < 4) {
                            list.add(PillMetric.GPS_SPEED)
                            app.prefs.bottomPills = list
                            rebuildBottomPills()
                            updatePillsValues()
                        } else {
                            Toast.makeText(this, "Maximum 4 pills to avoid crowding", Toast.LENGTH_SHORT).show()
                        }
                    }
                    1 -> {
                        val list = app.prefs.bottomPills.toMutableList()
                        if (list.size > 1) {
                            list.removeAt(list.lastIndex)
                            app.prefs.bottomPills = list
                            rebuildBottomPills()
                            updatePillsValues()
                        }
                    }
                    2 -> startActivity(Intent(this, SettingsActivity::class.java))
                    3 -> {
                        app.prefs.resetLayoutOnly()
                        rebuildDock()
                        rebuildBottomPills()
                        updatePillsValues()
                        Toast.makeText(this, "Layout reset (photo & audio untouched)", Toast.LENGTH_SHORT).show()
                    }
                    4 -> startActivity(Intent(this, CarEditorActivity::class.java))
                    5 -> {
                        val err = app.apps.launchStockLauncher()
                        if (err != null) UiHelpers.showStyledInfo(this, theme, "Return to Stock Launcher", err)
                    }
                }
            }
            .show()
    }

    private fun showBrightnessPopup() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiHelpers.dp(this@HomeActivity, 20)
            setPadding(p, p, p, p)
            background = ThemeManager.roundedCard(theme.surface, theme.borderAccent, 2, UiHelpers.dp(this@HomeActivity, 20).toFloat())
        }
        val title = TextView(this).apply {
            text = "Screen Brightness (Window Dim)"
            textSize = 16f
            setTextColor(theme.textPrimary)
            paint.isFakeBoldText = true
        }
        val bar = SeekBar(this).apply {
            max = 100
            progress = (app.prefs.screenDimLevel * 100).toInt().coerceIn(25, 100)
            ThemeManager.styleSeekBar(this, theme)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val lvl = (p.coerceAtLeast(25)) / 100f
                    app.prefs.screenDimLevel = lvl
                    UiHelpers.applyWindowDim(this@HomeActivity, lvl)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        container.addView(title)
        container.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiHelpers.dp(this@HomeActivity, 14)
        })
        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog).setView(container).show()
    }

    private fun showMissingAppDialog(title: String, message: String) {
        UiHelpers.showStyledConfirm(
            this, theme, title, message,
            "Open Settings", "Dismiss"
        ) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            false
        }
    }

    private fun bearingToCardinal(deg: Float): String {
        val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = (((deg % 360f) + 360f) % 360f / 45f + 0.5f).toInt() % 8
        return dirs[idx]
    }
}
