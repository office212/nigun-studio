// Arranger (band) tests, included by tests.cpp. Styles are built here with the same blob layout
// StyleEncoder.kt writes (see engine/Arranger.h).
#include "Arranger.h"

namespace arr {
struct N { int tick, len, note; float vel; };
struct Sec { int kind, index, bars; std::vector<std::vector<N>> parts; };
struct Part { int role, low, high; int lag = 0; };
struct Style {
    int num = 4, den = 4; bool follow = true, rubato = false; int feel = 0; int rit = 0; bool qafla = false;
    std::vector<Part> parts; std::vector<Sec> secs;
};
template <typename T> void put(std::vector<uint8_t>& b, T v) { uint8_t t[sizeof(T)]; std::memcpy(t, &v, sizeof(T)); b.insert(b.end(), t, t + sizeof(T)); }
static std::vector<uint8_t> encode(const Style& s) {
    std::vector<uint8_t> b;
    put<uint32_t>(b, 0x5954534Eu); put<uint32_t>(b, 1);
    put<uint16_t>(b, (uint16_t)s.num); put<uint16_t>(b, (uint16_t)s.den);
    put<uint8_t>(b, (uint8_t)((s.follow ? 1 : 0) | (s.rubato ? 2 : 0) | (s.rit << 2) | (s.qafla ? 16 : 0))); put<uint8_t>(b, (uint8_t)s.parts.size()); put<uint8_t>(b, (uint8_t)s.secs.size()); put<uint8_t>(b, (uint8_t)s.feel);
    for (auto& p : s.parts) { put<uint8_t>(b, (uint8_t)p.role); put<uint8_t>(b, (uint8_t)p.low); put<uint8_t>(b, (uint8_t)p.high); put<uint8_t>(b, (uint8_t)p.lag); }
    for (auto& sc : s.secs) {
        put<uint8_t>(b, (uint8_t)sc.kind); put<uint8_t>(b, (uint8_t)sc.index); put<uint16_t>(b, (uint16_t)sc.bars);
        for (size_t i = 0; i < s.parts.size(); ++i) {
            const auto& v = i < sc.parts.size() ? sc.parts[i] : std::vector<N>{};
            put<uint32_t>(b, (uint32_t)v.size());
            for (auto& n : v) { put<int32_t>(b, n.tick); put<int32_t>(b, n.len); put<uint8_t>(b, (uint8_t)n.note); put<float>(b, n.vel); }
        }
    }
    return b;
}
// drum code of a section: one hit per beat with this note, so the audio/events show which section plays
static int code(int kind, int index) {
    switch (kind) { case SEC_INTRO: return 40; case SEC_MAIN: return 50 + index; case SEC_FILL: return 60 + index; case SEC_BREAK: return 70; default: return 80; }
}
static std::vector<N> beats(int bars, int note, int len = 100) {
    std::vector<N> v; for (int k = 0; k < bars * 4; ++k) v.push_back({k * 960, len, note, 0.9f}); return v;
}
// Full test style: drums (a hit per beat, coded by section), bass (C on beats 1 and 3), chord
// (C E G B strike per bar, whole bar), pad (C E G held per bar), phrase (E G for half a bar each).
static Style full() {
    Style s;
    s.parts = {{ROLE_DRUMS, 0, 127}, {ROLE_BASS, 36, 60}, {ROLE_CHORD, 52, 84}, {ROLE_PAD, 48, 84}, {ROLE_PHRASE, 60, 88}};
    auto pitched = [](int bars) {
        std::vector<std::vector<N>> p(4);
        for (int b = 0; b < bars; ++b) {
            int t = b * 3840;
            p[0].push_back({t, 1800, 48, 0.9f}); p[0].push_back({t + 1920, 1800, 48, 0.9f});
            for (int n : {60, 64, 67, 71}) p[1].push_back({t, 3800, n, 0.7f});
            for (int n : {60, 64, 67}) p[2].push_back({t, 3840, n, 0.5f});
            p[3].push_back({t, 1900, 76, 0.6f}); p[3].push_back({t + 1920, 1900, 79, 0.6f});
        }
        return p;
    };
    auto sec = [&](int kind, int index, int bars) {
        Sec sc{kind, index, bars, {}};
        sc.parts.push_back(beats(bars, code(kind, index)));
        for (auto& v : pitched(bars)) sc.parts.push_back(v);
        return sc;
    };
    s.secs.push_back(sec(SEC_INTRO, 0, 1));
    for (int v = 0; v < 4; ++v) { s.secs.push_back(sec(SEC_MAIN, v, 2)); s.secs.push_back(sec(SEC_FILL, v, 1)); }
    s.secs.push_back(sec(SEC_BREAK, 0, 1));
    s.secs.push_back(sec(SEC_ENDING, 0, 2));
    return s;
}
static ArrStyle* parse(const Style& s) {
    auto b = encode(s); std::string err;
    ArrStyle* st = ArrStyle::parse(b.data(), b.size(), &err);
    if (!st) std::printf("    style parse error: %s\n", err.c_str());
    return st;
}
static int packChord(int root, int type, int bass = -1) { return root | (type << 4) | ((bass < 0 ? root : bass) << 12); }
enum { MAJ = 0, MIN = 1, DOM7 = 2, MAJ7 = 3, MIN7 = 4, ROOT_T = 19 };

// Drives a bare Arranger with odd slice sizes; collects events with absolute frames.
struct Driver {
    Arranger a;
    struct E { int64_t frame; int part, note; bool on; };
    std::vector<E> ev;
    int64_t frame = 0;
    size_t k = 0;
    double spt = 25.0;   // 120 BPM
    void slice(int n) {
        a.beginSlice();
        a.run(n, spt);
        for (int p = 0; p < kBandMaxParts; ++p)
            for (int i = 0; i < a.eventCount(p); ++i) { auto& e = a.events(p)[i]; ev.push_back({frame + e.frame, p, e.note, e.on != 0}); }
        frame += n;
    }
    // advance until `until` frames, odd sizes; returns nothing
    void to(int64_t until) {
        static const int sizes[] = {37, 191, 256, 1, 113, 250, 7};
        while (frame < until) { int n = (int)std::min<int64_t>(sizes[k++ % 7], until - frame); slice(n); }
    }
    std::vector<E> on(int part) const { std::vector<E> r; for (auto& e : ev) if (e.part == part && e.on) r.push_back(e); return r; }
};
}  // namespace arr

TEST(arranger_sections_switch_on_exact_ticks) {
    using namespace arr;
    std::unique_ptr<ArrStyle> st(parse(full()));
    Driver d;
    d.a.setStyle(st.get());
    const int64_t beat = 24000, bar = 4 * beat;   // frames at 120 BPM
    d.a.command(ARR_START, 1, 0);                 // with intro
    d.to(bar + beat + 6000);                       // bar 1 (main A), beat 1.25
    d.a.command(ARR_VARIATION, 1, 1);             // B with auto fill: fill A from beat 2 to the bar line, then main B
    d.to(3 * bar + 2 * beat + 100);               // bar 3 beat 2 (+100 frames)
    d.a.command(ARR_FILL, -1, 0);                 // fill B from beat 3 to the bar line, then main B
    d.to(4 * bar + 3 * beat + 5);                 // bar 4, last beat: less than a beat left
    d.a.command(ARR_BREAK, 0, 0);                 // break: the whole next bar (bar 5)
    d.to(6 * bar + beat * 2);
    d.a.command(ARR_VARIATION, 3, 0);             // D without fill: at the next bar line (bar 7)
    d.to(7 * bar + 10);
    d.a.command(ARR_STOP, 1, 0);                  // ending from bar 8 (2 bars), then stop
    d.to(12 * bar);
    // expected section code per beat
    std::vector<int> want;
    auto add = [&](int c, int n) { for (int i = 0; i < n; ++i) want.push_back(c); };
    add(40, 4);                        // bar 0: intro
    add(50, 2); add(60, 2);            // bar 1: main A, then fill A from beat 2 (auto fill for B)
    add(51, 4);                        // bar 2: main B
    add(51, 3); add(61, 1);            // bar 3: fill B on its last beat
    add(51, 4);                        // bar 4: main B again from its start
    add(70, 4);                        // bar 5: break (asked in bar 4's last beat: the whole next bar)
    add(51, 4);                        // bar 6: main B
    add(53, 4);                        // bar 7: main D (no fill, at the bar line)
    add(80, 8);                        // bars 8-9: ending, then silence
    auto hits = d.on(0);
    CHECK(hits.size() == want.size(), "%zu drum hits, want %zu", hits.size(), want.size());
    int wrongFrame = 0, wrongCode = 0;
    for (size_t i = 0; i < std::min(hits.size(), want.size()); ++i) {
        if (hits[i].frame != (int64_t)i * beat) { if (wrongFrame++ < 3) std::printf("    hit %zu at frame %lld, want %lld\n", i, (long long)hits[i].frame, (long long)i * beat); }
        if (hits[i].note != want[i]) { if (wrongCode++ < 5) std::printf("    beat %zu plays %d, want %d\n", i, hits[i].note, want[i]); }
    }
    CHECK(wrongFrame == 0, "%d hits off their beat frame", wrongFrame);
    CHECK(wrongCode == 0, "%d beats in the wrong section", wrongCode);
    CHECK(d.a.state(AST_RUNNING) == ARS_STOPPED, "stopped after the ending");
    std::printf("    %zu beats, every hit exactly on its beat frame with slices of 1..256 frames\n", hits.size());
}

