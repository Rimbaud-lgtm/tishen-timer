package app.local.narutosubstitutiontimer.engine

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Paints a made-up match screen: a noisy background, both health bars and both bean strips.
 * The shapes and colours follow measurements of real screenshots, but nothing here is game art.
 */
class Hud(val width: Int, val height: Int, seed: Int = 1) {
    enum class Colour { BLUE, GOLD, RED, PURPLE }

    private val unit = minOf(height.toFloat(), width * 9f / 16f)
    var spacing = .0281f * unit
    /** Distance of the first bean from its own screen edge, and height of the strip. */
    var edge = .1325f * width
    var y = floatArrayOf(.115f * height, .115f * height)
    var beans = intArrayOf(2, 2)
    var slots = intArrayOf(4, 4)
    var colour: Colour? = null
    /** Slots hidden by an effect, and what the effect looks like. */
    var covered: Map<Side, IntRange> = emptyMap()
    var cover = 0xffffff
    var dim = 1f
    var hudVisible = true
    var clockShowsSixty = false

    private val bytes = ByteArray(width * height * 4) { if (it % 4 == 3) -1 else 40 }
    private val random = Random(seed)

    fun x(side: Side, slot: Int) = if (side == Side.LEFT) edge + slot * spacing else width - edge - slot * spacing

    fun frame(): Frame {
        val top = (.24f * height).toInt()
        val shift = random.nextInt(400)
        for (y in 0 until top) for (x in 0 until width) {
            val v = 40 + (x + shift) / 37 % 5 * 12 + y / 29 % 3 * 9
            put(x, y, v, v + 14, v + 18)
        }
        if (hudVisible) for (side in Side.entries) strip(side)
        if (clockShowsSixty) sixty()
        return Frame(bytes, width, height, width * 4)
    }

    private fun strip(side: Side) {
        val s = side.ordinal
        val cy = y[s]
        for (i in 0 until slots[s]) {
            val lit = i < beans[s]
            val colour = colour ?: if (beans[s] >= 4) Colour.GOLD else Colour.BLUE
            bean(x(side, i), cy, lit, colour)
        }
        val hidden = covered[side] ?: return
        for (i in hidden) fill(x(side, i) - spacing * .55f, cy - spacing, x(side, i) + spacing * .55f, cy + spacing, cover)
    }

    private fun bean(cx: Float, cy: Float, lit: Boolean, colour: Colour) {
        val r = (spacing * .8f).roundToInt()
        for (dy in -r..r) for (dx in -r..r) {
            val px = (cx + dx).roundToInt()
            val py = (cy + dy).roundToInt()
            val d = abs(px - cx) / (.30f * spacing) + abs(py - cy) / (.46f * spacing)
            if (d <= 1f) {
                val upper = py < cy
                val c = if (!lit) 0x1c335f else when (colour) {
                    Colour.BLUE -> if (upper) 0xe8ffff else 0x40d4f4
                    Colour.GOLD -> if (upper) 0xfff020 else 0xffa818
                    Colour.RED -> if (upper) 0xffb0a0 else 0xff5a48
                    Colour.PURPLE -> if (upper) 0xf0c8ff else 0xc878ff
                }
                put(px, py, c)
            } else if (d < 2f) {
                val glow = if (!lit) 0x1a8088 else when (colour) {
                    Colour.BLUE -> 0x0a2a96
                    Colour.GOLD -> 0xb04020
                    Colour.RED -> 0x701410
                    Colour.PURPLE -> 0x3a1060
                }
                blend(px, py, glow, 2f - d)
            }
        }
    }

    private fun sixty() {
        val s = unit / 592f
        val top = (height - unit) * .5f
        for (j in RoundClock.SIXTY.indices) for (i in 0 until 28) {
            if (RoundClock.SIXTY[j] ushr i and 1 == 0) continue
            val cx = width * .5f + (3 * (i + 4) - 54.5f) * s
            val cy = top + (38f + 1.5f * (2 * j + 4)) * s
            fill(cx - 1.5f * s, cy - 1.5f * s, cx + 1.5f * s, cy + 1.5f * s, 0xffffff)
        }
    }

    private fun fill(x0: Float, y0: Float, x1: Float, y1: Float, c: Int) {
        for (y in y0.roundToInt()..y1.roundToInt()) for (x in x0.roundToInt()..x1.roundToInt()) put(x, y, c)
    }

    private fun blend(x: Int, y: Int, c: Int, a: Float) {
        if (x !in 0 until width || y !in 0 until height) return
        val p = (y * width + x) * 4
        fun mix(i: Int, v: Int) = ((bytes[p + i].toInt() and 255) / dim * (1 - a) + v * a).toInt().coerceIn(0, 255)
        put(x, y, mix(0, c shr 16 and 255), mix(1, c shr 8 and 255), mix(2, c and 255))
    }

    private fun put(x: Int, y: Int, c: Int) = put(x, y, c shr 16 and 255, c shr 8 and 255, c and 255)

    private fun put(x: Int, y: Int, r: Int, g: Int, b: Int) {
        if (x !in 0 until width || y !in 0 until height) return
        val p = (y * width + x) * 4
        bytes[p] = (r * dim).toInt().toByte()
        bytes[p + 1] = (g * dim).toInt().toByte()
        bytes[p + 2] = (b * dim).toInt().toByte()
        bytes[p + 3] = -1
    }
}

/** Runs the engine over a painted match, one frame every 60 ms. */
class Match(val hud: Hud = Hud(1592, 720), val engine: DuelEngine = DuelEngine()) {
    var now = 10_000L
        private set
    val events = mutableListOf<Substitution>()

    fun play(ms: Long, stepMs: Long = 60): Match {
        val end = now + ms
        while (now < end) {
            events += engine.process(hud.frame(), now)
            now += stepMs
        }
        return this
    }

    fun beans(side: Side) = engine.side(side, now).beans
    fun remaining(side: Side) = engine.side(side, now).readyAtMs?.minus(now)
}
