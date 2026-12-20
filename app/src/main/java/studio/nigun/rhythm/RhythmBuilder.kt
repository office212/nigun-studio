package studio.nigun.rhythm

/**
 * Small DSL the library is written in. Each rhythm lists its main variations (a, b, c, d) and,
 * where they were written by hand, its fills, intro and ending; the rest are derived by [Autogen]
 * in the rhythm's own idiom (darbuka rolls for oriental rhythms, tom runs for a kit, snare rolls for
 * a wedding band...).
 */
class RhythmBuilder internal constructor() {
    internal val parts = ArrayList<RhythmPart>()
    internal val layers = ArrayList<OrnamentLayer>()
    /** layers derived from the skeleton (Ornaments), computed once the parts are written */
    internal val derived = ArrayList<(RhythmPart, Int, Int, Int) -> OrnamentLayer>()
    internal var source: String? = null
    /** Main A stays the bare skeleton (no layer on A by default), where the style asks for a clean A */
    internal var cleanA = false
    fun cleanA() { cleanA = true }
    /** where the skeleton comes from (shown with the rhythm, checked by SkeletonSourcesTest) */
    fun source(s: String) { source = s }
    /** A hand-written ornament layer; [on] = the MAIN labels that play it by default, e.g. "BCD". */
    fun layer(id: String, en: String, he: String, on: String, vararg l: Pair<Int, String>) {
        val m = LinkedHashMap<Int, String>()
        for ((n, s) in l) { val clean = s.filter { it != ' ' && it != '|' }; m[n] = m[n]?.let { merge(it, clean) } ?: clean }
        layers += OrnamentLayer(id, en, he, m, on.map { it.toString() }.toSet())
    }
    /** A layer derived from the A part by [Ornaments] (f gets A, steps per bar, beats, beat unit). */
    fun layer(f: (RhythmPart, Int, Int, Int) -> OrnamentLayer) { derived += f }
    private fun add(kind: PartKind, label: String, l: Array<out Pair<Int, String>>) {
        val m = LinkedHashMap<Int, String>()
        for ((n, s) in l) {
            val clean = s.filter { it != ' ' && it != '|' }
            m[n] = m[n]?.let { merge(it, clean) } ?: clean
        }
        parts += RhythmPart(kind, label, m)
    }
    /** Two strings for the same note are overlaid (the louder char wins). */
    private fun merge(a: String, b: String): String {
        require(a.length == b.length) { "merged lines differ in length" }
        return String(CharArray(a.length) { i -> if ((Rhythm.velocity(b[i]) ?: 0f) > (Rhythm.velocity(a[i]) ?: 0f)) b[i] else a[i] })
    }
    fun a(vararg l: Pair<Int, String>) = add(PartKind.MAIN, "A", l)
    fun b(vararg l: Pair<Int, String>) = add(PartKind.MAIN, "B", l)
    fun c(vararg l: Pair<Int, String>) = add(PartKind.MAIN, "C", l)
    fun d(vararg l: Pair<Int, String>) = add(PartKind.MAIN, "D", l)
    fun fill(vararg l: Pair<Int, String>) = add(PartKind.FILL, "1", l)
    fun fill2(vararg l: Pair<Int, String>) = add(PartKind.FILL, "2", l)
    fun intro(vararg l: Pair<Int, String>) = add(PartKind.INTRO, "1", l)
    fun end(vararg l: Pair<Int, String>) = add(PartKind.ENDING, "1", l)
}

/** Collects rhythms; every rhythm is validated as it is added. */
class RhythmCollector {
    val list = ArrayList<Rhythm>()