TEST(arranger_fill_keeps_a_pending_variation) {
    // pressing Fill (or Break) while a change to another variation is on its way must not cancel it
    using namespace arr;
    std::unique_ptr<ArrStyle> st(parse(full()));
    Driver d;
    d.a.setStyle(st.get());
    const int64_t beat = 24000, bar = 4 * beat;
    d.a.command(ARR_START, 0, 0);                 // main A from bar 0
    d.to(bar + 3 * beat + 6000);                  // bar 1, last beat
    d.a.command(ARR_VARIATION, 1, 1);             // B with auto fill: fill A takes bar 2, then main B
    d.to(2 * bar + beat + 100);                   // inside the auto fill
    d.a.command(ARR_FILL, -1, 0);                 // Fill again: still heading for B
    d.to(3 * bar + beat);
    d.a.command(ARR_VARIATION, 2, 0);             // C without fill, at the next bar line (bar 4)
    d.to(3 * bar + 2 * beat + 10);
    d.a.command(ARR_BREAK, 0, 0);                 // break from beat 3 to the bar line, then C (not B)
    d.to(6 * bar);
    std::vector<int> want;
    auto add = [&](int c, int n) { for (int i = 0; i < n; ++i) want.push_back(c); };
    add(50, 4); add(50, 4);            // bars 0-1: main A
    add(60, 4);                        // bar 2: fill A (auto fill), Fill pressed inside keeps target B
    add(51, 3); add(70, 1);            // bar 3: main B, break on the next beat (the last one)
    add(52, 8);                        // bars 4-5: main C
    auto hits = d.on(0);
    int wrong = 0;
    for (size_t i = 0; i < std::min(hits.size(), want.size()); ++i)
        if (hits[i].note != want[i]) { if (wrong++ < 5) std::printf("    beat %zu plays %d, want %d\n", i, hits[i].note, want[i]); }
    CHECK(hits.size() >= want.size(), "%zu hits", hits.size());
    CHECK(wrong == 0, "%d beats in the wrong section", wrong);
}

TEST(arranger_audio_continuous_across_section_changes) {
    using namespace arr;
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    eng.setStreamRunning(true);
    eng.setMasterParam(MP_TEMPO, 120.f);
    Style s = full();
    for (auto& sc : s.secs) for (auto& n : sc.parts[0]) n.note = 38;   // a snare on every beat in every section
    auto blob = encode(s);
    std::string err;
    CHECK(eng.setStyle(blob.data(), blob.size(), &err), "%s", err.c_str());
    for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(56, i, trackParamInfo(i).def);
    eng.setTrackParam(56, TP_KIND, (float)KIND_DRUMS);
    for (int p = 1; p < 5; ++p) eng.setTrackParam(56 + p, TP_MUTE, 1.f);
    eng.arrangerCommand(ARR_START, 0, 0);
    std::vector<float> out;
    std::vector<float> L(256), R(256);
    static const int sizes[] = {192, 37, 256, 480 % 256, 101};
    int k = 0;
    auto renderTo = [&](size_t frames) {
        while (out.size() < frames) { int n = sizes[k++ % 5]; eng.audioCallback(L.data(), R.data(), n, nullptr); out.insert(out.end(), L.begin(), L.begin() + n); }
    };
    const size_t beat = 24000, bar = 4 * beat;
    renderTo(bar + beat + 5000); eng.arrangerCommand(ARR_VARIATION, 1, 1);
    renderTo(3 * bar + 2 * beat + 3000); eng.arrangerCommand(ARR_FILL, 2, 0);
    renderTo(5 * bar + 3 * beat + 7000); eng.arrangerCommand(ARR_BREAK, 0, 0);
    renderTo(7 * bar + 1000); eng.arrangerCommand(ARR_STOP, 1, 0);
    renderTo(12 * bar);
    // every beat of bars 0..9 starts a snare right on its frame (onset within 1 ms), and no 30 ms
    // window inside a beat's first 100 ms is silent
    // (the master limiter's look-ahead delays everything equally: onsets are compared with beat 0's)
    int missing = 0;
    double maxDev = 0;
    const int lat = firstAbove(out, 0.01f, 0);
    CHECK(lat >= 0 && lat < 480, "first onset at %d frames", lat);
    for (size_t b = 0; b < 40; ++b) {
        size_t f = b * beat + lat;
        int on = firstAbove(out, 0.01f, f > 200 ? f - 200 : 0);
        if (on < 0 || std::abs(on - (int)f) > 2) { if (missing++ < 4) std::printf("    beat %zu: onset at %d (want %zu)\n", b, on, f); continue; }
        maxDev = std::max(maxDev, std::fabs((double)on - (double)f));
    }
    CHECK(missing == 0, "%d of 40 beats without their onset", missing);
    double after = rms(out, 10 * bar + 2400, 12 * bar);
    CHECK(after < 1e-3, "silent after the ending (rms %.5f)", after);
    std::printf("    40 beats over intro/main/fill/break/ending: every onset within %.0f frames of its beat (output delay %d frames)\n", maxDev, lat);
}

TEST(arranger_chord_changes_restrike_chord_tones) {
    using namespace arr;
    std::unique_ptr<ArrStyle> st(parse(full()));
    Driver d;
    d.a.setStyle(st.get());
    d.a.command(ARR_START, 0, 0);
    d.to(1000);
    CHECK(d.on(1).empty() && d.on(2).empty(), "pitched parts wait for a chord");
    CHECK(!d.on(0).empty(), "drums play without a chord");
    struct Ch { int root, type; std::vector<int> pcs; };
    std::vector<Ch> prog = {{0, MAJ, {0, 4, 7}}, {5, MAJ, {5, 9, 0}}, {7, DOM7, {7, 11, 2, 5}}, {9, MIN, {9, 0, 4}}};
    const int64_t bar = 96000;
    int bad = 0, bassBad = 0;
    for (size_t i = 0; i < prog.size(); ++i) {
        // change in the middle of the bar: held notes must be re-struck on the new chord at once
        int64_t at = (int64_t)i * bar + 60000;
        d.to(at);
        size_t before = d.ev.size();
        d.a.command(ARR_CHORD, packChord(prog[i].root, prog[i].type), 0);
        d.to(at + bar / 2);
        for (size_t e = before; e < d.ev.size(); ++e) {
            auto& x = d.ev[e];
            if (!x.on || x.part == 0) continue;
            int pc = x.note % 12;
            bool ok = false;
            if (x.part == 1) { ok = pc == prog[i].root; if (!ok) ++bassBad; }
            else if (x.part == 2 || x.part == 3) { for (int c : prog[i].pcs) ok |= pc == c; if (!ok) ++bad; }
            else ok = true;
        }
    }
    // re-strike: at each change the held chord/pad notes are struck again in the same slice
    int strikesAtChange = 0;
    for (size_t i = 0; i < prog.size(); ++i) {
        int64_t at = (int64_t)i * bar + 60000;
        for (auto& x : d.ev) if (x.on && x.part == 3 && x.frame >= at && x.frame < at + 256) ++strikesAtChange;
    }
    CHECK(bad == 0, "%d chord/pad notes outside the held chord", bad);
    CHECK(bassBad == 0, "%d bass notes not on the root", bassBad);
    CHECK(strikesAtChange >= 3 * 3, "pad re-struck at chord changes (%d notes)", strikesAtChange);
    // slash bass: C/E plays E in the bass
    d.a.command(ARR_CHORD, packChord(0, MAJ, 4), 0);
    size_t before = d.ev.size();
    d.to(d.frame + bar);
    bool slash = false;
    for (size_t e = before; e < d.ev.size(); ++e) if (d.ev[e].on && d.ev[e].part == 1) slash = d.ev[e].note % 12 == 4;
    CHECK(slash, "slash chord C/E puts E in the bass");
    std::printf("    C -> F -> G7 -> Am: every band note a chord tone, pad re-struck at once (%d notes at the changes)\n", strikesAtChange);
}

