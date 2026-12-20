package studio.nigun.rhythm

import kotlin.math.roundToLong
import studio.nigun.model.Note
import studio.nigun.model.PPQ

/**
 * Drum note map shared by the whole app (GM plus the world / oriental extension). Rhythms are
 * written against these numbers so they play on any drum kit preset.
 */
object Dn {
    const val KICK2 = 35; const val KICK = 36; const val RIM = 37; const val SNARE = 38; const val CLAP = 39; const val SNARE2 = 40
    const val TOM_FLOOR = 41; const val HAT = 42; const val TOM_FLOOR2 = 43; const val PEDAL = 44; const val TOM_LOW = 45; const val OPEN_HAT = 46
    const val TOM_MID = 47; const val TOM_HIMID = 48; const val CRASH = 49; const val TOM_HIGH = 50; const val RIDE = 51; const val BELL = 53
    const val TAMB = 54; const val COWBELL = 56; const val CRASH2 = 57; const val BONGO_HI = 60; const val BONGO_LO = 61
    const val CONGA_MUTE = 62; const val CONGA_OPEN = 63; const val CONGA_LOW = 64; const val AGOGO_HI = 67; const val AGOGO_LO = 68
    const val CABASA = 69; const val SHAKER = 70; const val CLAVES = 75; const val TRI_MUTE = 80; const val TRIANGLE = 81
    const val DOUM = 84; const val TEK = 85; const val KA = 86; const val SLAP = 87; const val RIQ = 88; const val FRAME_LO = 89; const val FRAME_HI = 90
    const val TABLA_NA = 91; const val TABLA_GE = 92; const val CAJON_BASS = 93; const val CAJON_SLAP = 94; const val UDU = 95
    const val RIQ_DOUM = 96; const val RIQ_TAK = 97; const val DAF_DOUM = 98; const val DAF_TAK = 99; const val DAF_JINGLE = 100
    const val BENDIR_DOUM = 101; const val BENDIR_TAK = 102; const val MAZHAR_DOUM = 103; const val MAZHAR_JINGLE = 104
    const val SAGAT_OPEN = 105; const val SAGAT_CLOSED = 106; const val DARBUKA_ROLL = 107; const val DARBUKA_POP = 108
    const val POYK = 109; const val POYK_CYMBAL = 110; const val DOHOLLA = 111; const val TABL_DOUM = 112; const val TABL_TAK = 113
    const val KATEM_DOUM = 114; const val KATEM_TAK = 115; const val RIQ_TIK = 116; const val RIQ_SHAKE = 117

