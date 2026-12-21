// Engine unit tests: timing, mixing, effects, loudness, file formats and real-time safety.
// Every test renders real audio through the same code the app uses and measures it.
#include <cstdio>
#include <cstdlib>
#include <functional>
#include <map>
#include <set>
#include <memory>
#include <new>
#include <string>
#include <vector>
#include "AudioTools.h"
#include "Engine.h"
#include "Offline.h"
#include "SampleSet.h"
#include "Wav.h"
#include "PitchTracker.h"

using namespace nigun;

// ---------------------------------------------------------------- allocation counter
static std::atomic<long> gAllocs{0};
static std::atomic<bool> gCount{false};
void* operator new(size_t n) {
    if (gCount.load(std::memory_order_relaxed)) gAllocs.fetch_add(1);
    void* p = std::malloc(n ? n : 1);
    if (!p) throw std::bad_alloc();
    return p;
}
void* operator new[](size_t n) { return operator new(n); }
void operator delete(void* p) noexcept { std::free(p); }
void operator delete[](void* p) noexcept { std::free(p); }
void operator delete(void* p, size_t) noexcept { std::free(p); }
void operator delete[](void* p, size_t) noexcept { std::free(p); }

// ---------------------------------------------------------------- mini framework
static int gFailures = 0, gChecks = 0;
static std::string gCurrent;
#define CHECK(cond, ...) do { ++gChecks; if (!(cond)) { ++gFailures; std::printf("  FAIL [%s] %s:%d: %s  ", gCurrent.c_str(), __FILE__, __LINE__, #cond); std::printf(__VA_ARGS__); std::printf("\n"); } } while (0)
struct TestReg { std::string name; std::function<void()> fn; };
static std::vector<TestReg>& registry() { static std::vector<TestReg> r; return r; }
#define TEST(name) static void name(); static bool reg_##name = (registry().push_back({#name, name}), true); static void name()

// ---------------------------------------------------------------- helpers
static void setDefaults(ParamStore& ps, int slot, int kind) {
    for (int i = 0; i < TP_COUNT; ++i) ps.track[slot][i].store(trackParamInfo(i).def);
    ps.track[slot][TP_KIND].store((float)kind);
}
static TrackData noteTrack(int slot, int kind, std::vector<std::tuple<int64_t, int64_t, int, float>> notes) {
    TrackData t; t.slot = slot; t.kind = kind;
    for (auto& [on, len, note, vel] : notes) {
        t.events.push_back({on, SEQ_NOTE_ON, (uint8_t)note, vel});
        t.events.push_back({on + len, SEQ_NOTE_OFF, (uint8_t)note, 0.f});
    }
    return t;
}
static Song makeSong(std::vector<TrackData> tracks) {
    Song s; s.tracks = std::move(tracks); s.finalize(); return s;
}
struct Render { std::vector<float> L, R; };
static Render offline(const Song& s, ParamStore& ps, SamplePool& pool, int64_t endTick, float tail = 0.5f, int solo = -1, bool master = false) {
    OfflineRequest r; r.song = &s; r.params = &ps; r.pool = &pool; r.startTick = 0; r.endTick = endTick; r.tailSeconds = tail;
    r.soloSlot = solo; r.masterChain = master;
    Render out;
    bool ok = renderOfflineToBuffer(r, out.L, out.R);
    CHECK(ok, "offline render failed");
    return out;
}
static double rms(const std::vector<float>& x, size_t a = 0, size_t b = SIZE_MAX) {
    b = std::min(b, x.size()); if (b <= a) return 0;
    double s = 0; for (size_t i = a; i < b; ++i) s += (double)x[i] * x[i];
    return std::sqrt(s / (double)(b - a));
}
static float peak(const std::vector<float>& x) { float p = 0; for (float v : x) p = std::max(p, std::fabs(v)); return p; }
static int firstAbove(const std::vector<float>& x, float thr, size_t from = 0) {
    for (size_t i = from; i < x.size(); ++i) if (std::fabs(x[i]) > thr) return (int)i;
    return -1;
}
static double db(double r) { return 20 * std::log10(std::max(r, 1e-12)); }
// energy of a frequency by Goertzel
static double goertzel(const std::vector<float>& x, float f, size_t a = 0, size_t b = SIZE_MAX) {
    b = std::min(b, x.size());
    double w = 2 * M_PI * f / kSampleRate, c = 2 * std::cos(w), s1 = 0, s2 = 0;
    for (size_t i = a; i < b; ++i) { double s0 = x[i] + c * s1 - s2; s2 = s1; s1 = s0; }
    return std::sqrt(s1 * s1 + s2 * s2 - c * s1 * s2) / (double)(b - a);
}
static double spectralCentroid(const std::vector<float>& x, size_t a, size_t n) {
    double num = 0, den = 0;
    for (float f = 50; f < 12000; f *= 1.06f) { double m = goertzel(x, f, a, a + n); num += f * m; den += m; }
    return den > 0 ? num / den : 0;
}
static double spt(float tempo) { return (double)kSampleRate * 60.0 / (tempo * kPPQ); }

// A sampler source with a rich test signal (tones + noise), used to probe effects.
static SampleBuffer* testSignal(float seconds) {
    auto* b = new SampleBuffer();
    int64_t n = (int64_t)(seconds * kSampleRate);
    b->left.resize(n); b->right.resize(n); b->frames = n;
    Rng rng(7);
    for (int64_t i = 0; i < n; ++i) {
        float t = (float)i / kSampleRate;
        float v = 0.25f * std::sin(kTwoPi * 220.f * t) + 0.15f * std::sin(kTwoPi * 1000.f * t) + 0.1f * std::sin(kTwoPi * 5000.f * t)
                  + 0.05f * rng.bi();
        float env = (i % 24000) < 2400 ? 1.f : 0.35f;   // dynamics for the compressor
        b->left[i] = v * env; b->right[i] = v * env * 0.9f;
    }
    return b;
}

static void modelSetup(ParamStore& ps, int slot, int kind, int variant = 0);
static SampleSet* sineSet(int layers, float seconds, bool oneShot);

// ---------------------------------------------------------------- tests
TEST(song_roundtrip) {
    Song s = makeSong({noteTrack(3, KIND_ANALOG, {{0, 480, 60, 0.8f}, {960, 240, 64, 0.5f}})});
    s.tracks[0].regions.push_back({100, 5000, 2, 77, 0.5f, 10, 20});
    s.tracks[0].lanes.push_back({TP_PAN, {{0, -1.f}, {960, 1.f}}});
    s.tracks[0].slices = {0.f, 0.5f};
    s.tsNum = 7; s.tsDen = 8;
    auto bytes = s.serialize();
    std::string err;
    std::unique_ptr<Song> p(Song::parse(bytes.data(), bytes.size(), &err));
    CHECK(p != nullptr, "%s", err.c_str());
    if (!p) return;
    CHECK(p->tsNum == 7 && p->tsDen == 8, "ts");
    CHECK(p->tracks.size() == 1 && p->tracks[0].slot == 3, "track");
    CHECK(p->tracks[0].events.size() == 4 && p->tracks[0].events[2].tick == 960 && p->tracks[0].events[2].note == 64, "events");
    CHECK(p->tracks[0].regions[0].offsetFrames == 77 && p->tracks[0].regions[0].fadeOutTicks == 20, "regions");
    CHECK(std::fabs(p->tracks[0].lanes[0].valueAt(480) - 0.f) < 1e-6f, "automation interpolation");
    CHECK(p->slotToIndex[3] == 0 && p->slotToIndex[0] == -1, "slot map");
    CHECK(p->serialize() == bytes, "re-serialise is identical");
    // corrupted input must be rejected, not crash
    for (size_t cut = 0; cut < bytes.size(); cut += 7) {
        std::unique_ptr<Song> bad(Song::parse(bytes.data(), cut, &err));
        CHECK(bad == nullptr, "truncated at %zu accepted", cut);
    }
}

TEST(kotlin_snapshot_fixture_parses) {
    // Written by the Kotlin SnapshotEncoder (ProjectFormatTest) from the built-in demo project.
    std::string path = std::string(FIXTURE_DIR) + "/demo_snapshot.bin";
    FILE* f = fopen(path.c_str(), "rb");
    CHECK(f != nullptr, "missing %s", path.c_str());
    if (!f) return;
    std::vector<uint8_t> b;
    uint8_t buf[4096]; size_t n;
    while ((n = fread(buf, 1, sizeof buf, f)) > 0) b.insert(b.end(), buf, buf + n);
    fclose(f);
    std::string err;
    std::unique_ptr<Song> s(Song::parse(b.data(), b.size(), &err));
    CHECK(s != nullptr, "parse: %s", err.c_str());
    if (!s) return;
    CHECK(s->tracks.size() == 6, "6 tracks, got %zu", s->tracks.size());
    CHECK(s->lengthTicks > 7 * 3840 && s->lengthTicks <= 8 * 3840, "last event in bar 8, got %lld", (long long)s->lengthTicks);
    CHECK(s->serialize() == b, "C++ re-serialisation is byte-identical to Kotlin's");
    // and it renders: every track makes sound
    ParamStore ps; SamplePool pool;
    const int kinds[6] = {KIND_FM, KIND_PLUCK, KIND_DRUMS, KIND_ANALOG, KIND_FM, KIND_DRUMS};
    for (int t = 0; t < 6; ++t) setDefaults(ps, s->tracks[t].slot, kinds[t]);
    ps.track[s->tracks[5].slot][TP_K1].store(1.f);
    for (int t = 0; t < 6; ++t) {
        for (int u = 0; u < 6; ++u) ps.track[s->tracks[u].slot][TP_SOLO].store(u == t ? 1.f : 0.f);
        auto r = offline(*s, ps, pool, 3840, 0.f);
        CHECK(rms(r.L) > 0.002, "demo track %d audible (rms %.4f)", t, rms(r.L));
    }
}

TEST(note_timing_is_sample_accurate) {
    for (float tempo : {120.f, 97.f, 173.f}) {
        ParamStore ps; SamplePool pool;
        ps.master[MP_TEMPO].store(tempo);
        setDefaults(ps, 0, KIND_ANALOG);
        ps.track[0][TP_AMP_A].store(0.001f);
        ps.track[0][TP_OSC1_WAVE].store(2.f);  // square: crosses threshold on the first sample
        std::vector<int64_t> ticks = {0, 1, 480, 1234, 3841, 7680};
        std::vector<std::tuple<int64_t, int64_t, int, float>> notes;
        for (auto t : ticks) notes.push_back({t, 30, 60, 1.f});
        // one track per note so onsets don't overlap
        std::vector<TrackData> tracks;
        for (size_t i = 0; i < ticks.size(); ++i) { setDefaults(ps, (int)i, KIND_ANALOG); ps.track[i][TP_AMP_A].store(0.001f); ps.track[i][TP_OSC1_WAVE].store(2.f); ps.track[i][TP_MUTE].store(i == 0 ? 0.f : 1.f); }
        for (size_t i = 0; i < ticks.size(); ++i) {
            for (size_t k = 0; k < ticks.size(); ++k) ps.track[k][TP_MUTE].store(k == i ? 0.f : 1.f);
            Song s = makeSong({noteTrack((int)i, KIND_ANALOG, {{ticks[i], 30, 60, 1.f}})});
            auto r = offline(s, ps, pool, ticks[i] + 200, 0.f);
            int onset = firstAbove(r.L, 1e-5f);
            int expected = (int)std::floor(ticks[i] * spt(tempo));
            CHECK(std::abs(onset - expected) <= 1, "tempo %.0f tick %lld onset %d expected %d", tempo, (long long)ticks[i], onset, expected);
        }
    }
}

