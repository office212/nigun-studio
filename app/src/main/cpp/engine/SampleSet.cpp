#include "SampleSet.h"
#include <complex>
#include "Fft.h"
#include <chrono>
#include <cstdlib>
#include <condition_variable>
#include <cstdio>
#include <mutex>
#include <thread>
#include <fcntl.h>
#include <sys/mman.h>
#include <sys/resource.h>
#include <sys/stat.h>
#include <dirent.h>
#include <unistd.h>

// stb_vorbis v1.25 (Sean Barrett, public domain / MIT, see third_party/stb_vorbis.c). Compiled here
// as part of this translation unit so every build (Android, host JNI, engine tests) uses it.
#if defined(__clang__)
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Wunused-value"
#pragma clang diagnostic ignored "-Wunused-function"
#elif defined(__GNUC__)
#pragma GCC diagnostic push
#pragma GCC diagnostic ignored "-Wunused-value"
#pragma GCC diagnostic ignored "-Wunused-function"
#pragma GCC diagnostic ignored "-Wmaybe-uninitialized"
#endif
#define STB_VORBIS_NO_STDIO
#define STB_VORBIS_NO_PUSHDATA_API
#include "third_party/stb_vorbis.c"
#if defined(__clang__)
#pragma clang diagnostic pop
#elif defined(__GNUC__)
#pragma GCC diagnostic pop
#endif
#undef L
#undef C
#undef R