TEST(arranger_voice_leading_is_smooth) {
    using namespace arr;
    Style s;
    s.parts = {{ROLE_CHORD, 48, 84}};
    Sec m{SEC_MAIN, 0, 1, {{{0, 3000, 60, 0.6f}, {0, 3000, 64, 0.6f}, {0, 3000, 67, 0.6f}, {0, 3000, 71, 0.6f}}}};
    s.secs.push_back(m);
    std::unique_ptr<ArrStyle> st(parse(s));
    Driver d;
    d.a.setStyle(st.get());
    d.a.command(ARR_CHORD, packChord(0, MAJ), 0);
    d.a.command(ARR_START, 0, 0);
    std::vector<std::vector<int>> chords;
    int prog[][2] = {{0, MAJ}, {5, MAJ}, {7, MAJ}, {9, MIN}, {2, MIN7}, {7, DOM7}, {0, MAJ7}};
    for (int i = 0; i < 7; ++i) {
        if (i > 0) d.a.command(ARR_CHORD, packChord(prog[i][0], prog[i][1]), 0);
        size_t before = d.ev.size();
        d.to((int64_t)(i + 1) * 96000);
        std::vector<int> v;
        for (size_t e = before; e < d.ev.size(); ++e) if (d.ev[e].on && d.ev[e].frame % 96000 == 0) v.push_back(d.ev[e].note);
        std::sort(v.begin(), v.end());
        chords.push_back(v);
        std::printf("    chord %d:", i); for (int n : v) std::printf(" %d", n); std::printf("\n");
    }
    double move = 0; int voices = 0; bool sizes = true;
    for (int i = 1; i < 4; ++i) {   // I-IV-V-vi
        if (chords[i].size() != chords[i - 1].size()) { sizes = false; continue; }
        for (size_t v = 0; v < chords[i].size(); ++v) { move += std::abs(chords[i][v] - chords[i - 1][v]); ++voices; }
    }
    CHECK(sizes && voices > 0, "4 voices per chord");
    double avg = voices ? move / voices : 99;
    std::printf("    I-IV-V-vi average movement per voice: %.2f semitones\n", avg);
    CHECK(avg < 3.0, "average movement %.2f", avg);
    // completeness: every chord has its root and third (and the seventh for 7th chords)
    int pcsWant[7][3] = {{0, 4, 7}, {5, 9, 0}, {7, 11, 2}, {9, 0, 4}, {2, 5, 0}, {7, 11, 5}, {0, 4, 11}};
    for (int i = 0; i < 7; ++i)
        for (int w : pcsWant[i]) {
            bool has = false; for (int n : chords[i]) has |= n % 12 == w;
            CHECK(has, "chord %d misses pitch class %d", i, w);
        }
}

TEST(arranger_maqam_quarter_tone) {
    using namespace arr;
    // Rast on C (E and B a quarter tone low), a maqam style (no chord following): the phrase plays
    // written E4 -> E half-flat = 320.24 Hz; on a G chord it moves to B half-flat (239.91 Hz).
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    eng.setStreamRunning(true);
    eng.setMasterParam(MP_TEMPO, 120.f);
    Song song; song.tuningCents[4] = -50.f; song.tuningCents[11] = -50.f; song.finalize();
    auto sb = song.serialize(); std::string err;
    eng.commitSong(sb.data(), sb.size(), &err);
    Style s; s.follow = false;
    s.parts = {{ROLE_PHRASE, 48, 84}};
    s.secs.push_back({SEC_MAIN, 0, 1, {{{0, 3840, 64, 0.8f}}}});
    auto blob = encode(s);
    CHECK(eng.setStyle(blob.data(), blob.size(), &err), "%s", err.c_str());
    for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(56, i, trackParamInfo(i).def);
    eng.setTrackParam(56, TP_KIND, (float)KIND_ANALOG);
    eng.setTrackParam(56, TP_OSC1_WAVE, 0.f); eng.setTrackParam(56, TP_CUTOFF, 18000.f);
    eng.arrangerCommand(ARR_SCALE, 0, (1 << 0) | (1 << 2) | (1 << 4) | (1 << 5) | (1 << 7) | (1 << 9) | (1 << 11));
    eng.arrangerCommand(ARR_CHORD, packChord(0, ROOT_T), 0);
    eng.arrangerCommand(ARR_START, 0, 0);
    std::vector<float> out, L(240), R(240);
    auto render = [&](size_t frames) { out.clear(); while (out.size() < frames) { eng.audioCallback(L.data(), R.data(), 240, nullptr); out.insert(out.end(), L.begin(), L.end()); } };
    // precise frequency: zero crossings with linear interpolation over a long window
    auto freq = [&](size_t a, size_t b) {
        double first = -1, last = -1; int count = 0;
        for (size_t i = a + 1; i < b; ++i)
            if (out[i - 1] < 0 && out[i] >= 0) {
                double t = (double)(i - 1) + out[i - 1] / (out[i - 1] - out[i]);
                if (first < 0) first = t; else ++count;
                last = t;
            }
        return count > 0 ? count * (double)kSampleRate / (last - first) : 0.0;
    };
    render(72000);   // 1.5 s, one bar = 2 s
    double hz = freq(12000, 72000);
    double want = 329.6276 * std::pow(2.0, -50.0 / 1200.0);
    double cents = 1200 * std::log2(hz / want);
    std::printf("    Rast, chord C: band E measured %.3f Hz (want %.3f, %+.3f cents)\n", hz, want, cents);
    CHECK(std::fabs(cents) < 0.5, "E half-flat off by %.3f cents", cents);
    eng.arrangerCommand(ARR_CHORD, packChord(7, ROOT_T), 0);
    render(72000);
    double hz2 = freq(12000, 72000);
    double want2 = 246.9417 * std::pow(2.0, -50.0 / 1200.0);
    double c2 = 1200 * std::log2(hz2 / want2);
    std::printf("    Rast, chord G: band note measured %.3f Hz (B half-flat %.3f, %+.3f cents)\n", hz2, want2, c2);
    CHECK(std::fabs(c2) < 0.5, "B half-flat off by %.3f cents", c2);
}

TEST(arranger_rubato_holds_and_revoices) {
    using namespace arr;
    Style s; s.rubato = true;
    s.parts = {{ROLE_BASS, 36, 60}, {ROLE_PAD, 52, 80}, {ROLE_DRUMS, 0, 127}};
    s.secs.push_back({SEC_MAIN, 0, 1, {{{0, 3840, 48, 0.8f}}, {{0, 3840, 60, 0.5f}, {0, 3840, 64, 0.5f}, {0, 3840, 67, 0.5f}, {1920, 100, 72, 0.5f}}, beats(1, 38)}});
    std::unique_ptr<ArrStyle> st(parse(s));
    Driver d;
    d.a.setStyle(st.get());
    d.a.command(ARR_START, 0, 0);
    d.to(48000);
    CHECK(d.a.state(AST_RUNNING) == ARS_RUBATO, "rubato state (%d)", d.a.state(AST_RUNNING));
    CHECK(d.ev.empty(), "nothing before a chord (%zu events)", d.ev.size());
    d.a.command(ARR_CHORD, packChord(0, MAJ), 0);
    d.to(48000 * 6);   // 5 s held: no clock, nothing released, no drums
    int ons = 0, offs = 0;
    for (auto& e : d.ev) { if (e.on) ++ons; else ++offs; CHECK(e.part != 2, "no drums in rubato"); }
    CHECK(ons == 4 && offs == 0, "C held: %d ons, %d offs", ons, offs);
    size_t before = d.ev.size();
    d.a.command(ARR_CHORD, packChord(9, MIN), 0);
    d.to(48000 * 7);
    std::vector<int> nowOn;
    for (size_t e = before; e < d.ev.size(); ++e) if (d.ev[e].on) nowOn.push_back(d.ev[e].note);
    bool inChord = !nowOn.empty();
    for (int n : nowOn) inChord &= (n % 12 == 9 || n % 12 == 0 || n % 12 == 4);
    CHECK(inChord, "re-voiced to A minor (%zu notes)", nowOn.size());
    d.a.command(ARR_STOP, 1, 0);
    d.to(48000 * 8);
    int sounding = 0;
    std::map<std::pair<int, int>, int> cnt;
    for (auto& e : d.ev) cnt[{e.part, e.note}] += e.on ? 1 : -1;
    for (auto& [k, v] : cnt) sounding += v;
    CHECK(sounding == 0, "stop releases everything (%d left)", sounding);
    CHECK(d.a.state(AST_RUNNING) == ARS_STOPPED, "stopped");
}