    /** English and Hebrew names of every drum note, for the step sequencer rows. */
    val names: Map<Int, Pair<String, String>> = mapOf(
        35 to ("Kick 2" to "בס 2"), 36 to ("Kick" to "בס"), 37 to ("Rim" to "רים"), 38 to ("Snare" to "סנר"), 39 to ("Clap" to "מחיאה"),
        40 to ("Snare 2" to "סנר 2"), 41 to ("Floor tom" to "טום רצפה"), 42 to ("Closed hat" to "היי-הט סגור"), 43 to ("Floor tom 2" to "טום רצפה 2"),
        44 to ("Pedal hat" to "היי-הט רגל"), 45 to ("Low tom" to "טום נמוך"), 46 to ("Open hat" to "היי-הט פתוח"), 47 to ("Mid tom" to "טום אמצעי"),
        48 to ("High-mid tom" to "טום אמצעי-גבוה"), 49 to ("Crash" to "קראש"), 50 to ("High tom" to "טום גבוה"), 51 to ("Ride" to "רייד"),
        53 to ("Ride bell" to "פעמון רייד"), 54 to ("Tambourine" to "טמבורין"), 56 to ("Cowbell" to "פעמון פרה"), 57 to ("Crash 2" to "קראש 2"),
        60 to ("Bongo high" to "בונגו גבוה"), 61 to ("Bongo low" to "בונגו נמוך"), 62 to ("Conga mute" to "קונגה מושתקת"),
        63 to ("Conga open" to "קונגה פתוחה"), 64 to ("Conga low" to "קונגה נמוכה"), 67 to ("Agogo high" to "אגוגו גבוה"),
        68 to ("Agogo low" to "אגוגו נמוך"), 69 to ("Cabasa" to "קבסה"), 70 to ("Shaker" to "שייקר"), 75 to ("Claves" to "קלאבס"),
        80 to ("Triangle mute" to "משולש סגור"), 81 to ("Triangle" to "משולש"),
        84 to ("Darbuka doum" to "דרבוקה דום"), 85 to ("Darbuka tek" to "דרבוקה טק"), 86 to ("Darbuka ka" to "דרבוקה קה"),
        87 to ("Darbuka slap" to "דרבוקה סלאפ"), 88 to ("Riq jingles" to "ריק צלצלים"), 89 to ("Frame drum low" to "תוף מסגרת נמוך"),
        90 to ("Frame drum high" to "תוף מסגרת גבוה"), 91 to ("Tabla na" to "טבלה נא"), 92 to ("Tabla ge" to "טבלה גה"),
        93 to ("Cajon bass" to "קחון בס"), 94 to ("Cajon slap" to "קחון סלאפ"), 95 to ("Udu" to "אודו"), 96 to ("Riq doum" to "ריק דום"),
        97 to ("Riq tak" to "ריק טק"), 98 to ("Daf doum" to "דף דום"), 99 to ("Daf tak" to "דף טק"), 100 to ("Daf jingles" to "דף צלצלים"),
        101 to ("Bendir doum" to "בנדיר דום"), 102 to ("Bendir tak" to "בנדיר טק"), 103 to ("Mazhar doum" to "מזהר דום"),
        104 to ("Mazhar jingles" to "מזהר צלצלים"), 105 to ("Sagat open" to "צאגאת פתוח"), 106 to ("Sagat closed" to "צאגאת סגור"),
        107 to ("Darbuka roll" to "דרבוקה גלגול"), 108 to ("Darbuka pop" to "דרבוקה פופ"), 109 to ("Poyk" to "פויק"),
        110 to ("Poyk cymbal" to "מצילת פויק"), 111 to ("Doholla doum" to "דוהולה דום"), 112 to ("Tabl doum" to "טבל דום"), 113 to ("Tabl tak" to "טבל טק"),
        114 to ("Katem doum" to "קתם דום"), 115 to ("Katem tak" to "קתם טק"), 116 to ("Riq tik" to "ריק טיק"),
        117 to ("Riq shake" to "ריק ניעור"),
    )
}

/** What a drum note does in a groove; used for uniqueness measurement and the pattern thumbnails. */
enum class DrumRole {
    /** kick, doum, frame-drum and riq bass strokes */ LOW,
    /** snare, clap, rim, tek, slap: the answer to the low stroke */ BACK,
    /** closed hats, ride, riq jingles, ka, shakers: the time layer */ TIME,
    /** open hat, crash, open sagat, poyk cymbal: the long, accented metal */ OPEN,
    /** toms, congas, bongos, tabla, udu: pitched hand and stick drums */ HAND,
    /** cowbell, agogo, claves, triangle, ride bell: the bell patterns */ BELL;

    companion object {
        private val low = setOf(35, 36, 84, 89, 92, 93, 96, 98, 101, 103, 109, 111, 112, 114)
        private val back = setOf(37, 38, 39, 40, 85, 87, 90, 94, 97, 99, 102, 113, 108, 107, 115)
        private val time = setOf(42, 44, 51, 54, 69, 70, 86, 88, 104, 106, 116, 117)
        private val open = setOf(46, 49, 57, 105, 110, 100)
        private val bell = setOf(53, 56, 67, 68, 75, 80, 81)
        fun of(note: Int): DrumRole = when (note) {
            in low -> LOW; in back -> BACK; in time -> TIME; in open -> OPEN; in bell -> BELL; else -> HAND
        }
    }
}

