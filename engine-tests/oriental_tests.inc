// ---------------------------------------------------------------- oriental models (PhysicalModels.cpp)
// The flagship instruments measured as instruments: velocity changes the timbre, repeated strokes
// differ, nothing clicks, low courses ring longer, legato connects without a new attack, quarter
// tones are exact in the steady state, a qanun course follows its mandal while it rings, the risha
// alternates down and up. Settings follow the app's presets (instruments/Presets.kt).

namespace {
struct OrientalPreset { const char* name; int kind; std::vector<std::pair<int, float>> p; int note; };
const std::vector<OrientalPreset>& orientalPresets() {
    static const std::vector<OrientalPreset> v = {
        {"oud", KIND_LUTE, {{TP_K1, 0.f}, {TP_K2, 0.55f}, {TP_K3, 0.5f}, {TP_K4, 0.5f}, {TP_K5, 0.5f}, {TP_K6, 0.f}, {TP_K7, 0.3f},
                            {TP_K8, 0.45f}, {TP_K9, 0.5f}, {TP_AMP_R, 0.18f}, {TP_VEL_SENS, 0.75f}}, 55},
        {"qanun", KIND_LUTE, {{TP_K1, 0.2f}, {TP_K2, 0.7f}, {TP_K3, 0.5f}, {TP_K4, 0.6f}, {TP_K5, 0.5f}, {TP_K6, 0.f}, {TP_K7, 0.5f},
                              {TP_K8, 0.35f}, {TP_K9, 0.5f}, {TP_AMP_R, 0.5f}, {TP_VEL_SENS, 0.75f}}, 64},
        {"buzuq", KIND_LUTE, {{TP_K1, 0.4f}, {TP_K2, 0.7f}, {TP_K4, 0.6f}, {TP_K6, 0.3f}, {TP_K8, 0.5f}, {TP_AMP_R, 0.18f}}, 60},
        {"santur", KIND_HAMMERED, {{TP_K1, 0.75f}, {TP_K2, 1.f}, {TP_K3, 0.45f}, {TP_K4, 0.7f}, {TP_K5, 0.3f}, {TP_K6, 0.6f}, {TP_K7, 0.f},
                                   {TP_K8, 0.f}, {TP_AMP_R, 0.4f}}, 64},
        {"arabic violin", KIND_BOWED, {{TP_K1, 0.4f}, {TP_K2, 0.35f}, {TP_K3, 0.5f}, {TP_K4, 0.25f}, {TP_K5, 0.3f}, {TP_K6, 0.15f},
                                       {TP_K7, 0.85f}, {TP_K8, 0.2f}, {TP_AMP_A, 0.09f}, {TP_AMP_S, 1.f}, {TP_AMP_R, 0.22f},
                                       {TP_VEL_SENS, 0.4f}, {TP_MONO, 1.f}, {TP_GLIDE, 0.12f}}, 64},
        {"kamancheh", KIND_BOWED, {{TP_K1, 0.45f}, {TP_K2, 0.25f}, {TP_K3, 0.6f}, {TP_K4, 1.f}, {TP_K5, 0.75f}, {TP_K6, 0.3f},
                                   {TP_K7, 0.8f}, {TP_K8, 0.2f}, {TP_AMP_A, 0.09f}, {TP_AMP_S, 1.f}, {TP_AMP_R, 0.22f},
                                   {TP_VEL_SENS, 0.4f}, {TP_MONO, 1.f}, {TP_GLIDE, 0.08f}}, 67},
        {"ney", KIND_FLUTE, {{TP_K1, 0.3f}, {TP_K2, 0.45f}, {TP_K3, 0.65f}, {TP_K4, 0.25f}, {TP_K5, 0.6f}, {TP_K6, 0.6f}, {TP_K7, 0.4f},
                             {TP_K8, 0.15f}, {TP_AMP_A, 0.07f}, {TP_AMP_S, 1.f}, {TP_AMP_R, 0.12f}, {TP_VEL_SENS, 0.4f},
                             {TP_MONO, 1.f}, {TP_GLIDE, 0.035f}, {TP_K9, 1.f}}, 67},   // (K9: the ney's measured radiation, round 6)
        {"kawala", KIND_FLUTE, {{TP_K1, 0.95f}, {TP_K2, 0.85f}, {TP_K3, 0.6f}, {TP_K4, 1.f}, {TP_K5, 0.85f}, {TP_K6, 0.25f}, {TP_K7, 0.9f},
                                {TP_K8, 0.f}, {TP_AMP_A, 0.03f}, {TP_AMP_S, 1.f}, {TP_AMP_R, 0.12f}, {TP_VEL_SENS, 0.4f},
                                {TP_MONO, 1.f}, {TP_GLIDE, 0.05f}, {TP_K9, 1.f}}, 69},
    };
    return v;
}
void orientalSetup(ParamStore& ps, int slot, const OrientalPreset& o) {
    setDefaults(ps, slot, o.kind);
    ps.track[slot][TP_CUTOFF].store(18000.f);
    for (auto& [id, val] : o.p) ps.track[slot][id].store(val);
}
// isolated second-difference spikes (a discontinuity), as scripts/oriental/lab.py measures them
int clickCount(const std::vector<float>& x, std::vector<double>* where = nullptr) {
    const int n = (int)x.size();
    if (n < 4) return 0;
    std::vector<float> d2(n, 0.f);
    for (int i = 2; i < n; ++i) d2[i] = std::fabs(x[i] - 2.f * x[i - 1] + x[i - 2]);
    const int w = (int)(0.019 * kSampleRate), g = (int)(0.001 * kSampleRate);
    // running maxima over [i-g-w, i-g) and (i+g, i+g+w] by a monotonic deque, done twice
    auto windowMax = [&](bool forward) {
        std::vector<float> out(n, 0.f);
        std::vector<int> dq; size_t head = 0;
        for (int k = 0; k < n; ++k) {
            const int i = forward ? k : n - 1 - k;
            const int src = forward ? i - g : i + g;   // newest sample allowed in the window
            if (src >= 0 && src < n) {
                while (dq.size() > head && d2[dq.back()] <= d2[src]) dq.pop_back();
                dq.push_back(src);
            }
            while (dq.size() > head && (forward ? dq[head] < i - g - w : dq[head] > i + g + w)) ++head;
            out[i] = dq.size() > head ? d2[dq[head]] : 0.f;
        }
        return out;
    };
    const auto left = windowMax(true), right = windowMax(false);
    int count = 0, last = -100000;
    for (int i = 2; i < n; ++i)
        if (d2[i] > 2e-4f && d2[i] > 5.f * std::max(left[i], right[i]) && i - last > 240) {
            ++count; last = i;
            if (where) where->push_back(i / (double)kSampleRate);
        }
    return count;
}
double centroidOf(const std::vector<float>& x, size_t a, size_t n) { return spectralCentroid(x, a, n); }
// steady pitch: median of YIN frames in [a, b)
float steadyPitch(const std::vector<float>& x, size_t a, size_t b) { return medianPitch(x, a, b); }
}  // namespace

