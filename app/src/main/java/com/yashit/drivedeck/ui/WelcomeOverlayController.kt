package com.yashit.drivedeck.ui

import android.animation.ValueAnimator
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.data.AnimationLevel
import com.yashit.drivedeck.ui.views.BadgeEmblemView
import com.yashit.drivedeck.ui.views.CarStudioView

/**
 * Orchestrates the cinematic Welcome and Goodbye sequences cleanly on top of HomeActivity
 * (or GoodbyeActivity):
 *  - Welcome: badge/initial glows in -> morphs into a horizontal line of light ->
 *    car rises out of dark with headlights fading on + welcome chime/greeting over music.
 *    Tap anywhere to skip instantly.
 *  - Goodbye: car with headlights ON -> amber indicators blink twice like locking ->
 *    today's drive time & distance + driver name -> soft chime -> fade to black.
 */
class WelcomeOverlayController(
    private val app: DriveDeckApp,
    private val overlay: FrameLayout,
    private val badgeView: BadgeEmblemView,
    private val carView: CarStudioView,
    private val textGroup: View,
    private val titleTv: TextView,
    private val subtitleTv: TextView,
    private val noticeTv: TextView
) {
    private val handler = Handler(Looper.getMainLooper())
    private val animators = mutableListOf<ValueAnimator>()
    private var active = false
    private var onFinished: (() -> Unit)? = null

    init {
        overlay.setOnClickListener { skip() }
    }

    fun isShowing(): Boolean = active

    fun syncCarAppearance(accentColor: Int) {
        val prefs = app.prefs
        badgeView.badgeStyle = prefs.badgeStyle
        badgeView.initialText = prefs.driverName.firstOrNull()?.toString() ?: "Y"
        badgeView.accentColor = accentColor
        if (prefs.badgeStyle.name == "IMPORTED_LOGO") {
            badgeView.setLogoPath(prefs.customLogoPath)
        }
        carView.bodyStyle = prefs.carBodyStyle
        carView.paintColor = prefs.carPaintColor
        carView.rimStyle = prefs.rimStyle
        carView.plateText = prefs.plateText
        carView.accentColor = accentColor
        carView.isNightSurface = true
        carView.useCustomPhoto = prefs.useCustomCarPhoto
        carView.editConfig = prefs.photoEditConfig
        carView.setCustomPhotoPath(prefs.customCarPhotoPath)
    }

    fun playWelcome(
        accentColor: Int,
        playAudio: Boolean = true,
        delayMs: Long = 0L,
        holdForScreenshot: Boolean = false,
        onDone: (() -> Unit)? = null
    ) {
        cancelAll()
        active = true
        onFinished = onDone
        syncCarAppearance(accentColor)

        val prefs = app.prefs
        titleTv.text = prefs.greetingText.ifBlank { "Welcome back, ${prefs.driverName}" }
        subtitleTv.text = "${prefs.carName} • Tap anywhere to skip"
        noticeTv.visibility = View.GONE

        overlay.visibility = View.VISIBLE
        overlay.alpha = 1f

        val animLevel = prefs.animationLevel
        badgeView.visibility = View.VISIBLE
        badgeView.lineMorph = 0f
        badgeView.glowStrength = if (animLevel == AnimationLevel.OFF) 1f else 0f
        badgeView.alpha = if (animLevel == AnimationLevel.OFF) 0f else 1f
        carView.visibility = View.VISIBLE
        carView.alpha = if (animLevel == AnimationLevel.OFF) 1f else 0f
        carView.translationY = if (animLevel == AnimationLevel.OFF) 0f else 70f
        carView.setHeadlightsOn(animLevel == AnimationLevel.OFF, instant = true)
        carView.leftBlinkerOn = false
        carView.rightBlinkerOn = false
        textGroup.alpha = if (animLevel == AnimationLevel.OFF) 1f else 0f

        val startSeq = {
            if (playAudio) {
                app.audio.playWelcome { notice ->
                    handler.post {
                        noticeTv.text = notice
                        noticeTv.visibility = View.VISIBLE
                    }
                }
            }
            if (animLevel == AnimationLevel.OFF) {
                handler.postDelayed({ if (!holdForScreenshot) finish() }, 2000L)
            } else {
                val factor = if (animLevel == AnimationLevel.REDUCED) 0.55f else 1.0f
                // Phase 1: Badge glows in
                ValueAnimator.ofFloat(0f, 1.15f).apply {
                    duration = (900 * factor).toLong()
                    interpolator = DecelerateInterpolator()
                    addUpdateListener { badgeView.glowStrength = it.animatedValue as Float }
                    start()
                    animators.add(this)
                }
                // Phase 2: Morph badge into horizontal line of light
                handler.postDelayed({
                    if (!active) return@postDelayed
                    ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = (650 * factor).toLong()
                        interpolator = AccelerateDecelerateInterpolator()
                        addUpdateListener { badgeView.lineMorph = it.animatedValue as Float }
                        start()
                        animators.add(this)
                    }
                }, (780 * factor).toLong())

                // Phase 3: Car rises out of the dark, headlights illuminate, welcome text appears
                handler.postDelayed({
                    if (!active) return@postDelayed
                    carView.setHeadlightsOn(true, instant = false)
                    carView.leftBlinkerOn = true
                    carView.rightBlinkerOn = true
                    handler.postDelayed({
                        carView.leftBlinkerOn = false
                        carView.rightBlinkerOn = false
                    }, 360L)
                    ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = (900 * factor).toLong()
                        interpolator = DecelerateInterpolator()
                        addUpdateListener {
                            val p = it.animatedValue as Float
                            carView.alpha = p
                            carView.translationY = (1f - p) * 70f
                            textGroup.alpha = p
                            badgeView.alpha = (1f - p).coerceIn(0f, 1f)
                        }
                        start()
                        animators.add(this)
                    }
                }, (1180 * factor).toLong())

                if (!holdForScreenshot) {
                    handler.postDelayed({ finish() }, (3600 * factor).toLong())
                }
            }
            Unit
        }

        if (delayMs > 0L) {
            handler.postDelayed({ if (active) startSeq() }, delayMs)
        } else {
            startSeq()
        }
    }

    fun playGoodbye(
        accentColor: Int,
        playAudio: Boolean = true,
        holdForScreenshot: Boolean = false,
        onDone: (() -> Unit)? = null
    ) {
        cancelAll()
        active = true
        onFinished = onDone
        syncCarAppearance(accentColor)

        val prefs = app.prefs
        val driveStr = UiHelpers.formatDurationCompact(prefs.todayDriveSeconds)
        val distStr = String.format("%.1f km", prefs.todayDistanceKm)

        titleTv.text = "See you soon, ${prefs.driverName}"
        subtitleTv.text = "Today: $driveStr • $distStr • Locking…"
        noticeTv.visibility = View.GONE

        overlay.visibility = View.VISIBLE
        overlay.alpha = 1f
        badgeView.visibility = View.GONE
        carView.visibility = View.VISIBLE
        carView.alpha = 1f
        carView.translationY = 0f
        carView.setHeadlightsOn(true, instant = true)
        carView.leftBlinkerOn = false
        carView.rightBlinkerOn = false
        textGroup.alpha = 1f

        if (playAudio) {
            app.audio.playGoodbye()
        }

        // Double amber indicator lock blink
        handler.postDelayed({ if (active) { carView.leftBlinkerOn = true; carView.rightBlinkerOn = true } }, 450L)
        handler.postDelayed({ if (active) { carView.leftBlinkerOn = false; carView.rightBlinkerOn = false } }, 700L)
        handler.postDelayed({ if (active) { carView.leftBlinkerOn = true; carView.rightBlinkerOn = true } }, 950L)
        handler.postDelayed({ if (active) { carView.leftBlinkerOn = false; carView.rightBlinkerOn = false } }, 1200L)

        if (!holdForScreenshot) {
            handler.postDelayed({
                if (!active) return@postDelayed
                ValueAnimator.ofFloat(1f, 0f).apply {
                    duration = 700L
                    addUpdateListener {
                        val a = it.animatedValue as Float
                        carView.alpha = a
                        textGroup.alpha = a
                    }
                    start()
                    animators.add(this)
                }
            }, 1800L)
            handler.postDelayed({ finish() }, 2600L)
        }
    }

    fun skip() {
        if (!active) return
        finish()
    }

    private fun finish() {
        cancelAll()
        active = false
        overlay.visibility = View.GONE
        carView.leftBlinkerOn = false
        carView.rightBlinkerOn = false
        val cb = onFinished
        onFinished = null
        cb?.invoke()
    }

    fun cancelAll() {
        handler.removeCallbacksAndMessages(null)
        animators.forEach { it.cancel() }
        animators.clear()
    }
}
