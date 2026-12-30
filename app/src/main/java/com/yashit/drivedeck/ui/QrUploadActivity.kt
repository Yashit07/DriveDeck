package com.yashit.drivedeck.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.QrUploadServer
import com.yashit.drivedeck.core.ThemeManager

/**
 * One-time local-network QR Upload screen.
 * Server runs ONLY while this screen is visible, expires after 1 upload or 5 minutes, zero cloud.
 */
class QrUploadActivity : AppCompatActivityCompat() {
    private var server: QrUploadServer? = null
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var tvStatus: TextView
    private lateinit var tvTimer: TextView

    private val countdownTick = object : Runnable {
        override fun run() {
            val srv = server ?: return
            val remMs = (srv.expiresAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
            val sec = remMs / 1000L
            tvTimer.text = String.format("Expires in %d:%02d • one-time token", sec / 60, sec % 60)
            if (remMs == 0L) {
                srv.stop()
                tvStatus.text = "Link expired. Close and reopen to generate a fresh code."
            } else {
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = DriveDeckApp.instance
        val theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        val acceptAudio = intent.getBooleanExtra("accept_audio", false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(theme.bg)
            val p = UiHelpers.dp(this@QrUploadActivity, 24)
            setPadding(p, p, p, p)
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val p = UiHelpers.dp(this@QrUploadActivity, 24)
            setPadding(p, p, p, p)
            background = ThemeManager.roundedCard(theme.surface, theme.borderAccent, 2, UiHelpers.dp(this@QrUploadActivity, 24).toFloat())
        }

        val qrIv = ImageView(this).apply {
            background = ThemeManager.roundedCard(0xFFFFFFFF.toInt(), theme.border, 2, UiHelpers.dp(this@QrUploadActivity, 16).toFloat())
            val p = UiHelpers.dp(this@QrUploadActivity, 8)
            setPadding(p, p, p, p)
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiHelpers.dp(this@QrUploadActivity, 24), 0, 0, 0)
        }
        info.addView(TextView(this).apply {
            text = if (acceptAudio) "Upload Photo or Audio from Phone" else "Upload Car Photo from Phone"
            textSize = 20f; paint.isFakeBoldText = true; setTextColor(theme.textPrimary)
        })
        info.addView(TextView(this).apply {
            text = "Connect phone & head unit to the same Wi-Fi or hotspot, then scan this QR code. Direct local transfer — no cloud, server stops when you leave this screen."
            textSize = 13f; setTextColor(theme.textSecondary)
            setPadding(0, UiHelpers.dp(this@QrUploadActivity, 8), 0, UiHelpers.dp(this@QrUploadActivity, 10))
        })
        val tvUrl = TextView(this).apply {
            textSize = 12f; setTextColor(theme.accentGlow)
        }
        tvTimer = TextView(this).apply {
            textSize = 12f; fontFeatureSettings = "tnum"; setTextColor(theme.textPrimary)
            setPadding(0, UiHelpers.dp(this@QrUploadActivity, 6), 0, 0)
        }
        tvStatus = TextView(this).apply {
            text = "Starting local server…"
            textSize = 13f; setTextColor(theme.ok)
            setPadding(0, UiHelpers.dp(this@QrUploadActivity, 10), 0, UiHelpers.dp(this@QrUploadActivity, 14))
        }
        val btnClose = TextView(this).apply {
            text = "Close & Stop Server"
            textSize = 13f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
            minHeight = UiHelpers.dp(this@QrUploadActivity, 46)
            setTextColor(theme.textPrimary)
            setPadding(UiHelpers.dp(this@QrUploadActivity, 20), 0, UiHelpers.dp(this@QrUploadActivity, 20), 0)
            background = ThemeManager.rippleButton(theme.surfaceElevated, theme.accent, theme.border, 1, UiHelpers.dp(this@QrUploadActivity, 14).toFloat())
            setOnClickListener { finish() }
        }
        info.addView(tvUrl)
        info.addView(tvTimer)
        info.addView(tvStatus)
        info.addView(btnClose, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(this, 46)))

        card.addView(qrIv, LinearLayout.LayoutParams(UiHelpers.dp(this, 220), UiHelpers.dp(this, 220)))
        card.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        setContentView(root)
        UiHelpers.applyImmersiveMode(this)

        val srv = QrUploadServer(
            context = this,
            acceptAudio = acceptAudio,
            expiryMinutes = 5,
            onUploadSaved = { file, isAudio ->
                runOnUiThread {
                    if (isAudio) {
                        app.prefs.customAudioPath = file.absolutePath
                        app.prefs.soundType = com.yashit.drivedeck.data.SoundType.CUSTOM_AUDIO
                    } else {
                        app.prefs.customCarPhotoPath = file.absolutePath
                        app.prefs.useCustomCarPhoto = true
                    }
                    setResult(Activity.RESULT_OK)
                    tvStatus.text = "Upload complete! Returning…"
                    handler.postDelayed({ finish() }, 900L)
                }
            },
            onStatus = { msg ->
                runOnUiThread { tvStatus.text = msg }
            }
        )
        server = srv
        if (srv.start()) {
            tvUrl.text = srv.uploadUrl
            runCatching { qrIv.setImageBitmap(QrUploadServer.renderQrBitmap(srv.uploadUrl, 360)) }
            handler.post(countdownTick)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(countdownTick)
        server?.stop()
        server = null
        super.onDestroy()
    }
}

open class AppCompatActivityCompat : androidx.appcompat.app.AppCompatActivity()