TEST(oriental_velocity_changes_timbre) {
    // soft and hard strokes / bows / breaths: the hard one is louder AND brighter
    for (auto& o : orientalPresets()) {
        double cent[2], lvl[2];
        for (int i = 0; i < 2; ++i) {
            ParamStore ps; SamplePool pool;
            orientalSetup(ps, 0, o);
            Song s = makeSong({noteTrack(0, o.kind, {{0, 1440, o.note, i == 0 ? 0.25f : 1.f}})});
            auto r = offline(s, ps, pool, 1440, 0.f);
            const size_t a = o.kind == KIND_LUTE || o.kind == KIND_HAMMERED ? 0 : (size_t)(0.3 * kSampleRate);
            cent[i] = centroidOf(r.L, a, (size_t)(0.3 * kSampleRate));
            if (o.kind == KIND_FLUTE) {
                // a soft breath is also airier (more noise), which raises a plain centroid: for the
                // flutes measure the harmonic brightness instead (harmonic-weighted mean frequency)
                const float f0 = midiToHz((float)o.note);
                double num = 0, den = 0;
                for (int h = 1; h <= 10; ++h) { double m = goertzel(r.L, f0 * h, a, a + (size_t)(0.3 * kSampleRate)); num += m * f0 * h; den += m; }
                cent[i] = num / std::max(den, 1e-12);
            }
            lvl[i] = db(rms(r.L, a, a + (size_t)(0.3 * kSampleRate)));
        }
        std::printf("    %-13s soft: %5.0f Hz %+6.1f dB   hard: %5.0f Hz %+6.1f dB   (centroid x%.2f, %+.1f dB)\n", o.name, cent[0], lvl[0],
                    cent[1], lvl[1], cent[1] / cent[0], lvl[1] - lvl[0]);
        CHECK(cent[1] > cent[0] * 1.08, "%s: a harder stroke is brighter (%.0f vs %.0f Hz)", o.name, cent[1], cent[0]);
        CHECK(lvl[1] > lvl[0] + 3.0, "%s: and louder (%.1f vs %.1f dB)", o.name, lvl[1], lvl[0]);
    }
}

