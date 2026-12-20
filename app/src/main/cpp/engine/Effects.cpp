#include "Effects.h"

namespace nigun {

// ---------------------------------------------------------------- EQ
void Eq4::update(float lf, float lg, float m1f, float m1g, float m1q, float m2f, float m2g, float m2q, float hf, float hg) {
    const float tgt[10] = {lf, lg, m1f, m1g, m1q, m2f, m2g, m2q, hf, hg};
    std::memcpy(tgt_, tgt, sizeof(tgt_));
    if (!primed_) { std::memcpy(cur_, tgt, sizeof(cur_)); primed_ = true; compute(); return; }
    moving_ = std::memcmp(cur_, tgt_, sizeof(cur_)) != 0;
}
void Eq4::glide() {
    // a fifth of the way every 32 samples (time constant ~3 ms); frequencies and Q in ratio
    static const bool logScale[10] = {true, false, true, false, true, true, false, true, true, false};
    bool still = true;
    for (int i = 0; i < 10; ++i) {
        float c = cur_[i];
        const float t = tgt_[i];
        if (logScale[i] && c > 0.f && t > 0.f) {
            const float r = t / c;
            c = (std::fabs(r - 1.f) < 0.001f) ? t : c * std::pow(r, 0.2f);
        } else {
            c = (std::fabs(t - c) < 0.01f) ? t : c + (t - c) * 0.2f;
        }
        cur_[i] = c;
        still = still && c == t;
    }
    compute();
    moving_ = !still;
}
void Eq4::compute() {
    const float* v = cur_;
    auto keep = [](Biquad& dst, const Biquad& src) { dst.b0 = src.b0; dst.b1 = src.b1; dst.b2 = src.b2; dst.a1 = src.a1; dst.a2 = src.a2; };
    for (int c = 0; c < 2; ++c) {
        Biquad t;
        t.setShelf(v[0], v[1], false); keep(b_[0][c], t);
        t.setPeak(v[2], v[3], v[4]); keep(b_[1][c], t);
        t.setPeak(v[5], v[6], v[7]); keep(b_[2][c], t);
        t.setShelf(v[8], v[9], true); keep(b_[3][c], t);
    }
}
void Eq4::process(float* L, float* R, int n) {
    for (int i0 = 0; i0 < n; i0 += 32) {
        const int m = std::min(32, n - i0);
        if (moving_) glide();
        float* l = L + i0; float* r = R + i0;
        for (int k = 0; k < 4; ++k)
            for (int i = 0; i < m; ++i) { l[i] = b_[k][0].process(l[i]); r[i] = b_[k][1].process(r[i]); }
    }
}
void Eq4::reset() { for (auto& row : b_) { row[0].reset(); row[1].reset(); } primed_ = false; moving_ = false; }
float Eq4::responseDb(float f) const {
    float s = 0.f;
    for (int k = 0; k < 4; ++k) s += b_[k][0].magnitudeDb(f);
    return s;
}

// ---------------------------------------------------------------- Compressor
void Compressor::process(float* L, float* R, int n, float threshDb, float ratio, float attackMs, float releaseMs, float makeupDb) {
    const float att = std::exp(-1.f / (std::max(attackMs, 0.05f) * 0.001f * kSampleRate));
    const float rel = std::exp(-1.f / (std::max(releaseMs, 1.f) * 0.001f * kSampleRate));
    const float knee = 6.f;
    if (!primed_) { makeup_.setTime(0.02f); makeup_.reset(makeupDb); primed_ = true; }
    float maxGr = 0.f;
    for (int i = 0; i < n; ++i) {
        float x = std::max(std::fabs(L[i]), std::fabs(R[i]));
        float xd = gainToDb(x);
        float over = xd - threshDb;
        float gr;  // gain reduction in dB (positive)
        if (over <= -knee / 2) gr = 0.f;
        else if (over >= knee / 2) gr = over * (1.f - 1.f / ratio);
        else { float t = over + knee / 2; gr = (1.f - 1.f / ratio) * t * t / (2.f * knee); }
        env_ = gr > env_ ? att * env_ + (1 - att) * gr : rel * env_ + (1 - rel) * gr;
        float g = dbToGain(makeup_.next(makeupDb) - env_);
        L[i] *= g; R[i] *= g;
        maxGr = std::max(maxGr, env_);
    }
    grDb_ = maxGr;
}

// ---------------------------------------------------------------- Distortion / Saturation
static inline float dcBlock(float x, float& px, float& py) { float y = x - px + 0.995f * py; px = x; py = y; return y; }

Oversampler4::Oversampler4() {
    // Kaiser-windowed sinc, cut-off 24 kHz at 192 kHz, beta 6.5
    auto i0 = [](double v) { double s = 1, t = 1; for (int k = 1; k < 25; ++k) { t *= (v / (2 * k)) * (v / (2 * k)); s += t; } return s; };
    double sum = 0;
    double hd[N];
    for (int i = 0; i < N; ++i) {
        double x = (i - (N - 1) / 2.0) / F;
        double sinc = std::fabs(x) < 1e-12 ? 1.0 : std::sin(kPiD * x) / (kPiD * x);
        double r = 2.0 * i / (N - 1) - 1.0;
        hd[i] = sinc * i0(6.5 * std::sqrt(std::max(0.0, 1 - r * r))) / i0(6.5);
        sum += hd[i];
    }
    for (int i = 0; i < N; ++i) h_[i] = (float)(hd[i] / sum);   // unity DC gain at the high rate
}
void Oversampler4::reset() { std::memset(ux_, 0, sizeof(ux_)); std::memset(dx_, 0, sizeof(dx_)); up_ = dp_ = 0; }
void Oversampler4::up(float x, float* out) {
    // history of base samples, newest at ux_[up_] (doubled so reads are contiguous)
    up_ = (up_ == 0) ? TP : up_ - 1;
    ux_[up_] = ux_[up_ + TP + 1] = x;
    const float* hx = ux_ + up_;          // hx[j] = x[n - j], j = 0..TP
    for (int k = 0; k < F; ++k) {
        float acc = 0.f;
        for (int j = 0; k + F * j < N; ++j) acc += h_[k + F * j] * hx[j];
        out[k] = acc * F;
    }
}
float Oversampler4::down(const float* in) {
    for (int k = 0; k < F; ++k) {
        dp_ = (dp_ == 0) ? N - 1 : dp_ - 1;
        dx_[dp_] = dx_[dp_ + N] = in[k];
    }
    const float* hx = dx_ + dp_;          // hx[i] = y[m - i]
    float acc = 0.f;
    for (int i = 0; i < N; ++i) acc += h_[i] * hx[i];
    return acc;
}


void Distortion::process(float* L, float* R, int n, float drive, float tone, float mix) {
    if (!primed_) { drive_.setTime(0.02f); mix_.setTime(0.02f); drive_.reset(drive); mix_.reset(mix); primed_ = true; }
    const float fc = 800.f * std::pow(16.f, tone);
    const float a = std::exp(-kTwoPi * fc / kSampleRate);
    const float ln40 = std::log(40.f);
    float* io[2] = {L, R};
    for (int i = 0; i < n; ++i) {
        const float dv = drive_.next(drive), mx = mix_.next(mix);
        const float g = std::exp(dv * ln40);
        const float comp = std::max(1.2f / std::sqrt(g), 0.3f);
        const float b = 0.15f * dv, tb = fastTanh(b);
        float y[2];
        for (int c = 0; c < 2; ++c) {
            float hi[4];
            os_[c].up(io[c][i], hi);
            for (float& v : hi) v = fastTanh(v * g + b) - tb;
            y[c] = os_[c].down(hi);
        }
        float dl = dcBlock(y[0], dcxL_, dcyL_), dr = dcBlock(y[1], dcxR_, dcyR_);
        lpL_ = (1 - a) * dl + a * lpL_; lpR_ = (1 - a) * dr + a * lpR_;
        // the wet path is 24 samples late (oversampling filters): so is the dry one
        const int rd = (dp_ - Oversampler4::kLatency) & 31;
        dry_[0][dp_] = L[i]; dry_[1][dp_] = R[i];
        const float xl = dry_[0][rd], xr = dry_[1][rd];
        dp_ = (dp_ + 1) & 31;
        L[i] = xl * (1 - mx) + lpL_ * mx * comp;
        R[i] = xr * (1 - mx) + lpR_ * mx * comp;
    }
}

void Saturation::process(float* L, float* R, int n, float drive, float mix) {
    // Asymmetric soft clipper (tape-like): even harmonics from the bias, rounded peaks.
    if (!primed_) { drive_.setTime(0.02f); mix_.setTime(0.02f); drive_.reset(drive); mix_.reset(mix); primed_ = true; }
    float* io[2] = {L, R};
    for (int i = 0; i < n; ++i) {
        const float dv = drive_.next(drive), mx = mix_.next(mix);
        const float g = 1.f + dv * 5.f;
        const float bias = 0.1f * dv;
        const float b0 = bias / (1.f + bias);
        const float out = (1.f + 0.5f * (g - 1.f)) / g;   // small-signal gain 1 + (g-1)/2
        float y[2];
        for (int c = 0; c < 2; ++c) {
            float hi[4];
            os_[c].up(io[c][i], hi);
            for (float& v : hi) { const float x = v * g + bias; v = x / (1.f + std::fabs(x)) - b0; }
            y[c] = os_[c].down(hi);
        }
        const float yl = dcBlock(y[0], dcxL_, dcyL_) * out, yr = dcBlock(y[1], dcxR_, dcyR_) * out;
        const int rd = (dp_ - Oversampler4::kLatency) & 31;
        dry_[0][dp_] = L[i]; dry_[1][dp_] = R[i];
        const float xl = dry_[0][rd], xr = dry_[1][rd];
        dp_ = (dp_ + 1) & 31;
        L[i] = xl * (1 - mx) + yl * mx;
        R[i] = xr * (1 - mx) + yr * mx;
    }
}

// ---------------------------------------------------------------- Filter
void FilterFx::process(float* L, float* R, int n, int type, float cutoff, float reso) {
    if (sm_.v < 0.f) { sm_.reset(std::log2(cutoff)); sm_.setTime(0.02f); }
    const float target = std::log2(clampf(cutoff, 20.f, 20000.f));
    for (int i0 = 0; i0 < n; i0 += 16) {
        int m = std::min(16, n - i0);
        float c = 0.f;
        for (int k = 0; k < m; ++k) c = sm_.next(target);
        l_.set(std::exp2(c), reso);
        r_.a1 = l_.a1; r_.a2 = l_.a2; r_.a3 = l_.a3; r_.g = l_.g; r_.k = l_.k;
        for (int k = 0; k < m; ++k) { L[i0 + k] = l_.process(L[i0 + k], type); R[i0 + k] = r_.process(R[i0 + k], type); }
    }
}

// ---------------------------------------------------------------- Chorus
Chorus::Chorus() : bl_(4096, 0.f), br_(4096, 0.f) {}
void Chorus::process(float* L, float* R, int n, float rate, float depth, float mix) {
    const int N = 4096;
    if (!primed_) { depth_.setTime(0.03f); mix_.setTime(0.02f); depth_.reset(depth); mix_.reset(mix); primed_ = true; }
    auto rd = [&](const std::vector<float>& b, float d) {
        // 4-point cubic (Catmull-Rom): no dulling, no modulated aliasing of linear interpolation
        float pos = (float)w_ - d; if (pos < 0) pos += N;
        int i = (int)pos; float f = pos - (float)i;
        const float xm1 = b[(i - 1) & (N - 1)], x0 = b[i & (N - 1)], x1 = b[(i + 1) & (N - 1)], x2 = b[(i + 2) & (N - 1)];
        const float c1 = 0.5f * (x1 - xm1), c2 = xm1 - 2.5f * x0 + 2.f * x1 - 0.5f * x2, c3 = 0.5f * (x2 - xm1) + 1.5f * (x0 - x1);
        return ((c3 * f + c2) * f + c1) * f + x0;
    };
    for (int i = 0; i < n; ++i) {
        bl_[w_] = L[i]; br_[w_] = R[i];
        const float dp = depth_.next(depth), mx = mix_.next(mix);
        float outL = 0.f, outR = 0.f;
        for (int v = 0; v < 2; ++v) {
            float phL = ph_ + v * 0.5f, phR = ph_ + v * 0.5f + 0.25f;
            float dL = (0.012f + 0.008f * dp * sin01(phL)) * kSampleRate;
            float dR = (0.012f + 0.008f * dp * sin01(phR)) * kSampleRate;
            outL += rd(bl_, dL); outR += rd(br_, dR);
        }
        L[i] = L[i] * (1 - mx * 0.5f) + outL * 0.5f * mx;
        R[i] = R[i] * (1 - mx * 0.5f) + outR * 0.5f * mx;
        w_ = (w_ + 1) & (N - 1);
        ph_ += rate / kSampleRate; if (ph_ >= 1.f) ph_ -= 1.f;
    }
}

// ---------------------------------------------------------------- Delay
Delay::Delay(float maxSeconds) {
    int len = (int)(maxSeconds * kSampleRate) + 4;
    bl_.assign(len, 0.f); br_.assign(len, 0.f);
    time_.setTime(0.08f); fb_.setTime(0.03f); mix_.setTime(0.02f);
}
void Delay::clear() { std::fill(bl_.begin(), bl_.end(), 0.f); std::fill(br_.begin(), br_.end(), 0.f); lpL_ = lpR_ = hpL_ = hpR_ = 0; primed_ = false; }
void Delay::process(float* L, float* R, int n, float seconds, float feedback, float mix, bool pingPong, bool wetOnly) {
    const int N = (int)bl_.size();
    const float target = clampf(seconds * kSampleRate, 16.f, (float)(N - 4));
    if (!primed_) { time_.reset(target); fb_.reset(feedback); mix_.reset(mix); primed_ = true; }
    const float a = std::exp(-kTwoPi * 6500.f / kSampleRate);
    const float ah = std::exp(-kTwoPi * 120.f / kSampleRate);
    for (int i = 0; i < n; ++i) {
        const float d = time_.next(target), fb = fb_.next(feedback), mx = mix_.next(mix);
        float pos = (float)w_ - d; if (pos < 0) pos += N;
        int i0 = (int)pos; float f = pos - i0; if (i0 >= N) i0 -= N; int i1 = i0 + 1; if (i1 >= N) i1 = 0;
        float yl = bl_[i0] * (1 - f) + bl_[i1] * f;
        float yr = br_[i0] * (1 - f) + br_[i1] * f;
        // loop filter: low-pass 6.5 kHz, high-pass 120 Hz
        lpL_ = (1 - a) * yl + a * lpL_; lpR_ = (1 - a) * yr + a * lpR_;
        hpL_ = (1 - ah) * lpL_ + ah * hpL_; hpR_ = (1 - ah) * lpR_ + ah * hpR_;
        const float fl = lpL_ - hpL_, fr = lpR_ - hpR_;
        float inL = L[i], inR = R[i];
        if (pingPong) {
            float mono = 0.5f * (inL + inR);
            bl_[w_] = mono + fr * fb;
            br_[w_] = fl * fb;
        } else {
            bl_[w_] = inL + fl * fb;
            br_[w_] = inR + fr * fb;
        }
        if (wetOnly) { L[i] = yl; R[i] = yr; }
        else { L[i] = inL + yl * mx; R[i] = inR + yr * mx; }
        if (++w_ >= N) w_ = 0;
    }
}

// ---------------------------------------------------------------- Reverb (8-line FDN)
Reverb::Reverb() {
    inHp_.setHighpass(180.f, 0.6f);
    static const float ms[kLines] = {29.7f, 37.1f, 41.1f, 43.7f, 53.3f, 59.9f, 67.7f, 73.1f};
    for (int i = 0; i < kLines; ++i) line_[i].assign((size_t)(ms[i] * 1.7f * kSampleRate / 1000.f) + 64, 0.f);
    pre_.assign(kSampleRate / 20, 0.f);
    static const int apLen[4] = {142, 107, 379, 277};
    for (int i = 0; i < 4; ++i) ap_[i].assign(apLen[i], 0.f);
}
void Reverb::clear() {
    for (auto& l : line_) std::fill(l.begin(), l.end(), 0.f);
    for (auto& a : ap_) std::fill(a.begin(), a.end(), 0.f);
    std::fill(pre_.begin(), pre_.end(), 0.f);
    for (float& x : lp_) x = 0.f;
    inHp_.reset();
    mixPrimed_ = false;
}
void Reverb::process(float* L, float* R, int n, float size, float damp, float mix, bool wetOnly) {
    static const float ms[kLines] = {29.7f, 37.1f, 41.1f, 43.7f, 53.3f, 59.9f, 67.7f, 73.1f};
    if (size != lastSize_) {
        lastSize_ = size;
        float scale = 0.45f + 1.2f * size;
        float t60 = 0.4f + 6.f * size * size;
        for (int i = 0; i < kLines; ++i) {
            len_[i] = std::min((int)line_[i].size() - 8, (int)(ms[i] * scale * kSampleRate / 1000.f));
            g_[i] = std::pow(10.f, -3.f * len_[i] / (t60 * kSampleRate));
        }
    }
    const float dampCoef = 0.05f + 0.85f * damp;
    if (!mixPrimed_) { mix_.setTime(0.02f); mix_.reset(mix); mixPrimed_ = true; }
    const int preLen = (int)(0.018f * kSampleRate);
    const int PN = (int)pre_.size();
    for (int i = 0; i < n; ++i) {
        float in = inHp_.process(0.5f * (L[i] + R[i]));
        // pre-delay
        pre_[preW_] = in;
        int pr = preW_ - preLen; if (pr < 0) pr += PN;
        float x = pre_[pr];
        if (++preW_ >= PN) preW_ = 0;
        // input diffusion
        for (int a = 0; a < 4; ++a) {
            auto& buf = ap_[a];
            float d = buf[apW_[a]];
            float y = -0.6f * x + d;
            buf[apW_[a]] = x + 0.6f * y;
            if (++apW_[a] >= (int)buf.size()) apW_[a] = 0;
            x = y;
        }
        // read lines (two of them slowly modulated to avoid metallic ringing)
        float o[kLines];
        modPh_ += 0.7f / kSampleRate; if (modPh_ >= 1.f) modPh_ -= 1.f;
        for (int k = 0; k < kLines; ++k) {
            const int N = (int)line_[k].size();
            float mod = (k == 1 || k == 6) ? 6.f * sin01(modPh_ + 0.37f * k) : 0.f;
            float pos = (float)w_[k] - (float)len_[k] + mod; while (pos < 0) pos += N;
            // (float rounding can land a position a hair under N exactly on N: wrap the index too)
            int i0 = (int)pos; float f = pos - i0; if (i0 >= N) i0 -= N; int i1 = i0 + 1; if (i1 >= N) i1 = 0;
            float v = line_[k][i0] * (1 - f) + line_[k][i1] * f;
            lp_[k] = (1 - dampCoef) * v + dampCoef * lp_[k];
            o[k] = lp_[k] * g_[k];
        }
        // Hadamard 8x8 (fast Walsh-Hadamard), normalised
        float h[kLines];
        std::memcpy(h, o, sizeof(h));
        for (int len = 1; len < kLines; len <<= 1)
            for (int s = 0; s < kLines; s += len << 1)
                for (int j = s; j < s + len; ++j) { float a = h[j], b = h[j + len]; h[j] = a + b; h[j + len] = a - b; }
        const float norm = 0.35355339f;
        for (int k = 0; k < kLines; ++k) {
            const int N = (int)line_[k].size();
            line_[k][w_[k]] = h[k] * norm + x * ((k & 1) ? 0.5f : -0.5f);
            if (++w_[k] >= N) w_[k] = 0;
        }
        float wl = o[0] + o[2] + o[4] + o[6] - 0.5f * (o[1] - o[5]);
        float wr = o[1] + o[3] + o[5] + o[7] - 0.5f * (o[2] - o[6]);
        wl *= 0.45f; wr *= 0.45f;
        if (wetOnly) { L[i] = wl; R[i] = wr; }
        else { const float mx = mix_.next(mix); L[i] = L[i] * (1 - mx * 0.5f) + wl * mx; R[i] = R[i] * (1 - mx * 0.5f) + wr * mx; }
    }
}

// ---------------------------------------------------------------- Limiter
Limiter::Limiter() {
    for (float& x : hold_) x = 1.f;
    // 8x oversampling interpolator for the true-peak detector: Kaiser-windowed sinc, 192 taps (24 per phase)
    const int NT = kOs * kTaps;
    auto i0 = [](double v) { double s = 1, t = 1; for (int k = 1; k < 25; ++k) { t *= (v / (2 * k)) * (v / (2 * k)); s += t; } return s; };
    for (int i = 0; i < NT; ++i) {
        double x = (i - (NT - 1) / 2.0) / kOs;
        double sinc = std::fabs(x) < 1e-9 ? 1.0 : std::sin(kPiD * x) / (kPiD * x);
        double r = 2.0 * i / (NT - 1) - 1.0;
        taps_[i % kOs][i / kOs] = (float)(sinc * i0(8.0 * std::sqrt(std::max(0.0, 1 - r * r))) / i0(8.0));
    }
    static const float q[4] = {0.5098f, 0.6013f, 0.9000f, 2.5629f};   // 8th-order Butterworth
    for (int c = 0; c < 2; ++c) for (int k = 0; k < 4; ++k) band_[c][k].setLowpass(20000.f, q[k]);
}
void Limiter::setLookahead(int samples) {
    samples = std::max(16, std::min(kLook, samples));
    if (samples == look_) return;
    look_ = samples;
    for (float& x : hold_) x = 1.f;
    holdSum_ = look_;
    dqHead_ = dqTail_ = 0;
    std::memset(dl_, 0, sizeof(dl_)); std::memset(dr_, 0, sizeof(dr_));
    pos_ = 0;
}
void Limiter::process(float* L, float* R, int n, float ceilingDb, float inputGainDb) {
    const int W = look_;
    const float ceil = dbToGain(ceilingDb);
    const float aim = dbToGain(ceilingDb - 0.1f);   // detector margin (8x estimate, 20 kHz band limit)
    const float in = dbToGain(inputGainDb);
    const float relFast = std::exp(-1.f / (0.06f * kSampleRate));     // an isolated peak lets go in ~60 ms
    const float relSlow = std::exp(-1.f / (0.3f * kSampleRate));      // sustained heavy limiting releases slower: no pumping
    const float slowCoef = std::exp(-1.f / (0.4f * kSampleRate));
    const float invW = 1.f / W;
    float maxGr = 0.f, sumGr = 0.f;
    for (int i = 0; i < n; ++i) {
        float xl = L[i] * in, xr = R[i] * in;
        for (int k = 0; k < 4; ++k) { xl = band_[0][k].process(xl); xr = band_[1][k].process(xr); }
        hpos_ = (hpos_ == 0) ? kTaps - 1 : hpos_ - 1;
        hist_[0][hpos_] = hist_[0][hpos_ + kTaps] = xl;
        hist_[1][hpos_] = hist_[1][hpos_ + kTaps] = xr;
        // the interpolator's phases fall between samples t-12 and t-11: the detector looks at sample
        // t-12 and the stretch after it (the audio is delayed 12 samples more to match)
        const float* h0 = hist_[0] + hpos_; const float* h1 = hist_[1] + hpos_;   // h[k] = x[t-k]
        float pk = std::max(std::fabs(h0[kTaps / 2]), std::fabs(h1[kTaps / 2]));
        for (int ph = 1; ph < kOs; ++ph) {
            const float* tp = taps_[ph];
            float a0 = 0.f, a1 = 0.f;
            for (int k = 0; k < kTaps; ++k) { a0 += tp[k] * h0[k]; a1 += tp[k] * h1[k]; }
            pk = std::max(pk, std::max(std::fabs(a0), std::fabs(a1)));
        }
        const float req = pk > aim ? aim / pk : 1.f;
        // sliding minimum of the needed gain over the last kLook samples (monotonic queue)
        while (dqTail_ != dqHead_) {
            const int back = (dqTail_ + W) % (W + 1);
            if (dqV_[back] >= req) dqTail_ = back; else break;
        }
        dqT_[dqTail_] = t_; dqV_[dqTail_] = req; dqTail_ = (dqTail_ + 1) % (W + 1);
        while (dqT_[dqHead_] <= t_ - W) dqHead_ = (dqHead_ + 1) % (W + 1);
        const int slot = (int)(t_ % W);
        const float h = dqV_[dqHead_];
        holdSum_ += (double)h - (double)hold_[slot];
        hold_[slot] = h;
        ++t_;
        const float g = (float)(holdSum_ * invW);
        // delay the audio by the window (kLook - 1 samples after the averaging, plus the detector's 8):
        // the average over the window of minima that all include the sample now leaving is at most
        // that sample's need
        const float outL = dl_[pos_], outR = dr_[pos_];
        dl_[pos_] = xl; dr_[pos_] = xr;
        if (++pos_ >= W - 1 + kTaps / 2) pos_ = 0;
        if (g <= gain_) gain_ = g;
        else {
            // the longer the limiter has been working, the slower it lets go
            const float w = clampf((slowGr_ - 1.f) / 4.f, 0.f, 1.f);
            const float rel = relFast + (relSlow - relFast) * w;
            gain_ = rel * gain_ + (1.f - rel) * g;
        }
        const float grNow = -gainToDb(gain_);
        slowGr_ = slowCoef * slowGr_ + (1.f - slowCoef) * grNow;
        float ol = outL * gain_, orr = outR * gain_;
        // safety: nothing ever leaves above the ceiling
        if (ol > ceil) ol = ceil; else if (ol < -ceil) ol = -ceil;
        if (orr > ceil) orr = ceil; else if (orr < -ceil) orr = -ceil;
        L[i] = ol; R[i] = orr;
        maxGr = std::max(maxGr, grNow);
        sumGr += grNow;
    }
    grDb_ = maxGr;
    meanGrDb_ = n > 0 ? sumGr / n : 0.f;
}

// ---------------------------------------------------------------- Loudness
LoudnessMeter::LoudnessMeter() {
    // BS.1770 K-weighting coefficients for 48 kHz.
    for (int c = 0; c < 2; ++c) {
        k1_[c].b0 = 1.53512485958697f; k1_[c].b1 = -2.69169618940638f; k1_[c].b2 = 1.19839281085285f;
        k1_[c].a1 = -1.69065929318241f; k1_[c].a2 = 0.73248077421585f;
        k2_[c].b0 = 1.f; k2_[c].b1 = -2.f; k2_[c].b2 = 1.f;
        k2_[c].a1 = -1.99004745483398f; k2_[c].a2 = 0.99007225036621f;
    }
    // 4x oversampling interpolation filter: windowed sinc, 48 taps (12 per phase)
    for (int i = 0; i < 48; ++i) {
        float x = (i - 23.5f) / 4.f;
        float sinc = std::fabs(x) < 1e-6f ? 1.f : std::sin(kPi * x) / (kPi * x);
        float w = 0.42f - 0.5f * std::cos(kTwoPi * i / 47.f) + 0.08f * std::cos(2 * kTwoPi * i / 47.f);
        tpTaps_[i] = sinc * w;
    }
}
void LoudnessMeter::reset() {
    for (int c = 0; c < 2; ++c) { k1_[c].reset(); k2_[c].reset(); }
    blockSum_ = 0; blockCount_ = 0; blockIdx_ = 0; blocksFilled_ = 0;
    for (float& b : blocks_) b = 0.f;
    momentary_ = shortTerm_ = -120.f;
    std::memset(histE_, 0, sizeof(histE_)); std::memset(histN_, 0, sizeof(histN_));
    truePeak_ = 0.f;
}
void LoudnessMeter::process(const float* L, const float* R, int n) {
    const int blockLen = kSampleRate / 10;  // 100 ms
    for (int i = 0; i < n; ++i) {
        float l = k2_[0].process(k1_[0].process(L[i]));
        float r = k2_[1].process(k1_[1].process(R[i]));
        blockSum_ += (double)l * l + (double)r * r;
        if (++blockCount_ >= blockLen) {
            blocks_[blockIdx_] = (float)(blockSum_ / blockLen);
            blockIdx_ = (blockIdx_ + 1) % 30;
            blocksFilled_ = std::min(30, blocksFilled_ + 1);
            blockSum_ = 0; blockCount_ = 0;
            double m = 0, s = 0;
            for (int k = 0; k < 4; ++k) m += blocks_[(blockIdx_ - 1 - k + 30) % 30];
            for (int k = 0; k < blocksFilled_; ++k) s += blocks_[k];
            m /= 4; s /= std::max(1, blocksFilled_);
            momentary_ = m > 1e-12 ? (float)(-0.691 + 10 * std::log10(m)) : -120.f;
            shortTerm_ = s > 1e-12 ? (float)(-0.691 + 10 * std::log10(s)) : -120.f;
            if (blocksFilled_ >= 4 && momentary_ > -70.f && momentary_ < 10.f && std::isfinite(momentary_)) {
                int bin = std::max(0, std::min(kBins - 1, (int)((momentary_ + 70.f) * 10.f)));
                histE_[bin] += m; histN_[bin]++;
            }
        }
        // true peak: polyphase 4x interpolation
        tpHist_[0][tpPos_] = L[i]; tpHist_[1][tpPos_] = R[i];
        for (int c = 0; c < 2; ++c) {
            for (int ph = 0; ph < 4; ++ph) {
                float acc = 0.f;
                for (int k = 0; k < 12; ++k) acc += tpTaps_[k * 4 + ph] * tpHist_[c][(tpPos_ - k + 12) % 12];
                truePeak_ = std::max(truePeak_, std::fabs(acc));
            }
        }
        tpPos_ = (tpPos_ + 1) % 12;
    }
}
float LoudnessMeter::integrated() const {
    double e = 0; uint64_t cnt = 0;
    for (int b = 0; b < kBins; ++b) { e += histE_[b]; cnt += histN_[b]; }
    if (cnt == 0) return -120.f;
    double ungated = -0.691 + 10 * std::log10(e / cnt);
    float rel = (float)ungated - 10.f;
    int start = std::max(0, (int)((rel + 70.f) * 10.f));
    e = 0; cnt = 0;
    for (int b = start; b < kBins; ++b) { e += histE_[b]; cnt += histN_[b]; }
    if (cnt == 0) return -120.f;
    return (float)(-0.691 + 10 * std::log10(e / cnt));
}

}  // namespace nigun

