package com.yashit.drivedeck.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.lifecycleScope
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.MicVisualizerEngine
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.ui.views.WaveVisualizerView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Full-screen Music screen:
 *  - Big song title over glowing 3D perspective waves reacting to the beat.
 *  - NO microphone used unless the user explicitly enables "Live Mic Beat" on this screen only.
 *  - Nothing is ever recorded, saved, or transmitted. Mic stops immediately when leaving this screen.
 */
class MusicActivity : AppCompatActivity() {

    private lateinit var app: DriveDeckApp
    private lateinit var theme: ResolvedTheme
    private lateinit var waveView: WaveVisualizerView
    private lateinit var tvSource: TextView
    private lateinit var tvTitle: TextView
    private lateinit var tvArtist: TextView
    private lateinit var ivArt: ImageView
    private lateinit var artFrame: FrameLayout
    private lateinit var sbProgress: SeekBar
    private lateinit var tvElapsed: TextView
    private lateinit var tvDuration: TextView
    private lateinit var btnPlayPause: ImageView
    private lateinit var sbVol: SeekBar
    private lateinit var tvVolPct: TextView
    private lateinit var btnMicToggle: TextView
    private lateinit var tvMicBanner: TextView

    private var micEngine: MicVisualizerEngine? = null
    private var micRequestedByUser = false
    private var userSeeking = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = DriveDeckApp.instance
        theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        UiHelpers.applyImmersiveMode(this)
        UiHelpers.applyWindowDim(this, app.prefs.screenDimLevel)

