package app.local.narutosubstitutiontimer.engine

/** One substitution. [uncertainMs] is how long the strip was unreadable around the drop (0 when it was seen). */
data class Substitution(val side: Side, val from: Int, val to: Int, val atMs: Long, val uncertainMs: Long)

/**
 * Follows one side's bean count and reports when exactly one bean was spent.
 *
 * The count is remembered through a covered strip and compared again when it becomes readable, because
 * a substitution is exactly the moment when smoke, flashes and hits tend to cover the beans.
 */
class BeanTracker(private val side: Side) {
    /** Last confirmed count, or null when nothing is known. */
    var count: Int? = null
        private set
    var lastNote: String = "等待识别"
        private set

    private var seenAt = NEVER
    private var candidate = -1
    private var candidateAt = NEVER
    private var candidateLastAt = NEVER
    private var candidateHits = 0
    private var candidateSeenBefore = NEVER
    private var roseFrom = -1
    private var roseAt = NEVER
    private var pending: Substitution? = null

    fun reset(note: String = "等待识别") {
        count = null
        seenAt = NEVER
        clearCandidate()
        roseFrom = -1
        roseAt = NEVER
        pending = null
        lastNote = note
    }

    fun update(reading: StripReading, now: Long): Substitution? {
        val known = count
        if (known != null && now - seenAt > FORGET_MS && candidateHits == 0) {
            val settled = settle(now, force = true)
            reset("遮挡太久，重新识别")
            if (settled != null) return settled
        }
        val n = reading.count
        if (n == null) {
            if (candidateHits > 0 && now - candidateLastAt > CANDIDATE_GAP_MS) clearCandidate()
            val c = count
            if (c != null && candidateHits == 0 && reading.clearSlots >= 2 && reading.allows(c)) seenAt = now
            return settle(now)
        }
        val base = count
        if (base == null) {
            if (vote(n, now) >= FIRST_HITS) {
                count = n
                seenAt = now
                clearCandidate()
                lastNote = "识别到 $n 豆"
            }
            return null
        }
        if (n == base) {
            clearCandidate()
            seenAt = now
            return settle(now)
        }
        val hits = vote(n, now)
        if (n > base) {
            // The beans came back at once: the drop was a flicker, not a spent bean.
            if (pending != null && n >= pending!!.from && hits >= DROP_HITS) {
                pending = null
                count = n
                seenAt = now
                clearCandidate()
                lastNote = "瞬间闪烁，已忽略"
                return null
            }
            if (hits >= RISE_HITS && now - candidateAt >= RISE_MS) {
                roseFrom = base
                roseAt = candidateAt
                count = n
                seenAt = now
                lastNote = "$base→$n 加豆"
                clearCandidate()
            }
            return settle(now)
        }
        if (hits < DROP_HITS) return settle(now)

        val at = candidateAt
        val gap = at - candidateSeenBefore
        count = n
        seenAt = now
        clearCandidate()
        val waiting = pending
        if (waiting != null) {
            // Still falling: an ultimate or a skill drains several beans one after another.
            pending = null
            lastNote = "${waiting.from}→$n 连续耗豆，不计时"
            return null
        }
        if (roseFrom == n && at - roseAt < FLICKER_MS) {
            lastNote = "$base→$n 闪烁，已忽略"
            return null
        }
        if (base - n != 1) {
            lastNote = "$base→$n 奥义或技能，不计时"
            return null
        }
        val blind = gap > SEEN_GAP_MS
        // With a covered strip the drop happened somewhere in the gap. Counting from its start means the
        // countdown can end a moment early, but never claims a substitution is still down when it is ready.
        pending = Substitution(side, base, n, if (blind) at - gap else at, if (blind) gap else 0)
        return settle(now)
    }

    private fun settle(now: Long, force: Boolean = false): Substitution? {
        val p = pending ?: return null
        if (!force && now - p.atMs - p.uncertainMs < SETTLE_MS) return null
        pending = null
        lastNote = "${p.from}→${p.to} 替身"
        return p
    }

    private fun vote(n: Int, now: Long): Int {
        if (candidate != n || now - candidateLastAt > CANDIDATE_GAP_MS) {
            candidate = n
            candidateAt = now
            candidateHits = 0
            candidateSeenBefore = seenAt
        }
        candidateLastAt = now
        return ++candidateHits
    }

    private fun clearCandidate() {
        candidate = -1
        candidateHits = 0
    }

    companion object {
        private const val NEVER = Long.MIN_VALUE / 4
        /** How long a count is trusted while the strip cannot be read. */
        const val FORGET_MS = 2_500L
        /** A drop must hold this long, so draining skills and flickers are not taken for a substitution. */
        const val SETTLE_MS = 300L
        private const val CANDIDATE_GAP_MS = 700L
        private const val SEEN_GAP_MS = 250L
        private const val FLICKER_MS = 400L
        private const val RISE_MS = 120L
        private const val FIRST_HITS = 3
        private const val DROP_HITS = 2
        private const val RISE_HITS = 3
    }
}
