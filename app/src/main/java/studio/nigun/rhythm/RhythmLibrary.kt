package studio.nigun.rhythm

import java.text.Normalizer

/** Every built-in rhythm, plus search and filtering. */
object RhythmLibrary {
    /** the 272 rhythms that ship with the app */
    val builtIn: List<Rhythm> by lazy {
        RhythmCollector().apply {
            arabic(); turkish(); mizrahi(); klezmer(); hasidic()
            pop(); rock(); metal(); jazz(); latin(); funk(); electronic(); hiphop(); reggae(); african(); folk()
        }.list.toList()
    }
    /** rhythms the player saved from the step sequencer (MyRhythms), shown first */
    @Volatile var mine: List<Rhythm> = emptyList()
    val all: List<Rhythm> get() = if (mine.isEmpty()) builtIn else mine + builtIn
    private val byId by lazy { builtIn.associateBy { it.id } }
    fun byId(id: String?): Rhythm? = id?.let { byId[it] ?: mine.firstOrNull { r -> r.id == it } }
    fun isMine(r: Rhythm) = r.id.startsWith(MyRhythms.PREFIX)

    /** Meters present in the library, simplest first. */
    val meters: List<String> by lazy {
        builtIn.map { it.num to it.den }.distinct().sortedWith(compareBy({ it.second }, { it.first })).map { "${it.first}/${it.second}" }
    }
    val styles: List<Style> by lazy { Style.entries.filter { s -> builtIn.any { it.style == s } } }
    val tempoRange: IntRange by lazy { (builtIn.minOf { it.tempoMin } / 10 * 10)..((builtIn.maxOf { it.tempoMax } + 9) / 10 * 10) }

    data class Filter(
        val query: String = "",
        val styles: Set<Style> = emptySet(),
        val meters: Set<String> = emptySet(),
        val tempoLo: Int = 0,
        val tempoHi: Int = 1000,
        /** only the player's own rhythms */
        val mineOnly: Boolean = false,
    )

    fun search(f: Filter, source: List<Rhythm> = all): List<Rhythm> {
        val tokens = norm(f.query).split(' ').filter { it.isNotBlank() }
        return source.filter { r ->
            (!f.mineOnly || isMine(r)) &&
            (f.styles.isEmpty() || r.style in f.styles) &&
                (f.meters.isEmpty() || r.meter in f.meters) &&
                r.tempoMax >= f.tempoLo && r.tempoMin <= f.tempoHi &&
                tokens.all { t -> haystack(r).any { it.contains(t) || loose(it).contains(loose(t)) } }
        }.let { list ->
            if (tokens.isEmpty()) list
            else list.sortedBy { r -> if (haystack(r).take(4).any { h -> h.startsWith(tokens.first()) }) 0 else 1 }
        }
    }

    private val hayCache = HashMap<String, List<String>>()
    private fun haystack(r: Rhythm): List<String> = synchronized(hayCache) {
        hayCache.getOrPut(r.id) {
            (listOf(r.en, r.he, r.translit.orEmpty(), r.arabic.orEmpty(), r.style.en, r.style.he, r.meter, r.id.replace('_', ' ')) +
                r.aliases + r.regions).filter { it.isNotBlank() }.map { norm(it) }
        }
    }

    /**
     * Lower case, no diacritics (Latin accents, Hebrew niqqud, Arabic harakat), Arabic letter variants
     * unified, Hebrew final letters folded, punctuation dropped (so "Sama'i" == "samai").
     */
    fun norm(s: String): String {
        val d = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        val sb = StringBuilder(d.length)
        for (ch in d) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            val c = when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'; 'ة' -> 'ه'; 'ى' -> 'ي'; 'ک' -> 'ك'; 'چ' -> 'ج'
                'ך' -> 'כ'; 'ם' -> 'מ'; 'ן' -> 'נ'; 'ף' -> 'פ'; 'ץ' -> 'צ'
                'ı' -> 'i'; 'ş' -> 's'; 'ç' -> 'c'; 'ğ' -> 'g'
                else -> ch
            }
            if (c.isLetterOrDigit() || c == '/') sb.append(c) else if (c.isWhitespace() || c == '-' || c == '(' || c == ')') sb.append(' ')
        }
        return sb.toString().replace(Regex(" +"), " ").trim()
    }

    /** Transliteration-tolerant form: q=k, ou/oo=u, ee=i, doubled letters single, no spaces. */
    fun loose(s: String): String = s.replace(" ", "").replace('q', 'k').replace("ou", "u").replace("oo", "u").replace("ee", "i")
        .replace("ph", "f").replace(Regex("(.)\\1+"), "$1")
}
