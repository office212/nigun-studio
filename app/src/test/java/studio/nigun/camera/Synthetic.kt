package studio.nigun.camera

import kotlin.random.Random

/** Records what the gesture engine plays. Scheduled actions run immediately; their delay is recorded. */
class RecordingSink : NoteSink {
    sealed class Ev {
        data class On(val note: Int, val velocity: Float, val delayMs: Long) : Ev()
        data class Off(val note: Int, val delayMs: Long) : Ev()
        data class Bend(val semis: Float) : Ev()
        data class Expr(val v: Float) : Ev()
        data class Mod(val v: Float) : Ev()
    }
    val events = ArrayList<Ev>()
    private var delay = 0L
    override fun noteOn(note: Int, velocity: Float) { events += Ev.On(note, velocity, delay) }
    override fun noteOff(note: Int) { events += Ev.Off(note, delay) }
    override fun bend(semis: Float) { events += Ev.Bend(semis) }
    override fun expression(v: Float) { events += Ev.Expr(v) }
    override fun mod(v: Float) { events += Ev.Mod(v) }
    override fun schedule(delayMs: Long, action: () -> Unit) { val d = delay; delay = delayMs; action(); delay = d }
    val ons get() = events.filterIsInstance<Ev.On>()
    val offs get() = events.filterIsInstance<Ev.Off>()
    fun clear() = events.clear()
}

/**
 * A synthetic hand: wrist at (wx, wy), palm 0.1 image heights tall (wrist to middle knuckle),
 * fingertips given explicitly (thumb, index, middle, ring, pinky). Aspect 1 so x and y share units.
 */
object Synth {
    const val FRAME_NS = 33_333_333L

    fun hand(wx: Float, wy: Float, tips: Array<FloatArray>? = null, open: Boolean = true, score: Float = 0.95f): HandObs {
        val xy = FloatArray(Lm.COUNT * 2)
        fun set(i: Int, x: Float, y: Float) { xy[i * 2] = x; xy[i * 2 + 1] = y }
        set(Lm.WRIST, wx, wy)
        val knuckles = arrayOf(floatArrayOf(-0.06f, -0.05f), floatArrayOf(-0.03f, -0.1f), floatArrayOf(0f, -0.1f), floatArrayOf(0.03f, -0.1f), floatArrayOf(0.055f, -0.09f))
        for (f in 0..4) {
            val k = Lm.KNUCKLES[f]
            val kx = wx + knuckles[f][0]; val ky = wy + knuckles[f][1]
            set(k, kx, ky)
            val tx: Float; val ty: Float
            if (tips != null) { tx = tips[f][0]; ty = tips[f][1] }
            else if (open) { tx = kx + knuckles[f][0] * 0.5f; ty = ky - 0.09f }
            else { tx = kx; ty = ky + 0.005f }   // fist: tips folded back to the knuckles
            // intermediate joints on the straight line knuckle -> tip
            for (j in 1..3) set(k + j, kx + (tx - kx) * j / 4f, ky + (ty - ky) * j / 4f)
            set(Lm.TIPS[f], tx, ty)
        }
        // landmark 1 (thumb CMC) between wrist and thumb MCP
        set(1, (wx + xy[Lm.THUMB_MCP * 2]) / 2, (wy + xy[Lm.THUMB_MCP * 2 + 1]) / 2)
        return HandObs(xy, score)
    }

    /** Hand resting with all five fingertips on a table line at height [lineY]. */
    fun tableTips(wx: Float, lineY: Float, indexY: Float = lineY, rnd: Random? = null, noise: Float = 0f): Array<FloatArray> {
        fun n() = if (rnd == null) 0f else (rnd.nextFloat() * 2f - 1f) * noise
        val xs = floatArrayOf(-0.08f, -0.035f, 0f, 0.035f, 0.065f)
        return Array(5) { f -> floatArrayOf(wx + xs[f] + n(), (if (f == 1) indexY else lineY) + n()) }
    }

    fun frame(t: Long, vararg hands: HandObs) = HandFrame(t, hands.toList(), 1f)
}
