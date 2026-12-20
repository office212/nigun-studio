// ---------------------------------------------------------------- hand percussion (Drums.cpp)
// The synthesised Arabic percussion measured as instruments: each stroke against the recording it is
// modelled on (VCSL darbuka, CC0), strokes measurably distinct, 16 repeated hits that differ within
// musical limits, left and right hands that differ, rolls that follow the note length without
// clicks, levels that match the recorded strokes, no allocation, CPU per voice. docs/PERCUSSION.md.
#include "Fft.h"

namespace {
using PNotes = std::vector<std::tuple<int64_t, int64_t, int, float>>;
constexpr float kOrientalKit = 7.f / 8.f;   // knob position of the oriental kit (aluminium darbuka)
constexpr int64_t kTicksPerSec = 1920;      // at 120 bpm

std::vector<float> percRender(const PNotes& notes, float kit = kOrientalKit, int set = 0, float tail = 1.f) {
    ParamStore ps; SamplePool pool;
    setDefaults(ps, 0, KIND_DRUMS);
    ps.track[0][TP_K1].store(kit);
    ps.track[0][TP_SMP_SET].store((float)set);
    int64_t end = 0;
    for (auto& [on, len, n, v] : notes) end = std::max(end, on + len);
    Song s = makeSong({noteTrack(0, KIND_DRUMS, notes)});
    auto r = offline(s, ps, pool, end, tail);
    std::vector<float> m(r.L.size());
    for (size_t i = 0; i < m.size(); ++i) m[i] = 0.5f * (r.L[i] + r.R[i]);
    return m;
}
size_t onsetAt(const std::vector<float>& x, size_t from, size_t to) {
    float pk = 0; for (size_t i = from; i < std::min(to, x.size()); ++i) pk = std::max(pk, std::fabs(x[i]));
    for (size_t i = from; i < std::min(to, x.size()); ++i) if (std::fabs(x[i]) > 0.05f * pk) return i;
    return from;
}
// power in 1/3-octave bands, 50 Hz .. 16 kHz, dB, from an 8192-point FFT of [a, a+n)
std::vector<double> thirdOctaves(const std::vector<float>& x, size_t a, size_t n = 7200) {
    std::vector<std::complex<float>> buf(8192);
    for (size_t i = 0; i < n && a + i < x.size(); ++i) buf[i] = x[a + i] * (0.5f - 0.5f * std::cos(kTwoPi * (i + 0.5f) / n));
    fft(buf, false);
    std::vector<double> bands;
    for (double fc = 50; fc < 16000; fc *= std::pow(2.0, 1.0 / 3)) {
        double lo = fc / std::pow(2.0, 1.0 / 6), hi = fc * std::pow(2.0, 1.0 / 6), p = 1e-20;
        for (int k = (int)(lo * 8192 / kSampleRate); k <= (int)(hi * 8192 / kSampleRate) && k < 4096; ++k) p += std::norm(buf[k]);
        bands.push_back(10 * std::log10(p));
    }
    return bands;
}
// spectral shape distance: RMS dB difference of the band levels after removing the overall level,
// counting only bands within 50 dB of the louder spectrum's strongest band
double shapeDistance(const std::vector<double>& a, const std::vector<double>& b) {
    double top = -1e9; for (size_t i = 0; i < a.size(); ++i) top = std::max(top, std::max(a[i], b[i]));
    double ma = 0, mb = 0; int c = 0;
    for (size_t i = 0; i < a.size(); ++i) if (std::max(a[i], b[i]) > top - 50) { ma += a[i]; mb += b[i]; ++c; }
    ma /= std::max(c, 1); mb /= std::max(c, 1);
    double s = 0;
    for (size_t i = 0; i < a.size(); ++i) if (std::max(a[i], b[i]) > top - 50) { double d = (a[i] - ma) - (b[i] - mb); s += d * d; }
    return std::sqrt(s / std::max(c, 1));
}
// seconds from the peak of the 5 ms RMS envelope until it has fallen by drop dB
double decayTime(const std::vector<float>& x, size_t a, double drop) {
    const size_t w = 240;
    std::vector<double> env;
    for (size_t i = a; i + w < x.size(); i += w) env.push_back(rms(x, i, i + w));
    size_t pk = 0; for (size_t i = 0; i < env.size() && i < 20; ++i) if (env[i] > env[pk]) pk = i;
    for (size_t i = pk; i < env.size(); ++i) if (db(env[i]) < db(env[pk]) - drop) return (i - pk) * (double)w / kSampleRate;
    return env.size() * (double)w / kSampleRate;
}
// strongest frequency within +-6 % of f in a 40 ms window at a (Goertzel scan, 0.1 % steps)
double peakNear(const std::vector<float>& x, size_t a, double f, size_t n = 1920) {
    double best = 0, bf = f;
    for (double r = 0.94; r <= 1.06; r += 0.001) { double m = goertzel(x, (float)(f * r), a, a + n); if (m > best) { best = m; bf = f * r; } }
    return bf;
}
// magnitude-weighted centroid on linear FFT bins (40 Hz - 16 kHz) of [a, a+n), as the analysis of the
// recordings measured it
double fftCentroid(const std::vector<float>& x, size_t a, size_t n = 2400) {
    std::vector<std::complex<float>> buf(8192);
    for (size_t i = 0; i < n && a + i < x.size(); ++i) buf[i] = x[a + i];
    fft(buf, false);
    double num = 0, den = 0;
    for (int k = (int)(40.0 * 8192 / kSampleRate); k < (int)(16000.0 * 8192 / kSampleRate); ++k) {
        double f = k * (double)kSampleRate / 8192, m = std::abs(buf[k]); num += f * m; den += m;
    }
    return den > 0 ? num / den : 0;
}
// stroke onsets: rises of > 8 dB in the 2 ms envelope of the differentiated signal (contact noise
// and attacks), at least 25 ms apart
std::vector<double> strokeOnsets(const std::vector<float>& x) {
    const size_t w = 96;
    std::vector<double> env;
    for (size_t i = 1; i + w < x.size(); i += w) { double s = 0; for (size_t k = i; k < i + w; ++k) s += (double)(x[k] - x[k - 1]) * (x[k] - x[k - 1]); env.push_back(10 * std::log10(s / w + 1e-20)); }
    const double top = *std::max_element(env.begin(), env.end());
    std::vector<double> on; double last = -1;
    for (size_t i = 4; i < env.size(); ++i) {
        double lo = std::min(std::min(env[i - 1], env[i - 2]), std::min(env[i - 3], env[i - 4]));
        double t = i * (double)w / kSampleRate;
        if (env[i] > lo + 8 && env[i] > top - 30 && (last < 0 || t - last > 0.025)) { on.push_back(t); last = t; }
    }
    return on;
}
double levelDb(const std::vector<float>& x, size_t a, double seconds) { return db(rms(x, a, a + (size_t)(seconds * kSampleRate))); }
struct Stroke { int note; const char* name; };
}  // namespace

