package app.local.narutosubstitutiontimer.overlay

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import app.local.narutosubstitutiontimer.domain.overlay.OverlayEdgeInsets
import app.local.narutosubstitutiontimer.domain.overlay.OverlayViewport
import kotlin.math.max

class OverlayBoundsProvider(serviceContext: Context) {
    private companion object {
        const val MAX_EDGE_SNAP_PX = 256
    }
    private val display: Display = requireNotNull(
        serviceContext.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
    )
    private val displayContext = serviceContext.createDisplayContext(display)

    val windowContext: Context =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            displayContext.createWindowContext(LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        } else {
            displayContext
        }

    val windowManager: WindowManager =
        windowContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    fun currentViewport(): OverlayViewport {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            return OverlayViewport(
                width = bounds.width().coerceAtLeast(0),
                height = bounds.height().coerceAtLeast(0)
            )
        }

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        return OverlayViewport(
            width = metrics.widthPixels.coerceAtLeast(0),
            height = metrics.heightPixels.coerceAtLeast(0)
        )
    }

    fun dragEdgeInsets(): OverlayEdgeInsets {
        val edgeSlop = ViewConfiguration.get(windowContext).scaledEdgeSlop.coerceAtLeast(0)
        val snapSlop = (edgeSlop * 3).coerceAtMost(MAX_EDGE_SNAP_PX)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val gestureInsets = windowManager.currentWindowMetrics.windowInsets.getInsets(
                WindowInsets.Type.systemGestures()
            )
            return OverlayEdgeInsets(
                leftPx = max(snapSlop, gestureInsets.left),
                topPx = max(snapSlop, gestureInsets.top),
                rightPx = max(snapSlop, gestureInsets.right),
                bottomPx = max(snapSlop, gestureInsets.bottom)
            )
        }
        return OverlayEdgeInsets(
            leftPx = snapSlop,
            topPx = snapSlop,
            rightPx = snapSlop,
            bottomPx = snapSlop
        )
    }
}