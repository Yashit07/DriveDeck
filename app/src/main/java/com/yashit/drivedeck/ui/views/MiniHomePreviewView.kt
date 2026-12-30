package com.yashit.drivedeck.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import com.yashit.drivedeck.data.ThemeId

/**
 * Crisp live miniature preview of the Home screen layout shown inside the 8-step Setup Wizard.
 */
class MiniHomePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var driverName: String = "Yashit"
    var carTitle: String = "MAHINDRA XUV 300"
    var smallLine: String = "W6"
    var themeId: ThemeId = ThemeId.RACING_RED
    var pillCount: Int = 3
    var headlightsOn: Boolean = false
    var badgeInitial: String = "Y"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    fun refresh() = invalidate()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 10f || h <= 10f) return

        val accent = themeId.accentColor

        // Outer frame
        rect.set(2f, 2f, w - 2f, h - 2f)
        paint.color = Color.parseColor("#050608")
        canvas.drawRoundRect(rect, 18f, 18f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = ColorUtils.setAlphaComponent(accent, 140)
        canvas.drawRoundRect(rect, 18f, 18f, paint)
        paint.style = Paint.Style.FILL

        // Left dock
        val dockW = w * 0.085f
        rect.set(8f, 8f, 8f + dockW, h - 8f)
        paint.color = Color.parseColor("#0E1117")
        canvas.drawRoundRect(rect, 10f, 10f, paint)
        for (i in 0..4) {
            val cy = 22f + i * ((h - 44f) / 4f)
            paint.color = if (i == 0) accent else Color.parseColor("#526073")
            canvas.drawCircle(8f + dockW / 2f, cy, dockW * 0.22f, paint)
        }

        // Right column: map + music
        val rightX = w * 0.65f
        val rightW = w - rightX - 10f
        rect.set(rightX, 10f, rightX + rightW, h * 0.56f)
        paint.color = Color.parseColor("#111926")
        canvas.drawRoundRect(rect, 12f, 12f, paint)
        paint.color = ColorUtils.setAlphaComponent(accent, 150)
        canvas.drawCircle(rightX + rightW * 0.5f, h * 0.31f, 6f, paint)

        rect.set(rightX, h * 0.60f, rightX + rightW, h - 10f)
        paint.color = Color.parseColor("#0E1117")
        canvas.drawRoundRect(rect, 12f, 12f, paint)
        paint.color = accent
        canvas.drawRoundRect(rightX + 10f, h * 0.80f, rightX + rightW * 0.68f, h * 0.80f + 4f, 2f, 2f, paint)

        // Centre area: clock, titles, car silhouette glow, pills
        val centerL = dockW + 16f
        val centerR = rightX - 10f
        val centerW = (centerR - centerL).coerceAtLeast(40f)
        val centerM = (centerL + centerR) / 2f

        // Clock (left) & SPORT pill (right) sized proportionally to centerW so they never overlap
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = minOf(h * 0.072f, centerW * 0.145f)
        paint.isFakeBoldText = true
        canvas.drawText("09:41", centerL, h * 0.15f, paint)

        val pillHalfW = minOf(centerW * 0.19f, 28f)
        val sportCx = centerR - pillHalfW - 4f
        rect.set(sportCx - pillHalfW, h * 0.085f, sportCx + pillHalfW, h * 0.175f)
        paint.color = ColorUtils.setAlphaComponent(accent, 45)
        canvas.drawRoundRect(rect, 10f, 10f, paint)
        paint.color = accent
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = minOf(h * 0.042f, pillHalfW * 0.48f)
        canvas.drawText("SPORT", sportCx, h * 0.143f, paint)

        // Small line & car title clipped safely within center column
        canvas.save()
        canvas.clipRect(centerL, h * 0.20f, centerR, h * 0.45f)
        paint.color = Color.parseColor("#9AA6B8")
        paint.textSize = minOf(h * 0.046f, centerW * 0.085f)
        canvas.drawText(smallLine.uppercase(), centerM, h * 0.28f, paint)
        paint.color = Color.WHITE
        val displayTitle = carTitle.uppercase().take(18)
        var titleSize = minOf(h * 0.075f, centerW * 0.115f)
        paint.textSize = titleSize
        val measured = paint.measureText(displayTitle)
        if (measured > centerW * 0.94f && measured > 0f) {
            titleSize *= (centerW * 0.94f) / measured
            paint.textSize = titleSize
        }
        canvas.drawText(displayTitle, centerM, h * 0.37f, paint)
        canvas.restore()

        // Car studio silhouette representation
        val carW = (centerR - centerL) * 0.72f
        val carH = h * 0.24f
        paint.color = ColorUtils.setAlphaComponent(accent, if (headlightsOn) 115 else 50)
        rect.set(centerM - carW * 0.56f, h * 0.48f, centerM + carW * 0.56f, h * 0.74f)
        canvas.drawOval(rect, paint)
        paint.color = Color.parseColor("#1C222D")
        rect.set(centerM - carW * 0.45f, h * 0.50f, centerM + carW * 0.45f, h * 0.69f)
        canvas.drawRoundRect(rect, carH * 0.35f, carH * 0.35f, paint)
        if (headlightsOn) {
            paint.color = Color.WHITE
            canvas.drawCircle(centerM + carW * 0.30f, h * 0.59f, 5f, paint)
            canvas.drawCircle(centerM + carW * 0.08f, h * 0.61f, 5f, paint)
        }

        // Bottom pills
        val count = pillCount.coerceIn(1, 4)
        val totalW = centerR - centerL
        val gap = 6f
        val pillW = (totalW - gap * (count - 1)) / count
        for (i in 0 until count) {
            val px = centerL + i * (pillW + gap)
            rect.set(px, h * 0.78f, px + pillW, h - 12f)
            paint.color = Color.parseColor("#0E1117")
            canvas.drawRoundRect(rect, 10f, 10f, paint)
            paint.color = if (i == 0) accent else Color.parseColor("#475569")
            canvas.drawRoundRect(px + 8f, h * 0.85f, px + pillW - 8f, h * 0.85f + 4f, 2f, 2f, paint)
        }
        paint.isFakeBoldText = false
    }
}
