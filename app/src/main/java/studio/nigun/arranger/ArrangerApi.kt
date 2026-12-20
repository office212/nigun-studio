package studio.nigun.arranger

/**
 * Engine-facing constants for the native arranger (engine/Arranger.*). CONTRACT, change together
 * with app/src/main/cpp/engine/Arranger.h.
 */
object ArrangerApi {
    /** Engine track slots 56..63 belong to the arranger's band parts (part i -> slot FIRST_SLOT + i).
     *  Project tracks use 0..55 (Project.freeSlot). */
    const val FIRST_SLOT = 56
    const val MAX_PARTS = 8
    /** The Play screen's own instrument: right hand (and the left hand when it also sounds) plays this
     *  slot through live events; recorded like band notes (track = 55). Project tracks use 0..54. */
    const val LIVE_SLOT = 55

    // nativeArrCommand(cmd, a, b)
    const val CMD_START = 1          // a: 1 = with intro (index b), 0 = straight into the current main
    const val CMD_STOP = 2           // a: 1 = play ending (index b) first, 0 = stop at once (notes released)
    const val CMD_VARIATION = 3      // a: 0..3; with auto-fill the current fill plays to the bar line first (b = 1 auto fill, 0 none)
    const val CMD_FILL = 4           // fill of the current variation from the next beat to the bar line, then the main (a = target variation or -1 = same)
    const val CMD_BREAK = 5          // one bar break from the next beat to the bar line
    const val CMD_SYNC_START = 6     // a: 1 = armed: the band starts on the first chord the left hand plays; b: 0 = no intro, 1 + i = intro i
    const val CMD_CHORD = 7          // a: root | (type << 4) | (bass << 12); -1 = keep the last chord; CHORD_RELEASED (-2) = chord let go with memory off: pitched parts fall silent until the next chord
    const val CMD_LINK_TRANSPORT = 8 // start the song transport at tick (a | b << 31) together with the band: immediately if the band starts now, otherwise on its next bar line (recording)
    const val CMD_TEMPO_FOLLOW = 9   // reserved
    const val CMD_SCALE = 10         // a: key root pitch class, b: scale mask (bit i = root + i); maqam styles snap the band into it
    const val CMD_MODULATE = 11      // a: new key root, b: new scale mask; takes the staged tuning and chord with it; lands on the next bar line (at once when not running / rubato)
    const val CMD_STAGE = 12         // a: 0..11 pitch class, b: cents x 100 of the next modulation's tuning; a = 12: b = packed chord the band takes with the modulation
    const val CMD_TUNE_CLEAR = 13    // the project's tuning was changed by hand: drop a modulation's tuning
    const val CMD_PLAYER = 14        // a player note (offline arranging and tests; live notes reach the band from the engine itself): a = note (-1 all off), b = velocity x 1000 (0 = off)
    const val CMD_FOLLOW = 15        // a: bit 0 = the band follows the player's energy, bit 1 = it answers phrases (fills, echoes, heterophony); the engine starts with 3
    /** CMD_STAGE a = STAGE_BRIDGE: one note of the next modulation's bridge (b = [ModulationBridge.pack]) */
    const val STAGE_BRIDGE = 13
    /** offline arranging only (nativeArrangeOffline): a = the song's BPM, for the band's human timing */
    const val CMD_OFFLINE_TEMPO = 100
    /** offline arranging only: a = 1 lets an ending's ritardando stretch the band (off by default: a song's tracks end at their end tick) */
    const val CMD_OFFLINE_RIT = 101
    const val CHORD_RELEASED = -2

    // nativeArrState(out: IntArray(16))
    const val ST_RUNNING = 0         // 0 stopped, 1 running, 2 waiting for sync start, 3 rubato (held chords, no clock)
    const val ST_SECTION_KIND = 1    // SectionKind ordinal now playing
    const val ST_SECTION_INDEX = 2
    const val ST_NEXT_KIND = 3       // queued section kind or -1
    const val ST_NEXT_INDEX = 4
    const val ST_BAR = 5             // bar counter since start
    const val ST_BEAT = 6            // beat in bar (0-based)
    const val ST_CHORD = 7           // packed chord as in CMD_CHORD or -1
    const val ST_VARIATION = 8       // current main variation 0..3
    const val ST_TRANSPORT_LINKED = 9 // 1 while a CMD_LINK_TRANSPORT is pending
    const val ST_MODULATIONS = 10    // modulations landed since the engine started (counter)
    const val ST_ENERGY = 11         // the player's energy as the band follows it, x 1000 (500 = neutral)
    const val ST_LIFT = 12           // variations the band moved by itself, + 4 (4 = none)
    const val ST_ANSWERS = 13        // phrases the band has answered (counter)
    const val ST_TRANSITION = 14     // 1 while a modulation's transition plays
    const val ST_RUN = 15            // 1 while the player plays a run (the band drops back)
}