TEST(oriental_repeated_notes_differ) {
    // eight identical notes (same key, same velocity, on the grid): no two strokes may be copies
    for (auto& o : orientalPresets()) {
        ParamStore ps; SamplePool pool;
        orientalSetup(ps, 0, o);
        ps.track[0][TP_LFO_PITCH].store(0.f);
        std::vector<std::tuple<int64_t, int64_t, int, float>> notes;
        for (int k = 0; k < 8; ++k) notes.push_back({k * 1440, 960, o.note, 0.8f});
        Song s = makeSong({noteTrack(0, o.kind, notes)});
        auto r = offline(s, ps, pool, 8 * 1440, 0.f);
        const size_t step = (size_t)(1440 * spt(120)), len = (size_t)(0.04 * kSampleRate);
        double corrSum = 0, lv[8];
        for (int k = 0; k < 8; ++k) lv[k] = db(rms(r.L, k * step, k * step + (size_t)(0.15 * kSampleRate)));
        for (int k = 0; k < 7; ++k) {
            // best normalised cross-correlation of the first 40 ms (timing differences do not count)
            double best = 0;
            const float* x = &r.L[k * step];
            const float* y = &r.L[(k + 1) * step];
            double ex = 0, ey = 0;
            for (size_t i = 0; i < len; ++i) { ex += (double)x[i] * x[i]; ey += (double)y[i] * y[i]; }
            for (int lag = -240; lag <= 240; lag += 2) {
                double c = 0;
                for (size_t i = 240; i + 240 < len; ++i) c += (double)x[i] * y[(int)i + lag];
                best = std::max(best, std::fabs(c) / std::sqrt(ex * ey + 1e-30));
            }
            corrSum += best;
        }
        double mean = 0, sd = 0;
        for (double l : lv) mean += l / 8;
        for (double l : lv) sd += (l - mean) * (l - mean) / 8;
        sd = std::sqrt(sd);
        std::printf("    %-13s level sd %.2f dB, waveform similarity %.3f\n", o.name, sd, corrSum / 7);
        CHECK(corrSum / 7 < 0.99, "%s: repeated notes are copies (similarity %.3f)", o.name, corrSum / 7);
        CHECK(sd > 0.1, "%s: repeated notes all at the same level (sd %.2f dB)", o.name, sd);
    }
}

TEST(oriental_models_never_click) {
    // phrases with what used to click: a fast tremolo on one course (re-strikes of a ringing string),
    // runs, held notes released, mono re-articulation and legato; no isolated discontinuity anywhere
    for (auto& o : orientalPresets()) {
        ParamStore ps; SamplePool pool;
        orientalSetup(ps, 0, o);
        std::vector<std::tuple<int64_t, int64_t, int, float>> notes;
        int64_t t = 0;
        for (int k = 0; k < 8; ++k) { notes.push_back({t, 220, o.note + (k * 5) % 9 - 4, 0.6f + 0.05f * (k % 3)}); t += 240; }
        for (int k = 0; k < 24; ++k) { notes.push_back({t, 55, o.note, k % 2 ? 0.55f : 0.85f}); t += 60; }   // tremolo (1/32 at 120)
        notes.push_back({t, 900, o.note + 2, 0.8f}); notes.push_back({t + 700, 900, o.note + 4, 0.8f});      // legato overlap
        t += 2000;
        notes.push_back({t, 1920, o.note - 5, 0.9f});
        Song s = makeSong({noteTrack(0, o.kind, notes)});
        s.tuningCents[4] = -50.f; s.tuningCents[11] = -50.f;
        auto r = offline(s, ps, pool, t + 1920, 1.5f);
        std::vector<double> where;
        const int c = clickCount(r.L, &where);
        std::printf("    %-13s %d clicks in %.1f s%s", o.name, c, r.L.size() / (double)kSampleRate, c ? " at" : "\n");
        if (c) { for (double w : where) std::printf(" %.3f", w); std::printf("\n"); }
        CHECK(c == 0, "%s clicks %d times", o.name, c);
    }
}