enum class Style(val en: String, val he: String, val oriental: Boolean = false) {
    ARABIC("Arabic", "ערבי", true),
    TURKISH("Turkish, Greek & Balkan", "טורקי, יווני ובלקני", true),
    MIZRAHI("Mizrahi", "מזרחית", true),
    HASIDIC("Hasidic & wedding", "חסידי וחתונות"),
    KLEZMER("Klezmer", "כליזמר"),
    POP("Pop", "פופ"),
    ROCK("Rock", "רוק"),
    METAL("Metal & punk", "מטאל ופאנק-רוק"),
    JAZZ("Jazz", "ג'אז"),
    LATIN("Latin", "לטיני"),
    FUNK("Funk, soul & R&B", "פאנק, סול ו-R&B"),
    ELECTRONIC("Electronic", "אלקטרוני"),
    HIPHOP("Hip-hop", "היפ הופ"),
    REGGAE("Reggae & Caribbean", "רגאיי וקריבי"),
    AFRICAN("African", "אפריקאי"),
    FOLK("Country, folk & blues", "קאנטרי, פולק ובלוז");
    fun label(hebrew: Boolean) = if (hebrew) he else en
}

enum class PartKind { MAIN, FILL, INTRO, ENDING }

/**
 * One part of a rhythm: per drum note, a step string. 'X' accent 1.0, 'x' 0.8, 'o' 0.55, '.' ghost 0.3,
 * '-' rest. The string may span several bars (length = stepsPerBar * bars).
 */
data class RhythmPart(
    val kind: PartKind, val label: String, val lines: Map<Int, String>, val generated: Boolean = false,
    /** the lines without any ornament layer (null = [lines] has no layer in it) */
    val base: Map<Int, String>? = null,
    /** ornament layers ([Rhythm.layers] ids) merged into [lines] by default */
    val layerIds: Set<String> = emptySet(),
) {
    val steps: Int get() = lines.values.firstOrNull()?.length ?: 0
}

/**
 * A layer of ornaments a player adds over the skeleton (ka fills, tek-ka sixteenths, rolls, riq
 * shakes, sagat...). Written on the rhythm's grid, one cycle long or tiled. A stroke of the layer
 * is added only where the same instrument does not already strike (a darbuka has one hand at a
 * time on that step), so switching a layer on never moves or removes a skeleton stroke, and
 * switching it off gives back exactly the part without it. [defaultOn]: the MAIN variation labels
 * that play it unless the player switches it.
 */
data class OrnamentLayer(
    val id: String,
    val en: String,
    val he: String,
    val lines: Map<Int, String>,
    val defaultOn: Set<String> = emptySet(),
) {
    companion object {
        /** Strokes of one instrument exclude each other on a step (one hand, one skin). */
        fun instrumentOf(n: Int): Int = when (n) {
            Dn.DOUM, Dn.TEK, Dn.KA, Dn.SLAP, Dn.DARBUKA_ROLL, Dn.DARBUKA_POP -> 1
            Dn.RIQ, Dn.RIQ_DOUM, Dn.RIQ_TAK -> 2
            Dn.TABL_DOUM, Dn.TABL_TAK -> 3
            Dn.SAGAT_OPEN, Dn.SAGAT_CLOSED -> 4
            Dn.DAF_DOUM, Dn.DAF_TAK, Dn.DAF_JINGLE -> 5
            Dn.BENDIR_DOUM, Dn.BENDIR_TAK -> 6
            Dn.MAZHAR_DOUM, Dn.MAZHAR_JINGLE -> 7
            else -> 1000 + n
        }

        /** One step softer: how a layer plays on Main A (lighter than the other variations, never bare). */
        fun soften(c: Char): Char = when (c) { 'X' -> 'x'; 'x' -> 'o'; 'o' -> '.'; else -> c }

        /** [lines] with [layer] laid over them (tiled to their length); [soft]: its strokes a step softer (Main A). */
        fun overlay(lines: Map<Int, String>, layer: OrnamentLayer, soft: Boolean = false): Map<Int, String> {
            val len = lines.values.firstOrNull()?.length ?: return lines
            val g = LinkedHashMap<Int, CharArray>()
            lines.forEach { (n, s) -> g[n] = s.toCharArray() }
            for ((n, s) in layer.lines) {
                if (s.isEmpty()) continue
                val inst = instrumentOf(n)
                for (i in 0 until len) {
                    val c = s[i % s.length].let { if (soft) soften(it) else it }
                    if (c == '-') continue
                    if (g.any { (m, a) -> instrumentOf(m) == inst && a[i] != '-' }) continue
                    g.getOrPut(n) { CharArray(len) { '-' } }[i] = c
                }
            }
            return g.mapValues { String(it.value) }
        }
    }
}

