package studio.nigun.instruments

import studio.nigun.model.Note
import studio.nigun.model.PPQ

/** A row of the step sequencer: one drum sound. */
data class DrumRow(val note: Int, val en: String, val he: String)

object DrumKits {
    val standardRows = listOf(
        DrumRow(36, "Kick", "בס"), DrumRow(38, "Snare", "סנר"), DrumRow(39, "Clap", "מחיאה"),
        DrumRow(37, "Rim", "רים"), DrumRow(42, "Closed hat", "היי-הט סגור"), DrumRow(46, "Open hat", "היי-הט פתוח"),
        DrumRow(44, "Pedal hat", "היי-הט רגל"), DrumRow(45, "Low tom", "טום נמוך"), DrumRow(47, "Mid tom", "טום אמצעי"),
        DrumRow(50, "High tom", "טום גבוה"), DrumRow(49, "Crash", "קראש"), DrumRow(51, "Ride", "רייד"),
        DrumRow(56, "Cowbell", "פעמון פרה"), DrumRow(54, "Tambourine", "טמבורין"), DrumRow(70, "Shaker", "שייקר"),
        DrumRow(75, "Claves", "קלאבס"),
    )
    val worldRows = listOf(
        DrumRow(84, "Darbuka doum", "דרבוקה דום"), DrumRow(85, "Darbuka tek", "דרבוקה טק"), DrumRow(86, "Darbuka ka", "דרבוקה קה"),
        DrumRow(87, "Darbuka slap", "דרבוקה סלאפ"), DrumRow(88, "Riq", "ריק"), DrumRow(89, "Frame drum low", "תוף מסגרת נמוך"),
        DrumRow(90, "Frame drum high", "תוף מסגרת גבוה"), DrumRow(91, "Tabla na", "טבלה נא"), DrumRow(92, "Tabla ge", "טבלה גה"),
        DrumRow(93, "Cajon bass", "קחון בס"), DrumRow(94, "Cajon slap", "קחון סלאפ"), DrumRow(95, "Udu", "אודו"),
        DrumRow(63, "Conga high", "קונגה גבוהה"), DrumRow(64, "Conga low", "קונגה נמוכה"), DrumRow(60, "Bongo", "בונגו"),
        DrumRow(70, "Shaker", "שייקר"),
    )
    /** Arabic / Middle Eastern ensemble: darbuka strokes first, then the frame drums, jingles and cymbals. */
    val orientalRows = listOf(
        DrumRow(84, "Darbuka doum", "דרבוקה דום"), DrumRow(85, "Darbuka tek", "דרבוקה טק"), DrumRow(86, "Darbuka ka", "דרבוקה קה"),
        DrumRow(87, "Darbuka slap", "דרבוקה סלאפ"), DrumRow(107, "Darbuka roll", "דרבוקה טרר"), DrumRow(108, "Darbuka pop", "דרבוקה פופ"),
        DrumRow(111, "Doholla doum", "דוחולה דום"), DrumRow(96, "Riq doum", "ריק דום"), DrumRow(97, "Riq tak", "ריק טק"),
        DrumRow(88, "Riq jingles", "ריק צלצולים"), DrumRow(116, "Riq tik", "ריק טיק"), DrumRow(117, "Riq shake", "ריק ניעור"),
        DrumRow(98, "Daf doum", "דף דום"), DrumRow(99, "Daf tak", "דף טק"),
        DrumRow(100, "Daf shake", "דף ניעור"), DrumRow(101, "Bendir doum", "בנדיר דום"), DrumRow(102, "Bendir tak", "בנדיר טק"),
        DrumRow(103, "Mazhar doum", "מזהר דום"), DrumRow(104, "Mazhar jingles", "מזהר צלצולים"), DrumRow(112, "Tabl doum", "תבל דום"),
        DrumRow(113, "Tabl tak", "תבל טק"), DrumRow(114, "Katem doum", "קתם דום"), DrumRow(115, "Katem tak", "קתם טק"),
        DrumRow(105, "Sagat open", "צאגאת פתוח"), DrumRow(106, "Sagat closed", "צאגאת סגור"),
    )
    /** Hasidic / klezmer wedding band: kit, poyk and its cymbal, splashy crash. */
    val weddingRows = listOf(
        DrumRow(36, "Kick", "בס"), DrumRow(38, "Snare", "סנר"), DrumRow(109, "Poyk", "פויק"), DrumRow(110, "Poyk cymbal", "מצלת פויק"),
        DrumRow(42, "Closed hat", "היי-הט סגור"), DrumRow(46, "Open hat", "היי-הט פתוח"), DrumRow(49, "Splash crash", "קראש ספלאש"),
        DrumRow(39, "Clap", "מחיאה"), DrumRow(37, "Rim", "רים"), DrumRow(45, "Low tom", "טום נמוך"), DrumRow(50, "High tom", "טום גבוה"),
        DrumRow(51, "Ride", "רייד"), DrumRow(54, "Tambourine", "טמבורין"), DrumRow(112, "Tabl doum", "תבל דום"),
        DrumRow(84, "Darbuka doum", "דרבוקה דום"), DrumRow(85, "Darbuka tek", "דרבוקה טק"),
    )
    /**
     * Rows for the kit knob (K1). Nine positions: 0 acoustic, 1/8 wedding, 2/8 808, 3/8 jazz, 4/8 909, 5/8 rock,
     * 6/8 lo-fi, 7/8 oriental ensemble, 1 world (clay darbuka). The five original kits keep their old knob values.
     */
    fun rowsForKit(kitKnob: Float): List<DrumRow> = when (Math.round(kitKnob.coerceIn(0f, 1f) * 8)) {
        8 -> worldRows + standardRows.take(6)
        7 -> orientalRows + standardRows.take(4)
        1 -> weddingRows + standardRows.filter { r -> weddingRows.none { it.note == r.note } }
        else -> standardRows + worldRows.take(4)
    }