TEST(oriental_low_courses_ring_longer) {
    // T60 of a low and a high note (-5..-35 dB fit on the 10 ms envelope): low courses sustain longer,
    // as on the real instruments (heavier, longer strings)
    for (const char* name : {"oud", "qanun", "santur"}) {
        const OrientalPreset* o = nullptr;
        for (auto& x : orientalPresets()) if (std::string(x.name) == name) o = &x;
        double t60[2];
        for (int i = 0; i < 2; ++i) {
            ParamStore ps; SamplePool pool;
            orientalSetup(ps, 0, *o);
            ps.track[0][TP_K7].store(0.f);   // without the sympathetic strings (they ring on their own)
            const int key = i == 0 ? o->note - 12 : o->note + 12;
            Song s = makeSong({noteTrack(0, o->kind, {{0, 3840 * 2, key, 0.8f}})});
            auto r = offline(s, ps, pool, 3840 * 2, 0.f);
            std::vector<double> env;
            for (size_t a = 0; a + 480 <= r.L.size(); a += 480) env.push_back(db(rms(r.L, a, a + 480)));
            size_t pk = 0; for (size_t k = 0; k < 30 && k < env.size(); ++k) if (env[k] > env[pk]) pk = k;
            size_t i0 = pk, i1 = pk;
            while (i0 < env.size() && env[i0] > env[pk] - 5) ++i0;
            while (i1 < env.size() && env[i1] > env[pk] - 35) ++i1;
            if (i1 >= env.size()) i1 = env.size() - 1;
            double sx = 0, sy = 0, sxx = 0, sxy = 0; int nn = 0;
            for (size_t k = i0; k < i1; ++k) { double xx = k * 0.01; sx += xx; sy += env[k]; sxx += xx * xx; sxy += xx * env[k]; ++nn; }
            double slope = (nn * sxy - sx * sy) / std::max(1e-9, nn * sxx - sx * sx);
            t60[i] = slope < 0 ? -60.0 / slope : 99.0;
        }
        std::printf("    %-7s T60 an octave below: %.2f s, an octave above: %.2f s\n", name, t60[0], t60[1]);
        CHECK(t60[0] > t60[1] * 1.3, "%s low notes ring longer (%.2f vs %.2f s)", name, t60[0], t60[1]);
    }
}