TEST(percussion_strokes_measured_against_the_recordings) {
    // One hit each (velocity 0.9, oriental kit, no sample pack): centroid of the first 50 ms, decay
    // to -20 / -40 dB, partials. The darbuka strokes are compared with the VCSL darbuka recordings the
    // model was measured from (scripts in docs/PERCUSSION.md): doum 144 Hz, centroid ~1.6-2.1 kHz,
    // T20 ~330 ms; tek T20 ~64 ms; ka ~43 ms; slap centroid ~2.7 kHz.
    const Stroke strokes[] = {{84, "darbuka doum"}, {85, "darbuka tek"}, {86, "darbuka ka"}, {87, "darbuka slap"}, {108, "darbuka pop"},
                              {111, "doholla"}, {96, "riq doum"}, {97, "riq tak"}, {116, "riq tik"}, {88, "riq jingles"},
                              {98, "daf doum"}, {99, "daf tak"}, {101, "bendir doum"}, {102, "bendir tak"}, {103, "mazhar doum"},
                              {104, "mazhar jingles"}, {114, "katem doum"}, {115, "katem tak"}, {112, "tabl doum"}, {113, "tabl tak"},
                              {105, "sagat open"}, {106, "sagat closed"}};
    std::map<int, double> cen, t20;
    for (const auto& st : strokes) {
        auto x = percRender({{0, 240, st.note, 0.9f}});
        size_t a = onsetAt(x, 0, 9600);
        cen[st.note] = fftCentroid(x, a, 2400);
        t20[st.note] = decayTime(x, a, 20);
        double t40 = decayTime(x, a, 40);
        std::printf("    %-15s centroid %5.0f Hz  T20 %4.0f ms  T40 %5.0f ms  level %5.1f dB\n", st.name, cen[st.note], t20[st.note] * 1000,
                    t40 * 1000, levelDb(x, a, 0.3));
        CHECK(peak(x) > 0.003f && peak(x) < 1.f, "%s peak %.3f", st.name, peak(x));
    }
    // darbuka against the recordings
    auto doum = percRender({{0, 240, 84, 0.9f}});
    size_t a = onsetAt(doum, 0, 9600);
    const double f0 = peakNear(doum, a + 4800, 144.0);
    std::printf("    darbuka doum fundamental %.1f Hz (VCSL 144)\n", f0);
    CHECK(std::fabs(f0 / 144.0 - 1) < 0.03, "doum fundamental %.1f Hz", f0);
    CHECK(cen[84] > 1200 && cen[84] < 2400, "doum centroid %.0f", cen[84]);
    CHECK(t20[84] > 0.2 && t20[84] < 0.5, "doum T20 %.3f", t20[84]);
    CHECK(t20[85] > 0.04 && t20[85] < 0.12, "tek T20 %.3f", t20[85]);
    CHECK(t20[86] > 0.03 && t20[86] < t20[85] * 1.3, "ka T20 %.3f (tek %.3f)", t20[86], t20[85]);
    CHECK(cen[87] > 2000 && cen[87] < 3500, "slap centroid %.0f", cen[87]);
    CHECK(cen[85] > cen[84] && cen[87] > cen[84], "tek and slap brighter than doum");
    // tek's partials sit where the recording's do: 729 and 1079 Hz are among the strongest
    auto tek = percRender({{0, 240, 85, 0.9f}});
    a = onsetAt(tek, 0, 9600);
    const double g729 = goertzel(tek, 729, a, a + 4800), g1079 = goertzel(tek, 1079, a, a + 4800), g144 = goertzel(tek, 144, a, a + 4800);
    const double g600 = goertzel(tek, 600, a, a + 4800);
    CHECK(g729 > 3 * g600 && g1079 > 3 * g600, "tek partials 729/1079 Hz stand out (%.4f %.4f vs %.4f)", g729, g1079, g600);
    CHECK(g144 < 0.3 * g729, "a rim stroke barely moves the (0,1) mode (%.4f vs %.4f)", g144, g729);
    // frame drums and tabl: the pitch drops as the head settles (tension modulation); the darbuka's
    // doum hardly at all (the recording: 145 -> 143.5 Hz)
    struct Gl { int note; double f; double minDrop, maxDrop; } gl[] = {{84, 144, 0.0, 0.03}, {98, 66, 0.01, 0.12}, {114, 58, 0.01, 0.12},
                                                                     {112, 55, 0.01, 0.15}};
    for (auto& g : gl) {
        auto x = percRender({{0, 240, g.note, 1.f}});
        size_t o = onsetAt(x, 0, 9600);
        double early = peakNear(x, o + 240, g.f, 2400), late = peakNear(x, o + 12000, g.f, 2400);
        double drop = early / late - 1;
        std::printf("    note %d pitch glide %.1f -> %.1f Hz (%.1f %%)\n", g.note, early, late, drop * 100);
        CHECK(drop >= g.minDrop - 1e-9 && drop <= g.maxDrop, "note %d glide %.3f", g.note, drop);
    }
    // the jingles ring in the brass range of the recorded tambourine (6.3-6.6 kHz cluster)
    CHECK(cen[88] > 5000 && cen[88] < 12000, "riq jingles centroid %.0f", cen[88]);
    CHECK(t20[106] < 0.25 * t20[105], "closed sagat %.3f s vs open %.3f s", t20[106], t20[105]);
}

