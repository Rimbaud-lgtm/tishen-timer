package app.local.narutosubstitutiontimer.engine

/** What the overlay needs to know about one side. */
data class SideState(
    val located: Boolean,
    val beans: Int?,
    val note: String,
    /** Monotonic time at which the substitution is ready again, or null when no countdown runs. */
    val readyAtMs: Long?,
    /** True when the beans were covered around the drop, so the countdown may be early by a moment. */
    val approximate: Boolean
)

/**
 * The whole automatic timer, free of Android classes: frames go in, countdowns come out.
 * Both sides are always followed, so nothing depends on knowing who the player is.
 * Not thread safe: use it from the capture thread only.
 */
class DuelEngine(cooldownMs: Long = DEFAULT_COOLDOWN_MS) {
    var cooldownMs: Long = cooldownMs
    private val lanes = Side.entries.map { Lane(it) }
    private val clock = RoundClock()
    private var width = 0
    private var height = 0
    private var clockDueAt = Long.MIN_VALUE
    /** A full search is the only slow step, so one side does it per frame, and the sides take turns. */
    private var turn = Side.LEFT

    fun side(side: Side, now: Long): SideState = lanes[side.ordinal].state(now)

    fun place(side: Side): StripPlace? = lanes[side.ordinal].place

    /** The latest raw reading, before it is confirmed over time. Only for diagnostics. */
    fun reading(side: Side): StripReading = lanes[side.ordinal].lastReading

    /** Handles one landscape frame. Returns the substitutions that were confirmed by it. */
    fun process(frame: Frame, now: Long): List<Substitution> {
        if (frame.width <= frame.height) return emptyList()
        if (frame.width != width || frame.height != height) {
            width = frame.width
            height = frame.height
            lanes.forEach { it.forgetPlace() }
            clock.reset()
        }
        if (now >= clockDueAt) {
            clockDueAt = now + CLOCK_EVERY_MS
            if (clock.roundStarted(frame, now)) lanes.forEach { it.newRound() }
        }
        val events = lanes.mapNotNull { it.process(frame, now) }
        turn = turn.opposite
        return events
    }

    /** Android sends no frame while the picture stands still, so the last reading is still true then. */
    fun unchanged(now: Long): List<Substitution> = lanes.mapNotNull { it.accept(it.lastReading, now) }

    fun startManually(side: Side, now: Long) = lanes[side.ordinal].start(now, false)

    fun clear(side: Side) = lanes[side.ordinal].stop()

    fun reset() {
        lanes.forEach { it.stop(); it.forgetPlace() }
        clock.reset()
    }

    private inner class Lane(val side: Side) {
        var place: StripPlace? = null
            private set
        private val reader = StripReader()
        private val locator = StripLocator(side)
        private val tracker = BeanTracker(side)
        private var slots = StripReader.SLOTS
        private var extraHits = 0
        private var extraMisses = 0
        private var clearAt = 0L
        private var searchDueAt = Long.MIN_VALUE
        private var readyAt: Long? = null
        private var approximate = false
        var lastReading: StripReading = StripReading.COVERED
            private set

        fun process(frame: Frame, now: Long): Substitution? {
            val here = place
            if (here == null) {
                if (now >= searchDueAt && turn == side) {
                    searchDueAt = now + SEARCH_EVERY_MS
                    locator.search(frame)?.let { found(it, now) }
                }
                val p = place ?: return accept(StripReading.COVERED, now)
                return accept(reader.read(frame, side, p, slots), now)
            }
            var reading = reader.read(frame, side, here, slots, lookForExtra = true)
            if (reading.clearSlots >= StripReader.SLOTS - 1) {
                clearAt = now
                locator.reset()
                watchExtraSlots(frame, here, reading)
            } else if (now >= searchDueAt) {
                searchDueAt = now + NEAR_EVERY_MS
                locator.searchNear(frame, here)?.let {
                    found(it, now)
                    reading = reader.read(frame, side, it, slots)
                }
                if (now - clearAt > LOST_MS) {
                    place = null
                    locator.reset()
                }
            }
            return accept(reading, now)
        }

        private fun found(p: StripPlace, now: Long) {
            place = p
            clearAt = now
        }

        /** Six-bean ninjas: switch over only after the two extra slots have been clear for a while. */
        private fun watchExtraSlots(frame: Frame, here: StripPlace, reading: StripReading) {
            if (slots == StripReader.SLOTS) {
                extraHits = if (reading.extraSlots) extraHits + 1 else 0
                if (extraHits >= EXTRA_CONFIRM) {
                    slots = StripReader.MAX_SLOTS
                    extraMisses = 0
                    tracker.reset("识别到六豆忍者")
                }
            } else {
                val four = reader.read(frame, side, here, StripReader.SLOTS, lookForExtra = true)
                extraMisses = if (four.clearSlots == StripReader.SLOTS && !four.extraSlots) extraMisses + 1 else 0
                if (extraMisses >= EXTRA_CONFIRM) fourBeans()
            }
        }

        private fun fourBeans() {
            if (slots != StripReader.SLOTS) tracker.reset()
            slots = StripReader.SLOTS
            extraHits = 0
        }

        fun accept(reading: StripReading, now: Long): Substitution? {
            lastReading = reading
            val event = tracker.update(reading, now) ?: return null
            start(event.atMs, event.uncertainMs > 0)
            return event
        }

        fun start(at: Long, blind: Boolean) {
            readyAt = at + cooldownMs
            approximate = blind
        }

        fun stop() {
            readyAt = null
            approximate = false
        }

        fun newRound() {
            stop()
            fourBeans()
            tracker.reset("新回合")
        }

        fun forgetPlace() {
            place = null
            locator.reset()
            searchDueAt = Long.MIN_VALUE
            fourBeans()
            tracker.reset()
            lastReading = StripReading.COVERED
        }

        fun state(now: Long): SideState {
            val ready = readyAt?.takeIf { it > now }
            return SideState(place != null, tracker.count, tracker.lastNote, ready, approximate && ready != null)
        }
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS = 15_000L
        private const val SEARCH_EVERY_MS = 200L
        private const val NEAR_EVERY_MS = 100L
        private const val CLOCK_EVERY_MS = 200L
        private const val LOST_MS = 4_000L
        private const val EXTRA_CONFIRM = 8
    }
}
