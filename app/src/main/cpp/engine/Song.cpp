#include "Song.h"

namespace nigun {

namespace {
struct Reader {
    const uint8_t* p; const uint8_t* end; bool ok = true;
    template <typename T> T get() {
        T v{};
        if (end - p < (ptrdiff_t)sizeof(T)) { ok = false; return v; }
        std::memcpy(&v, p, sizeof(T));   // wire format is little-endian, as is every Android ABI
        p += sizeof(T);
        return v;
    }
};
struct Writer {
    std::vector<uint8_t> out;
    template <typename T> void put(T v) {
        size_t n = out.size(); out.resize(n + sizeof(T)); std::memcpy(out.data() + n, &v, sizeof(T));
    }
};
constexpr int32_t kMagic = 0x3153474E;  // "NGS1"
constexpr int32_t kVersion = 2;
}  // namespace

float AutoLane::valueAt(double tick) const {
    if (points.empty()) return 0.f;
    if (tick <= (double)points.front().tick) return points.front().value;
    if (tick >= (double)points.back().tick) return points.back().value;
    // binary search for segment
    size_t lo = 0, hi = points.size() - 1;
    while (hi - lo > 1) {
        size_t mid = (lo + hi) / 2;
        if ((double)points[mid].tick <= tick) lo = mid; else hi = mid;
    }
    const auto& a = points[lo];
    const auto& b = points[hi];
    double span = (double)(b.tick - a.tick);
    float t = span > 0 ? (float)((tick - (double)a.tick) / span) : 0.f;
    return a.value + (b.value - a.value) * t;
}

void Song::finalize() {
    lengthTicks = 0;
    for (auto& x : slotToIndex) x = -1;
    for (size_t i = 0; i < tracks.size(); ++i) slotToIndex[tracks[i].slot] = (int16_t)i;
    for (auto& t : tracks) {
        std::stable_sort(t.events.begin(), t.events.end(), [](const SeqEvent& a, const SeqEvent& b) {
            if (a.tick != b.tick) return a.tick < b.tick;
            return a.type < b.type;  // offs first so a repeated note retriggers cleanly
        });
        std::sort(t.regions.begin(), t.regions.end(),
                  [](const AudioRegion& a, const AudioRegion& b) { return a.startTick < b.startTick; });
        for (auto& l : t.lanes)
            std::sort(l.points.begin(), l.points.end(),
                      [](const AutoPoint& a, const AutoPoint& b) { return a.tick < b.tick; });
        if (!t.events.empty()) lengthTicks = std::max(lengthTicks, t.events.back().tick);
        for (auto& r : t.regions) lengthTicks = std::max(lengthTicks, r.endTick);
    }
}

Song* Song::parse(const uint8_t* data, size_t size, std::string* err) {
    Reader r{data, data + size};
    auto fail = [&](const char* m) -> Song* { if (err) *err = m; return nullptr; };
    if (r.get<int32_t>() != kMagic) return fail("bad magic");
    const int32_t version = r.get<int32_t>();
    if (version != 1 && version != 2) return fail("unsupported version");
    auto* s = new Song();
    s->tsNum = r.get<int32_t>();
    s->tsDen = r.get<int32_t>();
    if (version >= 2) {
        int32_t n = r.get<int32_t>();
        if (!r.ok || n != 12) { delete s; return fail("bad tuning"); }
        for (float& c : s->tuningCents) c = clampf(r.get<float>(), -200.f, 200.f);
    }
    if (s->tsNum < 1 || s->tsNum > 32 || (s->tsDen != 2 && s->tsDen != 4 && s->tsDen != 8 && s->tsDen != 16)) {
        delete s; return fail("bad time signature");
    }
    int32_t nTracks = r.get<int32_t>();
    if (!r.ok || nTracks < 0 || nTracks > kMaxTracks) { delete s; return fail("bad track count"); }
    s->tracks.resize(nTracks);
    for (auto& t : s->tracks) {
        t.slot = r.get<int32_t>();
        t.kind = r.get<int32_t>();
        t.sampleId = r.get<int32_t>();
        if (t.slot < 0 || t.slot >= kMaxTracks) { delete s; return fail("bad slot"); }
        int32_t nSlices = r.get<int32_t>();
        if (!r.ok || nSlices < 0 || nSlices > 128) { delete s; return fail("bad slices"); }
        t.slices.resize(nSlices);
        for (auto& x : t.slices) x = r.get<float>();
        int32_t nEv = r.get<int32_t>();
        if (!r.ok || nEv < 0 || (size_t)nEv > size) { delete s; return fail("bad event count"); }
        t.events.resize(nEv);
        for (auto& e : t.events) {
            e.tick = r.get<int64_t>();
            int32_t packed = r.get<int32_t>();
            e.type = (uint8_t)(packed & 0xff);
            e.note = (uint8_t)((packed >> 8) & 0x7f);
            e.velocity = clampf(r.get<float>(), 0.f, 1.f);
        }
        int32_t nReg = r.get<int32_t>();
        if (!r.ok || nReg < 0 || (size_t)nReg > size) { delete s; return fail("bad region count"); }
        t.regions.resize(nReg);
        for (auto& g : t.regions) {
            g.startTick = r.get<int64_t>();
            g.endTick = r.get<int64_t>();
            g.sampleId = r.get<int32_t>();
            g.offsetFrames = r.get<int64_t>();
            g.gain = r.get<float>();
            g.fadeInTicks = r.get<int64_t>();
            g.fadeOutTicks = r.get<int64_t>();
        }
        int32_t nLanes = r.get<int32_t>();
        if (!r.ok || nLanes < 0 || nLanes > TP_COUNT) { delete s; return fail("bad lane count"); }
        t.lanes.resize(nLanes);
        for (auto& l : t.lanes) {
            l.param = r.get<int32_t>();
            int32_t nPts = r.get<int32_t>();
            if (!r.ok || l.param < 0 || l.param >= TP_COUNT || nPts < 0 || (size_t)nPts > size) {
                delete s; return fail("bad lane");
            }
            l.points.resize(nPts);
            for (auto& pt : l.points) { pt.tick = r.get<int64_t>(); pt.value = r.get<float>(); }
        }
    }
    if (!r.ok) { delete s; return fail("truncated"); }
    s->finalize();
    return s;
}

std::vector<uint8_t> Song::serialize() const {
    Writer w;
    w.put<int32_t>(kMagic); w.put<int32_t>(kVersion);
    w.put<int32_t>(tsNum); w.put<int32_t>(tsDen);
    w.put<int32_t>(12);
    for (float c : tuningCents) w.put<float>(c);
    w.put<int32_t>((int32_t)tracks.size());
    for (auto& t : tracks) {
        w.put<int32_t>(t.slot); w.put<int32_t>(t.kind); w.put<int32_t>(t.sampleId);
        w.put<int32_t>((int32_t)t.slices.size());
        for (float x : t.slices) w.put<float>(x);
        w.put<int32_t>((int32_t)t.events.size());
        for (auto& e : t.events) {
            w.put<int64_t>(e.tick); w.put<int32_t>((int32_t)e.type | ((int32_t)e.note << 8)); w.put<float>(e.velocity);
        }
        w.put<int32_t>((int32_t)t.regions.size());
        for (auto& g : t.regions) {
            w.put<int64_t>(g.startTick); w.put<int64_t>(g.endTick); w.put<int32_t>(g.sampleId);
            w.put<int64_t>(g.offsetFrames); w.put<float>(g.gain); w.put<int64_t>(g.fadeInTicks);
            w.put<int64_t>(g.fadeOutTicks);
        }
        w.put<int32_t>((int32_t)t.lanes.size());
        for (auto& l : t.lanes) {
            w.put<int32_t>(l.param); w.put<int32_t>((int32_t)l.points.size());
            for (auto& p : l.points) { w.put<int64_t>(p.tick); w.put<float>(p.value); }
        }
    }
    return w.out;
}

}  // namespace nigun