TEST(percussion_strokes_are_distinct) {
    // shape distance (dB, level removed) between the strokes of one instrument
    const int groups[][5] = {{84, 85, 86, 87, 108}, {96, 97, 116, 88, 0}, {98, 99, 100, 0, 0}, {101, 102, 0, 0, 0}, {114, 115, 0, 0, 0},
                             {112, 113, 0, 0, 0}, {105, 106, 0, 0, 0}};
    double worst = 1e9;
    for (auto& g : groups) {
        std::vector<std::vector<double>> sp;
        std::vector<int> ns;
        for (int n : g) if (n) { auto x = percRender({{0, 240, n, 0.9f}}); sp.push_back(thirdOctaves(x, onsetAt(x, 0, 9600))); ns.push_back(n); }
        for (size_t i = 0; i < sp.size(); ++i)
            for (size_t j = i + 1; j < sp.size(); ++j) {
                double d = shapeDistance(sp[i], sp[j]);
                worst = std::min(worst, d);
                CHECK(d > 3.0, "strokes %d and %d differ by only %.1f dB", ns[i], ns[j], d);
            }
    }
    std::printf("    closest pair of strokes on one instrument: %.1f dB spectral distance\n", worst);
}

TEST(percussion_repeated_hits_vary_within_limits) {
    // 16 hits of one stroke, 300 ms apart (slow enough that the natural hand plays them all): each hit
    // differs from the last in spectrum and level, but stays the same stroke.
    for (int note : {84, 85, 86, 87, 97, 98, 105, 112}) {
        PNotes ns;
        for (int k = 0; k < 16; ++k) ns.push_back({k * 576, 60, note, 0.8f});
        auto x = percRender(ns, kOrientalKit, 0, 0.5f);
        std::vector<std::vector<double>> sp; std::vector<double> lv, f;
        for (int k = 0; k < 16; ++k) {
            size_t a = onsetAt(x, (size_t)(k * 576 * spt(120)), (size_t)((k * 576 + 200) * spt(120)));
            sp.push_back(thirdOctaves(x, a, 4800));
            lv.push_back(levelDb(x, a, 0.08));
        }
        double dsum = 0, dmax = 0, mean = 0, sd = 0;
        for (int k = 1; k < 16; ++k) { double d = shapeDistance(sp[k], sp[k - 1]); dsum += d; dmax = std::max(dmax, d); }
        for (double v : lv) mean += v / 16; for (double v : lv) sd += (v - mean) * (v - mean) / 16; sd = std::sqrt(sd);
        bool identical = false;
        for (int k = 1; k < 16; ++k) if (shapeDistance(sp[k], sp[k - 1]) < 1e-3) identical = true;
        std::printf("    note %3d x16: spectral distance hit to hit %.2f dB (max %.2f), level SD %.2f dB\n", note, dsum / 15, dmax, sd);
        CHECK(!identical, "note %d: two consecutive hits are identical", note);
        CHECK(dsum / 15 > 0.25 && dsum / 15 < 4.0, "note %d hit-to-hit distance %.2f", note, dsum / 15);
        CHECK(sd > 0.15 && sd < 2.0, "note %d level SD %.2f dB", note, sd);
    }
    // reproducible: the same render twice is the same audio
    PNotes ns; for (int k = 0; k < 8; ++k) ns.push_back({k * 240, 60, 84 + k % 4, 0.8f});
    auto a = percRender(ns), b = percRender(ns);
    double diff = 0; for (size_t i = 0; i < std::min(a.size(), b.size()); ++i) diff = std::max(diff, (double)std::fabs(a[i] - b[i]));
    CHECK(a.size() == b.size() && diff == 0.0, "renders differ (%.2e)", diff);
}