namespace nigun {

Rotary::Rotary() : mem_(4 * 1024, 0.f) {
    hornL_.init(mem_.data(), 1024); hornR_.init(mem_.data() + 1024, 1024);
    drumL_.init(mem_.data() + 2048, 1024); drumR_.init(mem_.data() + 3072, 1024);
    split_.set(800.f, 0.29f);
}

void Rotary::reset() {
    hornL_.clear(); hornR_.clear(); drumL_.clear(); drumR_.clear(); split_.reset();
    primed_ = false;
}

void Rotary::process(float* L, float* R, int n, bool fast, float mix) {
    const float dt = 1.f / kSampleRate;
    const float hornTarget = fast ? 6.8f : 0.8f, drumTarget = fast ? 5.9f : 0.67f;
    // first-order spin-up/down per block: horn ~0.7 s, drum ~3.5 s (slower when braking)
    const float hornTc = fast ? 0.65f : 0.9f, drumTc = fast ? 3.2f : 4.5f;
    hornHz_ += (hornTarget - hornHz_) * (1.f - std::exp(-(float)n * dt / hornTc));
    drumHz_ += (drumTarget - drumHz_) * (1.f - std::exp(-(float)n * dt / drumTc));
    const float hornDepth = 0.00034f * kSampleRate, drumDepth = 0.00008f * kSampleRate;
    const float base = 24.f;
    if (!primed_) { mix_.setTime(0.02f); mix_.reset(mix); primed_ = true; }
    for (int i = 0; i < n; ++i) {
        const float mx = mix_.next(mix);
        const float in = 0.5f * (L[i] + R[i]);
        const float lo = split_.process(in, 0);
        const float hi = in - lo;
        hornPh_ += hornHz_ * dt; if (hornPh_ >= 1.f) hornPh_ -= 1.f;
        drumPh_ += drumHz_ * dt; if (drumPh_ >= 1.f) drumPh_ -= 1.f;
        hornL_.write(hi); hornR_.write(hi); drumL_.write(lo); drumR_.write(lo);
        const float hsL = sin01(hornPh_), hcL = sin01(hornPh_ + 0.25f);
        const float hsR = sin01(hornPh_ + 0.25f), hcR = sin01(hornPh_ + 0.5f);
        const float dsL = sin01(drumPh_), dcL = sin01(drumPh_ + 0.25f);
        const float dsR = sin01(drumPh_ + 0.25f), dcR = sin01(drumPh_ + 0.5f);
        // horn: path length (Doppler) follows the sine, loudness follows the cosine (facing the mic)
        float hl = hornL_.read(base + hornDepth * hsL) * (0.6f + 0.4f * hcL);
        float hr = hornR_.read(base + hornDepth * hsR) * (0.6f + 0.4f * hcR);
        float dl = drumL_.read(base + drumDepth * dsL) * (0.78f + 0.22f * dcL);
        float dr = drumR_.read(base + drumDepth * dsR) * (0.78f + 0.22f * dcR);
        const float wl = hl + dl, wr = hr + dr;
        L[i] = L[i] * (1.f - mx) + wl * mx * 1.15f;
        R[i] = R[i] * (1.f - mx) + wr * mx * 1.15f;
    }
}

}  // namespace nigun