TEST(loop_wraps_without_jump) {
    // Real-time renderer, odd callback sizes, loop of one bar with a note on the downbeat and one
    // just before the loop end. Each pass must place both notes at exactly the same offsets.
    ParamStore ps; SamplePool pool;
    ps.master[MP_TEMPO].store(111.f);
    setDefaults(ps, 0, KIND_ANALOG);
    ps.track[0][TP_AMP_A].store(0.001f); ps.track[0][TP_AMP_R].store(0.005f); ps.track[0][TP_OSC1_WAVE].store(2.f);
    // the master limiter adds a constant 2 ms lookahead; bypass it to compare absolute positions
    ps.master[MP_LIMITER_ON].store(0.f); ps.master[MP_MASTERING_ON].store(0.f);
    Song s = makeSong({noteTrack(0, KIND_ANALOG, {{0, 120, 60, 1.f}, {3600, 120, 72, 1.f}})});
    auto renp = std::make_unique<Renderer>(&ps, &pool, true); Renderer& ren = *renp;
    ren.ensureTrack(0);
    ren.setSong(&s);
    ren.setLoop(true, 0, 3840);
    ren.play(0, 0);
    const double barFrames = 3840 * spt(111.f);
    std::vector<float> L, R;
    std::vector<float> bl(4096), br(4096);
    const int sizes[] = {113, 256, 77, 192, 1024, 5};
    int si = 0;
    while (L.size() < (size_t)(barFrames * 4.2)) {
        int n = sizes[si++ % 6];
        ren.process(bl.data(), br.data(), n);
        L.insert(L.end(), bl.begin(), bl.begin() + n);
    }
    // onsets: signal rising from silence after a gap
    std::vector<int> onsets;
    int silent = 1000;
    for (size_t i = 0; i < L.size(); ++i) {
        if (std::fabs(L[i]) > 1e-4f) { if (silent > 200) onsets.push_back((int)i); silent = 0; }
        else ++silent;
    }
    CHECK(onsets.size() >= 8, "found %zu onsets", onsets.size());
    for (size_t k = 0; k + 1 < onsets.size() && k < 8; k += 2) {
        int pass = (int)(k / 2);
        int exp0 = (int)std::floor(pass * barFrames);
        int exp1 = (int)std::floor(pass * barFrames + 3600 * spt(111.f));
        CHECK(std::abs(onsets[k] - exp0) <= 1, "pass %d downbeat at %d expected %d", pass, onsets[k], exp0);
        CHECK(std::abs(onsets[k + 1] - exp1) <= 1, "pass %d late note at %d expected %d", pass, onsets[k + 1], exp1);
    }
    CHECK(ren.positionTick() >= 0 && ren.positionTick() < 3840, "position stays inside loop: %f", ren.positionTick());
}

TEST(mixer_controls_change_the_mix) {
    ParamStore ps; SamplePool pool;
    setDefaults(ps, 0, KIND_ANALOG); setDefaults(ps, 1, KIND_ANALOG);
    ps.track[1][TP_OSC1_WAVE].store(0.f);
    Song s = makeSong({noteTrack(0, KIND_ANALOG, {{0, 3840, 57, 0.9f}}), noteTrack(1, KIND_ANALOG, {{0, 3840, 64, 0.9f}})});
    auto base = offline(s, ps, pool, 3840, 0.1f);
    double r0 = rms(base.L);
    CHECK(r0 > 0.01, "base mix audible %f", r0);
    // volume -6 dB on both -> -6 dB
    ps.track[0][TP_VOLUME_DB].store(-6.f); ps.track[1][TP_VOLUME_DB].store(-6.f);
    auto v = offline(s, ps, pool, 3840, 0.1f);
    CHECK(std::fabs(db(rms(v.L) / r0) + 6.0) < 0.3, "volume -6 dB gave %.2f dB", db(rms(v.L) / r0));
    ps.track[0][TP_VOLUME_DB].store(0.f); ps.track[1][TP_VOLUME_DB].store(0.f);
    // pan hard left: right channel silent
    ps.track[0][TP_PAN].store(-1.f); ps.track[1][TP_PAN].store(-1.f);
    auto pl = offline(s, ps, pool, 3840, 0.1f);
    CHECK(rms(pl.R) < 1e-4 && rms(pl.L) > r0, "pan left: L %.4f R %.6f", rms(pl.L), rms(pl.R));
    ps.track[0][TP_PAN].store(0.f); ps.track[1][TP_PAN].store(0.f);
    // mute one track: energy drops, and the muted track's pitch disappears
    ps.track[1][TP_MUTE].store(1.f);
    auto m = offline(s, ps, pool, 3840, 0.1f);
    double e64 = goertzel(m.L, midiToHz(64)), e57 = goertzel(m.L, midiToHz(57));
    CHECK(e64 < e57 * 0.05, "mute removes track 1 (e64 %.5f e57 %.5f)", e64, e57);
    ps.track[1][TP_MUTE].store(0.f);
    // solo track 1: track 0 disappears
    ps.track[1][TP_SOLO].store(1.f);
    auto so = offline(s, ps, pool, 3840, 0.1f);
    CHECK(goertzel(so.L, midiToHz(57)) < goertzel(so.L, midiToHz(64)) * 0.05, "solo isolates track 1");
    ps.track[1][TP_SOLO].store(0.f);
    // send A (reverb bus) adds a tail after the notes end
    auto dry = offline(s, ps, pool, 3840, 1.5f);
    ps.track[0][TP_SEND_A].store(0.8f);
    auto wet = offline(s, ps, pool, 3840, 1.5f);
    size_t tail0 = (size_t)(3840 * spt(120) + 0.6 * kSampleRate);
    CHECK(rms(wet.L, tail0) > rms(dry.L, tail0) * 5 + 1e-5, "send A tail: wet %.6f dry %.6f", rms(wet.L, tail0), rms(dry.L, tail0));
    ps.track[0][TP_SEND_A].store(0.f);
    ps.track[0][TP_SEND_B].store(0.8f);
    auto wetB = offline(s, ps, pool, 3840, 1.5f);
    CHECK(rms(wetB.L, tail0) > rms(dry.L, tail0) * 5 + 1e-5, "send B tail");
    ps.track[0][TP_SEND_B].store(0.f);
    // master volume
    ps.master[MP_MASTER_VOLUME_DB].store(-12.f);
    auto mv = offline(s, ps, pool, 3840, 0.1f, -1, true);
    ps.master[MP_MASTER_VOLUME_DB].store(0.f);
    ps.master[MP_MASTERING_ON].store(0.f); ps.master[MP_LIMITER_ON].store(0.f);
    auto mv0 = offline(s, ps, pool, 3840, 0.1f, -1, true);
    ps.master[MP_MASTER_VOLUME_DB].store(-12.f);
    auto mv1 = offline(s, ps, pool, 3840, 0.1f, -1, true);
    CHECK(std::fabs(db(rms(mv1.L) / rms(mv0.L)) + 12) < 0.3, "master volume -12 dB gave %.2f", db(rms(mv1.L) / rms(mv0.L)));
    (void)mv;
}

TEST(deleted_soloed_track_does_not_mute_the_mix) {
    // A track soloed and then deleted leaves SOLO=1 in its slot's parameters; the rest must still play.
    ParamStore ps; SamplePool pool;
    setDefaults(ps, 0, KIND_ANALOG); setDefaults(ps, 5, KIND_ANALOG);
    ps.track[5][TP_SOLO].store(1.f);   // stale value of a deleted track
    auto renp = std::make_unique<Renderer>(&ps, &pool, false);
    renp->ensureTrack(0); renp->ensureTrack(5);
    Song s = makeSong({noteTrack(0, KIND_ANALOG, {{0, 3840, 57, 0.9f}})});
    renp->setSong(&s);
    renp->play(0, 0);
    std::vector<float> L(48000), R(48000);
    renp->process(L.data(), R.data(), 48000);
    CHECK(rms(L) > 0.01, "remaining track audible (rms %.4f)", rms(L));
}

TEST(quarter_tone_tuning_is_exact) {
    // Maqam Rast on C: E is a quarter tone low (-50 cents). A sine on E4 must measure 329.628 * 2^(-50/1200) = 320.24 Hz.
    for (int kind : {KIND_ANALOG, KIND_FM, KIND_PLUCK, KIND_ORGAN, KIND_SAMPLER, KIND_BOWED, KIND_REED, KIND_FLUTE, KIND_BRASS,
                     KIND_HAMMERED, KIND_LUTE, KIND_PIPE, KIND_COMBO, KIND_FREEREED}) {
        ParamStore ps; SamplePool pool;
        setDefaults(ps, 0, kind);
        if (kind >= KIND_BOWED) modelSetup(ps, 0, kind);
        ps.track[0][TP_OSC1_WAVE].store(0.f); ps.track[0][TP_CUTOFF].store(18000.f);
        if (kind == KIND_ORGAN) { for (int k = 0; k < 9; ++k) ps.track[0][TP_K1 + k].store(k == 2 ? 1.f : 0.f); ps.track[0][TP_NOISE_LEVEL].store(0.f); }
        if (kind == KIND_FM) ps.track[0][TP_K2].store(0.f);
        auto* smp = new SampleBuffer(); smp->frames = kSampleRate; smp->left.resize(smp->frames); smp->right.resize(smp->frames);
        for (int64_t i = 0; i < smp->frames; ++i) smp->left[i] = smp->right[i] = 0.5f * std::sin(kTwoPi * 261.6256f * i / kSampleRate);
        pool.slot[1].store(smp);
        if (kind == KIND_SAMPLER) { ps.track[0][TP_K1].store(0.f); ps.track[0][TP_K2].store(1.f); ps.track[0][TP_K3].store((60 - 24) / 72.f); }
        TrackData t = noteTrack(0, kind, {{0, 1920, 64, 0.8f}}); t.sampleId = 1;
        Song s = makeSong({t});
        s.tuningCents[4] = -50.f; s.tuningCents[11] = -50.f;
        auto r = offline(s, ps, pool, 1920, 0.f);
        float hz = detectPitchYin(&r.L[9600], 4096, 0.2f);
        float want = 329.6276f * std::pow(2.f, -50.f / 1200.f);
        float centsErr = 1200.f * std::log2(hz / want);
        std::printf("    kind %d: E4 quarter-flat measured %.2f Hz (want %.2f, error %+.2f cents)\n", kind, hz, want, centsErr);
        CHECK(std::fabs(centsErr) < 3.f, "kind %d tuned to %.2f Hz, want %.2f (%.1f cents off)", kind, hz, want, centsErr);
        // TUNED off: same note plays equal-tempered
        ps.track[0][TP_TUNED].store(0.f);
        auto r2 = offline(s, ps, pool, 1920, 0.f);
        float hz2 = detectPitchYin(&r2.L[9600], 4096, 0.2f);
        CHECK(std::fabs(1200.f * std::log2(hz2 / 329.6276f)) < 3.f, "kind %d untuned %.2f Hz", kind, hz2);
    }
}

TEST(pitch_correction_keeps_maqam_quarter_tones) {
    // A singer slightly above E half-flat (330 Hz) in Rast on C: correction must go to 320.24 Hz,
    // the quarter-flat E, not to the equal-tempered E (329.63 Hz).
    SampleBuffer v; v.frames = kSampleRate * 2; v.left.resize(v.frames); v.right.resize(v.frames);
    for (int64_t i = 0; i < v.frames; ++i) v.left[i] = v.right[i] = 0.5f * std::sin(kTwoPi * 324.f * i / kSampleRate);
    int major = (1 << 0) | (1 << 2) | (1 << 4) | (1 << 5) | (1 << 7) | (1 << 9) | (1 << 11);
    float rast[12] = {0}; rast[4] = -50.f; rast[11] = -50.f;
    SampleBuffer c = correctPitch(v, 0, major, 1.f, 20.f, rast);
    float hz = detectPitchYin(&c.left[kSampleRate], 4096);
    std::printf("    324 Hz corrected in Rast to %.2f Hz (E half-flat = 320.24 Hz)\n", hz);
    CHECK(std::fabs(hz - 320.24f) < 2.f, "corrected to %.2f Hz", hz);
    SampleBuffer et = correctPitch(v, 0, major, 1.f, 20.f, nullptr);
    float hz2 = detectPitchYin(&et.left[kSampleRate], 4096);
    CHECK(std::fabs(hz2 - 329.63f) < 2.f, "equal temperament target %.2f Hz", hz2);
}

TEST(trill_and_vibrato_modulate_pitch) {
    ParamStore ps; SamplePool pool;
    setDefaults(ps, 0, KIND_ANALOG); ps.track[0][TP_OSC1_WAVE].store(0.f);
    auto renp = std::make_unique<Renderer>(&ps, &pool, true);
    renp->ensureTrack(0);
    Song s = makeSong({});
    renp->setSong(&s);
    renp->handleLive({LiveEvent::NoteOn, 0, 69, 0.9f});
    renp->handleLive({LiveEvent::Trill, 0, 0, 2.f});   // whole-tone trill: A4 <-> B4
    std::vector<float> L(kSampleRate), R(kSampleRate);
    renp->process(L.data(), R.data(), kSampleRate);
    int lo = 0, hi = 0;
    for (int f = 0; f + 2048 < kSampleRate; f += 1200) {
        float hz = detectPitchYin(&L[f], 2048, 0.2f);
        if (std::fabs(hz - 440.f) < 6.f) ++lo;
        if (std::fabs(hz - 493.88f) < 8.f) ++hi;
    }
    CHECK(lo >= 3 && hi >= 3, "trill alternates between A and B (A frames %d, B frames %d)", lo, hi);
}

