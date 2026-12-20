package studio.nigun.sound

import java.io.File
import org.junit.Test
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Presets
import studio.nigun.model.Note
import studio.nigun.model.PPQ

/**
 * The fixed phrases of docs/ORIENTAL_MODELS.md: idiomatic maqam passages for the flagship oriental
 * instruments, written as render_spec specs (same format as [SoundDemoSpec]) so any engine build
 * renders exactly the same notes, tempo and tuning:
 *
 *   ./gradlew :app:testDebugUnitTest --tests 'studio.nigun.sound.OrientalDemoExportTest'
 *   scripts/demos/render_oriental.sh [engine git revision for the "before" side]
 *
 * Rast on C: E and B a quarter tone low (-50 cents, the table's approximation). Bayati on D: E a
 * quarter tone low. Overlapping notes on the mono presets are legato (slides, finger steps).
 */
object OrientalDemoSpec {
    private const val B = PPQ
    private fun n(p: Int, beat: Double, len: Double, v: Float) = Note(p, (beat * B).toLong(), (len * B).toLong(), v)
    private val rast = FloatArray(12).also { it[4] = -50f; it[11] = -50f }
    private val bayati = FloatArray(12).also { it[4] = -50f }

    data class Demo(val name: String, val tempo: Float, val parts: List<Pair<String, List<Note>>>, val tuning: FloatArray)

    fun demos(): List<Demo> {
        val list = ArrayList<Demo>()
        // ---- oud: a Rast taqsim line (risha down/up on the quick notes), a tremolo on G, low answers,
        // then fretless slides on the mono taqsim preset (overlapping notes glide), and a closing chord
        val oud = ArrayList<Note>()
        listOf(60 to 0.0 to 0.5, 62 to 0.5 to 0.5, 64 to 1.0 to 1.0, 65 to 2.0 to 0.5, 67 to 2.5 to 1.5, 65 to 4.0 to 0.25, 64 to 4.25 to 0.25,
            62 to 4.5 to 0.5, 64 to 5.0 to 0.5, 60 to 5.5 to 1.5, 48 to 7.0 to 0.5, 55 to 7.5 to 0.5, 60 to 8.0 to 1.0)
            .forEachIndexed { i, (kt, len) -> oud += n(kt.first, kt.second, len, if (i % 2 == 0) 0.85f else 0.7f) }
        for (i in 0 until 16) oud += n(67, 9.0 + i * 0.125, 0.12, if (i % 2 == 0) 0.85f else 0.6f)
        listOf(48, 55, 60, 64).forEachIndexed { i, k -> oud += n(k, 11.0 + i * 0.04, 2.5, 0.85f) }
        val slides = listOf(n(67, 0.0, 1.1, 0.85f), n(69, 1.0, 0.6, 0.8f), n(71, 1.5, 1.1, 0.8f), n(72, 2.5, 1.6, 0.9f),
            n(71, 4.0, 0.3, 0.7f), n(69, 4.25, 0.3, 0.7f), n(67, 4.5, 1.5, 0.8f), n(64, 6.0, 1.1, 0.75f), n(62, 7.0, 0.6, 0.7f),
            n(60, 7.5, 2.0, 0.85f)).map { it.copy(start = it.start + 14 * B) }
        list += Demo("oud", 84f, listOf("world.oud" to oud, "oud.taqsim" to slides), rast)

        // ---- qanun: runs up and down Rast, a two-hand tremolo on C (alternating index fingers), octave
        // doubling (both hands, as qanun players do), an arpeggio and a held chord
        val qn = ArrayList<Note>()
        val scale = listOf(60, 62, 64, 65, 67, 69, 71, 72, 74, 76, 77, 79)
        scale.forEachIndexed { i, k -> qn += n(k, i * 0.25, 0.3, 0.75f) }
        scale.reversed().forEachIndexed { i, k -> qn += n(k, 3.0 + i * 0.25, 0.3, 0.7f) }
        for (i in 0 until 24) qn += n(72, 6.0 + i * 0.0625, 0.07, if (i % 2 == 0) 0.85f else 0.6f)
        listOf(67, 65, 64, 62, 60, 62, 64, 60).forEachIndexed { i, k -> qn += n(k, 8.0 + i * 0.5, 0.5, 0.8f); qn += n(k - 12, 8.0 + i * 0.5, 0.5, 0.7f) }
        listOf(48, 55, 60, 64, 67, 72).forEachIndexed { i, k -> qn += n(k, 12.0 + i * 0.125, 3.0 - i * 0.125, 0.8f) }
        list += Demo("qanun", 96f, listOf("world.qanun" to qn), rast)

        // ---- ney: Bayati on D, long breathy notes, finger grace notes (short legato steps), an octave
        // leap by overblowing, and a slow fall back to the tonic
        val ney = listOf(n(62, 0.0, 2.2, 0.7f), n(64, 2.0, 1.1, 0.75f), n(65, 3.0, 1.1, 0.8f), n(67, 4.0, 2.6, 0.85f),
            n(69, 6.5, 0.15, 0.75f), n(67, 6.6, 1.5, 0.8f), n(65, 8.0, 0.6, 0.7f), n(64, 8.5, 0.6, 0.7f), n(62, 9.0, 2.0, 0.75f),
            n(74, 11.5, 2.0, 0.9f), n(76, 13.4, 0.15, 0.8f), n(74, 13.5, 1.0, 0.85f), n(72, 14.5, 0.6, 0.75f), n(70, 15.0, 0.6, 0.7f),
            n(69, 15.5, 1.1, 0.75f), n(67, 16.5, 0.6, 0.7f), n(65, 17.0, 0.6, 0.7f), n(64, 17.5, 0.6, 0.7f), n(62, 18.0, 3.0, 0.75f))
        list += Demo("ney", 72f, listOf("wind.ney" to ney), bayati)

        // ---- Arabic violin: tarab slides in Rast (overlapping notes = legato slides), vibrato on the long
        // notes, then double stops on the polyphonic preset
        val vl = listOf(n(67, 0.0, 1.6, 0.8f), n(69, 1.5, 0.6, 0.75f), n(71, 2.0, 1.1, 0.8f), n(72, 3.0, 2.1, 0.85f),
            n(71, 5.0, 0.55, 0.7f), n(69, 5.5, 0.55, 0.7f), n(67, 6.0, 1.5, 0.8f), n(60, 8.0, 1.0, 0.75f), n(64, 9.0, 1.0, 0.8f),
            n(67, 10.0, 2.5, 0.9f), n(65, 12.6, 0.5, 0.7f), n(64, 13.1, 0.5, 0.7f), n(62, 13.6, 0.5, 0.7f), n(60, 14.1, 2.5, 0.8f))
        val dbl = listOf(60 to 67, 62 to 67, 64 to 67, 60 to 67).flatMapIndexed { i, (a, b) ->
            listOf(n(a, 17.0 + i * 1.0, 0.95, 0.8f), n(b, 17.0 + i * 1.0, 0.95, 0.8f)) }
        list += Demo("violin-arabic", 72f, listOf("violin.arabic.tarab" to vl, "violin.arabic.double" to dbl), rast)

        // ---- kamancheh: the same tarab line, an octave up in places (its bright register)
        val km = vl.map { if (it.pitch < 64) it.copy(pitch = it.pitch + 12) else it }
        list += Demo("kamancheh", 72f, listOf("kamancheh" to km), rast)

        // ---- santur and buzuq: a run with a mallet / plectrum tremolo
        val st = ArrayList<Note>()
        listOf(62, 64, 65, 67, 69, 70, 72, 74).forEachIndexed { i, k -> st += n(k, i * 0.25, 0.25, 0.75f) }
        for (i in 0 until 24) st += n(69, 2.5 + i * 0.0625, 0.07, if (i % 2 == 0) 0.8f else 0.6f)
        listOf(74, 72, 70, 69, 67, 65, 64, 62).forEachIndexed { i, k -> st += n(k, 4.5 + i * 0.5, 0.5, 0.8f) }
        list += Demo("santur", 96f, listOf("santur" to st), bayati)
        val bz = ArrayList<Note>()
        listOf(60, 62, 64, 65, 67, 65, 64, 62, 60).forEachIndexed { i, k -> bz += n(k, i * 0.5, 0.45, 0.8f) }
        for (i in 0 until 16) bz += n(60, 5.0 + i * 0.125, 0.12, if (i % 2 == 0) 0.8f else 0.55f)
        list += Demo("buzuq", 96f, listOf("buzuq" to bz), rast)
        return list
    }

