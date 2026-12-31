package com.glowlauncher.island

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import com.glowlauncher.model.IslandSettings
import com.glowlauncher.ui.theme.GlowTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Two overlay windows: a wide one that only draws and lets every touch through, and a small
 * one, there only while the island is open, that catches taps on it.
 */
class IslandWindow(
    private val service: AccessibilityService,
    private val onTap: (IslandButton) -> Unit,
    private val onSwipeUp: () -> Unit,
    private val onSwipeDown: () -> Unit,
    private val onSlide: (VolumeStream, fraction: Float, finished: Boolean) -> Unit,
    private val onMute: (VolumeStream) -> Unit,
    private val onTouchOutside: () -> Unit
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val display: Display? = service.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    private val dp = service.resources.displayMetrics.density

    private val view = IslandView(service)
    private val touch = TouchView()
    private var viewAdded = false
    private var touchAdded = false
    private val touchBounds = RectF()
    private var frosted = false

    init {
        view.onEmpty = { removeView() }
    }

    val isPortrait: Boolean get() = display?.rotation == null || display.rotation == Surface.ROTATION_0

    val isShowing: Boolean get() = viewAdded

    fun show(visual: IslandVisual?, settings: IslandSettings) {
        val geometry = geometry(settings)
        if (visual != null && !viewAdded) {
            viewAdded = runCatching { windowManager.addView(view, drawParams()) }.isSuccess
            if (!viewAdded) return
        }
        // Only cards someone opened take over the screen; a passing alert leaves the app behind it alone.
        frost(visual is IslandVisual.Mixer || (visual is IslandVisual.Music && visual.expanded))
        view.show(visual, geometry)
        val touchable = visual != null && visual !is IslandVisual.Light &&
            visual !is IslandVisual.Outline && visual !is IslandVisual.Resting
        if (touchable) placeTouch(view.targetBounds()) else removeTouch()
    }

    /** Starts over with fresh windows on the next [show]. */
    fun reset() {
        removeTouch()
        view.clear()
        removeView()
    }

    fun destroy() {
        removeTouch()
        removeView()
    }

    private fun removeView() {
        if (!viewAdded) return
        viewAdded = false
        frosted = false
        // Called from the view's own drawing callbacks, so let those finish first.
        runCatching { windowManager.removeView(view) }
    }

    /** The opened volume and music cards are glass: blur and dim the screen behind it, as the launcher's panels do. */
    private fun frost(on: Boolean) {
        if (on == frosted || !viewAdded) return
        frosted = on
        val blur = on && runCatching { windowManager.isCrossWindowBlurEnabled }.getOrDefault(false)
        view.blurredBehind = blur
        val params = drawParams().apply {
            if (on) {
                flags = flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
                dimAmount = if (GlowTheme.isDay) 0.2f else 0.42f
            }
            if (blur) {
                flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                blurBehindRadius = 96
            }
        }
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun placeTouch(bounds: RectF) {
        if (touchAdded && bounds == touchBounds) return
        touchBounds.set(bounds)
        val params = baseParams(WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).apply {
            x = bounds.left.roundToInt()
            y = bounds.top.roundToInt()
            width = bounds.width().roundToInt()
            height = bounds.height().roundToInt()
        }
        touchAdded = runCatching {
            if (touchAdded) windowManager.updateViewLayout(touch, params) else windowManager.addView(touch, params)
        }.isSuccess
    }

    private fun removeTouch() {
        if (!touchAdded) return
        touchAdded = false
        runCatching { windowManager.removeView(touch) }
    }

    private fun drawParams() = baseParams(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE).apply {
        width = WindowManager.LayoutParams.MATCH_PARENT
        height = (400 * dp).roundToInt()
    }

    private fun baseParams(extraFlags: Int) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            extraFlags,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
        title = "GlowIsland"
    }

    /** The camera hole as the phone reports it, nudged by the position settings. */
    private fun geometry(settings: IslandSettings): IslandGeometry {
        val bounds = windowManager.maximumWindowMetrics.bounds
        val cutout = display?.cutout
        val hole = RectF()
        // The path is the real hole; the bounding rect often reaches up to the screen's edge.
        cutout?.cutoutPath?.computeBounds(hole, true)
        val usable = !hole.isEmpty && hole.width() < bounds.width() * 0.5f && hole.top < bounds.height() * 0.1f
        if (!usable) {
            val rect = cutout?.boundingRectTop
            if (rect != null && !rect.isEmpty) hole.set(rect)
            else hole.set(bounds.width() / 2f - 14 * dp, 12 * dp, bounds.width() / 2f + 14 * dp, 40 * dp)
        }
        hole.offset(settings.offsetXDp * dp, settings.offsetYDp * dp)
        val height = (hole.height() + 10 * dp).coerceIn(32 * dp, 52 * dp) + settings.heightAdjustDp * dp
        return IslandGeometry(
            screenWidth = bounds.width(),
            camera = hole,
            compactHeight = height,
            maxWidth = bounds.width() * settings.maxWidthPercent.coerceIn(50, 100) / 100f,
            density = dp,
            restWidth = (height * IslandGeometry.REST_SHAPE + settings.widthAdjustDp * dp).coerceAtLeast(hole.width() + 8 * dp)
        )
    }

    private inner class TouchView : View(service) {
        private var downX = 0f
        private var downY = 0f
        private var velocity: VelocityTracker? = null
        private var slider: VolumeStream? = null
        private var sliding = false
        private val slop = ViewConfiguration.get(service).scaledTouchSlop

        @Suppress("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    slider = view.sliderAt(event.rawX, event.rawY)
                    sliding = false
                    velocity = VelocityTracker.obtain()
                }
                MotionEvent.ACTION_OUTSIDE -> onTouchOutside()
                MotionEvent.ACTION_MOVE -> slider?.let {
                    val dx = abs(event.rawX - downX)
                    if (!sliding && dx > slop && dx > abs(event.rawY - downY)) sliding = true
                    if (sliding) onSlide(it, view.sliderFraction(event.rawX), false)
                }
                MotionEvent.ACTION_UP -> {
                    val held = slider
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    velocity?.addMovement(event)
                    velocity?.computeCurrentVelocity(1000)
                    val vy = velocity?.yVelocity ?: 0f
                    when {
                        held != null && sliding -> onSlide(held, view.sliderFraction(event.rawX), true)
                        held != null && abs(dx) < slop && abs(dy) < slop ->
                            if (view.isSliderIcon(event.rawX)) onMute(held)
                            else onSlide(held, view.sliderFraction(event.rawX), true)
                        abs(dx) < slop && abs(dy) < slop -> onTap(view.buttonAt(event.rawX, event.rawY))
                        abs(dy) > abs(dx) && (dy < -12 * dp || vy < -400 * dp) -> onSwipeUp()
                        abs(dy) > abs(dx) && dy > 0 -> onSwipeDown()
                    }
                }
            }
            velocity?.addMovement(event)
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                velocity?.recycle()
                velocity = null
            }
            return true
        }
    }
}
