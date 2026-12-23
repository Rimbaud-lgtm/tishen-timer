import app.local.narutosubstitutiontimer.engine.*
import java.io.DataInputStream
import java.io.EOFException

/**
 * Replays a landscape screen recording through the same engine the app uses, on a PC.
 *
 *   replay <video> [height=720] [stepMs=60] [offsetMs=0] [verbose]
 *
 * Needs ffmpeg on the PATH. Nothing is written to disk.
 */
fun frames(video: String, height: Int, stepMs: Int, offsetMs: Int, filter: String = "", onFrame: (Frame, Long) -> Unit) {
    val probe = ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
        "stream=width,height:stream_side_data=rotation", "-of", "default=nw=1", video).start()
    val info = probe.inputStream.bufferedReader().readLines().associate { it.substringBefore('=') to it.substringAfter('=') }
    var w = info.getValue("width").toInt()
    var h = info.getValue("height").toInt()
    if ((info["rotation"]?.toInt() ?: 0) % 180 != 0) { val t = w; w = h; h = t }
    val outW = Math.round(w * height / h.toFloat() / 2) * 2
    val vf = "fps=1000/$stepMs,${filter}scale=$outW:$height"
    val process = ProcessBuilder("ffmpeg", "-v", "error", "-ss", "${offsetMs / 1000.0}", "-i", video, "-vf", vf,
        "-f", "rawvideo", "-pix_fmt", "rgba", "-").redirectError(ProcessBuilder.Redirect.INHERIT).start()
    val input = DataInputStream(process.inputStream.buffered(1 shl 20))
    val bytes = ByteArray(outW * height * 4)
    var i = 0
    while (true) {
        try { input.readFully(bytes) } catch (_: EOFException) { break }
        onFrame(Frame(bytes, outW, height, outW * 4), offsetMs + i++ * stepMs.toLong())
    }
    process.waitFor()
}

fun main(args: Array<String>) {
    val engine = DuelEngine()
    val verbose = "verbose" in args
    val numbers = args.drop(1).mapNotNull { it.toIntOrNull() }
    var last = ""
    var spent = 0L
    var n = 0
    frames(args[0], numbers.getOrElse(0) { 720 }, numbers.getOrElse(1) { 60 }, numbers.getOrElse(2) { 0 }) { frame, t ->
        val started = System.nanoTime()
        val events = engine.process(frame, t)
        spent += System.nanoTime() - started
        n++
        events.forEach { println("%8.2f  SUBSTITUTION %s %d->%d at %.2f%s".format(t / 1000.0, it.side, it.from, it.to,
            it.atMs / 1000.0, if (it.uncertainMs > 0) " (covered ${it.uncertainMs} ms)" else "")) }
        val line = Side.entries.joinToString("   ") { s ->
            val state = engine.side(s, t)
            "$s ${state.beans ?: "-"} ${state.note} ${engine.place(s)?.let { "@%.1f,%.1f/%.2f".format(it.x, it.y, it.spacing) } ?: ""}"
        }
        if (verbose && line != last) { println("%8.2f  %s".format(t / 1000.0, line)); last = line }
    }
    println("$n frames, %.2f ms per frame".format(spent / 1e6 / n))
}