TEST(percussion_hands_alternate_and_differ) {
    // 16 teks as sixteenths at 120 bpm (125 ms apart): the hands alternate R L R L; the left hand's
    // tek is softer and duller. Slow teks (300 ms) all come from the right hand.
    PNotes fast, slow;
    for (int k = 0; k < 16; ++k) { fast.push_back({k * 240, 60, 85, 0.85f}); slow.push_back({k * 576, 60, 85, 0.85f}); }
    auto x = percRender(fast, kOrientalKit, 0, 0.5f);
    double lvR = 0, lvL = 0, cR = 0, cL = 0;
    for (int k = 0; k < 16; ++k) {
        size_t a = onsetAt(x, (size_t)(k * 240 * spt(120)), (size_t)((k * 240 + 100) * spt(120)));
        double l = levelDb(x, a, 0.04), c = fftCentroid(x, a, 1920);
        if (k & 1) { lvL += l / 8; cL += c / 8; } else { lvR += l / 8; cR += c / 8; }
    }
    std::printf("    fast teks: right hand %.1f dB / %.0f Hz, left hand %.1f dB / %.0f Hz\n", lvR, cR, lvL, cL);
    CHECK(lvR - lvL > 1.0, "left hand %.1f dB vs right %.1f dB", lvL, lvR);
    CHECK(cR > cL * 1.03, "left hand centroid %.0f vs right %.0f", cL, cR);
    auto y = percRender(slow, kOrientalKit, 0, 0.5f);
    double m = 0, sd = 0; std::vector<double> l;
    for (int k = 0; k < 16; ++k) l.push_back(levelDb(y, onsetAt(y, (size_t)(k * 576 * spt(120)), (size_t)((k * 576 + 100) * spt(120))), 0.04));
    for (double v : l) m += v / 16; for (double v : l) sd += (v - m) * (v - m) / 16; sd = std::sqrt(sd);
    CHECK(sd < 1.2, "slow teks all from one hand (level SD %.2f dB)", sd);
    // doum keeps its hand in fast passages (no alternation)
    PNotes doums; for (int k = 0; k < 8; ++k) doums.push_back({k * 240, 60, 84, 0.85f});
    auto z = percRender(doums, kOrientalKit, 0, 0.5f);
    double d0 = 0, d1 = 0;
    for (int k = 0; k < 8; ++k) {
        double v = levelDb(z, onsetAt(z, (size_t)(k * 240 * spt(120)), (size_t)((k * 240 + 100) * spt(120))), 0.03);
        (k & 1 ? d1 : d0) += v / 4;
    }
    CHECK(std::fabs(d0 - d1) < 1.0, "doums alternate levels %.1f / %.1f dB", d0, d1);
}

