package com.yashit.drivedeck.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils

/**
 * Sleek cockpit radar/road-grid canvas rendered beneath osmdroid or as the offline map card fallback.
 * Guarantees the map card is never blank even without internet or GPS permission.
 */
class OfflineMapGridView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var accentColor: Int = Color.parseColor("#E5252A")
        set(v) { field = v; invalidate() }
    var isNightSurface: Boolean = true
        set(v) { field = v; invalidate() }
    var headingDeg: Float = 0f
        set(v) { field = v; invalidate() }
    var hasGpsFix: Boolean = false
        set(v) { field = v; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val arrowPath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawColor(if (isNightSurface) Color.parseColor("#0A0E14") else Color.parseColor("#DCE4EF"))

        // Subtle grid streets pattern
        val grid = maxOf(28f, minOf(w, h) / 6.5f)
        linePaint.color = if (isNightSurface) Color.parseColor("#182130") else Color.parseColor("#C2CDD9")
        linePaint.strokeWidth = 1.2f
        var x = 0f
        while (x < w) {
            canvas.drawLine(x, 0f, x, h, linePaint)
            x += grid
        }
        var y = 0f
        while (y < h) {
            canvas.drawLine(0f, y, w, y, linePaint)
            y += grid
        }

        // Stylized main road arteries
        linePaint.color = if (isNightSurface) Color.parseColor("#243147") else Color.parseColor("#AAB8C9")
        linePaint.strokeWidth = 3f
        canvas.drawLine(0f, h * 0.78f, w, h * 0.22f, linePaint)
        canvas.drawLine(w * 0.18f, 0f, w * 0.76f, h, linePaint)

        val cx = w * 0.5f
        val cy = h * 0.48f

        // Concentric radar distance rings
        linePaint.color = ColorUtils.setAlphaComponent(accentColor, if (isNightSurface) 68 else 85)
        linePaint.strokeWidth = 1.5f
        canvas.drawCircle(cx, cy, minOf(w, h) * 0.20f, linePaint)
        canvas.drawCircle(cx, cy, minOf(w, h) * 0.36f, linePaint)

        // Current position + heading arrow
        canvas.save()
        canvas.rotate(headingDeg, cx, cy)
        paint.color = ColorUtils.setAlphaComponent(accentColor, 48)
        canvas.drawCircle(cx, cy, if (hasGpsFix) 28f else 20f, paint)

        arrowPath.reset()
        arrowPath.moveTo(cx, cy - 14f)
        arrowPath.lineTo(cx + 11f, cy + 12f)
        arrowPath.lineTo(cx, cy + 6f)
        arrowPath.lineTo(cx - 11f, cy + 12f)
        arrowPath.close()
        paint.color = if (hasGpsFix) accentColor else ColorUtils.setAlphaComponent(accentColor, 175)
        canvas.drawPath(arrowPath, paint)
        canvas.restore()
    }
}
