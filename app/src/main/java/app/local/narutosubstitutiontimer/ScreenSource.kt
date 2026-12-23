package app.local.narutosubstitutiontimer

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import app.local.narutosubstitutiontimer.engine.Frame
import java.nio.ByteBuffer
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Mirrors the screen into a small buffer and hands out the newest frame.
 * One per consent: Android allows a single virtual display for each permission. Capture thread only.
 */
class ScreenSource(context: Context, private val projection: MediaProjection, private val handler: Handler) {
    private val screen: Display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var contentWidth = 0
    private var contentHeight = 0
    private var lastFrameAt = 0L
    private var revivedAt = 0L
    private var pixels = ByteArray(0)

    fun start() {
        val metrics = physicalSize()
        resize(metrics.widthPixels, metrics.heightPixels)
    }

    /** Follows a rotation. On Android 14 and later the system reports the size of the shared content itself. */
    fun followScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val metrics = physicalSize()
        resize(metrics.widthPixels, metrics.heightPixels)
    }

    fun resize(width: Int, height: Int) {
        if (width <= 0 || height <= 0 || (width == contentWidth && height == contentHeight)) return
        contentWidth = width
        contentHeight = height
        val scale = min(1f, SHORT_EDGE / min(width, height).toFloat())
        val w = (width * scale / 2).roundToInt() * 2
        val h = (height * scale / 2).roundToInt() * 2
        val next = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        val old = reader
        reader = next
        lastFrameAt = SystemClock.elapsedRealtime()
        val dpi = physicalSize().densityDpi
        val current = display
        if (current == null) {
            display = projection.createVirtualDisplay("SubstitutionTimer", w, h, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, next.surface, null, handler)
        } else {
            current.surface = null
            current.resize(w, h, dpi)
            current.surface = next.surface
        }
        old?.close()
    }

    /** Runs [use] on the newest frame. Returns false when nothing on the screen changed since the last call. */
    fun latest(now: Long, use: (Frame) -> Unit): Boolean {
        val image = reader?.acquireLatestImage()
        if (image == null) {
            reviveIfStuck(now)
            return false
        }
        image.use {
            val plane = it.planes[0]
            use(copyTop(plane.buffer, it.width, it.height, plane.rowStride, plane.pixelStride))
        }
        lastFrameAt = now
        return true
    }

    private fun copyTop(from: ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int): Frame {
        val rows = (height * Frame.NEEDED).toInt()
        // The last row of a buffer may end right after its last pixel.
        val size = min(rows * rowStride, from.remaining())
        if (pixels.size < size) pixels = ByteArray(size)
        from.duplicate().get(pixels, 0, size)
        return Frame(pixels, width, height, rowStride, pixelStride, rows)
    }

    /** Some phones stop sending frames after a rotation. Attaching the surface again makes them redraw. */
    private fun reviveIfStuck(now: Long) {
        if (now - lastFrameAt < STUCK_MS || now - revivedAt < REVIVE_EVERY_MS) return
        revivedAt = now
        val surface = reader?.surface ?: return
        display?.surface = null
        display?.surface = surface
    }

    fun close() {
        display?.release()
        display = null
        reader?.close()
        reader = null
    }

    @Suppress("DEPRECATION")
    private fun physicalSize() = DisplayMetrics().also(screen::getRealMetrics)

    private companion object {
        /** Beans are about 13 px wide at this height, which is plenty, and the phone has less to copy. */
        const val SHORT_EDGE = 720
        const val STUCK_MS = 3_000L
        const val REVIVE_EVERY_MS = 10_000L
    }
}