    /**
     * Step patterns. Each line: note to steps, where 'X' = accent (1.0), 'x' = 0.8, 'o' = 0.55, '.' = ghost (0.3),
     * '-' = rest. Steps are 16th notes unless the pattern says otherwise.
     */
    data class Pattern(val id: String, val en: String, val he: String, val stepsPerBar: Int, val beatsPerBar: Int,
                       val tempo: Int, val swing: Float, val lines: Map<Int, String>, val kit: String = "drums.acoustic")

    val patterns = listOf(
        Pattern("rock", "Rock", "רוק", 16, 4, 118, 0f, mapOf(
            36 to "X-------x-x-----", 38 to "----X-------X---", 42 to "x-o-x-o-x-o-x-o-", 49 to "X---------------")),
        Pattern("pop", "Pop", "פופ", 16, 4, 104, 0f, mapOf(
            36 to "X-----x-x-------", 38 to "----X-------X---", 39 to "----x-------x---", 42 to "x-x-x-x-x-x-x-x-", 70 to "o.o.o.o.o.o.o.o."),
            kit = "drums.tight"),
        Pattern("hiphop", "Boom Bap", "בום באפ", 16, 4, 90, 0.18f, mapOf(
            36 to "X------x-xx-----", 38 to "----X--.----X--.", 42 to "x-o-x-o-x-o-x-oo")),
        Pattern("trap", "Trap", "טראפ", 16, 4, 140, 0f, mapOf(
            36 to "X------x--x-----", 39 to "--------X-------", 42 to "xoxoxoxoxxxoxoxx", 46 to "-------------o--"), kit = "drums.808"),
        Pattern("house", "House", "האוס", 16, 4, 124, 0f, mapOf(
            36 to "X---X---X---X---", 39 to "----X-------X---", 46 to "--x---x---x---x-", 42 to "x-x-x-x-x-x-x-x-"), kit = "drums.909"),
        Pattern("disco", "Disco", "דיסקו", 16, 4, 116, 0f, mapOf(
            36 to "X---X---X---X---", 38 to "----X-------X---", 46 to "--x---x---x---x-", 54 to "x.x.x.x.x.x.x.x.")),
        Pattern("funk", "Funk", "פאנק", 16, 4, 100, 0.1f, mapOf(
            36 to "X--x--x---x--x--", 38 to "----X--.-.--X--.", 42 to "xoxoxoxoxoxoxoxo")),
        Pattern("reggaeton", "Reggaeton", "רגאטון", 16, 4, 95, 0f, mapOf(
            36 to "X---x---X---x---", 38 to "---x--x----x--x-", 42 to "x-x-x-x-x-x-x-x-"), kit = "drums.808"),
        Pattern("lofi", "Lo-fi", "לו-פיי", 16, 4, 82, 0.25f, mapOf(
            36 to "X-------x-x-----", 38 to "----X-------X---", 42 to "x-o-x-o-x-o-x-o-", 70 to "--.---.---.---.-"), kit = "drums.lofi"),
        Pattern("bossa", "Bossa Nova", "בוסה נובה", 16, 4, 130, 0f, mapOf(
            36 to "X--x-x--X--x-x--", 37 to "x--x--x---x--x--", 42 to "xoxoxoxoxoxoxoxo")),
        Pattern("maqsum", "Maqsum", "מקסום", 16, 4, 100, 0f, mapOf(
            84 to "X-------X-------", 85 to "--x---x-----x---", 86 to "----.-.-.-.--.-.", 88 to "x-o-x-o-x-o-x-o-"), kit = "drums.world"),
        Pattern("baladi", "Baladi", "בלדי", 16, 4, 96, 0f, mapOf(
            84 to "X-X-----X-------", 85 to "------x-----x---", 86 to "----.---.-.--.-.", 88 to "x---x---x---x---"), kit = "drums.world"),
        Pattern("saidi", "Saidi", "סעידי", 16, 4, 104, 0f, mapOf(
            84 to "X-----X-X-------", 85 to "--x---------x---", 86 to "-.--.-.---.--.-.", 89 to "X-------X-------"), kit = "drums.world"),
        Pattern("ayoub", "Ayoub", "איוב", 16, 4, 120, 0f, mapOf(
            84 to "X---X---X---X---", 86 to "---.---.---.---.", 85 to "------x-------x-", 88 to "x-x-x-x-x-x-x-x-"), kit = "drums.world"),
        Pattern("waltz", "Waltz 3/4", "ואלס 3/4", 12, 3, 150, 0f, mapOf(
            36 to "X-----------", 42 to "----x---x---", 38 to "----o---o---")),
        Pattern("sixeight", "6/8 Ballad", "בלדה 6/8", 12, 6, 70, 0f, mapOf(
            36 to "X-----x-----", 38 to "------X-----", 42 to "x-x-x-x-x-x-")),
    )

    private fun vel(c: Char): Float? = when (c) {
        'X' -> 1f; 'x' -> 0.8f; 'o' -> 0.55f; '.' -> 0.3f; else -> null
    }

    /** Notes of one bar of a pattern, in clip-local ticks. `barTicks` adapts to the time signature. */
    fun notesFor(p: Pattern, barTicks: Long): List<Note> {
        val step = barTicks / p.stepsPerBar
        val out = ArrayList<Note>()
        for ((note, line) in p.lines) {
            line.forEachIndexed { i, c ->
                vel(c)?.let { v -> out += Note(note, i * step, (step * 0.9).toLong().coerceAtLeast(1), v) }
            }
        }
        return out.sortedBy { it.start }
    }

    fun stepTicks(barTicks: Long, stepsPerBar: Int) = barTicks / stepsPerBar
    @Suppress("unused") private val sixteenth = PPQ / 4
}