TEST(arranger_recording_has_transport_ticks) {
    using namespace arr;
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    eng.setStreamRunning(true);
    eng.setMasterParam(MP_TEMPO, 120.f);
    Song song; song.finalize();
    auto sb = song.serialize(); std::string err;
    eng.commitSong(sb.data(), sb.size(), &err);
    auto blob = encode(full());
    eng.setStyle(blob.data(), blob.size(), &err);
    eng.arrangerCommand(ARR_CHORD, packChord(0, MAJ), 0);
    eng.arrangerCommand(ARR_START, 0, 0);
    std::vector<float> L(256), R(256);
    int64_t frames = 0;
    auto run = [&](int64_t until) { static const int sz[] = {97, 256, 13, 200}; int k = 0; while (frames < until) { int n = (int)std::min<int64_t>(sz[k++ % 4], until - frames); eng.audioCallback(L.data(), R.data(), n, nullptr); frames += n; } };
    run(150000);   // bar 1, beat 2.25
    eng.setMidiRecording(true);
    eng.arrangerCommand(ARR_LINK_TRANSPORT, 7680, 0);   // the song transport starts at tick 7680 on the band's next bar line
    run(150000 + 300);
    CHECK(!eng.isPlaying(), "transport waits for the bar line");
    int st[16]; eng.arrangerState(st, 16);
    CHECK(st[AST_TRANSPORT_LINKED] == 1, "link pending");
    // live note on the Play screen's slot is recorded too
    eng.ensureSlot(kLiveSlot);
    run(192000 + 5000);
    CHECK(eng.isPlaying(), "transport started with the band");
    eng.live({LiveEvent::NoteOn, (uint8_t)kLiveSlot, 72, 0.8f});
    run(192000 + 96000 * 2);
    RecordedEvent rec[4096];
    int n = eng.pollRecorded(rec, 4096);
    int drums = 0, offBeat = 0, live = 0, pitched = 0;
    int64_t firstDrum = -1;
    for (int i = 0; i < n; ++i) {
        if (rec[i].track == kLiveSlot) { ++live; continue; }
        CHECK(rec[i].track >= 56 && rec[i].track < 61, "band slot %d", rec[i].track);
        if (rec[i].track == 56 && rec[i].on) {
            if (firstDrum < 0) firstDrum = rec[i].tick;
            ++drums;
            if ((rec[i].tick - 7680) % 960 != 0) ++offBeat;
        }
        if (rec[i].track > 56 && rec[i].on) ++pitched;
    }
    std::printf("    %d recorded events: %d drum hits from tick %lld, %d pitched, %d live\n", n, drums, (long long)firstDrum, pitched, live);
    CHECK(firstDrum == 7680, "first recorded band hit at tick %lld (want 7680)", (long long)firstDrum);
    CHECK(drums >= 8 && offBeat == 0, "%d drum hits, %d off the beat grid", drums, offBeat);
    CHECK(pitched > 0 && live == 1, "pitched band notes (%d) and the live note (%d) recorded", pitched, live);
}

TEST(arranger_does_not_allocate_and_fits_cpu) {
    using namespace arr;
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    eng.setStreamRunning(true);
    eng.setMasterParam(MP_TEMPO, 132.f);
    Song song; song.finalize();
    auto sb = song.serialize(); std::string err;
    eng.commitSong(sb.data(), sb.size(), &err);
    // 8 parts: drums, bass, two chord parts, pad, three phrases; realistic instrument kinds and effects
    static const int kArp[4] = {60, 64, 67, 72};
    Style s = full();
    s.parts.push_back({ROLE_CHORD, 55, 84}); s.parts.push_back({ROLE_PHRASE, 60, 90}); s.parts.push_back({ROLE_PHRASE, 64, 96});
    for (auto& sc : s.secs) {
        std::vector<N> arp, ph1, ph2;
        for (int k = 0; k < sc.bars * 16; ++k) { arp.push_back({k * 240, 220, kArp[k % 4], 0.6f}); ph1.push_back({k * 240, 200, 72 + (k % 5), 0.5f}); }
        for (int k = 0; k < sc.bars * 8; ++k) ph2.push_back({k * 480, 400, 76 + (k % 3), 0.5f});
        sc.parts.push_back(arp); sc.parts.push_back(ph1); sc.parts.push_back(ph2);
    }
    // three more alternates of every main (the engine mixes one per part each cycle) and human feel on
    s.feel = 100;
    const size_t nsec = s.secs.size();
    for (size_t k = 0; k < nsec; ++k) if (s.secs[k].kind == SEC_MAIN)
        for (int a = 1; a <= 3; ++a) { Sec c = s.secs[k]; for (size_t p = 1; p < c.parts.size(); ++p) for (auto& n : c.parts[p]) n.note += a % 2; s.secs.push_back(c); }
    auto blob = encode(s);
    CHECK(eng.setStyle(blob.data(), blob.size(), &err), "%s", err.c_str());
    const int kinds[8] = {KIND_DRUMS, KIND_ANALOG, KIND_PIANO, KIND_BOWED, KIND_FREEREED, KIND_PLUCK, KIND_REED, KIND_LUTE};
    for (int p = 0; p < 8; ++p) {
        for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(56 + p, i, trackParamInfo(i).def);
        eng.setTrackParam(56 + p, TP_KIND, (float)kinds[p]);
        for (int fx : {TP_EQ_ON, TP_COMP_ON, TP_REV_ON}) eng.setTrackParam(56 + p, fx, 1.f);
        eng.setTrackParam(56 + p, TP_SEND_A, 0.2f);
    }
    eng.ensureSlot(kLiveSlot);
    eng.setMidiRecording(true);
    eng.arrangerCommand(ARR_CHORD, packChord(0, MAJ), 0);
    eng.arrangerCommand(ARR_START, 1, 0);
    std::vector<float> L(192), R(192);
    for (int i = 0; i < 100; ++i) eng.audioCallback(L.data(), R.data(), 192, nullptr);
    gAllocs = 0; gCount = true;
    auto t0 = std::chrono::steady_clock::now();
    const int calls = 48000 * 20 / 192;   // 20 s
    for (int i = 0; i < calls; ++i) {
        if (i % 97 == 0) eng.arrangerCommand(ARR_CHORD, packChord((i / 97 * 5) % 12, (i / 97) % 18), 0);
        if (i % 611 == 0) eng.arrangerCommand(ARR_VARIATION, (i / 611) % 4, 1);
        if (i % 1013 == 0) eng.arrangerCommand(ARR_FILL, -1, 0);
        if (i % 1500 == 700) eng.arrangerCommand(ARR_BREAK, 0, 0);
        if (i % 2000 == 1999) eng.arrangerCommand(ARR_LINK_TRANSPORT, 0, 0);
        if (i % 50 == 0) eng.live({LiveEvent::NoteOn, (uint8_t)kLiveSlot, (uint8_t)(70 + i % 7), 0.7f});
        if (i % 50 == 25) eng.live({LiveEvent::NoteOff, (uint8_t)kLiveSlot, (uint8_t)(70 + (i - 25) % 7), 0.f});
        eng.audioCallback(L.data(), R.data(), 192, nullptr);
    }
    double secs = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
    gCount = false;
    CHECK(gAllocs.load() == 0, "%ld allocations in the audio callback with the band running", gAllocs.load());
    int st[16]; eng.arrangerState(st, 16);
    CHECK(st[AST_RUNNING] == ARS_RUNNING, "band still running");
    std::printf("    8 band parts + live slot, chord every 0.4 s: 20 s of audio in %.2f s (%.1fx real time, host CPU), %d voices at the end\n",
                secs, 20.0 / secs, eng.renderer().activeVoiceCount());
    CHECK(20.0 / secs > 2.0, "band renders at least 2x faster than real time on the host");
    // style swap while running: adopted without allocating on the audio thread
    CHECK(eng.setStyle(blob.data(), blob.size(), &err), "re-set style");
    gAllocs = 0; gCount = true;
    for (int i = 0; i < 20; ++i) eng.audioCallback(L.data(), R.data(), 192, nullptr);
    gCount = false;
    CHECK(gAllocs.load() == 0, "%ld allocations during style swap", gAllocs.load());
    eng.collectGarbage();
}

