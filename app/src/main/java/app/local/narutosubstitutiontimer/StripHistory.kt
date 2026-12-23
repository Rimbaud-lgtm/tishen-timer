package app.local.narutosubstitutiontimer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import app.local.narutosubstitutiontimer.engine.DuelEngine
import app.local.narutosubstitutiontimer.engine.Frame
import app.local.narutosubstitutiontimer.engine.Side
import java.util.Locale
import kotlin.math.min

/**
 * Keeps the last seconds of both bean strips, so a miss can be looked at afterwards.
 * Only the strips are kept: no nickname, no fight. Capture thread only.
 */
class StripHistory {
    private class Entry {
        var at = 0L
        val pixels = Array(2) { ShortArray(WIDTH * HEIGHT) }
        val notes = Array(2) { "" }
    }

    private val entries = Array(CAPACITY) { Entry() }
    private var next = 0
    private var size = 0
    private var lastAt = Long.MIN_VALUE / 2

    fun add(frame: Frame, engine: DuelEngine, now: Long) {
        if (frame.width <= frame.height || now - lastAt < EVERY_MS) return
        lastAt = now
        val entry = entries[next]
        next = (next + 1) % CAPACITY
        size = min(size + 1, CAPACITY)
        entry.at = now
        for (side in Side.entries) {
            copy(frame, engine, side, entry.pixels[side.ordinal])
            val state = engine.side(side, now)
            val reading = engine.reading(side)
            entry.notes[side.ordinal] = "${reading.count ?: "?"}/${reading.clearSlots} ${state.beans ?: "-"}" +
                if (state.readyAtMs != null) " T" else ""
        }
    }

    private fun copy(frame: Frame, engine: DuelEngine, side: Side, out: ShortArray) {
        val place = engine.place(side)
        val x0: Float
        val y0: Float
        val step: Float
        if (place != null) {
            step = place.spacing * 8f / WIDTH
            y0 = place.y - HEIGHT / 2f * step
            x0 = if (side == Side.LEFT) place.x - 1.2f * place.spacing else place.x + 1.2f * place.spacing - WIDTH * step
        } else {
            // Nothing found yet: keep the whole search area below the names, only coarser.
            step = frame.width * .20f / WIDTH
            y0 = frame.height * .085f
            x0 = if (side == Side.LEFT) frame.width * .04f else frame.width * .76f
        }
        for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
            val c = frame.rgb((x0 + x * step).toInt().coerceIn(0, frame.width - 1), (y0 + y * step).toInt().coerceIn(0, frame.height - 1))
            out[y * WIDTH + x] = ((c shr 8 and 0xf800) or (c shr 5 and 0x07e0) or (c shr 3 and 0x1f)).toShort()
        }
    }

    /** Draws everything on one sheet, oldest first. Returns null when nothing was recorded. */
    fun draw(header: List<String>, now: Long): Bitmap? {
        if (size == 0) return null
        val cellW = 2 * WIDTH + 12
        val cellH = HEIGHT + 16
        val rows = (size + COLUMNS - 1) / COLUMNS
        val top = 18 * header.size + 12
        val sheet = Bitmap.createBitmap(cellW * COLUMNS, top + rows * cellH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.BLACK)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 14f }
        header.forEachIndexed { i, line -> canvas.drawText(line, 6f, 18f * (i + 1), text) }
        text.textSize = 11f
        val strip = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val argb = IntArray(WIDTH * HEIGHT)
        for (k in 0 until size) {
            val entry = entries[(next - size + k + CAPACITY) % CAPACITY]
            val x = k / rows * cellW
            val y = top + k % rows * cellH
            for (side in Side.entries) {
                val pixels = entry.pixels[side.ordinal]
                for (i in argb.indices) {
                    val p = pixels[i].toInt()
                    argb[i] = Color.rgb(p shr 8 and 0xf8, p shr 3 and 0xfc, p shl 3 and 0xf8)
                }
                strip.setPixels(argb, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
                canvas.drawBitmap(strip, (x + side.ordinal * (WIDTH + 4)).toFloat(), y + 13f, null)
            }
            canvas.drawText(String.format(Locale.ROOT, "-%.1fs  L %s   R %s", (now - entry.at) / 1000f, entry.notes[0], entry.notes[1]),
                x + 2f, y + 11f, text)
        }
        strip.recycle()
        return sheet
    }

    private companion object {
        const val WIDTH = 160
        const val HEIGHT = 44
        const val EVERY_MS = 110L
        const val CAPACITY = 108
        const val COLUMNS = 4
    }
}
