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
    fun byId(id: String?): BandStyle? = id?.let { byId[it] }
    /** The style to open the Play screen with on a fresh install. */
    val defaultId: String get() = StyleContent.DEFAULT_ID
    /** A whole band for any rhythm of the library (drums from the rhythm, band from its style family). */
    fun forRhythm(r: Rhythm): BandStyle = byId[StyleContent.rhythmStyleId(r)] ?: StyleContent.fromRhythm(r)
}