TEST(percussion_rolls_follow_the_note_without_clicks) {
    // a darbuka roll lasts as long as its note, strokes alternate hands, the envelope never clicks
    for (double secs : {0.25, 1.0}) {
        auto x = percRender({{0, (int64_t)(secs * kTicksPerSec), 107, 0.9f}}, kOrientalKit, 0, 1.0f);
        const auto on = strokeOnsets(x);
        const int strokes = (int)on.size();
        const double want = secs * 24;
        const double lastStroke = on.empty() ? 0.0 : on.back();
        std::vector<double> where;
        int clicks = clickCount(x, &where);
        std::printf("    roll %.2f s: %d strokes (about %.0f expected), last at %.2f s, %d clicks\n", secs, strokes, want, lastStroke, clicks);
        CHECK(std::fabs(strokes - want) <= std::max(2.0, want * 0.25), "roll of %.2f s: %d strokes", secs, strokes);
        CHECK(lastStroke < secs + 0.06, "roll of %.2f s still striking at %.2f s", secs, lastStroke);
        CHECK(clicks == 0, "roll of %.2f s: %d clicks (first at %.3f s)", secs, clicks, where.empty() ? 0.0 : where[0]);
        // after the note it rings out: no stroke, a falling tail
        size_t endAt = (size_t)((secs + 0.1) * kSampleRate);
        CHECK(rms(x, endAt, endAt + 4800) < rms(x, endAt - 9600, endAt - 4800), "roll tail falls after the note");
    }
    // riq shake: the jingles rattle for the note's length
    auto shortS = percRender({{0, (int64_t)(0.2 * kTicksPerSec), 117, 0.9f}}), longS = percRender({{0, (int64_t)(1.0 * kTicksPerSec), 117, 0.9f}});
    const size_t at = (size_t)(0.7 * kSampleRate);
    CHECK(rms(longS, at, at + 4800) > 4 * rms(shortS, at, at + 4800) + 1e-6, "a held shake keeps rattling (%.5f vs %.5f)",
          rms(longS, at, at + 4800), rms(shortS, at, at + 4800));
    // single strokes and fast tek-ka passages do not click either
    PNotes pass; for (int k = 0; k < 32; ++k) pass.push_back({k * 120, 60, k % 4 == 0 ? 84 : (k & 1 ? 86 : 85), 0.8f});
    auto p = percRender(pass);
    CHECK(clickCount(p) == 0, "fast doum-tek-ka passage clicks %d times", clickCount(p));
}

TEST(percussion_levels_match_the_recordings) {
    // Kits mix recorded and synthesised strokes: each synthesised stroke is as loud (RMS of the first
    // 300 ms) as the recorded one of the same key in the percussion pack, and the strokes the pack
    // does not have sit with their family (doums with the recorded doum, taks with the recorded tek).
    SampleSetBank& bank = SampleSetBank::instance();
    bank.setDirectory(kAssets);
    const bool havePack = bank.loadNow(3);
    CHECK(havePack, "percussion pack loads");
    if (!havePack) return;
    const SampleSet* set = bank.get(3);
    auto lv = [](int note, int pack, float vel) { auto x = percRender({{0, 240, note, vel}}, kOrientalKit, pack, 0.5f); return levelDb(x, onsetAt(x, 0, 9600), 0.3); };
    double worst = 0;
    for (int note : {84, 85, 86, 87, 108, 111, 88, 89, 90, 105, 106}) {
        if (!set->hasKey(note)) continue;
        double s = lv(note, 0, 0.9f), r = lv(note, 3, 0.9f);
        worst = std::max(worst, std::fabs(s - r));
        std::printf("    note %3d: synthesised %6.1f dB, recorded %6.1f dB (%+.1f)\n", note, s, r, s - r);
        CHECK(std::fabs(s - r) < 1.5, "note %d synthesised %.1f vs recorded %.1f dB", note, s, r);
    }
    const double doumRef = lv(84, 3, 0.9f), tekRef = lv(85, 3, 0.9f);
    for (int note : {98, 101, 103, 114, 112, 96}) {
        double s = lv(note, 0, 0.9f);
        CHECK(std::fabs(s - doumRef) < 3.5, "doum family: note %d %.1f dB vs recorded doum %.1f", note, s, doumRef);
    }
    for (int note : {97, 99, 102, 113, 115}) {
        double s = lv(note, 0, 0.9f);
        CHECK(std::fabs(s - tekRef) < 3.5, "tak family: note %d %.1f dB vs recorded tek %.1f", note, s, tekRef);
    }
    std::printf("    worst synthesised-vs-recorded difference %.1f dB\n", worst);
}

