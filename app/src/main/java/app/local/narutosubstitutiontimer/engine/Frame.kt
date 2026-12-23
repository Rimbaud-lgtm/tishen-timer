package app.local.narutosubstitutiontimer.engine

/** Which side of the screen a bean strip belongs to. Beans are always ordered from the avatar inwards. */
enum class Side {
    LEFT, RIGHT;

    val opposite: Side get() = if (this == LEFT) RIGHT else LEFT
}

/**
 * One RGBA_8888 picture. Everything the timer looks at sits in the top part of the screen, so [data] may
 * hold only the first rows of a [height] rows high picture. It is a plain array because the search reads
 * hundreds of thousands of pixels, and arrays are by far the fastest thing to read on a phone.
 */
class Frame(
    val data: ByteArray,
    val width: Int,
    val height: Int,
    private val rowStride: Int,
    private val pixelStride: Int = 4,
    private val rows: Int = height
) {
    init {
        require(width > 1 && rows in 2..height && pixelStride >= 3)
        require(rowStride >= width * pixelStride)
        require(data.size >= (rows - 1) * rowStride + (width - 1) * pixelStride + 3)
    }

    /** Adds the mean colour of a 2x2 box around ([x], [y]) into [out] as r, g, b. Clamps to the frame. */
    fun add2x2(x: Float, y: Float, out: FloatArray) {
        val x0 = (x - .5f).toInt().coerceIn(0, width - 2)
        val y0 = (y - .5f).toInt().coerceIn(0, rows - 2)
        val d = data
        val p = y0 * rowStride + x0 * pixelStride
        val q = p + pixelStride
        val r = p + rowStride
        val s = r + pixelStride
        out[0] += ((d[p].toInt() and 255) + (d[q].toInt() and 255) + (d[r].toInt() and 255) + (d[s].toInt() and 255)) * .25f
        out[1] += ((d[p + 1].toInt() and 255) + (d[q + 1].toInt() and 255) + (d[r + 1].toInt() and 255) + (d[s + 1].toInt() and 255)) * .25f
        out[2] += ((d[p + 2].toInt() and 255) + (d[q + 2].toInt() and 255) + (d[r + 2].toInt() and 255) + (d[s + 2].toInt() and 255)) * .25f
    }

    fun rgb(x: Int, y: Int): Int {
        val p = y.coerceAtMost(rows - 1) * rowStride + x * pixelStride
        return ((data[p].toInt() and 255) shl 16) or ((data[p + 1].toInt() and 255) shl 8) or (data[p + 2].toInt() and 255)
    }

    companion object {
        /** The part of the height that has to be in [data]: beans, round clock and the diagnostic picture. */
        const val NEEDED = .30f
    }
}