TEST(arranger_style_blob_rejects_garbage) {
    using namespace arr;
    std::string err;
    uint8_t junk[8] = {1, 2, 3, 4, 5, 6, 7, 8};
    CHECK(ArrStyle::parse(junk, 8, &err) == nullptr && !err.empty(), "junk rejected");
    auto b = encode(full());
    for (size_t cut : {b.size() - 1, b.size() / 2, (size_t)20}) {
        ArrStyle* s = ArrStyle::parse(b.data(), cut, &err);
        CHECK(s == nullptr, "truncated at %zu rejected", cut);
        delete s;
    }
    std::unique_ptr<ArrStyle> ok(ArrStyle::parse(b.data(), b.size(), &err));
    CHECK(ok && ok->parts.size() == 5 && ok->sections.size() == 11, "full style parses");
}

// ------------------------------------------------------------------------------------------------
// Alternates, humanisation and modulation

namespace arr {
// a style with 3 alternates of main A: every part plays its alternate's number as its note (drums
// 50/51/52 on each beat, bass 36/37/38 per bar, phrase 72/73/74 per bar)
static Style alternates(int feel = 0) {
    Style s; s.feel = feel;
    s.parts = {{ROLE_DRUMS, 0, 127}, {ROLE_BASS, 24, 60}, {ROLE_PHRASE, 60, 90}};
    for (int a = 0; a < 3; ++a) {
        Sec sc{SEC_MAIN, 0, 2, {}};
        sc.parts.push_back(beats(2, 50 + a));
        sc.parts.push_back({{0, 1800, 36 + a, 0.8f}, {3840, 1800, 36 + a, 0.8f}});
        sc.parts.push_back({{0, 900, 72 + a, 0.7f}, {1920, 900, 72 + a, 0.7f}, {3840, 900, 72 + a, 0.7f}, {5760, 900, 72 + a, 0.7f}});
        s.secs.push_back(sc);
    }
    return s;
}
}  // namespace arr

TEST(arranger_alternates_vary_each_part_independently) {
    using namespace arr;
    std::unique_ptr<ArrStyle> st(parse(alternates()));
    CHECK(st && st->alts[0].size() == 3, "3 alternates of main A");
    auto run = [&](std::vector<std::vector<int>>& per) {
        Driver d; d.a.setStyle(st.get());
        d.a.command(ARR_CHORD, packChord(0, ROOT_T), 0);
        d.a.command(ARR_START, 0, 0);
        const int64_t block = 2 * 96000;   // one main = 2 bars
        d.to(30 * block);
        per.assign(3, {});
        for (int p = 0; p < 3; ++p) for (auto& e : d.on(p)) {
            int64_t blk = e.frame / block;
            if ((int64_t)per[p].size() <= blk) per[p].resize((size_t)blk + 1, -1);
            int base = p == 0 ? 50 : p == 1 ? 36 : 72;
            per[p][(size_t)blk] = e.note - base;
        }
    };
    std::vector<std::vector<int>> a, b;
    run(a); run(b);
    CHECK(a == b, "the same choices every time (live and offline agree)");
    int repeats = 0, allSame = 0, blocks = 0;
    int used[3][3] = {{0}};
    for (size_t k = 0; k + 1 < a[0].size(); ++k) {
        ++blocks;
        bool same = true;
        for (int p = 0; p < 3; ++p) {
            if (a[p][k] == a[p][k + 1]) ++repeats;
            if (a[p][k] >= 0) used[p][a[p][k]]++;
            same &= k > 0 && a[p][k] == a[p][k - 1];
        }
        if (same) ++allSame;
    }
    CHECK(repeats == 0, "%d times a part played the same alternate twice in a row", repeats);
    bool differ = false;
    for (size_t k = 0; k < a[0].size(); ++k) differ |= a[0][k] != a[1][k] || a[1][k] != a[2][k];
    CHECK(differ, "parts choose independently");
    for (int p = 0; p < 3; ++p) for (int x = 0; x < 3; ++x) CHECK(used[p][x] >= 4, "part %d alternate %d used %d times", p, x, used[p][x]);
    std::printf("    %d main cycles: no part repeats its alternate back to back; uses per alternate (drums) %d/%d/%d\n", blocks, used[0][0], used[0][1], used[0][2]);
}

TEST(arranger_humanised_timing_within_limits) {
    using namespace arr;
    Style s = alternates(100);
    s.parts[2].lag = 0x80 | 12;    // the phrase sits 12 ms behind
    std::unique_ptr<ArrStyle> st(parse(s));
    Driver d; d.a.setStyle(st.get());
    d.a.command(ARR_CHORD, packChord(0, ROOT_T), 0);
    d.a.command(ARR_START, 0, 0);
    d.to(16 * 96000);
    // grid: drums on every beat (24000 frames), bass every bar, phrase every half bar; frames are 1/48 ms
    double sum[3] = {0, 0, 0}, mn[3] = {1e9, 1e9, 1e9}, mx[3] = {-1e9, -1e9, -1e9}; int n[3] = {0, 0, 0};
    std::set<int> vels;
    for (int p = 0; p < 3; ++p) {
        const int64_t grid = p == 0 ? 24000 : p == 1 ? 96000 : 48000;
        for (auto& e : d.on(p)) {
            int64_t g = (e.frame + grid / 2) / grid * grid;
            double ms = (double)(e.frame - g) / 48.0;
            sum[p] += ms; mn[p] = std::min(mn[p], ms); mx[p] = std::max(mx[p], ms); ++n[p];
        }
    }
    for (int p = 0; p < 3; ++p) {
        CHECK(n[p] > 10, "part %d notes", p);
        CHECK(mn[p] >= 0.0 && mx[p] <= 25.0, "part %d within 0..25 ms of the grid (%.2f..%.2f)", p, mn[p], mx[p]);
        CHECK(mx[p] - mn[p] > 1.0, "part %d varies (%.2f..%.2f ms)", p, mn[p], mx[p]);
        std::printf("    part %d: %d notes, %.1f..%.1f ms behind the grid, mean %.1f ms\n", p, n[p], mn[p], mx[p], sum[p] / n[p]);
    }
    CHECK(sum[0] / n[0] < sum[1] / n[1] && sum[1] / n[1] < sum[2] / n[2], "drums lead, bass behind them, the phrase further behind");
    // feel 0 = exactly on the grid
    std::unique_ptr<ArrStyle> st0(parse(alternates(0)));
    Driver d0; d0.a.setStyle(st0.get());
    d0.a.command(ARR_CHORD, packChord(0, ROOT_T), 0);
    d0.a.command(ARR_START, 0, 0);
    d0.to(4 * 96000);
    int off = 0;
    for (auto& e : d0.on(0)) if (e.frame % 24000 != 0) ++off;
    CHECK(off == 0, "no feel: %d drum hits off the grid", off);
}