TEST(percussion_realtime_safe_and_cpu) {
    // every hand-percussion stroke, rolls and shakes held and released, through the audio callback:
    // no allocation; then CPU per voice for the costly strokes (jingles, plates, rolls)
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(0, i, trackParamInfo(i).def);
    eng.setTrackParam(0, TP_KIND, (float)KIND_DRUMS); eng.setTrackParam(0, TP_K1, kOrientalKit);
    PNotes ns;
    for (int k = 0; k < 96; ++k) ns.push_back({k * 80, 40 + (k % 5) * 200, 84 + (k * 7) % 34, 0.4f + 0.6f * ((k * 13) % 10) / 10.f});
    Song s = makeSong({noteTrack(0, KIND_DRUMS, ns)});
    auto bytes = s.serialize(); std::string err;
    CHECK(eng.commitSong(bytes.data(), bytes.size(), &err), "%s", err.c_str());
    eng.setStreamRunning(true);
    std::vector<float> L(256), R(256);
    eng.play(0, 1);
    for (int i = 0; i < 20; ++i) eng.audioCallback(L.data(), R.data(), 256, nullptr);
    gAllocs = 0; gCount = true;
    for (int i = 0; i < 1500; ++i) {
        if (i % 23 == 0) eng.live({LiveEvent::NoteOn, 0, (uint8_t)(i % 2 ? 107 : 117), 0.8f});
        if (i % 23 == 11) eng.live({LiveEvent::NoteOff, 0, (uint8_t)(i % 2 ? 117 : 107), 0.f});
        eng.audioCallback(L.data(), R.data(), 256, nullptr);
    }
    gCount = false;
    CHECK(gAllocs.load() == 0, "%ld allocations in the audio callback", gAllocs.load());
    // CPU per voice: 12 voices of one stroke rendered directly (DrumVoice), 256-sample blocks, 2 s,
    // against the kit's synthesised kick (the cheapest drum voice) in the same run
    std::vector<float> bl(256), br(256);
    auto cost = [&](int note, int kit) {
        DrumSpec sp; makeDrumSpec(note, kit, 0.f, 1.f, 0.5f, 0.8f, sp);
        std::vector<DrumVoice> vs(12);
        for (int k = 0; k < 12; ++k) vs[k].trigger(sp, 0.8f, 1000u + k);
        const int blocks = 2 * kSampleRate / 256;
        int activeBlocks = 0;
        ScopedNoDenormals ftz;   // as the audio callback and the offline renderer run
        auto t0 = std::chrono::steady_clock::now();
        for (int b = 0; b < blocks; ++b) for (auto& v : vs) if (v.active) { v.render(bl.data(), br.data(), 256); ++activeBlocks; }
        double secs = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
        return secs / std::max(1.0, activeBlocks * 256.0 / kSampleRate) * 1e6;   // us per sounding voice-second
    };
    const double kick = cost(36, KIT_ACOUSTIC);
    std::printf("    reference: synthesised kick %.0f us per sounding voice-second\n", kick);
    for (int note : {84, 85, 86, 97, 98, 101, 104, 105, 107, 112, 117}) {
        double us = cost(note, KIT_ORIENTAL);
        std::printf("    note %3d: %.0f us per sounding voice-second (%.2f %% of one host core, %.1fx the kick)\n", note, us, us / 1e4, us / kick);
        CHECK(us < 4000, "note %d costs %.0f us per voice-second", note, us);
        CHECK(us < 6 * kick + 100, "note %d costs %.1fx the kick", note, us / kick);
    }
}
