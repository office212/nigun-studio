package studio.nigun.arranger

import studio.nigun.rhythm.Rhythm

/** Placeholder; replaced by the style-content work. */
internal object StyleContent {
    const val DEFAULT_ID = "pop.8beat"
    fun build(): List<BandStyle> = emptyList()
    fun rhythmStyleId(r: Rhythm): String = "rhythm." + r.id
    fun fromRhythm(r: Rhythm): BandStyle = BandStyle(
        id = rhythmStyleId(r), nameEn = r.en, nameHe = r.he, group = StyleGroup.WORLD, rhythmId = r.id,
        tempo = r.tempo, tempoMin = r.tempoMin, tempoMax = r.tempoMax, beatsPerBar = r.num, beatUnit = r.den,
        parts = emptyList(), sections = emptyList(),
    )
}
