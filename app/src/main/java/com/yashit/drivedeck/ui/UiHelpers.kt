package com.yashit.drivedeck.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager

object UiHelpers {

    fun dp(ctx: Context, value: Int): Int =
        (value * ctx.resources.displayMetrics.density).toInt()

    fun applyImmersiveMode(activity: Activity) {
        val window = activity.window ?: return
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val decor = window.peekDecorView() ?: return
        decor.post {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    window.setDecorFitsSystemWindows(false)
                    window.insetsController?.let { ctrl ->
                        ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                        ctrl.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    }
                } else {
                    @Suppress("DEPRECATION")
                    window.decorView.systemUiVisibility = (
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            or View.SYSTEM_UI_FLAG_FULLSCREEN
                            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        )
                }
            }
        }
    }

    fun applyWindowDim(activity: Activity, level: Float) {
        val lp = activity.window.attributes
        lp.screenBrightness = level.coerceIn(0.20f, 1.0f)
        activity.window.attributes = lp
    }

    fun iconResForKey(key: String): Int = when (key) {
        "ic_compass" -> R.drawable.ic_compass
        "ic_nav" -> R.drawable.ic_nav
        "ic_music" -> R.drawable.ic_music
        "ic_phone" -> R.drawable.ic_phone
        "ic_apps" -> R.drawable.ic_apps
        "ic_settings" -> R.drawable.ic_settings
        "ic_brightness" -> R.drawable.ic_brightness
        "ic_engine" -> R.drawable.ic_engine
        "ic_diag" -> R.drawable.ic_diag
        "ic_car" -> R.drawable.ic_car
        "ic_home" -> R.drawable.ic_home
        "ic_light" -> R.drawable.ic_light
        "ic_qr" -> R.drawable.ic_qr
        "ic_carplay" -> R.drawable.ic_carplay
        "ic_android_auto" -> R.drawable.ic_android_auto
        "ic_clock" -> R.drawable.ic_clock
        "ic_calendar" -> R.drawable.ic_calendar
        "ic_temp" -> R.drawable.ic_temp
        else -> R.drawable.ic_apps
    }

    /**
     * Reusable visual app picker listing installed launchable apps (real icon + name),
     * plus optional DriveDeck built-in / action items at the top.
     * Used for EVERY long-press assignment on Home and EVERY button/app row in Settings.
     */
    fun showAppPickerDialog(
        activity: Activity,
        theme: ResolvedTheme,
        title: String,
        subtitle: String? = null,
        extraOptions: List<Pair<String, Int>> = emptyList(),
        onExtraPicked: ((Int) -> Unit)? = null,
        onAppPicked: (com.yashit.drivedeck.data.AppEntry) -> Unit
    ) {
        val app = DriveDeckApp.instance
        val installed = app.apps.loadLaunchableApps(includeHidden = true)

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(activity, 20)
            setPadding(p, p, p, dp(activity, 14))
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, dp(activity, 22).toFloat())
        }
        container.addView(TextView(activity).apply {
            text = title
            textSize = 18f
            paint.isFakeBoldText = true
            setTextColor(theme.textPrimary)
        })
        if (!subtitle.isNullOrBlank()) {
            container.addView(TextView(activity).apply {
                text = subtitle
                textSize = 12f
                setTextColor(theme.textSecondary)
                setPadding(0, dp(activity, 3), 0, dp(activity, 10))
            })
        } else {
            container.addView(View(activity), LinearLayout.LayoutParams(1, dp(activity, 10)))
        }

        val listScroll = android.widget.ScrollView(activity)
        val listCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        listScroll.addView(listCol)

        val dialog = AlertDialog.Builder(activity, R.style.Theme_DriveDeck_Dialog)
            .setView(container)
            .create()

        // Extra built-in / reset actions at top
        extraOptions.forEachIndexed { idx, (label, iconRes) ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(activity, 52)
                setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 12), dp(activity, 6))
                background = ThemeManager.rippleButton(theme.surfaceElevated, theme.accentGlow, theme.border, 1, dp(activity, 14).toFloat())
                setOnClickListener {
                    dialog.dismiss()
                    onExtraPicked?.invoke(idx)
                }
            }
            val iv = android.widget.ImageView(activity).apply {
                setImageResource(iconRes)
                ThemeManager.styleIcon(this, theme.accentGlow)
            }
            row.addView(iv, LinearLayout.LayoutParams(dp(activity, 26), dp(activity, 26)).apply {
                marginEnd = dp(activity, 14)
            })
            row.addView(TextView(activity).apply {
                text = label
                textSize = 14f
                paint.isFakeBoldText = true
                setTextColor(theme.textPrimary)
            })
            listCol.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(activity, 6)
            })
        }

        if (installed.isEmpty()) {
            listCol.addView(TextView(activity).apply {
                text = "No other launchable apps found on this device."
                textSize = 13f
                setTextColor(theme.textSecondary)
                setPadding(dp(activity, 8), dp(activity, 12), dp(activity, 8), dp(activity, 12))
            })
        } else {
            if (extraOptions.isNotEmpty()) {
                listCol.addView(TextView(activity).apply {
                    text = "INSTALLED APPS"
                    textSize = 10.5f
                    letterSpacing = 0.10f
                    paint.isFakeBoldText = true
                    setTextColor(theme.textSecondary)
                    setPadding(dp(activity, 4), dp(activity, 8), 0, dp(activity, 6))
                })
            }
            installed.forEach { entry ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(activity, 52)
                    setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 12), dp(activity, 6))
                    background = ThemeManager.rippleButton(Color.TRANSPARENT, theme.accentGlow, theme.border, 1, dp(activity, 14).toFloat())
                    setOnClickListener {
                        dialog.dismiss()
                        onAppPicked(entry)
                    }
                }
                val iv = android.widget.ImageView(activity).apply {
                    val icon = app.apps.getAppIcon(entry.packageName, entry.activityName)
                    if (icon != null) setImageDrawable(icon) else setImageResource(R.drawable.ic_apps)
                }
                row.addView(iv, LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 32)).apply {
                    marginEnd = dp(activity, 14)
                })
                row.addView(TextView(activity).apply {
                    text = entry.label
                    textSize = 14.5f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(theme.textPrimary)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                listCol.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(activity, 6)
                })
            }
        }

        val maxH = (activity.resources.displayMetrics.heightPixels * 0.62f).toInt()
        container.addView(listScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxH))

        val closeBtn = TextView(activity).apply {
            text = "Cancel"
            textSize = 14f
            gravity = Gravity.CENTER
            minHeight = dp(activity, 46)
            setTextColor(theme.textSecondary)
            setOnClickListener { dialog.dismiss() }
        }
        container.addView(closeBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, 46)).apply {
            topMargin = dp(activity, 6)
        })
        dialog.show()
    }

    /**
     * Driving Lock guard: while GPS speed shows driving (> 5 km/h), deep settings/setup/editing
     * sit behind a clear parked confirmation dialog. Home / Music / Nav / Phone stay glanceable.
     */
    fun guardParkedAction(
        activity: Activity,
        theme: ResolvedTheme,
        featureName: String,
        onProceed: () -> Unit
    ) {
        val app = DriveDeckApp.instance
        val gpsSpeed = app.locationWeather.currentSpeedKmh() ?: 0f
        val obdSpeed = (app.obd.snapshot.value.speedKmh ?: 0).toFloat()
        val movingSpeed = maxOf(gpsSpeed, obdSpeed)
        if (!app.prefs.drivingLockEnabled || movingSpeed < 5f) {
            onProceed()
            return
        }

        showStyledConfirm(
            activity = activity,
            theme = theme,
            title = "Driving Lock Active",
            message = "Speed currently reads ${movingSpeed.toInt()} km/h. Please park safely before opening $featureName.",
            positiveLabel = "I am parked",
            negativeLabel = "Stay on Home",
            onPositive = onProceed
        )
    }

    fun showStyledConfirm(
        activity: Activity,
        theme: ResolvedTheme,
        title: String,
        message: String,
        positiveLabel: String = "OK",
        negativeLabel: String? = "Cancel",
        onPositive: () -> Unit
    ) {
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(activity, 22)
            setPadding(p, p, p, dp(activity, 16))
            background = ThemeManager.roundedCard(theme.surface, theme.borderAccent, 2, dp(activity, 20).toFloat())
        }
        val titleTv = TextView(activity).apply {
            text = title
            textSize = 18f
            setTextColor(theme.textPrimary)
            paint.isFakeBoldText = true
        }
        val msgTv = TextView(activity).apply {
            text = message
            textSize = 14f
            setTextColor(theme.textSecondary)
            setPadding(0, dp(activity, 10), 0, dp(activity, 18))
            setLineSpacing(dp(activity, 3).toFloat(), 1f)
        }
        val btnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val dialog = AlertDialog.Builder(activity, R.style.Theme_DriveDeck_Dialog)
            .setView(container)
            .create()

        if (!negativeLabel.isNullOrBlank()) {
            val neg = TextView(activity).apply {
                text = negativeLabel
                textSize = 14f
                setTextColor(theme.textPrimary)
                gravity = Gravity.CENTER
                minHeight = dp(activity, 48)
                setPadding(dp(activity, 18), 0, dp(activity, 18), 0)
                background = ThemeManager.rippleButton(theme.surfaceElevated, theme.accent, theme.border, 1, dp(activity, 14).toFloat())
                setOnClickListener { dialog.dismiss() }
            }
            btnRow.addView(neg, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(activity, 48)
            ).apply { marginEnd = dp(activity, 10) })
        }

        val pos = TextView(activity).apply {
            text = positiveLabel
            textSize = 14f
            setTextColor(theme.onAccent)
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            minHeight = dp(activity, 48)
            setPadding(dp(activity, 20), 0, dp(activity, 20), 0)
            background = ThemeManager.rippleButton(theme.accent, theme.accentGlow, Color.TRANSPARENT, 0, dp(activity, 14).toFloat())
            setOnClickListener {
                dialog.dismiss()
                onPositive()
            }
        }
        btnRow.addView(pos, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(activity, 48)))

        container.addView(titleTv)
        container.addView(msgTv)
        container.addView(btnRow)
        dialog.show()
    }

    fun showStyledInfo(activity: Activity, theme: ResolvedTheme, title: String, message: String) {
        showStyledConfirm(activity, theme, title, message, "Got it", null) {}
    }

    fun formatDurationCompact(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        return if (h > 0) "${h}h ${m}m" else "${m} min"
    }

    fun formatMsClock(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        return String.format("%d:%02d", totalSec / 60, totalSec % 60)
    }
}
