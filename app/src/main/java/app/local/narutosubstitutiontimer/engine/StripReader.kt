package app.local.narutosubstitutiontimer.engine

import kotlin.math.ln
import kotlin.math.min

/** Where a bean strip sits, in pixels of the current frame. [x] is the bean next to the avatar. */
data class StripPlace(val x: Float, val y: Float, val spacing: Float) {
    fun slotX(side: Side, index: Int): Float = if (side == Side.LEFT) x + index * spacing else x - index * spacing
}

/**
 * What one frame says about one side.
 *
 * [count] is set only when one count explains the frame clearly better than any other.
 * [possible] is a bit set of every count the frame does not contradict, so a half-covered strip can
 * still confirm that nothing has changed.
 * [extraSlots] is true when a fifth and a sixth bean slot are both clearly visible.
 */
data class StripReading(
    val count: Int?,
    val possible: Int,
    val clearSlots: Int,
    /** Mean clarity of the slots, with a bright patch that is not diamond shaped counted as poor. */
    val quality: Float,
    val extraSlots: Boolean = false
) {
    fun allows(n: Int) = possible and (1 shl n) != 0

    companion object {
        val COVERED = StripReading(null, -1, 0, 0f)
    }
}

/** Beans fill from the avatar outwards, so N lit beans are always N lit slots followed by empty ones. */
class StripReader(private val probe: SlotProbe = SlotProbe()) {
    private val logLit = FloatArray(MAX_SLOTS)
    private val logEmpty = FloatArray(MAX_SLOTS)
    private val scores = FloatArray(MAX_SLOTS + 1)

    /** Cheap first look for the search: most places fail on the first diamond already. */
    fun allClear(frame: Frame, side: Side, place: StripPlace): Boolean {
        for (i in 0 until SLOTS) if (probe.read(frame, place.slotX(side, i), place.y, place.spacing).clear < CLEAR) return false
        return true
    }

    fun read(frame: Frame, side: Side, place: StripPlace, slots: Int = SLOTS, lookForExtra: Boolean = false): StripReading {
        var clear = 0
        var quality = 0f
        var worst = 1f
        for (i in 0 until slots) {
            val slot = probe.read(frame, place.slotX(side, i), place.y, place.spacing)
            if (slot.clear >= CLEAR) clear++
            quality += slot.distinct
            worst = min(worst, slot.distinct)
            // An unreadable slot adds the same amount to every hypothesis, so it neither helps nor vetoes.
            logLit[i] = ln(FLOOR + slot.lit)
            logEmpty[i] = ln(FLOOR + slot.empty)
        }
        if (clear == 0) return StripReading.COVERED

        var best = Float.NEGATIVE_INFINITY
        var second = Float.NEGATIVE_INFINITY
        var bestCount = 0
        for (n in 0..slots) {
            var s = 0f
            for (i in 0 until slots) s += if (i < n) logLit[i] else logEmpty[i]
            scores[n] = s
            if (s > best) { second = best; best = s; bestCount = n } else if (s > second) second = s
        }
        // A clear slot that contradicts even the best prefix means this is not a plain bean strip.
        for (i in 0 until slots) {
            val against = if (i < bestCount) logEmpty[i] - logLit[i] else logLit[i] - logEmpty[i]
            if (against > MARGIN) return StripReading.COVERED
        }
        var possible = 0
        for (n in 0..slots) if (best - scores[n] < MARGIN) possible = possible or (1 shl n)
        val sure = best - second >= MARGIN && clear >= slots - 1
        val extra = lookForExtra && slots == SLOTS && clear == SLOTS && extraSlotsVisible(frame, side, place, bestCount)
        return StripReading(if (sure) bestCount else null, possible, clear, if (worst < CLEAR) 0f else quality / slots, extra)
    }

    private fun extraSlotsVisible(frame: Frame, side: Side, place: StripPlace, count: Int): Boolean {
        val fifth = probe.read(frame, place.slotX(side, 4), place.y, place.spacing)
        val sixth = probe.read(frame, place.slotX(side, 5), place.y, place.spacing)
        if (fifth.clear < SURE || sixth.clear < SURE) return false
        // They must continue the same prefix: nothing lit after an empty slot.
        if (count < SLOTS) return fifth.empty >= SURE && sixth.empty >= SURE
        return !(fifth.empty >= SURE && sixth.lit >= SURE)
    }

    companion object {
        const val SLOTS = 4
        const val MAX_SLOTS = 6
        private const val FLOOR = .04f
        private const val CLEAR = .5f
        private const val SURE = .8f
        private val MARGIN = ln(.45f) - ln(FLOOR)
    }
}
