// Sampled-instrument playback (round 4): velocity crossfades, round robins and hit variation,
// natural release and release samples, legato and vibrato, sustain pedal and sympathetic strings,
// quarter tones on recordings, click-free voice stealing, the first note while a pack loads, the
// mmap'ed PCM cache, and the CPU and memory of a full band. Nobody listens here: every claim is a
// measurement printed by the test.
#include <dirent.h>
#include <fstream>
#include <thread>
#include <unistd.h>
#include "Fft.h"

namespace {

// ---------------------------------------------------------------- helpers
// A synthetic recording at 48 kHz: harmonics of f0 (amplitudes h), 1 ms attack, optional exponential
// decay, optional noise burst at the start (an attack transient), optional loop (f0 a multiple of 375 Hz
// has an integer period of 128 frames, so the loop is exact).
SampleData synth(float seconds, double f0, std::vector<float> h, float amp, float decayTau, bool loop, float burst = 0.f,
                 uint32_t seed = 1) {
    SampleData d;
    d.channels = 1;
    d.frames = (int64_t)(seconds * kSampleRate);
    d.pcm.resize((size_t)d.frames);
    Rng rng(seed);
    for (int64_t i = 0; i < d.frames; ++i) {
        const double t = (double)i / kSampleRate;
        double s = 0;
        for (size_t k = 0; k < h.size(); ++k) s += h[k] * std::sin(2 * M_PI * f0 * (k + 1) * t);
        double env = std::min(1.0, t / 0.001);
        if (decayTau > 0) env *= std::exp(-t / decayTau);
        if (burst > 0 && t < 0.02) s += burst * rng.bi() * (1.0 - t / 0.02);
        d.pcm[(size_t)i] = (int16_t)std::lround(std::max(-1.0, std::min(1.0, amp * s * env)) * 32767.0);
    }
    if (loop) { d.loopStart = 128 * 200; d.loopEnd = d.frames - (d.frames % 128) - 128 * 10; }
    return d;
}
SampleZone zone(uint32_t sample, int lo, int hi, int root, int loVel = 0, int hiVel = 127, float velGainLo = 0.5f) {
    SampleZone z;
    z.sample = sample; z.loKey = (uint8_t)lo; z.hiKey = (uint8_t)hi; z.root = (uint8_t)root;
    z.loVel = (uint8_t)loVel; z.hiVel = (uint8_t)hiVel; z.curveLo = z.loVel; z.curveHi = z.hiVel;
    z.xfInHi = z.loVel; z.xfOutLo = z.hiVel; z.velGainLo = velGainLo;
    return z;
}
// the 375 Hz recordings are "F#4 + 14 cents": tuneCents makes them play exactly in tune
const float kTune375 = (float)(1200.0 * std::log2(375.0 / 369.9944227));   // +23.26 cents

SampleSet* makeSet(std::vector<SampleData> samples, std::vector<SampleZone> zones, uint32_t flags = 0, bool autoXfade = true) {
    auto* s = new SampleSet();
    s->samples = std::move(samples);
    s->zones = std::move(zones);
    s->flags = flags;
    for (auto& d : s->samples) s->bytes += d.pcm.size() * 2;
    s->finalize(autoXfade);
    return s;
}
// largest 4th difference relative to the signal peak: smooth audio below ~1 kHz stays under 1e-3; a step
// (click) of size A gives about 3A, i.e. a ratio near 1
double clickiness(const std::vector<float>& x, size_t a = 0, size_t b = SIZE_MAX) {
    b = std::min(b, x.size());
    double m = 0, pk = 1e-9;
    for (size_t i = std::max<size_t>(a, 4); i < b; ++i) {
        const double d4 = x[i] - 4.0 * x[i - 1] + 6.0 * x[i - 2] - 4.0 * x[i - 3] + x[i - 4];
        if (std::fabs(d4) > m && std::getenv("NIGUN_CLICK")) std::printf("      d4 %.5f at %zu (%.4f s): %.5f %.5f %.5f %.5f %.5f\n", d4, i, i / 48000.0, x[i - 4], x[i - 3], x[i - 2], x[i - 1], x[i]);
        m = std::max(m, std::fabs(d4));
        pk = std::max(pk, (double)std::fabs(x[i]));
    }
    return m / pk;
}
// spectral centroid (Hz) of a window by FFT (Hann, 8192)
double centroid(const std::vector<float>& x, size_t a, size_t n = 8192) {
    std::vector<std::complex<float>> buf(8192);
    for (size_t i = 0; i < 8192; ++i) {
        const float w = 0.5f - 0.5f * std::cos(kTwoPi * (float)i / 8192.f);
        buf[i] = {(a + i < x.size() && i < n) ? x[a + i] * w : 0.f, 0.f};
    }
    fft(buf, false);
    double num = 0, den = 0;
    for (size_t k = 1; k < 4096; ++k) { const double f = (double)k * kSampleRate / 8192.0, m = std::abs(buf[k]); num += f * m; den += m; }
    return den > 0 ? num / den : 0;
}
// a real-time renderer driven by live events, with access to the instrument's statistics
struct Rig {
    ParamStore ps; SamplePool pool; Song song; Renderer ren{&ps, &pool, false};
    std::vector<float> L, R;
    explicit Rig(int setId) {
        sampledSetup(ps, 0, setId);
        song = makeSong({});
        ren.ensureTrack(0); ren.setSong(&song); ren.setMasterEnabled(false);
    }
    void live(const LiveEvent& e) { const long a0 = gAllocs.load(); gCount = true; ren.handleLive(e); gCount = false; allocs += gAllocs.load() - a0; }
    void on(int note, float vel) { live({LiveEvent::NoteOn, 0, (uint8_t)note, vel}); }
    void off(int note) { live({LiveEvent::NoteOff, 0, (uint8_t)note, 0.f}); }
    void pedal(bool down) { live({LiveEvent::Sustain, 0, 0, down ? 1.f : 0.f}); }
    long allocs = 0;   // allocations during process() and live events (must stay 0)
    void run(double seconds) {
        const size_t n = (size_t)(seconds * kSampleRate), at = L.size();
        L.resize(at + n); R.resize(at + n);
        const long a0 = gAllocs.load(); gCount = true;
        ren.process(L.data() + at, R.data() + at, (int)n);
        gCount = false; allocs += gAllocs.load() - a0;
    }
    size_t frame(double t) const { return (size_t)(t * kSampleRate); }
    const Instrument::Stats& stats() const { return ren.instrument(0)->stats(); }
};
std::vector<uint8_t> readFile(const std::string& path) {
    std::ifstream f(path, std::ios::binary);
    return std::vector<uint8_t>((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
}
double cents(double hz, double want) { return 1200.0 * std::log2(hz / want); }
// level (dB) and centroid of one note per velocity 1..127
struct Sweep { std::vector<double> lvl, cen; double maxStep = 0, maxCenStep = 0; int stepAt = 0; };
Sweep velocitySweep(int setId, int note, float velSens, float k1 = 0.f) {
    Sweep s;
    for (int v = 1; v <= 127; ++v) {
        ParamStore ps; SamplePool pool;
        sampledSetup(ps, 0, setId);
        ps.track[0][TP_VEL_SENS].store(velSens);
        ps.track[0][TP_K1].store(k1);
        Song song = makeSong({noteTrack(0, KIND_SAMPLED, {{0, 480, note, v / 127.f}})});
        auto r = offline(song, ps, pool, 480, 0.f);
        s.lvl.push_back(db(rms(r.L, 960, 9600)));
        s.cen.push_back(centroid(r.L, 480, 8192));
    }
    for (size_t i = 1; i < s.lvl.size(); ++i) {
        const double st = std::fabs(s.lvl[i] - s.lvl[i - 1]);
        if (st > s.maxStep) { s.maxStep = st; s.stepAt = (int)i + 1; }
        s.maxCenStep = std::max(s.maxCenStep, std::fabs(s.cen[i] - s.cen[i - 1]) / std::max(1.0, s.cen[i - 1]));
    }
    return s;
}
}  // namespace

// ---------------------------------------------------------------- velocity layers
TEST(sampler_velocity_crossfade_is_smooth) {
    // Four synthetic layers, each brighter than the one below (as real velocity layers are), with
    // levels matched at the boundaries by velGainLo (a well-built pack). Without crossfade the timbre
    // jumps at every boundary; with the automatic crossfade it moves gradually.
    std::vector<SampleData> sd;
    std::vector<SampleZone> zs;
    const float amps[4] = {0.18f, 0.27f, 0.4f, 0.6f};
    for (int k = 0; k < 4; ++k) sd.push_back(synth(1.5f, 375.0, {1.f, 0.25f * k, 0.18f * k, 0.12f * k}, amps[k], 0.f, true));
    auto layerRms = [&](int k) { double s2 = 0; for (int16_t x : sd[k].pcm) s2 += (double)x * x; return std::sqrt(s2 / sd[k].pcm.size()); };
    for (int k = 0; k < 4; ++k) {
        // the bottom of each layer continues the top of the one below
        const float lo = k == 0 ? 0.4f : (float)(layerRms(k - 1) / layerRms(k));
        SampleZone z = zone((uint32_t)k, 0, 127, 66, k * 32, k * 32 + 31, lo);
        z.tuneCents = kTune375;
        zs.push_back(z);
    }
    SampleSetBank::instance().install(26, makeSet(sd, zs, 0, true));
    SampleSetBank::instance().install(25, makeSet(sd, zs, 0, false));
    Sweep on = velocitySweep(26, 66, 1.f), off = velocitySweep(25, 66, 1.f);
    std::printf("    synthetic 4 layers: largest level step %.2f dB (v%d) with crossfade, %.2f dB (v%d) without; "
                "largest brightness step %.1f %% with, %.1f %% without\n", on.maxStep, on.stepAt, off.maxStep, off.stepAt,
                on.maxCenStep * 100, off.maxCenStep * 100);
    CHECK(on.maxStep < 0.6, "level moves smoothly across layers (%.2f dB)", on.maxStep);
    CHECK(on.maxCenStep < off.maxCenStep * 0.35, "brightness steps shrink (%.1f %% vs %.1f %%)", on.maxCenStep * 100, off.maxCenStep * 100);
    // the level curve rises monotonically (within 0.1 dB) from velocity 1 to 127
    int dips = 0;
    for (size_t i = 1; i < on.lvl.size(); ++i) dips += on.lvl[i] < on.lvl[i - 1] - 0.1 ? 1 : 0;
    CHECK(dips == 0, "level never falls as velocity rises (%d dips)", dips);

    // The recorded grand piano (Salamander, 4 layers), raw (VEL_SENS 0.8, no velocity filter)
    SampleSetBank& bank = SampleSetBank::instance();
    bank.setDirectory(kAssets);
    if (!bank.loadNow(1)) { CHECK(false, "piano pack"); return; }
    auto bytes = readFile(std::string(kAssets) + "/samples/piano_grand.nsp");
    std::string err;
    SampleSet* raw = decodeSamplePack(bytes.data(), bytes.size(), &err);
    CHECK(raw != nullptr, "%s", err.c_str());
    if (!raw) return;
    for (auto& z : raw->zones) { z.loVel = z.curveLo; z.hiVel = z.curveHi; z.xfInHi = z.loVel; z.xfOutLo = z.hiVel; }
    bank.install(24, raw);
    for (int note : {48, 60, 72}) {
        Sweep a = velocitySweep(1, note, 0.8f), b = velocitySweep(24, note, 0.8f);
        if (std::getenv("NIGUN_SWEEP")) for (int v = 1; v <= 127; ++v) std::printf("      %d v%d %.2f %.2f | %.0f %.0f\n", note, v, a.lvl[v - 1], b.lvl[v - 1], a.cen[v - 1], b.cen[v - 1]);
        std::printf("    piano note %d: level step max %.2f dB (v%d) with crossfade, %.2f dB (v%d) without; brightness step max %.1f %% vs %.1f %%; "
                    "range %.1f dB\n", note, a.maxStep, a.stepAt, b.maxStep, b.stepAt, a.maxCenStep * 100, b.maxCenStep * 100,
                    a.lvl.back() - a.lvl.front());
        CHECK(a.maxStep <= b.maxStep + 0.05, "piano %d: crossfade does not make steps larger (%.2f vs %.2f dB)", note, a.maxStep, b.maxStep);
        CHECK(a.maxStep < 1.5, "piano %d: no level step above 1.5 dB (%.2f)", note, a.maxStep);
        CHECK(a.maxCenStep < b.maxCenStep, "piano %d: brightness steps shrink (%.1f vs %.1f %%)", note, a.maxCenStep * 100, b.maxCenStep * 100);
    }
}

// ---------------------------------------------------------------- round robins and hit variation
TEST(sampler_round_robin_and_hit_variation) {
    // A drum key with 4 round-robin recordings (each a decaying tone at its own pitch, so the test can
    // tell which one played), and a key with a single recording.
    std::vector<SampleData> sd;
    std::vector<SampleZone> zs;
    const double rrHz[4] = {375.0, 375.0 * 1.25, 375.0 * 1.5, 375.0 * 1.75};
    for (int k = 0; k < 4; ++k) {
        sd.push_back(synth(0.4f, rrHz[k], {1.f, 0.3f}, 0.5f, 0.05f, false));
        SampleZone z = zone((uint32_t)k, 38, 38, 38);
        z.rrCount = 4; z.rrIndex = (uint8_t)k; z.flags = ZONE_ONESHOT;
        zs.push_back(z);
    }
    sd.push_back(synth(0.4f, 375.0, {1.f, 0.3f}, 0.5f, 0.05f, false, 0.4f));
    SampleZone z1 = zone(4, 42, 42, 42); z1.flags = ZONE_ONESHOT;
    zs.push_back(z1);
    SampleSetBank::instance().install(23, makeSet(sd, zs));
    for (int key : {38, 42}) {
        ParamStore ps; SamplePool pool;
        setDefaults(ps, 0, KIND_DRUMS);
        ps.track[0][TP_SMP_SET].store(23.f);
        std::vector<std::tuple<int64_t, int64_t, int, float>> hits;
        for (int i = 0; i < 16; ++i) hits.push_back({i * 480, 60, key, 0.8f});   // 16 equal 8th-note hits at 120 bpm
        Song s = makeSong({noteTrack(0, KIND_DRUMS, hits)});
        auto r = offline(s, ps, pool, 16 * 480, 0.3f);
        std::vector<int> which;
        std::vector<double> lv, cn, hz;
        const size_t hop = (size_t)(480 * spt(120));
        for (int i = 0; i < 16; ++i) {
            const size_t a = i * hop;
            const double f = zeroCrossHz(r.L, a + 1200, a + 3600);   // past the noise of the attack
            int best = 0;
            for (int k = 1; k < 4; ++k) if (std::fabs(std::log(f / rrHz[k])) < std::fabs(std::log(f / rrHz[best]))) best = k;
            which.push_back(best);
            hz.push_back(f);
            lv.push_back(db(rms(r.L, a, a + 4800)));
            cn.push_back(centroid(r.L, a, 4096));
        }
        auto spread = [](const std::vector<double>& v) { return *std::max_element(v.begin(), v.end()) - *std::min_element(v.begin(), v.end()); };
        int repeats = 0, distinct = 0;
        bool used[4] = {false};
        for (int i = 0; i < 16; ++i) { if (i && which[i] == which[i - 1]) ++repeats; if (!used[which[i]]) { used[which[i]] = true; ++distinct; } }
        // pitch scatter: relative to the recording each hit came from
        std::vector<double> pc;
        for (int i = 0; i < 16; ++i) pc.push_back(cents(hz[i], key == 38 ? rrHz[which[i]] : 375.0));
        // identical neighbours? correlation of consecutive hits (1 = the same waveform)
        double maxCorr = 0;
        for (int i = 1; i < 16; ++i) {
            double xy = 0, xx = 0, yy = 0;
            for (size_t k = 0; k < 4800; ++k) { double x = r.L[i * hop + k], y = r.L[(i - 1) * hop + k]; xy += x * y; xx += x * x; yy += y * y; }
            maxCorr = std::max(maxCorr, xy / std::sqrt(xx * yy + 1e-30));
        }
        std::printf("    key %d: %s; level spread %.2f dB, pitch spread %.1f cents, brightness spread %.0f Hz, "
                    "max correlation of neighbours %.4f\n", key, key == 38 ? "4 round robins" : "1 recording", spread(lv), spread(pc), spread(cn), maxCorr);
        if (key == 38) {
            std::printf("      order:"); for (int w : which) std::printf(" %d", w); std::printf("\n");
            CHECK(repeats == 0, "consecutive hits never repeat a round robin (%d repeats)", repeats);
            CHECK(distinct == 4, "all 4 round robins used (%d)", distinct);
        }
        CHECK(spread(lv) > 0.3 && spread(lv) < 3.5, "key %d: level varies within limits (%.2f dB)", key, spread(lv));
        CHECK(spread(pc) > 2.0 && spread(pc) < 22.0, "key %d: pitch varies within limits (%.1f cents)", key, spread(pc));
        CHECK(maxCorr < 0.9999, "key %d: no two neighbouring hits identical (%.5f)", key, maxCorr);
    }
    // the bundled percussion pack: darbuka and snare strokes, 16 equal hits
    SampleSetBank& bank = SampleSetBank::instance();
    bank.setDirectory(kAssets);
    if (!bank.loadNow(3)) { CHECK(false, "percussion pack"); return; }
    const SampleSet* perc = bank.get(3);
    int shown = 0;
    for (int key = 35; key <= 113 && shown < 6; ++key) {
        if (!perc->hasKey(key)) continue;
        int rrc = 1;
        for (auto& z : perc->zones) if (key >= z.loKey && key <= z.hiKey && 100 >= z.loVel && 100 <= z.hiVel) rrc = std::max<int>(rrc, z.rrCount);
        if (rrc < 2 && shown >= 3) continue;
        ParamStore ps; SamplePool pool;
        setDefaults(ps, 0, KIND_DRUMS);
        ps.track[0][TP_SMP_SET].store(3.f);
        std::vector<std::tuple<int64_t, int64_t, int, float>> hits;
        for (int i = 0; i < 16; ++i) hits.push_back({i * 240, 60, key, 100.f / 127.f});
        Song s = makeSong({noteTrack(0, KIND_DRUMS, hits)});
        auto r = offline(s, ps, pool, 16 * 240, 0.3f);
        const size_t hop = (size_t)(240 * spt(120));
        std::vector<double> lv; double maxCorr = 0;
        for (int i = 0; i < 16 && (i + 1) * hop <= r.L.size(); ++i) {
            lv.push_back(db(rms(r.L, i * hop, i * hop + 4800)));
            if (i) {
                double xy = 0, xx = 0, yy = 0;
                for (size_t k = 0; k < 4800; ++k) { double x = r.L[i * hop + k], y = r.L[(i - 1) * hop + k]; xy += x * y; xx += x * x; yy += y * y; }
                maxCorr = std::max(maxCorr, xy / std::sqrt(xx * yy + 1e-30));
            }
        }
        const double sp = *std::max_element(lv.begin(), lv.end()) - *std::min_element(lv.begin(), lv.end());
        std::printf("    percussion key %d (%d round robins): level spread %.2f dB, max neighbour correlation %.4f\n", key, rrc, sp, maxCorr);
        CHECK(maxCorr < 0.9999, "percussion key %d: neighbours differ", key);
        ++shown;
    }
}

// ---------------------------------------------------------------- release
TEST(sampler_release_is_natural_and_plays_release_samples) {
    // (1) a held looped note: after note-off the level falls exponentially (a straight line in dB), and
    //     the voice ends below -90 dB, never with a cut
    SampleSetBank& bank = SampleSetBank::instance();
    {
        std::vector<SampleData> sd{synth(2.f, 375.0, {1.f, 0.3f}, 0.5f, 0.f, true)};
        SampleZone z = zone(0, 0, 127, 66); z.tuneCents = kTune375;
        // a one-shot that the pack forgot to fade: it stops at full level
        sd.push_back(synth(0.3f, 375.0, {1.f}, 0.5f, 0.f, false));
        SampleZone z2 = zone(1, 0, 127, 66); z2.tuneCents = kTune375; z2.flags = ZONE_ONESHOT; z2.trigger = TRIG_ATTACK;
        z2.loKey = z2.hiKey = 90;   // its own key
        z.hiKey = 89;
        bank.install(22, makeSet(sd, {z, z2}));
    }
    {
        Rig rig(22);
        rig.ps.track[0][TP_AMP_R].store(0.5f);
        rig.on(60, 0.8f); rig.run(1.0); rig.off(60); rig.run(2.5);
        std::vector<double> d;
        for (double t : {1.05, 1.15, 1.25, 1.35, 1.45}) d.push_back(db(rms(rig.L, rig.frame(t), rig.frame(t + 0.02))));
        double worst = 0;
        const double slope = (d.back() - d.front()) / 0.4;
        for (size_t i = 0; i < d.size(); ++i) worst = std::max(worst, std::fabs(d[i] - (d[0] + slope * 0.1 * i)));
        // where the voice ended: the last sample above -120 dB, and the level just before it
        size_t last = 0;
        for (size_t i = 0; i < rig.L.size(); ++i) if (std::fabs(rig.L[i]) > 1e-6f) last = i;
        const double end5 = db(rms(rig.L, last > 240 ? last - 240 : 0, last + 1));
        const double held = db(rms(rig.L, rig.frame(0.5), rig.frame(0.9)));
        std::printf("    release: %.1f dB/s, deviation from an exponential %.2f dB; voice ends at %.2f s, last 5 ms at %.1f dB (held %.1f dB)\n",
                    slope, worst, last / (double)kSampleRate, end5, held);
        CHECK(worst < 1.0, "release is exponential (%.2f dB off a straight line)", worst);
        CHECK(end5 - held < -80.0, "nothing cut: the last 5 ms are %.1f dB under the held level", end5 - held);
        CHECK(clickiness(rig.L, rig.frame(0.02)) < 0.01, "no click after the attack (%.4f)", clickiness(rig.L, rig.frame(0.02)));
    }
    {
        // the unfaded one-shot: the engine fades its last 4 ms
        Rig rig(22);
        rig.on(90, 0.8f); rig.run(0.5);
        size_t last = 0;
        for (size_t i = 0; i < rig.L.size(); ++i) if (std::fabs(rig.L[i]) > 1e-6f) last = i;
        const double c = clickiness(rig.L, last > 2400 ? last - 2400 : 0, last + 10);
        std::printf("    one-shot recording ending at full level: end clickiness %.4f (a cut would be ~1)\n", c);
        CHECK(c < 0.02, "the end of an unfaded recording does not click (%.4f)", c);
    }
    // (2) release samples (format v2, trigger = release): played at note-off, quieter after a long note
    {
        std::vector<SampleData> sd{synth(2.f, 375.0, {1.f}, 0.5f, 0.f, true), synth(0.25f, 375.0 * 8, {1.f}, 0.3f, 0.05f, false)};
        SampleZone a = zone(0, 0, 127, 66); a.tuneCents = kTune375;
        SampleZone rel = zone(1, 0, 127, 66); rel.trigger = TRIG_RELEASE; rel.flags = ZONE_FIXED_PITCH; rel.rtDecay = 6.f;
        bank.install(21, makeSet(sd, {a, rel}));
        double lvl[2];
        int idx = 0;
        for (double hold : {0.2, 1.7}) {
            Rig rig(21);
            rig.ps.track[0][TP_AMP_R].store(0.05f);
            rig.on(66, 0.8f); rig.run(hold); rig.off(66); rig.run(0.4);
            const size_t a0 = rig.frame(hold + 0.01);
            lvl[idx] = db(goertzel(rig.L, 3000.f, a0, a0 + 2400));
            const double before = db(goertzel(rig.L, 3000.f, rig.frame(hold - 0.06), rig.frame(hold - 0.01)));
            std::printf("    held %.1f s: release sample at 3 kHz %.1f dB after note-off (%.1f dB before); %u release samples\n",
                        hold, lvl[idx], before, rig.stats().releaseSamples);
            CHECK(lvl[idx] > before + 20, "the release sample plays at note-off");
            CHECK(rig.stats().releaseSamples == 1, "one release sample per note-off");
            CHECK(rig.allocs == 0, "release samples allocate nothing (%ld)", rig.allocs);
            ++idx;
        }
        std::printf("    rtDecay 6 dB/s over 1.5 s more: %.1f dB quieter (want 9.0)\n", lvl[0] - lvl[1]);
        CHECK(std::fabs((lvl[0] - lvl[1]) - 9.0) < 1.0, "release sample follows rtDecay (%.1f dB)", lvl[0] - lvl[1]);
    }
}

// ---------------------------------------------------------------- legato and vibrato
TEST(sampler_legato_glide_and_vibrato) {
    // A looped recording with a loud noisy attack (the first 20 ms): a new attack is easy to see.
    SampleSetBank& bank = SampleSetBank::instance();
    {
        std::vector<SampleData> sd{synth(2.f, 375.0, {1.f, 0.3f}, 0.35f, 0.f, true, 3.0f)};
        SampleZone z = zone(0, 0, 127, 66); z.tuneCents = kTune375;
        bank.install(20, makeSet(sd, {z}));
    }
    auto envMax = [](const std::vector<float>& x, size_t a, size_t b) {
        double m = 0; for (size_t i = a; i + 240 <= b; i += 120) m = std::max(m, rms(x, i, i + 240)); return m;
    };
    for (int legato = 1; legato >= 0; --legato) {
        Rig rig(20);
        rig.ps.track[0][TP_MONO].store(1.f);
        rig.ps.track[0][TP_GLIDE].store(0.06f);
        rig.on(60, 0.8f); rig.run(0.8);
        if (!legato) { rig.off(60); rig.run(0.2); }
        const double t1 = rig.L.size() / (double)kSampleRate;
        rig.on(64, 0.8f); rig.run(0.6);
        const double sus = rms(rig.L, rig.frame(0.5), rig.frame(0.75));
        const double peak = envMax(rig.L, rig.frame(t1), rig.frame(t1 + 0.1));
        const double c = clickiness(rig.L, rig.frame(t1 - 0.05), rig.frame(t1 + 0.2));
        std::printf("    %s: 5 ms envelope peak after the second note %.2f x the sustain; clickiness %.4f\n",
                    legato ? "legato (overlapping notes)" : "detached (control)", peak / sus, c);
        if (legato) {
            CHECK(peak / sus < 1.15, "no new attack on a legato note (%.2f x sustain)", peak / sus);
            CHECK(rig.stats().legatoTransitions == 1, "one legato transition (%u)", rig.stats().legatoTransitions);
            CHECK(c < 0.01, "legato hand-over is click free (%.4f)", c);
            CHECK(rig.allocs == 0, "legato allocates nothing on the audio thread (%ld)", rig.allocs);
            // glide: pitch moves from C4 to E4; after 2x GLIDE it is within 3 cents of E4
            const double want = 329.6276;
            const double early = zeroCrossHz(rig.L, rig.frame(t1 + 0.005), rig.frame(t1 + 0.025));
            const double late = zeroCrossHz(rig.L, rig.frame(t1 + 0.15), rig.frame(t1 + 0.45));
            std::printf("    glide (GLIDE 0.06 s): %.1f Hz at +15 ms, %.2f Hz at +0.15..0.45 s (%+.2f cents from E4)\n", early, late, cents(late, want));
            CHECK(early < want * 0.985 && early > 261.6, "the pitch glides (%.1f Hz at +15 ms)", early);
            CHECK(std::fabs(cents(late, want)) < 3.0, "glide arrives (%.2f cents)", cents(late, want));
        } else {
            CHECK(peak / sus > 1.5, "control: a detached note does attack (%.2f)", peak / sus);
        }
    }
    // vibrato: depth grows from zero after half of LFO_DELAY, reaches full depth, and continues through a legato transition
    {
        Rig rig(20);
        rig.ps.track[0][TP_MONO].store(1.f);
        rig.ps.track[0][TP_LFO_PITCH].store(40.f);
        rig.ps.track[0][TP_LFO_RATE].store(5.5f);
        rig.ps.track[0][TP_LFO_DELAY].store(0.5f);
        rig.on(66, 0.8f); rig.run(1.5);
        rig.on(68, 0.8f); rig.run(1.0);
        auto depth = [&](double a, double b, double ref) {
            double lo = 1e9, hi = -1e9;
            for (double t = a; t + 0.02 <= b; t += 0.01) {
                double c = cents(zeroCrossHz(rig.L, rig.frame(t), rig.frame(t + 0.02)), ref);
                lo = std::min(lo, c); hi = std::max(hi, c);
            }
            return (hi - lo) / 2;
        };
        const double d0 = depth(0.05, 0.22, 369.994), d1 = depth(0.4, 0.6, 369.994), d2 = depth(1.0, 1.5, 369.994), d3 = depth(1.65, 2.4, 415.305);
        std::printf("    vibrato 40 cents, delay 0.5 s: depth %.1f c (0.05-0.22 s), %.1f c (0.4-0.6 s), %.1f c (1.0-1.5 s), "
                    "%.1f c after a legato note (1.65-2.4 s)\n", d0, d1, d2, d3);
        CHECK(d0 < 3.0, "no vibrato at the start of the note (%.1f c)", d0);
        CHECK(d1 > d0 + 3 && d1 < d2, "vibrato grows in (%.1f c)", d1);
        CHECK(d2 > 30.0 && d2 < 46.0, "full vibrato depth (%.1f c)", d2);
        CHECK(d3 > 0.75 * d2, "a legato note keeps the vibrato going (%.1f c)", d3);
    }
    // physical models (violin, oriental violin, ney): a legato note in mono mode does not re-attack
    for (int kind : {KIND_BOWED, KIND_FLUTE}) {
        double ratio[2];
        for (int legato = 1; legato >= 0; --legato) {
            ParamStore ps; SamplePool pool;
            modelSetup(ps, 0, kind);
            ps.track[0][TP_MONO].store(1.f);
            ps.track[0][TP_GLIDE].store(0.05f);
            Song song = makeSong({});
            Renderer ren(&ps, &pool, false);
            ren.ensureTrack(0); ren.setSong(&song); ren.setMasterEnabled(false);
            std::vector<float> L((size_t)(2.0 * kSampleRate)), R(L.size());
            const int t1 = (int)(1.0 * kSampleRate);
            ren.handleLive({LiveEvent::NoteOn, 0, 62, 0.8f});
            ren.process(L.data(), R.data(), legato ? t1 : t1 - 9600);
            if (!legato) { ren.handleLive({LiveEvent::NoteOff, 0, 62, 0.f}); ren.process(L.data() + t1 - 9600, R.data() + t1 - 9600, 9600); }
            ren.handleLive({LiveEvent::NoteOn, 0, 65, 0.8f});
            ren.process(L.data() + t1, R.data() + t1, (int)L.size() - t1);
            const double sus = rms(L, (size_t)(0.6 * kSampleRate), (size_t)(0.75 * kSampleRate));
            const double after = rms(L, (size_t)t1, (size_t)t1 + 2400);   // first 50 ms of the new note
            ratio[legato] = after / sus;
        }
        std::printf("    %s: level in the first 50 ms of the second note / sustain: legato %.2f, detached %.2f\n",
                    kind == KIND_BOWED ? "bowed model (violin, kamancheh)" : "flute model (ney)", ratio[1], ratio[0]);
        CHECK(ratio[1] > 0.6, "%s legato keeps sounding through the note change (%.2f)", kind == KIND_BOWED ? "bowed" : "flute", ratio[1]);
    }
}

// ---------------------------------------------------------------- sustain pedal and sympathetic resonance
TEST(sampler_sustain_pedal_and_sympathetic_strings) {
    SampleSetBank& bank = SampleSetBank::instance();
    // a piano-like pack (PACK_DAMPERS): a long decaying note on every key, and on key 70 a short one
    // (0.3 s) so that what rings after it is the strings alone
    {
        std::vector<SampleData> sd{synth(3.f, 375.0, {1.f, 0.5f, 0.3f, 0.2f}, 0.4f, 1.2f, false),
                                   synth(0.3f, 375.0, {1.f, 0.5f, 0.3f, 0.2f}, 0.4f, 0.08f, false)};
        SampleZone z = zone(0, 0, 69, 66); z.tuneCents = kTune375;
        SampleZone zs = zone(1, 70, 70, 66); zs.tuneCents = kTune375;
        bank.install(19, makeSet(sd, {z, zs}, PACK_DAMPERS));
    }
    struct Out { std::vector<float> L; double cpuMs = 0; size_t frame(double t) const { return (size_t)(t * kSampleRate); } };
    auto play = [&](int note, bool pedal, float sympathy) {
        Rig rig(19);
        rig.ps.track[0][TP_AMP_R].store(0.12f);
        rig.ps.track[0][TP_SYMPATHY].store(sympathy);
        if (pedal) rig.pedal(true);
        rig.on(note, 0.9f); rig.run(0.2); rig.off(note);
        Out o;
        auto t0 = std::chrono::steady_clock::now();
        rig.run(1.8);
        o.cpuMs = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
        if (pedal) rig.pedal(false);
        rig.run(0.6);
        CHECK(rig.allocs == 0, "pedal and sympathetic strings allocate nothing (%ld)", rig.allocs);
        o.L = rig.L;
        return o;
    };
    Out dry = play(66, false, 0.f), held = play(66, true, 0.f), reso = play(66, true, 0.5f);
    const double rDry = rms(dry.L, dry.frame(0.6), dry.frame(1.0)), rHeld = rms(held.L, held.frame(0.6), held.frame(1.0));
    std::printf("    pedal: 0.4-0.8 s after note-off %.1f dB with the pedal, %.1f dB without\n", db(rHeld), db(rDry));
    CHECK(db(rHeld) - db(rDry) > 30, "the pedal keeps the note ringing");
    CHECK(rms(held.L, held.frame(2.3), held.frame(2.5)) < rHeld * 0.01, "pedal up releases the notes");
    const double tailRatio = db(rms(reso.L, reso.frame(0.4), reso.frame(1.4))) - db(rms(held.L, held.frame(0.4), held.frame(1.4)));
    std::printf("    long note, pedal down: the strings add %+.2f dB to its tail (a halo, not a second instrument)\n", tailRatio);
    CHECK(tailRatio > 0.05 && tailRatio < 3.0, "resonance is subtle (%.2f dB)", tailRatio);
    std::printf("    CPU of a 1.8 s pedalled tail: %.1f ms with the 48 strings, %.1f ms without (host)\n", reso.cpuMs, held.cpuMs);
    // a short note under the pedal: after it has ended (0.3 s), only the strings sound. They ring at the
    // note's partials (strings F#3 and F#2 share 370 Hz; the F#4 string itself takes no input while its
    // note sounds, then rings on too) and die away when the pedal is released.
    Out s0 = play(70, true, 0.f), s1 = play(70, true, 0.5f);
    const double note = rms(s1.L, s1.frame(0.02), s1.frame(0.1));
    const double tail0 = rms(s0.L, s0.frame(0.5), s0.frame(1.5)), tail1 = rms(s1.L, s1.frame(0.5), s1.frame(1.5));
    const double at370 = goertzel(s1.L, 466.16f, s1.frame(0.5), s1.frame(1.5)), at740 = goertzel(s1.L, 932.33f, s1.frame(0.5), s1.frame(1.5));
    std::printf("    short note (A#4) under the pedal, 0.2-1.2 s after it ended: strings %.1f dB under the note (silent without them: %.1f dB); "
                "466 Hz %.1f dB, 932 Hz %.1f dB\n", db(tail1) - db(note), db(tail0) - db(note), db(at370) - db(note), db(at740) - db(note));
    CHECK(db(tail1) - db(note) > -45 && db(tail1) - db(note) < -15, "the open strings ring on audibly but quietly (%.1f dB)", db(tail1) - db(note));
    CHECK(tail0 < 1e-5, "without resonance nothing rings after a finished note");
    const double afterUp = rms(s1.L, s1.frame(2.3), s1.frame(2.6));
    CHECK(afterUp < tail1 * 0.01, "pedal up damps the strings (%.1f dB)", db(afterUp) - db(tail1));
    CHECK(clickiness(s1.L, s1.frame(0.01)) < 0.02, "no clicks (%.4f)", clickiness(s1.L, s1.frame(0.01)));
}

// ---------------------------------------------------------------- quarter tones on recordings
TEST(sampler_quarter_tones_on_recordings) {
    SampleSetBank& bank = SampleSetBank::instance();
    bank.setDirectory(kAssets);
    // Rast's E half-flat on the recorded piano, strings and clarinet: the interval E -> E half-flat is
    // exactly 50 cents (measured on the rendered audio; the recording's own tuning cancels out)
    for (int id : {1, 2, 5}) {
        if (!bank.loadNow(id)) { CHECK(false, "pack %d", id); continue; }
        std::vector<float> out[2];
        for (int q = 0; q < 2; ++q) {
            ParamStore ps; SamplePool pool;
            sampledSetup(ps, 0, id);
            Song s = makeSong({noteTrack(0, KIND_SAMPLED, {{0, 1920, 64, 0.7f}})});
            s.tuningCents[4] = q ? -50.f : 0.f;
            out[q] = offline(s, ps, pool, 1920, 0.f).L;
        }
        // the E half-flat plays the same recording 2^(50/1200) slower: compare the same moments of the
        // recording (frame f of E with frame f * 2^(50/1200) of E half-flat), so the recording's own
        // vibrato and attack cancel out
        const double stretch = std::pow(2.0, 50.0 / 1200.0);
        std::vector<double> ivs;
        double hz[2] = {0, 0};
        for (size_t f = (size_t)(0.2 * kSampleRate); f + 4096 < (size_t)(0.85 * kSampleRate); f += 1024) {
            const size_t f2 = (size_t)std::llround((double)f * stretch);
            const float a = detectPitchYin(&out[0][f], 4096, 0.25f), b = detectPitchYin(&out[1][f2], 4096, 0.25f);
            if (a > 0 && b > 0) { ivs.push_back(1200.0 * std::log2(a / b)); hz[0] = a; hz[1] = b; }
        }
        std::sort(ivs.begin(), ivs.end());
        const double ivMed = ivs.empty() ? 0 : ivs[ivs.size() / 2];
        std::printf("    pack %d: E4 %.2f Hz, E half-flat %.2f Hz: %.2f cents apart (median of %zu frames; want 50)\n", id, hz[0], hz[1], ivMed, ivs.size());
        CHECK(std::fabs(ivMed - 50.0) < 1.0, "pack %d: E half-flat is 50 cents below E (%.2f)", id, ivMed);
    }
    // how far each pack's recordings are shifted to reach every key and every quarter tone between keys
    // (the zone nearest the tuned pitch is used)
    for (int id : {1, 2, 4, 5}) {
        if (!bank.loadNow(id)) continue;
        const SampleSet* set = bank.get(id);
        int hist[9] = {0};   // |shift| in half-semitone bins: 0-0.5, 0.5-1, ... >= 4
        double worst = 0, worstQ = 0;
        int lo = 127, hi = 0;
        for (auto& z : set->zones) if (z.trigger == TRIG_ATTACK) { lo = std::min<int>(lo, z.root); hi = std::max<int>(hi, z.root); }
        for (int key = lo - 2; key <= hi + 2; ++key) {
            for (int q = 0; q < 2; ++q) {
                const float pitch = key - 0.5f * q;
                const int look = std::max(0, std::min(127, (int)std::lround(pitch)));
                ZonePick pk[2];
                const int n = set->select(look, 80, TRIG_ATTACK, 0, nullptr, pk);
                if (!n) continue;
                const double sh = std::fabs(pitch - (pk[0].z->root + pk[0].z->tuneCents * 0.01));
                hist[std::min(8, (int)(sh * 2))]++;
                worst = std::max(worst, sh);
                if (q) worstQ = std::max(worstQ, sh);
            }
        }
        std::printf("    pack %d %s: shift |semitones| 0-.5:%d .5-1:%d 1-1.5:%d 1.5-2:%d 2-2.5:%d 2.5-3:%d 3-3.5:%d 3.5-4:%d >4:%d; "
                    "max %.2f (quarter tones %.2f)\n", id, samplePackAsset(id), hist[0], hist[1], hist[2], hist[3], hist[4], hist[5],
                    hist[6], hist[7], hist[8], worst, worstQ);
        CHECK(worst <= 3.0, "pack %d: no recording shifted more than 3 semitones inside its range (%.2f)", id, worst);
    }
}

// ---------------------------------------------------------------- voice stealing
TEST(sampler_voice_stealing_is_click_free) {
    // A sustained pure tone (a click is then the only source of a large 4th difference; keys stay
    // under 1.5 kHz so the tones themselves keep it below 2e-3 of the peak).
    SampleSetBank& bank = SampleSetBank::instance();
    {
        std::vector<SampleData> sd{synth(3.f, 375.0, {1.f}, 0.4f, 0.f, true)};
        SampleZone z = zone(0, 0, 127, 66); z.tuneCents = kTune375;
        bank.install(18, makeSet(sd, {z}));
    }
    // (1) 200 notes, one every 10 ms, each held 1 s, on 71 keys: up to 71 voices wanted, 64 sound at once
    {
        Rig rig(18);
        rig.ps.track[0][TP_AMP_A].store(0.004f);
        rig.ps.track[0][TP_AMP_R].store(0.3f);
        for (int i = 0; i < 200; ++i) {
            rig.on(20 + (i * 37) % 71, 0.3f);
            rig.run(0.01);
            if (i >= 100) rig.off(20 + ((i - 100) * 37) % 71);
        }
        rig.run(1.0);
        const auto& st = rig.stats();
        const double c = clickiness(rig.L);
        std::printf("    200 overlapping notes: %u voices stolen (%u during an attack, %u cut short); clickiness %.4f\n",
                    st.steals, st.attackSteals, st.hardSteals, c);
        CHECK(st.steals > 5, "the stress pattern exceeds the polyphony (%u steals)", st.steals);
        CHECK(st.hardSteals == 0, "every stolen voice fades out (%u cut)", st.hardSteals);
        CHECK(st.attackSteals == 0, "no voice is taken during its attack while others could go (%u)", st.attackSteals);
        CHECK(c < 0.005, "no click (%.4f)", c);
        CHECK(rig.allocs == 0, "stealing allocates nothing (%ld)", rig.allocs);
    }
    // (2) 40 notes struck at once on top of 50 sounding ones: 26 voices must go in the same instant
    //     (the song holds 50 notes, the 40 live notes do not restrike them)
    {
        Rig rig(18);
        rig.ps.track[0][TP_AMP_A].store(0.004f);
        std::vector<std::tuple<int64_t, int64_t, int, float>> held;
        for (int i = 0; i < 50; ++i) held.push_back({i * 10, 7680, 20 + i, 0.3f});
        rig.song = makeSong({noteTrack(0, KIND_SAMPLED, held)});
        rig.ren.setSong(&rig.song);
        rig.ren.play(0, 0);
        rig.run(0.6);
        for (int i = 0; i < 40; ++i) rig.on(40 + i, 0.3f);
        rig.run(0.5);
        const auto& st = rig.stats();
        const double c = clickiness(rig.L);
        std::printf("    40 notes at once over 50 sounding: %u stolen, %u cut short; clickiness %.4f\n", st.steals, st.hardSteals, c);
        CHECK(st.steals >= 26, "the burst steals (%u)", st.steals);
        CHECK(st.hardSteals == 0, "40 steals at once all fade (%u cut)", st.hardSteals);
        CHECK(c < 0.005, "a burst beyond the polyphony stays click free (%.4f)", c);
    }
}

// ---------------------------------------------------------------- the first note
TEST(sampler_first_note_is_never_silent) {
    SampleSetBank& bank = SampleSetBank::instance();
    // (1) a pack that is not there yet: the first callback already sounds (stand-in), the held note
    //     hands over to the recording when it arrives, without a click; new notes play the recording
    {
        bank.unload(17);
        Rig rig(17);
        rig.on(66, 0.8f);
        rig.run(192.0 / kSampleRate);
        const float first = peak(rig.L);
        rig.run(0.3);
        std::vector<SampleData> sd{synth(3.f, 375.0, {1.f, 0.2f}, 0.4f, 0.f, true)};
        SampleZone z = zone(0, 0, 127, 66); z.tuneCents = kTune375;
        const double tLoad = rig.L.size() / (double)kSampleRate;
        bank.install(17, makeSet(sd, {z}));
        rig.run(0.5);
        rig.on(70, 0.8f); rig.run(0.3);
        const auto& st = rig.stats();
        const double c = clickiness(rig.L, rig.frame(tLoad - 0.01), rig.frame(tLoad + 0.2));
        // after the hand-over the note is the recording: its 2nd harmonic (740 Hz) at 0.2 of the fundamental
        const double h2 = goertzel(rig.L, 739.99f, rig.frame(tLoad + 0.2), rig.frame(tLoad + 0.45)) /
                          goertzel(rig.L, 369.99f, rig.frame(tLoad + 0.2), rig.frame(tLoad + 0.45));
        std::printf("    pack loading: first 4 ms callback peak %.3f (stand-in); hand-over clickiness %.4f; 2nd harmonic after %.2f "
                    "(recording 0.20); stand-in notes %u, upgrades %u\n", first, c, h2, st.fallbackNotes, st.upgrades);
        CHECK(first > 0.01f, "the first callback is not silent (%.4f)", first);
        CHECK(st.upgrades == 1, "the held note hands over to the recording (%u)", st.upgrades);
        CHECK(std::fabs(h2 - 0.2) < 0.05, "the recording plays after the hand-over (%.2f)", h2);
        CHECK(st.fallbackNotes == 1, "notes after the load play the recording (%u stand-ins)", st.fallbackNotes);
        CHECK(c < 0.01, "the hand-over is click free (%.4f)", c);
        CHECK(rig.allocs == 0, "stand-in and hand-over allocate nothing on the audio thread (%ld)", rig.allocs);
    }
    // (2) through the engine and the real background loader: a bundled pack requested and played at once
    {
        bank.setDirectory(kAssets);
        bank.unload(5);
        bank.collect(true);
        auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
        eng.ensureSlot(0);
        for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(0, i, trackParamInfo(i).def);
        eng.setTrackParam(0, TP_KIND, (float)KIND_SAMPLED);
        eng.setTrackParam(0, TP_AMP_A, 0.001f); eng.setTrackParam(0, TP_AMP_S, 1.f);
        eng.setTrackParam(0, TP_SMP_SET, 5.f);   // requests the load in the background
        eng.setStreamRunning(true);
        eng.live({LiveEvent::NoteOn, 0, 67, 0.8f});
        std::vector<float> L(192), R(192), all;
        const int stateAtFirst = bank.state(5);
        eng.audioCallback(L.data(), R.data(), 192, nullptr);
        const float first = peak(L);
        auto t0 = std::chrono::steady_clock::now();
        int cb = 0;
        while (bank.state(5) != 2 && cb < 5000) { eng.audioCallback(L.data(), R.data(), 192, nullptr); all.insert(all.end(), L.begin(), L.end()); ++cb;
            std::this_thread::sleep_for(std::chrono::microseconds(500)); }
        const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
        for (int i = 0; i < 100; ++i) { eng.audioCallback(L.data(), R.data(), 192, nullptr); all.insert(all.end(), L.begin(), L.end()); }
        const Instrument* inst = eng.renderer().instrument(0);
        std::printf("    clarinet requested and played at once: state %d at the first callback, first callback peak %.3f, "
                    "loaded after %.0f ms (%d callbacks), stand-in %u, upgrades %u, silent callbacks %d\n", stateAtFirst, first, ms, cb,
                    inst->stats().fallbackNotes, inst->stats().upgrades, [&] { int s = 0; for (size_t i = 0; i + 192 <= all.size(); i += 192) { float p = 0; for (size_t k = 0; k < 192; ++k) p = std::max(p, std::fabs(all[i + k])); s += p < 1e-4f; } return s; }());
        // (0.0035: round 5's velocity law plays velocity 0.8 at VEL_SENS 0.7 4.5 dB under full level, was 1.8 dB)
        CHECK(first > 0.0035f, "first callback sounds (%.4f)", first);
        CHECK(bank.state(5) == 2, "the pack loaded");
        CHECK(inst->stats().fallbackNotes == 0 || inst->stats().upgrades == 1, "a stand-in note hands over");
    }
}

// ---------------------------------------------------------------- memory: mmap'ed PCM cache
TEST(sample_cache_maps_matches_and_trims) {
    SampleSetBank& bank = SampleSetBank::instance();
    bank.setDirectory(kAssets);
    char tmpl[] = "/tmp/nigun-cache-XXXXXX";
    const char* dir = mkdtemp(tmpl);
    CHECK(dir != nullptr, "temp dir");
    if (!dir) return;
    bank.setCacheDirectory(dir, "test-build-1");
    bank.start();
    const int id = 4;   // nylon guitar
    bank.unload(id); bank.collect(true);
    auto t0 = std::chrono::steady_clock::now();
    bool ok = bank.loadNow(id);
    const double cold = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
    CHECK(ok && bank.get(id) && bank.get(id)->mappedFile, "decoded into the cache and mapped");
    if (!ok) { bank.setCacheDirectory("", ""); return; }
    bank.unload(id); bank.collect(true);
    t0 = std::chrono::steady_clock::now();
    ok = bank.loadNow(id);
    const double warm = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
    const SampleSet* mapped = bank.get(id);
    std::printf("    guitar pack: first load (decode + write cache) %.0f ms, next load (map) %.1f ms; %.1f MB of PCM, %.2f MB in RAM after the map (heads)\n",
                cold, warm, mapped->bytes / 1e6, bank.residentBytes() / 1e6);
    CHECK(warm < cold / 5 && warm < 50, "a cached pack loads by mapping (%.1f ms)", warm);
    // identical to the heap decode, sample for sample
    auto bytes = readFile(std::string(kAssets) + "/" + samplePackAsset(id));
    std::string err;
    std::unique_ptr<SampleSet> heap(decodeSamplePack(bytes.data(), bytes.size(), &err));
    bool same = heap && heap->samples.size() == mapped->samples.size();
    for (size_t i = 0; same && i < heap->samples.size(); ++i) {
        const SampleData &a = heap->samples[i], &b = mapped->samples[i];
        same = a.frames == b.frames && a.channels == b.channels && std::memcmp(a.data(), b.data(), (size_t)a.frames * a.channels * 2) == 0;
    }
    CHECK(same, "mapped PCM equals the heap decode");
    // a cache of another build is not used (decoded again)
    bank.setCacheDirectory(dir, "test-build-2");
    bank.unload(id); bank.collect(true);
    t0 = std::chrono::steady_clock::now();
    bank.loadNow(id);
    const double rebuild = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
    int files = 0;
    if (DIR* d = opendir(dir)) { while (dirent* e = readdir(d)) files += std::string(e->d_name).find(".pcm") != std::string::npos && std::string(e->d_name).find(".zones") == std::string::npos; closedir(d); }
    std::printf("    new build tag: decoded again in %.0f ms; %d cache file(s) left (the stale one is removed)\n", rebuild, files);
    CHECK(files == 1, "one cache file per pack (%d)", files);
    // playing: the prefetch thread reads ahead of the voices; trim drops the cold parts
    {
        ParamStore ps; SamplePool pool;
        sampledSetup(ps, 0, id);
        std::vector<std::tuple<int64_t, int64_t, int, float>> notes;
        for (int k = 0; k < 24; ++k) notes.push_back({k * 240, 960, 40 + (k * 5) % 36, 0.7f});
        Song s = makeSong({noteTrack(0, KIND_SAMPLED, notes)});
        auto before = bank.stats();
        Renderer ren(&ps, &pool, false);
        ren.ensureTrack(0); ren.setSong(&s); ren.play(0, 0);
        std::vector<float> L(192), R(192);
        for (int i = 0; i < 1500; ++i) { ren.process(L.data(), R.data(), 192); if (i % 8 == 0) std::this_thread::sleep_for(std::chrono::milliseconds(1)); }
        auto after = bank.stats();
        const size_t res = bank.residentBytes();
        const size_t freed = bank.trim(10, 1u << id);   // running low: the pack is in use, drop its cold parts
        const size_t res2 = bank.residentBytes();
        std::printf("    prefetch: %llu pages read ahead while playing; in RAM for the app %.1f MB of %.1f MB mapped; trim(RUNNING_LOW) dropped %.1f MB -> %.1f MB\n",
                    (unsigned long long)(after.pagesPrefetched - before.pagesPrefetched), res / 1e6, bank.get(id)->bytes / 1e6, freed / 1e6, res2 / 1e6);
        CHECK(after.pagesPrefetched > before.pagesPrefetched, "the prefetch thread follows the voices");
        CHECK(res2 < res, "trim releases memory (%.1f -> %.1f MB)", res / 1e6, res2 / 1e6);
        // the pack still plays after the trim
        ren.stop(); ren.play(0, 0);
        std::vector<float> L2((size_t)kSampleRate), R2(L2.size());
        ren.process(L2.data(), R2.data(), (int)L2.size());
        CHECK(peak(L2) > 0.01f, "plays after trim");
    }
    // unloading while a voice plays: the voice keeps its recording until it ends, then the pack is freed
    {
        Rig rig(id);
        rig.on(52, 0.8f); rig.run(0.1);
        bank.unload(id);
        bank.collect(true);
        const int pending = bank.stats().retiredPending;
        rig.run(0.2);
        const double lv = rms(rig.L, rig.frame(0.1), rig.frame(0.3));
        rig.off(52); rig.run(3.0);
        bank.collect(true);
        std::printf("    unload during a note: still playing (%.1f dB), %d set waiting for its voice, %d after the note ended\n",
                    db(lv), pending, bank.stats().retiredPending);
        CHECK(pending >= 1 && lv > 1e-3, "a playing voice keeps its pack alive");
        CHECK(bank.stats().retiredPending == 0, "freed once the voice ended");
    }
    // background trim: packs nobody uses are unloaded
    bank.loadNow(id);
    const size_t freed = bank.trim(80, 0);
    CHECK(bank.get(id) == nullptr && freed > 0, "TRIM_MEMORY_COMPLETE unloads unused packs");
    bank.collect(true);
    bank.setCacheDirectory("", "");
    // clean up the temp dir
    if (DIR* d = opendir(dir)) { while (dirent* e = readdir(d)) if (e->d_name[0] != '.') ::unlink((std::string(dir) + "/" + e->d_name).c_str()); closedir(d); }
    ::rmdir(dir);
}

// ---------------------------------------------------------------- pack format v2 (written by scripts/samples/nsp.py)
TEST(sample_pack_v2_format) {
    // fixture written by nsp.py write_pack(): raw NPCM streams, a release zone, explicit velocity
    // crossfade, offsets, a legato zone
    auto bytes = readFile(FIXTURE_DIR "/v2_pack.nsp");
    CHECK(!bytes.empty(), "fixture present");
    if (bytes.empty()) return;
    std::string err;
    std::unique_ptr<SampleSet> set(decodeSamplePack(bytes.data(), bytes.size(), &err));
    CHECK(set != nullptr, "v2 pack parses: %s", err.c_str());
    if (!set) return;
    std::printf("    v2 fixture: %zu samples, %zu zones, release %d, legato %d, flags %u\n", set->samples.size(), set->zones.size(),
                set->hasRelease, set->hasLegato, set->flags);
    CHECK(set->hasRelease && set->hasLegato && (set->flags & PACK_DAMPERS), "v2 triggers and flags");
    ZonePick pk[2];
    int n = set->select(60, 64, TRIG_ATTACK, 0, nullptr, pk);
    CHECK(n == 2 && std::fabs(pk[0].w - pk[1].w) < 0.2f, "explicit crossfade: two layers mid-way (%d, %.2f/%.2f)", n, n ? pk[0].w : 0, n > 1 ? pk[1].w : 0);
    n = set->select(60, 20, TRIG_ATTACK, 0, nullptr, pk);
    CHECK(n == 1, "one layer below the crossfade");
    if (n) CHECK(pk[0].z->offset == 48 && pk[0].z->offsetRand == 24, "offsets parsed (%u, %u)", pk[0].z->offset, pk[0].z->offsetRand);
    n = set->select(60, 64, TRIG_RELEASE, 0, nullptr, pk);
    CHECK(n == 1 && std::fabs(pk[0].z->rtDecay - 3.f) < 1e-6f, "release zone with rtDecay");
    CHECK(set->samples[0].frames == 4800 && set->samples[0].data()[100] != 0, "raw PCM stream decoded");
}

// ---------------------------------------------------------------- CPU and memory of a full band
static long rssKb() {
    std::ifstream f("/proc/self/statm");
    long pages = 0, res = 0;
    f >> pages >> res;
    return res * (sysconf(_SC_PAGESIZE) / 1024);
}
TEST(sampler_full_band_cpu_and_memory) {
    SampleSetBank& bank = SampleSetBank::instance();
    bank.setDirectory(kAssets);
    // as on the phone: packs decoded once into the PCM cache and mapped
    char tmpl[] = "/tmp/nigun-band-cache-XXXXXX";
    const char* cdir = mkdtemp(tmpl);
    const long rss0 = rssKb();
    if (cdir) bank.setCacheDirectory(cdir, "band");
    for (int id = 1; id <= 5; ++id) { bank.unload(id); }
    bank.collect(true);
    auto tl = std::chrono::steady_clock::now();
    for (int id = 1; id <= 5; ++id) bank.loadNow(id);
    const double firstMs = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - tl).count();
    for (int id = 1; id <= 5; ++id) bank.unload(id);
    bank.collect(true);
    tl = std::chrono::steady_clock::now();
    for (int id = 1; id <= 5; ++id) bank.loadNow(id);
    const double againMs = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - tl).count();
    std::printf("    all 5 bundled packs: first start (decode into the cache) %.0f ms, every later start (map) %.1f ms\n", firstMs, againMs);
    // per voice: one layer vs a velocity crossfade (two layers), piano
    for (int vel : {60, 104}) {
        double best = 1e9;
        for (int rep = 0; rep < 2; ++rep) {
        ParamStore ps; SamplePool pool;
        sampledSetup(ps, 0, 1);
        ps.track[0][TP_K3].store(0.3f);
        std::vector<std::tuple<int64_t, int64_t, int, float>> chord;
        for (int k = 0; k < 24; ++k) chord.push_back({0, 3840, 36 + k * 2, vel / 127.f});
        Song cs = makeSong({noteTrack(0, KIND_SAMPLED, chord)});
        auto t0 = std::chrono::steady_clock::now();
        auto r = offline(cs, ps, pool, 3840, 0.f);
        double secs = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
        best = std::min(best, secs * 1e6 / (r.L.size() / (double)kSampleRate * 24));
        }
        const SampleSet* set = bank.get(1);
        ZonePick pk[2];
        const int layers = set->select(60, vel, TRIG_ATTACK, 0, nullptr, pk);
        std::printf("    piano, 24 voices at velocity %d (%d layer%s): %.0f us per voice-second (host)\n", vel, layers, layers > 1 ? "s" : "", best);
    }
    // a band of 8 parts with insert effects, in 192-frame callbacks as on the phone, while recording
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    struct Part { int kind, set; std::vector<std::tuple<int64_t, int64_t, int, float>> notes; };
    std::vector<Part> parts(8);
    const int64_t bar = 3840;
    for (int b = 0; b < 8; ++b) {
        const int root = 48 + (b % 4 == 1 ? 5 : b % 4 == 2 ? 7 : b % 4 == 3 ? 3 : 0);
        for (int k = 0; k < 4; ++k) parts[0].notes.push_back({b * bar + k * 960, 900, root + 12 + (k * 4) % 12, 0.6f + 0.05f * k});   // piano
        for (int n : {0, 4, 7}) parts[0].notes.push_back({b * bar, 1900, root + n, 0.55f});
        for (int n : {0, 7, 12, 16}) parts[1].notes.push_back({b * bar, bar - 30, root + n - 12, 0.5f});   // strings pad
        for (int k = 0; k < 8; ++k) parts[2].notes.push_back({b * bar + k * 480, 470, root + (k % 3) * 4, 0.6f});   // guitar arpeggio
        for (int k = 0; k < 16; ++k) parts[3].notes.push_back({b * bar + k * 240, 60, 42, 0.5f + 0.2f * (k % 4 == 0)});   // hi-hat 16ths
        for (int k = 0; k < 4; ++k) parts[3].notes.push_back({b * bar + k * 960, 60, k % 2 ? 38 : 36, 0.9f});   // kick, snare
        for (int k = 0; k < 8; ++k) parts[4].notes.push_back({b * bar + k * 480, 60, k % 4 == 0 ? 60 : 61, 0.8f});   // darbuka (doum, tek)
        for (int k = 0; k < 4; ++k) parts[5].notes.push_back({b * bar + k * 960, 900, root - 24 + (k == 2 ? 7 : 0), 0.8f});   // bass
        for (int k = 0; k < 8; ++k) parts[6].notes.push_back({b * bar + k * 480, 450, root + 12 + (k * 2) % 7, 0.7f});   // oud
        for (int k = 0; k < 4; ++k) parts[7].notes.push_back({b * bar + k * 960, 950, root + 19 + (k % 3), 0.7f});   // clarinet melody
    }
    parts[0].kind = KIND_SAMPLED; parts[0].set = 1;
    parts[1].kind = KIND_SAMPLED; parts[1].set = 2;
    parts[2].kind = KIND_SAMPLED; parts[2].set = 4;
    parts[3].kind = KIND_DRUMS; parts[3].set = 3;
    parts[4].kind = KIND_DRUMS; parts[4].set = 3;
    parts[5].kind = KIND_ANALOG; parts[5].set = 0;
    parts[6].kind = KIND_LUTE; parts[6].set = 0;
    parts[7].kind = KIND_SAMPLED; parts[7].set = 5;
    std::vector<TrackData> tracks;
    for (int s = 0; s < 8; ++s) {
        for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(s, i, trackParamInfo(i).def);
        eng.setTrackParam(s, TP_KIND, (float)parts[s].kind);
        if (parts[s].kind == KIND_LUTE) eng.setTrackParam(s, TP_K1, 0.f);
        if (parts[s].set) eng.setTrackParam(s, TP_SMP_SET, (float)parts[s].set);
        if (parts[s].kind == KIND_SAMPLED) { eng.setTrackParam(s, TP_AMP_S, 1.f); eng.setTrackParam(s, TP_K3, 0.3f); eng.setTrackParam(s, TP_K4, 0.25f); eng.setTrackParam(s, TP_CUTOFF, 18000.f); }
        if (s == 7) { eng.setTrackParam(s, TP_MONO, 1.f); eng.setTrackParam(s, TP_LFO_PITCH, 14.f); eng.setTrackParam(s, TP_LFO_DELAY, 0.35f); }
        for (int fx : {TP_EQ_ON, TP_REV_ON}) eng.setTrackParam(s, fx, 1.f);
        if (s == 3) eng.setTrackParam(s, TP_COMP_ON, 1.f);
        eng.setTrackParam(s, TP_SEND_A, 0.2f);
        tracks.push_back(noteTrack(s, parts[s].kind, parts[s].notes));
    }
    Song song = makeSong(tracks);
    auto sbytes = song.serialize();
    std::string err;
    CHECK(eng.commitSong(sbytes.data(), sbytes.size(), &err), "%s", err.c_str());
    eng.setStreamRunning(true);
    char wav[] = "/tmp/nigun-band-XXXXXX";
    int fd = mkstemp(wav); if (fd >= 0) ::close(fd);
    eng.startRecording(wav, 0);
    std::vector<float> L(192), R(192), in(192, 0.01f);
    eng.play(0, 0);
    const int callbacks = (int)(8 * 2.0 * kSampleRate / 192);   // 8 bars at 120 bpm = 16 s
    std::vector<double> us;
    us.reserve(callbacks);
    int maxVoices = 0;
    for (int i = 0; i < callbacks; ++i) {
        auto t0 = std::chrono::steady_clock::now();
        eng.audioCallback(L.data(), R.data(), 192, in.data());
        us.push_back(std::chrono::duration<double, std::micro>(std::chrono::steady_clock::now() - t0).count());
        maxVoices = std::max(maxVoices, eng.renderer().activeVoiceCount());
    }
    auto rec = eng.stopRecording();
    ::unlink(wav);
    std::vector<double> sorted = us; std::sort(sorted.begin(), sorted.end());
    double mean = 0; for (double x : us) mean += x; mean /= us.size();
    const double period = 192.0 / kSampleRate * 1e6;
    uint32_t vs[4]; eng.renderer().voiceStats(vs);
    std::printf("    8-part band (piano, strings, guitar, kit, darbuka, bass, oud, clarinet) + insert EQ/reverb + bus reverb + "
                "recording, 192-frame callbacks (4 ms): mean %.0f us (%.1f %% of a core), p99 %.0f us, max %.0f us; up to %d voices; "
                "%u voices stolen; recorded %lld frames\n", mean, mean / period * 100, sorted[(size_t)(sorted.size() * 0.99)], sorted.back(),
                maxVoices, vs[0], (long long)rec.frames);
    std::printf("    memory: sample PCM %.1f MB mapped (heap %.1f MB), of it in RAM for the app now %.1f MB; process RSS %.0f MB (%.0f MB before loading)\n",
                bank.loadedBytes() / 1e6, bank.heapBytes() / 1e6, bank.residentBytes() / 1e6, rssKb() / 1024.0, rss0 / 1024.0);
    const size_t trimmed = bank.trim(10, 0x3e);
    std::printf("    trim(RUNNING_LOW) with all packs in use: %.1f MB dropped, %.1f MB left in RAM, process RSS %.0f MB\n", trimmed / 1e6,
                bank.residentBytes() / 1e6, rssKb() / 1024.0);
    if (cdir) {
        for (int id = 1; id <= 5; ++id) bank.unload(id);
        bank.collect(true);
        bank.setCacheDirectory("", "");
        if (DIR* d = opendir(cdir)) { while (dirent* e = readdir(d)) if (e->d_name[0] != '.') ::unlink((std::string(cdir) + "/" + e->d_name).c_str()); closedir(d); }
        ::rmdir(cdir);
    }
    // (the mean, not the tail: this host is shared, and other processes' load shows up in p99/max)
    CHECK(mean < period * 0.3, "the band uses under 30 %% of a host core (mean %.0f us of %.0f)", mean, period);
}