TEST(every_insert_effect_changes_the_sound) {
    SamplePool pool;
    pool.slot[0].store(testSignal(2.f));
    auto run = [&](std::function<void(ParamStore&)> cfg, float tail = 0.2f) {
        ParamStore ps;
        setDefaults(ps, 0, KIND_SAMPLER);
        ps.track[0][TP_K1].store(0.f); ps.track[0][TP_K2].store(1.f); ps.track[0][TP_K3].store(36.f / 72.f);  // root 60
        ps.track[0][TP_AMP_A].store(0.001f); ps.track[0][TP_AMP_S].store(1.f); ps.track[0][TP_AMP_R].store(0.01f);
        ps.track[0][TP_CUTOFF].store(18000.f); ps.track[0][TP_VEL_SENS].store(0.f);
        cfg(ps);
        TrackData t = noteTrack(0, KIND_SAMPLER, {{0, 1920 * 2, 60, 1.f}});
        t.sampleId = 0;
        Song s = makeSong({t});
        return offline(s, ps, pool, 3840, tail);
    };
    auto dry = run([](ParamStore&) {}, 1.5f);
    size_t n = (size_t)(1.5 * kSampleRate);
    auto diff = [&](const Render& w) {
        double d = 0, e = 0;
        for (size_t i = 0; i < n && i < w.L.size(); ++i) { double x = w.L[i] - dry.L[i]; d += x * x; e += dry.L[i] * dry.L[i]; }
        return std::sqrt(d / e);
    };
    CHECK(rms(dry.L, 0, n) > 0.02, "probe signal audible (%.4f)", rms(dry.L, 0, n));
    // EQ: +12 dB peak at 1 kHz raises the 1 kHz tone by ~12 dB, leaves 220 Hz
    auto eq = run([](ParamStore& p) { p.track[0][TP_EQ_ON].store(1); p.track[0][TP_EQ_MID1_F].store(1000); p.track[0][TP_EQ_MID1_G].store(12); p.track[0][TP_EQ_MID1_Q].store(2); });
    double g1k = db(goertzel(eq.L, 1000, 0, n) / goertzel(dry.L, 1000, 0, n));
    double g220 = db(goertzel(eq.L, 220, 0, n) / goertzel(dry.L, 220, 0, n));
    CHECK(std::fabs(g1k - 12) < 1.0 && std::fabs(g220) < 1.0, "EQ 1k %+.2f dB, 220 %+.2f dB", g1k, g220);
    // Compressor: lowers the loud part relative to the quiet part (crest reduction)
    auto cp = run([](ParamStore& p) { p.track[0][TP_COMP_ON].store(1); p.track[0][TP_COMP_THRESH].store(-30); p.track[0][TP_COMP_RATIO].store(8); p.track[0][TP_COMP_ATTACK].store(1); });
    double loudDry = rms(dry.L, 200, 2200), quietDry = rms(dry.L, 6000, 20000);
    double loudC = rms(cp.L, 200, 2200), quietC = rms(cp.L, 6000, 20000);
    CHECK(db(loudC / quietC) < db(loudDry / quietDry) - 3, "compressor: dynamic range %.1f -> %.1f dB", db(loudDry / quietDry), db(loudC / quietC));
    // Distortion: adds harmonics of 220 Hz (660 Hz absent from the dry signal)
    auto ds = run([](ParamStore& p) { p.track[0][TP_DIST_ON].store(1); p.track[0][TP_DIST_DRIVE].store(0.8f); p.track[0][TP_DIST_TONE].store(1.f); });
    CHECK(goertzel(ds.L, 660, 0, n) > 10 * goertzel(dry.L, 660, 0, n), "distortion harmonics %.6f vs %.6f", goertzel(ds.L, 660, 0, n), goertzel(dry.L, 660, 0, n));
    auto st = run([](ParamStore& p) { p.track[0][TP_SAT_ON].store(1); p.track[0][TP_SAT_DRIVE].store(0.9f); });
    CHECK(goertzel(st.L, 440, 0, n) > 5 * goertzel(dry.L, 440, 0, n), "saturation even harmonic %.6f vs %.6f", goertzel(st.L, 440, 0, n), goertzel(dry.L, 440, 0, n));
    // Filter: lowpass at 600 Hz kills the 5 kHz tone
    auto fl = run([](ParamStore& p) { p.track[0][TP_FLT_ON].store(1); p.track[0][TP_FLT_FX_TYPE].store(0); p.track[0][TP_FLT_FX_CUTOFF].store(600); });
    CHECK(db(goertzel(fl.L, 5000, 0, n) / goertzel(dry.L, 5000, 0, n)) < -30, "filter 5k %.1f dB", db(goertzel(fl.L, 5000, 0, n) / goertzel(dry.L, 5000, 0, n)));
    auto ch = run([](ParamStore& p) { p.track[0][TP_CHO_ON].store(1); p.track[0][TP_CHO_DEPTH].store(1); p.track[0][TP_CHO_MIX].store(1); });
    CHECK(diff(ch) > 0.2, "chorus differs by %.3f", diff(ch));
    // Delay and reverb: energy after the source has stopped
    size_t after = (size_t)(3840 * spt(120) + 0.15 * kSampleRate);
    auto dl = run([](ParamStore& p) { p.track[0][TP_DLY_ON].store(1); p.track[0][TP_DLY_MIX].store(0.6f); }, 1.5f);
    auto rv = run([](ParamStore& p) { p.track[0][TP_REV_ON].store(1); p.track[0][TP_REV_MIX].store(0.6f); p.track[0][TP_REV_SIZE].store(0.8f); }, 1.5f);
    CHECK(rms(dl.L, after) > 100 * rms(dry.L, after) + 1e-4, "delay tail %.6f vs %.6f", rms(dl.L, after), rms(dry.L, after));
    CHECK(rms(rv.L, after) > 100 * rms(dry.L, after) + 1e-4, "reverb tail %.6f vs %.6f", rms(rv.L, after), rms(dry.L, after));
    // EQ graph response matches what we measured
    std::printf("    EQ +%.2f dB  comp %.1f->%.1f dB DR  filter %.1f dB @5k\n", g1k, db(loudDry / quietDry), db(loudC / quietC),
                db(goertzel(fl.L, 5000, 0, n) / goertzel(dry.L, 5000, 0, n)));
}

TEST(automation_moves_volume_and_filter) {
    ParamStore ps; SamplePool pool;
    setDefaults(ps, 0, KIND_ANALOG);
    TrackData t = noteTrack(0, KIND_ANALOG, {{0, 7680, 57, 1.f}});
    t.lanes.push_back({TP_VOLUME_DB, {{0, -40.f}, {7680, 0.f}}});
    Song s = makeSong({t});
    auto r = offline(s, ps, pool, 7680, 0.f);
    size_t q = r.L.size() / 4;
    CHECK(rms(r.L, 0, q) * 4 < rms(r.L, 3 * q, 4 * q), "volume ramp: %.4f -> %.4f", rms(r.L, 0, q), rms(r.L, 3 * q, 4 * q));
    TrackData t2 = noteTrack(0, KIND_ANALOG, {{0, 7680, 45, 1.f}});
    t2.lanes.push_back({TP_FLT_FX_CUTOFF, {{0, 200.f}, {7680, 16000.f}}});
    ps.track[0][TP_FLT_ON].store(1.f);
    Song s2 = makeSong({t2});
    auto r2 = offline(s2, ps, pool, 7680, 0.f);
    // 27th harmonic of 110 Hz (2970 Hz): blocked at 200 Hz cutoff, passes at 16 kHz
    double h0 = goertzel(r2.L, 2970.f, 4800, 4800 + 8192), h1 = goertzel(r2.L, 2970.f, r2.L.size() - 9000, r2.L.size() - 808);
    CHECK(db(h1 / h0) > 15, "filter automation opens: 2970 Hz harmonic %+.1f dB", db(h1 / h0));
}

TEST(master_limiter_and_loudness) {
    // 1 kHz sine at -20 dBFS on both channels reads -20 LUFS (BS.1770 reference)
    LoudnessMeter m;
    std::vector<float> L(kSampleRate * 4), R(kSampleRate * 4);
    for (size_t i = 0; i < L.size(); ++i) L[i] = R[i] = 0.1f * std::sin(kTwoPi * 997.f * i / kSampleRate);
    m.process(L.data(), R.data(), (int)L.size());
    CHECK(std::fabs(m.momentary() + 20.f) < 0.3f, "momentary %.2f LUFS", m.momentary());
    CHECK(std::fabs(m.shortTerm() + 20.f) < 0.3f, "short-term %.2f LUFS", m.shortTerm());
    CHECK(std::fabs(m.integrated() + 20.f) < 0.3f, "integrated %.2f LUFS", m.integrated());
    // true peak: fs/4 sine with 45 degree phase has sample peak 0.707 but true peak 1.0
    LoudnessMeter tp;
    for (size_t i = 0; i < 4800; ++i) L[i] = R[i] = std::sin(kTwoPi * 0.25f * i + kPi / 4);
    tp.process(L.data(), R.data(), 4800);
    CHECK(tp.truePeakDb() > -0.6f && tp.truePeakDb() < 0.3f, "true peak %.2f dBTP (sample peak -3 dB)", tp.truePeakDb());
    // limiter never exceeds its ceiling, even with +18 dB drive
    Limiter lim;
    std::vector<float> a(48000), b(48000);
    Rng rng(3);
    for (size_t i = 0; i < a.size(); ++i) { a[i] = rng.bi() * 0.9f + 0.5f * std::sin(i * 0.01f); b[i] = a[i]; }
    for (size_t i = 0; i < a.size(); i += 256) lim.process(a.data() + i, b.data() + i, (int)std::min<size_t>(256, a.size() - i), -1.f, 18.f);
    CHECK(peak(a) <= dbToGain(-1.f) + 1e-6f, "limiter peak %.4f", peak(a));
    // (round 4: the limiter band-limits its input to 20 kHz, which takes the white noise's top 4 kHz,
    // 1/6 of its power, away; it was 0.3 before)
    CHECK(rms(a) > 0.26, "limiter keeps level (rms %.3f)", rms(a));
}

static std::vector<double> bandProfile(const std::vector<float>& x, size_t a, size_t n) {
    std::vector<double> v;
    double tot = 0;
    for (float f = 60; f < 12000; f *= 1.25f) { double e = 0; for (float g = f; g < f * 1.25f; g *= 1.03f) e += goertzel(x, g, a, a + n); v.push_back(e); tot += e; }
    for (auto& e : v) e /= std::max(tot, 1e-12);
    return v;
}
TEST(instruments_sound_different) {
    // Same note on every synthesis engine: all audible, and the spectral shape (24 bands) plus
    // envelope of every pair differs measurably.
    struct Sig { int kind; std::vector<double> prof; double decay; };
    std::vector<Sig> sigs;
    for (int kind : {KIND_ANALOG, KIND_FM, KIND_PLUCK, KIND_ORGAN, KIND_PIANO, KIND_FORMANT}) {
        ParamStore ps; SamplePool pool;
        setDefaults(ps, 0, kind);
        if (kind == KIND_ORGAN) for (int k = 0; k < 9; ++k) ps.track[0][TP_K1 + k].store(k < 4 ? 0.8f : 0.2f);
        if (kind == KIND_FM) { ps.track[0][TP_K1].store(0.1f); ps.track[0][TP_K2].store(0.3f); }
        Song s = makeSong({noteTrack(0, kind, {{0, 1920, 57, 0.8f}})});
        auto r = offline(s, ps, pool, 3840, 0.f);
        double early = rms(r.L, 0, 4800), late = rms(r.L, 40000, 47000);
        CHECK(early > 0.005, "kind %d audible (%.4f)", kind, early);
        sigs.push_back({kind, bandProfile(r.L, 2400, 8192), late / std::max(early, 1e-9)});
        std::printf("    kind %d: rms %.3f  sustain ratio %.3f\n", kind, early, late / std::max(early, 1e-9));
    }
    for (size_t i = 0; i < sigs.size(); ++i)
        for (size_t j = i + 1; j < sigs.size(); ++j) {
            double dot = 0, na = 0, nb = 0;
            for (size_t k = 0; k < sigs[i].prof.size(); ++k) { dot += sigs[i].prof[k] * sigs[j].prof[k]; na += sigs[i].prof[k] * sigs[i].prof[k]; nb += sigs[j].prof[k] * sigs[j].prof[k]; }
            double dist = 1 - dot / std::sqrt(na * nb);
            double de = std::fabs(std::log((sigs[i].decay + 1e-3) / (sigs[j].decay + 1e-3)));
            CHECK(dist > 0.03 || de > 0.5, "kinds %d and %d too similar (spectral distance %.3f, envelope %.2f)", sigs[i].kind, sigs[j].kind, dist, de);
        }
}

