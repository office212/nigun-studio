// Round 4: convolution reverb, effects without noises, master chain and output profiles.
// Included by tests.cpp (uses its framework and helpers).
#include "Convolver.h"

namespace fxt {
// Reference true peak: 16x oversampling with a long (256-tap per phase) Kaiser-windowed sinc, in
// double. Independent of the 4x estimate the limiter and the meter use.
static double truePeakRef(const std::vector<float>& x) {
    const int os = 16, half = 64;            // 128 input taps per phase
    static std::vector<double> taps;
    if (taps.empty()) {
        taps.resize((size_t)os * 2 * half);
        auto bessel0 = [](double v) { double s = 1, t = 1; for (int k = 1; k < 30; ++k) { t *= (v / (2 * k)) * (v / (2 * k)); s += t; } return s; };
        const double beta = 9.0;
        for (int i = 0; i < (int)taps.size(); ++i) {
            double t = (i - (double)taps.size() / 2) / os;
            double sinc = std::fabs(t) < 1e-12 ? 1.0 : std::sin(M_PI * t) / (M_PI * t);
            double r = 2.0 * i / (taps.size() - 1) - 1.0;
            taps[i] = sinc * bessel0(beta * std::sqrt(std::max(0.0, 1 - r * r))) / bessel0(beta);
        }
    }
    double pk = 0;
    for (size_t n = half; n + half < x.size(); ++n) {
        pk = std::max(pk, (double)std::fabs(x[n]));
        for (int ph = 1; ph < os; ++ph) {
            double acc = 0;
            for (int k = -half + 1; k <= half; ++k) {
                int ti = (half - k) * os + ph;   // tap for input sample n+k at fractional position ph/os
                if (ti < 0 || ti >= (int)taps.size()) continue;
                acc += taps[ti] * x[n + k];
            }
            pk = std::max(pk, std::fabs(acc));
        }
    }
    return 20 * std::log10(std::max(pk, 1e-12));
}
static double maxStep(const std::vector<float>& x, size_t a, size_t b) {
    double m = 0; for (size_t i = std::max<size_t>(a, 1); i < std::min(b, x.size()); ++i) m = std::max(m, (double)std::fabs(x[i] - x[i - 1])); return m;
}
}  // namespace fxt

TEST(real_fft_matches_dft) {
    for (int n : {16, 512, 4096}) {
        RealFft f; f.init(n);
        std::vector<float> x(n), re(n / 2 + 1), im(n / 2 + 1), back(n);
        Rng rng(11);
        for (auto& v : x) v = rng.bi();
        f.forward(x.data(), re.data(), im.data());
        double err = 0;
        for (int k = 0; k <= n / 2; k += (n > 64 ? 37 : 1)) {
            double sr = 0, si = 0;
            for (int t = 0; t < n; ++t) { double a = -2 * M_PI * (double)k * t / n; sr += x[t] * std::cos(a); si += x[t] * std::sin(a); }
            err = std::max(err, std::hypot(sr - re[k], si - im[k]) / std::sqrt((double)n));
        }
        f.inverse(re.data(), im.data(), back.data());
        double rt = 0; for (int i = 0; i < n; ++i) rt = std::max(rt, (double)std::fabs(back[i] - x[i]));
        CHECK(err < 1e-4, "n=%d forward error %.2g", n, err);
        CHECK(rt < 1e-5, "n=%d round trip error %.2g", n, rt);
    }
}