data class Rhythm(
    val id: String,
    val en: String,
    val he: String,
    val style: Style,
    val num: Int,
    val den: Int,
    val stepsPerBar: Int,
    val tempo: Int,
    val tempoMin: Int,
    val tempoMax: Int,
    /** 0 = straight, 1 = full triplet swing of the odd grid steps */
    val swing: Float = 0f,
    val kit: String = "drums.acoustic",
    /** Latin transliteration of the native name (Arabic, Turkish, Yiddish), if any */
    val translit: String? = null,
    /** Arabic script name for Arabic rhythms */
    val arabic: String? = null,
    val aliases: List<String> = emptyList(),
    val regions: List<String> = emptyList(),
    /** Skeleton in dum/tek notation on the rhythm's own grid, e.g. "D T - T D - T -" */
    val structure: String? = null,
    val parts: List<RhythmPart>,
    /** ornament layers the player can switch on and off (see [OrnamentLayer]) */
    val layers: List<OrnamentLayer> = emptyList(),
    /** where the skeleton comes from (book, page), for the rhythm's info */
    val source: String? = null,
) {
    val meter: String get() = "$num/$den"
    val barTicks: Long get() = PPQ * 4L * num / den
    fun name(hebrew: Boolean) = if (hebrew) he else en
    fun parts(kind: PartKind) = parts.filter { it.kind == kind }
    val mains: List<RhythmPart> get() = parts(PartKind.MAIN)
    val main: RhythmPart get() = mains.first()
    fun bars(part: RhythmPart): Int = maxOf(1, part.steps / stepsPerBar)
    fun cycleTicks(part: RhythmPart = main): Long = barTicks * bars(part)

    /** Tick of step i of a part, with swing applied to the odd steps of each pair. */
    fun stepTick(i: Int): Long {
        val step = barTicks.toDouble() / stepsPerBar
        var t = i * step
        if (swing > 0f && i % 2 == 1 && swingable) t += swing * step / 3.0
        return t.roundToLong()
    }

    /** Swing only makes sense where steps pair up inside a beat (simple meters on an even grid). */
    private val swingable: Boolean get() = stepsPerBar % 2 == 0 && (stepsPerBar / num) % 2 == 0

    /** The part as normal clip notes, starting at tick 0. */
    fun notes(part: RhythmPart = main): List<Note> {
        val step = barTicks.toDouble() / stepsPerBar
        val len = (step * 0.9).toLong().coerceAtLeast(1)
        val out = ArrayList<Note>()
        for ((pitch, line) in part.lines) line.forEachIndexed { i, c ->
            velocity(c)?.let { out += Note(pitch, stepTick(i), len, it) }
        }
        return out.sortedWith(compareBy({ it.start }, { it.pitch }))
    }

    fun layer(id: String): OrnamentLayer? = layers.firstOrNull { it.id == id }

    /** [part] with exactly the layers [on] (and no other) over its skeleton. */
    fun resolve(part: RhythmPart, on: Set<String>): RhythmPart {
        if (layers.isEmpty() || part.kind != PartKind.MAIN) return part
        var l = part.base ?: part.lines
        for (ly in layers) if (ly.id in on) l = OrnamentLayer.overlay(l, ly, soft = part.label == "A")
        return part.copy(lines = l, base = part.base ?: part.lines, layerIds = on.filter { layer(it) != null }.toSet())
    }

    /** The layers [part] plays with the player's switches [overrides] (layer id -> on/off; absent = the part's default). */
    fun layersOn(part: RhythmPart, overrides: Map<String, Boolean>): Set<String> =
        layers.map { it.id }.filter { overrides[it] ?: (it in part.layerIds) }.toSet()

    /** The whole rhythm with the player's layer switches applied to every main variation. */
    fun withLayers(overrides: Map<String, Boolean>): Rhythm {
        if (overrides.isEmpty() || layers.isEmpty()) return this
        return copy(parts = parts.map { p -> if (p.kind == PartKind.MAIN) resolve(p, layersOn(p, overrides)) else p })
    }

    companion object {
        fun velocity(c: Char): Float? = when (c) { 'X' -> 1f; 'x' -> 0.8f; 'o' -> 0.55f; '.' -> 0.3f; else -> null }
    }
}
