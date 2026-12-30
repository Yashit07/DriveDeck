package com.yashit.drivedeck.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils

/**
 * Crisp automotive radial arc gauge for Sport speedometer/tach and Engine 6-pack OBD dials.
 * Null-safe: renders `--` with plain reason when a value has not been read (never fakes a number!).
 */
class GaugeArcView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var label: String = "RPM"
        set(v) { field = v; invalidate() }
    var unit: String = ""
        set(v) { field = v; invalidate() }
    var valueText: String = "--"
        set(v) { field = v; invalidate() }
    var reasonText: String? = null
        set(v) { field = v; invalidate() }
    var progress: Float = 0f // 0..1
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    var hasValue: Boolean = false
        set(v) { field = v; invalidate() }
    var isWarning: Boolean = false
        set(v) { field = v; invalidate() }
    var warnThreshold: Float = 0.85f
    var accentColor: Int = Color.parseColor("#E5252A")
        set(v) { field = v; invalidate() }
    var trackColor: Int = Color.parseColor("#232A38")
        set(v) { field = v; invalidate() }
    var textPrimary: Int = Color.parseColor("#F5F7FA")
        set(v) { field = v; invalidate() }
    var textSecondary: Int = Color.parseColor("#9AA6B8")
        set(v) { field = v; invalidate() }
    var dangerColor: Int = Color.parseColor("#EF4444")
    var bigMode: Boolean = false

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        fontFeatureSettings = "tnum"
    }
    private val arcRect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val size = minOf(w, h)
        if (size <= 20f) return

        val stroke = if (bigMode) size * 0.058f else size * 0.095f
        val pad = stroke * 0.85f + 6f
        val left = (w - size) / 2f + pad
        val top = (h - size) / 2f + pad
        arcRect.set(left, top, left + size - 2 * pad, top + size - 2 * pad)

        val startAngle = 135f
        val sweepTotal = 270f

        // Background track
        arcPaint.color = trackColor
        arcPaint.strokeWidth = stroke
        canvas.drawArc(arcRect, startAngle, sweepTotal, false, arcPaint)

        // Subtle danger zone segment at end of track
        val warnStart = startAngle + sweepTotal * warnThreshold
        val warnSweep = sweepTotal * (1f - warnThreshold)
        arcPaint.color = ColorUtils.setAlphaComponent(dangerColor, 95)
        canvas.drawArc(arcRect, warnStart, warnSweep, false, arcPaint)

        // Active sweep
        if (hasValue && progress > 0.005f) {
            val activeColor = if (isWarning) dangerColor else accentColor
            // Soft outer glow
            arcPaint.color = ColorUtils.setAlphaComponent(activeColor, 65)
            arcPaint.strokeWidth = stroke * 1.9f
            canvas.drawArc(arcRect, startAngle, sweepTotal * progress, false, arcPaint)
            // Crisp arc
            arcPaint.color = activeColor
            arcPaint.strokeWidth = stroke
            canvas.drawArc(arcRect, startAngle, sweepTotal * progress, false, arcPaint)
        }

        val cx = w / 2f
        val cy = h / 2f

        // Main numeric value (tabular numerals)
        textPaint.color = if (isWarning) dangerColor else if (hasValue) textPrimary else textSecondary
        textPaint.isFakeBoldText = true
        textPaint.textSize = if (bigMode) size * 0.24f else size * 0.21f
        canvas.drawText(valueText, cx, cy + textPaint.textSize * 0.14f, textPaint)

        // Unit
        if (unit.isNotBlank() && hasValue) {
            textPaint.isFakeBoldText = false
            textPaint.color = textSecondary
            textPaint.textSize = if (bigMode) size * 0.068f else size * 0.090f
            canvas.drawText(unit, cx, cy + size * (if (bigMode) 0.16f else 0.22f), textPaint)
        }

        // Bottom label
        textPaint.isFakeBoldText = true
        textPaint.color = textSecondary
        textPaint.textSize = if (bigMode) size * 0.062f else size * 0.088f
        canvas.drawText(label.uppercase(), cx, cy + size * (if (bigMode) 0.34f else 0.42f), textPaint)

        // Plain reason if unread
        if (!hasValue && !reasonText.isNullOrBlank()) {
            textPaint.isFakeBoldText = false
            textPaint.color = textSecondary
            textPaint.textSize = maxOf(10f, size * 0.072f)
            canvas.drawText(reasonText!!, cx, cy + size * (if (bigMode) 0.18f else 0.22f), textPaint)
        }
    }
}
