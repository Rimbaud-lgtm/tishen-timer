package app.local.narutosubstitutiontimer.engine

import kotlin.math.min

/**
 * Notices the start of a round: the big white clock in the middle shows "60" again.
 *
 * This file is a Kotlin port of RoundReader.java from liudao-timer (https://github.com/boyi408/liudao-timer):
 * the digit shape, the sampling grid, the thresholds and the matching all come from there. Copyright (c) 2026 Liudao Timer contributors, MIT License. See THIRD_PARTY_NOTICES.md.
 */
class RoundClock {
    private val rows = LongArray(45)
    private val bright = LongArray(45)
    private var latched = false
    private var hits = 0
    private var misses = 0
    private var lastSeenAt = Long.MIN_VALUE / 4
    private var firedAt = Long.MIN_VALUE / 4

    fun reset() {
        latched = false
        hits = 0
        misses = 0
        lastSeenAt = Long.MIN_VALUE / 4
        firedAt = Long.MIN_VALUE / 4
    }

    /** Call about every 200 ms. Returns true once per round, when "60" was read twice in a row. */
    fun roundStarted(frame: Frame, now: Long): Boolean {
        if (!showsSixty(frame)) {
            hits = 0
            if (++misses >= 3 && now - lastSeenAt >= 2_000) latched = false
            return false
        }
        misses = 0
        lastSeenAt = now
        if (latched || ++hits < 2) return false
        latched = true
        if (now - firedAt < 9_000) return false
        firedAt = now
        return true
    }

    internal fun showsSixty(frame: Frame): Boolean {
        if (frame.height < 200) return false
        // The grid is measured on a 592 px high recording with a centred 16:9 play area.
        val game = min(frame.height.toFloat(), frame.width * 9f / 16f)
        val s = game / 592f
        val top = (frame.height - game) * .5f
        for (j in rows.indices) {
            val y = (top + (38f + 1.5f * j) * s).toInt()
            var white = 0L
            var glare = 0L
            for (i in 0 until 36) {
                val c = frame.rgb((frame.width * .5f + (3 * i - 54.5f) * s).toInt(), y)
                val low = min(c shr 16 and 255, min(c shr 8 and 255, c and 255))
                if (low > 160) white = white or (1L shl i)
                if (low > 212) glare = glare or (1L shl i)
            }
            rows[j] = white
            bright[j] = glare
        }
        return matches(rows) || matches(bright)
    }

    /** Compares both digits separately, so a perfect zero cannot make up for a five read as a six. */
    private fun matches(grid: LongArray): Boolean {
        for (y in 0..10) for (x in 0..8) {
            var left = 0
            var right = 0
            for (j in SIXTY.indices) {
                val diff = (grid[y + 2 * j] ushr x).toInt() xor SIXTY[j]
                left += Integer.bitCount(diff and 0x3fff)
                right += Integer.bitCount(diff ushr 14 and 0x3fff)
                if (left > MAX_ERRORS || right > MAX_ERRORS) break
            }
            if (left <= MAX_ERRORS && right <= MAX_ERRORS) return true
        }
        return false
    }

    internal companion object {
        const val MAX_ERRORS = 38
        val SIXTY = intArrayOf(
            0x0801f80, 0x3e07fc0, 0x7e01fe0, 0x7f007f0, 0x7f803f0, 0xefc01f8,
            0xc7e00f8, 0x83f07fc, 0x81f0ffc, 0x80f187c, 0x80fb03e, 0x807b01c,
            0x807b01c, 0x407b01c, 0x407b01c, 0x20f1818, 0x39f0e78, 0x1fc07f0
        )
    }
}
