package com.yashit.drivedeck.core

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RoundRectShape
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.yashit.drivedeck.data.DayNightMode
import com.yashit.drivedeck.data.PrefsStore
import com.yashit.drivedeck.data.ThemeId

data class ResolvedTheme(
    val themeId: ThemeId,
    val isNight: Boolean,
    val bg: Int,
    val bgCenterGlow: Int,
    val railBg: Int,
    val surface: Int,
    val surfaceElevated: Int,
    val mapFooterBg: Int,
    val border: Int,
    val borderAccent: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val accentGlow: Int,
    val accentSoft: Int,
    val mediaRedAccent: Int,
    val ok: Int,
    val warn: Int,
    val danger: Int,
    val onAccent: Int
)

/**
 * Single source of truth for colour themes (Slate Navy default matching muted desaturated reference).
 * Designed specifically so IPS head-unit panels show calm grey-navy rather than electric blue glow.
 */
object ThemeManager {

    fun resolve(prefs: PrefsStore, headlightsOn: Boolean): ResolvedTheme {
        val isNight = when (prefs.dayNightMode) {
            DayNightMode.NIGHT -> true
            DayNightMode.DAY -> false
            DayNightMode.AUTO_HEADLIGHT -> true
        }
        return resolveFor(prefs.themeId, isNight, headlightsOn && prefs.dayNightMode == DayNightMode.AUTO_HEADLIGHT)
    }

    fun resolveFor(themeId: ThemeId, isNight: Boolean, nightDimBoost: Boolean = false): ResolvedTheme {
        // Home uses calm desaturated Slate Navy palette (no saturated blue or Racing Red washes)
        val isSlate = themeId == ThemeId.DEEP_NAVY
        val accent = if (isSlate) Color.parseColor("#A4B2CC") else themeId.accentColor
        val onAccent = if (ColorUtils.calculateLuminance(accent) > 0.55) Color.parseColor("#0B0F18") else Color.WHITE
        return if (isNight) {
            ResolvedTheme(
                themeId = themeId,
                isNight = true,
                bg = if (nightDimBoost) Color.parseColor("#080B12") else Color.parseColor("#0B0F18"),
                bgCenterGlow = if (nightDimBoost) Color.parseColor("#0D121D") else Color.parseColor("#101623"),
                railBg = Color.parseColor("#1A2233"),
                surface = if (nightDimBoost) Color.parseColor("#1A2233") else Color.parseColor("#1F293D"),
                surfaceElevated = Color.parseColor("#232E45"),
                mapFooterBg = Color.parseColor("#28344C"),
                border = Color.parseColor("#35425C"),
                borderAccent = if (isSlate) Color.parseColor("#3F4D6B") else ColorUtils.setAlphaComponent(accent, 96),
                textPrimary = Color.parseColor("#F2F4F8"),
                textSecondary = Color.parseColor("#9CA6B8"),
                accent = accent,
                accentGlow = if (isSlate) Color.parseColor("#C4CFE2") else themeId.accentGlowColor,
                accentSoft = if (isSlate) Color.parseColor("#232E45") else themeId.accentSoftDarkColor,
                mediaRedAccent = Color.parseColor("#E0475E"),
                ok = Color.parseColor("#4EBA8D"),
                warn = Color.parseColor("#E0A24A"),
                danger = Color.parseColor("#DC5A5A"),
                onAccent = onAccent
            )
        } else {
            ResolvedTheme(
                themeId = themeId,
                isNight = false,
                bg = Color.parseColor("#ECEFF4"),
                bgCenterGlow = Color.parseColor("#E2E7F0"),
                railBg = Color.parseColor("#F7F9FC"),
                surface = Color.parseColor("#FFFFFF"),
                surfaceElevated = Color.parseColor("#E5E9F0"),
                mapFooterBg = Color.parseColor("#DCE2EC"),
                border = Color.parseColor("#CBD3E0"),
                borderAccent = Color.parseColor("#AEB9CC"),
                textPrimary = Color.parseColor("#111827"),
                textSecondary = Color.parseColor("#4B5563"),
                accent = accent,
                accentGlow = themeId.accentGlowColor,
                accentSoft = Color.parseColor(themeId.accentSoftLightHex),
                mediaRedAccent = Color.parseColor("#E0475E"),
                ok = Color.parseColor("#059669"),
                warn = Color.parseColor("#D97706"),
                danger = Color.parseColor("#DC2626"),
                onAccent = onAccent
            )
        }
    }

    fun roundedCard(
        fillColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        strokePx: Int = 1,
        radiusPx: Float = 24f
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fillColor)
        if (strokePx > 0 && Color.alpha(strokeColor) > 0) {
            setStroke(strokePx, strokeColor)
        }
    }

    fun roundedCorners(
        fillColor: Int,
        strokeColor: Int,
        strokePx: Int,
        radiiPx: FloatArray
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadii = radiiPx
        setColor(fillColor)
        if (strokePx > 0 && Color.alpha(strokeColor) > 0) {
            setStroke(strokePx, strokeColor)
        }
    }

    fun rippleButton(
        fillColor: Int,
        rippleColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        strokePx: Int = 0,
        radiusPx: Float = 18f
    ): RippleDrawable {
        val content = roundedCard(fillColor, strokeColor, strokePx, radiusPx)
        val radii = FloatArray(8) { radiusPx }
        val mask = ShapeDrawable(RoundRectShape(radii, null, null))
        return RippleDrawable(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(rippleColor, 46)),
            content,
            mask
        )
    }

    fun styleSeekBar(bar: SeekBar, theme: ResolvedTheme, cleanWhite: Boolean = false) {
        val trackActive = if (cleanWhite && theme.isNight) Color.parseColor("#F2F4F8") else theme.accent
        val trackInactive = if (theme.isNight) Color.parseColor("#47FFFFFF") else theme.border
        bar.progressTintList = ColorStateList.valueOf(trackActive)
        bar.thumbTintList = ColorStateList.valueOf(trackActive)
        bar.progressBackgroundTintList = ColorStateList.valueOf(trackInactive)
    }

    fun styleIcon(iv: ImageView, color: Int) {
        iv.imageTintList = ColorStateList.valueOf(color)
    }

    fun styleChip(tv: TextView, selected: Boolean, theme: ResolvedTheme, radiusPx: Float = 24f) {
        val fill = if (selected) theme.surfaceElevated else Color.TRANSPARENT
        val stroke = if (selected) theme.accent else theme.border
        val fg = if (selected) theme.textPrimary else theme.textSecondary
        tv.background = rippleButton(fill, theme.accentGlow, stroke, 1, radiusPx)
        tv.setTextColor(fg)
    }

    /** Desaturated dark slate tile filter retained for any secondary screens. */
    fun createMapTileFilter(theme: ResolvedTheme): ColorMatrixColorFilter {
        val result = ColorMatrix()
        if (theme.isNight) {
            val sat = ColorMatrix().apply { setSaturation(0.05f) }
            val invertToSlate = ColorMatrix(
                floatArrayOf(
                    -0.78f, 0f, 0f, 0f, 204f,
                    0f, -0.77f, 0f, 0f, 208f,
                    0f, 0f, -0.74f, 0f, 214f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            result.postConcat(sat)
            result.postConcat(invertToSlate)
        } else {
            val sat = ColorMatrix().apply { setSaturation(0.45f) }
            result.postConcat(sat)
        }
        return ColorMatrixColorFilter(result)
    }
}
