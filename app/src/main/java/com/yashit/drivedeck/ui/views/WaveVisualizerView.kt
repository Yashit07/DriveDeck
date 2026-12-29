package com.yashit.drivedeck.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import com.yashit.drivedeck.data.AnimationLevel
import kotlin.math.sin

/**
 * Glowing 3D perspective ribbon wave visualizer for the full-screen Music view.
 *  - Without mic: gentle ambient wave pulsing smoothly when playing, calm horizon when paused.
 *  - With opt-in Live Mic Beat enabled on Music screen ONLY: reacts strongly to live bass/mid/treble energy.
 *  - Honors AnimationLevel (FULL / REDUCED / OFF).
 */
class WaveVisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var accentColor: Int = Color.parseColor("#E5252A")
        set(v) { field = v; invalidate() }
    var glowColor: Int = Color.parseColor("#FF5B60")
        set(v) { field = v; invalidate() }
    var isPlaying: Boolean = false
    var animationLevel: AnimationLevel = AnimationLevel.FULL
    var useMicEnergy: Boolean = false

    private var phase = 0f
    private var bassEnergy = 0.25f
    private var midEnergy = 0.2f
    private var trebleEnergy = 0.15f
    private var smoothBass = 0.1f
    private var smoothMid = 0.1f
    private var smoothTreble = 0.1f

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val fillPath = Path()

    private val frameTick = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow || animationLevel == AnimationLevel.OFF) return
            val speed = when {
                !isPlaying && !useMicEnergy -> 0.018f
                animationLevel == AnimationLevel.REDUCED -> 0.032f
                else -> 0.068f
            }
            phase += speed
            if (!useMicEnergy) {
                val base = if (isPlaying) 0.52f + 0.30f * sin(phase * 1.45f) else 0.12f
                bassEnergy = base
                midEnergy = if (isPlaying) 0.42f + 0.24f * sin(phase * 2.1f + 0.8f) else 0.09f
                trebleEnergy = if (isPlaying) 0.34f + 0.20f * sin(phase * 3.0f + 1.5f) else 0.06f
            }
            smoothBass += (bassEnergy - smoothBass) * 0.22f
            smoothMid += (midEnergy - smoothMid) * 0.25f
            smoothTreble += (trebleEnergy - smoothTreble) * 0.28f
            invalidate()
            val delay = if (animationLevel == AnimationLevel.REDUCED) 48L else 22L
            postDelayed(this, delay)
        }
    }

    fun updateMicBands(bass: Float, mid: Float, treble: Float) {
        bassEnergy = bass
        midEnergy = mid
        trebleEnergy = treble
    }

    fun startLoop() {
        removeCallbacks(frameTick)
        if (animationLevel != AnimationLevel.OFF) post(frameTick) else invalidate()
    }

    fun stopLoop() {
        removeCallbacks(frameTick)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startLoop()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Perspective horizon floor glow
        val horizonY = h * 0.62f
        fillPaint.shader = LinearGradient(
            0f, horizonY - h * 0.35f, 0f, h,
            intArrayOf(
                Color.TRANSPARENT,
                ColorUtils.setAlphaComponent(accentColor, (38 + smoothBass * 55).toInt().coerceIn(0, 140)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        val ribbons = if (animationLevel == AnimationLevel.REDUCED) 5 else 8
        val steps = 48
        for (layer in 0 until ribbons) {
            val depth = layer.toFloat() / (ribbons - 1).coerceAtLeast(1) // 0=back, 1=front
            val yBase = horizonY - (1f - depth) * h * 0.16f + depth * h * 0.15f
            val ampFactor = (0.35f + depth * 0.65f) * h * 0.24f
            val energy = when {
                layer % 3 == 0 -> smoothBass
                layer % 3 == 1 -> smoothMid
                else -> smoothTreble
            }
            val amp = ampFactor * (0.18f + energy * 0.95f)
            val freq = 1.6f + layer * 0.32f
            val layerPhase = phase * (0.8f + depth * 0.45f) + layer * 0.65f

            path.reset()
            fillPath.reset()
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val x = t * w
                // Smooth window envelope so edges melt softly to horizon
                val env = sin(t * Math.PI).toFloat()
                val y = yBase +
                    sin(t * Math.PI * 2.0 * freq + layerPhase).toFloat() * amp * env +
                    sin(t * Math.PI * 4.0 + layerPhase * 1.4f).toFloat() * amp * 0.25f * env
                if (i == 0) {
                    path.moveTo(x, y)
                    fillPath.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(w, h)
            fillPath.lineTo(0f, h)
            fillPath.close()

            val ribbonColor = ColorUtils.blendARGB(accentColor, glowColor, depth)
            fillPaint.shader = null
            fillPaint.color = ColorUtils.setAlphaComponent(ribbonColor, (12 + depth * 22).toInt())
            canvas.drawPath(fillPath, fillPaint)

            // Soft wide halo stroke
            strokePaint.color = ColorUtils.setAlphaComponent(ribbonColor, (32 + depth * 56).toInt())
            strokePaint.strokeWidth = 6f + depth * 10f
            canvas.drawPath(path, strokePaint)

            // Crisp bright 3D ridge line
            strokePaint.color = ColorUtils.setAlphaComponent(
                ColorUtils.blendARGB(ribbonColor, Color.WHITE, 0.35f + depth * 0.25f),
                (110 + depth * 140).toInt().coerceIn(0, 255)
            )
            strokePaint.strokeWidth = 1.6f + depth * 2.2f
            canvas.drawPath(path, strokePaint)
        }
    }
}