TEST(every_drum_sound_plays) {
    std::vector<int> notes = {36, 37, 38, 39, 40, 41, 42, 43, 44, 45, 46, 47, 48, 49, 50, 51, 53, 54, 56, 57, 60, 61, 62, 63, 64,
                              67, 68, 69, 70, 75, 80, 81, 84, 85, 86, 87, 88, 89, 90, 91, 92, 93, 94, 95,
                              96, 97, 98, 99, 100, 101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113};
    for (int kit = 0; kit < 9; ++kit) {   // nine knob positions: 0, 1/8 ... 1
        int silent = 0;
        for (int n : notes) {
            ParamStore ps; SamplePool pool;
            setDefaults(ps, 0, KIND_DRUMS);
            ps.track[0][TP_K1].store(kit / 8.f);
            Song s = makeSong({noteTrack(0, KIND_DRUMS, {{0, 100, n, 0.9f}})});
            auto r = offline(s, ps, pool, 480, 0.3f);
            if (peak(r.L) < 0.01f) { ++silent; std::printf("    kit %d note %d silent (%.4f)\n", kit, n, peak(r.L)); }
            CHECK(peak(r.L) < 1.5f, "kit %d note %d too loud %.2f", kit, n, peak(r.L));
        }
        CHECK(silent == 0, "kit %d: %d silent drums", kit, silent);
    }
    // closed hat chokes an open hat
    ParamStore ps; SamplePool pool;
    setDefaults(ps, 0, KIND_DRUMS);
    Song open = makeSong({noteTrack(0, KIND_DRUMS, {{0, 10, 46, 1.f}})});
    Song choked = makeSong({noteTrack(0, KIND_DRUMS, {{0, 10, 46, 1.f}, {480, 10, 44, 0.1f}})});
    auto a = offline(open, ps, pool, 960, 0.f), b = offline(choked, ps, pool, 960, 0.f);
    size_t from = (size_t)(700 * spt(120));
    CHECK(rms(b.L, from) < rms(a.L, from) * 0.5, "choke group: %.5f vs %.5f", rms(b.L, from), rms(a.L, from));
}

TEST(sampler_pitch_and_slices) {
    SamplePool pool;
    auto* b = new SampleBuffer();
    b->frames = kSampleRate; b->left.resize(b->frames); b->right.resize(b->frames);
    for (int64_t i = 0; i < b->frames; ++i) b->left[i] = b->right[i] = 0.5f * std::sin(kTwoPi * 220.f * i / kSampleRate);
    pool.slot[5].store(b);
    ParamStore ps;
    setDefaults(ps, 0, KIND_SAMPLER);
    ps.track[0][TP_K1].store(0.f); ps.track[0][TP_K2].store(1.f); ps.track[0][TP_K3].store((60 - 24) / 72.f);
    ps.track[0][TP_CUTOFF].store(18000.f);
    for (int note : {60, 72, 67}) {
        TrackData t = noteTrack(0, KIND_SAMPLER, {{0, 960, note, 1.f}}); t.sampleId = 5;
        Song s = makeSong({t});
        auto r = offline(s, ps, pool, 960, 0.f);
        float hz = detectPitchYin(&r.L[4800], 4096);
        float want = 220.f * std::exp2((note - 60) / 12.f);
        CHECK(std::fabs(hz - want) < want * 0.01f, "note %d plays %.1f Hz, want %.1f", note, hz, want);
    }
    // pad mode: note 37 plays from the second slice
    ps.track[0][TP_K5].store(1.f);
    TrackData t = noteTrack(0, KIND_SAMPLER, {{0, 960, 37, 1.f}}); t.sampleId = 5; t.slices = {0.f, 0.5f};
    Song s = makeSong({t});
    auto r = offline(s, ps, pool, 960 * 4, 0.f);
    size_t played = 0; for (float x : r.L) played += std::fabs(x) > 1e-3f;
    CHECK(played > 20000 && played < 26000, "slice plays half the sample (%zu frames)", played);
}

TEST(realtime_process_does_not_allocate) {
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    // every instrument kind (sampler without a sample still allocates nothing) and every effect,
    // including the rotary speaker
    const int kTracks = KIND_COUNT;
    for (int s = 0; s < kTracks; ++s) {
        for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(s, i, trackParamInfo(i).def);
        eng.setTrackParam(s, TP_KIND, (float)s);
        for (int fx : {TP_EQ_ON, TP_COMP_ON, TP_DIST_ON, TP_SAT_ON, TP_FLT_ON, TP_CHO_ON, TP_DLY_ON, TP_REV_ON, TP_ROT_ON}) eng.setTrackParam(s, fx, 1.f);
        eng.setTrackParam(s, TP_SEND_A, 0.3f); eng.setTrackParam(s, TP_SEND_B, 0.3f);
    }
    std::vector<TrackData> tracks;
    for (int s = 0; s < kTracks; ++s) {
        std::vector<std::tuple<int64_t, int64_t, int, float>> notes;
        for (int k = 0; k < 64; ++k) notes.push_back({k * 120, 400, (s == KIND_DRUMS ? 84 : 40) + (k * 7 + s * 5) % (s == KIND_DRUMS ? 30 : 40), 0.8f});
        TrackData t = noteTrack(s, s, notes);
        t.lanes.push_back({TP_PAN, {{0, -1.f}, {7680, 1.f}}});
        tracks.push_back(t);
    }
    Song s = makeSong(tracks);
    auto bytes = s.serialize();
    std::string err;
    CHECK(eng.commitSong(bytes.data(), bytes.size(), &err), "%s", err.c_str());
    eng.setStreamRunning(true);
    std::vector<float> L(512), R(512), in(512, 0.01f);
    eng.setLoop(true, 0, 3840);
    eng.play(0, 1);
    eng.setMidiRecording(true);
    for (int i = 0; i < 50; ++i) eng.audioCallback(L.data(), R.data(), 512, in.data());   // warm up
    gAllocs = 0; gCount = true;
    for (int i = 0; i < 2000; ++i) {
        if (i % 37 == 0) eng.live({LiveEvent::NoteOn, (uint8_t)(i % kTracks), (uint8_t)(50 + i % 20), 0.9f});
        if (i % 41 == 0) eng.live({LiveEvent::NoteOff, (uint8_t)(i % kTracks), (uint8_t)(50 + i % 20), 0.f});
        if (i % 300 == 0) for (int t = 0; t < kTracks; ++t) eng.live({LiveEvent::Bend, (uint8_t)t, 0, (i % 600 == 0) ? 0.5f : -1.f});
        if (i % 500 == 0) for (int t = 0; t < kTracks; ++t) eng.live({LiveEvent::Trill, (uint8_t)t, 0, (i % 1000 == 0) ? 1.f : 0.f});
        if (i % 700 == 0) eng.setTrackParam(KIND_ORGAN, TP_ROT_FAST, (i % 1400 == 0) ? 1.f : 0.f);
        eng.audioCallback(L.data(), R.data(), 512, in.data());
    }
    gCount = false;
    CHECK(gAllocs.load() == 0, "%ld allocations in the audio callback", gAllocs.load());
    CHECK(eng.renderer().activeVoiceCount() > 0, "voices were playing");
    // song swap while running: adopted by the audio thread, old one retired without allocation
    CHECK(eng.commitSong(bytes.data(), bytes.size(), &err), "recommit");
    gAllocs = 0; gCount = true;
    for (int i = 0; i < 10; ++i) eng.audioCallback(L.data(), R.data(), 512, in.data());
    gCount = false;
    CHECK(gAllocs.load() == 0, "%ld allocations during song swap", gAllocs.load());
    eng.collectGarbage();
    RecordedEvent rec[256];
    int got = eng.pollRecorded(rec, 256);
    CHECK(got > 0, "live notes were recorded as MIDI (%d)", got);
}

TEST(audio_recording_and_capture_alignment) {
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    eng.setStreamRunning(true);
    eng.setMasterParam(MP_TEMPO, 120.f);
    Song s = makeSong({});
    auto bytes = s.serialize();
    std::string err;
    eng.commitSong(bytes.data(), bytes.size(), &err);
    std::string path = "/tmp/nigun_rec_test.wav";
    std::vector<float> L(480), R(480), in(480);
    // Recording armed at tick 960 (half a second at 120 BPM): earlier input must not be captured.
    std::thread pump;
    CHECK(eng.startRecording(path, 960.0), "start");
    eng.play(0, 0);
    int64_t frame = 0;
    for (int c = 0; c < 300; ++c) {   // 3 s
        for (int i = 0; i < 480; ++i, ++frame) in[i] = (float)(frame % 1000) / 1000.f;   // ramp encodes the frame
        eng.audioCallback(L.data(), R.data(), 480, in.data());
    }
    // stopRecording waits for callbacks; drive them from another thread
    std::atomic<bool> go{true};
    pump = std::thread([&] { while (go) { eng.audioCallback(L.data(), R.data(), 480, in.data()); std::this_thread::sleep_for(std::chrono::microseconds(200)); } });
    auto res = eng.stopRecording();
    go = false; pump.join();
    SampleBuffer b; std::string e2;
    CHECK(readWav(path, b, &e2), "%s", e2.c_str());
    const int64_t startFrame = (int64_t)(960 * spt(120));   // 24000
    CHECK(res.frames >= 3 * kSampleRate - startFrame - 1, "captured %lld frames", (long long)res.frames);
    CHECK(b.frames == res.frames, "file frames %lld vs %lld", (long long)b.frames, (long long)res.frames);
    if (b.frames > 10) CHECK(std::fabs(b.left[0] - (float)(startFrame % 1000) / 1000.f) < 1e-3f, "first captured frame is frame %d (value %.4f)", (int)startFrame, b.left[0]);
    // an interrupted recording can be repaired
    { FILE* f = fopen(path.c_str(), "rb+"); fseek(f, 4, SEEK_SET); uint32_t z = 0; fwrite(&z, 4, 1, f); fseek(f, 40, SEEK_SET); fwrite(&z, 4, 1, f); fclose(f); }
    CHECK(repairWav(path) == res.frames, "repair restores frame count");
}

TEST(latency_calibration_measures_roundtrip) {
    for (int delay : {431, 1500, 3870}) {
        auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
        eng.setStreamRunning(true);
        eng.startLatencyCalibration();
        std::vector<float> L(192), R(192), in(192);
        std::vector<float> history(delay + 192 * 2, 0.f);   // simulated acoustic path
        std::vector<float> out;
        Rng rng(1);
        for (int c = 0; c < 6 * kSampleRate / 192 && eng.latencyCalibrationResult() == -1; ++c) {
            for (int i = 0; i < 192; ++i) {
                size_t idx = out.size() + i;
                in[i] = (idx >= (size_t)delay && idx - delay < out.size() ? 0.3f * out[idx - delay] : 0.f) + 0.002f * rng.bi();
            }
            eng.audioCallback(L.data(), R.data(), 192, in.data());
            out.insert(out.end(), L.begin(), L.end());
        }
        int r = eng.latencyCalibrationResult();
        CHECK(std::abs(r - delay) <= 24, "simulated %d frames, measured %d", delay, r);
    }
}