TEST(convolution_reverb_is_exact) {
    // A long random response (3 s: head + 68 tail partitions). An impulse in must give the response
    // out, one head block (256 samples) late; random input must equal direct convolution, with the
    // partition boundaries (every 256 and 2048 samples, the head/tail seam at 4096) seamless.
    const int len = 3 * kSampleRate;
    std::vector<float> hL(len), hR(len);
    Rng rng(5);
    for (int i = 0; i < len; ++i) { float e = std::exp(-3.f * i / len); hL[i] = rng.bi() * e; hR[i] = rng.bi() * e; }
    std::unique_ptr<ConvKernel> k(buildKernel(hL.data(), hR.data(), len));
    CHECK(k && k->tailParts == (len - 4096 + 2047) / 2048, "kernel built (%d tail partitions)", k ? k->tailParts : -1);
    auto cv = std::make_unique<Convolver>();
    const int total = len + 8192;
    std::vector<float> in(total, 0.f), L(total), R(total);
    in[0] = 1.f;
    // odd slice sizes, as the engine's callbacks give
    int sizes[] = {256, 192, 1, 255, 97, 64, 3};
    for (int pos = 0, s = 0; pos < total; ++s) {
        int nn = std::min(sizes[s % 7], total - pos);
        cv->process(in.data() + pos, L.data() + pos, R.data() + pos, nn, k.get(), 1.f);
        pos += nn;
    }
    double err = 0;
    for (int i = 0; i < len; ++i) err = std::max(err, (double)std::max(std::fabs(L[i + 256] - hL[i]), std::fabs(R[i + 256] - hR[i])));
    double pre = 0; for (int i = 0; i < 256; ++i) pre = std::max(pre, (double)std::fabs(L[i]));
    CHECK(err < 1e-4, "impulse response error %.2g", err);
    CHECK(pre < 1e-7, "nothing before the latency (%.2g)", pre);
    std::printf("    impulse in -> response out: max error %.2g over %d samples (latency %d samples)\n", err, len, Convolver::latency());

    // random input against direct convolution at points around the seams
    auto cv2 = std::make_unique<Convolver>();
    const int n2 = 20000;
    std::vector<float> x(n2 + 8192), y(n2 + 8192), yr(n2 + 8192);
    for (int i = 0; i < n2; ++i) x[i] = rng.bi();
    for (int pos = 0, s = 0; pos < (int)x.size(); ++s) {
        int nn = std::min(sizes[(s + 3) % 7], (int)x.size() - pos);
        cv2->process(x.data() + pos, y.data() + pos, yr.data() + pos, nn, k.get(), 1.f);
        pos += nn;
    }
    double e2 = 0, mag = 0;
    for (int t : {300, 2047, 2048, 2049, 4095, 4096, 4097, 6143, 6144, 8191, 8192, 12288, 16383, 19999}) {
        double ref = 0;
        for (int j = 0; j <= t && j < len; ++j) ref += (double)hL[j] * x[t - j];
        e2 = std::max(e2, std::fabs(ref - y[t + 256])); mag = std::max(mag, std::fabs(ref));
    }
    CHECK(e2 < 1e-3 * mag, "random input: error %.2g (signal %.1f)", e2, mag);
    std::printf("    random input vs direct convolution at the partition seams: error %.2g relative %.2g\n", e2, e2 / mag);
}

namespace fxt {
// Pink noise (Voss-McCartney-like sum of octave-held random values, then a gentle low-pass), a
// spectrum close to music's: what reverb levels are compared with.
static SampleBuffer* pinkNoise(float seconds, uint32_t seed = 9) {
    auto* b = new SampleBuffer();
    int64_t n = (int64_t)(seconds * kSampleRate);
    b->left.resize(n); b->right.resize(n); b->frames = n;
    Rng rng(seed);
    float rows[16] = {0}; float lp = 0;
    for (int64_t i = 0; i < n; ++i) {
        int k = 0; uint32_t c = (uint32_t)i; while (k < 15 && (c & 1)) { c >>= 1; ++k; }
        rows[k] = rng.bi();
        float s = 0; for (float r : rows) s += r;
        lp += 0.6f * (s - lp);
        b->left[i] = b->right[i] = lp * 0.05f;
    }
    return b;
}
// Renders a probe through the reverb send only (the dry render subtracted): a 0.4 s burst of pink
// noise, send A at 1.0, master chain off. Returns the wet stereo signal.
static Render wetOf(int space, float size = 0.7f, float damp = 0.45f, float seconds = 4.f) {
    static SamplePool pool;
    if (!pool.slot[0].load()) pool.slot[0].store(pinkNoise(0.4f));
    auto run = [&](float send) {
        ParamStore ps;
        setDefaults(ps, 0, KIND_SAMPLER);
        ps.track[0][TP_K1].store(0.f); ps.track[0][TP_K2].store(1.f); ps.track[0][TP_K3].store(36.f / 72.f);
        ps.track[0][TP_AMP_A].store(0.001f); ps.track[0][TP_AMP_S].store(1.f); ps.track[0][TP_AMP_R].store(0.01f);
        ps.track[0][TP_CUTOFF].store(18000.f); ps.track[0][TP_VEL_SENS].store(0.f);
        ps.track[0][TP_SEND_A].store(send);
        ps.master[MP_BUS_A_TYPE].store((float)space);
        ps.master[MP_BUS_A_SIZE].store(size);
        ps.master[MP_BUS_A_DAMP].store(damp);
        TrackData t = noteTrack(0, KIND_SAMPLER, {{0, 960, 60, 1.f}});
        t.sampleId = 0;
        Song s = makeSong({t});
        return offline(s, ps, pool, 960, seconds);
    };
    Render w = run(1.f), d = run(0.f);
    for (size_t i = 0; i < w.L.size(); ++i) { w.L[i] -= d.L[i]; w.R[i] -= d.R[i]; }
    return w;
}
static const char* kSpaceNames[] = {"classic", "room", "small hall", "wedding hall", "stone", "plate"};
static double t60Of(const Render& w, size_t from) {
    std::vector<double> e(w.L.size() - from + 1, 0.0);
    for (size_t i = w.L.size(); i-- > from;) e[i - from] = e[i - from + 1] + (double)w.L[i] * w.L[i] + (double)w.R[i] * w.R[i];
    int a = -1, b = -1;
    for (size_t i = 0; i < e.size(); ++i) {
        double d = 10 * std::log10(e[i] / e[0] + 1e-30);
        if (a < 0 && d <= -5) a = (int)i;
        if (b < 0 && d <= -25) { b = (int)i; break; }
    }
    return a >= 0 && b > a ? 3.0 * (b - a) / kSampleRate : 0.0;
}
}  // namespace fxt

