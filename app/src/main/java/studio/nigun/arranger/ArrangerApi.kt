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

    // nativeArrCommand(cmd, a, b)
    const val CMD_START = 1          // a: 1 = with intro (index b), 0 = straight into the current main
    const val CMD_STOP = 2           // a: 1 = play ending (index b) first, 0 = stop at once (notes released)
    const val CMD_VARIATION = 3      // a: 0..3; with auto-fill the current fill plays to the bar line first (b = 1 auto fill, 0 none)
    const val CMD_FILL = 4           // fill of the current variation from the next beat to the bar line, then the main (a = target variation or -1 = same)
    const val CMD_BREAK = 5          // one bar break from the next beat to the bar line
    const val CMD_SYNC_START = 6     // a: 1 = armed: the band starts on the first chord the left hand plays
    const val CMD_CHORD = 7          // a: root | (type << 4) | (bass << 12); a < 0 = no chord (band keeps last; parts that need a chord stay silent until one comes)
    const val CMD_LINK_TRANSPORT = 8 // start the song transport at tick (a | b << 31) together with the band: immediately if the band starts now, otherwise on its next bar line (recording)
    const val CMD_TEMPO_FOLLOW = 9   // reserved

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
}