TEST(offline_export_length_and_wav) {
    ParamStore ps; SamplePool pool;
    ps.master[MP_TEMPO].store(90.f);
    setDefaults(ps, 0, KIND_PIANO);
    Song s = makeSong({noteTrack(0, KIND_PIANO, {{0, 960, 60, 0.8f}, {960, 960, 64, 0.8f}})});
    OfflineRequest r; r.song = &s; r.params = &ps; r.pool = &pool; r.startTick = 0; r.endTick = 3840 * 2; r.tailSeconds = 1.f;
    int64_t frames = 0;
    std::string path = "/tmp/nigun_export_test.wav";
    CHECK(renderOfflineToWav(r, path, 24, &frames), "export");
    int64_t want = (int64_t)std::ceil(3840 * 2 * spt(90)) + kSampleRate;
    CHECK(frames == want, "frames %lld want %lld (%.3f s)", (long long)frames, (long long)want, want / 48000.0);
    SampleBuffer b; std::string err;
    CHECK(readWav(path, b, &err), "%s", err.c_str());
    CHECK(b.frames == want, "read back %lld frames", (long long)b.frames);
    CHECK(peak(b.left) > 0.01f, "export audible");
    // stem export: solo slot 0 of a two-track song excludes track 1
    setDefaults(ps, 1, KIND_ORGAN);
    Song s2 = makeSong({noteTrack(0, KIND_PIANO, {{0, 960, 60, 0.8f}}), noteTrack(1, KIND_ORGAN, {{0, 960, 67, 0.8f}})});
    auto stem = offline(s2, ps, pool, 960, 0.f, 0);
    CHECK(goertzel(stem.L, midiToHz(67), 2000, 20000) < 0.1 * goertzel(stem.L, midiToHz(60), 2000, 20000), "stem isolates its track");
    // 16-bit and float round trips
    for (int bits : {16, 24, 32}) {
        SampleBuffer src; src.frames = 1000; src.left.resize(1000); src.right.resize(1000);
        for (int i = 0; i < 1000; ++i) { src.left[i] = std::sin(i * 0.05f) * 0.7f; src.right[i] = -src.left[i]; }
        CHECK(writeWav("/tmp/nigun_bits.wav", src, bits), "write %d", bits);
        SampleBuffer back; readWav("/tmp/nigun_bits.wav", back, &err);
        float maxErr = 0; for (int i = 0; i < 1000; ++i) maxErr = std::max(maxErr, std::fabs(back.right[i] - src.right[i]));
        CHECK(back.frames == 1000 && maxErr < (bits == 16 ? 1e-4f : 1e-6f), "%d-bit round trip err %g", bits, maxErr);
    }
}

TEST(metronome_and_count_in_are_not_exported) {
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    eng.setStreamRunning(true);
    Song s = makeSong({});
    auto bytes = s.serialize(); std::string err;
    eng.commitSong(bytes.data(), bytes.size(), &err);
    eng.play(0, 1);   // one bar count-in, metronome off: count-in still clicks
    std::vector<float> L(480), R(480), all;
    for (int c = 0; c < 400; ++c) { eng.audioCallback(L.data(), R.data(), 480, nullptr); all.insert(all.end(), L.begin(), L.end()); }
    int clicks = 0; int quiet = 99999;
    for (float x : all) { if (std::fabs(x) > 0.05f) { if (quiet > 4000) ++clicks; quiet = 0; } else ++quiet; }
    CHECK(clicks == 4, "count-in clicked %d times (want 4)", clicks);
    CHECK(eng.positionTick() > 0, "transport reached the song after count-in (%.1f)", eng.positionTick());
    ParamStore ps; SamplePool pool; ps.master[MP_METRONOME_ON].store(1.f);
    auto r = offline(s, ps, pool, 3840, 0.f);
    CHECK(peak(r.L) < 1e-6f, "metronome absent from export (%.5f)", peak(r.L));
}

TEST(noise_reduction_and_pitch_tools) {
    SampleBuffer b; b.frames = kSampleRate * 2; b.left.resize(b.frames); b.right.resize(b.frames);
    Rng rng(11);
    for (int64_t i = 0; i < b.frames; ++i) {
        float tone = i > kSampleRate / 2 ? 0.4f * std::sin(kTwoPi * 440.f * i / kSampleRate) : 0.f;
        b.left[i] = b.right[i] = tone + 0.03f * rng.bi();
    }
    SampleBuffer d = reduceNoise(b, 0.8f);
    double noiseBefore = rms(b.left, 1000, 20000), noiseAfter = rms(d.left, 1000, 20000);
    double toneBefore = goertzel(b.left, 440, 40000, 90000), toneAfter = goertzel(d.left, 440, 40000, 90000);
    CHECK(db(noiseAfter / noiseBefore) < -10, "noise floor %.1f dB", db(noiseAfter / noiseBefore));
    CHECK(std::fabs(db(toneAfter / toneBefore)) < 1.5, "tone kept (%.2f dB)", db(toneAfter / toneBefore));
    // YIN
    std::vector<float> x(4096);
    for (int i = 0; i < 4096; ++i) x[i] = std::sin(kTwoPi * 196.f * i / kSampleRate) + 0.3f * std::sin(kTwoPi * 392.f * i / kSampleRate);
    CHECK(std::fabs(detectPitchYin(x.data(), 4096) - 196.f) < 1.f, "YIN %.2f", detectPitchYin(x.data(), 4096));
    // correction pulls a slightly sharp A (452 Hz) toward 440 in C major
    SampleBuffer v; v.frames = kSampleRate * 2; v.left.resize(v.frames); v.right.resize(v.frames);
    for (int64_t i = 0; i < v.frames; ++i) v.left[i] = v.right[i] = 0.5f * std::sin(kTwoPi * 452.f * i / kSampleRate);
    int major = (1 << 0) | (1 << 2) | (1 << 4) | (1 << 5) | (1 << 7) | (1 << 9) | (1 << 11);
    SampleBuffer c = correctPitch(v, 0, major, 1.f, 20.f);
    float after = detectPitchYin(&c.left[kSampleRate], 4096);
    CHECK(std::fabs(after - 440.f) < 3.f, "corrected to %.1f Hz", after);
    SampleBuffer off = correctPitch(v, 0, major, 0.f, 20.f);
    CHECK(std::fabs(detectPitchYin(&off.left[kSampleRate], 4096) - 452.f) < 2.f, "strength 0 leaves pitch");
    // slices find the onsets of three hits
    SampleBuffer hits; hits.frames = kSampleRate * 3; hits.left.assign(hits.frames, 0.f); hits.right = hits.left;
    for (int h = 0; h < 3; ++h) for (int i = 0; i < 6000; ++i) hits.left[h * kSampleRate + i] = std::exp(-i / 1500.f) * std::sin(i * 0.2f);
    hits.right = hits.left;
    auto sl = detectSlices(hits, 8);
    CHECK(sl.size() == 3, "found %zu slices", sl.size());
    if (sl.size() == 3) CHECK(std::fabs(sl[1] - 1 / 3.f) < 0.01f && std::fabs(sl[2] - 2 / 3.f) < 0.01f, "slice positions %.3f %.3f", sl[1], sl[2]);
}

TEST(polyphony_cpu_budget) {
    // Throughput check: 16 tracks, 12 notes each, all insert FX. Reports the real-time factor.
    ParamStore ps; SamplePool pool;
    std::vector<TrackData> tracks;
    for (int s = 0; s < 16; ++s) {
        setDefaults(ps, s, s % 6 == 5 ? KIND_ANALOG : s % 6);
        ps.track[s][TP_UNISON].store(5.f);
        for (int fx : {TP_EQ_ON, TP_COMP_ON, TP_SAT_ON, TP_CHO_ON, TP_DLY_ON, TP_REV_ON}) ps.track[s][fx].store(1.f);
        std::vector<std::tuple<int64_t, int64_t, int, float>> notes;
        for (int k = 0; k < 12; ++k) notes.push_back({0, 3840 * 4, 40 + k * 3, 0.7f});
        tracks.push_back(noteTrack(s, s % 6, notes));
    }
    Song s = makeSong(tracks);
    auto t0 = std::chrono::steady_clock::now();
    auto r = offline(s, ps, pool, 3840 * 2, 0.f);
    double secs = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
    double audio = r.L.size() / (double)kSampleRate;
    std::printf("    16 tracks x 12 voices + 6 FX each: %.2f s of audio in %.2f s (%.1fx real time, host CPU)\n", audio, secs, audio / secs);
    CHECK(audio / secs > 1.0, "renders faster than real time on the host");
}

// ---------------------------------------------------------------- physical models
// Representative settings per new kind (the knobs at 0.5 are already playable; these make each
// test cover the model's main variant).
static void modelSetup(ParamStore& ps, int slot, int kind, int variant) {
    setDefaults(ps, slot, kind);
    auto set = [&](int id, float v) { ps.track[slot][id].store(v); };
    set(TP_CUTOFF, 18000.f);
    switch (kind) {
        case KIND_BOWED: set(TP_AMP_A, 0.08f); set(TP_AMP_S, 1.f); set(TP_AMP_R, 0.2f); set(TP_K4, variant / 4.f); break;
        case KIND_REED: set(TP_AMP_A, 0.03f); set(TP_AMP_S, 1.f); set(TP_AMP_R, 0.1f); set(TP_K1, variant / 3.f); break;
        case KIND_FLUTE: set(TP_AMP_A, 0.06f); set(TP_AMP_S, 1.f); set(TP_AMP_R, 0.1f); set(TP_K6, 0.f); break;
        case KIND_BRASS: set(TP_AMP_A, 0.03f); set(TP_AMP_S, 1.f); set(TP_AMP_R, 0.1f); set(TP_K6, 0.f); break;
        case KIND_HAMMERED: set(TP_K8, variant / 2.f); break;
        case KIND_LUTE: set(TP_K1, variant / 5.f); break;
        // pitch tests without the 16' ranks (they sound an octave down, by design)
        case KIND_PIPE: set(TP_AMP_A, 0.01f); set(TP_AMP_S, 1.f); set(TP_AMP_R, 0.1f); set(TP_K1, 0.f); break;
        case KIND_COMBO: set(TP_AMP_A, 0.003f); set(TP_AMP_S, 1.f); set(TP_K9, 0.f); set(TP_K1, 0.f); set(TP_K7, 0.f); break;
        case KIND_FREEREED: set(TP_AMP_A, 0.04f); set(TP_AMP_S, 1.f); set(TP_K1, 0.f); set(TP_K6, 0.25f); break;
        default: break;
    }
}
static const int kNewKinds[] = {KIND_BOWED, KIND_REED, KIND_FLUTE, KIND_BRASS, KIND_HAMMERED, KIND_LUTE, KIND_PIPE, KIND_COMBO, KIND_FREEREED};
static int variants(int kind) {
    switch (kind) { case KIND_BOWED: return 5; case KIND_REED: return 4; case KIND_HAMMERED: return 3; case KIND_LUTE: return 6; default: return 1; }
}
static const char* kindName(int k) {
    static const char* n[] = {"analog", "fm", "pluck", "organ", "piano", "formant", "drums", "sampler", "bowed", "reed", "flute",
                              "brass", "hammered", "lute", "pipe", "combo", "freereed", "sampled"};
    return k >= 0 && k < KIND_COUNT ? n[k] : "?";
}
// median of YIN estimates over a window of frames
static float medianPitch(const std::vector<float>& x, size_t from, size_t to) {
    std::vector<float> v;
    for (size_t f = from; f + 4096 < std::min(to, x.size()); f += 2048) { float hz = detectPitchYin(&x[f], 4096, 0.25f); if (hz > 0) v.push_back(hz); }
    if (v.empty()) return 0.f;
    std::sort(v.begin(), v.end());
    return v[v.size() / 2];
}

TEST(physical_models_play_in_tune) {
    // Every new model and variant: audible, and its pitch within a few cents of the note for low,
    // middle and high notes, plus maqam Rast's quarter-flat E (-50 cents).
    for (int kind : kNewKinds)
        for (int var = 0; var < variants(kind); ++var)
            for (int note : {50, 57, 64, 69, 76}) {
                ParamStore ps; SamplePool pool;
                modelSetup(ps, 0, kind, var);
                Song s = makeSong({noteTrack(0, kind, {{0, 1920, note, 0.8f}})});
                s.tuningCents[4] = -50.f; s.tuningCents[11] = -50.f;
                auto r = offline(s, ps, pool, 1920, 0.f);
                float hz = medianPitch(r.L, 7200, 40000);
                float want = midiToHz((float)note + (note % 12 == 4 || note % 12 == 11 ? -0.5f : 0.f));
                float cents = hz > 0 ? 1200.f * std::log2(hz / want) : 9999.f;
                const bool struck = kind == KIND_HAMMERED || kind == KIND_LUTE;
                double lvl = struck ? rms(r.L, 960, 9600) : rms(r.L, 4800, 40000);
                std::printf("    %-8s v%d note %d: %.2f Hz (want %.2f, %+.2f c)  rms %.3f\n", kindName(kind), var, note, hz, want, cents, lvl);
                CHECK(lvl > 0.01 && lvl < 0.5, "%s v%d note %d level %.4f", kindName(kind), var, note, lvl);
                CHECK(std::fabs(cents) < 5.f, "%s v%d note %d is %+.1f cents off", kindName(kind), var, note, cents);
            }
}

