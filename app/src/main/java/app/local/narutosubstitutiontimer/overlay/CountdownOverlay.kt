package app.local.narutosubstitutiontimer.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import app.local.narutosubstitutiontimer.Settings
import app.local.narutosubstitutiontimer.domain.overlay.OverlayPositionMapper
import app.local.narutosubstitutiontimer.domain.overlay.OverlaySize
import app.local.narutosubstitutiontimer.domain.overlay.OverlayViewport
import app.local.narutosubstitutiontimer.domain.overlay.PixelOverlayPosition
import app.local.narutosubstitutiontimer.engine.Side
import app.local.narutosubstitutiontimer.engine.SideState
import kotlin.math.hypot

/** Shows one small window per side over the game. Main thread only. */
class CountdownOverlay(
    private val service: Context,
    private val settings: Settings,
    private val onTap: (Side) -> Unit,
    private val onLongPress: (Side) -> Unit
) {
    private class Pane(val view: CountdownView, val params: WindowManager.LayoutParams)

    private var bounds = OverlayBoundsProvider(service)
    private var viewport = OverlayViewport(1, 1)
    private val panes = mutableMapOf<Side, Pane>()

    private var stale = false

    fun settingsChanged() {
        stale = true
    }

    /** Display changes are reported often, so rebuild only when the size or a setting really changed. */
    fun refreshIfNeeded() {
        if (stale || OverlayBoundsProvider(service).currentViewport() != viewport) refresh()
    }

    fun refresh() {
        hide()
        stale = false
        bounds = OverlayBoundsProvider(service)
        viewport = bounds.currentViewport()
        // The game is landscape. In portrait the player is in a menu or in this app.
        if (viewport.width <= viewport.height) return
        Side.entries.filter(settings.shown::includes).forEach(::add)
    }

    fun show(states: Map<Side, SideState>) = panes.forEach { (side, pane) -> states[side]?.let(pane.view::show) }

    fun hide() {
        panes.values.forEach {
            try { bounds.windowManager.removeView(it.view) } catch (e: IllegalArgumentException) { Log.w(TAG, "Window was gone", e) }
        }
        panes.clear()
    }

    private fun add(side: Side) {
        val view = CountdownView(bounds.windowContext, if (side == Side.LEFT) "左边替身倒计时" else "右边替身倒计时")
        view.measure(0, 0)
        val size = OverlaySize(view.measuredWidth, view.measuredHeight)
        val at = keepOffBeans(OverlayPositionMapper.toPixels(settings.position(side), viewport, size))
        val params = WindowManager.LayoutParams(
            size.width, size.height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                if (settings.locked) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = at.x
            y = at.y
            // Android 12 and later let a touch through only when the window is at most 0.8 opaque.
            alpha = if (settings.locked) .8f else 1f
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
        }
        try {
            bounds.windowManager.addView(view, params)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot show the countdown", e)
            return
        }
        panes[side] = Pane(view, params)
        listen(side, view, params, size)
    }

    /** The window is part of the captured picture, so it must never sit on the bean strip. */
    private fun keepOffBeans(p: PixelOverlayPosition) = p.copy(y = p.y.coerceAtLeast((viewport.height * BEAN_AREA).toInt()))

    @SuppressLint("ClickableViewAccessibility")
    private fun listen(side: Side, view: CountdownView, params: WindowManager.LayoutParams, size: OverlaySize) {
        val slop = ViewConfiguration.get(view.context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        var pressed = false
        val longPress = Runnable { if (pressed && !dragging) { pressed = false; onLongPress(side) } }
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y
                    dragging = false
                    pressed = true
                    view.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (dragging || hypot(dx, dy) > slop) {
                        dragging = true
                        val moved = keepOffBeans(OverlayPositionMapper.clamp(
                            PixelOverlayPosition(startX + dx.toInt(), startY + dy.toInt()), viewport, size))
                        params.x = moved.x
                        params.y = moved.y
                        if (view.isAttachedToWindow) bounds.windowManager.updateViewLayout(view, params)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    view.removeCallbacks(longPress)
                    if (dragging) {
                        settings.setPosition(side, OverlayPositionMapper.toNormalized(
                            PixelOverlayPosition(params.x, params.y), viewport, size))
                    } else if (pressed) {
                        onTap(side)
                    }
                    pressed = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.removeCallbacks(longPress)
                    pressed = false
                }
            }
            true
        }
    }

    private companion object {
        const val TAG = "CountdownOverlay"
        /** Beans end above this part of the screen height on every layout seen so far. */
        const val BEAN_AREA = .20f
    }
}
