package com.yashit.drivedeck.ui

import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.ui.views.BadgeEmblemView
import com.yashit.drivedeck.ui.views.CarStudioView

/** Standalone Goodbye preview / key-off screen. */
class GoodbyeActivity : AppCompatActivity() {
    private var controller: WelcomeOverlayController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UiHelpers.applyImmersiveMode(this)
        val app = DriveDeckApp.instance
        val theme = ThemeManager.resolve(app.prefs, headlightsOn = true)

        val root = FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
        }
        val car = CarStudioView(this)
        val badge = BadgeEmblemView(this).apply { visibility = View.GONE }
        val textGroup = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }
        val titleTv = TextView(this).apply {
            textSize = 26f
            setTextColor(0xFFF5F7FA.toInt())
            paint.isFakeBoldText = true
        }
        val subTv = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF9AA6B8.toInt())
        }
        val noticeTv = TextView(this).apply { visibility = View.GONE }
        textGroup.addView(titleTv)
        textGroup.addView(subTv)

        root.addView(car, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ).apply { setMargins(UiHelpers.dp(this@GoodbyeActivity, 60), UiHelpers.dp(this@GoodbyeActivity, 32), UiHelpers.dp(this@GoodbyeActivity, 60), UiHelpers.dp(this@GoodbyeActivity, 64)) })
        root.addView(badge)
        root.addView(textGroup, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
            bottomMargin = UiHelpers.dp(this@GoodbyeActivity, 36)
        })
        root.addView(noticeTv)
        setContentView(root)

        val hold = intent.getBooleanExtra("hold", false)
        controller = WelcomeOverlayController(app, root, badge, car, textGroup, titleTv, subTv, noticeTv)
        controller?.playGoodbye(theme.accent, playAudio = !hold, holdForScreenshot = hold) {
            finish()
        }
    }

    override fun onDestroy() {
        controller?.cancelAll()
        super.onDestroy()
    }
}
