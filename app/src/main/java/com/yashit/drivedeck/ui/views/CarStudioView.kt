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
    private val activeContentRect = RectF()

    private fun computePhotoRect(bmp: Bitmap, w: Float, h: Float): RectF {
        // Fit width generously (no tiny letterbox shrink, no aspect distortion).
        val fitW = w / bmp.width.toFloat()
        val maxFitH = (h * 1.24f) / bmp.height.toFloat()
        val scale = minOf(fitW, maxFitH)
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        val left = (w - dw) / 2f
        val top = (h - dh) / 2f
        return RectF(left, top, left + dw, top + dh)
    }

    private fun computeBuiltInRect(w: Float, h: Float): RectF {
        val boxW = minOf(w * 0.98f, h * 2.08f)
        val boxH = boxW * 0.48f
        val ox = (w - boxW) / 2f
        val oy = (h - boxH) / 2f + h * 0.03f
        return RectF(ox, oy, ox + boxW, oy + boxH)
    }

    private fun getActiveRect(w: Float, h: Float): RectF {
        val edited = if (useCustomPhoto) editedCustomBitmap else null
        return if (edited != null) computePhotoRect(edited, w, h) else computeBuiltInRect(w, h)
    }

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
        editedCustomBitmap = MediaFileProcessor.buildEditedCarBitmap(src, editConfig, 1037, 575)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val target = calibrationTarget ?: return super.onTouchEvent(event)
        if (event.action == MotionEvent.ACTION_UP) {
            performClick()
        }
        if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
            // Map touch directly into displayed photo/car bounds — never raw view bounds
            val rect = getActiveRect(width.toFloat(), height.toFloat())
            val nx = ((event.x - rect.left) / rect.width().coerceAtLeast(1f)).coerceIn(0f, 1f)
            val ny = ((event.y - rect.top) / rect.height().coerceAtLeast(1f)).coerceIn(0f, 1f)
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

        val edited = if (useCustomPhoto) editedCustomBitmap else null
        if (edited != null) {
            activeContentRect.set(computePhotoRect(edited, w, h))
            // 1. Pure-black centre -> deep-navy edge radial gradient sized to the photo so
            //    the studio photo melts invisibly into the navy cockpit (zero rectangle edge!)
            if (isNightSurface) {
                val cx = activeContentRect.centerX()
                val cy = activeContentRect.centerY()
                val r = maxOf(activeContentRect.width() * 0.62f, activeContentRect.height() * 0.72f)
                paint.shader = RadialGradient(
                    cx, cy, r,
                    intArrayOf(
                        Color.argb(255, 0, 0, 0),
                        Color.argb(232, 3, 4, 7),
                        Color.argb(120, 11, 15, 24),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.44f, 0.76f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, paint)
                paint.shader = null
            }
            drawCustomPhotoCar(canvas, edited, activeContentRect, w, h)
        } else {
            // Subtle deep-navy studio ambient halo for built-in vector car
            val haloColor = if (isNightSurface) Color.parseColor("#2B3B66") else Color.parseColor("#DCE6F5")
            val studioGlowAlpha = if (isNightSurface) 95 else 55
            paint.shader = RadialGradient(
                w * 0.50f, h * 0.54f, maxOf(w, h) * 0.52f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(haloColor, studioGlowAlpha),
                    ColorUtils.setAlphaComponent(haloColor, studioGlowAlpha / 3),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            activeContentRect.set(computeBuiltInRect(w, h))
            drawBuiltInCar(canvas, activeContentRect)
        }

        // 2. Map normalized glow points directly against displayed photo/car bounds (activeContentRect)
        val lhPt = if (edited != null) editConfig.leftHeadlight else defaultLeftHeadlight(bodyStyle)
        val rhPt = if (edited != null) editConfig.rightHeadlight else defaultRightHeadlight(bodyStyle)
        val liPt = if (edited != null) editConfig.leftIndicator else defaultLeftIndicator(bodyStyle)
        val riPt = if (edited != null) editConfig.rightIndicator else defaultRightIndicator(bodyStyle)

        val lhX = activeContentRect.left + lhPt.x * activeContentRect.width()
        val lhY = activeContentRect.top + lhPt.y * activeContentRect.height()
        val rhX = activeContentRect.left + rhPt.x * activeContentRect.width()
        val rhY = activeContentRect.top + rhPt.y * activeContentRect.height()
        val liX = activeContentRect.left + liPt.x * activeContentRect.width()
        val liY = activeContentRect.top + liPt.y * activeContentRect.height()
        val riX = activeContentRect.left + riPt.x * activeContentRect.width()
        val riY = activeContentRect.top + riPt.y * activeContentRect.height()

        // 3. Realistic soft headlight bloom + elliptical ground light pool (zero cartoon beam cones!)
        if (headlightAlpha > 0.01f) {
            val facesLeft = lhPt.x < 0.50f && rhPt.x < 0.62f
            drawGroundLightPool(canvas, activeContentRect, headlightAlpha, facesLeft)
            drawHeadlightBloom(canvas, lhX, lhY, activeContentRect.width(), headlightAlpha, isNear = !facesLeft)
            drawHeadlightBloom(canvas, rhX, rhY, activeContentRect.width(), headlightAlpha, isNear = facesLeft)
            // Subtle warm-red rear taillight glow on bundled left-facing XUV300 studio photo
            if (edited != null && customPhotoPathLoaded?.endsWith("default_xuv300.jpg") == true) {
                val tx = activeContentRect.left + 0.842f * activeContentRect.width()
                val ty = activeContentRect.top + 0.350f * activeContentRect.height()
                val tr = activeContentRect.width() * 0.042f
                paint.shader = RadialGradient(
                    tx, ty, tr,
                    intArrayOf(
                        Color.argb((headlightAlpha * 210).toInt(), 255, 52, 46),
                        Color.argb((headlightAlpha * 80).toInt(), 220, 28, 28),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.42f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(tx, ty, tr, paint)
                paint.shader = null
            }
        }

        // 4. Amber indicator glow overlays (Welcome / Goodbye / Demo toggle / passive signal)
        if (leftBlinkerOn) {
            drawIndicatorGlow(canvas, liX, liY, activeContentRect.width() * 0.048f)
        }
        if (rightBlinkerOn) {
            drawIndicatorGlow(canvas, riX, riY, activeContentRect.width() * 0.040f)
        }

        // 5. Calibration crosshair guides when user is tapping headlight/indicator positions
        if (calibrationTarget != null) {
            drawCalibrationMarker(canvas, lhX, lhY, "L HL", calibrationTarget == "lh", Color.WHITE)
            drawCalibrationMarker(canvas, rhX, rhY, "R HL", calibrationTarget == "rh", Color.WHITE)
            drawCalibrationMarker(canvas, liX, liY, "L IND", calibrationTarget == "li", Color.parseColor("#FF9F1C"))
            drawCalibrationMarker(canvas, riX, riY, "R IND", calibrationTarget == "ri", Color.parseColor("#FF9F1C"))
        }
    }

    private fun drawCustomPhotoCar(canvas: Canvas, bmp: Bitmap, rect: RectF, w: Float, h: Float) {
        // Subtle floor reflection underneath custom photo
        if (editConfig.floorReflection > 0.02f) {
            canvas.save()
            val reflY = rect.top + rect.height() * 0.89f
            canvas.translate(0f, reflY * 2f)
            canvas.scale(1f, -0.30f)
            paint.alpha = (editConfig.floorReflection * 70).toInt().coerceIn(0, 100)
            canvas.drawBitmap(bmp, null, rect, paint)
            paint.alpha = 255
            canvas.restore()
            paint.shader = LinearGradient(
                0f, reflY, 0f, h,
                intArrayOf(Color.TRANSPARENT, if (isNightSurface) Color.parseColor("#0B0F18") else Color.parseColor("#ECEFF4")),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, reflY, w, h, paint)
            paint.shader = null
        }
        canvas.drawBitmap(bmp, null, rect, paint)
    }

    /**
     * Draws an original, sculpted front three-quarter car studio illustration with flagship proportions:
     * long realistic wheelbase, crisp SUV floating-roof greenhouse, muscular wheel-arch flares,
     * horizontal chrome grille slats (no trademarks), projector headlamps, LED DRLs, and editable plate.
     */
    private fun drawBuiltInCar(canvas: Canvas, bounds: RectF) {
        val boxW = bounds.width()
        val boxH = bounds.height()
        val ox = bounds.left
        val oy = bounds.top

        fun px(nx: Float) = ox + nx * boxW
        fun py(ny: Float) = oy + ny * boxH

        // Wide studio contact ground shadow directly under tires
        paint.shader = RadialGradient(
            px(0.51f), py(0.84f), boxW * 0.46f,
            intArrayOf(Color.argb(if (isNightSurface) 240 else 120, 0, 0, 0), Color.TRANSPARENT),
            floatArrayOf(0.32f, 1f),
            Shader.TileMode.CLAMP
        )
        tmpRect.set(px(0.03f), py(0.75f), px(0.97f), py(0.97f))
        canvas.drawOval(tmpRect, paint)
        paint.shader = null

        // Subtle studio floor reflection tint
        if (editConfig.floorReflection > 0.02f) {
            val refAlpha = (editConfig.floorReflection * 52).toInt()
            paint.shader = LinearGradient(
                0f, py(0.80f), 0f, py(0.98f),
                intArrayOf(ColorUtils.setAlphaComponent(paintColor.highlightColor, refAlpha), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            tmpRect.set(px(0.11f), py(0.81f), px(0.89f), py(0.96f))
            canvas.drawOval(tmpRect, paint)
            paint.shader = null
        }

        // Proportions per body style (facing front three-quarter right)
        val roofTopY: Float; val roofFrontY: Float; val hoodY: Float; val rearTopY: Float
        val beltY: Float; val skirtY: Float; val rearX: Float; val frontNoseX: Float
        val rearWx: Float; val frontWx: Float; val wheelRx: Float; val wheelRy: Float
        when (bodyStyle) {
            CarBodyStyle.COMPACT_SUV -> {
                roofTopY = 0.16f; roofFrontY = 0.18f; rearTopY = 0.22f; hoodY = 0.41f
                beltY = 0.42f; skirtY = 0.72f; rearX = 0.09f; frontNoseX = 0.91f
                rearWx = 0.245f; frontWx = 0.595f; wheelRx = 0.068f; wheelRy = 0.158f
            }
            CarBodyStyle.FULL_SUV -> {
                roofTopY = 0.12f; roofFrontY = 0.14f; rearTopY = 0.17f; hoodY = 0.39f
                beltY = 0.40f; skirtY = 0.73f; rearX = 0.07f; frontNoseX = 0.93f
                rearWx = 0.235f; frontWx = 0.605f; wheelRx = 0.072f; wheelRy = 0.166f
            }
            CarBodyStyle.SPORT_SEDAN -> {
                roofTopY = 0.27f; roofFrontY = 0.28f; rearTopY = 0.38f; hoodY = 0.49f
                beltY = 0.48f; skirtY = 0.74f; rearX = 0.08f; frontNoseX = 0.93f
                rearWx = 0.24f; frontWx = 0.60f; wheelRx = 0.064f; wheelRy = 0.148f
            }
            CarBodyStyle.HOT_HATCH -> {
                roofTopY = 0.22f; roofFrontY = 0.24f; rearTopY = 0.28f; hoodY = 0.46f
                beltY = 0.45f; skirtY = 0.74f; rearX = 0.12f; frontNoseX = 0.89f
                rearWx = 0.26f; frontWx = 0.585f; wheelRx = 0.065f; wheelRy = 0.150f
            }
            CarBodyStyle.COUPE_CROSSOVER -> {
                roofTopY = 0.18f; roofFrontY = 0.21f; rearTopY = 0.32f; hoodY = 0.44f
                beltY = 0.44f; skirtY = 0.72f; rearX = 0.09f; frontNoseX = 0.91f
                rearWx = 0.245f; frontWx = 0.595f; wheelRx = 0.068f; wheelRy = 0.158f
            }
        }

        // Far-side front tire peeking under bumper corner
        drawWheel(canvas, px(frontNoseX - 0.06f), py(0.68f), boxW * (wheelRx * 0.62f), boxH * (wheelRy * 0.72f), isFront = true)

        // Main sculpted body shell (crisp upright SUV / crossover D-pillar geometry)
        tmpPath.reset()
        tmpPath.moveTo(px(rearX + 0.03f), py(skirtY - 0.06f))
        tmpPath.lineTo(px(rearX + 0.025f), py(beltY + 0.03f))
        tmpPath.cubicTo(px(rearX + 0.06f), py(rearTopY + 0.07f), px(0.16f), py(roofTopY + 0.02f), px(0.22f), py(roofTopY))
        tmpPath.lineTo(px(0.51f), py(roofFrontY))
        tmpPath.lineTo(px(0.66f), py(hoodY - 0.015f))
        tmpPath.cubicTo(px(0.77f), py(hoodY - 0.005f), px(frontNoseX - 0.03f), py(hoodY + 0.045f), px(frontNoseX), py(hoodY + 0.12f))
        tmpPath.lineTo(px(frontNoseX - 0.012f), py(skirtY - 0.04f))
        tmpPath.quadTo(px(0.84f), py(skirtY + 0.045f), px(0.68f), py(skirtY + 0.045f))
        tmpPath.lineTo(px(0.15f), py(skirtY + 0.015f))
        tmpPath.close()

        paint.shader = LinearGradient(
            px(0.18f), py(roofTopY), px(0.80f), py(skirtY + 0.04f),
            intArrayOf(paintColor.highlightColor, paintColor.bodyColor, paintColor.shadowColor),
            floatArrayOf(0f, 0.38f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(tmpPath, paint)
        paint.shader = null

        // Crisp studio rim-light silhouette highlight
        linePaint.color = ColorUtils.setAlphaComponent(paintColor.highlightColor, 175)
        linePaint.strokeWidth = maxOf(1.6f, boxW * 0.0028f)
        canvas.drawPath(tmpPath, linePaint)

        // Hood softbox reflection band
        val hoodSpec = Path().apply {
            moveTo(px(0.52f), py(hoodY + 0.012f))
            quadTo(px(0.70f), py(hoodY - 0.006f), px(0.86f), py(hoodY + 0.068f))
            quadTo(px(0.75f), py(hoodY + 0.088f), px(0.57f), py(hoodY + 0.056f))
            close()
        }
        paint.shader = LinearGradient(
            px(0.52f), py(hoodY), px(0.86f), py(hoodY + 0.08f),
            intArrayOf(
                ColorUtils.setAlphaComponent(Color.WHITE, 115),
                ColorUtils.setAlphaComponent(Color.WHITE, 32),
                Color.TRANSPARENT
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawPath(hoodSpec, paint)
        paint.shader = null

        // Side shoulder crease line (gives muscular stance)
        val crease = Path().apply {
            moveTo(px(rearX + 0.04f), py(beltY + 0.09f))
            quadTo(px(0.39f), py(beltY + 0.065f), px(0.65f), py(hoodY + 0.09f))
        }
        linePaint.color = ColorUtils.setAlphaComponent(Color.WHITE, 82)
        linePaint.strokeWidth = maxOf(1.4f, boxW * 0.0026f)
        canvas.drawPath(crease, linePaint)

        // Lower body sculpted shadow recess
        val doorRecess = Path().apply {
            moveTo(px(0.30f), py(0.625f))
            lineTo(px(0.54f), py(0.605f))
            lineTo(px(0.53f), py(0.665f))
            lineTo(px(0.31f), py(0.680f))
            close()
        }
        paint.color = ColorUtils.setAlphaComponent(Color.BLACK, 55)
        canvas.drawPath(doorRecess, paint)

        // Windshield glass
        val windshield = Path().apply {
            moveTo(px(0.51f), py(roofFrontY + 0.024f))
            lineTo(px(0.65f), py(hoodY - 0.012f))
            lineTo(px(0.465f), py(beltY + 0.010f))
            lineTo(px(0.395f), py(roofFrontY + 0.022f))
            close()
        }
        paint.shader = LinearGradient(
            px(0.41f), py(roofFrontY), px(0.65f), py(hoodY),
            intArrayOf(Color.parseColor("#3D4B5F"), Color.parseColor("#141A24"), Color.parseColor("#080A0F")),
            floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawPath(windshield, paint)
        paint.shader = null

        // Floating-roof side greenhouse glass
        val sideGlass = Path().apply {
            moveTo(px(0.18f), py(beltY + 0.012f))
            lineTo(px(0.245f), py(roofTopY + 0.036f))
            lineTo(px(0.44f), py(roofFrontY + 0.028f))
            lineTo(px(0.46f), py(beltY + 0.016f))
            close()
        }
        paint.shader = LinearGradient(
            px(0.20f), py(roofTopY), px(0.45f), py(beltY),
            intArrayOf(Color.parseColor("#2E3A4B"), Color.parseColor("#0C1018")),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawPath(sideGlass, paint)
        paint.shader = null

        // Gloss black B-pillar & subtle C-pillar trim
        linePaint.color = Color.parseColor("#0A0D12")
        linePaint.strokeWidth = maxOf(4f, boxW * 0.012f)
        canvas.drawLine(px(0.335f), py(roofTopY + 0.036f), px(0.345f), py(beltY + 0.015f), linePaint)

        // Subtle roof rails on SUV styles
        if (bodyStyle == CarBodyStyle.COMPACT_SUV || bodyStyle == CarBodyStyle.FULL_SUV) {
            linePaint.color = Color.parseColor("#B0BAC9")
            linePaint.strokeWidth = maxOf(2.2f, boxW * 0.0048f)
            linePaint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(px(0.22f), py(roofTopY - 0.008f), px(0.48f), py(roofFrontY - 0.004f), linePaint)
        }

        // Chrome window beltline trim so greenhouse pops cleanly against obsidian black paint
        linePaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#CBD5E1"), 135)
        linePaint.strokeWidth = maxOf(1.5f, boxW * 0.0026f)
        canvas.drawLine(px(0.18f), py(beltY + 0.012f), px(0.46f), py(beltY + 0.016f), linePaint)

        // Sculpted side mirror with subtle accent cap
        paint.color = paintColor.shadowColor
        tmpRect.set(px(0.42f), py(beltY - 0.004f), px(0.48f), py(beltY + 0.052f))
        canvas.drawRoundRect(tmpRect, boxW * 0.012f, boxW * 0.012f, paint)
        linePaint.color = ColorUtils.setAlphaComponent(paintColor.highlightColor, 150)
        linePaint.strokeWidth = 1.4f
        canvas.drawLine(px(0.425f), py(beltY + 0.004f), px(0.475f), py(beltY + 0.004f), linePaint)

        // Front Grille (clean horizontal chrome slats — zero trademarked logos)
        val grille = Path().apply {
            moveTo(px(0.67f), py(hoodY + 0.102f))
            lineTo(px(0.88f), py(hoodY + 0.082f))
            lineTo(px(0.86f), py(hoodY + 0.165f))
            lineTo(px(0.69f), py(hoodY + 0.175f))
            close()
        }
        paint.color = Color.parseColor("#06080B")
        canvas.drawPath(grille, paint)
        linePaint.color = Color.parseColor("#94A3B8")
        linePaint.strokeWidth = maxOf(1.4f, boxW * 0.0024f)
        canvas.drawLine(px(0.695f), py(hoodY + 0.123f), px(0.865f), py(hoodY + 0.105f), linePaint)
        canvas.drawLine(px(0.702f), py(hoodY + 0.148f), px(0.855f), py(hoodY + 0.132f), linePaint)

        // Lower bumper intake & subtle metallic chin splitter (no bright red stripe on navy)
        val lowerIntake = Path().apply {
            moveTo(px(0.69f), py(hoodY + 0.220f))
            lineTo(px(0.875f), py(hoodY + 0.198f))
            lineTo(px(0.858f), py(skirtY - 0.006f))
            lineTo(px(0.68f), py(skirtY + 0.010f))
            close()
        }
        paint.color = Color.parseColor("#080B14")
        canvas.drawPath(lowerIntake, paint)
        linePaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#CBD5E1"), 135)
        linePaint.strokeWidth = maxOf(1.8f, boxW * 0.0032f)
        canvas.drawLine(px(0.67f), py(skirtY + 0.022f), px(0.87f), py(skirtY + 0.003f), linePaint)

        // Editable Front License Plate
        val plateRect = Path().apply {
            moveTo(px(0.728f), py(hoodY + 0.177f))
            lineTo(px(0.852f), py(hoodY + 0.163f))
            lineTo(px(0.849f), py(hoodY + 0.210f))
            lineTo(px(0.725f), py(hoodY + 0.224f))
            close()
        }
        paint.color = Color.parseColor("#EEF2F6")
        canvas.drawPath(plateRect, paint)
        linePaint.color = Color.parseColor("#1E293B")
        linePaint.strokeWidth = 1.2f
        canvas.drawPath(plateRect, linePaint)

        canvas.save()
        canvas.translate(px(0.788f), py(hoodY + 0.197f))
        canvas.rotate(-5.5f)
        paint.color = Color.parseColor("#0F172A")
        paint.textAlign = Paint.Align.CENTER
        paint.isFakeBoldText = true
        paint.textSize = maxOf(8.5f, boxW * 0.0155f)
        canvas.drawText(plateText.ifBlank { "DRIVEDECK" }.uppercase().take(12), 0f, paint.textSize * 0.34f, paint)
        paint.isFakeBoldText = false
        canvas.restore()

        // Headlight housings & LED DRL blades
        drawHeadlightHousing(canvas, px(0.57f), py(hoodY + 0.095f), px(0.68f), py(hoodY + 0.115f), px(0.64f), py(hoodY + 0.148f))
        drawHeadlightHousing(canvas, px(0.875f), py(hoodY + 0.088f), px(0.916f), py(hoodY + 0.105f), px(0.896f), py(hoodY + 0.135f))

        // Vertical boomerang DRL signature blades
        linePaint.color = if (headlightAlpha > 0.1f) Color.WHITE else ColorUtils.setAlphaComponent(Color.WHITE, 145)
        linePaint.strokeWidth = maxOf(2.2f, boxW * 0.0044f)
        linePaint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(px(0.618f), py(hoodY + 0.132f), px(0.638f), py(hoodY + 0.218f), linePaint)
        canvas.drawLine(px(0.898f), py(hoodY + 0.125f), px(0.892f), py(hoodY + 0.192f), linePaint)

        // Wheel arch wells & cladding
        val archColor = Color.parseColor("#090C11")
        paint.color = archColor
        val wellRx = boxW * (wheelRx * 1.18f)
        val wellRy = boxH * (wheelRy * 1.16f)
        tmpRect.set(px(rearWx) - wellRx, py(0.715f) - wellRy, px(rearWx) + wellRx, py(0.715f) + wellRy)
        canvas.drawOval(tmpRect, paint)
        tmpRect.set(px(frontWx) - wellRx, py(0.730f) - wellRy, px(frontWx) + wellRx, py(0.730f) + wellRy)
        canvas.drawOval(tmpRect, paint)

        // Near-side Rear & Front Wheels
        drawWheel(canvas, px(rearWx), py(0.718f), boxW * wheelRx, boxH * wheelRy, isFront = false)
        drawWheel(canvas, px(frontWx), py(0.732f), boxW * (wheelRx * 1.07f), boxH * (wheelRy * 1.07f), isFront = true)

        // Side rocker cladding connecting wheel arches
        paint.color = Color.parseColor("#0A0D12")
        canvas.drawRect(px(rearWx + wheelRx * 0.9f), py(0.715f), px(frontWx - wheelRx * 0.9f), py(0.748f), paint)

        // Door handles
        linePaint.color = ColorUtils.setAlphaComponent(paintColor.highlightColor, 185)
        linePaint.strokeWidth = maxOf(1.6f, boxW * 0.003f)
        canvas.drawLine(px(0.285f), py(0.502f), px(0.320f), py(0.496f), linePaint)
        canvas.drawLine(px(0.395f), py(0.488f), px(0.432f), py(0.482f), linePaint)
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

        // Subtle brake caliper
        paint.color = ColorUtils.setAlphaComponent(Color.parseColor("#94A3B8"), 190)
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

    /**
     * Soft elliptical light pool thrown across the studio floor in front of the bumper.
     * Flips smoothly left or right to match car orientation and stays strictly inside view bounds.
     */
    private fun drawGroundLightPool(canvas: Canvas, bounds: RectF, intensity: Float, facesLeft: Boolean) {
        val rx = bounds.width() * 0.24f
        val poolCx = if (facesLeft) {
            (bounds.left + bounds.width() * 0.23f).coerceAtLeast(rx + 6f)
        } else {
            (bounds.left + bounds.width() * 0.77f).coerceAtMost(width - rx - 6f)
        }
        val poolCy = bounds.top + bounds.height() * 0.78f
        val ry = bounds.height() * 0.14f
        val alpha = (intensity * 96).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.rotate(if (facesLeft) 5f else -5f, poolCx, poolCy)
        paint.shader = RadialGradient(
            poolCx, poolCy, rx,
            intArrayOf(
                Color.argb(alpha, 232, 242, 255),
                Color.argb((alpha * 0.36f).toInt(), 180, 206, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.scale(1f, ry / rx.coerceAtLeast(1f), poolCx, poolCy)
        canvas.drawCircle(poolCx, poolCy, rx, paint)
        paint.shader = null
        canvas.restore()
    }

    /** Multi-layered soft radial headlamp bloom centered strictly on the lamp lens. */
    private fun drawHeadlightBloom(
        canvas: Canvas, x: Float, y: Float, refWidth: Float, intensity: Float, isNear: Boolean
    ) {
        val outerR = refWidth * (if (isNear) 0.115f else 0.088f)
        val coreR = refWidth * (if (isNear) 0.032f else 0.024f)

        // Wide soft atmospheric bloom
        paint.shader = RadialGradient(
            x, y, outerR,
            intArrayOf(
                Color.argb((intensity * (if (isNear) 170 else 135)).toInt(), 225, 238, 255),
                Color.argb((intensity * (if (isNear) 68 else 48)).toInt(), 175, 208, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.38f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, outerR, paint)
        paint.shader = null

        // Hot lens core glow
        paint.shader = RadialGradient(
            x, y, coreR,
            intArrayOf(
                Color.argb((intensity * 255).toInt(), 255, 255, 255),
                Color.argb((intensity * 185).toInt(), 235, 244, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, coreR, paint)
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

    // Default glow points normalized directly inside built-in car bounds (matches headlamp vertices)
    private fun defaultLeftHeadlight(style: CarBodyStyle) = when (style) {
        CarBodyStyle.SPORT_SEDAN -> GlowPoint(0.630f, 0.609f)
        CarBodyStyle.FULL_SUV -> GlowPoint(0.630f, 0.509f)
        CarBodyStyle.HOT_HATCH -> GlowPoint(0.630f, 0.579f)
        CarBodyStyle.COUPE_CROSSOVER -> GlowPoint(0.630f, 0.559f)
        CarBodyStyle.COMPACT_SUV -> GlowPoint(0.630f, 0.529f)
    }

    private fun defaultRightHeadlight(style: CarBodyStyle) = when (style) {
        CarBodyStyle.SPORT_SEDAN -> GlowPoint(0.896f, 0.599f)
        CarBodyStyle.FULL_SUV -> GlowPoint(0.896f, 0.499f)
        CarBodyStyle.HOT_HATCH -> GlowPoint(0.896f, 0.569f)
        CarBodyStyle.COUPE_CROSSOVER -> GlowPoint(0.896f, 0.549f)
        CarBodyStyle.COMPACT_SUV -> GlowPoint(0.896f, 0.519f)
    }

    private fun defaultLeftIndicator(style: CarBodyStyle) = when (style) {
        CarBodyStyle.SPORT_SEDAN -> GlowPoint(0.625f, 0.655f)
        CarBodyStyle.FULL_SUV -> GlowPoint(0.625f, 0.555f)
        CarBodyStyle.HOT_HATCH -> GlowPoint(0.625f, 0.625f)
        CarBodyStyle.COUPE_CROSSOVER -> GlowPoint(0.625f, 0.605f)
        CarBodyStyle.COMPACT_SUV -> GlowPoint(0.625f, 0.575f)
    }

    private fun defaultRightIndicator(style: CarBodyStyle) = when (style) {
        CarBodyStyle.SPORT_SEDAN -> GlowPoint(0.895f, 0.640f)
        CarBodyStyle.FULL_SUV -> GlowPoint(0.895f, 0.540f)
        CarBodyStyle.HOT_HATCH -> GlowPoint(0.895f, 0.610f)
        CarBodyStyle.COUPE_CROSSOVER -> GlowPoint(0.895f, 0.590f)
        CarBodyStyle.COMPACT_SUV -> GlowPoint(0.895f, 0.560f)
    }

    override fun onDetachedFromWindow() {
        headlightAnimator?.cancel()
        rawCustomBitmap?.recycle()
        rawCustomBitmap = null
        editedCustomBitmap?.recycle()
        editedCustomBitmap = null
        super.onDetachedFromWindow()
    }
}
