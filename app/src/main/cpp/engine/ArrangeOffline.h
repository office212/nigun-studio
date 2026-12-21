// Arranging a whole song without playing it: the same band code as the Play screen (Arranger),
// driven by a timeline of commands (start, chords, variations, fills, ending) on a clock where one
// frame is one tick. Used by the guided song wizard to write the band's parts as tracks.
#pragma once
#include <cstdint>
#include <string>
#include <vector>

namespace nigun {

// not a band command: the song's tempo (a = BPM), so the band's human timing (in ms) is right in ticks
constexpr int kOfflineTempoCmd = 100;
// not a band command: a = 1 lets the ending's ritardando stretch the band's ticks (off by default offline:
// a song's tracks end at endTick, a slowed ending would run past it)
constexpr int kOfflineRitCmd = 101;

struct OfflineArrCmd { int64_t tick; int cmd, a, b; };
struct OfflineArrEvent { int64_t tick; int part, note; bool on; float vel; };

// `cmds` must be sorted by tick; they take effect at their tick (CMD_VARIATION/STOP still wait for
// the bar line, exactly as live). Events after `endTick` are dropped; notes still sounding there are
// closed at `endTick`.
bool arrangeOffline(const uint8_t* style, size_t size, const std::vector<OfflineArrCmd>& cmds, int64_t endTick,
                    std::vector<OfflineArrEvent>& out, std::string* err);

}  // namespace nigun
