package app.local.narutosubstitutiontimer.engine

import kotlin.math.max
import kotlin.math.min

/** How strongly one bean slot looks lit or empty. Both are near 0 when the slot is covered or washed out. */
data class SlotReading(val lit: Float, val empty: Float, val outline: Float) {
    val clear: Float get() = max(lit, empty)
    /** Stricter: the surroundings are different all around, not only on most sides. Used to find the strip. */
    val distinct: Float get() = min(clear, outline)

    companion object { val UNKNOWN = SlotReading(0f, 0f, 0f) }
}

/**
 * Judges one diamond by its shape against its own surroundings, not by a fixed colour table.
 *
 * A lit bean is a bright diamond that stands out from the gap next to it, whatever its colour is.
 * An empty bean is a dark navy diamond inside a teal glow. A flash, smoke or a skill that covers the
 * slot flattens that contrast, so the slot reports "don't know" instead of a wrong answer.
 */
class SlotProbe {
    private val upper = FloatArray(3)
    private val lower = FloatArray(3)
    private val ring = FloatArray(3)
    private val point = FloatArray(3)
    private var brightestCorner = 0f

    fun read(frame: Frame, cx: Float, cy: Float, spacing: Float): SlotReading {
        val reach = spacing * .5f
        if (cx - reach < 0 || cy - reach < 0 || cx + reach >= frame.width || cy + reach >= frame.height) {
            return SlotReading.UNKNOWN
        }
        mean(frame, UPPER, cx, cy, spacing, upper)
        mean(frame, LOWER, cx, cy, spacing, lower)
        val core = max(upper[0] + lower[0], max(upper[1] + lower[1], upper[2] + lower[2])) / 2
        // Too bright for an empty bean, too dark for a lit one, or too dark for both: no need to go on.
        if (core <= 38f || core in 150f..165f) return SlotReading.UNKNOWN
        // Sparks and the light streak between full beans touch one or two ring points, so drop the
        // brightest two before averaging.
        ringMean(frame, cx, cy, spacing)

        val r = (upper[0] + lower[0]) / 2
        val g = (upper[1] + lower[1]) / 2
        val b = (upper[2] + lower[2]) / 2
        val value = max(r, max(g, b))
        val topValue = max(upper[0], max(upper[1], upper[2]))
        val luma = luma(r, g, b)
        val contrast = luma - luma(ring[0], ring[1], ring[2])

        // Navy core (b > g > r, dim) with a ring that is clearly greener than the core.
        val empty = min(
            min(ramp(b - r, 14f, 32f), ramp(104f - r, 0f, 24f)),
            min(min(ramp(150f - value, 0f, 25f), ramp(value, 38f, 58f)),
                min(ramp(ring[1] - g, 8f, 24f), ramp(b - g, 2f, 14f)))
        )
        val lit = min(
            min(ramp(value, 165f, 200f), ramp(topValue, 185f, 215f)),
            min(ramp(contrast, 28f, 55f), ramp(luma(upper[0], upper[1], upper[2]), 120f, 155f))
        )
        val outline = if (lit > empty) ramp(luma - brightestCorner, 8f, 30f) else 1f
        return SlotReading(lit * (1 - empty), empty * (1 - lit), outline)
    }

    private fun mean(frame: Frame, offsets: FloatArray, cx: Float, cy: Float, s: Float, out: FloatArray) {
        out.fill(0f)
        var i = 0
        while (i < offsets.size) {
            frame.add2x2(cx + offsets[i] * s, cy + offsets[i + 1] * s, out)
            i += 2
        }
        val n = offsets.size / 2
        for (c in 0..2) out[c] /= n
    }

    private fun ringMean(frame: Frame, cx: Float, cy: Float, s: Float) {
        ring.fill(0f)
        brightestCorner = 0f
        var best = -1f; var second = -1f
        var br = 0f; var bg = 0f; var bb = 0f; var sr = 0f; var sg = 0f; var sb = 0f
        var i = 0
        while (i < RING.size) {
            point.fill(0f)
            frame.add2x2(cx + RING[i] * s, cy + RING[i + 1] * s, point)
            for (c in 0..2) ring[c] += point[c]
            val l = luma(point[0], point[1], point[2])
            if (i >= CORNERS && l > brightestCorner) brightestCorner = l
            if (l > best) {
                second = best; sr = br; sg = bg; sb = bb
                best = l; br = point[0]; bg = point[1]; bb = point[2]
            } else if (l > second) {
                second = l; sr = point[0]; sg = point[1]; sb = point[2]
            }
            i += 2
        }
        val n = RING.size / 2 - 2
        ring[0] = (ring[0] - br - sr) / n
        ring[1] = (ring[1] - bg - sg) / n
        ring[2] = (ring[2] - bb - sb) / n
    }

    companion object {
        // Offsets in units of the bean spacing. The diamond is about .30 wide and .46 tall (half sizes).
        private val UPPER = floatArrayOf(0f, -.26f, -.07f, -.13f, .07f, -.13f, 0f, -.05f, -.13f, -.02f, .13f, -.02f)
        private val LOWER = floatArrayOf(0f, .27f, -.07f, .15f, .07f, .15f, 0f, .08f)
        // Two side points, then four corners between the diamond and its neighbours.
        private const val CORNERS = 4
        private val RING = floatArrayOf(-.41f, 0f, .41f, 0f, -.33f, -.26f, .33f, -.26f, -.33f, .26f, .33f, .26f)

        internal fun luma(r: Float, g: Float, b: Float) = .299f * r + .587f * g + .114f * b
        internal fun ramp(x: Float, lo: Float, hi: Float) = ((x - lo) / (hi - lo)).coerceIn(0f, 1f)
    }
}