TEST(reverb_spaces_load_and_match_level) {
    SampleSetBank::instance().setDirectory(kAssets);
    SpaceBank& sb = SpaceBank::instance();
    for (int id = 1; id < SPACE_COUNT; ++id) {
        auto t0 = std::chrono::steady_clock::now();
        CHECK(sb.loadNow(id), "space %d (%s) loads", id, fxt::kSpaceNames[id]);
        double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
        if (const ConvKernel* k = sb.get(id))
            std::printf("    %-13s %.2f s response, T60 %.2f s, %d tail partitions, %.1f MB kernel, built in %.0f ms\n",
                        fxt::kSpaceNames[id], k->length / (double)kSampleRate, k->t60, k->tailParts, k->bytes() / 1e6, ms);
    }
    std::printf("    all spaces: %.1f MB\n", sb.loadedBytes() / 1e6);
    // wet level and decay of each space at the default send settings, against the classic reverb
    const size_t burstEnd = (size_t)(0.45 * kSampleRate);
    double ref = 0; double t60[SPACE_COUNT];
    for (int id = 0; id < SPACE_COUNT; ++id) {
        Render w = fxt::wetOf(id);
        double lvl = db(rms(w.L) + rms(w.R));
        if (id == 0) ref = lvl;
        t60[id] = fxt::t60Of(w, burstEnd);
        double corr = 0, sl = 0, sr = 0;
        for (size_t i = burstEnd; i < w.L.size(); ++i) { corr += (double)w.L[i] * w.R[i]; sl += (double)w.L[i] * w.L[i]; sr += (double)w.R[i] * w.R[i]; }
        corr /= std::sqrt(sl * sr + 1e-30);
        std::printf("    %-13s wet %+.1f dB vs classic, decay T60 %.2f s, L/R correlation of the tail %.2f\n", fxt::kSpaceNames[id], lvl - ref, t60[id], corr);
        if (id > 0) CHECK(std::fabs(lvl - ref) < 1.0, "%s wet level %+.1f dB from the classic reverb", fxt::kSpaceNames[id], lvl - ref);
        CHECK(std::fabs(corr) < 0.6, "%s tail is stereo (correlation %.2f)", fxt::kSpaceNames[id], corr);
    }
    CHECK(t60[1] < t60[2] && t60[2] < t60[3] + 0.2 && t60[3] < t60[4], "room < small hall <= wedding hall < stone (%.2f %.2f %.2f %.2f)", t60[1], t60[2], t60[3], t60[4]);
    // size shortens the decay
    Render shortW = fxt::wetOf(SPACE_STONE, 0.2f);
    double ts = fxt::t60Of(shortW, burstEnd);
    std::printf("    stone at size 0.2: T60 %.2f s (natural %.2f s)\n", ts, t60[4]);
    CHECK(ts < 0.6 * t60[4], "size shortens the decay (%.2f vs %.2f s)", ts, t60[4]);
}

TEST(limiter_true_peak_never_over_ceiling) {
    // Hot material, driven into the limiter; the output's true peak is measured by an independent
    // 16x reference (not the limiter's own 4x estimate). The ceiling is -1 dBTP.
    struct Case { const char* name; std::function<float(int, Rng&)> gen; float drive; };
    std::vector<Case> cases = {
        {"noise + 50 Hz sine, +18 dB", [](int i, Rng& r) { return 0.6f * r.bi() + 0.5f * std::sin(kTwoPi * 50.f * i / kSampleRate); }, 18.f},
        {"11 kHz sine, +12 dB", [](int i, Rng&) { return 0.7f * std::sin(kTwoPi * 11025.3f * i / kSampleRate + 0.7f); }, 12.f},
        {"fs/4 sine at 45 deg, +6 dB", [](int i, Rng&) { return 0.9f * std::sin(kPi * 0.5f * i + kPi / 4); }, 6.f},
        {"1 kHz square, +9 dB", [](int i, Rng&) { return (i / 24) % 2 ? 0.8f : -0.8f; }, 9.f},
        {"drum hits (clicks + decays), +15 dB", [](int i, Rng& r) { int k = i % 12000; return (k < 2 ? 0.95f : 0.f) + 0.7f * std::exp(-k / 600.f) * r.bi(); }, 15.f},
        {"alternating full-scale samples, +3 dB", [](int i, Rng&) { return (i & 1) ? 0.99f : -0.99f; }, 3.f},
    };
    for (auto& c : cases) {
        Limiter lim;
        Rng rng(4);
        const int n = kSampleRate * 2;
        std::vector<float> L(n), R(n);
        for (int i = 0; i < n; ++i) { L[i] = c.gen(i, rng); R[i] = 0.9f * L[i]; }
        std::vector<float> inCopy = L;
        for (int i = 0; i < n; i += 256) lim.process(L.data() + i, R.data() + i, std::min(256, n - i), -1.f, c.drive);
        const double tp = std::max(fxt::truePeakRef(L), fxt::truePeakRef(R));
        double sp = db(peak(L));
        std::printf("    %-38s out true peak %.2f dBTP (sample peak %.2f dBFS)\n", c.name, tp, sp);
        CHECK(tp <= -1.0 + 0.02, "%s: true peak %.3f dBTP over the -1 dBTP ceiling", c.name, tp);
    }
}