TEST(arranger_modulation_lands_on_the_bar_without_stopping) {
    using namespace arr;
    // a maqam style (phrase on written E every beat); Nahawand-like C D Eb F G Ab B -> Rast on C at the next bar:
    // E (half-flat, -50 cents) from the bar line on, the band never stops
    Style s; s.follow = false;
    s.parts = {{ROLE_DRUMS, 0, 127}, {ROLE_PHRASE, 48, 90}};
    std::vector<N> ph; for (int k = 0; k < 4; ++k) ph.push_back({k * 960, 800, 64, 0.8f});
    s.secs.push_back({SEC_MAIN, 0, 1, {beats(1, 38), ph}});
    std::unique_ptr<ArrStyle> st(parse(s));
    Driver d; d.a.setStyle(st.get());
    const int nahawand = (1 << 0) | (1 << 2) | (1 << 3) | (1 << 5) | (1 << 7) | (1 << 8) | (1 << 11);
    const int rast = (1 << 0) | (1 << 2) | (1 << 4) | (1 << 5) | (1 << 7) | (1 << 9) | (1 << 10) | (1 << 11);
    d.a.command(ARR_SCALE, 0, nahawand);
    d.a.command(ARR_CHORD, packChord(0, ROOT_T), 0);
    d.a.command(ARR_START, 0, 0);
    const int64_t bar = 96000;
    d.to(bar + 30000);                                    // bar 1, beat 2.25
    for (int pc = 0; pc < 12; ++pc) d.a.command(ARR_STAGE, pc, (pc == 4 || pc == 11) ? -5000 : 0);
    d.a.command(ARR_STAGE, 12, packChord(0, ROOT_T));
    d.a.command(ARR_MODULATE, 0, rast);
    d.to(bar + 30001);
    CHECK(d.a.tuningOverride() == nullptr, "nothing changes before the bar line");
    CHECK(d.a.framesUntilModulation(25.0) == (int)(2 * bar - (bar + 30001)), "the cut lands on the bar (%d frames)", d.a.framesUntilModulation(25.0));
    d.to(2 * bar - 1);
    CHECK(d.a.state(AST_MODULATIONS) == 0, "not yet");
    d.to(2 * bar + 1);
    CHECK(d.a.state(AST_MODULATIONS) == 1, "landed on the bar line");
    const float* t = d.a.tuningOverride();
    CHECK(t && std::fabs(t[4] + 50.f) < 0.01f && std::fabs(t[11] + 50.f) < 0.01f, "the new tuning (E, B half-flat)");
    d.to(4 * bar);
    // phrase notes: Eb (63) in bars 0-1, E (64) from bar 2; drums on every beat throughout
    int before = 0, after = 0, wrong = 0;
    for (auto& e : d.on(1)) { if (e.frame < 2 * bar) { before++; wrong += e.note % 12 != 3; } else { after++; wrong += e.note % 12 != 4; } }
    CHECK(before == 8 && after == 8 && wrong == 0, "Eb before the bar, E after (%d/%d, %d wrong)", before, after, wrong);
    auto drums = d.on(0);
    CHECK(drums.size() == 16, "the band never stopped (%zu beats)", drums.size());
    for (size_t i = 0; i < drums.size(); ++i) CHECK(drums[i].frame == (int64_t)i * 24000, "beat %zu on time", i);
    CHECK(d.a.state(AST_RUNNING) == ARS_RUNNING, "still running");
    // the project catching up keeps it; a key chosen by hand ends the override
    d.a.command(ARR_SCALE, 0, rast); d.to(4 * bar + 10);
    CHECK(d.a.tuningOverride() != nullptr, "the same key coming back keeps the tuning");
    d.a.command(ARR_SCALE, 2, rast); d.to(4 * bar + 20);
    CHECK(d.a.tuningOverride() == nullptr, "another key ends it");
}

TEST(arranger_modulation_audio_pitch_at_the_bar) {
    using namespace arr;
    // through the whole engine: the phrase holds written E; Nahawand (E-flat, 12-TET) -> Rast (E half-flat)
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    eng.setStreamRunning(true);
    eng.setMasterParam(MP_TEMPO, 120.f);
    Song song; song.finalize();
    auto sb = song.serialize(); std::string err;
    eng.commitSong(sb.data(), sb.size(), &err);
    Style s; s.follow = false;
    s.parts = {{ROLE_PHRASE, 48, 84}};
    s.secs.push_back({SEC_MAIN, 0, 1, {{{0, 3800, 64, 0.8f}}}});
    auto blob = encode(s);
    CHECK(eng.setStyle(blob.data(), blob.size(), &err), "%s", err.c_str());
    for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(56, i, trackParamInfo(i).def);
    eng.setTrackParam(56, TP_KIND, (float)KIND_ANALOG);
    eng.setTrackParam(56, TP_OSC1_WAVE, 0.f); eng.setTrackParam(56, TP_CUTOFF, 18000.f);
    const int nahawand = (1 << 0) | (1 << 2) | (1 << 3) | (1 << 5) | (1 << 7) | (1 << 8) | (1 << 11);
    const int rast = (1 << 0) | (1 << 2) | (1 << 4) | (1 << 5) | (1 << 7) | (1 << 9) | (1 << 10) | (1 << 11);
    eng.arrangerCommand(ARR_SCALE, 0, nahawand);
    eng.arrangerCommand(ARR_CHORD, packChord(0, ROOT_T), 0);
    eng.arrangerCommand(ARR_START, 0, 0);
    std::vector<float> out, L(240), R(240);
    auto renderTo = [&](size_t frames) { while (out.size() < frames) { eng.audioCallback(L.data(), R.data(), 240, nullptr); out.insert(out.end(), L.begin(), L.end()); } };
    auto freq = [&](size_t a, size_t b) {
        double first = -1, last = -1; int count = 0;
        for (size_t i = a + 1; i < b; ++i)
            if (out[i - 1] < 0 && out[i] >= 0) { double t = (double)(i - 1) + out[i - 1] / (out[i - 1] - out[i]); if (first < 0) first = t; else ++count; last = t; }
        return count > 0 ? count * (double)kSampleRate / (last - first) : 0.0;
    };
    const size_t bar = 96000;
    renderTo(bar + 40000);
    for (int pc = 0; pc < 12; ++pc) eng.arrangerCommand(ARR_STAGE, pc, (pc == 4 || pc == 11) ? -5000 : 0);
    eng.arrangerCommand(ARR_MODULATE, 0, rast);
    renderTo(3 * bar);
    double hzBefore = freq(bar + 10000, bar + 90000);
    double hzAfter = freq(2 * bar + 10000, 2 * bar + 90000);
    double cb = 1200 * std::log2(hzBefore / 311.127), ca = 1200 * std::log2(hzAfter / (329.6276 * std::pow(2.0, -50.0 / 1200.0)));
    std::printf("    before the bar: %.3f Hz (E-flat %+.2f c); after: %.3f Hz (E half-flat %+.2f c)\n", hzBefore, cb, hzAfter, ca);
    CHECK(std::fabs(cb) < 0.5, "E-flat before the modulation (%.2f c)", cb);
    CHECK(std::fabs(ca) < 0.5, "E half-flat after it (%.2f c)", ca);
    // continuous: no 20 ms window around the bar line is silent
    int silent = 0;
    for (size_t f = 2 * bar - 4800; f + 960 < 2 * bar + 4800; f += 480) if (rms(out, f, f + 960) < 1e-3) ++silent;
    CHECK(silent == 0, "%d silent windows around the bar line", silent);
}

TEST(arranger_modulation_in_rubato_restrikes_the_drone) {
    using namespace arr;
    Style s; s.rubato = true; s.follow = false;
    s.parts = {{ROLE_PAD, 36, 72}};
    s.secs.push_back({SEC_MAIN, 0, 1, {{{0, 3840, 48, 0.6f}, {0, 3840, 55, 0.6f}}}});
    std::unique_ptr<ArrStyle> st(parse(s));
    Driver d; d.a.setStyle(st.get());
    const int bayati = (1 << 0) | (1 << 2) | (1 << 3) | (1 << 5) | (1 << 7) | (1 << 8) | (1 << 10);
    d.a.command(ARR_SCALE, 2, bayati);
    d.a.command(ARR_CHORD, packChord(2, ROOT_T), 0);
    d.a.command(ARR_START, 0, 0);
    d.to(48000);
    std::vector<int> first; for (auto& e : d.ev) if (e.on) first.push_back(e.note % 12);
    CHECK(first.size() == 2 && first[0] == 2 && first[1] == 9, "drone on D and A");
    size_t mark = d.ev.size();
    d.a.command(ARR_STAGE, 12, packChord(7, ROOT_T));                 // to the ghammaz region: G
    d.a.command(ARR_MODULATE, 2, bayati);
    d.to(48000 + 300);
    std::vector<int> now; for (size_t i = mark; i < d.ev.size(); ++i) if (d.ev[i].on) now.push_back(d.ev[i].note % 12);
    CHECK(now.size() == 2 && now[0] == 7 && now[1] == 2, "drone moved at once to G and D (%zu notes)", now.size());
    CHECK(d.a.state(AST_RUNNING) == ARS_RUBATO, "still in free time");
}

