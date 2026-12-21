#include "PitchTracker.h"
#include <algorithm>
#include <cmath>
#include <limits>

namespace nigun {

namespace {
constexpr int kFs = 16000;          // analysis rate: a voice's fundamental is far below 8 kHz
constexpr int kWin = 640;           // 40 ms integration window
constexpr float kMinHz = 65.f, kMaxHz = 1000.f;
constexpr int kMaxCand = 8;

struct Cand { float f0; float d; float p; };

// low-pass (windowed sinc) and resample to kFs by linear interpolation
std::vector<float> toAnalysisRate(const float* x, int64_t n, int sr) {
    std::vector<float> lp((size_t)n);
    const float fc = std::min(3800.f, 0.45f * kFs) / (float)sr;   // cycles per sample
    const int taps = std::max(15, (int)std::lround(4.0f / fc) | 1);  // ~4 cycles of the cutoff
    const int half = taps / 2;
    std::vector<float> h((size_t)taps);
    float sum = 0.f;
    for (int i = 0; i < taps; ++i) {
        int k = i - half;
        float s = k == 0 ? 2.f * fc : std::sin(2.f * (float)M_PI * fc * k) / ((float)M_PI * k);
        float w = 0.42f - 0.5f * std::cos(2.f * (float)M_PI * i / (taps - 1)) + 0.08f * std::cos(4.f * (float)M_PI * i / (taps - 1));
        h[(size_t)i] = s * w; sum += h[(size_t)i];
    }
    for (auto& v : h) v /= sum;
    // DC / rumble: one-pole high-pass at ~40 Hz before the low-pass
    std::vector<float> hp((size_t)n);
    const float a = std::exp(-2.f * (float)M_PI * 40.f / (float)sr);
    float px = 0.f, py = 0.f;
    for (int64_t i = 0; i < n; ++i) { float y = a * (py + x[i] - px); px = x[i]; py = y; hp[(size_t)i] = y; }
    const double step = (double)sr / kFs;
    const int64_t m = (int64_t)((double)n / step);
    std::vector<float> out((size_t)std::max<int64_t>(m, 0));
    for (int64_t j = 0; j < m; ++j) {
        double pos = j * step;
        int64_t i0 = (int64_t)pos; float fr = (float)(pos - i0);
        auto filt = [&](int64_t c) {
            float acc = 0.f;
            for (int t = 0; t < taps; ++t) { int64_t k = c + t - half; if (k >= 0 && k < n) acc += h[(size_t)t] * hp[(size_t)k]; }
            return acc;
        };
        out[(size_t)j] = (1.f - fr) * filt(i0) + fr * filt(i0 + 1);
    }
    return out;
}

// pYIN's prior over YIN thresholds: Beta(2, 11.33) (mean 0.15) sampled at 0.01..1.00
const std::vector<float>& thresholdWeights() {
    static std::vector<float> w = [] {
        std::vector<float> v(100);
        double s = 0;
        for (int i = 0; i < 100; ++i) { double t = (i + 1) * 0.01; v[(size_t)i] = (float)(t * std::pow(1.0 - t, 10.33)); s += v[(size_t)i]; }
        for (auto& x : v) x = (float)(x / s);
        return v;
    }();
    return w;
}
}  // namespace

std::vector<PitchFrame> trackPitch(const float* x, int64_t n, int sampleRate, float hopSeconds) {
    std::vector<PitchFrame> frames;
    if (!x || n <= 0 || sampleRate < 8000) return frames;
    std::vector<float> y = toAnalysisRate(x, n, sampleRate);
    const int64_t m = (int64_t)y.size();
    const int minLag = (int)std::floor(kFs / kMaxHz);
    const int maxLag = (int)std::ceil(kFs / kMinHz);
    const int hop = std::max(1, (int)std::lround(hopSeconds * kFs));
    const int64_t count = m / hop + 1;
    frames.resize((size_t)count);
    std::vector<std::vector<Cand>> cands((size_t)count);
    std::vector<float> buf((size_t)(kWin + maxLag + 2)), d((size_t)maxLag + 2), dn((size_t)maxLag + 2);
    const auto& tw = thresholdWeights();
    float maxDb = -120.f;

    for (int64_t f = 0; f < count; ++f) {
        const int64_t start = f * hop - kWin / 2;
        for (int i = 0; i < kWin + maxLag + 1; ++i) { int64_t k = start + i; buf[(size_t)i] = (k >= 0 && k < m) ? y[(size_t)k] : 0.f; }
        double e = 0;
        for (int i = 0; i < kWin; ++i) e += (double)buf[(size_t)i] * buf[(size_t)i];
        PitchFrame& pf = frames[(size_t)f];
        // the window centred on the frame time (the difference function looks maxLag ahead)
        pf.rmsDb = 10.f * std::log10((float)(e / kWin) + 1e-12f) + 3.01f;   // + 3 dB: the analysis signal is a sine-equivalent of the input
        maxDb = std::max(maxDb, pf.rmsDb);
        if (e / kWin < 1e-9) continue;
        // difference function and its cumulative mean normalisation
        for (int tau = 1; tau <= maxLag; ++tau) {
            double s = 0;
            const float* a = buf.data();
            const float* b = buf.data() + tau;
            for (int i = 0; i < kWin; ++i) { float dd = a[i] - b[i]; s += dd * dd; }
            d[(size_t)tau] = (float)s;
        }
        double run = 0;
        dn[0] = 1.f;
        for (int tau = 1; tau <= maxLag; ++tau) { run += d[(size_t)tau]; dn[(size_t)tau] = run > 0 ? (float)(d[(size_t)tau] * tau / run) : 1.f; }
        // candidates: local minima, refined by parabolic interpolation
        std::vector<Cand> cs;
        for (int tau = std::max(minLag, 2); tau < maxLag; ++tau) {
            if (dn[(size_t)tau] < dn[(size_t)tau - 1] && dn[(size_t)tau] <= dn[(size_t)tau + 1] && dn[(size_t)tau] < 0.7f) {
                float a = dn[(size_t)tau - 1], b = dn[(size_t)tau], c = dn[(size_t)tau + 1];
                float den = a - 2 * b + c, t = (float)tau;
                if (std::fabs(den) > 1e-9f) t += std::clamp(0.5f * (a - c) / den, -0.5f, 0.5f);
                const float f0 = kFs / t;
                if (!(f0 > 0.f && f0 < 1e5f) || !(b == b)) continue;   // never a NaN or infinite candidate into the Viterbi pass
                cs.push_back({f0, b, 0.f});
            }
        }
        if (cs.empty()) continue;
        // probability of each candidate: the thresholds under which it is YIN's answer (the first dip below)
        size_t globalMin = 0;
        for (size_t i = 1; i < cs.size(); ++i) if (cs[i].d < cs[globalMin].d) globalMin = i;
        for (int k = 0; k < 100; ++k) {
            const float s = (k + 1) * 0.01f;
            bool found = false;
            for (auto& c : cs) if (c.d < s) { c.p += tw[(size_t)k]; found = true; break; }
            if (!found) cs[globalMin].p += 0.01f * tw[(size_t)k];
        }
        float voicing = 0.f;
        for (auto& c : cs) voicing += c.p;
        std::sort(cs.begin(), cs.end(), [](const Cand& a, const Cand& b) { return a.p > b.p; });
        while (cs.size() > (size_t)kMaxCand || (!cs.empty() && cs.back().p < 1e-4f && cs.size() > 1)) cs.pop_back();
        pf.voicing = std::min(1.f, voicing);
        cands[(size_t)f] = std::move(cs);
    }

    // Viterbi over {candidates of the frame} + unvoiced. Costs in nats.
    const float quiet = std::max(maxDb - 42.f, -62.f);    // below this a frame is breath or room, not a note
    const float kSwitch = 2.5f;                          // voiced <-> unvoiced
    auto jumpCost = [](float fa, float fb) {
        float semis = std::fabs(12.f * std::log2(fb / fa));
        // steps and slides are cheap; a jump of an octave (the classic YIN error) is not
        return 0.25f * std::min(semis, 4.f) + (semis > 4.f ? 0.9f * (semis - 4.f) : 0.f);
    };
    // "unreachable": a large finite cost, not infinity. The engine is built with -ffast-math, which lets
    // the compiler assume no value is ever infinite; GCC 15 (the CI image since Dec 2026) used that to
    // drop the comparisons below, and every frame came out unvoiced. Clang happened to keep them.
    const float INF = 1e30f;
    std::vector<std::vector<float>> cost((size_t)count);
    std::vector<std::vector<int>> back((size_t)count);
    for (int64_t f = 0; f < count; ++f) {
        const auto& cs = cands[(size_t)f];
        const PitchFrame& pf = frames[(size_t)f];
        const size_t ns = cs.size() + 1;   // last = unvoiced
        std::vector<float> obs(ns);
        const float gate = pf.rmsDb < quiet ? 6.f + 0.3f * (quiet - pf.rmsDb) : 0.f;
        for (size_t i = 0; i < cs.size(); ++i) obs[i] = -std::log(std::max(cs[i].p, 1e-4f)) + gate;
        obs[ns - 1] = -std::log(std::max(1.f - pf.voicing, 0.02f)) - (pf.rmsDb < quiet ? 2.f : 0.f);
        cost[(size_t)f].assign(ns, INF);
        back[(size_t)f].assign(ns, -1);
        if (f == 0) { for (size_t i = 0; i < ns; ++i) cost[0][i] = obs[i]; continue; }
        const auto& pc = cands[(size_t)f - 1];
        const auto& prev = cost[(size_t)f - 1];
        const size_t pns = pc.size() + 1;
        for (size_t i = 0; i < ns; ++i) {
            float best = INF; int arg = -1;
            for (size_t j = 0; j < pns; ++j) {
                if (prev[j] >= INF) continue;
                bool vi = i < ns - 1, vj = j < pns - 1;
                float t = vi && vj ? jumpCost(pc[j].f0, cs[i].f0) : (vi == vj ? 0.f : kSwitch);
                if (!(t == t)) t = 50.f;   // a NaN transition is a very unlikely one, not a path that can never win or lose
                float c = prev[j] + t;
                if (c < best) { best = c; arg = (int)j; }
            }
            cost[(size_t)f][i] = best + obs[i];
            back[(size_t)f][i] = arg;
        }
    }
    // backtrack
    if (count > 0) {
        const auto& last = cost[(size_t)count - 1];
        int s = (int)(std::min_element(last.begin(), last.end()) - last.begin());
        for (int64_t f = count - 1; f >= 0; --f) {
            const auto& cs = cands[(size_t)f];
            PitchFrame& pf = frames[(size_t)f];
            if (s >= 0 && (size_t)s < cs.size()) { pf.f0 = cs[(size_t)s].f0; pf.clarity = 1.f - cs[(size_t)s].d; }
            else pf.f0 = 0.f;
            s = back[(size_t)f][(size_t)std::max(s, 0)];
        }
    }
    return frames;
}

}  // namespace nigun
