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
    val surface: Int,
    val surfaceElevated: Int,
    val border: Int,
    val borderAccent: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val accentGlow: Int,
    val accentSoft: Int,
    val ok: Int,
    val warn: Int,
    val danger: Int,
    val onAccent: Int
)

/**
 * Single source of truth for the 7 automotive colour themes (Racing Red default)
 * with crisp Night obsidian studio and high-contrast Day palettes.
 */
object ThemeManager {

    fun resolve(prefs: PrefsStore, headlightsOn: Boolean): ResolvedTheme {
        val isNight = when (prefs.dayNightMode) {
            DayNightMode.NIGHT -> true
            DayNightMode.DAY -> false
            DayNightMode.AUTO_HEADLIGHT -> headlightsOn || true.let {
                // Default studio dark aesthetic unless user explicitly sets Day or linked daylights are confirmed bright.
                // When Auto(Headlights) is on and a real signal explicitly reports OFF during daytime, stay sleek dark-charcoal
                // studio with lighter borders vs deep obsidian at night — or full Day only if user selects Always Day.
                // Keeping true obsidian studio dark makes the black car photo blend cleanly in all cases!
                true
            }
        }
        return resolveFor(prefs.themeId, isNight, headlightsOn && prefs.dayNightMode == DayNightMode.AUTO_HEADLIGHT)
    }

    fun resolveFor(themeId: ThemeId, isNight: Boolean, nightDimBoost: Boolean = false): ResolvedTheme {
        val accent = themeId.accentColor
        val onAccent = if (ColorUtils.calculateLuminance(accent) > 0.55) Color.parseColor("#0B0D12") else Color.WHITE
        return if (isNight) {
            ResolvedTheme(
                themeId = themeId,
                isNight = true,
                bg = if (nightDimBoost) Color.parseColor("#020305") else Color.parseColor("#050608"),
                surface = if (nightDimBoost) Color.parseColor("#0A0D12") else Color.parseColor("#0E1117"),
                surfaceElevated = Color.parseColor("#161C27"),
                border = Color.parseColor("#232A38"),
                borderAccent = ColorUtils.setAlphaComponent(accent, 145),
                textPrimary = Color.parseColor("#F5F7FA"),
                textSecondary = Color.parseColor("#9AA6B8"),
                accent = accent,
                accentGlow = themeId.accentGlowColor,
                accentSoft = themeId.accentSoftDarkColor,
                ok = Color.parseColor("#10B981"),
                warn = Color.parseColor("#F59E0B"),
                danger = Color.parseColor("#EF4444"),
                onAccent = onAccent
            )
        } else {
            ResolvedTheme(
                themeId = themeId,
                isNight = false,
                bg = Color.parseColor("#EDF1F7"),
                surface = Color.parseColor("#FFFFFF"),
                surfaceElevated = Color.parseColor("#E3E8F0"),
                border = Color.parseColor("#CBD5E1"),
                borderAccent = ColorUtils.setAlphaComponent(accent, 180),
                textPrimary = Color.parseColor("#0F172A"),
                textSecondary = Color.parseColor("#475569"),
                accent = accent,
                accentGlow = themeId.accentGlowColor,
                accentSoft = themeId.accentSoftLightColor,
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
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(rippleColor, 72)),
            content,
            mask
        )
    }

    fun styleSeekBar(bar: SeekBar, theme: ResolvedTheme) {
        val tint = ColorStateList.valueOf(theme.accent)
        bar.progressTintList = tint
        bar.thumbTintList = tint
        bar.progressBackgroundTintList = ColorStateList.valueOf(theme.border)
    }

    fun styleIcon(iv: ImageView, color: Int) {
        iv.imageTintList = ColorStateList.valueOf(color)
    }

    fun styleChip(tv: TextView, selected: Boolean, theme: ResolvedTheme, radiusPx: Float = 24f) {
        val fill = if (selected) theme.accent else theme.surfaceElevated
        val stroke = if (selected) theme.accentGlow else theme.border
        val fg = if (selected) theme.onAccent else theme.textPrimary
        tv.background = rippleButton(fill, theme.accentGlow, stroke, 2, radiusPx)
        tv.setTextColor(fg)
    }

    /**
     * Generates a hardware-accelerated ColorMatrixColorFilter that converts standard
     * light OpenStreetMap tiles into a sleek dark/day cockpit map tinted with the active theme.
     */
    fun createMapTileFilter(theme: ResolvedTheme): ColorMatrixColorFilter {
        val rA = Color.red(theme.accent) / 255f
        val gA = Color.green(theme.accent) / 255f
        val bA = Color.blue(theme.accent) / 255f

        val matrix = if (theme.isNight) {
            // Invert OSM light map -> obsidian dark slate with subtle active-theme warmth/coolness
            val baseR = -0.82f + (rA - 0.5f) * 0.08f
            val baseG = -0.84f + (gA - 0.5f) * 0.08f
            val baseB = -0.78f + (bA - 0.5f) * 0.10f
            ColorMatrix(
                floatArrayOf(
                    baseR, 0f, 0f, 0f, 224f + rA * 10f,
                    0f, baseG, 0f, 0f, 228f + gA * 8f,
                    0f, 0f, baseB, 0f, 232f + bA * 14f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        } else {
            // Crisp clean muted day map slightly tinted with accent
            ColorMatrix(
                floatArrayOf(
                    0.95f, 0f, 0f, 0f, rA * 6f,
                    0f, 0.96f, 0f, 0f, gA * 5f,
                    0f, 0f, 0.98f, 0f, bA * 7f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }
        return ColorMatrixColorFilter(matrix)
    }
}