TEST(models_follow_bend_and_trill) {
    // Live pitch bend (+2 semitones) and a trill must move the resonator itself for every melodic
    // model, including the Karplus-Strong pluck and the lutes (oud slides, qanun trills).
    for (int kind : {KIND_PIANO, KIND_PLUCK, KIND_BOWED, KIND_REED, KIND_FLUTE, KIND_BRASS, KIND_HAMMERED, KIND_LUTE, KIND_PIPE, KIND_COMBO, KIND_FREEREED}) {
        ParamStore ps; SamplePool pool;
        if (kind >= KIND_BOWED) modelSetup(ps, 0, kind); else { setDefaults(ps, 0, kind); ps.track[0][TP_K4].store(0.9f); if (kind == KIND_PIANO) ps.track[0][TP_K2].store(1.f); }
        if (kind == KIND_HAMMERED || kind == KIND_LUTE) ps.track[0][TP_K4].store(1.f);
        auto ren = std::make_unique<Renderer>(&ps, &pool, true);
        ren->ensureTrack(0);
        Song s = makeSong({});
        ren->setSong(&s);
        ren->handleLive({LiveEvent::NoteOn, 0, 57, 0.9f});
        std::vector<float> L(kSampleRate), R(kSampleRate);
        ren->process(L.data(), R.data(), 9600);
        float before = detectPitchYin(&L[4800], 4096, 0.25f);
        ren->handleLive({LiveEvent::Bend, 0, 0, 2.f});
        ren->process(L.data(), R.data(), 9600);
        float after = detectPitchYin(&L[4800], 4096, 0.25f);
        float cents = 1200.f * std::log2(std::max(after, 1.f) / std::max(before, 1.f));
        std::printf("    %-8s A3 %.1f Hz -> bend +2: %.1f Hz (%+.0f cents)\n", kindName(kind), before, after, cents);
        CHECK(std::fabs(before - 220.f) < 2.f, "%s plays A3 before the bend (%.1f)", kindName(kind), before);
        CHECK(std::fabs(cents - 200.f) < 8.f, "%s follows the bend (%+.0f cents)", kindName(kind), cents);
        // trill: whole tone up and back, the pitch alternates
        ren->handleLive({LiveEvent::Bend, 0, 0, 0.f});
        ren->handleLive({LiveEvent::Trill, 0, 0, 2.f});
        std::vector<float> T(kSampleRate), TR(kSampleRate);
        ren->process(T.data(), TR.data(), kSampleRate / 2);
        int lo = 0, hi = 0;
        for (int f = 0; f + 2048 < kSampleRate / 2; f += 600) {
            float hz = detectPitchYin(&T[f], 1536, 0.3f);
            if (std::fabs(hz - 220.f) < 6.f) ++lo;
            if (std::fabs(hz - 246.94f) < 7.f) ++hi;
        }
        CHECK(lo >= 3 && hi >= 3, "%s trills (A frames %d, B frames %d)", kindName(kind), lo, hi);
    }
}

TEST(rotary_speaker_modulates_and_accelerates) {
    // A steady organ tone through the rotary: slow and fast give amplitude modulation at the rotor
    // speeds, the stereo channels differ, and switching to fast takes time (rotor inertia).
    ParamStore ps; SamplePool pool;
    setDefaults(ps, 0, KIND_ORGAN);
    for (int k = 0; k < 9; ++k) ps.track[0][TP_K1 + k].store(k == 5 ? 1.f : 0.f);   // a 2' sine: through the horn
    ps.track[0][TP_NOISE_LEVEL].store(0.f); ps.track[0][TP_OSC2_LEVEL].store(0.f);
    ps.track[0][TP_ROT_ON].store(1.f);
    auto ren = std::make_unique<Renderer>(&ps, &pool, true);
    ren->ensureTrack(0);
    Song s = makeSong({});
    ren->setSong(&s);
    ren->handleLive({LiveEvent::NoteOn, 0, 69, 0.9f});
    auto modRate = [](const std::vector<float>& x) {
        // envelope (10 ms RMS) then count mean crossings over the window
        std::vector<double> env;
        for (size_t i = 0; i + 480 <= x.size(); i += 480) env.push_back(rms(x, i, i + 480));
        double mean = 0; for (double e : env) mean += e; mean /= env.size();
        int cross = 0; for (size_t i = 1; i < env.size(); ++i) if ((env[i - 1] - mean) * (env[i] - mean) < 0) ++cross;
        double depth = 0; for (double e : env) depth = std::max(depth, std::fabs(e - mean) / mean);
        return std::make_pair(cross / 2.0 / (env.size() * 0.01), depth);
    };
    std::vector<float> L(3 * kSampleRate), R(3 * kSampleRate);
    ren->process(L.data(), R.data(), 3 * kSampleRate);
    auto [slowHz, slowDepth] = modRate(L);
    ps.track[0][TP_ROT_FAST].store(1.f);
    std::vector<float> L2(kSampleRate / 4), R2(kSampleRate / 4);
    ren->process(L2.data(), R2.data(), kSampleRate / 4);
    auto [spinUpHz, d1] = modRate(L2);
    std::vector<float> L3(3 * kSampleRate), R3(3 * kSampleRate);
    ren->process(L3.data(), R3.data(), 3 * kSampleRate);
    auto [fastHz, fastDepth] = modRate(L3);
    double diff = 0; for (size_t i = 0; i < L3.size(); ++i) diff += std::fabs(L3[i] - R3[i]);
    std::printf("    rotary: slow %.2f Hz (depth %.2f), first 250 ms after 'fast' %.2f Hz, fast %.2f Hz (depth %.2f)\n",
                slowHz, slowDepth, spinUpHz, fastHz, fastDepth);
    CHECK(slowHz > 0.4 && slowHz < 1.4 && slowDepth > 0.1, "slow rotor %.2f Hz depth %.2f", slowHz, slowDepth);
    CHECK(fastHz > 5.5 && fastHz < 8.5, "fast rotor %.2f Hz", fastHz);
    CHECK(spinUpHz < fastHz * 0.85, "the horn accelerates (%.2f Hz right after the switch)", spinUpHz);
    CHECK(diff / L3.size() > 1e-3, "left and right microphones differ");
}

TEST(organ_click_leakage_and_single_trigger_percussion) {
    ParamStore ps; SamplePool pool;
    setDefaults(ps, 0, KIND_ORGAN);
    for (int k = 0; k < 9; ++k) ps.track[0][TP_K1 + k].store(k == 2 ? 1.f : 0.f);
    ps.track[0][TP_NOISE_LEVEL].store(0.f); ps.track[0][TP_OSC2_LEVEL].store(1.f);
    // percussion sounds on the first key, not on a key pressed while another is held
    Song a = makeSong({noteTrack(0, KIND_ORGAN, {{0, 1920, 60, 0.8f}})});
    Song b = makeSong({noteTrack(0, KIND_ORGAN, {{0, 3840, 48, 0.8f}, {960, 960, 60, 0.8f}})});
    auto ra = offline(a, ps, pool, 1920, 0.f), rb = offline(b, ps, pool, 1920, 0.f);
    size_t at = (size_t)(960 * spt(120));
    double p1 = goertzel(ra.L, 3 * 261.63f, 0, 4800), p2 = goertzel(rb.L, 3 * 261.63f, at, at + 4800);
    std::printf("    percussion 3rd harmonic: first key %.4f, legato key %.4f\n", p1, p2);
    CHECK(p1 > 4 * p2, "single-trigger percussion (%.4f vs %.4f)", p1, p2);
    // key click adds a broadband burst at the start
    ps.track[0][TP_OSC2_LEVEL].store(0.f);
    auto quiet = offline(a, ps, pool, 1920, 0.f);
    ps.track[0][TP_NOISE_LEVEL].store(1.f);
    auto click = offline(a, ps, pool, 1920, 0.f);
    auto hf = [](const std::vector<float>& x) { double e = 0; for (size_t i = 1; i < 480; ++i) e += (x[i] - x[i - 1]) * (x[i] - x[i - 1]); return std::sqrt(e / 480); };
    double hfQ = hf(quiet.L), hfC = hf(click.L);
    std::printf("    key click: high-frequency energy in the first 10 ms %.5f (click 0) vs %.5f (click 1)\n", hfQ, hfC);
    CHECK(hfC > 3 * hfQ, "key click adds high-frequency energy (%.5f vs %.5f)", hfC, hfQ);
    // leakage: undrawn wheels bleed in
    ps.track[0][TP_NOISE_LEVEL].store(0.f); ps.track[0][TP_SUB_LEVEL].store(1.f);
    auto leak = offline(a, ps, pool, 1920, 0.f);
    double l0 = goertzel(quiet.L, 4 * 261.63f, 9600, 30000), l1 = goertzel(leak.L, 4 * 261.63f, 9600, 30000);
    CHECK(l1 > 3 * l0, "leakage adds the undrawn 4' wheel (%.5f vs %.5f)", l1, l0);
}

TEST(per_kind_cpu_cost) {
    // 12 sustained voices of one kind on one track, no effects: real-time factor per kind on this
    // host. The physical models must stay in the same range as the existing engines.
    std::map<int, double> rt;
    for (int kind = 0; kind < KIND_COUNT; ++kind) {
        if (kind == KIND_SAMPLER) continue;
        ParamStore ps; SamplePool pool;
        if (kind >= KIND_BOWED) modelSetup(ps, 0, kind); else setDefaults(ps, 0, kind);
        if (kind == KIND_ANALOG) ps.track[0][TP_UNISON].store(3.f);
        if (kind == KIND_HAMMERED || kind == KIND_LUTE || kind == KIND_PLUCK) ps.track[0][TP_K4].store(1.f);
        if (kind == KIND_SAMPLED) {   // a looped synthetic recording, so the voices sustain
            if (!SampleSetBank::instance().get(27)) SampleSetBank::instance().install(27, sineSet(1, 3.f, false));
            ps.track[0][TP_SMP_SET].store(27.f); ps.track[0][TP_AMP_S].store(1.f); ps.track[0][TP_K3].store(0.3f);
        }
        std::vector<std::tuple<int64_t, int64_t, int, float>> notes;
        for (int k = 0; k < 12; ++k) notes.push_back({0, 3840 * 4, (kind == KIND_DRUMS ? 84 : 45) + k * 2, 0.7f});
        Song s = makeSong({noteTrack(0, kind, notes)});
        auto t0 = std::chrono::steady_clock::now();
        auto r = offline(s, ps, pool, 3840 * 2, 0.f);
        double secs = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
        rt[kind] = r.L.size() / (double)kSampleRate / secs;
        std::printf("    %-8s 12 voices: %6.1fx real time (%.1f us per voice-second)\n", kindName(kind), rt[kind],
                    secs / (r.L.size() / (double)kSampleRate) / 12.0 * 1e6);
        CHECK(rt[kind] > 8.0, "%s 12 voices render at %.1fx real time", kindName(kind), rt[kind]);
    }
}

TEST(models_stay_stable_under_random_settings) {
    // Fuzz: random knobs, notes, velocities, bends and envelope times on every new model. Output
    // must stay finite and bounded (coupled strings and self-oscillating loops must never blow up).
    Rng rng(99);
    int worstKind = -1; float worst = 0.f;
    for (int kind : kNewKinds)
        for (int trial = 0; trial < 16; ++trial) {
            ParamStore ps; SamplePool pool;
            setDefaults(ps, 0, kind);
            for (int k = 0; k < 9; ++k) ps.track[0][TP_K1 + k].store(rng.uni());
            ps.track[0][TP_AMP_A].store(0.001f + rng.uni() * 0.3f);
            ps.track[0][TP_AMP_R].store(0.01f + rng.uni() * 1.f);
            ps.track[0][TP_CUTOFF].store(rng.uni() < 0.5f ? 18000.f : 300.f + rng.uni() * 8000.f);
            ps.track[0][TP_OSC1_OCT].store((float)((int)(rng.uni() * 3) - 1));
            ps.track[0][TP_MONO].store(rng.uni() < 0.3f ? 1.f : 0.f);
            ps.track[0][TP_GLIDE].store(rng.uni() * 0.2f);
            std::vector<std::tuple<int64_t, int64_t, int, float>> notes;
            for (int k = 0; k < 6; ++k) notes.push_back({k * 600, 400 + (int)(rng.uni() * 2000), 28 + (int)(rng.uni() * 70), 0.05f + 0.95f * rng.uni()});
            TrackData t = noteTrack(0, kind, notes);
            t.lanes.push_back({TP_K1 + (int)(rng.uni() * 9), {{0, rng.uni()}, {3840, rng.uni()}}});
            Song s = makeSong({t});
            auto r = offline(s, ps, pool, 5760, 2.f);
            bool finite = true; float pk = 0.f;
            for (float x : r.L) { if (!std::isfinite(x)) finite = false; pk = std::max(pk, std::fabs(x)); }
            if (pk > worst) { worst = pk; worstKind = kind; }
            CHECK(finite, "%s trial %d produced NaN/inf", kindName(kind), trial);
            CHECK(pk < 3.f, "%s trial %d peak %.2f", kindName(kind), trial, pk);
        }
    std::printf("    loudest random setting: %s peak %.2f\n", kindName(worstKind), worst);
}

