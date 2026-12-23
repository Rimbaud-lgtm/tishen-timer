package app.local.narutosubstitutiontimer.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import app.local.narutosubstitutiontimer.engine.SideState
import app.local.narutosubstitutiontimer.engine.StripReader
import java.util.Locale
import kotlin.math.max

/**
 * One side's countdown, with the beans the app believes it sees underneath.
 * The beans let the player notice at a glance when recognition is not working.
 */
class CountdownView(context: Context, private val title: String) : View(context) {
    private val density = resources.displayMetrics.density
    private val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 24, 33) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val bead = Paint(Paint.ANTI_ALIAS_FLAG)
    private val diamond = Path()
    private var state: SideState? = null

    init {
        contentDescription = title
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun show(next: SideState) {
        val running = next.readyAtMs != null
        if (next == state && !running) return
        state = next
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension((78 * density).toInt(), (46 * density).toInt())

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRoundRect(0f, 0f, w, h, 10 * density, 10 * density, background)
        val s = state
        text.textSize = 24 * density
        text.color = colorOf(s)
        canvas.drawText(label(s), w / 2, h * .58f, text)
        drawBeads(canvas, s, w, h * .82f)
    }

    private fun label(s: SideState?): String {
        val ready = s?.readyAtMs ?: return if (s?.beans == null) "--" else READY
        val left = max(0L, ready - SystemClock.elapsedRealtime()) / 1000f
        return (if (s.approximate) "≈" else "") + String.format(Locale.ROOT, "%.1f", left)
    }

    private fun colorOf(s: SideState?): Int {
        val ready = s?.readyAtMs ?: return if (s?.beans == null) Color.GRAY else Color.rgb(120, 220, 150)
        return if (ready - SystemClock.elapsedRealtime() <= WARN_MS) Color.rgb(255, 110, 90) else Color.WHITE
    }

    private fun drawBeads(canvas: Canvas, s: SideState?, w: Float, y: Float) {
        val beans = s?.beans
        if (beans == null) {
            text.textSize = 9 * density
            text.color = Color.GRAY
            canvas.drawText(if (s?.located == true) COUNTING else SEARCHING, w / 2, y + 3 * density, text)
            return
        }
        val slots = max(StripReader.SLOTS, beans)
        val step = 9 * density
        for (i in 0 until slots) {
            val x = w / 2 + (i - (slots - 1) / 2f) * step
            bead.color = if (i < beans) Color.rgb(120, 215, 255) else Color.rgb(60, 72, 92)
            diamond.rewind()
            diamond.moveTo(x, y - 4.5f * density)
            diamond.lineTo(x + 3 * density, y)
            diamond.lineTo(x, y + 4.5f * density)
            diamond.lineTo(x - 3 * density, y)
            diamond.close()
            canvas.drawPath(diamond, bead)
        }
    }

    private companion object {
        const val WARN_MS = 3_000L
        const val READY = "可替"
        const val SEARCHING = "找豆条中"
        const val COUNTING = "数豆中"
    }
}
