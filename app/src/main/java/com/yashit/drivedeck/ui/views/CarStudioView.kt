package com.yashit.drivedeck.ui.views

import android.animation.ValueAnimator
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
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.ColorUtils
import com.yashit.drivedeck.core.MediaFileProcessor
import com.yashit.drivedeck.data.CarBodyStyle
import com.yashit.drivedeck.data.CarPaintColor
import com.yashit.drivedeck.data.GlowPoint
import com.yashit.drivedeck.data.PhotoEditConfig
import com.yashit.drivedeck.data.RimStyle

/**
 * Hero studio car renderer:
 *  - Original generic layered front three-quarter car illustrations (5 body styles incl. XUV300-style Compact SUV)
 *    with real-time paint colour, rim finish, license plate text, and studio floor reflection.
 *  - Seamless user studio photo mode with crop/zoom/pan, brightness/contrast, background vignette/feather, reflection.
 *  - Realistic animated headlight beam/glow overlays at customizable glow points.
 *  - Crisp amber indicator glow overlays (used only on Welcome/Goodbye/Demo or passive signal).
 *  - Optional tap-to-place calibration mode for setting headlight/indicator coordinates on a photo.
 */
class CarStudioView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var bodyStyle: CarBodyStyle = CarBodyStyle.COMPACT_SUV
        set(v) { field = v; invalidate() }
    var paintColor: CarPaintColor = CarPaintColor.OBSIDIAN_BLACK
        set(v) { field = v; invalidate() }
    var rimStyle: RimStyle = RimStyle.MACHINED_DUAL
        set(v) { field = v; invalidate() }
    var plateText: String = "XUV 300"
        set(v) { field = v; invalidate() }
    var accentColor: Int = Color.parseColor("#E5252A")
        set(v) { field = v; invalidate() }
    var isNightSurface: Boolean = true
        set(v) { field = v; invalidate() }

    var useCustomPhoto: Boolean = false
        set(v) { field = v; rebuildEditedPhoto(); invalidate() }
    var editConfig: PhotoEditConfig = PhotoEditConfig()
        set(v) { field = v; rebuildEditedPhoto(); invalidate() }

    private var rawCustomBitmap: Bitmap? = null
    private var editedCustomBitmap: Bitmap? = null
    private var customPhotoPathLoaded: String? = null

    private var headlightAlpha: Float = 0f
    private var headlightAnimator: ValueAnimator? = null
    var leftBlinkerOn: Boolean = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var rightBlinkerOn: Boolean = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var animateTransitions: Boolean = true

    // Calibration mode: "lh", "rh", "li", "ri" or null
    var calibrationTarget: String? = null
        set(v) { field = v; invalidate() }
    var onGlowPointTapped: ((target: String, point: GlowPoint) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val tmpPath = Path()
    private val tmpRect = RectF()

    fun setCustomPhotoPath(path: String?) {
        if (path == customPhotoPathLoaded && rawCustomBitmap != null) return
        customPhotoPathLoaded = path
        rawCustomBitmap?.recycle()
        rawCustomBitmap = null
        editedCustomBitmap?.recycle()
        editedCustomBitmap = null
        if (!path.isNullOrBlank()) {
            rawCustomBitmap = MediaFileProcessor.decodeScaledFile(path, 1280, 720)
            rebuildEditedPhoto()
        }
        invalidate()
    }

    fun setHeadlightsOn(on: Boolean, instant: Boolean = false) {
        val target = if (on) 1f else 0f
        if (!animateTransitions || instant) {
            headlightAnimator?.cancel()
            headlightAlpha = target
            invalidate()
            return
        }
        if (headlightAnimator?.isRunning == true) headlightAnimator?.cancel()
        if (kotlin.math.abs(headlightAlpha - target) < 0.01f) return
        headlightAnimator = ValueAnimator.ofFloat(headlightAlpha, target).apply {
            duration = if (on) 520L else 420L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                headlightAlpha = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun rebuildEditedPhoto() {
        val src = rawCustomBitmap ?: return
        editedCustomBitmap?.recycle()
        editedCustomBitmap = MediaFileProcessor.buildEditedCarBitmap(src, editConfig, 960, 540)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val target = calibrationTarget ?: return super.onTouchEvent(event)
        if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
            val nx = (event.x / width.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
            val ny = (event.y / height.coerceAtLeast(1)).coerceIn(0.10f, 0.90f)
            val pt = GlowPoint(nx, ny)
            editConfig = when (target) {
                "lh" -> editConfig.copy(leftHeadlight = pt)
                "rh" -> editConfig.copy(rightHeadlight = pt)
                "li" -> editConfig.copy(leftIndicator = pt)
                "ri" -> editConfig.copy(rightIndicator = pt)
                else -> editConfig
            }
            onGlowPointTapped?.invoke(target, pt)
            invalidate()
            return true
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 4f || h <= 4f) return

        // 1. Subtle studio ambient radial glow behind car tinted by active colour theme
        val studioGlowAlpha = if (isNightSurface) 62 else 28
        paint.shader = RadialGradient(
            w * 0.50f, h * 0.56f, w * 0.46f,
            intArrayOf(
                ColorUtils.setAlphaComponent(accentColor, studioGlowAlpha),
                ColorUtils.setAlphaComponent(accentColor, studioGlowAlpha / 4),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        // 2. Floor sheen horizon line
        val floorY = h * 0.78f
        paint.shader = LinearGradient(
            0f, floorY - h * 0.04f, 0f, h,
            intArrayOf(
                Color.TRANSPARENT,
                ColorUtils.setAlphaComponent(if (isNightSurface) Color.WHITE else Color.BLACK, 18),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.25f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(w * 0.04f, floorY - h * 0.04f, w * 0.96f, h, paint)
        paint.shader = null

        val edited = if (useCustomPhoto) editedCustomBitmap else null
        if (edited != null) {
            drawCustomPhotoCar(canvas, edited, w, h)
        } else {
            drawBuiltInCar(canvas, w, h)
        }

        // 3. Headlight volumetric beam + crisp core glow overlays
        val lhPt = if (edited != null) editConfig.leftHeadlight else defaultLeftHeadlight(bodyStyle)
        val rhPt = if (edited != null) editConfig.rightHeadlight else defaultRightHeadlight(bodyStyle)
        val liPt = if (edited != null) editConfig.leftIndicator else defaultLeftIndicator(bodyStyle)
        val riPt = if (edited != null) editConfig.rightIndicator else defaultRightIndicator(bodyStyle)

        if (headlightAlpha > 0.01f) {
            drawHeadlightBeam(canvas, lhPt.x * w, lhPt.y * h, w, h, headlightAlpha, isNear = true)
            drawHeadlightBeam(canvas, rhPt.x * w, rhPt.y * h, w, h, headlightAlpha, isNear = false)
        }

        // 4. Amber indicator glow overlays (Welcome / Goodbye / Demo toggle / passive signal)
        if (leftBlinkerOn) {
            drawIndicatorGlow(canvas, liPt.x * w, liPt.y * h, w * 0.055f)
        }
        if (rightBlinkerOn) {
            drawIndicatorGlow(canvas, riPt.x * w, riPt.y * h, w * 0.046f)
        }

        // 5. Calibration crosshair guides when user is tapping headlight/indicator positions
        if (calibrationTarget != null) {
            drawCalibrationMarker(canvas, lhPt.x * w, lhPt.y * h, "L HL", calibrationTarget == "lh", Color.WHITE)
            drawCalibrationMarker(canvas, rhPt.x * w, rhPt.y * h, "R HL", calibrationTarget == "rh", Color.WHITE)
            drawCalibrationMarker(canvas, liPt.x * w, liPt.y * h, "L IND", calibrationTarget == "li", Color.parseColor("#FF9F1C"))
            drawCalibrationMarker(canvas, riPt.x * w, riPt.y * h, "R IND", calibrationTarget == "ri", Color.parseColor("#FF9F1C"))
        }
    }

    private fun drawCustomPhotoCar(canvas: Canvas, bmp: Bitmap, w: Float, h: Float) {
        val scale = minOf(w / bmp.width, h / bmp.height)
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        val left = (w - dw) / 2f
        val top = (h - dh) / 2f
        tmpRect.set(left, top, left + dw, top + dh)

        // Floor reflection underneath custom photo
        if (editConfig.floorReflection > 0.02f) {
            canvas.save()
            val reflY = top + dh * 0.90f
            canvas.translate(0f, reflY * 2f)
            canvas.scale(1f, -0.35f)
            paint.alpha = (editConfig.floorReflection * 85).toInt().coerceIn(0, 120)
            canvas.drawBitmap(bmp, null, tmpRect, paint)
            paint.alpha = 255
            canvas.restore()
            // Soft bottom fade over reflection
            paint.shader = LinearGradient(
                0f, reflY, 0f, h,
                intArrayOf(Color.TRANSPARENT, if (isNightSurface) Color.parseColor("#050608") else Color.parseColor("#EDF1F7")),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, reflY, w, h, paint)
            paint.shader = null
        }
        canvas.drawBitmap(bmp, null, tmpRect, paint)
    }

    /**
     * Draws an original, sculpted front three-quarter car studio illustration on a clean studio floor.
     * Coordinates are normalized inside a centered 16:9 viewport box so it looks razor-sharp at 1024x600,
     * 1280x720, and 1920x720.
     */
    private fun drawBuiltInCar(canvas: Canvas, viewW: Float, viewH: Float) {
        val boxW = minOf(viewW * 0.94f, viewH * 1.85f)
        val boxH = boxW * 0.52f
        val ox = (viewW - boxW) / 2f
        val oy = (viewH - boxH) / 2f + viewH * 0.02f

        fun px(nx: Float) = ox + nx * boxW
        fun py(ny: Float) = oy + ny * boxH

        // Contact ground shadow
        paint.shader = RadialGradient(
            px(0.50f), py(0.84f), boxW * 0.44f,
            intArrayOf(Color.argb(if (isNightSurface) 220 else 110, 0, 0, 0), Color.TRANSPARENT),
            floatArrayOf(0.35f, 1f),
            Shader.TileMode.CLAMP
        )
        tmpRect.set(px(0.05f), py(0.74f), px(0.95f), py(0.96f))
        canvas.drawOval(tmpRect, paint)
        paint.shader = null

        // Subtle studio floor reflection tint
        if (editConfig.floorReflection > 0.02f) {
            val refAlpha = (editConfig.floorReflection * 58).toInt()
            paint.shader = LinearGradient(
                0f, py(0.80f), 0f, py(0.98f),
                intArrayOf(ColorUtils.setAlphaComponent(paintColor.highlightColor, refAlpha), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            tmpRect.set(px(0.14f), py(0.80f), px(0.87f), py(0.97f))
            canvas.drawOval(tmpRect, paint)
            paint.shader = null
        }

        // Body geometry parameters per style (front three-quarter facing bottom-right)
        val roofTopY: Float
        val roofFrontY: Float
        val hoodY: Float
        val rearTopY: Float
        val beltY: Float
        val skirtY: Float
        val frontNoseX: Float
        val rearX: Float
        when (bodyStyle) {
            CarBodyStyle.COMPACT_SUV -> {
                roofTopY = 0.21f; roofFrontY = 0.22f; rearTopY = 0.25f; hoodY = 0.43f; beltY = 0.43f; skirtY = 0.72f; rearX = 0.13f; frontNoseX = 0.88f
            }
            CarBodyStyle.FULL_SUV -> {
                roofTopY = 0.16f; roofFrontY = 0.18f; rearTopY = 0.20f; hoodY = 0.41f; beltY = 0.42f; skirtY = 0.73f; rearX = 0.10f; frontNoseX = 0.90f
            }
            CarBodyStyle.SPORT_SEDAN -> {
                roofTopY = 0.30f; roofFrontY = 0.31f; rearTopY = 0.38f; hoodY = 0.50f; beltY = 0.49f; skirtY = 0.74f; rearX = 0.11f; frontNoseX = 0.90f
            }
            CarBodyStyle.HOT_HATCH -> {
                roofTopY = 0.26f; roofFrontY = 0.28f; rearTopY = 0.31f; hoodY = 0.47f; beltY = 0.47f; skirtY = 0.74f; rearX = 0.15f; frontNoseX = 0.87f
            }
            CarBodyStyle.COUPE_CROSSOVER -> {
                roofTopY = 0.22f; roofFrontY = 0.24f; rearTopY = 0.34f; hoodY = 0.45f; beltY = 0.45f; skirtY = 0.72f; rearX = 0.12f; frontNoseX = 0.89f
            }
        }

        // Far-side front tire peeking under front bumper
        drawWheel(canvas, px(0.81f), py(0.71f), boxW * 0.045f, boxH * 0.12f, isFront = true)

        // Main Lower Body Silhouette
        tmpPath.reset()
        tmpPath.moveTo(px(rearX), py(skirtY - 0.05f))
        tmpPath.lineTo(px(rearX + 0.01f), py(beltY + 0.02f))
        tmpPath.cubicTo(px(rearX + 0.03f), py(rearTopY + 0.05f), px(0.20f), py(rearTopY), px(0.26f), py(roofTopY))
        tmpPath.lineTo(px(0.50f), py(roofFrontY))
        tmpPath.lineTo(px(0.64f), py(hoodY - 0.02f))
        tmpPath.cubicTo(px(0.75f), py(hoodY), px(0.85f), py(hoodY + 0.04f), px(frontNoseX), py(hoodY + 0.11f))
        tmpPath.lineTo(px(frontNoseX - 0.01f), py(skirtY - 0.03f))
        tmpPath.quadraticCurveTo(px(0.80f), py(skirtY + 0.05f), px(0.60f), py(skirtY + 0.05f))
        tmpPath.lineTo(px(0.18f), py(skirtY + 0.02f))
        tmpPath.close()

        paint.shader = LinearGradient(
            px(0.20f), py(roofTopY), px(0.75f), py(skirtY + 0.04f),
            intArrayOf(paintColor.highlightColor, paintColor.bodyColor, paintColor.shadowColor),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(tmpPath, paint)
        paint.shader = null

        // Subtle rim-light outline accentuating sculpted silhouette
        linePaint.color = ColorUtils.setAlphaComponent(paintColor.highlightColor, 140)
        linePaint.strokeWidth = maxOf(1.5f, boxW * 0.0028f)
        canvas.drawPath(tmpPath, linePaint)

        // Hood bright softbox studio highlight sweep
        val hoodSpec = Path().apply {
            moveTo(px(0.49f), py(hoodY + 0.02f))
            quadraticCurveTo(px(0.66f), py(hoodY - 0.01f), px(0.81f), py(hoodY + 0.06f))
            quadraticCurveTo(px(0.71f), py(hoodY + 0.085f), px(0.54f), py(hoodY + 0.065f))
            close()
        }
        paint.shader = LinearGradient(
            px(0.50f), py(hoodY), px(0.80f), py(hoodY + 0.08f),
            intArrayOf(
                ColorUtils.setAlphaComponent(Color.WHITE, 95),
                ColorUtils.setAlphaComponent(Color.WHITE, 25),
                Color.TRANSPARENT
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawPath(hoodSpec, paint)
        paint.shader = null

        // Lower body character crease line (gives unmistakable muscular SUV/sedan stance)
        val crease = Path().apply {
            moveTo(px(0.16f), py(0.56f))
            quadraticCurveTo(px(0.36f), py(0.54f), px(0.56f), py(0.52f))
        }
        linePaint.color = ColorUtils.setAlphaComponent(Color.WHITE, 65)
        linePaint.strokeWidth = maxOf(1.4f, boxW * 0.0026f)
        canvas.drawPath(crease, linePaint)

        // Glossy floating-roof cabin & windshield glass
        val windshield = Path().apply {
            moveTo(px(0.50f), py(roofFrontY + 0.025f))
            lineTo(px(0.625f), py(hoodY - 0.015f))
            lineTo(px(0.44f), py(beltY + 0.01f))
            lineTo(px(0.38f), py(roofFrontY + 0.02f))
            close()
        }
        paint.shader = LinearGradient(
            px(0.40f), py(roofFrontY), px(0.62f), py(hoodY),
            intArrayOf(Color.parseColor("#354152"), Color.parseColor("#131822"), Color.parseColor("#080A0F")),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawPath(windshield, paint)
        paint.shader = null

        // Side windows (blacked-out pillars for floating-roof look)
        val sideGlass = Path().apply {
            moveTo(px(0.22f), py(beltY + 0.01f))
            lineTo(px(0.27f), py(roofTopY + 0.04f))
            lineTo(px(0.44f), py(roofFrontY + 0.03f))
            lineTo(px(0.46f), py(beltY + 0.015f))
            close()
        }
        paint.shader = LinearGradient(
            px(0.22f), py(roofTopY), px(0.44f), py(beltY),
            intArrayOf(Color.parseColor("#2A3443"), Color.parseColor("#0C1017")),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawPath(sideGlass, paint)
        paint.shader = null

        // Subtle roof rails on SUV body styles
        if (bodyStyle == CarBodyStyle.COMPACT_SUV || bodyStyle == CarBodyStyle.FULL_SUV) {
            linePaint.color = Color.parseColor("#8D99AE")
            linePaint.strokeWidth = maxOf(2f, boxW * 0.0045f)
            canvas.drawLine(px(0.25f), py(roofTopY - 0.005f), px(0.47f), py(roofFrontY - 0.003f), linePaint)
        }

        // Front side mirror
        paint.color = paintColor.shadowColor
        tmpRect.set(px(0.415f), py(beltY + 0.00f), px(0.475f), py(beltY + 0.055f))
        canvas.drawRoundRect(tmpRect, boxW * 0.01f, boxW * 0.01f, paint)

        // Sculpted Front Grille (generic horizontal chrome bars — NO trademarked emblem!)
        val grille = Path().apply {
            moveTo(px(0.61f), py(hoodY + 0.105f))
            lineTo(px(0.84f), py(hoodY + 0.085f))
            lineTo(px(0.82f), py(hoodY + 0.165f))
            lineTo(px(0.63f), py(hoodY + 0.175f))
            close()
        }
        paint.color = Color.parseColor("#07090D")
        canvas.drawPath(grille, paint)
        linePaint.color = Color.parseColor("#7E8A9C")
        linePaint.strokeWidth = maxOf(1.2f, boxW * 0.0022f)
        canvas.drawLine(px(0.635f), py(hoodY + 0.125f), px(0.825f), py(hoodY + 0.108f), linePaint)
        canvas.drawLine(px(0.642f), py(hoodY + 0.150f), px(0.815f), py(hoodY + 0.135f), linePaint)

        // Lower intake & skid-plate accent
        val lowerIntake = Path().apply {
            moveTo(px(0.63f), py(hoodY + 0.215f))
            lineTo(px(0.83f), py(hoodY + 0.195f))
            lineTo(px(0.81f), py(skirtY - 0.005f))
            lineTo(px(0.62f), py(skirtY + 0.01f))
            close()
        }
        paint.color = Color.parseColor("#090B0F")
        canvas.drawPath(lowerIntake, paint)
        linePaint.color = ColorUtils.setAlphaComponent(accentColor, 150)
        linePaint.strokeWidth = maxOf(1.6f, boxW * 0.003f)
        canvas.drawLine(px(0.62f), py(skirtY + 0.018f), px(0.82f), py(skirtY + 0.002f), linePaint)

        // Crisp Generic Front License Plate (editable text!)
        val plateRect = Path().apply {
            moveTo(px(0.675f), py(hoodY + 0.176f))
            lineTo(px(0.805f), py(hoodY + 0.163f))
            lineTo(px(0.802f), py(hoodY + 0.207f))
            lineTo(px(0.672f), py(hoodY + 0.220f))
            close()
        }
        paint.color = Color.parseColor("#ECEFF4")
        canvas.drawPath(plateRect, paint)
        linePaint.color = Color.parseColor("#1E293B")
        linePaint.strokeWidth = 1.2f
        canvas.drawPath(plateRect, linePaint)

        canvas.save()
        canvas.translate(px(0.738f), py(hoodY + 0.195f))
        canvas.rotate(-5.2f)
        paint.color = Color.parseColor("#0F172A")
        paint.textAlign = Paint.Align.CENTER
        paint.isFakeBoldText = true
        paint.textSize = maxOf(9f, boxW * 0.0165f)
        canvas.drawText(plateText.ifBlank { "DRIVEDECK" }.uppercase().take(12), 0f, paint.textSize * 0.34f, paint)
        paint.isFakeBoldText = false
        canvas.restore()

        // Headlight housings & sharp LED DRL signature blades
        drawHeadlightHousing(canvas, px(0.51f), py(hoodY + 0.098f), px(0.62f), py(hoodY + 0.118f), px(0.58f), py(hoodY + 0.15f))
        drawHeadlightHousing(canvas, px(0.835f), py(hoodY + 0.088f), px(0.885f), py(hoodY + 0.105f), px(0.862f), py(hoodY + 0.135f))

        // Lower fog / DRL teardrop accents
        linePaint.color = if (headlightAlpha > 0.1f) Color.WHITE else ColorUtils.setAlphaComponent(Color.WHITE, 120)
        linePaint.strokeWidth = maxOf(2f, boxW * 0.0042f)
        linePaint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(px(0.555f), py(hoodY + 0.132f), px(0.575f), py(hoodY + 0.215f), linePaint)
        canvas.drawLine(px(0.865f), py(hoodY + 0.125f), px(0.858f), py(hoodY + 0.190f), linePaint)

        // Subtle dark SUV wheel arch cladding
        if (bodyStyle == CarBodyStyle.COMPACT_SUV || bodyStyle == CarBodyStyle.FULL_SUV || bodyStyle == CarBodyStyle.COUPE_CROSSOVER) {
            paint.color = Color.parseColor("#0D1015")
            canvas.drawCircle(px(0.24f), py(0.71f), boxW * 0.082f, paint)
            canvas.drawCircle(px(0.52f), py(0.74f), boxW * 0.094f, paint)
        }

        // Near-side Rear & Front Wheels with customizable rim finishes
        drawWheel(canvas, px(0.24f), py(0.71f), boxW * 0.068f, boxH * 0.155f, isFront = false)
        drawWheel(canvas, px(0.52f), py(0.74f), boxW * 0.078f, boxH * 0.175f, isFront = true)

        // Side rocker cladding line
        paint.color = Color.parseColor("#0A0D12")
        canvas.drawRect(px(0.29f), py(0.715f), px(0.45f), py(0.748f), paint)

        // Sharp door handle hints
        linePaint.color = ColorUtils.setAlphaComponent(paintColor.highlightColor, 170)
        linePaint.strokeWidth = maxOf(1.6f, boxW * 0.003f)
        canvas.drawLine(px(0.28f), py(0.515f), px(0.315f), py(0.510f), linePaint)
        canvas.drawLine(px(0.37f), py(0.502f), px(0.408f), py(0.496f), linePaint)
    }

    private fun drawHeadlightHousing(
        canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float
    ) {
        tmpPath.reset()
        tmpPath.moveTo(x1, y1)
        tmpPath.lineTo(x2, y2)
        tmpPath.lineTo(x3, y3)
        tmpPath.close()
        paint.color = if (headlightAlpha > 0.1f) {
            ColorUtils.blendARGB(Color.parseColor("#334155"), Color.WHITE, headlightAlpha)
        } else {
            Color.parseColor("#2A3443")
        }
        canvas.drawPath(tmpPath, paint)
        linePaint.color = ColorUtils.setAlphaComponent(Color.WHITE, (90 + headlightAlpha * 165).toInt())
        linePaint.strokeWidth = 2f
        canvas.drawLine(x1, y1, x2, y2, linePaint)
    }

    private fun drawWheel(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, isFront: Boolean) {
        // Tire
        paint.color = Color.parseColor("#0C0E12")
        tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        canvas.drawOval(tmpRect, paint)
        // Tire sidewall subtle sheen
        linePaint.color = Color.parseColor("#262D38")
        linePaint.strokeWidth = maxOf(1.5f, rx * 0.06f)
        canvas.drawOval(tmpRect, linePaint)

        // Inner barrel & brake disc
        val rRimX = rx * 0.67f
        val rRimY = ry * 0.67f
        paint.color = Color.parseColor("#181C24")
        tmpRect.set(cx - rRimX, cy - rRimY, cx + rRimX, cy + rRimY)
        canvas.drawOval(tmpRect, paint)

        // Brake caliper subtly tinted by active theme!
        paint.color = ColorUtils.setAlphaComponent(accentColor, 200)
        val calX = cx - rRimX * 0.36f
        canvas.drawRoundRect(calX - rx * 0.1f, cy - ry * 0.25f, calX + rx * 0.1f, cy + ry * 0.25f, 4f, 4f, paint)

        // Customizable rim spoke finish
        val spokeColor = when (rimStyle) {
            RimStyle.SILVER_ALLOY -> Color.parseColor("#C8D0DC")
            RimStyle.MACHINED_DUAL -> Color.parseColor("#E2E8F0")
            RimStyle.GLOSS_BLACK -> Color.parseColor("#262B33")
            RimStyle.BRONZE_SPORT -> Color.parseColor("#B58954")
            RimStyle.GUNMETAL -> Color.parseColor("#64748B")
        }
        linePaint.color = spokeColor
        linePaint.strokeWidth = maxOf(2f, rx * 0.095f)
        linePaint.strokeCap = Paint.Cap.ROUND
        val spokes = if (rimStyle == RimStyle.BRONZE_SPORT) 6 else 5
        for (i in 0 until spokes) {
            val ang = Math.toRadians((i * (360.0 / spokes)) + if (isFront) 14.0 else 0.0)
            val ex = cx + kotlin.math.cos(ang).toFloat() * rRimX * 0.92f
            val ey = cy + kotlin.math.sin(ang).toFloat() * rRimY * 0.92f
            canvas.drawLine(cx, cy, ex, ey, linePaint)
            if (rimStyle == RimStyle.MACHINED_DUAL) {
                val ang2 = ang + 0.22
                canvas.drawLine(
                    cx, cy,
                    cx + kotlin.math.cos(ang2).toFloat() * rRimX * 0.90f,
                    cy + kotlin.math.sin(ang2).toFloat() * rRimY * 0.90f,
                    linePaint
                )
            }
        }
        // Rim lip & hub cap
        linePaint.strokeWidth = maxOf(1.5f, rx * 0.06f)
        tmpRect.set(cx - rRimX, cy - rRimY, cx + rRimX, cy + rRimY)
        canvas.drawOval(tmpRect, linePaint)
        paint.color = spokeColor
        canvas.drawCircle(cx, cy, rx * 0.14f, paint)
    }

    private fun drawHeadlightBeam(
        canvas: Canvas, x: Float, y: Float, w: Float, h: Float, intensity: Float, isNear: Boolean
    ) {
        val beamLen = w * (if (isNear) 0.42f else 0.30f)
        val beamSpread = h * (if (isNear) 0.28f else 0.18f)
        val alpha = (intensity * (if (isNear) 135 else 95)).toInt().coerceIn(0, 255)

        // Volumetric forward light cone
        tmpPath.reset()
        tmpPath.moveTo(x, y)
        tmpPath.lineTo(x + beamLen, y + beamSpread * 0.15f)
        tmpPath.lineTo(x + beamLen * 0.85f, y + beamSpread * 1.15f)
        tmpPath.close()

        paint.shader = RadialGradient(
            x, y, beamLen,
            intArrayOf(
                Color.argb(alpha, 235, 245, 255),
                Color.argb(alpha / 3, 195, 220, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(tmpPath, paint)
        paint.shader = null

        // Crisp radial headlamp flare
        val flareR = w * (if (isNear) 0.095f else 0.070f)
        paint.shader = RadialGradient(
            x, y, flareR,
            intArrayOf(
                Color.argb((intensity * 255).toInt(), 255, 255, 255),
                Color.argb((intensity * 165).toInt(), 210, 232, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.28f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, flareR, paint)
        paint.shader = null
    }

    private fun drawIndicatorGlow(canvas: Canvas, x: Float, y: Float, radius: Float) {
        paint.shader = RadialGradient(
            x, y, radius,
            intArrayOf(
                Color.argb(245, 255, 200, 60),
                Color.argb(175, 255, 145, 0),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, radius, paint)
        paint.shader = null
    }

    private fun drawCalibrationMarker(canvas: Canvas, x: Float, y: Float, label: String, selected: Boolean, color: Int) {
        linePaint.color = if (selected) accentColor else color
        linePaint.strokeWidth = if (selected) 3.5f else 2f
        val r = if (selected) 20f else 13f
        canvas.drawCircle(x, y, r, linePaint)
        canvas.drawLine(x - r - 6f, y, x + r + 6f, y, linePaint)
        canvas.drawLine(x, y - r - 6f, x, y + r + 6f, linePaint)
        paint.color = if (selected) accentColor else color
        paint.textSize = 14f
        paint.textAlign = Paint.Align.CENTER
        paint.isFakeBoldText = true
        canvas.drawText(label, x, y - r - 8f, paint)
        paint.isFakeBoldText = false
    }

    private fun defaultLeftHeadlight(style: CarBodyStyle) = when (style) {
        CarBodyStyle.SPORT_SEDAN -> GlowPoint(0.56f, 0.56f)
        CarBodyStyle.FULL_SUV -> GlowPoint(0.56f, 0.52f)
        else -> GlowPoint(0.56f, 0.53f)
    }

    private fun defaultRightHeadlight(style: CarBodyStyle) = when (style) {
        CarBodyStyle.SPORT_SEDAN -> GlowPoint(0.84f, 0.55f)
        else -> GlowPoint(0.84f, 0.50f)
    }

    private fun defaultLeftIndicator(style: CarBodyStyle) = GlowPoint(0.52f, 0.57f)
    private fun defaultRightIndicator(style: CarBodyStyle) = GlowPoint(0.86f, 0.53f)

    override fun onDetachedFromWindow() {
        headlightAnimator?.cancel()
        rawCustomBitmap?.recycle()
        rawCustomBitmap = null
        editedCustomBitmap?.recycle()
        editedCustomBitmap = null
        super.onDetachedFromWindow()
    }
}
