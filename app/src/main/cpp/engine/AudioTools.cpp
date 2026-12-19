#include "AudioTools.h"
#include <complex>
#include "Fft.h"

namespace nigun {

namespace {
std::vector<float> hann(int n) {
    std::vector<float> w(n);
    for (int i = 0; i < n; ++i) w[i] = 0.5f - 0.5f * std::cos(kTwoPi * i / n);
    return w;
}

std::vector<float> denoiseChannel(const std::vector<float>& x, float amount) {
    const int N = 2048, H = 512;
    const int64_t len = (int64_t)x.size();
    std::vector<float> out(x.size(), 0.f), norm(x.size(), 0.f);
    if (len < N) return x;
    auto win = hann(N);
    const int frames = (int)((len - N) / H) + 1;
    std::vector<std::vector<float>> mags(frames, std::vector<float>(N / 2 + 1));
    std::vector<std::vector<std::complex<float>>> spec(frames);
    std::vector<float> frameEnergy(frames);
    std::vector<std::complex<float>> buf(N);
    for (int f = 0; f < frames; ++f) {
        double e = 0;
        for (int i = 0; i < N; ++i) { float s = x[(size_t)f * H + i]; buf[i] = s * win[i]; e += s * s; }
        frameEnergy[f] = (float)e;
        fft(buf, false);
        spec[f].assign(buf.begin(), buf.begin() + N / 2 + 1);
        for (int k = 0; k <= N / 2; ++k) mags[f][k] = std::abs(buf[k]);
    }
    // noise profile: mean magnitude over the quietest 10% of frames
    std::vector<int> order(frames);
    for (int i = 0; i < frames; ++i) order[i] = i;
    std::sort(order.begin(), order.end(), [&](int a, int b) { return frameEnergy[a] < frameEnergy[b]; });
    int quiet = std::max(1, frames / 10);
    std::vector<float> noise(N / 2 + 1, 0.f);
    for (int q = 0; q < quiet; ++q) for (int k = 0; k <= N / 2; ++k) noise[k] += mags[order[q]][k] / quiet;
    std::vector<float> prevGain(N / 2 + 1, 1.f);
    const float over = 1.f + 2.f * amount;      // over-subtraction factor
    const float floorG = 1.f - 0.9f * amount;   // never remove more than this
    for (int f = 0; f < frames; ++f) {
        for (int k = 0; k <= N / 2; ++k) {
            float m = mags[f][k];
            // spectral subtraction gain, limited so at most `amount` of a bin is removed
            float sub = m > 1e-9f ? std::max(0.f, 1.f - over * noise[k] / m) : 0.f;
            float g = std::max(sub, floorG);
            // temporal smoothing avoids "musical noise"
            g = 0.6f * g + 0.4f * prevGain[k];
            prevGain[k] = g;
            buf[k] = spec[f][k] * g;
        }
        for (int k = 1; k < N / 2; ++k) buf[N - k] = std::conj(buf[k]);
        fft(buf, true);
        for (int i = 0; i < N; ++i) {
            out[(size_t)f * H + i] += buf[i].real() * win[i];
            norm[(size_t)f * H + i] += win[i] * win[i];
        }
    }
    for (size_t i = 0; i < out.size(); ++i) out[i] = norm[i] > 1e-6f ? out[i] / norm[i] : x[i];
    return out;
}
}  // namespace

SampleBuffer reduceNoise(const SampleBuffer& in, float amount) {
    SampleBuffer o;
    amount = clampf(amount, 0.f, 1.f);
    o.left = denoiseChannel(in.left, amount);
    o.right = (in.right == in.left) ? o.left : denoiseChannel(in.right, amount);
    o.frames = (int64_t)o.left.size();
    return o;
}

float detectPitchYin(const float* x, int n, float threshold) {
    const int maxLag = std::min(n / 2, kSampleRate / 60);
    const int minLag = kSampleRate / 1100;
    std::vector<float> d(maxLag + 1, 0.f);
    double energy = 0;
    for (int i = 0; i < n; ++i) energy += x[i] * x[i];
    if (energy / n < 1e-6) return 0.f;
    for (int tau = 1; tau <= maxLag; ++tau) {
        double s = 0;
        for (int i = 0; i < maxLag; ++i) { float dd = x[i] - x[i + tau]; s += dd * dd; }
        d[tau] = (float)s;
    }
    // cumulative mean normalised difference
    double run = 0;
    d[0] = 1.f;
    for (int tau = 1; tau <= maxLag; ++tau) { run += d[tau]; d[tau] = run > 0 ? (float)(d[tau] * tau / run) : 1.f; }
    int best = -1;
    for (int tau = minLag; tau <= maxLag; ++tau) {
        if (d[tau] < threshold) {
            while (tau + 1 <= maxLag && d[tau + 1] < d[tau]) ++tau;
            best = tau;
            break;
        }
    }
    if (best < 0) return 0.f;
    float t = (float)best;
    if (best > 1 && best < maxLag) {   // parabolic refinement
        float a = d[best - 1], b = d[best], c = d[best + 1];
        float den = a - 2 * b + c;
        if (std::fabs(den) > 1e-9f) t += 0.5f * (a - c) / den;
    }
    return (float)kSampleRate / t;
}

SampleBuffer correctPitch(const SampleBuffer& in, int root, int scaleMask, float strength, float speedMs, const float* cents) {
    const int64_t len = in.frames;
    std::vector<float> mono((size_t)len);
    for (int64_t i = 0; i < len; ++i) mono[(size_t)i] = 0.5f * (in.left[(size_t)i] + in.right[(size_t)i]);
    // 1) pitch track every 256 samples
    const int W = 2048, H = 256;
    std::vector<float> ratio((size_t)(len / H + 2), 1.f);
    for (int64_t f = 0; f * H + W < len; ++f) {
        float hz = detectPitchYin(&mono[(size_t)(f * H)], W);
        if (hz <= 0.f) continue;
        float midi = 69.f + 12.f * std::log2(hz / 440.f);
        // nearest scale note
        float bestDiff = 99.f;
        for (int k = -1; k <= 1; ++k) {
            int base = (int)std::floor(midi) + k;
            for (int c = -6; c <= 6; ++c) {
                int nnote = base + c;
                int pc = ((nnote - root) % 12 + 12) % 12;
                if (!(scaleMask & (1 << pc))) continue;
                float tuned = (float)nnote + (cents ? cents[((nnote % 12) + 12) % 12] * 0.01f : 0.f);
                float diff = tuned - midi;
                if (std::fabs(diff) < std::fabs(bestDiff)) bestDiff = diff;
            }
        }
        if (std::fabs(bestDiff) > 1.f) bestDiff = 0.f;
        ratio[(size_t)f] = std::exp2(bestDiff * clampf(strength, 0.f, 1.f) / 12.f);
    }
    // 2) smooth the correction
    float coef = std::exp(-(float)H / (std::max(speedMs, 1.f) * 0.001f * kSampleRate));
    float r = 1.f;
    for (auto& x : ratio) { r = coef * r + (1 - coef) * x; x = r; }
    // 3) apply with a two-grain delay-line pitch shifter (smooth crossfaded grains)
    auto shift = [&](const std::vector<float>& src) {
        std::vector<float> dst(src.size(), 0.f);
        const float grain = 0.03f * kSampleRate;  // 30 ms
        double phase = 0.0;
        for (int64_t i = 0; i < len; ++i) {
            float rr = ratio[(size_t)(i / H)];
            phase += (1.0 - rr) / grain;
            phase -= std::floor(phase);
            float out = 0.f;
            for (int g = 0; g < 2; ++g) {
                double ph = phase + 0.5 * g; ph -= std::floor(ph);
                double delay = ph * grain;
                double pos = (double)i - delay;
                float w = std::sin((float)ph * kPi);
                if (pos < 0) continue;
                int64_t p0 = (int64_t)pos; float fr = (float)(pos - p0);
                float s = src[(size_t)p0] * (1 - fr) + (p0 + 1 < len ? src[(size_t)p0 + 1] : 0.f) * fr;
                out += s * w * w;   // sin^2 windows of two grains offset by half sum to 1
            }
            dst[(size_t)i] = out;
        }
        return dst;
    };
    SampleBuffer o;
    o.left = shift(in.left);
    o.right = shift(in.right);
    o.frames = len;
    return o;
}

void computePeaks(const SampleBuffer& b, int64_t start, int64_t end, int buckets, float* out) {
    start = std::max<int64_t>(0, start);
    end = std::min<int64_t>(b.frames, end);
    for (int k = 0; k < buckets; ++k) {
        int64_t s = start + (end - start) * k / buckets;
        int64_t e = start + (end - start) * (k + 1) / buckets;
        float mn = 0.f, mx = 0.f;
        for (int64_t i = s; i < std::max(e, s + 1) && i < end; ++i) {
            float v = 0.5f * (b.left[(size_t)i] + b.right[(size_t)i]);
            mn = std::min(mn, v); mx = std::max(mx, v);
        }
        out[2 * k] = mn; out[2 * k + 1] = mx;
    }
}

std::vector<float> detectSlices(const SampleBuffer& b, int maxSlices) {
    std::vector<float> slices;
    if (b.frames <= 0) return slices;
    const int H = 512;
    std::vector<float> env;
    for (int64_t i = 0; i + H <= b.frames; i += H) {
        double e = 0;
        for (int k = 0; k < H; ++k) { float v = b.left[(size_t)(i + k)]; e += v * v; }
        env.push_back((float)std::sqrt(e / H));
    }
    slices.push_back(0.f);
    std::vector<std::pair<float, int>> onsets;
    for (size_t k = 2; k < env.size(); ++k) {
        float flux = env[k] - 0.5f * (env[k - 1] + env[k - 2]);
        if (flux > 0.02f && env[k] > 1.6f * env[k - 1]) onsets.push_back({flux, (int)k});
    }
    std::sort(onsets.begin(), onsets.end(), [](auto& a, auto& c) { return a.first > c.first; });
    std::vector<int> picked;
    for (auto& o : onsets) {
        if ((int)picked.size() >= maxSlices - 1) break;
        bool close = false;
        for (int p : picked) if (std::abs(p - o.second) < 8) close = true;   // >= ~85 ms apart
        if (!close && o.second > 4) picked.push_back(o.second);
    }
    std::sort(picked.begin(), picked.end());
    for (int p : picked) slices.push_back((float)((int64_t)p * H) / (float)b.frames);
    if ((int)slices.size() < 2) {   // nothing detected: equal division
        slices.clear();
        int n = std::max(1, maxSlices);
        for (int i = 0; i < n; ++i) slices.push_back((float)i / n);
    }
    return slices;
}

float peakLevel(const SampleBuffer& b) {
    float p = 0.f;
    for (int64_t i = 0; i < b.frames; ++i) p = std::max(p, std::max(std::fabs(b.left[(size_t)i]), std::fabs(b.right[(size_t)i])));
    return p;
}

void spectrumFromRing(const float* ring, int ringSize, uint32_t writePos, int bins, float* outDb) {
    const int N = 4096;
    std::vector<std::complex<float>> buf(N);
    for (int i = 0; i < N; ++i) {
        float w = 0.5f - 0.5f * std::cos(kTwoPi * i / (N - 1));
        buf[i] = ring[(writePos - N + i) & (uint32_t)(ringSize - 1)] * w;
    }
    fft(buf, false);
    for (int b = 0; b < bins; ++b) {
        float f0 = 20.f * std::pow(1000.f, (float)b / bins);
        float f1 = 20.f * std::pow(1000.f, (float)(b + 1) / bins);
        int k0 = std::max(1, (int)(f0 * N / kSampleRate));
        int k1 = std::max(k0 + 1, (int)(f1 * N / kSampleRate));
        float m = 0.f;
        for (int k = k0; k < k1 && k < N / 2; ++k) m = std::max(m, std::abs(buf[k]));
        outDb[b] = 20.f * std::log10(std::max(m * 4.f / N, 1e-9f));   // hann coherent gain ~0.5
    }
}

}  // namespace nigun