#include "arranger_tests.inc"
#include "oriental_tests.inc"

// ---------------------------------------------------------------- multisample instrument (SampleSet.h)
static const char* kAssets = FIXTURE_DIR "/../../app/src/main/assets";
#include "percussion_tests.inc"

// Frequency by linear-interpolated rising zero crossings over a window (sub-cent on clean tones).
static double zeroCrossHz(const std::vector<float>& x, size_t a, size_t b) {
    double first = -1, last = -1; int count = 0;
    for (size_t i = a + 1; i < b && i < x.size(); ++i)
        if (x[i - 1] <= 0.f && x[i] > 0.f) {
            double t = (double)(i - 1) + (double)(-x[i - 1]) / (double)(x[i] - x[i - 1]);
            if (first < 0) first = t; else ++count;
            last = t;
        }
    return count > 0 ? (double)count * kSampleRate / (last - first) : 0.0;
}

// A synthetic pack: one looped sine per velocity layer. Layer k has frequency freq * (k + 1) so a
// test can tell which layer sounded. 375 Hz has an integer period (128 frames): the loop is exact.
static SampleSet* sineSet(int layers, float seconds, bool oneShot) {
    auto* set = new SampleSet();
    const float freq = 375.f;
    for (int k = 0; k < layers; ++k) {
        SampleData d;
        d.channels = 1; d.frames = (int64_t)(seconds * kSampleRate);
        d.pcm.resize((size_t)d.frames);
        for (int64_t i = 0; i < d.frames; ++i) d.pcm[(size_t)i] = (int16_t)std::lround(16000.0 * std::sin(2 * M_PI * freq * (k + 1) * i / kSampleRate));
        if (!oneShot) { d.loopStart = 128 * 100; d.loopEnd = d.frames - (d.frames % 128) - 128 * 10; }
        set->samples.push_back(std::move(d));
        SampleZone z;
        z.loKey = 0; z.hiKey = 127; z.root = 66; z.tuneCents = (float)(1200.0 * std::log2(375.0 / 369.9944227));
        z.loVel = (uint8_t)(k * 128 / layers); z.hiVel = (uint8_t)((k + 1) * 128 / layers - 1);
        z.sample = (uint32_t)k; z.velGainLo = 0.5f; z.flags = oneShot ? ZONE_ONESHOT : 0;
        if (k > 0) { z.root = 66 + 12 * k; }   // layer k is an octave(s) up: same played pitch class, different octave
        set->zones.push_back(z);
    }
    return set;
}
static void sampledSetup(ParamStore& ps, int slot, int setId) {
    setDefaults(ps, slot, KIND_SAMPLED);
    ps.track[slot][TP_SMP_SET].store((float)setId);
    ps.track[slot][TP_AMP_A].store(0.001f); ps.track[slot][TP_AMP_S].store(1.f); ps.track[slot][TP_AMP_R].store(0.3f);
    ps.track[slot][TP_CUTOFF].store(18000.f);
    ps.track[slot][TP_K1].store(0.f); ps.track[slot][TP_K2].store(0.f); ps.track[slot][TP_K3].store(0.f); ps.track[slot][TP_K4].store(0.f);
}

TEST(sampled_pitch_is_exact_with_quarter_tones) {
    SampleSetBank::instance().install(30, sineSet(1, 3.f, false));
    // equal-tempered notes over three octaves, maqam Rast quarter tones, a bend and an octave transposition
    struct Case { int note; float tuneE; float bend; double want; };
    std::vector<Case> cases;
    for (int n : {45, 57, 60, 64, 66, 69, 72, 78, 84}) cases.push_back({n, 0.f, 0.f, 440.0 * std::pow(2.0, (n - 69) / 12.0)});
    cases.push_back({64, -50.f, 0.f, 329.6275569 * std::pow(2.0, -50.0 / 1200.0)});
    cases.push_back({76, -50.f, 0.f, 659.2551138 * std::pow(2.0, -50.0 / 1200.0)});
    cases.push_back({69, 0.f, 0.5f, 440.0 * std::pow(2.0, 0.5 / 12.0)});
    double worst = 0;
    for (auto& c : cases) {
        ParamStore ps; SamplePool pool;
        sampledSetup(ps, 0, 30);
        Engine* none = nullptr; (void)none;
        TrackData t = noteTrack(0, KIND_SAMPLED, {{0, 3840, c.note, 0.9f}});
        Song s = makeSong({t});
        s.tuningCents[4] = c.tuneE; s.tuningCents[11] = c.tuneE;
        std::vector<float> L, R;
        if (c.bend != 0.f) {
            // live bend through a real-time renderer
            Renderer ren(&ps, &pool, false);
            ren.ensureTrack(0); ren.setSong(&s);
            ren.handleLive({LiveEvent::Bend, 0, 0, c.bend});
            ren.play(0, 0);
            L.resize(kSampleRate); R.resize(kSampleRate);
            ren.process(L.data(), R.data(), kSampleRate);
        } else {
            auto r = offline(s, ps, pool, 3840, 0.f); L = r.L;
        }
        double hz = zeroCrossHz(L, 4800, 4800 + 24000);
        double err = 1200.0 * std::log2(hz / c.want);
        worst = std::max(worst, std::fabs(err));
        std::printf("    note %d (E %+.0f c, bend %+.1f): %.3f Hz, want %.3f (%+.3f cents)\n", c.note, c.tuneE, c.bend, hz, c.want, err);
        CHECK(std::fabs(err) < 1.0, "note %d: %.3f Hz, want %.3f (%.2f cents)", c.note, hz, c.want, err);
    }
    std::printf("    worst pitch error %.3f cents\n", worst);
}

TEST(sampled_velocity_layers_and_release) {
    SampleSetBank::instance().install(29, sineSet(2, 3.f, false));
    // layer 0 (vel 0..63) is the 375 Hz sine, layer 1 (64..127) the 750 Hz one rooted an octave up:
    // a note played softly and loudly has the same pitch but comes from different recordings.
    for (float vel : {0.3f, 0.9f}) {
        ParamStore ps; SamplePool pool;
        sampledSetup(ps, 0, 29);
        Song s = makeSong({noteTrack(0, KIND_SAMPLED, {{0, 1920, 66, vel}})});
        auto r = offline(s, ps, pool, 1920, 0.f);
        double hz = zeroCrossHz(r.L, 4800, 4800 + 9600);
        CHECK(std::fabs(1200 * std::log2(hz / 369.994)) < 1.0, "vel %.1f pitch %.2f", vel, hz);
        // which sample played: the loud layer's sample is rooted at 78 and plays at half speed
        const SampleSet* set = SampleSetBank::instance().get(29);
        const SampleZone* z = set->find(66, (int)(vel * 127 + 0.5f), 0);
        CHECK(z && z->sample == (vel < 0.5f ? 0u : 1u), "vel %.1f picks layer %u", vel, z ? z->sample : 99);
    }
    // velocity inside a layer scales the level smoothly (velGainLo .. 1)
    {
        ParamStore ps; SamplePool pool;
        sampledSetup(ps, 0, 29);
        ps.track[0][TP_VEL_SENS].store(1.f);
        // (velocity 72: just above the automatic crossfade with the layer below, which spans 56..71)
        Song a = makeSong({noteTrack(0, KIND_SAMPLED, {{0, 960, 66, 72.f / 127.f}})});
        Song b = makeSong({noteTrack(0, KIND_SAMPLED, {{0, 960, 66, 1.f}})});
        auto ra = offline(a, ps, pool, 960, 0.f), rb = offline(b, ps, pool, 960, 0.f);
        double d = db(rms(rb.L, 4800, 14400) / rms(ra.L, 4800, 14400));
        // the recorded layer's own curve, plus half the engine's velocity law on top (round 5:
        // velocityGain(vel, 0.5 x VEL_SENS), 16 dB x VEL_SENS from velocity 0 to 1)
        const double want = -db(0.5 + 0.5 * 8.0 / 63.0) + 16.0 * (1.0 - 72.0 / 127.0);
        std::printf("    velocity 72 vs 127 inside the loud layer: %+.2f dB (velGainLo 0.5 curve + half the velocity law: %.2f dB)\n", d, want);
        CHECK(std::fabs(d - want) < 0.5, "layer velocity span %.2f dB, want %.2f", d, want);
    }
    // release: note-off fades with AMP_R; a looped sample sustains while held
    {
        ParamStore ps; SamplePool pool;
        sampledSetup(ps, 0, 30);
        ps.track[0][TP_AMP_R].store(0.2f);
        Song s = makeSong({noteTrack(0, KIND_SAMPLED, {{0, 7680, 66, 0.9f}})});   // held 4 s at 120 bpm (past the 3 s sample: loop)
        auto r = offline(s, ps, pool, 7680, 1.f);
        double held = rms(r.L, (size_t)(3.5 * kSampleRate), (size_t)(3.9 * kSampleRate));
        double tail = rms(r.L, (size_t)(4.25 * kSampleRate), (size_t)(4.35 * kSampleRate));
        double gone = rms(r.L, (size_t)(4.8 * kSampleRate), (size_t)(4.9 * kSampleRate));
        std::printf("    held past the sample end (loop): %.1f dB, 0.3 s after release %.1f dB, 0.85 s after %.1f dB\n", db(held), db(tail), db(gone));
        CHECK(held > 0.05, "loop sustains the held note");
        // AMP_R 0.2 s, scaled by key (F#4: 0.89): 4.6 time constants per release time -> about -67 dB at 0.3 s
        CHECK(db(tail / held) < -20 && db(tail / held) > -80, "release fades over AMP_R (%.1f dB)", db(tail / held));
        CHECK(gone < 1e-4, "released voice is silent");
        // no click at the loop seam: the largest sample-to-sample step stays that of the sine itself
        float maxStep = 0.f;
        for (size_t i = 4800; i + 1 < (size_t)(3.9 * kSampleRate); ++i) maxStep = std::max(maxStep, std::fabs(r.L[i + 1] - r.L[i]));
        double sineStep = held * 1.41421356 * 2 * M_PI * 369.994 / kSampleRate;
        CHECK(maxStep < sineStep * 1.3, "loop is seamless (max step %.4f, sine %.4f)", maxStep, sineStep);
    }
    // one-shot zones ignore note-off and the sustain pedal keeps melodic notes
    {
        SampleSetBank::instance().install(28, sineSet(1, 1.f, true));
        ParamStore ps; SamplePool pool;
        sampledSetup(ps, 0, 28);
        Song s = makeSong({noteTrack(0, KIND_SAMPLED, {{0, 96, 66, 0.9f}})});   // 50 ms note
        auto r = offline(s, ps, pool, 96, 1.f);
        CHECK(rms(r.L, (size_t)(0.5 * kSampleRate), (size_t)(0.6 * kSampleRate)) > 0.05, "one-shot plays past its note-off");
    }
}