        buildUi()
        observeMedia()
    }

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(theme.bg) }

        // Background full-bleed glowing 3D waves
        waveView = WaveVisualizerView(this).apply {
            accentColor = theme.accent
            glowColor = theme.accentGlow
            animationLevel = app.prefs.animationLevel
        }
        root.addView(waveView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiHelpers.dp(this@MusicActivity, 18)
            setPadding(p, UiHelpers.dp(this@MusicActivity, 14), p, UiHelpers.dp(this@MusicActivity, 16))
        }

        // Top Bar: Back + Source Chip + Mic Toggle (strictly opt-in!)
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnBack = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            val pad = UiHelpers.dp(this@MusicActivity, 12)
            setPadding(pad, pad, pad, pad)
            background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@MusicActivity, 16).toFloat())
            ThemeManager.styleIcon(this, theme.textPrimary)
            contentDescription = "Back to Home"
            setOnClickListener { finish() }
        }
        topBar.addView(btnBack, LinearLayout.LayoutParams(UiHelpers.dp(this, 48), UiHelpers.dp(this, 48)))

        tvSource = TextView(this).apply {
            text = "NO ACTIVE PLAYER"
            textSize = 11f
            letterSpacing = 0.12f
            paint.isFakeBoldText = true
            setTextColor(theme.accentGlow)
            setPadding(UiHelpers.dp(this@MusicActivity, 14), UiHelpers.dp(this@MusicActivity, 8), UiHelpers.dp(this@MusicActivity, 14), UiHelpers.dp(this@MusicActivity, 8))
            background = ThemeManager.roundedCard(theme.accentSoft, theme.borderAccent, 1, UiHelpers.dp(this@MusicActivity, 16).toFloat())
        }
        topBar.addView(tvSource, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = UiHelpers.dp(this@MusicActivity, 12) })

        val spacer = View(this)
        topBar.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))

        val btnOpenPlayer = TextView(this).apply {
            text = "Open CarPlay Audio"
            textSize = 12f
            setTextColor(theme.textPrimary)
            gravity = Gravity.CENTER
            setPadding(UiHelpers.dp(this@MusicActivity, 14), 0, UiHelpers.dp(this@MusicActivity, 14), 0)
            background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@MusicActivity, 16).toFloat())
            setOnClickListener {
                app.apps.openCarPlay()?.let { err ->
                    UiHelpers.showStyledInfo(this@MusicActivity, theme, "Audio App Missing", err)
                }
            }
        }
        topBar.addView(btnOpenPlayer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(this, 44)
        ).apply { marginEnd = UiHelpers.dp(this@MusicActivity, 10) })

        btnMicToggle = TextView(this).apply {
            text = "Mic Beat: OFF"
            textSize = 12f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setPadding(UiHelpers.dp(this@MusicActivity, 14), 0, UiHelpers.dp(this@MusicActivity, 14), 0)
            ThemeManager.styleChip(this, false, theme, UiHelpers.dp(this@MusicActivity, 16).toFloat())
            setOnClickListener { toggleMicBeat() }
        }
        topBar.addView(btnMicToggle, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(this, 44)
        ))
        col.addView(topBar)

        tvMicBanner = TextView(this).apply {
            text = "Live mic active locally on this screen only — nothing recorded or sent."
            textSize = 11f
            setTextColor(theme.accentGlow)
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, UiHelpers.dp(this@MusicActivity, 6), 0, 0)
        }
        col.addView(tvMicBanner)

        // Hero Center: Big Song Title + Artist + Album Art floating over 3D waves
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiHelpers.dp(this@MusicActivity, 10), UiHelpers.dp(this@MusicActivity, 10), UiHelpers.dp(this@MusicActivity, 10), UiHelpers.dp(this@MusicActivity, 10))
        }
        artFrame = FrameLayout(this).apply {
            background = ThemeManager.roundedCard(
                ColorUtils.setAlphaComponent(theme.surface, 220),
                theme.borderAccent, 2, UiHelpers.dp(this@MusicActivity, 22).toFloat()
            )
            clipToOutline = true
        }
        ivArt = ImageView(this).apply {
            setImageResource(R.drawable.ic_music)
            scaleType = ImageView.ScaleType.CENTER_CROP
            val p = UiHelpers.dp(this@MusicActivity, 32)
            setPadding(p, p, p, p)
            ThemeManager.styleIcon(this, theme.accent)
        }
        artFrame.addView(ivArt, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        hero.addView(artFrame, LinearLayout.LayoutParams(UiHelpers.dp(this, 132), UiHelpers.dp(this, 132)))

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiHelpers.dp(this@MusicActivity, 24), 0, 0, 0)
        }
        tvTitle = TextView(this).apply {
            text = "No music playing"
            textSize = 36f
            paint.isFakeBoldText = true
            setTextColor(theme.textPrimary)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setShadowLayer(18f, 0f, 4f, Color.argb(180, 0, 0, 0))
        }
        tvArtist = TextView(this).apply {
            text = "Start CarLetter or Bluetooth audio"
            textSize = 18f
            setTextColor(theme.textSecondary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, UiHelpers.dp(this@MusicActivity, 6), 0, 0)
        }
        textCol.addView(tvTitle)
        textCol.addView(tvArtist)
        hero.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(hero, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Bottom Controls Bar (glass panel floating cleanly)
        val deck = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiHelpers.dp(this@MusicActivity, 14)
            setPadding(p, p, p, p)
            background = ThemeManager.roundedCard(
                ColorUtils.setAlphaComponent(theme.surface, 224), theme.border, 1, UiHelpers.dp(this@MusicActivity, 22).toFloat()
            )
        }

        val seekRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvElapsed = TextView(this).apply {
            text = "0:00"; textSize = 11f; fontFeatureSettings = "tnum"; setTextColor(theme.textSecondary)
        }
        sbProgress = SeekBar(this).apply {
            max = 1000
            ThemeManager.styleSeekBar(this, theme)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val dur = app.media.state.value.durationMs
                        if (dur > 0) tvElapsed.text = UiHelpers.formatMsClock((dur * progress) / 1000L)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) { userSeeking = true }
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    userSeeking = false
                    val dur = app.media.state.value.durationMs
                    if (dur > 0 && sb != null) app.media.seekTo((dur * sb.progress) / 1000L)
                }
            })
        }
        tvDuration = TextView(this).apply {
            text = "0:00"; textSize = 11f; fontFeatureSettings = "tnum"; setTextColor(theme.textSecondary)
        }
        seekRow.addView(tvElapsed)
        seekRow.addView(sbProgress, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = UiHelpers.dp(this@MusicActivity, 8); marginEnd = UiHelpers.dp(this@MusicActivity, 8)
        })
        seekRow.addView(tvDuration)
        deck.addView(seekRow)

        val ctrlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiHelpers.dp(this@MusicActivity, 8), 0, 0)
        }
        val btnPrev = ImageView(this).apply {
            setImageResource(R.drawable.ic_prev)
            setPadding(UiHelpers.dp(this@MusicActivity, 14), UiHelpers.dp(this@MusicActivity, 14), UiHelpers.dp(this@MusicActivity, 14), UiHelpers.dp(this@MusicActivity, 14))
            ThemeManager.styleIcon(this, theme.textPrimary)
            background = ThemeManager.rippleButton(theme.surfaceElevated, theme.accent, theme.border, 1, UiHelpers.dp(this@MusicActivity, 18).toFloat())
            contentDescription = "Previous"
            setOnClickListener { app.media.prev() }
        }
        btnPlayPause = ImageView(this).apply {
            setImageResource(R.drawable.ic_play)
            setPadding(UiHelpers.dp(this@MusicActivity, 14), UiHelpers.dp(this@MusicActivity, 14), UiHelpers.dp(this@MusicActivity, 14), UiHelpers.dp(this@MusicActivity, 14))
            ThemeManager.styleIcon(this, theme.onAccent)
            background = ThemeManager.rippleButton(theme.accent, theme.accentGlow, Color.TRANSPARENT, 0, UiHelpers.dp(this@MusicActivity, 20).toFloat())
            contentDescription = "Play or pause"
            setOnClickListener { app.media.playPause() }
        }
        val btnNext = ImageView(this).apply {
            setImageResource(R.drawable.ic_next)
            setPadding(UiHelpers.dp(this@MusicActivity, 14), UiHelpers.dp(this@MusicActivity, 14), UiHelpers.dp(this@MusicActivity, 14), UiHelpers.dp(this@MusicActivity, 14))
            ThemeManager.styleIcon(this, theme.textPrimary)
            background = ThemeManager.rippleButton(theme.surfaceElevated, theme.accent, theme.border, 1, UiHelpers.dp(this@MusicActivity, 18).toFloat())
            contentDescription = "Next"
            setOnClickListener { app.media.next() }
        }
        ctrlRow.addView(btnPrev, LinearLayout.LayoutParams(UiHelpers.dp(this, 56), UiHelpers.dp(this, 52)))
        ctrlRow.addView(btnPlayPause, LinearLayout.LayoutParams(UiHelpers.dp(this, 70), UiHelpers.dp(this, 52)).apply {
            marginStart = UiHelpers.dp(this@MusicActivity, 12); marginEnd = UiHelpers.dp(this@MusicActivity, 12)
        })
        ctrlRow.addView(btnNext, LinearLayout.LayoutParams(UiHelpers.dp(this, 56), UiHelpers.dp(this, 52)))

        // Volume slider right side
        val volWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiHelpers.dp(this@MusicActivity, 22), 0, 0, 0)
        }
        val volIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_volume)
            ThemeManager.styleIcon(this, theme.textSecondary)
        }
        val (curVol, maxVol) = app.media.getMusicVolume()
        tvVolPct = TextView(this).apply {
            text = "${(curVol * 100) / maxVol.coerceAtLeast(1)}%"
            textSize = 12f
            fontFeatureSettings = "tnum"
            setTextColor(theme.textSecondary)
            gravity = Gravity.END
            minWidth = UiHelpers.dp(this@MusicActivity, 38)
        }
        sbVol = SeekBar(this).apply {
            max = maxVol.coerceAtLeast(1)
            progress = curVol
            ThemeManager.styleSeekBar(this, theme)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        app.media.setMusicVolume(p)
                        tvVolPct.text = "${(p * 100) / maxVol.coerceAtLeast(1)}%"
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        volWrap.addView(volIcon, LinearLayout.LayoutParams(UiHelpers.dp(this, 20), UiHelpers.dp(this, 20)))
        volWrap.addView(sbVol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = UiHelpers.dp(this@MusicActivity, 8)
        })
        volWrap.addView(tvVolPct)
        ctrlRow.addView(volWrap, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        deck.addView(ctrlRow)

        col.addView(deck)
        root.addView(col, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        setContentView(root)
    }

    private fun observeMedia() {
        lifecycleScope.launch {
            app.media.state.collectLatest { m ->
                tvSource.text = m.sourceLabel.uppercase()
                tvTitle.text = m.title
                tvArtist.text = m.artist
                waveView.isPlaying = m.isPlaying
                btnPlayPause.setImageResource(if (m.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
                if (m.albumArt != null) {
                    ivArt.setPadding(0, 0, 0, 0)
                    ivArt.setImageBitmap(m.albumArt)
                    ivArt.imageTintList = null
                } else {
                    val p = UiHelpers.dp(this@MusicActivity, 32)
                    ivArt.setPadding(p, p, p, p)
                    ivArt.setImageResource(R.drawable.ic_music)
                    ThemeManager.styleIcon(ivArt, theme.accent)
                }
                if (!userSeeking) {
                    if (m.durationMs > 0) {
                        sbProgress.progress = ((m.positionMs * 1000L) / m.durationMs).toInt().coerceIn(0, 1000)
                        tvElapsed.text = UiHelpers.formatMsClock(m.positionMs)
                        tvDuration.text = UiHelpers.formatMsClock(m.durationMs)
                    } else {
                        sbProgress.progress = 0
                        tvElapsed.text = "0:00"
                        tvDuration.text = "--:--"
                    }
                }
            }
        }
    }

    private fun toggleMicBeat() {
        if (micEngine?.isRunning == true) {
            stopMicBeat()
            return
        }
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            micRequestedByUser = true
            UiHelpers.showStyledConfirm(
                this, theme,
                "Enable Local Mic Beat?",
                "DriveDeck only listens while this Music screen is open to make the 3D waves bounce to the music. Nothing is ever recorded, saved, or sent anywhere.",
                "Allow Mic Here", "Keep Off"
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            }
        } else {
            startMicBeat()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC && micRequestedByUser) {
            micRequestedByUser = false
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                startMicBeat()
            } else {
                Toast.makeText(this, "Mic permission declined — ambient wave animation stays on.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startMicBeat() {
        val engine = MicVisualizerEngine { bass, mid, treble ->
            waveView.updateMicBands(bass, mid, treble)
        }
        if (engine.start()) {
            micEngine = engine
            waveView.useMicEnergy = true
            btnMicToggle.text = "Mic Beat: ON"
            ThemeManager.styleChip(btnMicToggle, true, theme, UiHelpers.dp(this, 16).toFloat())
            tvMicBanner.visibility = View.VISIBLE
        } else {
            Toast.makeText(this, "Microphone unavailable on this unit.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopMicBeat() {
        micEngine?.stop()
        micEngine = null
        waveView.useMicEnergy = false
        btnMicToggle.text = "Mic Beat: OFF"
        ThemeManager.styleChip(btnMicToggle, false, theme, UiHelpers.dp(this, 16).toFloat())
        tvMicBanner.visibility = View.GONE
    }

    override fun onResume() {
        super.onResume()
        app.media.start()
        waveView.startLoop()
    }

    override fun onPause() {
        // Guaranteed stop: never keep mic open when leaving the Music screen
        stopMicBeat()
        waveView.stopLoop()
        app.media.stop()
        super.onPause()
    }

    companion object {
        private const val REQ_MIC = 4102
    }
}
