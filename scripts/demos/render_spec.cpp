// Renders the passages of a demo spec (written by app/src/test/.../sound/SoundDemoSpec.kt) to WAV
// files with whatever engine sources it is compiled against: this round's, or an older release's,
// so docs/SOUND.md can compare the same music played by both. Parameters are matched by name, so a
// spec written today also drives an engine that lacks newer parameters (they are skipped).
//
//   render_spec <spec> <out dir> [asset dir]
#include <cstdio>
#include <cstring>
#include <fstream>
#include <map>
#include <memory>
#include <sstream>
#include <string>
#include <vector>
#include "Offline.h"
#if __has_include("SampleSet.h")
#include "SampleSet.h"
#define HAVE_SAMPLES 1
#endif

using namespace nigun;

static std::map<std::string, int> trackIds() {
    std::map<std::string, int> m; int i = 0;
#define P(name, def, mn, mx) m[#name] = i++;
#include "TrackParams.def"
#undef P
    return m;
}
static std::map<std::string, int> masterIds() {
    std::map<std::string, int> m; int i = 0;
#define M(name, def, mn, mx) m[#name] = i++;
#include "MasterParams.def"
#undef M
    return m;
}

int main(int argc, char** argv) {
    if (argc < 3) { std::fprintf(stderr, "usage: render_spec <spec> <out dir> [asset dir]\n"); return 2; }
#ifdef HAVE_SAMPLES
    if (argc > 3) SampleSetBank::instance().setDirectory(argv[3]);
#endif
    const auto tid = trackIds(), mid = masterIds();
    std::ifstream in(argv[1]);
    std::string line;
    std::string name;
    std::unique_ptr<ParamStore> ps;
    std::unique_ptr<Song> song;
    int slot = -1;
    int64_t ticks = 0;
    int skipped = 0;
    auto finish = [&]() {
        song->finalize();
        OfflineRequest r;
        SamplePool pool;
        r.song = song.get(); r.params = ps.get(); r.pool = &pool; r.startTick = 0; r.endTick = ticks; r.tailSeconds = 2.5f;
        std::string path = std::string(argv[2]) + "/" + name + ".wav";
        int64_t frames = 0;
        bool ok = renderOfflineToWav(r, path, 24, &frames);
        std::printf("%s %s (%.1f s)\n", ok ? "wrote" : "FAILED", path.c_str(), frames / (double)kSampleRate);
    };
    while (std::getline(in, line)) {
        std::istringstream ss(line);
        std::string cmd; ss >> cmd;
        if (cmd == "demo") {
            float tempo; ss >> name >> tempo >> ticks;
            ps.reset(new ParamStore());
            song.reset(new Song());
            for (int i = 0; i < 12; ++i) ss >> song->tuningCents[i];
            ps->master[mid.at("TEMPO")].store(tempo);
            slot = -1;
        } else if (cmd == "master") {
            std::string k; float v; ss >> k >> v;
            auto it = mid.find(k); if (it != mid.end()) ps->master[it->second].store(v); else ++skipped;
        } else if (cmd == "track") {
            std::string preset; ss >> slot >> preset;
            TrackData t; t.slot = slot;
            song->tracks.push_back(t);
        } else if (cmd == "param") {
            std::string k; float v; ss >> k >> v;
            auto it = tid.find(k);
            if (it == tid.end()) { ++skipped; continue; }
            const ParamInfo& inf = trackParamInfo(it->second);
            ps->track[slot][it->second].store(std::max(inf.min, std::min(inf.max, v)));
            if (k == "KIND") song->tracks.back().kind = (int)v;
        } else if (cmd == "note") {
            int64_t t, len; int key; float vel; ss >> t >> len >> key >> vel;
            auto& ev = song->tracks.back().events;
            ev.push_back({t, SEQ_NOTE_ON, (uint8_t)key, vel});
            ev.push_back({t + len, SEQ_NOTE_OFF, (uint8_t)key, 0.f});
        } else if (cmd == "end") {
            finish();
        }
    }
    if (skipped) std::printf("(%d parameters unknown to this engine were skipped)\n", skipped);
    return 0;
}