TEST(oriental_legato_connects_without_reattack) {
    // mono legato on the bowed and blown models: the second note continues the first (no dip, no new
    // attack spike), the slide lands exactly on the new note (Rast's half-flat E included)
    for (const char* name : {"arabic violin", "kamancheh", "ney"}) {
        const OrientalPreset* o = nullptr;
        for (auto& x : orientalPresets()) if (std::string(x.name) == name) o = &x;
        ParamStore ps; SamplePool pool;
        orientalSetup(ps, 0, *o);
        ps.track[0][TP_LFO_PITCH].store(0.f);
        const int b = o->note < 66 ? 64 : 71, a = b - 3;   // up a minor third to E or B (half-flat in Rast)
        Song s = makeSong({noteTrack(0, o->kind, {{0, 2400, a, 0.8f}, {1920, 2880, b, 0.8f}})});
        s.tuningCents[4] = -50.f; s.tuningCents[11] = -50.f;
        auto r = offline(s, ps, pool, 4800, 0.f);
        const size_t at = (size_t)(1920 * spt(120));
        const double pre = db(rms(r.L, at - 4800, at));
        double lo = 1e9, hi = -1e9;
        for (size_t x = at - 960; x < at + 4800; x += 240) { double l = db(rms(r.L, x, x + 240)); lo = std::min(lo, l); hi = std::max(hi, l); }
        const float hz = steadyPitch(r.L, at + (size_t)(0.35 * kSampleRate), at + (size_t)(1.2 * kSampleRate));
        const float want = midiToHz((float)b - 0.5f);
        const float cents = 1200.f * std::log2(std::max(hz, 1.f) / want);
        const int c = clickCount(r.L);
        std::printf("    %-13s legato step: level before %.1f dB, during the step %+.1f..%+.1f dB, lands on %.2f Hz (%+.2f c), clicks %d\n",
                    name, pre, lo - pre, hi - pre, hz, cents, c);
        CHECK(lo - pre > -9.0, "%s: the sound dips at the legato step (%.1f dB)", name, lo - pre);
        CHECK(hi - pre < 4.0, "%s: a new attack at the legato step (%+.1f dB)", name, hi - pre);
        CHECK(std::fabs(cents) < 1.5f, "%s: the slide lands %+.2f cents off", name, cents);
        CHECK(c == 0, "%s: %d clicks", name, c);
    }
}

TEST(oriental_quarter_tones_exact_in_steady_state) {
    // the half-flat E and B of Rast (-50 cents) on every flagship model, measured after the attack:
    // within 1 cent of the table (plucked and hammered courses: the beating course's mean pitch)
    for (auto& o : orientalPresets()) {
        for (int key : {o.note < 66 ? 64 : 71, o.note < 66 ? 71 : 76}) {
            ParamStore ps; SamplePool pool;
            orientalSetup(ps, 0, o);
            ps.track[0][TP_LFO_PITCH].store(0.f);
            ps.track[0][TP_K7].store(o.kind == KIND_LUTE ? 0.f : ps.track[0][TP_K7].load());
            Song s = makeSong({noteTrack(0, o.kind, {{0, 3840, key, 0.8f}})});
            s.tuningCents[4] = -50.f; s.tuningCents[11] = -50.f;
            auto r = offline(s, ps, pool, 3840, 0.f);
            const float hz = steadyPitch(r.L, (size_t)(0.5 * kSampleRate), (size_t)(1.4 * kSampleRate));
            const float want = midiToHz((float)key - 0.5f);
            const float cents = 1200.f * std::log2(std::max(hz, 1.f) / want);
            std::printf("    %-13s %s half-flat (%d): %.2f Hz, want %.2f (%+.2f c)\n", o.name, key % 12 == 4 ? "E" : "B", key, hz, want, cents);
            CHECK(std::fabs(cents) < 1.f, "%s key %d is %+.2f cents off the table", o.name, key, cents);
        }
    }
}

TEST(qanun_course_follows_its_mandal) {
    // a qanun course rings on E; the player flips the E mandal from natural to half-flat (the maqam
    // table changes): the ringing course glides to the new degree within ~0.1 s, without a click
    const OrientalPreset& o = orientalPresets()[1];
    ParamStore ps; SamplePool pool;
    orientalSetup(ps, 0, o);
    ps.track[0][TP_K7].store(0.f);
    auto ren = std::make_unique<Renderer>(&ps, &pool, true);
    ren->ensureTrack(0);
    Song s = makeSong({});
    ren->setSong(&s);
    ren->handleLive({LiveEvent::NoteOn, 0, 64, 0.85f});
    std::vector<float> A(kSampleRate), AR(kSampleRate), B(kSampleRate), BR(kSampleRate);
    ren->process(A.data(), AR.data(), kSampleRate / 2);
    const float before = steadyPitch(A, 4800, kSampleRate / 2);
    s.tuningCents[4] = -50.f;   // the mandal flips
    ren->process(B.data(), BR.data(), kSampleRate / 2);
    const float after = steadyPitch(B, (size_t)(0.12 * kSampleRate), kSampleRate / 2);
    std::vector<float> joined(A.begin(), A.begin() + kSampleRate / 2);
    joined.insert(joined.end(), B.begin(), B.begin() + kSampleRate / 2);
    const int c = clickCount(joined);
    const float c0 = 1200.f * std::log2(before / 329.628f), c1 = 1200.f * std::log2(after / 320.244f);
    std::printf("    mandal: E natural %.2f Hz (%+.2f c), after the flip %.2f Hz (%+.2f c from E half-flat), clicks %d\n", before, c0, after, c1, c);
    CHECK(std::fabs(c0) < 1.5f, "course before the flip %+.2f c", c0);
    CHECK(std::fabs(c1) < 1.5f, "course after the flip %+.2f c", c1);
    CHECK(c == 0, "%d clicks at the mandal flip", c);
}