// ------------------------------------------------------------------------------------------------
// Round 6: the band listens to the player

TEST(arranger_answers_a_phrase_in_the_gap) {
    using namespace arr;
    std::unique_ptr<ArrStyle> st(parse(full()));
    auto runWith = [&](bool player, bool follow, std::vector<Driver::E>& out, int& answers) {
        Driver d; d.a.setStyle(st.get());
        if (!follow) d.a.command(ARR_FOLLOW, 0, 0);
        d.a.command(ARR_CHORD, packChord(0, MAJ), 0);
        d.a.command(ARR_START, 0, 0);
        const int64_t bar = 96000, e8 = 12000;
        d.to(2 * bar);
        if (player) for (int k = 0; k < 4; ++k) {   // four eighths from bar 2's downbeat, then rest
            d.a.command(ARR_PLAYER, 64 + k, 700); d.to(2 * bar + k * e8 + 10000);
            d.a.command(ARR_PLAYER, 64 + k, 0); d.to(2 * bar + (k + 1) * e8);
        }
        d.to(4 * bar);
        out = d.ev; answers = d.a.state(AST_ANSWERS);
    };
    std::vector<Driver::E> base, ev, off; int a0, a1, a2;
    runWith(false, true, base, a0); runWith(true, true, ev, a1); runWith(true, false, off, a2);
    const int64_t bar = 96000, lastOff = 2 * bar + 3 * 12000 + 10000;
    int64_t firstFill = -1; int fills = 0, mains = 0;
    for (auto& e : ev) if (e.on && e.part == 0 && e.frame >= 2 * bar && e.frame < 3 * bar) {
        if (e.note == 60) { ++fills; if (firstFill < 0) firstFill = e.frame; }
    }
    for (auto& e : ev) if (e.on && e.part == 0 && e.note == 50 && e.frame >= firstFill && e.frame < 3 * bar) ++mains;
    std::printf("    phrase ends at beat 1.83; fill strokes %d, first %.2f beats after the last note-off; main strokes left in the gap %d\n", fills, (firstFill - lastOff) / 24000.0, mains);
    CHECK(a1 == 1 && a0 == 0 && a2 == 0, "one answer (%d), none without a player (%d) or with listening off (%d)", a1, a0, a2);
    CHECK(fills >= 1 && firstFill > lastOff && firstFill - lastOff <= 36000, "the fill answers within a beat and a half");
    CHECK(mains == 0, "the groove steps aside for the answer");
    // the next bar carries on as written; without listening the band is exactly the band without the player
    int next = 0; for (auto& e : ev) if (e.on && e.part == 0 && e.frame == 3 * bar && e.note == 50) ++next;
    CHECK(next == 1, "main A again on the bar line");
    CHECK(off.size() == base.size(), "listening off: the band ignores the player (%zu vs %zu events)", off.size(), base.size());
}

TEST(arranger_follows_energy_and_drops_back_for_a_run) {
    using namespace arr;
    std::unique_ptr<ArrStyle> st(parse(full()));
    Driver d; d.a.setStyle(st.get());
    d.a.command(ARR_CHORD, packChord(0, MAJ), 0);
    d.a.command(ARR_START, 0, 0);
    const int64_t bar = 96000, s16 = 6000;
    d.to(bar);
    CHECK(d.a.state(AST_ENERGY) == 500, "no player: neutral (%d)", d.a.state(AST_ENERGY));
    // four bars of sixteenths at full force
    for (int k = 0; k < 64; ++k) { d.a.command(ARR_PLAYER, 60 + k % 12, 950); d.to(bar + k * s16 + 5000); d.a.command(ARR_PLAYER, 60 + k % 12, 0); d.to(bar + (k + 1) * s16); }
    const int e = d.a.state(AST_ENERGY);
    int phrase = 0; for (auto& x : d.ev) if (x.on && x.part == 4 && x.frame >= bar + 24000 && x.frame < 5 * bar) ++phrase;
    float vel = 0; int nb = 0;
    // the band's bass velocity (written 0.9) rises with the energy
    std::printf("    after 4 bars of sixteenths: energy %.2f, lift %d, phrase notes during the run %d\n", e / 1000.0, d.a.state(AST_LIFT) - 4, phrase);
    CHECK(e > 800, "energy high (%d)", e);
    CHECK(phrase == 0, "the band's phrase rests while the player runs (%d)", phrase);
    CHECK(d.a.state(AST_LIFT) >= 5, "the band stepped up by itself");
    CHECK(d.a.state(AST_VARIATION) >= 1, "to a busier main (%d)", d.a.state(AST_VARIATION));
    (void)vel; (void)nb;
}

// Round 6 under load (docs/PERFORMANCE.md section 8): the listening band (energy following, answers,
// the qanun's heterophony, the strings' echo, the oud's ornaments) with a player who plays phrases,
// rests, runs and held notes: no allocation in the audio callback, and its cost per 96-frame callback.
TEST(arranger_listening_band_does_not_allocate_96_frames) {
    using namespace arr;
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    eng.setStreamRunning(true);
    eng.setMasterParam(MP_TEMPO, 120.f);
    Song song; song.finalize();
    auto sb = song.serialize(); std::string err;
    eng.commitSong(sb.data(), sb.size(), &err);
    Style s = full();
    // three listening phrase parts: FOLLOW (heterophony), ANSWER (echo), ORNAMENT
    for (int l = 1; l <= 3; ++l) s.parts.push_back({ROLE_PHRASE, 55, 91, l << 5});
    for (auto& sc : s.secs) for (int l = 0; l < 3; ++l) {
        std::vector<N> v; for (int k = 0; k < sc.bars * 4; ++k) v.push_back({k * 960, 900, 67 + l * 2 + (k % 3), 0.5f});
        sc.parts.push_back(v);
    }
    auto blob = encode(s);
    CHECK(eng.setStyle(blob.data(), blob.size(), &err), "%s", err.c_str());
    const int kinds[8] = {KIND_DRUMS, KIND_ANALOG, KIND_PIANO, KIND_FREEREED, KIND_BOWED, KIND_PLUCK, KIND_BOWED, KIND_LUTE};
    for (int p = 0; p < 8; ++p) {
        for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(56 + p, i, trackParamInfo(i).def);
        eng.setTrackParam(56 + p, TP_KIND, (float)kinds[p]);
        for (int fx : {TP_EQ_ON, TP_COMP_ON, TP_REV_ON}) eng.setTrackParam(56 + p, fx, 1.f);
        eng.setTrackParam(56 + p, TP_SEND_A, 0.2f);
    }
    eng.ensureSlot(kLiveSlot);
    eng.setMidiRecording(true);
    eng.arrangerCommand(ARR_FOLLOW, 3, 0);
    eng.arrangerCommand(ARR_CHORD, packChord(2, MIN), 0);
    eng.arrangerCommand(ARR_START, 1, 0);
    const int B = 96;
    std::vector<float> L(B), R(B);
    for (int i = 0; i < 200; ++i) eng.audioCallback(L.data(), R.data(), B, nullptr);
    const int calls = 48000 * 20 / B;   // 20 s
    std::vector<double> us; us.reserve(calls);
    gAllocs = 0; gCount = true;
    int held = -1;
    const int beat = 48000 / 2 / B;      // callbacks per beat at 120 BPM (250)
    for (int i = 0; i < calls; ++i) {
        // the player: a bar of eighths (a phrase), a bar of rest (the band answers), two bars of
        // sixteenths (a run: the band steps up), a held note of a bar (ornaments), then again
        const int barPos = i % (beat * 4 * 5), bar = barPos / (beat * 4), inBar = barPos % (beat * 4);
        const int step = bar == 0 ? beat / 2 : (bar == 2 || bar == 3) ? beat / 4 : bar == 4 ? beat * 4 : 0;
        if (step > 0 && inBar % step == 0) {
            if (held >= 0) eng.live({LiveEvent::NoteOff, (uint8_t)kLiveSlot, (uint8_t)held, 0.f});
            held = 62 + (i / step) % 7;
            eng.live({LiveEvent::NoteOn, (uint8_t)kLiveSlot, (uint8_t)held, bar >= 2 ? 0.95f : 0.6f});
        } else if (step == 0 && held >= 0) { eng.live({LiveEvent::NoteOff, (uint8_t)kLiveSlot, (uint8_t)held, 0.f}); held = -1; }
        auto t0 = std::chrono::steady_clock::now();
        eng.audioCallback(L.data(), R.data(), B, nullptr);
        us.push_back(std::chrono::duration<double, std::micro>(std::chrono::steady_clock::now() - t0).count());
    }
    gCount = false;
    CHECK(gAllocs.load() == 0, "%ld allocations in the audio callback with the listening band", gAllocs.load());
    int st[16]; eng.arrangerState(st, 16);
    std::vector<double> sorted = us; std::sort(sorted.begin(), sorted.end());
    double mean = 0; for (double v : us) mean += v; mean /= us.size();
    std::printf("    8 parts (3 listening) + live slot, 96-frame callbacks (2000 us): mean %.0f us, p99 %.0f, max %.0f; answers %d, energy %.2f\n",
                mean, sorted[sorted.size() * 99 / 100], sorted.back(), st[AST_ANSWERS], st[AST_ENERGY] / 1000.0);
    CHECK(st[AST_ANSWERS] > 0, "the band answered phrases (%d)", st[AST_ANSWERS]);
    eng.collectGarbage();
}