namespace fxt {
// Energy outside the harmonics of f0 relative to the energy of the harmonics (dB): what a
// waveshaper folds back below Nyquist (aliasing). DFT bins over a whole number of periods.
static double aliasDb(const std::vector<float>& x, double f0, size_t from, size_t len) {
    // Hann-windowed DFT magnitudes at a 2 Hz grid would be slow; use a 1 s window, bins of 1 Hz
    std::vector<double> w(len);
    for (size_t i = 0; i < len; ++i) w[i] = x[from + i] * (0.5 - 0.5 * std::cos(2 * M_PI * i / (len - 1)));
    RealFft f; int n = 1; while (n < (int)len) n <<= 1;
    f.init(n);
    std::vector<float> buf(n, 0.f), re(n / 2 + 1), im(n / 2 + 1);
    for (size_t i = 0; i < len; ++i) buf[i] = (float)w[i];
    f.forward(buf.data(), re.data(), im.data());
    const double hz = (double)kSampleRate / n;
    double harm = 0, other = 0;
    for (int k = 1; k <= n / 2; ++k) {
        const double fk = k * hz, p = (double)re[k] * re[k] + (double)im[k] * im[k];
        const double h = fk / f0, near = std::fabs(h - std::round(h)) * f0;
        if (fk < 20.0) continue;
        if (near < 12.0) harm += p; else other += p;
    }
    return 10 * std::log10((other + 1e-30) / (harm + 1e-30));
}
// High-frequency energy (above 6 kHz) of an effect's output when its input is a 150 Hz sine and a
// parameter is moved in steps every 256-sample block, like a finger dragging a knob. The sine itself
// has nothing up there, so whatever is there is the steps' zipper noise. Relative to the output (dB).
static double zipperDb(std::function<void(float*, float*, int, float)> fx, float fixed = -1.f) {
    const int n = kSampleRate;
    std::vector<float> L(n), R(n);
    // the sine fades in over 50 ms (its own start would be a click)
    for (int i = 0; i < n; ++i) L[i] = R[i] = 0.4f * std::sin(kTwoPi * 150.f * i / kSampleRate) * std::min(1.f, i / 2400.f);
    for (int i = 0, b = 0; i < n; i += 256, ++b) {
        const float v = fixed >= 0.f ? fixed : (b / 4) % 2 ? 0.9f : 0.1f;   // the knob jumps 0.1 <-> 0.9 every 4 blocks
        fx(L.data() + i, R.data() + i, std::min(256, n - i), v);
    }
    Biquad hp[4]; for (auto& h : hp) h.setHighpass(6000.f, 0.7f);
    double e = 0, tot = 0;
    for (int i = 0; i < n; ++i) {
        float y = L[i]; for (auto& h : hp) y = h.process(y);
        if (i >= 9600) { e += (double)y * y; tot += (double)L[i] * L[i]; }
    }
    return 10 * std::log10((e + 1e-30) / (tot + 1e-30));
}
}  // namespace fxt