TEST(sampled_voices_do_not_allocate_and_cost) {
    SampleSetBank& bank = SampleSetBank::instance();
    bank.setDirectory(kAssets);
    const bool piano = bank.loadNow(1), perc = bank.loadNow(3);
    CHECK(piano && perc, "bundled packs load (piano %d, percussion %d)", piano, perc);
    if (!piano || !perc) return;
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    for (int s = 0; s < 3; ++s) for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(s, i, trackParamInfo(i).def);
    eng.setTrackParam(0, TP_KIND, (float)KIND_SAMPLED); eng.setTrackParam(0, TP_SMP_SET, 1.f); eng.setTrackParam(0, TP_K3, 0.4f);
    eng.setTrackParam(1, TP_KIND, (float)KIND_DRUMS); eng.setTrackParam(1, TP_SMP_SET, 3.f);
    eng.setTrackParam(2, TP_KIND, (float)KIND_SAMPLED); eng.setTrackParam(2, TP_SMP_SET, 30.f);
    std::vector<TrackData> tracks;
    std::vector<std::tuple<int64_t, int64_t, int, float>> pn, dn, sn;
    for (int k = 0; k < 64; ++k) { pn.push_back({k * 120, 600, 30 + (k * 7) % 70, 0.3f + 0.01f * k}); dn.push_back({k * 120, 60, 36 + (k * 5) % 78, 0.9f}); sn.push_back({k * 240, 900, 50 + k % 30, 0.7f}); }
    tracks.push_back(noteTrack(0, KIND_SAMPLED, pn)); tracks.push_back(noteTrack(1, KIND_DRUMS, dn)); tracks.push_back(noteTrack(2, KIND_SAMPLED, sn));
    Song s = makeSong(tracks);
    auto bytes = s.serialize();
    std::string err;
    CHECK(eng.commitSong(bytes.data(), bytes.size(), &err), "%s", err.c_str());
    eng.setStreamRunning(true);
    std::vector<float> L(512), R(512);
    eng.setLoop(true, 0, 7680);
    eng.play(0, 0);
    for (int i = 0; i < 20; ++i) eng.audioCallback(L.data(), R.data(), 512, nullptr);
    gAllocs = 0; gCount = true;
    for (int i = 0; i < 1500; ++i) {
        if (i % 13 == 0) eng.live({LiveEvent::NoteOn, 0, (uint8_t)(40 + i % 50), 0.8f});
        if (i % 17 == 0) eng.live({LiveEvent::NoteOff, 0, (uint8_t)(40 + i % 50), 0.f});
        if (i % 50 == 0) eng.live({LiveEvent::Sustain, 0, 0, (i % 100 == 0) ? 1.f : 0.f});
        if (i % 7 == 0) eng.live({LiveEvent::NoteOn, 1, (uint8_t)(36 + i % 78), 0.7f});
        if (i % 300 == 0) eng.live({LiveEvent::Bend, 2, 0, (i % 600 == 0) ? 0.5f : -1.f});
        eng.audioCallback(L.data(), R.data(), 512, nullptr);
    }
    gCount = false;
    CHECK(gAllocs.load() == 0, "%ld allocations in the audio callback with sampled voices", gAllocs.load());
    // CPU per voice: 24 sustained piano voices (offline)
    ParamStore ps; SamplePool pool;
    sampledSetup(ps, 0, 1);
    ps.track[0][TP_K3].store(0.3f);
    std::vector<std::tuple<int64_t, int64_t, int, float>> chord;
    for (int k = 0; k < 24; ++k) chord.push_back({0, 3840, 36 + k * 2, 0.8f});
    Song cs = makeSong({noteTrack(0, KIND_SAMPLED, chord)});
    auto t0 = std::chrono::steady_clock::now();
    auto r = offline(cs, ps, pool, 3840, 0.f);
    double secs = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
    double audio = r.L.size() / (double)kSampleRate;
    double usPerVoiceSec = secs * 1e6 / (audio * 24);
    std::printf("    piano 24 voices: %.1fx real time (%.1f us per voice-second, host CPU); loaded packs use %.1f MB\n",
                audio / secs, usPerVoiceSec, bank.loadedBytes() / 1e6);
    CHECK(usPerVoiceSec < 2000, "a sampled voice costs less than a physical model (%.0f us/voice-s)", usPerVoiceSec);
}

TEST(bundled_sample_packs_play) {
    SampleSetBank& bank = SampleSetBank::instance();
    bank.setDirectory(kAssets);
    for (int id : {1, 2, 3}) {
        auto t0 = std::chrono::steady_clock::now();
        bool ok = bank.loadNow(id);
        double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
        CHECK(ok, "pack %d (%s) loads", id, samplePackAsset(id));
        if (!ok) continue;
        const SampleSet* set = bank.get(id);
        std::printf("    pack %d %s: %zu samples, %zu zones, %.1f MB decoded (load %.0f ms incl. earlier tests)\n", id, samplePackAsset(id),
                    set->samples.size(), set->zones.size(), set->bytes / 1e6, ms);
    }
    // piano and strings: in tune across the range (the packs carry each recording's measured tuning)
    for (int id : {1, 2}) {
        for (int note : (id == 1 ? std::vector<int>{40, 45, 57, 64, 69, 76, 81} : std::vector<int>{40, 52, 60, 64, 69, 76, 81})) {
            ParamStore ps; SamplePool pool;
            sampledSetup(ps, 0, id);
            Song s = makeSong({noteTrack(0, KIND_SAMPLED, {{0, 1920, note, 0.7f}})});
            auto r = offline(s, ps, pool, 1920, 0.f);
            float hz = medianPitch(r.L, (size_t)(0.25 * kSampleRate), (size_t)(0.95 * kSampleRate));
            double want = 440.0 * std::pow(2.0, (note - 69) / 12.0);
            double err = 1200 * std::log2(hz / want);
            std::printf("    pack %d note %d: %.2f Hz (%+.1f cents), peak %.2f\n", id, note, hz, err, peak(r.L));
            CHECK(std::fabs(err) < (id == 1 ? 12 : 20), "pack %d note %d %.1f cents off", id, note, err);
            CHECK(peak(r.L) > 0.02f && peak(r.L) < 1.f, "pack %d note %d level %.3f", id, note, peak(r.L));
        }
    }
    // percussion: every stroke the pack maps sounds (and the kit's unmapped keys still synthesise)
    const SampleSet* perc = bank.get(3);
    int mapped = 0;
    for (int note = 35; note <= 113; ++note) {
        ParamStore ps; SamplePool pool;
        setDefaults(ps, 0, KIND_DRUMS);
        ps.track[0][TP_SMP_SET].store(3.f);
        Song s = makeSong({noteTrack(0, KIND_DRUMS, {{0, 60, note, 0.9f}})});
        auto r = offline(s, ps, pool, 480, 0.2f);
        const bool sampled = perc && perc->hasKey(note);
        mapped += sampled ? 1 : 0;
        if (sampled) CHECK(peak(r.L) > 0.01f, "sampled stroke %d is audible (%.3f)", note, peak(r.L));
    }
    std::printf("    %d drum keys play recorded strokes\n", mapped);
    CHECK(mapped >= 30, "percussion pack maps %d keys", mapped);
}

TEST(tonewheel_organ_every_key_sounds) {
    // All 61 keys of a C2-C7 organ manual: in tune on the 8' drawbar, and with full registration no
    // key drops out or jumps in level (foldback of the top wheels keeps the treble present).
    std::vector<double> lv;
    double worstCents = 0;
    for (int note = 36; note <= 96; ++note) {
        for (int full = 0; full < 2; ++full) {
            ParamStore ps; SamplePool pool;
            setDefaults(ps, 0, KIND_ORGAN);
            for (int k = 0; k < 9; ++k) ps.track[0][TP_K1 + k].store(full ? 1.f : (k == 2 ? 1.f : 0.f));
            ps.track[0][TP_AMP_A].store(0.002f); ps.track[0][TP_AMP_S].store(1.f); ps.track[0][TP_AMP_R].store(0.05f);
            ps.track[0][TP_NOISE_LEVEL].store(0.f); ps.track[0][TP_SUB_LEVEL].store(0.f); ps.track[0][TP_OSC2_LEVEL].store(0.f);
            ps.track[0][TP_VEL_SENS].store(0.f); ps.track[0][TP_CUTOFF].store(18000.f);
            Song s = makeSong({noteTrack(0, KIND_ORGAN, {{0, 960, note, 0.8f}})});
            auto r = offline(s, ps, pool, 960, 0.f);
            if (!full) {
                double hz = zeroCrossHz(r.L, 4800, 4800 + 14400);
                double c = 1200 * std::log2(hz / (440.0 * std::pow(2.0, (note - 69) / 12.0)));
                worstCents = std::max(worstCents, std::fabs(c));
                CHECK(std::fabs(c) < 2.0, "organ key %d 8' pitch %.2f Hz (%.1f cents)", note, hz, c);
            } else {
                lv.push_back(db(rms(r.L, 4800, 19200)));
            }
        }
    }
    std::vector<double> sorted = lv; std::sort(sorted.begin(), sorted.end());
    const double med = sorted[sorted.size() / 2];
    double lo = 1e9, hi = -1e9;
    for (size_t i = 0; i < lv.size(); ++i) {
        lo = std::min(lo, lv[i] - med); hi = std::max(hi, lv[i] - med);
        CHECK(std::fabs(lv[i] - med) < 6.0, "organ key %d full registration %.1f dB from the median", (int)(36 + i), lv[i] - med);
    }
    std::printf("    61 keys: worst 8' pitch error %.2f cents; full-registration level spread %+.1f .. %+.1f dB\n", worstCents, lo, hi);
}

#include "sampler_tests.inc"
#include "fx_tests.inc"
#include "play_tests.inc"

// ---------------------------------------------------------------- pitch tracker (hum a song)
// A voice-like tone: harmonics with a weak fundamental (the classic octave trap), a quarter tone, a slide.
TEST(pitchTrackerCentsAndOctaves) {
    const int sr = 44100;
    std::vector<float> x;
    auto tone = [&](double f0a, double f0b, double sec, double amp) {
        double ph = 0; int n = (int)(sec * sr);
        for (int i = 0; i < n; ++i) {
            double f = f0a + (f0b - f0a) * std::min(1.0, i / (0.06 * sr));
            ph += 2 * M_PI * f / sr;
            double v = 0.15 * std::sin(ph) + 0.6 * std::sin(2 * ph) + 0.45 * std::sin(3 * ph) + 0.2 * std::sin(4 * ph);
            x.push_back((float)(amp * v));
        }
    };
    auto silence = [&](double sec) { x.insert(x.end(), (size_t)(sec * sr), 0.f); };
    const double C4 = 261.6256, Eqf = 261.6256 * std::pow(2.0, 354.6 / 1200.0);   // Rast's E half-flat (MaqamWorld)
    silence(0.3); tone(C4, C4, 0.8, 0.3); tone(C4, Eqf, 0.8, 0.3); silence(0.3); tone(110.0, 110.0, 0.6, 0.3);
    auto fr = trackPitch(x.data(), (int64_t)x.size(), sr, 0.01f);
    auto cents = [&](double t0, double t1, double ref) {
        std::vector<float> v;
        for (int i = (int)(t0 / 0.01); i < (int)(t1 / 0.01) && i < (int)fr.size(); ++i) if (fr[(size_t)i].f0 > 0) v.push_back(1200.f * std::log2(fr[(size_t)i].f0 / (float)ref));
        if (v.empty()) return 9999.f;
        std::sort(v.begin(), v.end());
        return v[v.size() / 2];
    };
    float c1 = cents(0.4, 1.0, C4), c2 = cents(1.25, 1.85, C4), c3 = cents(2.3, 2.7, 110.0);
    CHECK(std::fabs(c1) < 3, "C4 at %.1f c", c1);
    CHECK(std::fabs(c2 - 354.6f) < 3, "E half-flat at %.1f c above C (354.6 expected)", c2);
    CHECK(std::fabs(c3) < 3, "A2 at %.1f c (octave errors would be +-1200)", c3);
    int voicedInSilence = 0;
    for (int i = 2; i < 25; ++i) voicedInSilence += fr[(size_t)i].f0 > 0;
    for (int i = 195; i < 215; ++i) voicedInSilence += fr[(size_t)i].f0 > 0;
    CHECK(voicedInSilence == 0, "%d voiced frames in silence", voicedInSilence);
}

int main(int argc, char** argv) {
    std::string only = argc > 1 ? argv[1] : "";
    for (auto& t : registry()) {
        if (!only.empty() && t.name.find(only) == std::string::npos) continue;
        gCurrent = t.name;
        int before = gFailures;
        auto t0 = std::chrono::steady_clock::now();
        t.fn();
        double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
        std::printf("%s %s (%.0f ms)\n", gFailures == before ? "PASS" : "FAIL", t.name.c_str(), ms);
    }
    std::printf("\n%d checks, %d failures\n", gChecks, gFailures);
    return gFailures == 0 ? 0 : 1;
}
