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
 * Single source of truth for colour themes (Deep Navy default matching the reference cockpit).
 * Deep navy/slate surfaces with clean white text, soft blue values, and red ONLY as a tiny music accent.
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
        val isNavy = themeId == ThemeId.DEEP_NAVY
        val accent = themeId.accentColor
        val onAccent = if (ColorUtils.calculateLuminance(accent) > 0.55) Color.parseColor("#0B1020") else Color.WHITE
        return if (isNight) {
            ResolvedTheme(
                themeId = themeId,
                isNight = true,
                bg = if (nightDimBoost) Color.parseColor("#080C18") else Color.parseColor("#0B1020"),
                bgCenterGlow = if (isNavy) Color.parseColor("#243054") else ColorUtils.blendARGB(Color.parseColor("#1D2744"), accent, 0.14f),
                railBg = Color.parseColor("#D617203A"),
                surface = if (nightDimBoost) Color.parseColor("#CC141C32") else Color.parseColor("#D818213B"),
                surfaceElevated = Color.parseColor("#232E4D"),
                mapFooterBg = Color.parseColor("#293458"),
                border = Color.parseColor("#25FFFFFF"),
                borderAccent = if (isNavy) Color.parseColor("#28FFFFFF") else ColorUtils.setAlphaComponent(accent, 110),
                textPrimary = Color.parseColor("#FFFFFF"),
                textSecondary = Color.parseColor("#9BA8C7"),
                accent = accent,
                accentGlow = themeId.accentGlowColor,
                accentSoft = themeId.accentSoftDarkColor,
                mediaRedAccent = Color.parseColor("#E83E59"),
                ok = Color.parseColor("#34D399"),
                warn = Color.parseColor("#F59E0B"),
                danger = Color.parseColor("#EF4444"),
                onAccent = onAccent
            )
        } else {
            ResolvedTheme(
                themeId = themeId,
                isNight = false,
                bg = Color.parseColor("#EDF2F9"),
                bgCenterGlow = Color.parseColor("#DCE6F5"),
                railBg = Color.parseColor("#FFFFFF"),
                surface = Color.parseColor("#FFFFFF"),
                surfaceElevated = Color.parseColor("#E2E8F2"),
                mapFooterBg = Color.parseColor("#DCE4F0"),
                border = Color.parseColor("#CBD5E1"),
                borderAccent = ColorUtils.setAlphaComponent(accent, 130),
                textPrimary = Color.parseColor("#0F172A"),
                textSecondary = Color.parseColor("#475569"),
                accent = accent,
                accentGlow = themeId.accentGlowColor,
                accentSoft = themeId.accentSoftLightHex.let { Color.parseColor(it) },
                mediaRedAccent = Color.parseColor("#E83E59"),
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
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(rippleColor, 58)),
            content,
            mask
        )
    }

    /** Clean white/soft-blue SeekBar matching the reference — never red! */
    fun styleSeekBar(bar: SeekBar, theme: ResolvedTheme, cleanWhite: Boolean = false) {
        val trackActive = if (cleanWhite && theme.isNight) Color.WHITE else theme.accent
        val trackInactive = if (theme.isNight) Color.parseColor("#4DFFFFFF") else theme.border
        bar.progressTintList = ColorStateList.valueOf(trackActive)
        bar.thumbTintList = ColorStateList.valueOf(trackActive)
        bar.progressBackgroundTintList = ColorStateList.valueOf(trackInactive)
    }

    fun styleIcon(iv: ImageView, color: Int) {
        iv.imageTintList = ColorStateList.valueOf(color)
    }

    fun styleChip(tv: TextView, selected: Boolean, theme: ResolvedTheme, radiusPx: Float = 24f) {
        val fill = if (selected) ColorUtils.setAlphaComponent(theme.accent, if (theme.isNight) 44 else 235) else theme.surfaceElevated
        val stroke = if (selected) theme.accent else theme.border
        val fg = if (selected) (if (theme.isNight) theme.accentGlow else theme.onAccent) else theme.textPrimary
        tv.background = rippleButton(fill, theme.accentGlow, stroke, 1, radiusPx)
        tv.setTextColor(fg)
    }

    /**
     * Converts standard light OpenStreetMap tiles into a crisp deep-navy dark map
     * matching the reference card — zero red or purple wash.
     */
    fun createMapTileFilter(theme: ResolvedTheme): ColorMatrixColorFilter {
        val result = ColorMatrix()
        if (theme.isNight) {
            val sat = ColorMatrix().apply { setSaturation(0.08f) }
            val invertToNavy = ColorMatrix(
                floatArrayOf(
                    -0.78f, 0f, 0f, 0f, 206f,
                    0f, -0.76f, 0f, 0f, 212f,
                    0f, 0f, -0.66f, 0f, 224f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            result.postConcat(sat)
            result.postConcat(invertToNavy)
        } else {
            val sat = ColorMatrix().apply { setSaturation(0.45f) }
            result.postConcat(sat)
        }
        return ColorMatrixColorFilter(result)
    }
}