TEST(effects_make_no_noise_of_their_own) {
    // 1. Silence in: every insert effect, the buses and the master chain give silence out (no hiss,
    //    no DC, no denormal residue), after having processed loud material.
    // 2. Distortion and saturation: aliasing (energy off the harmonic series) on a 3.1 kHz sine.
    // 3. Zipper noise when a knob moves in steps (mix, drive, depth, feedback, make-up, EQ gain).
    auto loudThenSilent = [](std::function<void(float*, float*, int)> fx) {
        std::vector<float> L(48000), R(48000);
        Rng rng(2);
        for (int i = 0; i < 24000; ++i) { L[i] = 0.5f * rng.bi(); R[i] = 0.5f * rng.bi(); }
        for (int i = 0; i < 48000; i += 256) fx(L.data() + i, R.data() + i, std::min(256, 48000 - i));
        // after 0.5 s of silence the tail must be gone or decaying; measure the last 100 ms of a further
        // 10 s of silence
        std::vector<float> z(256);
        std::vector<float> zl(256), zr(256);
        double pk = 0;
        for (int b = 0; b < 10 * 48000 / 256; ++b) {
            std::fill(zl.begin(), zl.end(), 0.f); std::fill(zr.begin(), zr.end(), 0.f);
            fx(zl.data(), zr.data(), 256);
            if (b >= 10 * 48000 / 256 - 19) for (int i = 0; i < 256; ++i) pk = std::max(pk, (double)std::max(std::fabs(zl[i]), std::fabs(zr[i])));
        }
        return db(pk);
    };
    struct Named { const char* name; std::function<void(float*, float*, int)> fx; };
    auto eq = std::make_shared<Eq4>(); auto cp = std::make_shared<Compressor>(); auto ds = std::make_shared<Distortion>();
    auto st = std::make_shared<Saturation>(); auto fl = std::make_shared<FilterFx>(); auto ch = std::make_shared<Chorus>();
    auto dl = std::make_shared<Delay>(); auto rv = std::make_shared<Reverb>(); auto ro = std::make_shared<Rotary>(); auto li = std::make_shared<Limiter>();
    std::vector<Named> fxs = {
        {"EQ", [eq](float* l, float* r, int n) { eq->update(120, 6, 1000, -6, 1, 3000, 6, 2, 9000, 6); eq->process(l, r, n); }},
        {"compressor", [cp](float* l, float* r, int n) { cp->process(l, r, n, -30, 4, 5, 100, 12); }},
        {"distortion", [ds](float* l, float* r, int n) { ds->process(l, r, n, 0.9f, 0.7f, 1.f); }},
        {"saturation", [st](float* l, float* r, int n) { st->process(l, r, n, 0.9f, 1.f); }},
        {"filter", [fl](float* l, float* r, int n) { fl->process(l, r, n, 0, 1200.f, 0.8f); }},
        {"chorus", [ch](float* l, float* r, int n) { ch->process(l, r, n, 0.8f, 1.f, 1.f); }},
        {"delay", [dl](float* l, float* r, int n) { dl->process(l, r, n, 0.3f, 0.6f, 1.f, true); }},
        {"reverb (classic)", [rv](float* l, float* r, int n) { rv->process(l, r, n, 0.9f, 0.3f, 1.f); }},
        {"rotary", [ro](float* l, float* r, int n) { ro->process(l, r, n, true, 1.f); }},
        {"limiter", [li](float* l, float* r, int n) { li->process(l, r, n, -1.f, 12.f); }},
    };
    for (auto& f : fxs) {
        double tail = loudThenSilent(f.fx);
        std::printf("    %-18s residue after 10 s of silence: %.0f dBFS\n", f.name, tail);
        CHECK(tail < -120.0, "%s leaves %.0f dBFS of noise in silence", f.name, tail);
    }
    // aliasing of the waveshapers
    for (int which = 0; which < 2; ++which) {
        Distortion d; Saturation s;
        const int n = kSampleRate;
        std::vector<float> L(n), R(n);
        for (int i = 0; i < n; ++i) L[i] = R[i] = 0.5f * std::sin(kTwoPi * 3100.f * i / kSampleRate);
        for (int i = 0; i < n; i += 256) {
            if (which == 0) d.process(L.data() + i, R.data() + i, std::min(256, n - i), 0.85f, 1.f, 1.f);
            else s.process(L.data() + i, R.data() + i, std::min(256, n - i), 1.f, 1.f);
        }
        double a = fxt::aliasDb(L, 3100.0, 4800, 32768);
        std::printf("    %-18s aliasing on a 3.1 kHz sine: %.1f dB below the harmonics\n", which ? "saturation" : "distortion", -a);
        CHECK(a < -50.0, "%s aliasing %.1f dB", which ? "saturation" : "distortion", a);
    }
    // zipper noise
    struct Zip { const char* name; std::function<void(float*, float*, int, float)> fx; };
    auto eq2 = std::make_shared<Eq4>(); auto cp2 = std::make_shared<Compressor>(); auto ds2 = std::make_shared<Distortion>();
    auto st2 = std::make_shared<Saturation>(); auto ch2 = std::make_shared<Chorus>(); auto dl2 = std::make_shared<Delay>();
    auto rv2 = std::make_shared<Reverb>(); auto ro2 = std::make_shared<Rotary>();
    std::vector<Zip> zips = {
        {"EQ gain", [eq2](float* l, float* r, int n, float v) { eq2->update(120, 0, 400, (v - 0.5f) * 24.f, 1, 3000, 0, 1, 9000, 0); eq2->process(l, r, n); }},
        {"compressor make-up", [cp2](float* l, float* r, int n, float v) { cp2->process(l, r, n, -40, 1.5f, 10, 100, v * 12.f); }},
        {"distortion mix", [ds2](float* l, float* r, int n, float v) { ds2->process(l, r, n, 0.05f, 0.2f, v); }},
        {"saturation drive", [st2](float* l, float* r, int n, float v) { st2->process(l, r, n, v * 0.3f, 1.f); }},
        {"chorus depth+mix", [ch2](float* l, float* r, int n, float v) { ch2->process(l, r, n, 0.5f, v, v); }},
        {"delay mix", [dl2](float* l, float* r, int n, float v) { dl2->process(l, r, n, 0.25f, 0.3f, v, false); }},
        {"delay time", [dl2](float* l, float* r, int n, float v) { dl2->process(l, r, n, 0.2f + 0.1f * v, 0.3f, 0.5f, false); }},
        {"reverb mix", [rv2](float* l, float* r, int n, float v) { rv2->process(l, r, n, 0.5f, 0.5f, v); }},
        {"rotary mix", [ro2](float* l, float* r, int n, float v) { ro2->process(l, r, n, false, v); }},
    };
    for (auto& z : zips) {
        double zdb = fxt::zipperDb(z.fx);
        // what the effect puts above 6 kHz anyway, with the knob still at either end
        double inherent = std::max(fxt::zipperDb(z.fx, 0.1f), fxt::zipperDb(z.fx, 0.9f));
        std::printf("    %-18s high-frequency noise while the knob moves: %.1f dB (knob still: %.1f dB)\n", z.name, zdb, inherent);
        CHECK(zdb < std::max(-60.0, inherent + 3.0), "%s zipper noise %.1f dB (still %.1f dB)", z.name, zdb, inherent);
    }
}

