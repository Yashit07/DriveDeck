package com.yashit.drivedeck.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils

/**
 * Crisp dark-navy street-grid fallback beneath osmdroid so the Map Card always matches
 * the reference cockpit style — zero red/purple wash, soft blue location dot with glow halo.
 */
class OfflineMapGridView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var accentColor: Int = Color.parseColor("#3B82F6")
        set(v) { field = v; invalidate() }
    var isNightSurface: Boolean = true
        set(v) { field = v; invalidate() }
    var headingDeg: Float = 0f
        set(v) { field = v; invalidate() }
    var hasGpsFix: Boolean = false
        set(v) { field = v; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Deep navy map base
        canvas.drawColor(if (isNightSurface) Color.parseColor("#1A233A") else Color.parseColor("#DCE4EF"))

        // Subtle urban block grid
        val step = maxOf(26f, minOf(w, h) / 7.5f)
        linePaint.color = if (isNightSurface) Color.parseColor("#2A3656") else Color.parseColor("#C2CDD9")
        linePaint.strokeWidth = 1.1f
        var x = step * 0.5f
        while (x < w) {
            canvas.drawLine(x, 0f, x, h, linePaint)
            x += step
        }
        var y = step * 0.4f
        while (y < h) {
            canvas.drawLine(0f, y, w, y, linePaint)
            y += step
        }

        // Angled avenue lines mimicking dark street tiles
        linePaint.color = if (isNightSurface) Color.parseColor("#36456B") else Color.parseColor("#AAB8C9")
        linePaint.strokeWidth = 2.6f
        canvas.drawLine(0f, h * 0.80f, w, h * 0.16f, linePaint)
        canvas.drawLine(w * 0.16f, 0f, w * 0.82f, h, linePaint)
        linePaint.strokeWidth = 1.6f
        canvas.drawLine(0f, h * 0.34f, w * 0.90f, h * 0.68f, linePaint)

        // Glowing blue location dot with soft translucent halo (matches reference map card)
        val cx = w * 0.52f
        val cy = h * 0.54f
        val dotBlue = if (isNightSurface) Color.parseColor("#60A5FA") else Color.parseColor("#2563EB")
        paint.shader = RadialGradient(
            cx, cy, 26f,
            intArrayOf(
                ColorUtils.setAlphaComponent(dotBlue, if (hasGpsFix) 150 else 110),
                ColorUtils.setAlphaComponent(dotBlue, 45),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, 26f, paint)
        paint.shader = null

        paint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 7.5f, paint)
        paint.color = dotBlue
        canvas.drawCircle(cx, cy, 4.8f, paint)
    }
}
