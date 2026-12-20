package studio.nigun.arranger

import studio.nigun.model.ScaleType

/**
 * A complete accompaniment style, like the styles of an arranger keyboard: a band (drums, bass,
 * chords, pad, phrases) with Intro, Main A-D, a Fill for each main, Break and Ending sections.
 *
 * Patterns are written over a C major 7 chord in C (C E G B are the chord tones, C is the root);
 * the engine re-maps every pitched note to the chord the player holds, according to the part's
 * [PartRole]. Drum parts use the drum note map in `rhythm/Rhythm.kt` (Dn) and are never transposed.
 *
 * CONTRACT shared by: the style library (content), the native arranger (engine/Arranger.*, via
 * [StyleEncoder]) and the Play screen. Change only together.
 */
enum class PartRole {
    /** drum notes, never transposed */ DRUMS,
    /** follows the chord root (or the slash bass); other notes keep their interval class to the root */ BASS,
    /** chord tones re-voiced to the held chord near the written pitch (keyboard comping, guitar strums) */ CHORD,
    /** like CHORD, held notes, re-struck on every chord change */ PAD,
    /** melodic lines: scale degree of the chord's scale (or of the maqam for maqam styles) */ PHRASE,
}

enum class SectionKind { INTRO, MAIN, FILL, BREAK, ENDING }

/** How a band part listens to the player (engine/Arranger.h ArrListen). */
enum class Listen {
    NONE,
    /** plays the player's melody in heterophony, on the next 16th (the takht's qanun) */
    FOLLOW,
    /** echoes the end of the player's phrase in the rest after it (the strings) */
    ANSWER,
    /** turns around a note the player holds (the oud) */
    ORNAMENT,
}

/**
 * How a style ends (round 6): [STOP] in tempo, one short unison stroke (dance bands: dabke, freylekhs,
 * rock); [HELD] a slight ritardando into a held final chord (pop, jazz); [BROAD] a broad ritardando
 * into a held final (slow songs); [CLASSICAL] the takht's qafla: the broadest ritardando, the lead's
 * cadence onto the maqam's tonic.
 */
enum class EndingKind(val rit: Int) { STOP(0), HELD(1), BROAD(2), CLASSICAL(3) }

/** tick: from the start of the section (PPQ 960); note over C major 7 (pitched) or a Dn drum number. */
data class PatternNote(val tick: Int, val length: Int, val note: Int, val velocity: Float)

data class StylePart(
    val role: PartRole,
    /** preset id from instruments/Presets.kt */
    val presetId: String,
    /** pitched parts stay within [low, high] after re-mapping */
    val low: Int = 36,
    val high: Int = 96,
    val volumeDb: Float = 0f,
    val pan: Float = 0f,
    /** Hebrew / English part name shown in the mixer of the Play screen and as the recorded track name */
    val nameEn: String = "",
    val nameHe: String = "",
    /** how far behind the grid this part sits, in ms (null = the role's default: drums 2, bass 5, chords 7, pad 9, phrase 6) */
    val lagMs: Int? = null,
    /** how this part listens to the player (null/NONE = it plays its pattern only) */
    val listen: Listen = Listen.NONE,
)

data class StyleSection(
    val kind: SectionKind,
    /** MAIN/FILL: variation 0..3 = A..D; INTRO/ENDING: 0 = short, 1 = normal, 2 = long; BREAK: 0 */
    val index: Int,
    val bars: Int,
    /** one list per [BandStyle.parts] entry, same order; may be empty */
    val parts: List<List<PatternNote>>,
)

enum class StyleGroup(val en: String, val he: String) {
    ORIENTAL("Mizrahi & Arabic", "מזרחי וערבי"),
    HASIDIC("Hasidic & klezmer", "חסידי וכליזמר"),
    ISRAELI("Israeli & folk", "ישראלי ועממי"),
    POP("Pop & ballad", "פופ ובלדה"),
    ROCK("Rock", "רוק"),
    JAZZ("Jazz & swing", "ג'אז וסווינג"),
    LATIN("Latin", "לטיני"),
    DANCE("Electronic & dance", "אלקטרוני ודאנס"),
    WORLD("World", "עולם"),
}

data class BandStyle(
    val id: String,
    val nameEn: String,
    val nameHe: String,
    val group: StyleGroup,
    /** the drum groove it is built on (RhythmLibrary id), if any */
    val rhythmId: String?,
    val tempo: Int,
    val tempoMin: Int,
    val tempoMax: Int,
    val beatsPerBar: Int,
    val beatUnit: Int,
    val parts: List<StylePart>,
    val sections: List<StyleSection>,
    /** maqam / mode the style is idiomatic in; the Play screen offers to switch the project to it */
    val scale: ScaleType? = null,
    /** pitched parts re-map by chord (true) or only follow the chord root inside the scale (false, e.g. maqam drones) */
    val chordFollow: Boolean = true,
    /** free time: no clock, no drums; held chord parts follow the player's chords (slow nigun, taqsim) */
    val rubato: Boolean = false,
    val descriptionEn: String = "",
    val descriptionHe: String = "",
    val tags: List<String> = emptyList(),
    /**
     * Human feel in percent (0 = every note exactly on the grid): the engine plays each part a little
     * behind the grid ([StylePart.lagMs]) with a deterministic jitter and varies velocities.
     * Several MAIN sections with the same index are alternates: each part picks one per cycle.
     */
    val feel: Int = 0,
    /** how the ending lands (its ritardando goes to the engine; the content is written for it) */
    val ending: EndingKind = EndingKind.HELD,
    /** the ending lands on the maqam's tonic whatever drone or chord is held (maqam bands) */
    val qafla: Boolean = false,
) {
    /** the MAIN alternates of variation [index] (the first is what [section] gives) */
    fun alternates(index: Int): List<StyleSection> = sections.filter { it.kind == SectionKind.MAIN && it.index == index }
    fun section(kind: SectionKind, index: Int = 0): StyleSection? =
        sections.firstOrNull { it.kind == kind && it.index == index } ?: sections.firstOrNull { it.kind == kind }
    val barTicks: Int get() = 960 * 4 * beatsPerBar / beatUnit
}