TEST(full_band_with_convolution_and_recording_cpu) {
    // The heaviest real load: the 8-part arranger band (with the live melody slot) through every
    // part's EQ, compressor and insert reverb, all parts sending to the convolution reverb (the
    // wedding hall), the default master chain with the true-peak limiter, the phone speaker profile,
    // MIDI recording and audio capture to a WAV file at the same time. 192-frame callbacks (4 ms).
    // Checks: no allocation, and reports the cost of a callback against its 4 ms budget.
    using namespace arr;
    SampleSetBank::instance().setDirectory(kAssets);
    CHECK(SpaceBank::instance().loadNow(SPACE_WEDDING_HALL), "space loads");
    auto run = [&](int space, bool record, bool speaker, double* usPerCall, double* worstUs) {
        auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
        eng.setStreamRunning(true);
        eng.setMasterParam(MP_TEMPO, 132.f);
        eng.setMasterParam(MP_BUS_A_TYPE, (float)space);
        eng.setMasterParam(MP_OUTPUT_PROFILE, speaker ? 1.f : 0.f);
        Song song; song.finalize();
        auto sb = song.serialize(); std::string err;
        eng.commitSong(sb.data(), sb.size(), &err);
        static const int kArp[4] = {60, 64, 67, 72};
        Style s = full();
        s.parts.push_back({ROLE_CHORD, 55, 84}); s.parts.push_back({ROLE_PHRASE, 60, 90}); s.parts.push_back({ROLE_PHRASE, 64, 96});
        for (auto& sc : s.secs) {
            std::vector<N> arp, ph1, ph2;
            for (int k = 0; k < sc.bars * 16; ++k) { arp.push_back({k * 240, 220, kArp[k % 4], 0.6f}); ph1.push_back({k * 240, 200, 72 + (k % 5), 0.5f}); }
            for (int k = 0; k < sc.bars * 8; ++k) ph2.push_back({k * 480, 400, 76 + (k % 3), 0.5f});
            sc.parts.push_back(arp); sc.parts.push_back(ph1); sc.parts.push_back(ph2);
        }
        auto blob = encode(s);
        eng.setStyle(blob.data(), blob.size(), &err);
        const int kinds[8] = {KIND_DRUMS, KIND_ANALOG, KIND_PIANO, KIND_BOWED, KIND_FREEREED, KIND_PLUCK, KIND_REED, KIND_LUTE};
        for (int p = 0; p < 8; ++p) {
            for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(56 + p, i, trackParamInfo(i).def);
            eng.setTrackParam(56 + p, TP_KIND, (float)kinds[p]);
            for (int fx : {TP_EQ_ON, TP_COMP_ON, TP_REV_ON}) eng.setTrackParam(56 + p, fx, 1.f);
            eng.setTrackParam(56 + p, TP_SEND_A, 0.25f);
        }
        eng.ensureSlot(kLiveSlot);
        eng.setMidiRecording(true);
        eng.arrangerCommand(ARR_CHORD, packChord(0, MAJ), 0);
        eng.arrangerCommand(ARR_START, 1, 0);
        std::vector<float> L(192), R(192), in(192);
        Rng rng(3);
        for (int i = 0; i < 100; ++i) eng.audioCallback(L.data(), R.data(), 192, in.data());
        if (record) {
            CHECK(eng.startRecording("/tmp/nigun_cpu_rec.wav", -1e18), "recording starts");
            eng.play(0, 0);
            // (the allocation counter is process-wide: let the recorder thread set itself up first)
            for (int i = 0; i < 20; ++i) eng.audioCallback(L.data(), R.data(), 192, in.data());
            std::this_thread::sleep_for(std::chrono::milliseconds(100));
        }
        gAllocs = 0; gCount = true;
        const int calls = 48000 * 15 / 192;   // 15 s
        double worst = 0;
        auto t0 = std::chrono::steady_clock::now();
        for (int i = 0; i < calls; ++i) {
            for (auto& v : in) v = 0.05f * rng.bi();
            if (i % 97 == 0) eng.arrangerCommand(ARR_CHORD, packChord((i / 97 * 5) % 12, (i / 97) % 18), 0);
            if (i % 50 == 0) eng.live({LiveEvent::NoteOn, (uint8_t)kLiveSlot, (uint8_t)(70 + i % 7), 0.7f});
            if (i % 50 == 25) eng.live({LiveEvent::NoteOff, (uint8_t)kLiveSlot, (uint8_t)(70 + (i - 25) % 7), 0.f});
            auto c0 = std::chrono::steady_clock::now();
            eng.audioCallback(L.data(), R.data(), 192, in.data());
            worst = std::max(worst, std::chrono::duration<double, std::micro>(std::chrono::steady_clock::now() - c0).count());
        }
        double secs = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
        gCount = false;
        CHECK(gAllocs.load() == 0, "%ld allocations in the audio callback (space %d, record %d)", gAllocs.load(), space, (int)record);
        if (record) {
            std::atomic<bool> go{true};
            std::thread pump([&] { while (go) { eng.audioCallback(L.data(), R.data(), 192, in.data()); std::this_thread::sleep_for(std::chrono::microseconds(200)); } });
            auto res = eng.stopRecording();
            go = false; pump.join();
            CHECK(res.frames > 14 * kSampleRate, "captured %lld frames while the band played", (long long)res.frames);
        }
        *usPerCall = secs * 1e6 / calls; *worstUs = worst;
    };
    double base, baseW, conv, convW, full, fullW;
    run(SPACE_CLASSIC, false, false, &base, &baseW);
    run(SPACE_WEDDING_HALL, false, false, &conv, &convW);
    run(SPACE_WEDDING_HALL, true, true, &full, &fullW);
    std::printf("    8-part band, classic reverb:                         %6.0f us per 4 ms callback (%.1f %% of one host core), worst %.0f us\n", base, base / 40.0, baseW);
    std::printf("    + convolution (wedding hall):                        %6.0f us (%.1f %%), worst %.0f us\n", conv, conv / 40.0, convW);
    std::printf("    + speaker profile + MIDI and audio recording:        %6.0f us (%.1f %%), worst %.0f us\n", full, full / 40.0, fullW);
    CHECK(full < 0.5 * 4000.0, "full load %.0f us per 4 ms callback on the host", full);

    // the pieces on their own, per second of audio (host core)
    auto per = [](std::function<void(float*, float*, int)> fx) {
        std::vector<float> L(192), R(192); Rng rng(1);
        const int calls = 48000 * 10 / 192;
        auto t0 = std::chrono::steady_clock::now();
        for (int i = 0; i < calls; ++i) { for (int k = 0; k < 192; ++k) { L[k] = 0.3f * rng.bi(); R[k] = 0.3f * rng.bi(); } fx(L.data(), R.data(), 192); }
        return std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count() / 10.0;   // ms per s
    };
    for (int id = SPACE_ROOM; id < SPACE_COUNT; ++id) {
        SpaceBank::instance().loadNow(id);
        auto cv = std::make_shared<Convolver>();
        const ConvKernel* k = SpaceBank::instance().get(id);
        std::vector<float> mono(192);
        double ms = per([&](float* l, float* r, int n) { for (int i = 0; i < n; ++i) mono[i] = 0.5f * (l[i] + r[i]); cv->process(mono.data(), l, r, n, k, 0.7f); });
        std::printf("    convolution %-13s %.2f s response: %.1f ms per second of audio (%.2f %% of a host core)\n", fxt::kSpaceNames[id], k->length / 48000.0, ms, ms / 10.0);
    }
    auto lim = std::make_shared<Limiter>(); auto rv = std::make_shared<Reverb>(); auto ds = std::make_shared<Distortion>();
    std::printf("    limiter (8x true-peak detector):  %.1f ms per second of audio\n", per([&](float* l, float* r, int n) { lim->process(l, r, n, -1.f, 6.f); }));
    std::printf("    classic FDN reverb:               %.1f ms per second of audio\n", per([&](float* l, float* r, int n) { rv->process(l, r, n, 0.7f, 0.45f, 1.f, true); }));
    std::printf("    distortion (4x oversampled):      %.1f ms per second of audio\n", per([&](float* l, float* r, int n) { ds->process(l, r, n, 0.7f, 0.5f, 1.f); }));
}

