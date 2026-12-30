package com.yashit.drivedeck.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.lifecycleScope
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.FakeElm327Source
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.data.AnimationLevel
import com.yashit.drivedeck.data.DockActionType
import com.yashit.drivedeck.data.DockSlot
import com.yashit.drivedeck.data.PillMetric
import com.yashit.drivedeck.data.PrefsStore
import com.yashit.drivedeck.databinding.ActivityHomeBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * DriveDeck v1.2.0 Home Cockpit — pixel-proportioned to the deep-navy reference layout:
 *  - Wide left dock rail (110dp) with clock + Wi-Fi/BT and 5 large buttons
 *  - Large centre car photo/illustration with exact photo-bounds headlight blooms + 3 bottom pills
 *  - Right column: stacked CarPlay + Android Auto buttons, dark-navy map card + footer, frosted music card
 *  - Long-press EVERY button, card, and pill to pick an installed launchable app (icon + name)
 */
class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private lateinit var app: DriveDeckApp
    private lateinit var theme: ResolvedTheme
    private lateinit var seqController: WelcomeOverlayController

    private val clockHandler = Handler(Looper.getMainLooper())
    private var welcomeTriggeredThisSession = false
    private var mapConfigured = false
    private var lastMapLat = Double.NaN
    private var lastMapLon = Double.NaN

    private val clockTick = object : Runnable {
        override fun run() {
            updateClockAndStatus()
            updatePillsValues()
            updateUpdatePillVisibility()
            clockHandler.postDelayed(this, 10_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = DriveDeckApp.instance
        runCatching {
            val osmBase = File(filesDir, "osmdroid").apply { mkdirs() }
            Configuration.getInstance().osmdroidBasePath = osmBase
            Configuration.getInstance().osmdroidTileCache = File(osmBase, "tiles").apply { mkdirs() }
            Configuration.getInstance().userAgentValue = "DriveDeck/1.2 (Personal-HeadUnit)"
        }

        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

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

        theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        UiHelpers.applyImmersiveMode(this)
        UiHelpers.applyWindowDim(this, app.prefs.screenDimLevel)

        setupClicks()
        setupObservers()
        applyThemeAndContent()
        handleIntentExtras(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) handleIntentExtras(intent)
    }

    private fun handleIntentExtras(intent: Intent) {
        if (intent.hasExtra("sim_mode")) {
            when (intent.getStringExtra("sim_mode")) {
                "welcome" -> {
                    welcomeTriggeredThisSession = true
                    seqController.playWelcome(theme.accent, playAudio = false, holdForScreenshot = true)
                    window.decorView.postDelayed({
                        binding.seqBadge.alpha = 0f
                        binding.seqCarView.alpha = 1f
                        binding.seqCarView.translationY = 0f
                        binding.seqCarView.setHeadlightsOn(true, instant = true)
                        binding.seqTextGroup.alpha = 1f
                    }, 350L)
                }
                "goodbye" -> {
                    welcomeTriggeredThisSession = true
                    seqController.playGoodbye(theme.accent, playAudio = false, holdForScreenshot = true)
                }
                "headlights_on" -> {
                    welcomeTriggeredThisSession = true
                    app.signals.setSimulatedHeadlight(true)
                    binding.carStudioView.setHeadlightsOn(true, instant = true)
                }
                "headlights_off" -> {
                    welcomeTriggeredThisSession = true
                    app.signals.setSimulatedHeadlight(false)
                    binding.carStudioView.setHeadlightsOn(false, instant = true)
                }
                "picker" -> {
                    welcomeTriggeredThisSession = true
                    window.decorView.postDelayed({
                        showTargetAppPicker("Navigation button", app.prefs.navPackage) { pkg ->
                            app.prefs.navPackage = pkg
                            refreshAssignedLabels()
                        }
                    }, 350L)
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
        // Non-blocking update pill & post-update note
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
        binding.btnFinishSetupChip.setOnClickListener {
            UiHelpers.guardParkedAction(this, theme, "Setup Wizard") {
                startActivity(Intent(this, SetupWizardActivity::class.java))
            }
        }

        // Car studio tap opens Car Studio / Photo / Glow-point editor (parked)
        binding.carStudioView.setOnClickListener {
            UiHelpers.guardParkedAction(this, theme, "Car Studio") {
                startActivity(Intent(this, CarEditorActivity::class.java))
            }
        }

        // Stacked CarPlay & Android Auto buttons (tap launches, long-press assigns app!)
        binding.btnCarPlay.setOnClickListener {
            val err = app.apps.openCarPlay()
            if (err != null) showMissingAppDialog("CarPlay App Not Found", err)
        }
        binding.btnCarPlay.setOnLongClickListener {
            UiHelpers.guardParkedAction(this, theme, "Assign CarPlay Button") {
                showTargetAppPicker("CarPlay button", PrefsStore.DEFAULT_CARLETTER_PKG) { pkg ->
                    app.prefs.carPlayPackage = pkg
                    refreshAssignedLabels()
                }
            }
            true
        }

        binding.btnAndroidAuto.setOnClickListener {
            val err = app.apps.openAndroidAuto()
            if (err != null) showMissingAppDialog("Android Auto App Not Found", err)
        }
        binding.btnAndroidAuto.setOnLongClickListener {
            UiHelpers.guardParkedAction(this, theme, "Assign Android Auto Button") {
                showTargetAppPicker("Android Auto button", PrefsStore.DEFAULT_CARLETTER_PKG) { pkg ->
                    app.prefs.androidAutoPackage = pkg
                    refreshAssignedLabels()
                }
            }
            true
        }

        // Map card (tap opens assigned map app, long-press assigns app!)
        binding.mapCard.setOnClickListener {
            val err = app.apps.openMapCard()
            if (err != null) showMissingAppDialog("Map App Not Found", err)
        }
        binding.mapCard.setOnLongClickListener {
            UiHelpers.guardParkedAction(this, theme, "Assign Map Card") {
                showTargetAppPicker("Map card", PrefsStore.DEFAULT_CARLETTER_PKG) { pkg ->
                    app.prefs.mapCardPackage = pkg
                    refreshAssignedLabels()
                }
            }
            true
        }

        // Music card (tap opens DriveDeck music screen or assigned app; long-press assigns app!)
        binding.musicCard.setOnClickListener { openMusicCardTarget() }
        binding.musicCardHeader.setOnClickListener { openMusicCardTarget() }
        val musicLongClick = View.OnLongClickListener {
            UiHelpers.guardParkedAction(this, theme, "Assign Music Card") {
                UiHelpers.showAppPickerDialog(
                    activity = this,
                    theme = theme,
                    title = "Assign Music Card",
                    subtitle = "Tap opens your choice; long-press again anytime to change.",
                    extraOptions = listOf("DriveDeck Music Screen (Default)" to R.drawable.ic_music),
                    onExtraPicked = {
                        app.prefs.musicCardPackage = ""
                        refreshAssignedLabels()
                        Toast.makeText(this, "Music card set to DriveDeck Music", Toast.LENGTH_SHORT).show()
                    },
                    onAppPicked = { entry ->
                        app.prefs.musicCardPackage = entry.packageName
                        refreshAssignedLabels()
                        Toast.makeText(this, "Music card → ${entry.label}", Toast.LENGTH_SHORT).show()
                    }
                )
            }
            true
        }
        binding.musicCard.setOnLongClickListener(musicLongClick)
        binding.musicCardHeader.setOnLongClickListener(musicLongClick)

        // Music transport & clean white volume SeekBar
        binding.btnPrev.setOnClickListener { app.media.prev() }
        binding.btnPlayPause.setOnClickListener { app.media.playPause() }
        binding.btnNext.setOnClickListener { app.media.next() }
        binding.sbHomeVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) app.media.setMusicVolume(progress)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    private fun openMusicCardTarget() {
        val assigned = app.prefs.musicCardPackage
        if (assigned.isNotBlank()) {
            val err = app.apps.launchApp(assigned)
            if (err != null) showMissingAppDialog("Assigned Music App Not Found", err)
        } else {
            startActivity(Intent(this, MusicActivity::class.java))
        }
    }

    private fun setupObservers() {
        lifecycleScope.launch {
            app.signals.state.collectLatest { sig ->
                val newTheme = ThemeManager.resolve(app.prefs, sig.headlightsOn)
                theme = newTheme
                binding.carStudioView.animateTransitions = app.prefs.animationLevel != AnimationLevel.OFF
                binding.carStudioView.setHeadlightsOn(sig.headlightsOn)
                binding.carStudioView.leftBlinkerOn = sig.blinkerLeftOn
                binding.carStudioView.rightBlinkerOn = sig.blinkerRightOn
                applyThemeColorsOnly(newTheme)
            }
        }
        lifecycleScope.launch {
            app.media.state.collectLatest { m ->
                val nothing = m.title.equals("No music playing", ignoreCase = true) || m.title.isBlank()
                binding.tvTrackTitle.text = if (nothing) "Nothing playing" else m.title
                binding.tvTrackArtist.text = if (nothing) "Tap for the music screen" else m.artist
                if (m.albumArt != null) {
                    binding.ivAlbumArt.setPadding(0, 0, 0, 0)
                    binding.ivAlbumArt.setImageBitmap(m.albumArt)
                    binding.ivAlbumArt.imageTintList = null
                } else {
                    val p = UiHelpers.dp(this@HomeActivity, 12)
                    binding.ivAlbumArt.setPadding(p, p, p, p)
                    binding.ivAlbumArt.setImageResource(R.drawable.ic_music)
                    ThemeManager.styleIcon(binding.ivAlbumArt, Color.WHITE)
                }
                binding.btnPlayPause.setImageResource(if (m.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
                if (m.durationMs > 0) {
                    binding.pbMusicProgress.progress = ((m.positionMs * 1000L) / m.durationMs).toInt().coerceIn(0, 1000)
                } else {
                    binding.pbMusicProgress.progress = 0
                }
            }
        }
        lifecycleScope.launch {
            app.locationWeather.geo.collectLatest { geo ->
                binding.offlineMapGrid.headingDeg = geo.bearingDeg
                binding.offlineMapGrid.hasGpsFix = geo.hasFix
                updateMapCardTileState(geo.hasFix, geo.lat, geo.lon)
                updatePillsValues()
            }
        }
        lifecycleScope.launch {
            app.locationWeather.weather.collectLatest {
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

        // Title header (clean white, zero glow)
        val rawSmall = prefs.homeSmallLineOverride.ifBlank { prefs.carSmallLine }.uppercase()
        binding.tvCarSmallLine.text = if (rawSmall == "W6") "W 6" else rawSmall
        binding.tvCarTitle.text = prefs.homeTitleOverride.ifBlank { prefs.carName }.uppercase()
        binding.btnFinishSetupChip.visibility = if (prefs.setupCompleted) View.GONE else View.VISIBLE

        // Hero car studio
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

        applyThemeColorsOnly(theme)
        refreshAssignedLabels()
        rebuildDock()
        rebuildBottomPills()
        updateClockAndStatus()
        updatePillsValues()

        val geo = app.locationWeather.geo.value
        updateMapCardTileState(geo.hasFix, geo.lat, geo.lon)
    }

    private fun refreshAssignedLabels() {
        val cpName = app.apps.getFriendlyAppName(app.prefs.carPlayPackage, "CarLetter")
        val aaName = app.apps.getFriendlyAppName(app.prefs.androidAutoPackage, "CarLetter")
        val mapName = app.apps.getFriendlyAppName(app.prefs.mapCardPackage, "CarLetter")
        binding.tvCarPlayTarget.text = cpName
        binding.tvAndroidAutoTarget.text = aaName
        binding.tvMapFooterTitle.text = if (mapName == "CarLetter") "ApplePlay" else mapName
        binding.tvMapFooterSub.text = " · Navigation"
        binding.tvMapPromptTitle.text = if (mapName == "CarLetter") "CarPlay Maps" else mapName
    }

    private fun applyThemeColorsOnly(t: ResolvedTheme) {
        val rCard = UiHelpers.dp(this, 24).toFloat()
        val rBtn = UiHelpers.dp(this, 15).toFloat()
        val rPill = UiHelpers.dp(this, 18).toFloat()

        // Smooth radial deep-navy background (no red/purple wash!)
        val bgGrad = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(t.bg, t.bgCenterGlow, t.bg)
        ).apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = UiHelpers.dp(this@HomeActivity, 620).toFloat()
            setGradientCenter(0.45f, 0.52f)
        }
        binding.homeRoot.background = bgGrad

        binding.leftDockRail.setBackgroundColor(t.railBg)
        binding.railDivider.setBackgroundColor(if (t.isNight) Color.parseColor("#1AFFFFFF") else t.border)

        // Clean frosted navy cards — NO red borders!
        binding.btnCarPlay.background = ThemeManager.rippleButton(t.surface, t.accentGlow, t.border, 1, rBtn)
        binding.btnAndroidAuto.background = ThemeManager.rippleButton(t.surface, t.accentGlow, t.border, 1, rBtn)
        ThemeManager.styleIcon(binding.ivCarPlayLogo, t.textPrimary)
        ThemeManager.styleIcon(binding.ivAndroidAutoLogo, t.textPrimary)
        binding.tvCarPlayLabel.setTextColor(t.textPrimary)
        binding.tvAndroidAutoLabel.setTextColor(t.textPrimary)
        binding.tvCarPlayTarget.setTextColor(t.textSecondary)
        binding.tvAndroidAutoTarget.setTextColor(t.textSecondary)

        binding.mapCard.background = ThemeManager.roundedCard(t.surface, t.border, 1, rCard)
        binding.mapCard.clipToOutline = true
        binding.mapFooterBar.setBackgroundColor(t.mapFooterBg)
        binding.mapPromptPill.background = ThemeManager.roundedCard(
            ColorUtils.setAlphaComponent(t.surfaceElevated, 215),
            Color.parseColor("#2AFFFFFF"), 1, UiHelpers.dp(this, 18).toFloat()
        )
        ThemeManager.styleIcon(binding.ivMapCompass, Color.WHITE)
        ThemeManager.styleIcon(binding.ivMapFooterIcon, Color.WHITE)
        binding.tvMapFooterTitle.setTextColor(Color.WHITE)
        binding.tvMapFooterSub.setTextColor(if (t.isNight) Color.parseColor("#B4C0DE") else t.textSecondary)

        binding.musicCard.background = ThemeManager.roundedCard(t.surface, t.border, 1, rCard)
        // Red ONLY as tiny accent on music icon badge & play button!
        binding.albumArtFrame.background = ThemeManager.roundedCard(
            t.mediaRedAccent, Color.TRANSPARENT, 0, UiHelpers.dp(this, 14).toFloat()
        )
        ThemeManager.styleIcon(binding.btnPrev, t.textPrimary)
        ThemeManager.styleIcon(binding.btnNext, t.textPrimary)
        ThemeManager.styleIcon(binding.btnPlayPause, Color.WHITE)
        binding.btnPlayPause.background = ThemeManager.rippleButton(
            t.mediaRedAccent, Color.WHITE, Color.TRANSPARENT, 0, UiHelpers.dp(this, 25).toFloat()
        )

        ThemeManager.styleIcon(binding.ivVolIconLow, t.textSecondary)
        ThemeManager.styleIcon(binding.ivVolIconHigh, t.textPrimary)
        // Clean white volume slider & progress bar (NO red sliders!)
        ThemeManager.styleSeekBar(binding.sbHomeVolume, t, cleanWhite = true)
        binding.pbMusicProgress.progressTintList = android.content.res.ColorStateList.valueOf(
            if (t.isNight) Color.WHITE else t.accent
        )
        binding.pbMusicProgress.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(
            if (t.isNight) Color.parseColor("#3DFFFFFF") else t.border
        )

        binding.tvClock.setTextColor(t.textPrimary)
        binding.tvCarSmallLine.setTextColor(if (t.isNight) Color.parseColor("#CBD5E1") else t.textSecondary)
        binding.tvCarTitle.setTextColor(t.textPrimary)
        binding.tvTrackTitle.setTextColor(t.textPrimary)
        binding.tvTrackArtist.setTextColor(t.textSecondary)

        binding.btnUpdatePill.background = ThemeManager.rippleButton(
            t.accent, t.accentGlow, Color.TRANSPARENT, 0, rPill
        )
        binding.btnUpdatePill.setTextColor(t.onAccent)
        binding.btnUpdatedNote.background = ThemeManager.rippleButton(
            t.surfaceElevated, t.ok, t.ok, 1, rPill
        )
        binding.btnUpdatedNote.setTextColor(t.ok)
        binding.btnFinishSetupChip.background = ThemeManager.rippleButton(
            t.surfaceElevated, t.accentGlow, t.border, 1, rPill
        )
        binding.btnFinishSetupChip.setTextColor(t.textPrimary)

        binding.carStudioView.accentColor = t.accent
        binding.carStudioView.isNightSurface = t.isNight
        binding.offlineMapGrid.accentColor = Color.parseColor("#60A5FA")
        binding.offlineMapGrid.isNightSurface = t.isNight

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
            val isActive = idx == 0
            val btn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumHeight = UiHelpers.dp(this@HomeActivity, 68)
                background = ThemeManager.rippleButton(Color.TRANSPARENT, theme.accentGlow, Color.TRANSPARENT, 0, UiHelpers.dp(this@HomeActivity, 18).toFloat())
            }
            val iconHolder = FrameLayout(this).apply {
                background = if (isActive) {
                    ThemeManager.roundedCard(Color.WHITE, Color.TRANSPARENT, 0, UiHelpers.dp(this@HomeActivity, 26).toFloat())
                } else null
            }
            val iv = ImageView(this).apply {
                setImageResource(UiHelpers.iconResForKey(slot.iconKey))
                ThemeManager.styleIcon(
                    this,
                    if (isActive) Color.parseColor("#11192E") else Color.parseColor("#E2E8F5")
                )
            }
            iconHolder.addView(iv, FrameLayout.LayoutParams(UiHelpers.dp(this, 24), UiHelpers.dp(this, 24), Gravity.CENTER))
            btn.addView(iconHolder, LinearLayout.LayoutParams(UiHelpers.dp(this, 50), UiHelpers.dp(this, 50)))

            val tv = TextView(this).apply {
                text = slot.label
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                paint.isFakeBoldText = isActive
                setTextColor(if (isActive) theme.textPrimary else Color.parseColor("#CBD5E1"))
                gravity = Gravity.CENTER
                setPadding(0, UiHelpers.dp(this@HomeActivity, 5), 0, 0)
            }
            btn.addView(tv)
            btn.setOnClickListener { handleDockClick(slot) }
            btn.setOnLongClickListener {
                UiHelpers.guardParkedAction(this, theme, "Assign Dock Button") {
                    showEditDockSlotDialog(idx, slot)
                }
                true
            }
            binding.dockContainer.addView(
                btn,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            )
        }
    }

    private fun handleDockClick(slot: DockSlot) {
        when (slot.actionType) {
            DockActionType.BUILTIN_NAV -> {
                val err = app.apps.openNavigation()
                if (err != null) showMissingAppDialog("Navigation App Missing", err)
            }
            DockActionType.BUILTIN_MUSIC -> {
                val pkg = app.prefs.musicDockPackage
                if (pkg.isNotBlank() && app.apps.isPackageInstalled(pkg)) {
                    val err = app.apps.launchApp(pkg)
                    if (err != null) startActivity(Intent(this, MusicActivity::class.java))
                } else {
                    startActivity(Intent(this, MusicActivity::class.java))
                }
            }
            DockActionType.BUILTIN_PHONE -> {
                val err = app.apps.openBluetoothPhone()
                if (err != null) showMissingAppDialog("Phone / Bluetooth App Missing", err)
            }
            DockActionType.BUILTIN_APPS -> startActivity(Intent(this, DrawerActivity::class.java))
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
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(UiHelpers.dp(this@HomeActivity, 18), UiHelpers.dp(this@HomeActivity, 10), UiHelpers.dp(this@HomeActivity, 14), UiHelpers.dp(this@HomeActivity, 10))
                background = ThemeManager.rippleButton(
                    theme.surface, theme.accentGlow, theme.border, 1, UiHelpers.dp(this@HomeActivity, 26).toFloat()
                )
            }
            val iconRes = when (metric) {
                PillMetric.DRIVE_TIME -> R.drawable.ic_clock
                PillMetric.DATE -> R.drawable.ic_calendar
                PillMetric.OUTSIDE_TEMP, PillMetric.WEATHER -> R.drawable.ic_temp
                PillMetric.GPS_SPEED, PillMetric.OBD_SPEED -> R.drawable.ic_nav
                else -> R.drawable.ic_engine
            }
            val iv = ImageView(this).apply {
                tag = "icon"
                setImageResource(iconRes)
                ThemeManager.styleIcon(this, Color.parseColor("#CBD5E1"))
            }
            card.addView(iv, LinearLayout.LayoutParams(UiHelpers.dp(this, 22), UiHelpers.dp(this, 22)).apply {
                marginEnd = UiHelpers.dp(this@HomeActivity, 12)
            })

            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val valTv = TextView(this).apply {
                tag = "val"
                text = "--"
                textSize = 19f
                paint.isFakeBoldText = true
                fontFeatureSettings = "tnum"
                includeFontPadding = false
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
            col.addView(valTv)
            col.addView(lblTv)
            card.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            card.setOnLongClickListener {
                UiHelpers.guardParkedAction(this, theme, "Configure Pill Widget") {
                    showPillPickerDialog(idx)
                }
                true
            }
            card.setOnClickListener {
                val customPkg = app.prefs.getPillPackage(idx)
                if (customPkg.isNotBlank()) {
                    val err = app.apps.launchApp(customPkg)
                    if (err != null) showMissingAppDialog("Assigned App Not Found", err)
                } else when (metric) {
                    PillMetric.RPM, PillMetric.COOLANT, PillMetric.BATTERY, PillMetric.FUEL,
                    PillMetric.OBD_SPEED, PillMetric.ENGINE_LOAD -> startActivity(Intent(this, EngineActivity::class.java))
                    else -> Toast.makeText(this, "Hold any pill to assign an app or change widget", Toast.LENGTH_SHORT).show()
                }
            }
            binding.pillsContainer.addView(
                card,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (idx > 0) marginStart = UiHelpers.dp(this@HomeActivity, 16)
                }
            )
        }
    }

    private fun updatePillsValues() {
        val obd = app.obd.snapshot.value
        val geo = app.locationWeather.geo.value
        val w = app.locationWeather.weather.value
        val dayFmt = SimpleDateFormat("EEE d", Locale.getDefault())
        val monthFmt = SimpleDateFormat("MMMM", Locale.getDefault())

        for (i in 0 until binding.pillsContainer.childCount) {
            val card = binding.pillsContainer.getChildAt(i) as? LinearLayout ?: continue
            val metric = card.tag as? PillMetric ?: continue
            val valTv = card.findViewWithTag<TextView>("val") ?: continue
            val lblTv = card.findViewWithTag<TextView>("lbl") ?: continue
            val customPkg = app.prefs.getPillPackage(i)

            val (value, reasonOrLabel) = when (metric) {
                PillMetric.DRIVE_TIME -> UiHelpers.formatDurationCompact(app.prefs.todayDriveSeconds) to "DRIVE TIME"
                PillMetric.DATE -> dayFmt.format(Date()) to monthFmt.format(Date()).uppercase()
                PillMetric.OUTSIDE_TEMP -> if (w != null) "${w.tempC.toInt()}°C" to "OUTSIDE" else "--" to if (app.prefs.onlineWeatherEnabled) "OUTSIDE" else "OFF"
                PillMetric.WEATHER -> if (w != null) "${w.tempC.toInt()}°C" to w.condition.uppercase() else "--" to "OFFLINE"
                PillMetric.GPS_SPEED -> {
                    val spd = app.locationWeather.currentSpeedKmh()
                    if (spd != null) "${spd.toInt()} km/h" to "GPS SPEED" else "--" to if (geo.hasPermission) "NO GPS" else "GPS OFF"
                }
                PillMetric.RPM -> if (obd.rpm != null) "${obd.rpm}" to "RPM" else "--" to "NO OBD"
                PillMetric.COOLANT -> if (obd.coolantC != null) "${obd.coolantC}°C" to "COOLANT" else "--" to "NO OBD"
                PillMetric.BATTERY -> if (obd.batteryV != null) String.format("%.1fV", obd.batteryV) to "BATTERY" else "--" to "NO OBD"
                PillMetric.FUEL -> if (obd.fuelPct != null) "${obd.fuelPct}%" to "FUEL" else "--" to "NO OBD"
                PillMetric.OBD_SPEED -> if (obd.speedKmh != null) "${obd.speedKmh} km/h" to "OBD SPEED" else "--" to "NO OBD"
                PillMetric.ENGINE_LOAD -> if (obd.engineLoadPct != null) "${obd.engineLoadPct}%" to "LOAD" else "--" to "NO OBD"
            }
            valTv.text = value
            valTv.setTextColor(if (value == "--") theme.textSecondary else theme.textPrimary)
            lblTv.text = if (customPkg.isNotBlank()) app.apps.getFriendlyAppName(customPkg, reasonOrLabel).uppercase() else reasonOrLabel
        }
    }

    private fun updateClockAndStatus() {
        val now = Date()
        val timePattern = if (app.prefs.use24HourClock) "HH:mm" else "hh:mm"
        binding.tvClock.text = SimpleDateFormat(timePattern, Locale.getDefault()).format(now)

        val wifiOk = isNetworkAvailable()
        val btOk = runCatching { BluetoothAdapter.getDefaultAdapter()?.isEnabled == true }.getOrDefault(false)
        ThemeManager.styleIcon(binding.ivStatusWifi, if (wifiOk) Color.WHITE else Color.parseColor("#66FFFFFF"))
        ThemeManager.styleIcon(binding.ivStatusBt, if (btOk) Color.parseColor("#93C5FD") else Color.parseColor("#66FFFFFF"))
    }

    private fun showTargetAppPicker(label: String, defaultPkg: String, onPicked: (String) -> Unit) {
        UiHelpers.showAppPickerDialog(
            activity = this,
            theme = theme,
            title = "Assign $label",
            subtitle = "Choose an installed app to open on tap.",
            extraOptions = listOf("Reset to default (${app.apps.getFriendlyAppName(defaultPkg)})" to R.drawable.ic_refresh),
            onExtraPicked = {
                onPicked(defaultPkg)
                Toast.makeText(this, "$label reset to default", Toast.LENGTH_SHORT).show()
            },
            onAppPicked = { entry ->
                onPicked(entry.packageName)
                Toast.makeText(this, "$label → ${entry.label}", Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun showPillPickerDialog(index: Int) {
        UiHelpers.showAppPickerDialog(
            activity = this,
            theme = theme,
            title = "Pill ${index + 1}: App or Metric",
            subtitle = "Pick an installed app to launch on tap, or change the widget metric.",
            extraOptions = listOf(
                "Change widget metric…" to R.drawable.ic_engine,
                "Clear assigned app" to R.drawable.ic_refresh
            ),
            onExtraPicked = { opt ->
                if (opt == 0) {
                    val metrics = PillMetric.values()
                    AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
                        .setTitle("Choose Metric for Pill ${index + 1}")
                        .setItems(metrics.map { it.label }.toTypedArray()) { _, which ->
                            val list = app.prefs.bottomPills.toMutableList()
                            if (index in list.indices) list[index] = metrics[which]
                            app.prefs.bottomPills = list
                            rebuildBottomPills()
                            updatePillsValues()
                        }.show()
                } else {
                    app.prefs.setPillPackage(index, "")
                    updatePillsValues()
                }
            },
            onAppPicked = { entry ->
                app.prefs.setPillPackage(index, entry.packageName)
                updatePillsValues()
                Toast.makeText(this, "Pill ${index + 1} → ${entry.label}", Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun showEditDockSlotDialog(index: Int, current: DockSlot) {
        val extras = listOf(
            "Navigation (default CarLetter)" to R.drawable.ic_compass,
            "Music (default BT Music)" to R.drawable.ic_music,
            "Phone / Bluetooth" to R.drawable.ic_phone,
            "App Drawer" to R.drawable.ic_apps,
            "Settings" to R.drawable.ic_settings,
            "Engine (OBD)" to R.drawable.ic_engine,
            "Diagnostics" to R.drawable.ic_diag
        )
        UiHelpers.showAppPickerDialog(
            activity = this,
            theme = theme,
            title = "Assign ${current.label} button",
            subtitle = "Choose an installed app or a DriveDeck screen.",
            extraOptions = extras,
            onExtraPicked = { which ->
                val slots = app.prefs.dockSlots.toMutableList()
                val updated = when (which) {
                    0 -> DockSlot(current.id, "Navigation", "ic_compass", DockActionType.BUILTIN_NAV, app.prefs.navPackage)
                    1 -> DockSlot(current.id, "Music", "ic_music", DockActionType.BUILTIN_MUSIC, app.prefs.musicDockPackage)
                    2 -> DockSlot(current.id, "Phone", "ic_phone", DockActionType.BUILTIN_PHONE, app.prefs.phoneBtPackage, app.prefs.phoneBtActivity)
                    3 -> DockSlot(current.id, "Apps", "ic_apps", DockActionType.BUILTIN_APPS)
                    4 -> DockSlot(current.id, "Settings", "ic_settings", DockActionType.BUILTIN_SETTINGS)
                    5 -> DockSlot(current.id, "Engine", "ic_engine", DockActionType.BUILTIN_ENGINE)
                    else -> DockSlot(current.id, "Diagnostics", "ic_diag", DockActionType.BUILTIN_DIAG)
                }
                if (index in slots.indices) slots[index] = updated
                app.prefs.dockSlots = slots
                rebuildDock()
            },
            onAppPicked = { entry ->
                val slots = app.prefs.dockSlots.toMutableList()
                if (index in slots.indices) {
                    slots[index] = DockSlot(
                        current.id, entry.label.take(12), "ic_apps",
                        DockActionType.APP_PACKAGE, entry.packageName, entry.activityName
                    )
                    app.prefs.dockSlots = slots
                    if (current.id == "nav") app.prefs.navPackage = entry.packageName
                    if (current.id == "music") app.prefs.musicDockPackage = entry.packageName
                    if (current.id == "phone") app.prefs.phoneBtPackage = entry.packageName
                    rebuildDock()
                    Toast.makeText(this, "${current.label} → ${entry.label}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun showBrightnessPopup() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiHelpers.dp(this@HomeActivity, 20)
            setPadding(p, p, p, p)
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@HomeActivity, 20).toFloat())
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
            ThemeManager.styleSeekBar(this, theme, cleanWhite = true)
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
}