    fun r(
        id: String, en: String, he: String, style: Style, meter: String, steps: Int, tempo: Int,
        range: IntRange = (tempo * 0.8).toInt()..(tempo * 1.2).toInt(),
        swing: Float = 0f, kit: String = defaultKit(style),
        translit: String? = null, arabic: String? = null, aliases: List<String> = emptyList(),
        regions: List<String> = emptyList(), structure: String? = null,
        body: RhythmBuilder.() -> Unit,
    ) {
        val (num, den) = meter.split('/').map { it.trim().toInt() }
        val b = RhythmBuilder().apply(body)
        require(b.parts.any { it.kind == PartKind.MAIN }) { "$id has no main part" }
        for (p in b.parts) for ((n, s) in p.lines) {
            require(s.length % steps == 0 && s.isNotEmpty()) { "$id ${p.kind}${p.label} note $n: ${s.length} steps is not a multiple of $steps" }
            require(s.all { it in "Xxo.-" }) { "$id: bad char in '$s'" }
            require(s.length == p.steps) { "$id ${p.kind}${p.label}: lines of unequal length" }
            require(n in 0..127)
        }
        require(list.none { it.id == id }) { "duplicate id $id" }
        val a = b.parts.first { it.kind == PartKind.MAIN }
        val layers = b.layers + b.derived.map { it(a, steps, num, den) }
        require(layers.map { it.id }.distinct().size == layers.size) { "$id: duplicate layer ids" }
        for (ly in layers) for ((n, s) in ly.lines) {
            require(s.isNotEmpty() && s.all { it in "Xxo.-" } && (s.length % steps == 0 || steps % s.length == 0)) { "$id layer ${ly.id} note $n: bad line '$s'" }
        }
        // Main A is never the bare skeleton (round 5: Start plays A, and a bare doum-tek made every
        // oriental style sound the same): where no layer is on for A, the layers of the lowest variation
        // that has some play on A too, a step softer (OrnamentLayer.overlay soft).
        val mainLabels = b.parts.filter { it.kind == PartKind.MAIN }.map { it.label }
        val layersA = if (b.cleanA || layers.isEmpty() || layers.any { "A" in it.defaultOn }) layers
            else mainLabels.drop(1).firstNotNullOfOrNull { l -> layers.filter { l in it.defaultOn }.takeIf { it.isNotEmpty() } }
                .orEmpty().map { it.id }.toSet().let { ids -> layers.map { if (it.id in ids) it.copy(defaultOn = it.defaultOn + "A") else it } }
        // the variations play their default layers; the bare part stays as the base the switches start from
        val parts = b.parts.map { p ->
            if (p.kind != PartKind.MAIN || layersA.none { p.label in it.defaultOn }) p
            else {
                var l = p.lines
                for (ly in layersA) if (p.label in ly.defaultOn) l = OrnamentLayer.overlay(l, ly, soft = p.label == "A")
                p.copy(lines = l, base = p.lines, layerIds = layersA.filter { p.label in it.defaultOn }.map { it.id }.toSet())
            }
        }
        val raw = Rhythm(id, en, he, style, num, den, steps, tempo, range.first, range.last, swing, kit, translit, arabic,
            aliases, regions, structure, parts, layersA, b.source)
        list += Autogen.complete(raw)
    }

    companion object {
        fun defaultKit(s: Style) = when (s) {
            Style.ARABIC, Style.TURKISH, Style.AFRICAN -> "drums.world"
            Style.ELECTRONIC -> "drums.909"
            Style.HIPHOP -> "drums.808"
            Style.POP, Style.FUNK -> "drums.tight"
            else -> "drums.acoustic"
        }
    }
}

/**
 * Darbuka notation, one character per step, as drummers write it: D doum, d soft doum, T tek,
 * t soft tek, K accented ka, k ka, ',' ghost ka, S slap, s soft slap, P pop, R roll, '.'/'-' rest.
 * Spaces are ignored. The other arguments retarget the strokes, e.g. to a riq or a frame drum.
 */
fun dt(
    seq: String, doum: Int = Dn.DOUM, tek: Int = Dn.TEK, ka: Int = Dn.KA, slap: Int = Dn.SLAP,
    pop: Int = Dn.DARBUKA_POP, roll: Int = Dn.DARBUKA_ROLL,
): Array<Pair<Int, String>> {
    val s = seq.filter { it != ' ' && it != '|' }
    val lines = LinkedHashMap<Int, CharArray>()
    fun put(n: Int, i: Int, c: Char) { lines.getOrPut(n) { CharArray(s.length) { '-' } }[i] = c }
    s.forEachIndexed { i, ch ->
        when (ch) {
            'D' -> put(doum, i, 'X'); 'd' -> put(doum, i, 'o')
            'T' -> put(tek, i, 'x'); 't' -> put(tek, i, 'o')
            'K' -> put(ka, i, 'x'); 'k' -> put(ka, i, 'o'); ',' -> put(ka, i, '.')
            'S' -> put(slap, i, 'x'); 's' -> put(slap, i, 'o')
            'P' -> put(pop, i, 'x'); 'R' -> put(roll, i, 'x'); '~' -> put(roll, i, 'o')
            '.', '-' -> {}
            else -> error("unknown stroke '$ch' in $seq")
        }
    }
    return lines.map { (n, a) -> n to String(a) }.toTypedArray()
}

/** The same notation played on a riq: D/T on the skin, k/K/',' on the jingles. */
fun riq(seq: String) = dt(seq, doum = Dn.RIQ_DOUM, tek = Dn.RIQ_TAK, ka = Dn.RIQ, slap = Dn.RIQ_TAK)
/** ... on a daf or bendir. */
fun daf(seq: String) = dt(seq, doum = Dn.DAF_DOUM, tek = Dn.DAF_TAK, ka = Dn.DAF_JINGLE, slap = Dn.DAF_TAK)
fun bendir(seq: String) = dt(seq, doum = Dn.BENDIR_DOUM, tek = Dn.BENDIR_TAK, ka = Dn.BENDIR_TAK, slap = Dn.BENDIR_TAK)
/** ... on a big tabl (dabke, zaffa): doum on the skin, tak with the thin stick. */
fun tabl(seq: String) = dt(seq, doum = Dn.TABL_DOUM, tek = Dn.TABL_TAK, ka = Dn.TABL_TAK, slap = Dn.TABL_TAK)
/** ... on the frame drum (tof). */
fun frame(seq: String) = dt(seq, doum = Dn.FRAME_LO, tek = Dn.FRAME_HI, ka = Dn.FRAME_HI, slap = Dn.FRAME_HI)