TEST(space_and_profile_switches_are_click_free) {
    // A steady 220 Hz tone through the reverb send and the master; the space changes four times and
    // the output profile twice while it plays. The largest sample-to-sample step of the output must
    // stay at the size of the signal's own steps (a click is a step far above them).
    SampleSetBank::instance().setDirectory(kAssets);
    for (int id = 1; id < SPACE_COUNT; ++id) SpaceBank::instance().loadNow(id);
    auto engp = std::make_unique<Engine>(); Engine& eng = *engp;
    eng.setStreamRunning(true);
    Song song; song.finalize();
    auto sb = song.serialize(); std::string err;
    eng.commitSong(sb.data(), sb.size(), &err);
    eng.ensureSlot(kLiveSlot);
    for (int i = 0; i < TP_COUNT; ++i) eng.setTrackParam(kLiveSlot, i, trackParamInfo(i).def);
    eng.setTrackParam(kLiveSlot, TP_KIND, (float)KIND_ANALOG);
    eng.setTrackParam(kLiveSlot, TP_OSC1_WAVE, 0.f);   // sine
    eng.setTrackParam(kLiveSlot, TP_AMP_S, 1.f);
    eng.setTrackParam(kLiveSlot, TP_SEND_A, 0.8f);
    eng.setMasterParam(MP_BUS_A_TYPE, (float)SPACE_SMALL_HALL);
    std::vector<float> out, L(256), R(256);
    eng.live({LiveEvent::NoteOn, (uint8_t)kLiveSlot, 57, 0.8f});
    const int changes[][3] = {{80, MP_BUS_A_TYPE, SPACE_STONE}, {160, MP_OUTPUT_PROFILE, 1}, {240, MP_BUS_A_TYPE, SPACE_CLASSIC},
                              {320, MP_BUS_A_TYPE, SPACE_PLATE}, {400, MP_OUTPUT_PROFILE, 0}, {480, MP_BUS_A_TYPE, SPACE_ROOM}};
    for (int b = 0; b < 600; ++b) {
        for (auto& c : changes) if (c[0] == b) eng.setMasterParam(c[1], (float)c[2]);
        eng.audioCallback(L.data(), R.data(), 256, nullptr);
        out.insert(out.end(), L.begin(), L.end());
    }
    // A click is a burst of high frequencies: the tone (and its reverb) is a 220 Hz sine with weak
    // harmonics. High-pass at 2.5 kHz (4th order) and compare the peak in each change's window with
    // the peak of the steady stretch before the first change.
    std::vector<float> hf(out.size());
    { Biquad h1, h2; h1.setHighpass(2500.f, 0.54f); h2.setHighpass(2500.f, 1.31f);
      for (size_t i = 0; i < out.size(); ++i) hf[i] = h2.process(h1.process(out[i])); }
    auto pk = [&](size_t a, size_t b) { double m = 0; for (size_t i = a; i < b; ++i) m = std::max(m, (double)std::fabs(hf[i])); return m; };
    const double own = pk(40 * 256, 80 * 256);
    double after = 0;
    for (auto& c : changes) {
        double p = pk((size_t)c[0] * 256, (size_t)(c[0] + 79) * 256);
        size_t at = c[0] * 256; for (size_t i = at; i < (size_t)(c[0] + 79) * 256; ++i) if (std::fabs(hf[i]) >= p) { at = i; break; }
        after = std::max(after, p);
        std::printf("    change at block %d (%s -> %d): high-frequency peak %.1f dB re the steady tone's, at +%.0f ms\n", c[0], c[1] == MP_BUS_A_TYPE ? "space" : "profile", c[2], db(p / own), (at - c[0] * 256) / 48.0);
    }
    double tone = rms(out, 40 * 256, 80 * 256);
    std::printf("    steady: tone %.1f dBFS rms, its high-frequency peak %.1f dB below it\n", db(tone), db(tone / own));
    CHECK(after < 2.0 * own, "a switch clicks: high-frequency peak %.1f dB over the steady tone's", db(after / own));
}
