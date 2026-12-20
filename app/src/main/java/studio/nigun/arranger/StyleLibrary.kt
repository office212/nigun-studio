package studio.nigun.arranger

import studio.nigun.rhythm.Rhythm

/**
 * All accompaniment styles. CONTRACT: `all` is non-empty and every style has Intro, Main A-D,
 * Fill A-D, Break and Ending; [forRhythm] builds a full band style for any library rhythm.
 * (Implemented by the style-content work; this file is the interface.)
 */
object StyleLibrary {
    val all: List<BandStyle> by lazy { StyleContent.build() }
    private val byId by lazy { all.associateBy { it.id } }
    fun byId(id: String?): BandStyle? = id?.let { byId[it] ?: rhythmStyles[it] ?: fromRhythmId(it) }
    private val rhythmStyles = java.util.concurrent.ConcurrentHashMap<String, BandStyle>()
    /** "rhythm.<id>" (or any id StyleContent.rhythmStyleId gives) -> the band built on that rhythm */
    private fun fromRhythmId(id: String): BandStyle? {
        val r = studio.nigun.rhythm.RhythmLibrary.all.firstOrNull { StyleContent.rhythmStyleId(it) == id } ?: return null
        return forRhythm(r).also { rhythmStyles[id] = it }
    }
    /**
     * The style as it plays now: rebuilt with the player's ornament-layer switches for its rhythm
     * (rhythm/RhythmLayers); the library style itself when there are none.
     */
    fun current(id: String?): BandStyle? {
        val s = byId(id) ?: return null
        val rid = s.rhythmId ?: return s
        if (studio.nigun.rhythm.RhythmLayers.overrides(rid).isEmpty()) return s
        return StyleContent.rebuild(s) ?: s
    }
    /** The style to open the Play screen with on a fresh install. */
    val defaultId: String get() = StyleContent.DEFAULT_ID
    /** A whole band for any rhythm of the library (drums from the rhythm, band from its style family). */
    fun forRhythm(r: Rhythm): BandStyle = byId[StyleContent.rhythmStyleId(r)] ?: StyleContent.fromRhythm(r)
}
