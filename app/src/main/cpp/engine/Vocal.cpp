#include "Vocal.h"
#include <algorithm>
#include <cmath>
#include "Common.h"
#include "PitchTracker.h"

namespace nigun {

namespace {

struct Degree { float pitch; bool asc, desc; };

std::vector<Degree> degreesOf(const VocalScale& s) {
    std::vector<Degree> d;
    for (int n = 24; n <= 108; ++n) {
        const int k = ((n - s.root) % 12 + 12) % 12;
        const bool a = (s.maskAsc >> k) & 1, de = (s.maskDesc >> k) & 1;
        if (!a && !de) continue;
        d.push_back({(float)n + s.cents[n % 12] * 0.01f, a, de});
    }
    std::sort(d.begin(), d.end(), [](const Degree& x, const Degree& y) { return x.pitch < y.pitch; });
    return d;
}

float nearest(const std::vector<Degree>& d, float c, int form /*0 any, 1 asc, 2 desc*/) {
    float best = 0.f, bd = 1e9f;
    for (auto& g : d) {
        if (form == 1 && !g.asc) continue;
        if (form == 2 && !g.desc) continue;
        float e = std::fabs(g.pitch - c);
        if (e < bd) { bd = e; best = g.pitch; }
    }
    return best;
}

// The degree for a sung pitch `c` after a note on `prev` (0 = none): the descending form when the line
// falls, the ascending one when it rises, unless the singer was clearly on the other form's degree.
float chooseDegree(const std::vector<Degree>& d, float c, float prev) {
    const float na = nearest(d, c, 1), nd = nearest(d, c, 2);
    if (std::fabs(na - nd) < 1e-4f) return na;
    float pick;
    if (prev > 0.f && c < prev - 0.3f) pick = nd;
    else if (prev > 0.f && c > prev + 0.3f) pick = na;
    else return std::fabs(c - na) <= std::fabs(c - nd) ? na : nd;
    const float other = pick == na ? nd : na;
    if (std::fabs(c - other) + 0.35f < std::fabs(c - pick)) pick = other;
    return pick;
}

float median(std::vector<float> v) {
    if (v.empty()) return 0.f;
    std::nth_element(v.begin(), v.begin() + v.size() / 2, v.end());
    return v[v.size() / 2];
}

std::vector<float> monoOf(const SampleBuffer& in) {
    std::vector<float> m((size_t)in.frames);
    for (int64_t i = 0; i < in.frames; ++i) m[(size_t)i] = 0.5f * (in.left[(size_t)i] + in.right[(size_t)i]);
    return m;
}

void smooth(std::vector<float>& v, float ms) {
    if (ms < 0.5f) return;
    const float coef = std::exp(-((float)kVocalHop / kSampleRate) / (ms * 0.001f));
    float y = v.empty() ? 0.f : v[0];
    for (auto& x : v) { y = coef * y + (1.f - coef) * x; x = y; }
}

}  // namespace

VocalAnalysis analyseVocal(const std::vector<float>& mono, const VocalScale& s) {
    VocalAnalysis A;
    const auto fr = trackPitch(mono.data(), (int64_t)mono.size(), kSampleRate, (float)kVocalHop / kSampleRate);
    const int F = (int)fr.size();
    A.midi.assign((size_t)F, 0.f); A.center.assign((size_t)F, 0.f); A.target.assign((size_t)F, 0.f); A.note.assign((size_t)F, -1);
    // The tracker works at 16 kHz; a correction aimed at a few cents needs the period at full rate: refine
    // each voiced frame's period by the difference function at 48 kHz within +-3 % of the tracker's, with
    // parabolic interpolation (the tracker's octave and voicing decisions are kept).
    const int64_t N = (int64_t)mono.size();
    for (int i = 0; i < F; ++i) {
        float f0 = fr[(size_t)i].f0;
        if (f0 <= 0.f) continue;
        const float P = kSampleRate / f0;
        const int W = std::max(512, (int)(2.5f * P));
        const int64_t c = (int64_t)i * kVocalHop - W / 2;
        const int lo = std::max(2, (int)std::floor(P * 0.97f)), hi = (int)std::ceil(P * 1.03f) + 1;
        if (c >= 0 && c + W + hi + 1 < N) {
            std::vector<float> d((size_t)(hi - lo + 1));
            for (int tau = lo; tau <= hi; ++tau) {
                double acc = 0.0;
                const float* x = &mono[(size_t)c];
                for (int k = 0; k < W; ++k) { const float e = x[k] - x[k + tau]; acc += e * e; }
                d[(size_t)(tau - lo)] = (float)acc;
            }
            int b = 0;
            for (int k = 1; k < (int)d.size(); ++k) if (d[(size_t)k] < d[(size_t)b]) b = k;
            if (b > 0 && b + 1 < (int)d.size()) {
                const float y0 = d[(size_t)b - 1], y1 = d[(size_t)b], y2 = d[(size_t)b + 1];
                const float den = y0 - 2.f * y1 + y2;
                const float off = den > 1e-12f ? 0.5f * (y0 - y2) / den : 0.f;
                f0 = kSampleRate / ((float)(lo + b) + clampf(off, -0.5f, 0.5f));
            }
        }
        A.midi[(size_t)i] = 69.f + 12.f * std::log2(f0 / 440.f);
    }
    const auto deg = degreesOf(s);
    if (deg.empty()) return A;
    // the note under the vibrato: a running median over one vibrato cycle (+-90 ms) inside the voiced run
    const int R = 18;
    int i = 0;
    float prevTarget = 0.f;
    while (i < F) {
        if (A.midi[(size_t)i] <= 0.f) { ++i; continue; }
        int b = i;
        while (b + 1 < F && A.midi[(size_t)b + 1] > 0.f) ++b;
        std::vector<float> win;
        for (int k = i; k <= b; ++k) {
            win.clear();
            for (int j = std::max(i, k - R); j <= std::min(b, k + R); ++j) win.push_back(A.midi[(size_t)j]);
            A.center[(size_t)k] = median(win);
        }
        // segmentation with hysteresis: a new degree must be nearer by 15 c for 30 ms
        float cur = 0.f;
        int noteStart = i, streakStart = -1, streakLen = 0;
        float streakDeg = 0.f;
        auto closeNote = [&](int last) {
            if (last < noteStart) return;
            VocalNote n; n.firstFrame = noteStart; n.lastFrame = last; n.target = cur;
            std::vector<float> c(A.center.begin() + noteStart, A.center.begin() + last + 1);
            n.sung = median(c);
            const int idx = (int)A.notes.size();
            for (int k = noteStart; k <= last; ++k) { A.target[(size_t)k] = cur; A.note[(size_t)k] = idx; }
            A.notes.push_back(n);
            prevTarget = cur;
        };
        for (int k = i; k <= b; ++k) {
            const float c = A.center[(size_t)k];
            if (cur == 0.f) { cur = chooseDegree(deg, c, prevTarget); noteStart = k; continue; }
            const float d = chooseDegree(deg, c, cur);
            if (std::fabs(d - cur) > 1e-4f && std::fabs(c - d) < std::fabs(c - cur) - 0.15f) {
                if (streakLen > 0 && std::fabs(d - streakDeg) < 1e-4f) ++streakLen;
                else { streakDeg = d; streakStart = k; streakLen = 1; }
                if (streakLen >= 6) {
                    closeNote(streakStart - 1);
                    cur = streakDeg; noteStart = streakStart; streakLen = 0;
                }
            } else {
                streakLen = 0;
            }
        }
        closeNote(b);
        i = b + 1;
    }
    return A;
}

std::vector<float> psolaShift(const std::vector<float>& x, const std::vector<float>& hz, const std::vector<float>& ratio) {
    const int64_t N = (int64_t)x.size();
    std::vector<float> out((size_t)N, 0.f);
    if (N == 0 || hz.empty()) return x;
    const int F = (int)hz.size();
    auto frameAt = [&](double t) { return std::clamp((int)std::lround(t / kVocalHop), 0, F - 1); };
    const int Pu = kVocalHop;   // unvoiced grains: 5 ms apart, 10 ms long, passed through as they are
    // ---- analysis pitch marks: one per glottal period, on the waveform's peak
    std::vector<int64_t> mp; std::vector<int> per; std::vector<double> perF;   // window half-length, exact period
    int64_t t = 0; bool prevV = false;
    while (t < N) {
        const float h = hz[(size_t)frameAt((double)t)];
        if (h > 0.f) {
            const double Pf = std::clamp((double)kSampleRate / h, 48.0, 800.0);
            const int P = (int)std::lround(Pf);
            int64_t lo, hi;
            if (!prevV) { lo = t; hi = std::min(N - 1, t + P - 1); }
            else { lo = std::max<int64_t>(0, t - P / 6); hi = std::min(N - 1, t + P / 6); }
            int64_t best = t < N ? t : N - 1; float bv = -1e9f;
            for (int64_t j = lo; j <= hi; ++j) if (x[(size_t)j] > bv) { bv = x[(size_t)j]; best = j; }
            if (!mp.empty() && best <= mp.back()) best = mp.back() + 1;
            if (best >= N) break;
            mp.push_back(best); per.push_back(P); perF.push_back(Pf); prevV = true;
            t = best + P;
        } else {
            if (!mp.empty() && t <= mp.back()) t = mp.back() + 1;
            mp.push_back(t); per.push_back(0); perF.push_back(0.0); prevV = false;
            t += Pu;
        }
    }
    if (mp.empty()) return x;
    // ---- synthesis: grains of two periods (Hann), the nearest analysis mark's, spaced period / ratio
    const size_t M = mp.size();
    size_t k = 0;
    double ts = 0.0;
    while (ts < (double)N) {
        while (k + 1 < M && std::fabs((double)mp[k + 1] - ts) <= std::fabs((double)mp[k] - ts)) ++k;
        const bool voiced = per[k] > 0;
        const int P = voiced ? per[k] : Pu;
        const float r = voiced ? std::clamp(ratio[(size_t)frameAt(ts)], 0.25f, 4.f) : 1.f;
        const int64_t c = mp[k], o = std::llround(ts);
        for (int j = -P; j < P; ++j) {
            const int64_t xi = c + j, oi = o + j;
            if (xi < 0 || xi >= N || oi < 0 || oi >= N) continue;
            const float w = 0.5f + 0.5f * std::cos(kPi * (float)j / (float)P);
            out[(size_t)oi] += x[(size_t)xi] * w;
        }
        // the exact period: grains spaced by a rounded one would be off by up to 0.35 % (6 c) at a high voice
        ts += (voiced ? perF[k] : (double)P) / r;
    }
    return out;
}

SampleBuffer correctVocal(const SampleBuffer& in, const VocalScale& s, const VocalCorrectOptions& o, float* report) {
    const auto mono = monoOf(in);
    const VocalAnalysis A = analyseVocal(mono, s);
    const int F = (int)A.midi.size();
    std::vector<float> corr((size_t)F, 0.f), hz((size_t)F, 0.f);
    double errBefore = 0.0, errAfter = 0.0; int voiced = 0;
    const float amount = clampf(o.amount, 0.f, 1.f), vib = clampf(o.vibrato, 0.f, 1.f);
    for (int i = 0; i < F; ++i) {
        const float m = A.midi[(size_t)i];
        if (m <= 0.f || A.note[(size_t)i] < 0) continue;
        hz[(size_t)i] = 440.f * std::exp2((m - 69.f) / 12.f);
        const float tgt = A.target[(size_t)i];
        const float desired = tgt + vib * (m - A.center[(size_t)i]);
        corr[(size_t)i] = clampf(desired - m, -2.f, 2.f) * amount;
        errBefore += std::fabs(A.center[(size_t)i] - tgt) * 100.0;
        ++voiced;
    }
    smooth(corr, o.speedMs);
    // predicted: how far the corrected pitch is from the wanted one (the degree, plus the kept vibrato) after the retune time
    for (int i = 0; i < F; ++i) {
        const float m = A.midi[(size_t)i];
        if (m <= 0.f || A.note[(size_t)i] < 0) continue;
        const float wanted = m + clampf(A.target[(size_t)i] + vib * (m - A.center[(size_t)i]) - m, -2.f, 2.f) * amount;
        errAfter += std::fabs(m + corr[(size_t)i] - wanted) * 100.0;
    }
    std::vector<float> ratio((size_t)F);
    for (int i = 0; i < F; ++i) ratio[(size_t)i] = std::exp2(corr[(size_t)i] / 12.f);
    SampleBuffer out;
    out.left = psolaShift(in.left, hz, ratio);
    out.right = psolaShift(in.right, hz, ratio);
    out.frames = in.frames;
    if (report) {
        report[0] = (float)A.notes.size(); report[1] = (float)voiced;
        report[2] = voiced ? (float)(errBefore / voiced) : 0.f; report[3] = voiced ? (float)(errAfter / voiced) : 0.f;
    }
    return out;
}

float harmonyTarget(const VocalScale& s, float t, int mode, float prev) {
    const auto all = degreesOf(s);
    if (all.empty()) return t;
    int idx = 0; float bd = 1e9f;
    for (int i = 0; i < (int)all.size(); ++i) { float e = std::fabs(all[(size_t)i].pitch - t); if (e < bd) { bd = e; idx = i; } }
    switch (mode) {
        case HARM_THIRD_UP: return all[(size_t)std::min((int)all.size() - 1, idx + 2)].pitch;
        case HARM_THIRD_DOWN: return all[(size_t)std::max(0, idx - 2)].pitch;
        case HARM_FOURTH_DOWN: {
            float best = t - 5.f, be = 1e9f;
            for (auto& g : all) {
                if (g.pitch > t - 3.5f) continue;    // a fourth, never a third
                float e = std::fabs(g.pitch - (t - 5.f));
                if (e < be) { be = e; best = g.pitch; }
            }
            return best;
        }
        case HARM_ISON: default: {
            // hold the drone while it stays under the melody (a step to an octave below)
            if (prev > 0.f && prev <= t - 0.9f && prev >= t - 12.f) return prev;
            const int k7 = (s.maskAsc | s.maskDesc) >> 7 & 1;
            float best = 0.f;
            for (int oct = 1; oct <= 8; ++oct) {
                const int ton = s.root + 12 * oct;
                const float a = (float)ton + s.cents[ton % 12] * 0.01f;
                if (a <= t - 2.f) best = std::max(best, a);
                if (k7) {
                    const int fi = ton + 7;
                    const float f = (float)fi + s.cents[fi % 12] * 0.01f;
                    if (f <= t - 2.f) best = std::max(best, f);
                }
            }
            return best > 0.f ? best : t - 12.f;
        }
    }
}

SampleBuffer harmonizeVocal(const SampleBuffer& in, const VocalScale& s, int mode, float* report) {
    const auto mono = monoOf(in);
    const VocalAnalysis A = analyseVocal(mono, s);
    const int F = (int)A.midi.size();
    std::vector<float> iv(A.notes.size(), 0.f);
    float prev = 0.f; double sum = 0.0;
    for (size_t n = 0; n < A.notes.size(); ++n) {
        const float h = harmonyTarget(s, A.notes[n].target, mode, prev);
        iv[n] = h - A.notes[n].target; prev = h; sum += std::fabs(iv[n]);
    }
    std::vector<float> semis((size_t)F, 0.f), hz((size_t)F, 0.f);
    float last = 0.f;
    for (int i = 0; i < F; ++i) {
        const int n = A.note[(size_t)i];
        if (n >= 0) { last = iv[(size_t)n]; hz[(size_t)i] = 440.f * std::exp2((A.midi[(size_t)i] - 69.f) / 12.f); }
        semis[(size_t)i] = last;    // unvoiced frames pass through anyway; holding avoids a glide into the next note
    }
    smooth(semis, 12.f);
    std::vector<float> ratio((size_t)F);
    for (int i = 0; i < F; ++i) ratio[(size_t)i] = std::exp2(semis[(size_t)i] / 12.f);
    SampleBuffer out;
    out.left = psolaShift(in.left, hz, ratio);
    out.right = psolaShift(in.right, hz, ratio);
    out.frames = in.frames;
    if (report) { report[0] = (float)A.notes.size(); report[1] = A.notes.empty() ? 0.f : (float)(sum / A.notes.size()); }
    return out;
}

}  // namespace nigun