TEST(oud_risha_alternates_down_and_up) {
    // a risha tremolo (16 strokes at 12 per second): down- and up-strokes alternate and do not sound
    // alike (the up-stroke is lighter, softer and catches the course from below, further along);
    // a stroke after a pause starts down again
    const OrientalPreset& o = orientalPresets()[0];
    ParamStore ps; SamplePool pool;
    orientalSetup(ps, 0, o);
    std::vector<std::tuple<int64_t, int64_t, int, float>> notes;
    for (int k = 0; k < 16; ++k) notes.push_back({k * 80, 75, 62, 0.8f});
    Song s = makeSong({noteTrack(0, o.kind, notes)});
    auto r = offline(s, ps, pool, 16 * 80, 0.5f);
    const size_t step = (size_t)(80 * spt(120));
    double down = 0, up = 0;
    std::vector<double> pd, pu;
    for (int k = 1; k < 15; ++k) {
        const size_t a = k * step;
        const double l = db(rms(r.L, a, a + step / 2));
        auto prof = bandProfile(r.L, a, (size_t)(0.03 * kSampleRate));
        auto& acc = k % 2 == 0 ? pd : pu;
        if (acc.empty()) acc.assign(prof.size(), 0.0);
        for (size_t b = 0; b < prof.size(); ++b) acc[b] += prof[b] / 7;
        if (k % 2 == 0) down += l / 7; else up += l / 7;
    }
    // spectral shape difference (dB RMS over the bands holding the sound)
    double d2 = 0; int nb = 0;
    for (size_t b = 0; b < pd.size(); ++b)
        if (pd[b] > 1e-4 && pu[b] > 1e-4) { double d = 10 * std::log10(pd[b] / pu[b]); d2 += d * d; ++nb; }
    const double shape = std::sqrt(d2 / std::max(nb, 1));
    std::printf("    risha tremolo: down-strokes %.1f dB, up-strokes %.1f dB, spectral shape differs by %.1f dB RMS\n", down, up, shape);
    CHECK(down - up > 0.4, "up-strokes are lighter (%.1f vs %.1f dB)", up, down);
    CHECK(shape > 0.6, "and sound different (%.1f dB)", shape);
}

TEST(oriental_cpu_per_voice) {
    // host CPU per voice of each flagship model with its shared body (12 sustained or re-struck voices)
    for (auto& o : orientalPresets()) {
        ParamStore ps; SamplePool pool;
        orientalSetup(ps, 0, o);
        ps.track[0][TP_MONO].store(0.f);
        if (o.kind == KIND_LUTE || o.kind == KIND_HAMMERED) ps.track[0][TP_K4].store(1.f);
        std::vector<std::tuple<int64_t, int64_t, int, float>> notes;
        for (int k = 0; k < 12; ++k) notes.push_back({0, 3840 * 4, o.note - 12 + k * 2, 0.7f});
        Song s = makeSong({noteTrack(0, o.kind, notes)});
        auto t0 = std::chrono::steady_clock::now();
        auto r = offline(s, ps, pool, 3840 * 2, 0.f);
        const double secs = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
        const double audio = r.L.size() / (double)kSampleRate;
        const double perVoice = secs / audio / 12.0 * 100.0;   // % of one core
        std::printf("    %-13s %.2f %% of one host core per voice (48 kHz)\n", o.name, perVoice);
        CHECK(perVoice < 2.0, "%s costs %.2f %% of a core per voice", o.name, perVoice);
    }
}