    fun write(file: File) {
        val sb = StringBuilder()
        for (d in demos()) {
            val end = d.parts.maxOf { (_, notes) -> notes.maxOf { it.end } }
            val ticks = (end / B + 1) * B
            sb.append("demo ${d.name} ${d.tempo} $ticks ${d.tuning.joinToString(" ")}\n")
            d.parts.forEachIndexed { slot, (id, notes) ->
                val preset = Presets.byId(id) ?: error("no preset $id")
                sb.append("track $slot $id\n")
                val params = preset.toParamMap().toMutableMap()
                params[TrackParam.PAN.name] = if (d.parts.size > 1) (if (slot == 0) -0.1f else 0.1f) else 0f
                params.forEach { (k, v) -> sb.append("param $k $v\n") }
                notes.sortedBy { it.start }.forEach { sb.append("note ${it.start} ${it.length} ${it.pitch} ${it.velocity}\n") }
            }
            sb.append("end\n")
        }
        file.parentFile.mkdirs()
        file.writeText(sb.toString())
    }
}

/**
 * Writes build/sound-demos/oriental.spec (see [OrientalDemoSpec]) and build/sound-demos/presets.dump
 * (every preset's full parameter set, read by scripts/oriental/lab.py).
 */
class OrientalDemoExportTest {
    @Test fun exportSpec() {
        val f = File("build/sound-demos/oriental.spec")
        OrientalDemoSpec.write(f)
        check(f.length() > 1000)
        val sb = StringBuilder()
        for (p in Presets.all) {
            sb.append("preset ${p.id}\n")
            p.toParamMap().forEach { (k, v) -> sb.append("param $k $v\n") }
        }
        File("build/sound-demos/presets.dump").writeText(sb.toString())
    }
}
