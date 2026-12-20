#include "ArrangeOffline.h"
#include <algorithm>
#include <memory>
#include "Arranger.h"

namespace nigun {

bool arrangeOffline(const uint8_t* data, size_t size, const std::vector<OfflineArrCmd>& cmds, int64_t endTick,
                    std::vector<OfflineArrEvent>& out, std::string* err) {
    std::unique_ptr<ArrStyle> style(ArrStyle::parse(data, size, err));
    if (!style) return false;
    auto a = std::make_unique<Arranger>();
    a->setStyle(style.get());
    a->setTicksPerMs((double)kPPQ * 120.0 / 60000.0);   // humanisation timebase: 120 BPM unless a tempo command says otherwise
    a->setRitardando(false);
    out.clear();
    std::vector<std::vector<int>> sounding((size_t)kBandMaxParts);   // per part: notes on (to close at the end)
    int64_t t = 0;
    size_t i = 0;
    const double spt = 1.0;   // one frame = one tick
    while (t < endTick) {
        while (i < cmds.size() && cmds[i].tick <= t) {
            if (cmds[i].cmd == kOfflineTempoCmd) a->setTicksPerMs((double)kPPQ * std::max(20, cmds[i].a) / 60000.0);
            else if (cmds[i].cmd == kOfflineRitCmd) a->setRitardando(cmds[i].a == 1);
            else a->command(cmds[i].cmd, cmds[i].a, cmds[i].b);
            ++i;
        }
        int64_t next = i < cmds.size() ? cmds[i].tick : endTick;
        // short slices (a 16th): the band's listening (phrase ends, energy) runs once per slice, as live
        int n = (int)std::max<int64_t>(1, std::min<int64_t>({next - t, endTick - t, 240}));
        a->beginSlice();
        a->run(n, spt);
        for (int p = 0; p < kBandMaxParts; ++p)
            for (int k = 0; k < a->eventCount(p); ++k) {
                const BandEvent& e = a->events(p)[k];
                out.push_back({t + e.frame, p, e.note, e.on != 0, e.vel});
                auto& s = sounding[(size_t)p];
                if (e.on) s.push_back(e.note);
                else { auto it = std::find(s.begin(), s.end(), (int)e.note); if (it != s.end()) s.erase(it); }
            }
        t += n;
    }
    for (int p = 0; p < kBandMaxParts; ++p)
        for (int note : sounding[(size_t)p]) out.push_back({endTick, p, note, false, 0.f});
    return true;
}

}  // namespace nigun