namespace nigun {

// ---------------------------------------------------------------- pack table
namespace {
struct PackInfo { const char* asset; PackFallback fallback; };
// Ids are stored in projects (TP_SMP_SET) and in Kotlin (SampleSetIds): never renumber, only append.
const PackInfo kPacks[kMaxSampleSets] = {
    {"", FALLBACK_STRUCK},
    {"samples/piano_grand.nsp", FALLBACK_STRUCK},
    {"samples/strings_ensemble.nsp", FALLBACK_SUSTAINED},
    {"samples/percussion.nsp", FALLBACK_NONE},       // drum kits synthesise the strokes until it has loaded
    {"samples/guitar_nylon.nsp", FALLBACK_STRUCK},
    {"samples/clarinet.nsp", FALLBACK_SUSTAINED},
    {"samples/guitar_steel.nsp", FALLBACK_STRUCK},
    {"samples/violin_solo.nsp", FALLBACK_SUSTAINED},
    {"samples/cello_solo.nsp", FALLBACK_SUSTAINED},
    {"samples/strings_pizz.nsp", FALLBACK_STRUCK},
    {"samples/bass_upright.nsp", FALLBACK_STRUCK},
    {"samples/bass_electric.nsp", FALLBACK_STRUCK},
    {"samples/trumpet.nsp", FALLBACK_SUSTAINED},
    {"samples/sax_tenor.nsp", FALLBACK_SUSTAINED},
    {"samples/sax_alto.nsp", FALLBACK_SUSTAINED},
    {"samples/accordion.nsp", FALLBACK_SUSTAINED},
    {"samples/qanun_rec.nsp", FALLBACK_STRUCK},
    {"samples/ney_rec.nsp", FALLBACK_SUSTAINED},
    {"samples/darbuka_metal.nsp", FALLBACK_NONE},   // its drum kit synthesises the strokes until it has loaded
};
}  // namespace

const char* samplePackAsset(int id) {
    if (id <= 0 || id >= kMaxSampleSets || !kPacks[id].asset) return "";
    return kPacks[id].asset;
}
PackFallback samplePackFallback(int id) {
    if (id >= kUserPackFirst && id <= kUserPackLast) return SampleSetBank::instance().userPackFallback(id);
    if (id <= 0 || id >= kMaxSampleSets || !kPacks[id].asset || !*kPacks[id].asset) return FALLBACK_STRUCK;
    return kPacks[id].fallback;
}

// ---------------------------------------------------------------- mapping
struct Mapping {
    void* base = nullptr;
    size_t size = 0;
    ~Mapping() { if (base && base != MAP_FAILED) munmap(base, size); }
};

SampleSet::SampleSet() = default;
SampleSet::~SampleSet() = default;

// ---------------------------------------------------------------- zone selection
namespace {
inline bool covers(const SampleZone& z, int key, int vel, uint8_t trig) {
    return z.trigger == trig && key >= z.loKey && key <= z.hiKey && vel >= z.loVel && vel <= z.hiVel;
}
// Position of a velocity in a zone's fade regions: 1 outside them, towards 0 at the zone's edge.
inline float zoneT(const SampleZone& z, int vel) {
    float t = 1.f;
    if (z.xfInHi > z.loVel && vel <= z.xfInHi) t = std::min(t, (float)(vel - z.loVel + 1) / (float)(z.xfInHi - z.loVel + 2));
    if (z.xfOutLo < z.hiVel && vel >= z.xfOutLo) t = std::min(t, (float)(z.hiVel - vel + 1) / (float)(z.hiVel - z.xfOutLo + 2));
    return clampf(t, 0.f, 1.f);
}
}  // namespace

int SampleSet::select(int key, int vel, uint8_t trig, uint32_t rrRand, uint8_t* lastRr, ZonePick out[2]) const {
    key = std::max(0, std::min(127, key));
    vel = std::max(0, std::min(127, vel));
    int rrCount = 0;
    for (const auto& z : zones) if (covers(z, key, vel, trig)) { rrCount = z.rrCount; break; }
    if (rrCount == 0) {
        // velocity outside every range for this key: the nearest velocity layer
        const SampleZone* best = nullptr;
        int bestD = 1 << 30;
        for (const auto& z : zones) {
            if (z.trigger != trig || key < z.loKey || key > z.hiKey) continue;
            int d = vel < z.loVel ? z.loVel - vel : vel - z.hiVel;
            if (d < bestD) { bestD = d; best = &z; }
        }
        if (!best) return 0;
        out[0] = {best, 1.f};
        return 1;
    }
    uint32_t r = 0;
    if (rrCount > 1) {
        const uint32_t prev = lastRr ? lastRr[key] : 0xff;
        if (flags & PACK_SEQUENTIAL_RR) {
            r = lastRr ? (prev + 1) % (uint32_t)rrCount : rrRand % (uint32_t)rrCount;
        } else {
            r = rrRand % (uint32_t)rrCount;
            // never the same recording twice in a row on a key: a machine gun is exactly that
            if (lastRr && r == prev % (uint32_t)rrCount) r = (r + 1 + (rrRand >> 16) % (uint32_t)(rrCount - 1)) % (uint32_t)rrCount;
        }
        if (lastRr) lastRr[key] = (uint8_t)r;
    }
    int n = 0;
    for (const auto& z : zones) {
        if (!covers(z, key, vel, trig)) continue;
        if (z.rrCount > 1 && (int)(r % z.rrCount) != z.rrIndex) continue;
        const float t = zoneT(z, vel);
        if (t < 1e-3f) continue;
        if (n < 2) out[n++] = {&z, t};
        else {
            int lo = out[0].w < out[1].w ? 0 : 1;
            if (t > out[lo].w) out[lo] = {&z, t};
        }
    }
    if (n == 0) {
        for (const auto& z : zones) if (covers(z, key, vel, trig)) { out[0] = {&z, 1.f}; return 1; }
    }
    if (n == 2) {
        // Two layers: linear positions a + b = 1, scaled so the sum keeps a constant level whatever the
        // two recordings have in common. For correlation rho the power of a*A + b*B (equal levels) is
        // a^2 + b^2 + 2 rho a b: rho 1 (same waveform) gives a linear fade, rho 0 an equal-power one.
        float a = out[0].w, b = out[1].w;
        const float s = a + b;
        if (s > 1e-6f) { a /= s; b /= s; }
        const float rho = clampf(0.5f * (out[0].z->xfRho + out[1].z->xfRho), -0.5f, 1.f);
        const float k = 1.f / std::sqrt(std::max(1e-6f, a * a + b * b + 2.f * rho * a * b));
        out[0].w = a * k; out[1].w = b * k;
    } else if (n == 1 && out[0].w < 1.f) {
        out[0].w = std::sin(1.5707963f * out[0].w);   // a fade at the edge with no partner
    }
    return n;
}

const SampleZone* SampleSet::find(int key, int vel127, uint32_t rr) const {
    ZonePick p[2];
    int n = select(key, vel127, TRIG_ATTACK, rr, nullptr, p);
    if (n == 0) return nullptr;
    return (n == 2 && p[1].w > p[0].w) ? p[1].z : p[0].z;
}

bool SampleSet::hasKey(int key) const {
    for (const auto& z : zones) if (z.trigger == TRIG_ATTACK && key >= z.loKey && key <= z.hiKey) return true;
    return false;
}

void SampleSet::finalize(bool autoCrossfade, bool measure) {
    if (finalized) return;
    finalized = true;
    hasRelease = hasLegato = hasPedal = hasUndamped = false;
    for (auto& z : zones) {
        if (z.rrCount == 0) z.rrCount = 1;
        // zones built in code (tests) may leave the derived ranges at their defaults
        if (z.curveLo < z.loVel || z.curveLo > z.hiVel) z.curveLo = z.loVel;
        if (z.curveHi > z.hiVel || z.curveHi < z.loVel) z.curveHi = z.hiVel;
        if (z.xfInHi < z.loVel || z.xfInHi > z.hiVel) z.xfInHi = z.loVel;
        if (z.xfOutLo > z.hiVel || z.xfOutLo < z.loVel) z.xfOutLo = z.hiVel;
        hasRelease |= z.trigger == TRIG_RELEASE;
        hasLegato |= z.trigger == TRIG_LEGATO;
        hasPedal |= z.trigger == TRIG_PEDAL_DOWN || z.trigger == TRIG_PEDAL_UP;
        hasUndamped |= (z.flags & ZONE_UNDAMPED) != 0;
    }
    // layerToTop (recorded drums, Instrument::startSampled): the level of the top velocity layer of a
    // zone's keys over this zone's own level. Level: the loudest 10 ms in the first 300 ms of the
    // recording (a stroke's attack, what a listener hears as how hard it was played), measured here on
    // one-shot zones whose audio is in memory; the top layer's level is the geometric mean of its round
    // robins, so a full-velocity hit plays as loud as before on average. Without audio (headers only),
    // the layers' velGainLo chain stands in for the measured levels.
    {
        const size_t nz = zones.size();
        std::vector<float> lvl(nz, 0.f);
        std::vector<float> bySample(samples.size(), -1.f);
        for (size_t i = 0; i < nz; ++i) {
            const SampleZone& z = zones[i];
            if (!(z.flags & ZONE_ONESHOT) || z.sample >= samples.size()) continue;
            if (bySample[z.sample] < 0.f) {
                const SampleData& sd = samples[z.sample];
                float best = 0.f;
                if (sd.data() && sd.frames > 0 && sd.channels > 0) {
                    const int64_t w = std::max<int64_t>(16, (int64_t)(0.01f * kSampleRate * sd.rateRatio));
                    const int64_t end = std::min<int64_t>(sd.frames, (int64_t)(0.3f * kSampleRate * sd.rateRatio));
                    for (int64_t a = 0; a + w <= end; a += w) {
                        double e = 0.0;
                        for (int64_t k = a; k < a + w; ++k) {
                            float x = 0.f;
                            for (int c = 0; c < sd.channels; ++c) x += sd.data()[k * sd.channels + c];
                            e += (double)x * x;
                        }
                        best = std::max(best, (float)std::sqrt(e / (double)w));
                    }
                }
                bySample[z.sample] = best;
            }
            lvl[i] = bySample[z.sample] * std::max(1e-6f, z.gain);
        }
        for (size_t i = 0; i < nz; ++i) {
            SampleZone& z = zones[i];
            // the top layer of these keys
            int top = -1;
            for (const auto& o : zones)
                if (o.trigger == z.trigger && o.loKey == z.loKey && o.hiKey == z.hiKey) top = std::max(top, (int)o.curveHi);
            float g = 1.f;
            if (lvl[i] > 0.f) {
                double sl = 0.0; int n = 0;
                for (size_t j = 0; j < nz; ++j) {
                    const SampleZone& o = zones[j];
                    if (o.trigger == z.trigger && o.loKey == z.loKey && o.hiKey == z.hiKey && o.curveHi == top && lvl[j] > 0.f) { sl += std::log(lvl[j]); ++n; }
                }
                if (n > 0) g = (float)std::exp(sl / n) / lvl[i];
            } else {
                int last = z.curveHi;
                while (last < top) {   // walk up the chain of layers: the next one starts right above the last one's range
                    const SampleZone* up = nullptr;
                    for (const auto& o : zones)
                        if (o.trigger == z.trigger && o.loKey == z.loKey && o.hiKey == z.hiKey && o.curveLo == last + 1) { up = &o; break; }
                    if (!up) break;
                    g /= clampf(up->velGainLo, 0.05f, 1.f);
                    last = up->curveHi;
                }
            }
            z.layerToTop = clampf(g, 0.1f, 10.f);
        }
    }
    if (!autoCrossfade || autoXfade < 0.f) { if (measure) measureCrossfades(); return; }
    // Automatic velocity crossfade: adjacent layers of the same key range, without explicit fades,
    // overlap by +-W velocity units around their boundary and fade equal-power across it.
    const int W = autoXfade > 0.f ? (int)(autoXfade + 0.5f) : 8;
    const size_t nz = zones.size();
    std::vector<int> newLo(nz, -1), newHi(nz, -1), newXfIn(nz, -1), newXfOut(nz, -1);
    for (size_t a = 0; a < nz; ++a) {
        const SampleZone& A = zones[a];
        if (A.xfOutLo != A.hiVel || A.curveHi != A.hiVel) continue;
        for (size_t b = 0; b < nz; ++b) {
            const SampleZone& B = zones[b];
            if (a == b || B.trigger != A.trigger || B.loKey != A.loKey || B.hiKey != A.hiKey) continue;
            if (B.curveLo != A.curveHi + 1 || B.xfInHi != B.loVel) continue;
            const int w = std::min({W, (A.curveHi - A.curveLo + 1) / 3, (B.curveHi - B.curveLo + 1) / 3});
            if (w < 1) continue;
            const int bnd = B.curveLo;
            newHi[a] = bnd + w - 1; newXfOut[a] = bnd - w;
            newLo[b] = bnd - w; newXfIn[b] = bnd + w - 1;
        }
    }
    for (size_t i = 0; i < nz; ++i) {
        SampleZone& z = zones[i];
        if (newHi[i] >= 0) { z.hiVel = (uint8_t)newHi[i]; z.xfOutLo = (uint8_t)newXfOut[i]; }
        if (newLo[i] >= 0) { z.loVel = (uint8_t)newLo[i]; z.xfInHi = (uint8_t)newXfIn[i]; }
    }
    if (measure) measureCrossfades();
}

void SampleSet::measureCrossfades() {
    // Velocity layers are separate recordings: the hammer, bow or stick never meets the string in the
    // same phase twice, and two layers of a note can be half a period apart (they then cancel in a
    // crossfade: -5 dB and a hollow, phasey sound). For every pair of zones that crossfade (same
    // trigger and keys, overlapping velocities), find the lag of best correlation over their first
    // 85 ms (FFT cross-correlation, within +-0.6 period of the root), give every zone of a crossfade
    // chain a start shift that aligns them, and keep the correlation after alignment (xfRho) for the
    // crossfade law in select().
    const size_t nz = zones.size();
    for (auto& z : zones) { z.alignOffset = 0; }
    struct Edge { size_t a, b; int lag; float rho; };
    std::vector<Edge> edges;
    constexpr int N = 4096, F = 8192;
    std::vector<std::complex<float>> X(F), Y(F);
    auto mono = [](const SampleData& sd, int64_t i) {
        if (i < 0 || i >= sd.frames) return 0.f;
        float x = 0.f;
        for (int c = 0; c < sd.channels; ++c) x += sd.data()[i * sd.channels + c];
        return x;
    };
    for (size_t a = 0; a < nz; ++a) {
        for (size_t b = a + 1; b < nz; ++b) {
            const SampleZone &A = zones[a], &B = zones[b];
            if (A.trigger != B.trigger || A.loKey != B.loKey || A.hiKey != B.hiKey) continue;
            if (A.hiVel < B.loVel || B.hiVel < A.loVel) continue;
            if (A.xfOutLo >= A.hiVel && A.xfInHi <= A.loVel && B.xfOutLo >= B.hiVel && B.xfInHi <= B.loVel) continue;
            if (A.sample >= samples.size() || B.sample >= samples.size()) continue;
            const SampleData &sa = samples[A.sample], &sb = samples[B.sample];
            if (!sa.data() || !sb.data() || sa.frames < N || sb.frames < N) continue;
            const float f0 = midiToHz((float)A.root);
            const int maxLag = std::max(8, std::min(480, (int)(0.6f * (float)kSampleRate * sa.rateRatio / f0) + 4));
            for (int i = 0; i < F; ++i) {
                X[i] = {i < N ? mono(sa, (int64_t)A.offset + i) : 0.f, 0.f};
                Y[i] = {i < N ? mono(sb, (int64_t)B.offset + i) : 0.f, 0.f};
            }
            fft(X, false); fft(Y, false);
            double xx = 0, yy = 0;
            for (int i = 0; i < N; ++i) { xx += (double)std::norm(mono(sa, (int64_t)A.offset + i)); yy += (double)std::norm(mono(sb, (int64_t)B.offset + i)); }
            for (int i = 0; i < F; ++i) X[i] = std::conj(X[i]) * Y[i];
            fft(X, true);
            // X[k] = sum_t a[t] b[t + k]: B read k frames later lines up with A
            int best = 0;
            float bestV = -1e30f;
            for (int k = -maxLag; k <= maxLag; ++k) {
                const float v = X[(k + F) % F].real();
                if (v > bestV) { bestV = v; best = k; }
            }
            const float rho = (xx > 0 && yy > 0) ? clampf((float)(bestV / std::sqrt(xx * yy)), -1.f, 1.f) : 0.f;
            edges.push_back({a, b, best, rho});
        }
    }
    // shifts along each crossfade chain (breadth first from the lowest zone of each group)
    std::vector<int> shift(nz, 0);
    std::vector<char> seen(nz, 0);
    std::vector<float> rsum(nz, 0.f);
    std::vector<int> rcnt(nz, 0);
    for (const Edge& e : edges) { rsum[e.a] += e.rho; rcnt[e.a]++; rsum[e.b] += e.rho; rcnt[e.b]++; }
    for (size_t root = 0; root < nz; ++root) {
        if (seen[root] || rcnt[root] == 0) continue;
        std::vector<size_t> queue{root}, members;
        seen[root] = 1;
        while (!queue.empty()) {
            size_t z = queue.back(); queue.pop_back();
            members.push_back(z);
            for (const Edge& e : edges) {
                if (e.a == z && !seen[e.b]) { shift[e.b] = shift[z] + e.lag; seen[e.b] = 1; queue.push_back(e.b); }
                else if (e.b == z && !seen[e.a]) { shift[e.a] = shift[z] - e.lag; seen[e.a] = 1; queue.push_back(e.a); }
            }
        }
        // centre the shifts: some layers start a little later, some a little into the recording
        int lo = 1 << 30, hi = -(1 << 30);
        for (size_t z : members) { lo = std::min(lo, shift[z]); hi = std::max(hi, shift[z]); }
        const int mid = (lo + hi) / 2;
        for (size_t z : members) zones[z].alignOffset = shift[z] - mid;
    }
    for (size_t i = 0; i < nz; ++i) if (rcnt[i]) zones[i].xfRho = clampf(rsum[i] / (float)rcnt[i], -0.5f, 1.f);
}

// ---------------------------------------------------------------- parsing
namespace {
struct ByteReader {
    const uint8_t* p; size_t n, pos = 0; bool ok = true;
    uint32_t u32() { if (pos + 4 > n) { ok = false; return 0; } uint32_t v = p[pos] | p[pos + 1] << 8 | p[pos + 2] << 16 | (uint32_t)p[pos + 3] << 24; pos += 4; return v; }
    uint16_t u16() { if (pos + 2 > n) { ok = false; return 0; } uint16_t v = (uint16_t)(p[pos] | p[pos + 1] << 8); pos += 2; return v; }
    float f32() { uint32_t v = u32(); float f; std::memcpy(&f, &v, 4); return f; }
    uint8_t u8() { if (pos + 1 > n) { ok = false; return 0; } return p[pos++]; }
};
constexpr size_t kZoneV1 = 36, kZoneV2 = 60;

// Channels, rate and length of one stream (Ogg Vorbis or raw NPCM) without decoding it.
bool streamInfo(const uint8_t* d, size_t n, int* ch, int* sr, int64_t* frames) {
    if (n >= 16 && std::memcmp(d, "NPCM", 4) == 0) {
        ByteReader r{d, n, 4};
        *ch = r.u16(); r.u16(); *sr = (int)r.u32(); *frames = r.u32();
        return *ch >= 1 && *ch <= 2 && *sr >= 8000 && 16 + (size_t)*frames * *ch * 2 <= n;
    }
    int err = 0;
    stb_vorbis* v = stb_vorbis_open_memory(d, (int)n, &err, nullptr);
    if (!v) return false;
    stb_vorbis_info info = stb_vorbis_get_info(v);
    *ch = info.channels; *sr = (int)info.sample_rate;
    *frames = (int64_t)stb_vorbis_stream_length_in_samples(v);
    stb_vorbis_close(v);
    return *ch >= 1 && *ch <= 2 && *sr >= 8000 && *frames > 0;
}
// Decodes a stream into `out` (frames x ch int16, preallocated). Frames the stream lacks are zero.
bool decodeStream(const uint8_t* d, size_t n, int16_t* out, int64_t frames, int ch) {
    if (n >= 16 && std::memcmp(d, "NPCM", 4) == 0) {
        std::memcpy(out, d + 16, (size_t)frames * ch * 2);   // little-endian host (arm64, x86-64)
        return true;
    }
    int err = 0;
    stb_vorbis* v = stb_vorbis_open_memory(d, (int)n, &err, nullptr);
    if (!v) return false;
    int64_t pos = 0;
    while (pos < frames) {
        const int64_t want = std::min<int64_t>(frames - pos, 1 << 16);
        int got = stb_vorbis_get_samples_short_interleaved(v, ch, out + pos * ch, (int)(want * ch));
        if (got <= 0) break;
        pos += got;
    }
    stb_vorbis_close(v);
    if (pos < frames) std::memset(out + pos * ch, 0, (size_t)(frames - pos) * ch * 2);
    return pos > 0;
}
}  // namespace

SampleSet* parsePackHeader(const uint8_t* data, size_t size, std::string* err, size_t* tableBytes,
                           std::vector<uint32_t>* offs, std::vector<uint32_t>* sizes) {
    auto fail = [&](const char* m) -> SampleSet* { if (err) *err = m; return nullptr; };
    if (!data || size < 24 || std::memcmp(data, "NSPK", 4) != 0) return fail("not a sample pack");
    ByteReader r{data, size, 4};
    const uint32_t version = r.u32();
    if (version != 1 && version != 2) return fail("unsupported pack version");
    const uint32_t ns = r.u32(), nz = r.u32();
    if (ns == 0 || ns > 16384 || nz == 0 || nz > 32768) return fail("bad counts");
    std::unique_ptr<SampleSet> set(new SampleSet());
    set->flags = r.u32();
    set->gain = r.f32();
    size_t stride = kZoneV1;
    if (version >= 2) {
        if (size < 40) { if (tableBytes) *tableBytes = 40; return fail("short"); }
        stride = r.u32();
        set->autoXfade = r.f32();
        r.u32(); r.u32();
        if (stride < kZoneV2 || stride > 1024) return fail("bad zone stride");
    }
    const size_t need = r.pos + (size_t)ns * 16 + (size_t)nz * stride;
    if (tableBytes) *tableBytes = need;
    if (need > size) return fail("short");
    set->samples.resize(ns);
    std::vector<uint32_t> o(ns), sz(ns);
    for (uint32_t i = 0; i < ns; ++i) {
        o[i] = r.u32(); sz[i] = r.u32();
        set->samples[i].loopStart = r.u32(); set->samples[i].loopEnd = r.u32();
    }
    set->zones.resize(nz);
    for (auto& z : set->zones) {
        const size_t start = r.pos;
        z.loKey = r.u8(); z.hiKey = r.u8(); z.loVel = r.u8(); z.hiVel = r.u8();
        z.root = r.u8(); z.rrCount = r.u8(); z.rrIndex = r.u8(); z.flags = r.u8();
        z.choke = (int8_t)r.u8(); r.u8(); r.u8(); r.u8();
        z.sample = r.u32();
        z.tuneCents = r.f32(); z.gain = r.f32(); z.velGainLo = r.f32(); z.pan = r.f32(); z.decay = r.f32();
        if (z.loVel > z.hiVel || z.loKey > z.hiKey) return fail("bad zone range");
        z.xfInHi = z.loVel; z.xfOutLo = z.hiVel;
        if (version >= 2) {
            z.trigger = r.u8();
            const uint8_t xin = r.u8(), xout = r.u8();
            r.u8();
            z.rtDecay = r.f32();
            z.offset = r.u32(); z.offsetRand = r.u32(); z.legatoOffset = r.u32();
            z.releaseTime = r.f32();
            if (xin > z.loVel && xin <= z.hiVel) z.xfInHi = xin;
            if (xout != 0 && xout >= z.loVel && xout < z.hiVel) z.xfOutLo = xout;
            if (z.trigger > TRIG_PEDAL_UP) return fail("unknown zone trigger");
            r.pos = start + stride;
        }
        z.curveLo = z.loVel; z.curveHi = z.hiVel;
        if (z.sample >= ns) return fail("zone points past the samples");
        if (z.rrCount == 0) z.rrCount = 1;
    }
    if (!r.ok) return fail("truncated header");
    if (offs) *offs = o;
    if (sizes) *sizes = sz;
    return set.release();
}

namespace {
// Fills sample frames/channels/rate and validates loops once the lengths are known.
void setFormat(SampleData& s, int ch, int sr, int64_t frames) {
    s.channels = ch; s.frames = frames;
    s.rateRatio = (float)sr / (float)kSampleRate;
    if (s.loopEnd > frames || s.loopEnd <= s.loopStart + 16) s.loopStart = s.loopEnd = 0;
}
// Runs fn(i) for i in [0, n) on `threads` threads.
template <typename F> void parallelFor(int n, int threads, F fn) {
    std::atomic<int> next{0};
    auto work = [&]() { for (;;) { int i = next.fetch_add(1); if (i >= n) return; fn(i); } };
    threads = std::max(1, std::min(threads, 8));
    std::vector<std::thread> pool;
    for (int t = 1; t < threads; ++t) pool.emplace_back(work);
    work();
    for (auto& t : pool) t.join();
}

SampleSet* decodeToHeap(const uint8_t* data, size_t size, std::string* err, int threads, std::atomic<float>* progress) {
    std::vector<uint32_t> off, len;
    std::unique_ptr<SampleSet> set(parsePackHeader(data, size, err, nullptr, &off, &len));
    if (!set) return nullptr;
    const int ns = (int)set->samples.size();
    for (int i = 0; i < ns; ++i)
        if ((size_t)off[i] + len[i] > size || len[i] < 16) { if (err) *err = "sample data out of range"; return nullptr; }
    std::atomic<bool> bad{false};
    std::atomic<int> done{0};
    parallelFor(ns, threads, [&](int i) {
        if (bad.load()) return;
        int ch = 0, sr = 0; int64_t frames = 0;
        if (!streamInfo(data + off[i], len[i], &ch, &sr, &frames)) { bad = true; return; }
        SampleData& s = set->samples[i];
        s.pcm.resize((size_t)frames * ch);
        if (!decodeStream(data + off[i], len[i], s.pcm.data(), frames, ch)) { bad = true; return; }
        setFormat(s, ch, sr, frames);
        int d = done.fetch_add(1) + 1;
        if (progress) progress->store((float)d / ns);
    });
    if (bad) { if (err) *err = "a sample stream did not decode"; return nullptr; }
    for (auto& s : set->samples) set->bytes += s.pcm.size() * sizeof(int16_t);
    set->finalize();
    return set.release();
}

uint64_t fnv1a(const void* p, size_t n, uint64_t h = 1469598103934665603ull) {
    const uint8_t* b = static_cast<const uint8_t*>(p);
    for (size_t i = 0; i < n; ++i) { h ^= b[i]; h *= 1099511628211ull; }
    return h;
}
volatile uint8_t gTouchSink = 0;
// Touches one byte per page so the kernel brings the range into memory. Returns pages touched.
uint64_t touchPages(const void* p, size_t bytes) {
    if (!p || !bytes) return 0;
    const size_t page = 4096;
    const volatile uint8_t* b = static_cast<const volatile uint8_t*>(p);
    uint8_t acc = 0;
    uint64_t pages = 0;
    const uintptr_t start = (uintptr_t)p & ~(uintptr_t)(page - 1);
    for (uintptr_t a = start; a < (uintptr_t)p + bytes; a += page, ++pages) {
        const uintptr_t at = std::max(a, (uintptr_t)p);
        acc ^= b[at - (uintptr_t)p];
    }
    gTouchSink = acc;
    return pages;
}

// ---- PCM cache file: "NPCC", u32 version, u64 hash, u32 count, u32 reserved,
//      count x { u64 offset, u64 frames, u32 channels, u32 rate }, PCM at 4096-aligned offsets.
constexpr uint32_t kCacheVersion = 1;
struct CacheEntry { uint64_t offset, frames; uint32_t channels, rate; };
std::string baseName(const std::string& asset) {
    size_t s = asset.find_last_of('/');
    std::string b = s == std::string::npos ? asset : asset.substr(s + 1);
    size_t d = b.find_last_of('.');
    return d == std::string::npos ? b : b.substr(0, d);
}
std::string hex64(uint64_t h) { char buf[17]; std::snprintf(buf, sizeof buf, "%016llx", (unsigned long long)h); return buf; }

// Maps a cache file and builds the set's samples on it. `set` already holds zones and loops.
bool mapCache(const std::string& path, uint64_t hash, SampleSet& set) {
    int fd = ::open(path.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) return false;
    struct stat st{};
    if (fstat(fd, &st) != 0 || st.st_size < 24) { ::close(fd); return false; }
    auto m = std::make_shared<Mapping>();
    m->size = (size_t)st.st_size;
    m->base = mmap(nullptr, m->size, PROT_READ, MAP_PRIVATE, fd, 0);
    ::close(fd);
    if (m->base == MAP_FAILED) { m->base = nullptr; return false; }
    const uint8_t* b = static_cast<const uint8_t*>(m->base);
    ByteReader r{b, m->size, 0};
    if (std::memcmp(b, "NPCC", 4) != 0) return false;
    r.pos = 4;
    if (r.u32() != kCacheVersion) return false;
    uint64_t h = r.u32(); h |= (uint64_t)r.u32() << 32;
    const uint32_t count = r.u32(); r.u32();
    if (h != hash || count != set.samples.size()) return false;
    if (24 + (size_t)count * 24 > m->size) return false;
    size_t bytes = 0;
    for (uint32_t i = 0; i < count; ++i) {
        CacheEntry e;
        std::memcpy(&e, b + 24 + (size_t)i * 24, sizeof e);
        if (e.channels < 1 || e.channels > 2 || e.rate < 8000 || e.offset % 2 || e.offset + e.frames * e.channels * 2 > m->size) return false;
        SampleData& s = set.samples[i];
        s.mapped = reinterpret_cast<const int16_t*>(b + e.offset);
        setFormat(s, (int)e.channels, (int)e.rate, (int64_t)e.frames);
        bytes += (size_t)e.frames * e.channels * 2;
    }
    set.mapping = m;
    set.mappedFile = true;
    set.bytes = bytes;
    madvise(m->base, m->size, MADV_RANDOM);   // no blanket readahead: the prefetch thread reads what plays
    return true;
}

// Decodes every stream of a pack straight into a cache file (peak memory: one sample per thread).
bool writeCache(const std::string& path, uint64_t hash, const uint8_t* data, size_t size, const std::vector<uint32_t>& off,
                const std::vector<uint32_t>& len, int threads, std::atomic<float>* progress, std::string* err) {
    const size_t ns = off.size();
    std::vector<CacheEntry> ent(ns);
    uint64_t pos = (24 + ns * 24 + 4095) & ~(uint64_t)4095;
    for (size_t i = 0; i < ns; ++i) {
        if ((size_t)off[i] + len[i] > size || len[i] < 16) { if (err) *err = "sample data out of range"; return false; }
        int ch = 0, sr = 0; int64_t frames = 0;
        if (!streamInfo(data + off[i], len[i], &ch, &sr, &frames)) { if (err) *err = "a sample stream did not open"; return false; }
        ent[i] = {pos, (uint64_t)frames, (uint32_t)ch, (uint32_t)sr};
        pos = (pos + (uint64_t)frames * ch * 2 + 4095) & ~(uint64_t)4095;
    }
    const std::string tmp = path + ".tmp";
    int fd = ::open(tmp.c_str(), O_RDWR | O_CREAT | O_TRUNC | O_CLOEXEC, 0600);
    if (fd < 0) { if (err) *err = "cache file not writable"; return false; }
    bool ok = ftruncate(fd, (off_t)pos) == 0;
    uint8_t head[24] = {'N', 'P', 'C', 'C'};
    const uint32_t ver = kCacheVersion, cnt = (uint32_t)ns, zero = 0;
    std::memcpy(head + 4, &ver, 4); std::memcpy(head + 8, &hash, 8); std::memcpy(head + 16, &cnt, 4); std::memcpy(head + 20, &zero, 4);
    ok = ok && pwrite(fd, head, 24, 0) == 24;
    ok = ok && pwrite(fd, ent.data(), ns * 24, 24) == (ssize_t)(ns * 24);
    std::atomic<bool> bad{!ok};
    std::atomic<int> done{0};
    parallelFor((int)ns, threads, [&](int i) {
        if (bad.load()) return;
        const CacheEntry& e = ent[i];
        std::vector<int16_t> pcm((size_t)e.frames * e.channels);
        if (!decodeStream(data + off[i], len[i], pcm.data(), (int64_t)e.frames, (int)e.channels)) { bad = true; return; }
        const size_t bytes = pcm.size() * 2;
        size_t w = 0;
        while (w < bytes) {
            ssize_t k = pwrite(fd, reinterpret_cast<const uint8_t*>(pcm.data()) + w, bytes - w, (off_t)(e.offset + w));
            if (k <= 0) { bad = true; return; }
            w += (size_t)k;
        }
        int d = done.fetch_add(1) + 1;
        if (progress) progress->store((float)d / ns);
    });
    ::close(fd);
    if (bad) { ::unlink(tmp.c_str()); if (err) *err = "cache write failed"; return false; }
    if (::rename(tmp.c_str(), path.c_str()) != 0) { ::unlink(tmp.c_str()); if (err) *err = "cache rename failed"; return false; }
    return true;
}
void removeStale(const std::string& dir, const std::string& base, const std::string& keep) {
    DIR* d = opendir(dir.c_str());
    if (!d) return;
    while (dirent* e = readdir(d)) {
        std::string n = e->d_name;
        if (n.size() > base.size() + 1 && n.compare(0, base.size() + 1, base + ".") == 0 && n != keep)
            ::unlink((dir + "/" + n).c_str());
    }
    closedir(d);
}
void lowerPriority() {
#if defined(__linux__) || defined(__ANDROID__)
    setpriority(PRIO_PROCESS, (id_t)gettid(), 10);
#endif
}
}  // namespace

SampleSet* decodeSamplePack(const uint8_t* data, size_t size, std::string* err, int threads) {
    return decodeToHeap(data, size, err, threads, nullptr);
}

// ---------------------------------------------------------------- bank
struct SampleSetBank::Impl {
    std::mutex m;
    std::condition_variable cv, loadCv;
    std::thread urgentLoader, bgLoader, prefetch;
    bool quit = false, started = false;
    std::bitset<kMaxSampleSets> queuedUrgent, queuedBg;
    std::string userPath[kMaxSampleSets];   // registered user packs (kUserPackFirst..kUserPackLast)
    Reader reader = nullptr;
    void* readerCtx = nullptr;
    std::string dir, cacheDir, buildTag;
    std::unique_ptr<SampleSet> owner[kMaxSampleSets];
    struct Retired { SampleSet* s; std::chrono::steady_clock::time_point t; };
    std::vector<Retired> retired;
    std::chrono::steady_clock::time_point t0 = std::chrono::steady_clock::now();
    std::atomic<uint64_t> pagesPrefetched{0}, headTouches{0};
    std::atomic<double> lastLoadMs{0.0};
    std::atomic<bool> lastLoadMapped{false};
};

SampleSetBank& SampleSetBank::instance() { static SampleSetBank b; return b; }

SampleSetBank::SampleSetBank() : impl_(new Impl()) {
    for (auto& s : sets_) s.store(nullptr);
    for (auto& s : state_) s.store(0);
    for (auto& p : progress_) p.store(0.f);
    for (auto& p : pending_) p.store(0);
    for (auto& f : userFallback_) f.store(FALLBACK_STRUCK);
    const char* env = std::getenv("NIGUN_ASSET_DIR");
    if (env && *env) impl_->dir = env;
}

SampleSetBank::~SampleSetBank() {
    {
        std::lock_guard<std::mutex> g(impl_->m);
        impl_->quit = true;
    }
    impl_->cv.notify_all();
    impl_->loadCv.notify_all();
    for (std::thread* t : {&impl_->urgentLoader, &impl_->bgLoader, &impl_->prefetch}) if (t->joinable()) t->join();
    for (auto& r : impl_->retired) delete r.s;
}

void SampleSetBank::setReader(Reader r, void* ctx) {
    std::lock_guard<std::mutex> g(impl_->m);
    impl_->reader = r; impl_->readerCtx = ctx;
    for (auto& st : state_) if (st.load() == -1) st.store(0);   // a load that failed for want of a source may now succeed
}
void SampleSetBank::setDirectory(const std::string& dir) {
    std::lock_guard<std::mutex> g(impl_->m);
    impl_->dir = dir;
    for (auto& st : state_) if (st.load() == -1) st.store(0);
}
std::string SampleSetBank::directory() const {
    std::lock_guard<std::mutex> g(impl_->m);
    return impl_->dir;
}
void SampleSetBank::setCacheDirectory(const std::string& dir, const std::string& buildTag) {
    if (!dir.empty()) ::mkdir(dir.c_str(), 0700);
    std::lock_guard<std::mutex> g(impl_->m);
    impl_->cacheDir = dir; impl_->buildTag = buildTag;
}

size_t SampleSetBank::loadedBytes() const {
    size_t b = 0;
    for (auto& s : sets_) if (const SampleSet* x = s.load()) b += x->bytes;
    return b;
}
size_t SampleSetBank::heapBytes() const {
    size_t b = 0;
    for (auto& s : sets_) if (const SampleSet* x = s.load()) if (!x->mappedFile) b += x->bytes;
    return b;
}
size_t SampleSetBank::residentBytes() const {
    // heap packs count whole; a mapped pack counts the pages this process has mapped in now (Rss of the
    // mapping in /proc/self/smaps: what the system charges the app; the file's page cache beyond that is
    // reclaimable and not ours)
    std::vector<std::pair<uintptr_t, size_t>> maps;
    size_t b = 0;
    {
        std::lock_guard<std::mutex> g(impl_->m);
        for (auto& o : impl_->owner) {
            if (!o) continue;
            if (o->mappedFile && o->mapping) maps.push_back({(uintptr_t)o->mapping->base, o->mapping->size});
            else b += o->bytes;
        }
        for (auto& r : impl_->retired)
            if (r.s->mappedFile && r.s->mapping) maps.push_back({(uintptr_t)r.s->mapping->base, r.s->mapping->size});
            else b += r.s->bytes;
    }
    if (maps.empty()) return b;
    FILE* f = std::fopen("/proc/self/smaps", "r");
    if (!f) {
        // no smaps: page-cache residency (an upper bound)
        std::vector<unsigned char> vec;
        for (auto& m : maps) {
            vec.assign((m.second + 4095) / 4096, 0);
            if (mincore((void*)m.first, m.second, vec.data()) == 0) for (unsigned char c : vec) b += (c & 1) ? 4096 : 0;
        }
        return b;
    }
    char line[512];
    bool ours = false;
    while (std::fgets(line, sizeof line, f)) {
        unsigned long lo = 0, hi = 0;
        if (std::sscanf(line, "%lx-%lx ", &lo, &hi) == 2 && std::strchr(line, '-') && line[0] != ' ') {
            ours = false;
            for (auto& m : maps) if ((uintptr_t)lo >= m.first && (uintptr_t)lo < m.first + m.second) ours = true;
            continue;
        }
        unsigned long kb = 0;
        if (ours && std::sscanf(line, "Rss: %lu kB", &kb) == 1) b += (size_t)kb * 1024;
    }
    std::fclose(f);
    return b;
}

std::string SampleSetBank::packName(int id) const {
    if (id >= kUserPackFirst && id <= kUserPackLast) {
        std::lock_guard<std::mutex> g(impl_->m);
        return impl_->userPath[id];
    }
    return samplePackAsset(id);
}

bool SampleSetBank::readPack(int id, size_t maxBytes, std::vector<uint8_t>& out) {
    if (id < kUserPackFirst) return readAsset(samplePackAsset(id), out, maxBytes);
    // a user pack: a file at an absolute path
    const std::string path = packName(id);
    if (path.empty()) return false;
    FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return false;
    std::fseek(f, 0, SEEK_END);
    const long n = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    if (n <= 0) { std::fclose(f); return false; }
    const size_t want = maxBytes ? std::min((size_t)n, maxBytes) : (size_t)n;
    out.resize(want);
    const size_t got = std::fread(out.data(), 1, want, f);
    std::fclose(f);
    return got == want;
}

bool SampleSetBank::registerUserPack(int id, const std::string& path, PackFallback fallback) {
    if (id < kUserPackFirst || id > kUserPackLast || path.empty()) return false;
    bool changed;
    {
        std::lock_guard<std::mutex> g(impl_->m);
        changed = impl_->userPath[id] != path;
        impl_->userPath[id] = path;
    }
    userFallback_[id].store((uint8_t)fallback);
    // another file under this id (an instrument rebuilt or replaced): the old one goes once its voices end
    if (changed) unload(id);
    if (state_[id].load() == -1 || changed) { state_[id].store(0); progress_[id].store(0.f); }
    return true;
}

void SampleSetBank::unregisterUserPack(int id) {
    if (id < kUserPackFirst || id > kUserPackLast) return;
    unload(id);
    std::lock_guard<std::mutex> g(impl_->m);
    impl_->userPath[id].clear();
    state_[id].store(0);
}

std::string SampleSetBank::userPackPath(int id) const {
    return (id >= kUserPackFirst && id <= kUserPackLast) ? packName(id) : std::string();
}

bool SampleSetBank::readAsset(const char* name, std::vector<uint8_t>& out, size_t maxBytes) {
    if (!name || !*name) return false;
    Reader rd; void* ctx; std::string dir;
    {
        std::lock_guard<std::mutex> g(impl_->m);
        rd = impl_->reader; ctx = impl_->readerCtx; dir = impl_->dir;
    }
    if (rd && rd(ctx, name, maxBytes, out)) return true;
    // directory: the configured one, then the source tree (host tests run from app/ or the repo root)
    const std::string tries[] = {dir, "src/main/assets", "app/src/main/assets", "../app/src/main/assets"};
    for (const auto& d : tries) {
        if (d.empty()) continue;
        std::string path = d + "/" + name;
        FILE* f = std::fopen(path.c_str(), "rb");
        if (!f) continue;
        std::fseek(f, 0, SEEK_END);
        long n = std::ftell(f);
        std::fseek(f, 0, SEEK_SET);
        if (n <= 0) { std::fclose(f); continue; }
        size_t want = maxBytes ? std::min((size_t)n, maxBytes) : (size_t)n;
        out.resize(want);
        size_t got = std::fread(out.data(), 1, want, f);
        std::fclose(f);
        if (got == want) return true;
    }
    return false;
}

bool SampleSetBank::cachedOnDisk(int id) const {
    std::string cache;
    { std::lock_guard<std::mutex> g(impl_->m); cache = impl_->cacheDir; }
    const std::string name = packName(id);
    if (cache.empty() || name.empty()) return false;
    DIR* d = opendir(cache.c_str());
    if (!d) return false;
    const std::string base = baseName(name) + ".";
    bool found = false;
    while (dirent* e = readdir(d)) {
        std::string n = e->d_name;
        if (n.compare(0, base.size(), base) == 0 && n.size() > 4 && n.compare(n.size() - 4, 4, ".pcm") == 0) found = true;
    }
    closedir(d);
    return found;
}

SampleSet* SampleSetBank::loadMapped(int id, const std::string& name, std::string* err) {
    std::string cache, tag;
    { std::lock_guard<std::mutex> g(impl_->m); cache = impl_->cacheDir; tag = impl_->buildTag; }
    if (cache.empty()) return nullptr;
    // the header and tables only: the hash of the tables (offsets and sizes of every stream) plus the
    // app build identifies the decoded content
    std::vector<uint8_t> head;
    size_t table = 64;
    std::vector<uint32_t> off, len;
    std::unique_ptr<SampleSet> set;
    for (int attempt = 0; attempt < 3 && !set; ++attempt) {
        if (!readPack(id, table, head)) return nullptr;
        std::string e2;
        size_t need = 0;
        set.reset(parsePackHeader(head.data(), head.size(), &e2, &need, &off, &len));
        if (!set && (e2 != "short" || need <= head.size())) { if (err) *err = e2; return nullptr; }
        table = need;
    }
    if (!set) return nullptr;
    uint64_t packSize = 0;
    for (size_t i = 0; i < off.size(); ++i) packSize = std::max<uint64_t>(packSize, (uint64_t)off[i] + len[i]);
    uint64_t h = fnv1a(head.data(), table);
    h = fnv1a(&packSize, sizeof packSize, h);
    h = fnv1a(tag.data(), tag.size(), h);
    const std::string base = baseName(name);
    const std::string file = base + "." + hex64(h) + ".pcm";
    const std::string path = cache + "/" + file;
    // the phase alignment of crossfading layers (measureCrossfades: FFTs over every pair) is stored next
    // to the cache file, so that a later start only maps
    const std::string side = path + ".zones";
    auto readSide = [&](SampleSet& s2) {
        std::vector<uint8_t> b;
        FILE* f = std::fopen(side.c_str(), "rb");
        if (!f) return false;
        uint8_t buf[4096];
        size_t k;
        while ((k = std::fread(buf, 1, sizeof buf, f)) > 0) b.insert(b.end(), buf, buf + k);
        std::fclose(f);
        if (b.size() != 16 + s2.zones.size() * 8 || std::memcmp(b.data(), "NPCZ", 4) != 0) return false;
        uint64_t hh; uint32_t nz;
        std::memcpy(&hh, b.data() + 4, 8); std::memcpy(&nz, b.data() + 12, 4);
        if (hh != h || nz != s2.zones.size()) return false;
        for (size_t i = 0; i < nz; ++i) {
            std::memcpy(&s2.zones[i].alignOffset, b.data() + 16 + i * 8, 4);
            std::memcpy(&s2.zones[i].xfRho, b.data() + 20 + i * 8, 4);
        }
        return true;
    };
    auto writeSide = [&](const SampleSet& s2) {
        std::vector<uint8_t> b(16 + s2.zones.size() * 8);
        std::memcpy(b.data(), "NPCZ", 4); std::memcpy(b.data() + 4, &h, 8);
        const uint32_t nz = (uint32_t)s2.zones.size(); std::memcpy(b.data() + 12, &nz, 4);
        for (size_t i = 0; i < nz; ++i) {
            std::memcpy(b.data() + 16 + i * 8, &s2.zones[i].alignOffset, 4);
            std::memcpy(b.data() + 20 + i * 8, &s2.zones[i].xfRho, 4);
        }
        const std::string tmp = side + ".tmp";
        if (FILE* f = std::fopen(tmp.c_str(), "wb")) {
            const bool ok = std::fwrite(b.data(), 1, b.size(), f) == b.size();
            std::fclose(f);
            if (!ok || std::rename(tmp.c_str(), side.c_str()) != 0) ::unlink(tmp.c_str());
        }
    };
    if (mapCache(path, h, *set)) {
        set->finalize(true, false);
        if (!readSide(*set)) { set->measureCrossfades(); writeSide(*set); }
        return set.release();
    }
    // first use (or a new build): decode the whole pack into the cache file, then map it
    std::vector<uint8_t> all;
    if (!readPack(id, 0, all)) return nullptr;
    if (!writeCache(path, h, all.data(), all.size(), off, len, 3, &progress_[id], err)) return nullptr;
    all.clear(); all.shrink_to_fit();
    removeStale(cache, base, file);
    if (!mapCache(path, h, *set)) { if (err) *err = "cache map failed"; return nullptr; }
    set->finalize();
    writeSide(*set);
    return set.release();
}

void SampleSetBank::install(int id, SampleSet* set) {
    if (id <= 0 || id >= kMaxSampleSets || !set) { delete set; return; }
    if (!set->finalized) set->finalize();
    set->lastUse.store(clock());
    std::lock_guard<std::mutex> g(impl_->m);
    if (impl_->owner[id]) impl_->retired.push_back({impl_->owner[id].release(), std::chrono::steady_clock::now()});
    impl_->owner[id].reset(set);
    sets_[id].store(set, std::memory_order_release);
    state_[id].store(2);
    progress_[id].store(1.f);
}

bool SampleSetBank::unload(int id) {
    if (id <= 0 || id >= kMaxSampleSets) return false;
    std::lock_guard<std::mutex> g(impl_->m);
    if (!impl_->owner[id]) return false;
    sets_[id].store(nullptr, std::memory_order_release);
    impl_->retired.push_back({impl_->owner[id].release(), std::chrono::steady_clock::now()});
    state_[id].store(0);
    progress_[id].store(0.f);
    return true;
}

void SampleSetBank::collect(bool force) {
    std::lock_guard<std::mutex> g(impl_->m);
    const auto now = std::chrono::steady_clock::now();
    for (size_t i = 0; i < impl_->retired.size();) {
        auto& r = impl_->retired[i];
        // the audio thread may hold the pointer between get() and taking a voice reference for a few
        // microseconds of one callback: two seconds without voices is a wide margin
        const bool idle = r.s->voices.load() == 0;
        if (idle && (force || now - r.t > std::chrono::seconds(2))) {
            delete r.s;
            r = impl_->retired.back();
            impl_->retired.pop_back();
        } else {
            ++i;
        }
    }
}

void SampleSetBank::makeRoom(size_t need, int except) {
    const size_t budget = budget_.load();
    for (int guard = 0; guard < kMaxSampleSets && heapBytes() + need > budget; ++guard) {
        int victim = -1;
        uint32_t oldest = UINT32_MAX;
        for (int id = 1; id < kMaxSampleSets; ++id) {
            const SampleSet* s = sets_[id].load();
            if (!s || id == except || s->mappedFile || s->voices.load() > 0) continue;
            if (s->lastUse.load() < oldest) { oldest = s->lastUse.load(); victim = id; }
        }
        if (victim < 0) break;
        unload(victim);
    }
}

bool SampleSetBank::loadNow(int id) {
    if (id <= 0 || id >= kMaxSampleSets) return false;
    // claim the load (another thread may be loading this pack: wait for it)
    for (;;) {
        if (sets_[id].load()) return true;
        int s = state_[id].load();
        if (s == -1) return false;   // failed before: don't retry on every note
        if (s == 2) return sets_[id].load() != nullptr;
        if (s == 0 && state_[id].compare_exchange_strong(s, 1)) break;
        std::unique_lock<std::mutex> lk(impl_->m);
        impl_->loadCv.wait_for(lk, std::chrono::milliseconds(20));
        if (impl_->quit) return false;
    }
    progress_[id].store(0.f);
    const auto t0 = std::chrono::steady_clock::now();
    std::string err;
    const std::string name = packName(id);
    SampleSet* s = name.empty() ? nullptr : loadMapped(id, name, &err);
    bool mapped = s != nullptr;
    if (!s) {
        std::vector<uint8_t> bytes;
        if (readPack(id, 0, bytes)) {
            s = decodeToHeap(bytes.data(), bytes.size(), &err, 3, &progress_[id]);
            if (s) makeRoom(s->bytes, id);
        } else if (err.empty()) {
            err = "pack not found";
        }
    }
    if (!s) {
        std::fprintf(stderr, "nigun: sample pack %d: %s\n", id, err.c_str());
        state_[id].store(-1);
        impl_->loadCv.notify_all();
        return false;
    }
    // bring the start of every sample into memory now: the first note must not wait for the flash
    if (s->mappedFile) {
        for (auto& sd : s->samples) {
            const int64_t hf = std::min<int64_t>(sd.frames, (int64_t)(kHeadSeconds * kSampleRate * sd.rateRatio));
            impl_->headTouches += touchPages(sd.data(), (size_t)hf * sd.channels * 2);
        }
    }
    impl_->lastLoadMs = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
    impl_->lastLoadMapped = mapped;
    install(id, s);
    impl_->loadCv.notify_all();
    return true;
}

void SampleSetBank::loaderLoop(bool urgent) {
    if (!urgent) lowerPriority();
    std::unique_lock<std::mutex> lk(impl_->m);
    while (!impl_->quit) {
        std::bitset<kMaxSampleSets> want;
        if (urgent) {
            want = impl_->queuedUrgent;
            for (int w = 0; w < kMaxSampleSets / 32; ++w) {
                const uint32_t bits = pending_[w].exchange(0, std::memory_order_relaxed);
                for (int b = 0; b < 32; ++b) if (bits & (1u << b)) want.set((size_t)(w * 32 + b));
            }
            impl_->queuedUrgent.reset();
        } else {
            // one pack at a time, so a new urgent request is never queued behind a long preload list
            for (int id = 1; id < kMaxSampleSets; ++id)
                if (impl_->queuedBg.test((size_t)id)) { want.set((size_t)id); impl_->queuedBg.reset((size_t)id); break; }
        }
        if (want.any()) {
            lk.unlock();
            for (int id = 1; id < kMaxSampleSets; ++id) if (want.test((size_t)id)) loadNow(id);
            lk.lock();
            continue;
        }
        // the audio thread cannot notify: poll its request bits a few times a second
        impl_->cv.wait_for(lk, std::chrono::milliseconds(urgent ? 25 : 1000));
    }
}

int SampleSetBank::streamOpen(const SampleData& sd, int64_t frame) {
    if (!sd.mapped) return -1;
    static std::atomic<uint32_t> hint{0};
    const uint32_t h0 = hint.fetch_add(1, std::memory_order_relaxed);
    for (int k = 0; k < kStreamSlots; ++k) {
        const int i = (int)((h0 + (uint32_t)k) % kStreamSlots);
        const SampleData* expected = nullptr;
        if (streams_[i].sd.load(std::memory_order_relaxed) == nullptr) {
            streams_[i].pos.store(frame, std::memory_order_relaxed);
            if (streams_[i].sd.compare_exchange_strong(expected, &sd, std::memory_order_acq_rel)) return i;
        }
    }
    return -1;
}

void SampleSetBank::prefetchLoop() {
    lowerPriority();
    const SampleData* last[kStreamSlots] = {nullptr};
    int64_t done[kStreamSlots] = {0};
    auto lastHeads = std::chrono::steady_clock::now() - std::chrono::seconds(10);
    auto lastCollect = lastHeads;
    auto lastStream = std::chrono::steady_clock::now();
    std::unique_lock<std::mutex> lk(impl_->m);
    while (!impl_->quit) {
        lk.unlock();
        const auto now = std::chrono::steady_clock::now();
        clock_.store((uint32_t)std::chrono::duration_cast<std::chrono::seconds>(now - impl_->t0).count(), std::memory_order_relaxed);
        // read ahead of every playing voice of a mapped sample
        int streaming = 0;
        for (int i = 0; i < kStreamSlots; ++i) {
            const SampleData* sd = streams_[i].sd.load(std::memory_order_acquire);
            if (!sd) { last[i] = nullptr; continue; }
            ++streaming;
            if (sd != last[i]) { last[i] = sd; done[i] = 0; }
            const int64_t pos = std::max<int64_t>(0, streams_[i].pos.load(std::memory_order_relaxed));
            const int64_t ahead = (int64_t)(kAheadSeconds * kSampleRate * 2.f * sd->rateRatio);   // x2: notes pitched up read faster
            const int64_t from = std::max(pos, done[i]);
            int64_t to = std::min(sd->frames, pos + ahead);
            if (sd->loopEnd > sd->loopStart && to >= sd->loopEnd) to = sd->loopEnd;   // looped: the whole loop stays in
            if (to > from) {
                const size_t fb = (size_t)from * sd->channels * 2, tb = (size_t)to * sd->channels * 2;
                impl_->pagesPrefetched += touchPages(reinterpret_cast<const uint8_t*>(sd->data()) + fb, tb - fb);
                done[i] = to;
            }
        }
        // keep the heads of recently used packs resident (re-touched every second)
        if (now - lastHeads > std::chrono::seconds(1)) {
            lastHeads = now;
            const uint32_t c = clock();
            for (int id = 1; id < kMaxSampleSets; ++id) {
                const SampleSet* s = sets_[id].load();
                if (!s || !s->mappedFile || c - s->lastUse.load() > 600) continue;
                s->voices.fetch_add(1);   // keep it alive while touching (unload waits for voices == 0)
                if (sets_[id].load() == s) {
                    for (auto& sd : s->samples) {
                        const int64_t hf = std::min<int64_t>(sd.frames, (int64_t)(kHeadSeconds * kSampleRate * sd.rateRatio));
                        impl_->headTouches += touchPages(sd.data(), (size_t)hf * sd.channels * 2);
                    }
                }
                s->voices.fetch_sub(1);
            }
        }
        if (now - lastCollect > std::chrono::milliseconds(500)) { lastCollect = now; collect(false); }
        // wake often only while voices stream (4 ms; the read-ahead is 0.6 s); idle, rarely, so that a phone
        // at rest is not kept awake: a new voice plays its resident 0.35 s head until the next wake-up
        if (streaming) lastStream = now;
        const auto idle = now - lastStream;
        const int waitMs = streaming ? 4 : (idle < std::chrono::seconds(60) ? 40 : 200);   // < the 0.35 s head
        lk.lock();
        impl_->cv.wait_for(lk, std::chrono::milliseconds(waitMs));
    }
}

void SampleSetBank::start() {
    std::lock_guard<std::mutex> g(impl_->m);
    if (impl_->started || impl_->quit) return;
    impl_->started = true;
    impl_->urgentLoader = std::thread([this] { loaderLoop(true); });
    impl_->bgLoader = std::thread([this] { loaderLoop(false); });
    impl_->prefetch = std::thread([this] { prefetchLoop(); });
}

void SampleSetBank::requestAsync(int id, bool urgent) {
    if (id <= 0 || id >= kMaxSampleSets || sets_[id].load() || state_[id].load() == -1) return;
    {
        std::lock_guard<std::mutex> g(impl_->m);
        if (urgent) impl_->queuedUrgent.set((size_t)id); else impl_->queuedBg.set((size_t)id);
    }
    start();
    impl_->cv.notify_all();
}

void SampleSetBank::preload(uint32_t mask) {
    for (int id = 1; id < 32; ++id) if ((mask & (1u << id)) && *samplePackAsset(id)) requestAsync(id, false);
}

size_t SampleSetBank::trim(int level, uint32_t keepMask) {
    std::bitset<kMaxSampleSets> keep;
    for (int id = 1; id < 32; ++id) if ((keepMask >> id) & 1u) keep.set((size_t)id);
    return trim(level, keep);
}

size_t SampleSetBank::trim(int level, const std::bitset<kMaxSampleSets>& keepMask) {
    // Android ComponentCallbacks2 levels: 5 RUNNING_MODERATE, 10 RUNNING_LOW, 15 RUNNING_CRITICAL,
    // 20 UI_HIDDEN, 40 BACKGROUND, 60 MODERATE, 80 COMPLETE
    size_t freed = 0;
    const uint32_t now = clock();
    for (int id = 1; id < kMaxSampleSets; ++id) {
        const SampleSet* s = sets_[id].load();
        if (!s) continue;
        const bool keep = keepMask.test((size_t)id);
        const bool busy = s->voices.load() > 0;
        const uint32_t idle = now - s->lastUse.load();
        bool drop = false;
        if (!keep && !busy) {
            if (level >= 40) drop = true;                       // in the background: keep only what the project uses
            else if (level >= 10) drop = idle > 20;             // running low: anything not played lately
            else if (level >= 5) drop = idle > 300;
        }
        if (drop) { freed += s->bytes; unload(id); continue; }
        // a pack in use: drop the cold part of every sample that is not playing (it comes back from
        // the cache file through the prefetch); heads stay
        if (s->mappedFile && level >= 10) {
            for (auto& sd : s->samples) {
                bool playing = false;
                for (auto& st : streams_) if (st.sd.load(std::memory_order_relaxed) == &sd) { playing = true; break; }
                if (playing) continue;
                const int64_t hf = (int64_t)(kHeadSeconds * kSampleRate * sd.rateRatio);
                if (sd.frames <= hf) continue;
                uintptr_t a = ((uintptr_t)(sd.data() + hf * sd.channels) + 4095) & ~(uintptr_t)4095;
                uintptr_t b = (uintptr_t)(sd.data() + sd.frames * sd.channels) & ~(uintptr_t)4095;
                if (b > a && madvise((void*)a, b - a, MADV_DONTNEED) == 0) freed += b - a;
            }
        }
    }
    collect(false);
    return freed;
}

SampleSetBank::Stats SampleSetBank::stats() const {
    Stats s{};
    s.pagesPrefetched = impl_->pagesPrefetched.load();
    s.headTouches = impl_->headTouches.load();
    for (auto& st : streams_) s.streamsActive += st.sd.load(std::memory_order_relaxed) ? 1 : 0;
    { std::lock_guard<std::mutex> g(impl_->m); s.retiredPending = (int)impl_->retired.size(); }
    s.lastLoadMs = impl_->lastLoadMs.load();
    s.lastLoadMapped = impl_->lastLoadMapped.load();
    return s;
}

}  // namespace nigun
