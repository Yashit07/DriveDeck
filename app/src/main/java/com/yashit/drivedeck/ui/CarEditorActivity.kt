package com.yashit.drivedeck.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.MediaFileProcessor
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.data.CarBodyStyle
import com.yashit.drivedeck.data.CarPaintColor
import com.yashit.drivedeck.data.PhotoEditConfig
import com.yashit.drivedeck.data.RimStyle
import com.yashit.drivedeck.ui.views.CarStudioView

/**
 * Car Picture Studio & Photo Tools:
 *  - Built-in library (5 body styles incl. XUV300-style Compact SUV) with paint, rim finish & plate text.
 *  - Own studio photo import (storage/USB) + one-time local-network QR upload.
 *  - Photo tools: zoom/pan, brightness/contrast, darken/blur edges, studio floor reflection.
 *  - Tap-to-place headlight & indicator glow points directly on the picture.
 *  - Copyable studio-shot AI prompt.
 */
class CarEditorActivity : AppCompatActivity() {

    private lateinit var app: DriveDeckApp
    private lateinit var theme: ResolvedTheme
    private lateinit var carPreview: CarStudioView
    private lateinit var tvModeHint: TextView
    private var previewLightsOn = false
    private var activeTab = 0 // 0=Library, 1=Photo Tools, 2=Glow Points