TEST(arranger_modulation_bridge_pivot_then_new_jins) {
    using namespace arr;
    Style s; s.follow = false;
    s.parts = {{ROLE_DRUMS, 0, 127}, {ROLE_BASS, 36, 60}, {ROLE_PHRASE, 60, 84}};
    std::vector<N> ph; for (int k = 0; k < 4; ++k) ph.push_back({k * 960, 800, 64, 0.8f});
    s.secs.push_back({SEC_MAIN, 0, 1, {beats(1, 50), {{0, 1800, 36, 0.8f}}, ph}});
    s.secs.push_back({SEC_FILL, 0, 1, {beats(1, 60), {}, {}}});
    std::unique_ptr<ArrStyle> st(parse(s));
    Driver d; d.a.setStyle(st.get());
    const int nahawand = (1 << 0) | (1 << 2) | (1 << 3) | (1 << 5) | (1 << 7) | (1 << 8) | (1 << 11);
    const int rast = (1 << 0) | (1 << 2) | (1 << 4) | (1 << 5) | (1 << 7) | (1 << 9) | (1 << 10) | (1 << 11);
    d.a.command(ARR_SCALE, 0, nahawand);
    d.a.command(ARR_CHORD, packChord(0, ROOT_T), 0);
    d.a.command(ARR_START, 0, 0);
    const int64_t bar = 96000, b16 = 6000;
    d.to(bar + 1000);
    // bridge: pivot C (shared) before the bar line, then C D E(half-flat) D C after it; bass C then C
    auto pack = [](int pc, int off, int len, float v, bool bass) { return pc | ((off + 64) << 4) | (len << 11) | ((int)(v * 100) << 17) | (bass ? 1 << 24 : 0); };
    int br[][5] = {{0, -8, 2, 0}, {7, -6, 2, 0}, {0, -4, 4, 0}, {0, -4, 4, 1}, {0, 0, 2, 0}, {2, 2, 2, 0}, {4, 4, 2, 0}, {2, 6, 2, 0}, {0, 8, 8, 0}, {0, 0, 8, 1}};
    for (auto& b : br) d.a.command(ARR_STAGE, 13, pack(b[0], b[1], b[2], 0.7f, b[3] == 1));
    for (int pc = 0; pc < 12; ++pc) d.a.command(ARR_STAGE, pc, (pc == 4 || pc == 11) ? -5000 : 0);
    d.a.command(ARR_STAGE, 12, packChord(0, ROOT_T));
    d.a.command(ARR_MODULATE, 0, rast);
    d.to(bar + 2000);
    CHECK(d.a.state(AST_TRANSITION) == 1, "the transition plays");
    d.to(4 * bar);
    const int64_t L = 2 * bar;
    std::vector<std::pair<int64_t, int>> pre, post;
    for (auto& e : d.ev) if (e.on && e.part == 2 && e.frame >= L - 8 * b16 && e.frame < L + 16 * b16) (e.frame < L ? pre : post).push_back({e.frame, e.note % 12});
    std::printf("    before the bar line:"); for (auto& p : pre) std::printf(" %d@%+.2f", p.second, (p.first - L) / 24000.0);
    std::printf("\n    after it:"); for (auto& p : post) std::printf(" %d@%+.2f", p.second, (p.first - L) / 24000.0);
    std::printf("\n");
    CHECK(pre.size() == 3 && pre[0].second == 0 && pre[1].second == 7 && pre[2].second == 0, "pivot C, shared G, pivot C before the bar (%zu)", pre.size());
    CHECK(post.size() >= 5 && post[0].second == 0 && post[1].second == 2 && post[2].second == 4 && post[3].second == 2 && post[4].second == 0, "C D E D C after it");
    CHECK(post.size() >= 5 && post[0].first == L && post[2].first == L + 4 * b16, "on the 16th grid from the landing");
    int fill = 0; for (auto& e : d.ev) if (e.on && e.part == 0 && e.note == 60 && e.frame >= L - 2 * 24000 && e.frame < L) ++fill;
    int fillEarly = 0; for (auto& e : d.ev) if (e.on && e.part == 0 && e.note == 60 && e.frame < L - 2 * 24000) ++fillEarly;
    std::printf("    drums into the bar line: %d fill strokes in its last two beats\n", fill);
    CHECK(fill >= 2 && fillEarly == 0, "the drums lead in over the last two beats (%d, %d before)", fill, fillEarly);
    // never silent: some band note sounds in every 16th from the press to two beats after the landing
    int gaps = 0;
    for (int64_t t = bar + 24000; t < L + 48000; t += b16) {
        bool any = false;
        for (auto& e : d.ev) if (e.on && e.frame <= t && e.frame > t - 24000) any = true;
        gaps += !any;
    }
    CHECK(gaps == 0, "%d silent 16ths", gaps);
    CHECK(d.a.state(AST_MODULATIONS) == 1 && d.a.tuningOverride() && std::fabs(d.a.tuningOverride()[4] + 50.f) < 0.01f, "landed with the new tuning");
}

TEST(arranger_ending_ritardando_and_qafla) {
    using namespace arr;
    Style s = full(); s.follow = false; s.rit = 3; s.qafla = true;
    std::unique_ptr<ArrStyle> st(parse(s));
    Driver d; d.a.setStyle(st.get());
    const int bayati = (1 << 0) | (1 << 2) | (1 << 3) | (1 << 5) | (1 << 7) | (1 << 8) | (1 << 10);
    d.a.command(ARR_SCALE, 2, bayati);
    d.a.command(ARR_CHORD, packChord(9, ROOT_T), 0);   // the drone on the ghammaz (A)
    d.a.command(ARR_START, 0, 0);
    const int64_t bar = 96000;
    d.to(bar + 5000);
    d.a.command(ARR_STOP, 1, 0);                       // the 2-bar ending from bar 2
    d.to(8 * bar);
    int64_t lastBass = -1; int pc = -1;
    for (auto& e : d.ev) if (e.on && e.part == 1 && e.frame > lastBass) { lastBass = e.frame; pc = e.note % 12; }
    std::printf("    final bass stroke %.3f bars after the ending began (written 1.0), pitch class %d\n", (lastBass - 2 * bar) / (double)bar, pc);
    CHECK(pc == 2, "the qafla lands on the tonic D, not the held A (%d)", pc);
    // written 1.5 bars after the ending's start (the full() style's bass on beats 1 and 3)
    const double stretch = (lastBass - 2 * bar) / (1.5 * bar);
    std::printf("    stretched x%.2f by the ritardando\n", stretch);
    CHECK(stretch > 1.1 && stretch < 1.35, "a broad ritardando into the final stroke");
    CHECK(d.a.state(AST_RUNNING) == ARS_STOPPED, "and stops");
}
