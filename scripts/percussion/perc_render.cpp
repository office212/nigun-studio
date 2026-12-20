// Renders drum notes on one drum track to a 24-bit WAV (no master chain unless MASTER is set; REV adds
// the percussion presets' small room).
//   perc_render out.wav kitKnob packId assetDir tempo "note:tick:len:vel ..." [K2 K3 K4]
#include <cstdio>
#include <cstdlib>
#include <sstream>
#include <string>
#include "Offline.h"
#include "SampleSet.h"
using namespace nigun;
int main(int argc, char** argv) {
    if (argc < 7) return 2;
    float kit = atof(argv[2]); int set = atoi(argv[3]);
    SampleSetBank::instance().setDirectory(argv[4]);
    if (set > 0) SampleSetBank::instance().loadNow(set);
    float tempo = atof(argv[5]);
    ParamStore ps; SamplePool pool;
    for (int i = 0; i < TP_COUNT; ++i) ps.track[0][i].store(trackParamInfo(i).def);
    for (int i = 0; i < MP_COUNT; ++i) ps.master[i].store(masterParamInfo(i).def);
    ps.master[MP_TEMPO].store(tempo);
    ps.track[0][TP_KIND].store((float)KIND_DRUMS);
    ps.track[0][TP_K1].store(kit);
    ps.track[0][TP_SMP_SET].store((float)set);
    if (argc > 7) ps.track[0][TP_K2].store(atof(argv[7]));
    if (argc > 8) ps.track[0][TP_K3].store(atof(argv[8]));
    if (argc > 9) ps.track[0][TP_K4].store(atof(argv[9]));
    if (getenv("REV")) { ps.track[0][TP_REV_ON].store(1.f); ps.track[0][TP_REV_SIZE].store(0.5f); ps.track[0][TP_REV_MIX].store(0.16f); }
    TrackData t; t.slot = 0; t.kind = KIND_DRUMS;
    std::istringstream in(argv[6]); std::string tok; int64_t end = 0;
    while (in >> tok) {
        int note; long tick, len; float vel;
        if (sscanf(tok.c_str(), "%d:%ld:%ld:%f", &note, &tick, &len, &vel) != 4) continue;
        t.events.push_back({tick, SEQ_NOTE_ON, (uint8_t)note, vel});
        t.events.push_back({tick + len, SEQ_NOTE_OFF, (uint8_t)note, 0.f});
        end = std::max<int64_t>(end, tick + len);
    }
    std::stable_sort(t.events.begin(), t.events.end(), [](const SeqEvent& a, const SeqEvent& b) { return a.tick < b.tick; });
    Song s; s.tracks.push_back(t); s.finalize();
    OfflineRequest r; r.song = &s; r.params = &ps; r.pool = &pool; r.startTick = 0; r.endTick = end; r.tailSeconds = 1.5f; r.masterChain = getenv("MASTER") != nullptr;
    int64_t frames = 0;
    bool ok = renderOfflineToWav(r, argv[1], 24, &frames);
    return ok ? 0 : 1;
}