    private lateinit var controlsContainer: LinearLayout
    private lateinit var tabLibrary: TextView
    private lateinit var tabPhoto: TextView
    private lateinit var tabGlow: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = DriveDeckApp.instance
        theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        buildUi()
        UiHelpers.applyImmersiveMode(this)
        syncPreview()
        renderTab()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bg)
            val p = UiHelpers.dp(this@CarEditorActivity, 14)
            setPadding(p, UiHelpers.dp(this@CarEditorActivity, 10), p, p)
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnBack = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            val pad = UiHelpers.dp(this@CarEditorActivity, 12)
            setPadding(pad, pad, pad, pad)
            ThemeManager.styleIcon(this, theme.textPrimary)
            background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@CarEditorActivity, 16).toFloat())
            setOnClickListener { finish() }
        }
        topBar.addView(btnBack, LinearLayout.LayoutParams(UiHelpers.dp(this, 48), UiHelpers.dp(this, 48)))

        topBar.addView(TextView(this).apply {
            text = "CAR STUDIO & PHOTO TOOLS"
            textSize = 17f; paint.isFakeBoldText = true; letterSpacing = 0.06f; setTextColor(theme.textPrimary)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = UiHelpers.dp(this@CarEditorActivity, 12)
        })

        val btnTestLights = makeActionBtn("Lights: OFF") {
            previewLightsOn = !previewLightsOn
            (it as TextView).text = if (previewLightsOn) "Lights: ON" else "Lights: OFF"
            carPreview.setHeadlightsOn(previewLightsOn)
        }
        val btnImport = makeActionBtn("Import USB/File") { launchPhotoPicker() }
        val btnQr = makeActionBtn("QR Upload") {
            startActivityForResult(Intent(this, QrUploadActivity::class.java), REQ_QR)
        }
        listOf(btnTestLights, btnImport, btnQr).forEach { b ->
            topBar.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(this, 42)).apply {
                marginStart = UiHelpers.dp(this@CarEditorActivity, 8)
            })
        }
        root.addView(topBar)

        // Split Body: Left Live Car Preview, Right Tabbed Controls
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiHelpers.dp(this@CarEditorActivity, 10), 0, 0)
        }

        val leftCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.roundedCard(Color.parseColor("#030406"), theme.borderAccent, 1, UiHelpers.dp(this@CarEditorActivity, 20).toFloat())
            setPadding(UiHelpers.dp(this@CarEditorActivity, 8), UiHelpers.dp(this@CarEditorActivity, 8), UiHelpers.dp(this@CarEditorActivity, 8), UiHelpers.dp(this@CarEditorActivity, 8))
        }
        carPreview = CarStudioView(this).apply {
            onGlowPointTapped = { target, pt ->
                val cfg = app.prefs.photoEditConfig
                app.prefs.photoEditConfig = when (target) {
                    "lh" -> cfg.copy(leftHeadlight = pt)
                    "rh" -> cfg.copy(rightHeadlight = pt)
                    "li" -> cfg.copy(leftIndicator = pt)
                    "ri" -> cfg.copy(rightIndicator = pt)
                    else -> cfg
                }
                tvModeHint.text = "Saved $target glow point (${String.format("%.2f, %.2f", pt.x, pt.y)})"
            }
        }
        tvModeHint = TextView(this).apply {
            text = "Live studio preview • tap Glow Points tab to place headlights"
            textSize = 11f; gravity = Gravity.CENTER; setTextColor(theme.textSecondary)
            setPadding(0, UiHelpers.dp(this@CarEditorActivity, 4), 0, UiHelpers.dp(this@CarEditorActivity, 4))
        }
        leftCard.addView(carPreview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        leftCard.addView(tvModeHint)
        body.addView(leftCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.25f))

        // Right Control Column
        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@CarEditorActivity, 20).toFloat())
            val p = UiHelpers.dp(this@CarEditorActivity, 12)
            setPadding(p, p, p, p)
        }
        val tabsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabLibrary = makeTabChip("Built-in Car", 0)
        tabPhoto = makeTabChip("Photo Tools", 1)
        tabGlow = makeTabChip("Glow Points", 2)
        listOf(tabLibrary, tabPhoto, tabGlow).forEachIndexed { idx, t ->
            tabsRow.addView(t, LinearLayout.LayoutParams(0, UiHelpers.dp(this, 40), 1f).apply {
                if (idx > 0) marginStart = UiHelpers.dp(this@CarEditorActivity, 6)
            })
        }
        rightCol.addView(tabsRow)

        val scroll = ScrollView(this).apply { setPadding(0, UiHelpers.dp(this@CarEditorActivity, 10), 0, 0) }
        controlsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(controlsContainer)
        rightCol.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        body.addView(rightCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
            marginStart = UiHelpers.dp(this@CarEditorActivity, 12)
        })
        root.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun makeActionBtn(label: String, onClick: (View) -> Unit): TextView = TextView(this).apply {
        text = label; textSize = 12f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
        setTextColor(theme.textPrimary)
        setPadding(UiHelpers.dp(this@CarEditorActivity, 12), 0, UiHelpers.dp(this@CarEditorActivity, 12), 0)
        background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@CarEditorActivity, 14).toFloat())
        setOnClickListener(onClick)
    }

    private fun makeTabChip(label: String, idx: Int): TextView = TextView(this).apply {
        text = label; textSize = 12f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
        setOnClickListener {
            activeTab = idx
            carPreview.calibrationTarget = if (idx == 2) "lh" else null
            if (idx == 2) { previewLightsOn = true; carPreview.setHeadlightsOn(true) }
            renderTab()
        }
    }

    private fun syncPreview() {
        val prefs = app.prefs
        carPreview.accentColor = theme.accent
        carPreview.isNightSurface = true
        carPreview.bodyStyle = prefs.carBodyStyle
        carPreview.paintColor = prefs.carPaintColor
        carPreview.rimStyle = prefs.rimStyle
        carPreview.plateText = prefs.plateText
        carPreview.useCustomPhoto = prefs.useCustomCarPhoto
        carPreview.editConfig = prefs.photoEditConfig
        carPreview.setCustomPhotoPath(prefs.customCarPhotoPath)
    }

    private fun renderTab() {
        ThemeManager.styleChip(tabLibrary, activeTab == 0, theme, UiHelpers.dp(this, 12).toFloat())
        ThemeManager.styleChip(tabPhoto, activeTab == 1, theme, UiHelpers.dp(this, 12).toFloat())
        ThemeManager.styleChip(tabGlow, activeTab == 2, theme, UiHelpers.dp(this, 12).toFloat())
        controlsContainer.removeAllViews()

        when (activeTab) {
            0 -> renderLibraryTab()
            1 -> renderPhotoToolsTab()
            2 -> renderGlowTab()
        }
    }

    private fun renderLibraryTab() {
        val prefs = app.prefs
        addSectionTitle("Source")
        addChipRow(listOf(
            "Built-in Illustration" to !prefs.useCustomCarPhoto,
            "My Imported Photo" to prefs.useCustomCarPhoto
        )) { idx ->
            if (idx == 1 && prefs.customCarPhotoPath.isNullOrBlank()) {
                Toast.makeText(this, "Import a photo or use QR Upload first.", Toast.LENGTH_SHORT).show()
            } else {
                prefs.useCustomCarPhoto = idx == 1
                syncPreview(); renderTab()
            }
        }

        addSectionTitle("Body Style (Original Generic)")
        CarBodyStyle.values().forEach { style ->
            val btn = TextView(this).apply {
                text = "${style.label} — ${style.subtitle}"
                textSize = 12f
                setPadding(UiHelpers.dp(this@CarEditorActivity, 12), UiHelpers.dp(this@CarEditorActivity, 9), UiHelpers.dp(this@CarEditorActivity, 12), UiHelpers.dp(this@CarEditorActivity, 9))
                ThemeManager.styleChip(this, prefs.carBodyStyle == style, theme, UiHelpers.dp(this@CarEditorActivity, 12).toFloat())
                setOnClickListener {
                    prefs.carBodyStyle = style
                    prefs.useCustomCarPhoto = false
                    syncPreview(); renderTab()
                }
            }
            controlsContainer.addView(btn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiHelpers.dp(this@CarEditorActivity, 5)
            })
        }

        addSectionTitle("Paint Colour")
        val paintNames = CarPaintColor.values()
        for (chunk in paintNames.toList().chunked(2)) {
            addChipRow(chunk.map { it.label to (prefs.carPaintColor == it) }) { i ->
                prefs.carPaintColor = chunk[i]
                syncPreview(); renderTab()
            }
        }

        addSectionTitle("Rim Finish")
        val rims = RimStyle.values()
        for (chunk in rims.toList().chunked(2)) {
            addChipRow(chunk.map { it.label to (prefs.rimStyle == it) }) { i ->
                prefs.rimStyle = chunk[i]
                syncPreview(); renderTab()
            }
        }

        addSectionTitle("Front Plate Text")
        val plateEt = EditText(this).apply {
            setText(prefs.plateText)
            hint = "e.g. XUV 300"
            setTextColor(theme.textPrimary); setHintTextColor(theme.textSecondary)
            setPadding(UiHelpers.dp(this@CarEditorActivity, 12), UiHelpers.dp(this@CarEditorActivity, 8), UiHelpers.dp(this@CarEditorActivity, 12), UiHelpers.dp(this@CarEditorActivity, 8))
            background = ThemeManager.roundedCard(theme.surfaceElevated, theme.border, 1, UiHelpers.dp(this@CarEditorActivity, 12).toFloat())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    prefs.plateText = s?.toString() ?: ""
                    carPreview.plateText = prefs.plateText
                }
            })
        }
        controlsContainer.addView(plateEt)

        // Copyable studio-shot AI prompt
        addSectionTitle("Studio Photo Prompt (Copyable)")
        val promptBox = TextView(this).apply {
            text = getString(R.string.studio_prompt_text)
            textSize = 11f; setTextColor(theme.textSecondary)
            setPadding(UiHelpers.dp(this@CarEditorActivity, 10), UiHelpers.dp(this@CarEditorActivity, 10), UiHelpers.dp(this@CarEditorActivity, 10), UiHelpers.dp(this@CarEditorActivity, 10))
            background = ThemeManager.roundedCard(theme.surfaceElevated, theme.border, 1, UiHelpers.dp(this@CarEditorActivity, 12).toFloat())
        }
        controlsContainer.addView(promptBox)
        val btnCopy = TextView(this).apply {
            text = "Copy Studio-Shot Prompt"
            textSize = 12f; paint.isFakeBoldText = true; gravity = Gravity.CENTER; setTextColor(theme.onAccent)
            minHeight = UiHelpers.dp(this@CarEditorActivity, 42)
            background = ThemeManager.rippleButton(theme.accent, theme.accentGlow, Color.TRANSPARENT, 0, UiHelpers.dp(this@CarEditorActivity, 12).toFloat())
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Studio Prompt", getString(R.string.studio_prompt_text)))
                Toast.makeText(this@CarEditorActivity, "Prompt copied to clipboard!", Toast.LENGTH_SHORT).show()
            }
        }
        controlsContainer.addView(btnCopy, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiHelpers.dp(this, 42)).apply {
            topMargin = UiHelpers.dp(this@CarEditorActivity, 6)
        })
    }

    private fun renderPhotoToolsTab() {
        val cfg = app.prefs.photoEditConfig
        addSlider("Zoom", (cfg.zoom * 100).toInt(), 60, 220) { v ->
            updateCfg { it.copy(zoom = v / 100f) }
        }
        addSlider("Pan Left / Right", ((cfg.panX + 0.5f) * 100).toInt(), 0, 100) { v ->
            updateCfg { it.copy(panX = (v / 100f) - 0.5f) }
        }
        addSlider("Pan Up / Down", ((cfg.panY + 0.5f) * 100).toInt(), 0, 100) { v ->
            updateCfg { it.copy(panY = (v / 100f) - 0.5f) }
        }
        addSlider("Brightness", (cfg.brightness + 100).toInt(), 0, 200) { v ->
            updateCfg { it.copy(brightness = (v - 100).toFloat()) }
        }
        addSlider("Contrast", (cfg.contrast * 100).toInt(), 50, 180) { v ->
            updateCfg { it.copy(contrast = v / 100f) }
        }
        addSlider("Darken Background", (cfg.bgDarken * 100).toInt(), 0, 100) { v ->
            updateCfg { it.copy(bgDarken = v / 100f) }
        }
        addSlider("Soft Edge / Blur Feather", (cfg.bgBlurEdge * 100).toInt(), 0, 100) { v ->
            updateCfg { it.copy(bgBlurEdge = v / 100f) }
        }
        addSlider("Studio Floor Reflection", (cfg.floorReflection * 100).toInt(), 0, 100) { v ->
            updateCfg { it.copy(floorReflection = v / 100f) }
        }

        val btnReset = makeActionBtn("Reset Photo Adjustments") {
            app.prefs.photoEditConfig = PhotoEditConfig()
            syncPreview(); renderTab()
        }
        controlsContainer.addView(btnReset, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiHelpers.dp(this, 42)).apply {
            topMargin = UiHelpers.dp(this@CarEditorActivity, 10)
        })
    }

    private fun renderGlowTab() {
        controlsContainer.addView(TextView(this).apply {
            text = "Pick a point below, then tap directly on the car picture to place the light beam/glow:"
            textSize = 12f; setTextColor(theme.textSecondary)
            setPadding(0, 0, 0, UiHelpers.dp(this@CarEditorActivity, 8))
        })
        val targets = listOf(
            "lh" to "Left Headlight",
            "rh" to "Right Headlight",
            "li" to "Left Indicator (amber)",
            "ri" to "Right Indicator (amber)"
        )
        targets.forEach { (key, label) ->
            val btn = TextView(this).apply {
                text = "Tap to place: $label"
                textSize = 13f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
                minHeight = UiHelpers.dp(this@CarEditorActivity, 44)
                ThemeManager.styleChip(this, carPreview.calibrationTarget == key, theme, UiHelpers.dp(this@CarEditorActivity, 12).toFloat())
                setOnClickListener {
                    carPreview.calibrationTarget = key
                    val isInd = key.endsWith("i")
                    carPreview.leftBlinkerOn = key == "li"
                    carPreview.rightBlinkerOn = key == "ri"
                    if (!isInd) carPreview.setHeadlightsOn(true)
                    tvModeHint.text = "Tap the car photo to place $label"
                    renderTab()
                }
            }
            controlsContainer.addView(btn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiHelpers.dp(this, 44)).apply {
                bottomMargin = UiHelpers.dp(this@CarEditorActivity, 8)
            })
        }
        val btnDone = makeActionBtn("Finish Placement (Hide Crosshairs)") {
            carPreview.calibrationTarget = null
            carPreview.leftBlinkerOn = false
            carPreview.rightBlinkerOn = false
            tvModeHint.text = "Saved glow points."
            renderTab()
        }
        controlsContainer.addView(btnDone, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiHelpers.dp(this, 44)).apply {
            topMargin = UiHelpers.dp(this@CarEditorActivity, 6)
        })
    }

    private fun updateCfg(fn: (PhotoEditConfig) -> PhotoEditConfig) {
        val next = fn(app.prefs.photoEditConfig)
        app.prefs.photoEditConfig = next
        carPreview.editConfig = next
    }

    private fun addSectionTitle(text: String) {
        controlsContainer.addView(TextView(this).apply {
            this.text = text.uppercase()
            textSize = 10.5f; letterSpacing = 0.10f; paint.isFakeBoldText = true; setTextColor(theme.accentGlow)
            setPadding(0, UiHelpers.dp(this@CarEditorActivity, 10), 0, UiHelpers.dp(this@CarEditorActivity, 4))
        })
    }

    private fun addChipRow(items: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEachIndexed { idx, (label, sel) ->
            val chip = TextView(this).apply {
                text = label; textSize = 11.5f; gravity = Gravity.CENTER; maxLines = 1
                minHeight = UiHelpers.dp(this@CarEditorActivity, 38)
                ThemeManager.styleChip(this, sel, theme, UiHelpers.dp(this@CarEditorActivity, 12).toFloat())
                setOnClickListener { onPick(idx) }
            }
            row.addView(chip, LinearLayout.LayoutParams(0, UiHelpers.dp(this, 38), 1f).apply {
                if (idx > 0) marginStart = UiHelpers.dp(this@CarEditorActivity, 6)
            })
        }
        controlsContainer.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = UiHelpers.dp(this@CarEditorActivity, 6)
        })
    }

    private fun addSlider(label: String, cur: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
        controlsContainer.addView(TextView(this).apply {
            text = label; textSize = 11.5f; setTextColor(theme.textSecondary)
            setPadding(0, UiHelpers.dp(this@CarEditorActivity, 6), 0, 0)
        })
        controlsContainer.addView(SeekBar(this).apply {
            this.max = max - min
            progress = (cur - min).coerceIn(0, max - min)
            ThemeManager.styleSeekBar(this, theme)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) onChange(p + min)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
    }

    private fun launchPhotoPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        runCatching { startActivityForResult(intent, REQ_PICK_PHOTO) }
            .onFailure { Toast.makeText(this, "No file picker available.", Toast.LENGTH_SHORT).show() }
    }

    @Deprecated("API 30 compat")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK) return
        when (requestCode) {
            REQ_PICK_PHOTO -> {
                val uri: Uri = data?.data ?: return
                val file = MediaFileProcessor.importImageFromUri(this, uri, "car_photo")
                if (file != null) {
                    app.prefs.customCarPhotoPath = file.absolutePath
                    app.prefs.useCustomCarPhoto = true
                    syncPreview(); renderTab()
                    Toast.makeText(this, "Studio photo imported!", Toast.LENGTH_SHORT).show()
                } else {
                    UiHelpers.showStyledInfo(this, theme, "Could Not Read Photo", "File appears corrupt or unsupported. Built-in car illustration remains active.")
                }
            }
            REQ_QR -> {
                syncPreview(); renderTab()
            }
        }
    }

    companion object {
        private const val REQ_PICK_PHOTO = 5101
        private const val REQ_QR = 5102
    }
}
