package com.yashit.drivedeck.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import com.yashit.drivedeck.core.MediaFileProcessor
import com.yashit.drivedeck.data.BadgeStyle

/**
 * Renders the personal chrome initial badge, generic sculpted crest, or user-imported logo.
 * Supports welcome morph animation: `lineMorph` 0 = full glowing emblem, 1 = crisp horizontal light line.
 */
class BadgeEmblemView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var badgeStyle: BadgeStyle = BadgeStyle.CHROME_INITIAL
        set(v) { field = v; invalidate() }
    var initialText: String = "Y"
        set(v) { field = v.take(2).uppercase().ifBlank { "Y" }; invalidate() }
    var accentColor: Int = Color.parseColor("#E5252A")
        set(v) { field = v; invalidate() }
    var glowStrength: Float = 1f
        set(v) { field = v.coerceIn(0f, 1.5f); invalidate() }
    var lineMorph: Float = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }

    private var logoBitmap: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val rect = RectF()

    fun setLogoPath(path: String?) {
        logoBitmap?.recycle()
        logoBitmap = if (!path.isNullOrBlank()) MediaFileProcessor.decodeScaledFile(path, 256, 256) else null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) * 0.34f

        if (lineMorph > 0.02f) {
            val lineHalfW = (r + (w * 0.45f - r) * lineMorph)
            val lineAlpha = (255 * glowStrength.coerceAtMost(1f)).toInt()
            // Soft outer glow beam
            paint.shader = RadialGradient(
                cx, cy, lineHalfW,
                intArrayOf(
                    ColorUtils.setAlphaComponent(accentColor, (lineAlpha * 0.7f).toInt()),
                    Color.TRANSPARENT
                ),
                null, Shader.TileMode.CLAMP
            )
            rect.set(cx - lineHalfW, cy - 16f, cx + lineHalfW, cy + 16f)
            canvas.drawOval(rect, paint)
            paint.shader = null

            // Razor-thin core line of light
            paint.shader = LinearGradient(
                cx - lineHalfW, cy, cx + lineHalfW, cy,
                intArrayOf(Color.TRANSPARENT, Color.WHITE, ColorUtils.setAlphaComponent(accentColor, 255), Color.WHITE, Color.TRANSPARENT),
                floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
                Shader.TileMode.CLAMP
            )
            paint.alpha = lineAlpha
            canvas.drawRoundRect(cx - lineHalfW, cy - 2.5f, cx + lineHalfW, cy + 2.5f, 2.5f, 2.5f, paint)
            paint.shader = null
            paint.alpha = 255
        }

        val emblemAlpha = (1f - lineMorph * 1.15f).coerceIn(0f, 1f)
        if (emblemAlpha <= 0.01f) return

        canvas.save()
        val scale = 1f - lineMorph * 0.25f
        canvas.scale(scale, scale, cx, cy)

        // Back halo
        paint.shader = RadialGradient(
            cx, cy, r * 1.8f,
            intArrayOf(
                ColorUtils.setAlphaComponent(accentColor, (125 * glowStrength * emblemAlpha).toInt().coerceIn(0, 255)),
                Color.TRANSPARENT
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 1.8f, paint)
        paint.shader = null

        val customLogo = if (badgeStyle == BadgeStyle.IMPORTED_LOGO) logoBitmap else null
        if (customLogo != null) {
            paint.alpha = (emblemAlpha * 255).toInt()
            rect.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawBitmap(customLogo, null, rect, paint)
            paint.alpha = 255
        } else {
            // Chrome outer ring
            strokePaint.shader = LinearGradient(
                cx - r, cy - r, cx + r, cy + r,
                intArrayOf(Color.WHITE, Color.parseColor("#64748B"), Color.parseColor("#E2E8F0"), Color.parseColor("#334155")),
                null, Shader.TileMode.CLAMP
            )
            strokePaint.strokeWidth = maxOf(3f, r * 0.14f)
            strokePaint.alpha = (emblemAlpha * 255).toInt()
            canvas.drawCircle(cx, cy, r, strokePaint)
            strokePaint.shader = null

            // Inner obsidian disc
            paint.color = Color.parseColor("#0B0E14")
            paint.alpha = (emblemAlpha * 240).toInt()
            canvas.drawCircle(cx, cy, r * 0.88f, paint)

            if (badgeStyle == BadgeStyle.GENERIC_CREST) {
                // Sleek generic angular crest (zero trademarks)
                path.reset()
                path.moveTo(cx, cy - r * 0.56f)
                path.lineTo(cx + r * 0.44f, cy - r * 0.24f)
                path.lineTo(cx + r * 0.30f, cy + r * 0.46f)
                path.lineTo(cx, cy + r * 0.62f)
                path.lineTo(cx - r * 0.30f, cy + r * 0.46f)
                path.lineTo(cx - r * 0.44f, cy - r * 0.24f)
                path.close()
                strokePaint.color = accentColor
                strokePaint.strokeWidth = maxOf(2.5f, r * 0.09f)
                strokePaint.alpha = (emblemAlpha * 255).toInt()
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(cx - r * 0.22f, cy + r * 0.05f, cx, cy - r * 0.28f, strokePaint)
                canvas.drawLine(cx, cy - r * 0.28f, cx + r * 0.22f, cy + r * 0.05f, strokePaint)
            } else {
                // Chrome driver initial monogram
                paint.shader = LinearGradient(
                    cx, cy - r * 0.5f, cx, cy + r * 0.5f,
                    intArrayOf(Color.WHITE, Color.parseColor("#CBD5E1"), Color.parseColor("#64748B")),
                    null, Shader.TileMode.CLAMP
                )
                paint.alpha = (emblemAlpha * 255).toInt()
                paint.textAlign = Paint.Align.CENTER
                paint.isFakeBoldText = true
                paint.textSize = r * 1.05f
                val fm = paint.fontMetrics
                canvas.drawText(initialText, cx, cy - (fm.ascent + fm.descent) / 2f, paint)
                paint.shader = null
                paint.isFakeBoldText = false
            }
        }
        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        logoBitmap?.recycle()
        logoBitmap = null
        super.onDetachedFromWindow()
    }
}
