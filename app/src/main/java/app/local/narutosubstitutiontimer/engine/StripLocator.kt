package app.local.narutosubstitutiontimer.engine

import kotlin.math.abs
import kotlin.math.min

/**
 * Finds the bean strip by itself, so there is nothing to calibrate by hand.
 *
 * Duel, training ground, notches, tablets and ninjas with an extra gauge all move the strip, but the
 * pattern stays the same: four diamonds at a fixed spacing under the health bar. A place counts only
 * when all four diamonds are clear, and it is used only after several frames agree on it.
 */
class StripLocator(private val side: Side, private val reader: StripReader = StripReader()) {
    private var candidate: StripPlace? = null
    private var hits = 0
    internal var size = 0
        private set

    fun reset() {
        candidate = null
        hits = 0
    }

    /** Searches the whole area where the strip can be. Returns a place once [CONFIRM] searches agree. */
    fun search(frame: Frame): StripPlace? {
        val found = scan(frame, full(frame, SIZES[size]))
        // One bean size per call keeps each call short. Stay on a size only as long as it finds something.
        if (found == null) size = (size + 1) % SIZES.size
        return agree(found)
    }

    /** Searches near a known place. Used when a gauge appears or disappears and pushes the strip. */
    fun searchNear(frame: Frame, place: StripPlace): StripPlace? = agree(scan(frame, near(place)))

    private fun agree(found: StripPlace?): StripPlace? {
        if (found == null) return null // A covered frame says nothing, so it does not undo earlier votes.
        val known = candidate
        if (known != null && abs(known.x - found.x) < .2f * found.spacing && abs(known.y - found.y) < .2f * found.spacing) {
            hits++
            candidate = StripPlace((known.x + found.x) / 2, (known.y + found.y) / 2, (known.spacing + found.spacing) / 2)
        } else {
            candidate = found
            hits = 1
        }
        if (hits < CONFIRM) return null
        val result = candidate
        reset()
        return result
    }

    private class Area(val x0: Float, val x1: Float, val y0: Float, val y1: Float, val spacing: Float)

    private fun full(frame: Frame, size: Float): Area {
        val unit = min(frame.height.toFloat(), frame.width * 9f / 16f)
        val s = SPACING * unit * size
        val edge0 = .05f * frame.width
        val edge1 = .22f * frame.width
        return Area(
            if (side == Side.LEFT) edge0 else frame.width - edge1,
            if (side == Side.LEFT) edge1 else frame.width - edge0,
            .07f * frame.height, .20f * frame.height,
            s
        )
    }

    private fun near(p: StripPlace) =
        Area(p.x - .2f * p.spacing, p.x + .2f * p.spacing, p.y - .95f * p.spacing, p.y + .95f * p.spacing, p.spacing)

    private fun scan(frame: Frame, area: Area): StripPlace? {
        var best: StripPlace? = null
        var bestQuality = 0f
        val step = area.spacing * COARSE
        var y = area.y0
        while (y <= area.y1) {
            var x = area.x0
            while (x <= area.x1) {
                val place = StripPlace(x, y, area.spacing)
                val q = quality(frame, place)
                if (q > bestQuality + .001f) { bestQuality = q; best = place }
                x += step
            }
            y += step
        }
        var rough = best ?: return null
        // On a six-bean strip four neighbours match at three offsets: move out to the bean by the avatar.
        repeat(StripReader.MAX_SLOTS - StripReader.SLOTS) {
            val outer = rough.copy(x = rough.slotX(side, -1))
            if (quality(frame, outer) >= GOOD) rough = outer
        }
        return refine(frame, rough)
    }

    /** All four slots must be readable. */
    private fun quality(frame: Frame, place: StripPlace): Float {
        if (!reader.allClear(frame, side, place)) return 0f
        val r = reader.read(frame, side, place)
        return if (r.clearSlots == StripReader.SLOTS && r.count != null) r.quality else 0f
    }

    /** The match is a small plateau around the true centre, so take its centre of mass. */
    private fun refine(frame: Frame, rough: StripPlace): StripPlace? {
        var sx = 0f; var sy = 0f; var ss = 0f; var weight = 0f
        val d = rough.spacing * FINE
        for (scale in floatArrayOf(.94f, .97f, 1f, 1.03f, 1.06f)) for (iy in -REACH..REACH) for (ix in -REACH..REACH) {
            val place = StripPlace(rough.x + ix * d, rough.y + iy * d, rough.spacing * scale)
            val q = quality(frame, place)
            if (q < GOOD) continue
            sx += place.x * q; sy += place.y * q; ss += place.spacing * q; weight += q
        }
        if (weight == 0f) return null
        val place = StripPlace(sx / weight, sy / weight, ss / weight)
        return if (quality(frame, place) >= GOOD) place else null
    }

    companion object {
        /** Bean spacing as a part of the 16:9 play area's height (measured: 30.4 px at 1080). */
        const val SPACING = .0281f
        private val SIZES = floatArrayOf(1f, .96f, 1.04f)
        private const val COARSE = .14f
        private const val FINE = .07f
        private const val REACH = 4
        private const val GOOD = .8f
        private const val CONFIRM = 3
    }
}
