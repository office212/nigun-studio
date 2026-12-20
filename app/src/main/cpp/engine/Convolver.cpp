#include "Convolver.h"
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <mutex>
#include <thread>
#include "SampleSet.h"

namespace nigun {

// ---------------------------------------------------------------- real FFT
void RealFft::init(int n) {
    n_ = n; m_ = n / 2;
    wr_.resize(m_ / 2); wi_.resize(m_ / 2);
    for (int k = 0; k < m_ / 2; ++k) { double a = -2.0 * kPiD * k / m_; wr_[k] = (float)std::cos(a); wi_[k] = (float)std::sin(a); }
    tr_.resize(m_ + 1); ti_.resize(m_ + 1);
    for (int k = 0; k <= m_; ++k) { double a = -2.0 * kPiD * k / n_; tr_[k] = (float)std::cos(a); ti_[k] = (float)std::sin(a); }
    rev_.resize(m_);
    int bits = 0; while ((1 << bits) < m_) ++bits;
    for (int i = 0; i < m_; ++i) { int r = 0; for (int b = 0; b < bits; ++b) if (i & (1 << b)) r |= 1 << (bits - 1 - b); rev_[i] = r; }
    zr_.assign(m_, 0.f); zi_.assign(m_, 0.f);
}

void RealFft::cfft(float* re, float* im, bool inv) {
    const int m = m_;
    for (int i = 0; i < m; ++i) { int j = rev_[i]; if (i < j) { std::swap(re[i], re[j]); std::swap(im[i], im[j]); } }
    const float sg = inv ? -1.f : 1.f;
    for (int len = 2; len <= m; len <<= 1) {
        const int half = len >> 1, step = m / len;
        for (int i = 0; i < m; i += len) {
            float* ar = re + i; float* ai = im + i;
            float* br = re + i + half; float* bi = im + i + half;
            for (int j = 0; j < half; ++j) {
                const float wr = wr_[j * step], wi = sg * wi_[j * step];
                const float xr = br[j] * wr - bi[j] * wi, xi = br[j] * wi + bi[j] * wr;
                br[j] = ar[j] - xr; bi[j] = ai[j] - xi;
                ar[j] += xr; ai[j] += xi;
            }
        }
    }
}

void RealFft::forward(const float* in, float* re, float* im) {
    const int m = m_;
    for (int k = 0; k < m; ++k) { zr_[k] = in[2 * k]; zi_[k] = in[2 * k + 1]; }
    cfft(zr_.data(), zi_.data(), false);
    // X[k] = E[k] + W^k O[k], E = (Z[k] + conj Z[m-k]) / 2, O = (Z[k] - conj Z[m-k]) / 2i
    re[0] = zr_[0] + zi_[0]; im[0] = 0.f;
    re[m] = zr_[0] - zi_[0]; im[m] = 0.f;
    for (int k = 1; k < m; ++k) {
        const float ar = zr_[k], ai = zi_[k], br = zr_[m - k], bi = -zi_[m - k];
        const float er = 0.5f * (ar + br), ei = 0.5f * (ai + bi);
        const float dr = 0.5f * (ar - br), di = 0.5f * (ai - bi);   // (Z - conj Z') / 2
        const float orr = di, oi = -dr;                              // divide by i
        re[k] = er + tr_[k] * orr - ti_[k] * oi;
        im[k] = ei + tr_[k] * oi + ti_[k] * orr;
    }
}

void RealFft::inverse(const float* re, const float* im, float* out) {
    const int m = m_;
    for (int k = 0; k < m; ++k) {
        const float ar = re[k], ai = im[k], br = re[m - k], bi = -im[m - k];
        const float er = 0.5f * (ar + br), ei = 0.5f * (ai + bi);
        const float dr = 0.5f * (ar - br), di = 0.5f * (ai - bi);
        // O = D * conj(W^k)
        const float orr = dr * tr_[k] + di * ti_[k], oi = di * tr_[k] - dr * ti_[k];
        zr_[k] = er - oi; zi_[k] = ei + orr;                          // Z = E + i O
    }
    cfft(zr_.data(), zi_.data(), true);
    const float s = 2.f / (float)n_;    // complex inverse of size m (1/m), and the halves above (x2 / 2)
    for (int k = 0; k < m; ++k) { out[2 * k] = zr_[k] * s; out[2 * k + 1] = zi_[k] * s; }
}

// ---------------------------------------------------------------- kernels
const char* spaceAsset(int id) {
    switch (id) {
        case SPACE_ROOM: return "ir/room.wav";
        case SPACE_SMALL_HALL: return "ir/small_hall.wav";
        case SPACE_WEDDING_HALL: return "ir/big_hall.wav";
        case SPACE_STONE: return "ir/stone.wav";
        default: return "";
    }
}

// Level of each space's wet signal, so every space sounds as loud as the classic reverb for the
// same send (pink noise, a music-like spectrum, through the bus: engine test
// reverb_spaces_load_and_match_level). The responses are stored at unit energy; these trims
// account for their different spectra and the send's 120 Hz low cut.
static float spaceTrimDb(int id) {
    switch (id) {
        case SPACE_ROOM: return 3.5f;
        case SPACE_SMALL_HALL: return -1.7f;
        case SPACE_WEDDING_HALL: return -1.5f;
        case SPACE_STONE: return -1.7f;
        case SPACE_PLATE: return 1.6f;
        default: return 0.f;
    }
}

size_t ConvKernel::bytes() const {
    size_t b = 0;
    for (int c = 0; c < 2; ++c) b += (hRe[c].size() + hIm[c].size() + tRe[c].size() + tIm[c].size()) * sizeof(float);
    return b;
}

ConvKernel* buildKernel(const float* L, const float* R, int frames) {
    if (frames <= 0) return nullptr;
    auto* k = new ConvKernel();
    const int B = ConvKernel::kHeadB, N = ConvKernel::kTailN;
    k->length = frames;
    k->tailParts = frames > ConvKernel::kHeadLen ? std::min(Convolver::kMaxTailParts, (frames - ConvKernel::kHeadLen + N - 1) / N) : 0;
    RealFft fh, ft; fh.init(2 * B); ft.init(2 * N);
    std::vector<float> buf(2 * N);
    const float* src[2] = {L, R};
    for (int c = 0; c < 2; ++c) {
        k->hRe[c].assign((size_t)ConvKernel::kHeadParts * ConvKernel::kHeadBins, 0.f);
        k->hIm[c].assign(k->hRe[c].size(), 0.f);
        for (int p = 0; p < ConvKernel::kHeadParts; ++p) {
            std::fill(buf.begin(), buf.begin() + 2 * B, 0.f);
            for (int i = 0; i < B; ++i) { int s = p * B + i; if (s < frames) buf[i] = src[c][s]; }
            fh.forward(buf.data(), &k->hRe[c][(size_t)p * ConvKernel::kHeadBins], &k->hIm[c][(size_t)p * ConvKernel::kHeadBins]);
        }
        k->tRe[c].assign((size_t)k->tailParts * ConvKernel::kTailBins, 0.f);
        k->tIm[c].assign(k->tRe[c].size(), 0.f);
        for (int p = 0; p < k->tailParts; ++p) {
            std::fill(buf.begin(), buf.end(), 0.f);
            for (int i = 0; i < N; ++i) { int s = ConvKernel::kHeadLen + p * N + i; if (s < frames) buf[i] = src[c][s]; }
            ft.forward(buf.data(), &k->tRe[c][(size_t)p * ConvKernel::kTailBins], &k->tIm[c][(size_t)p * ConvKernel::kTailBins]);
        }
    }
    // broadband T60 from the backwards-integrated energy (-5 .. -25 dB, extrapolated)
    std::vector<double> edc((size_t)frames + 1, 0.0);
    for (int i = frames - 1; i >= 0; --i) edc[i] = edc[i + 1] + (double)L[i] * L[i] + (double)R[i] * R[i];
    int i5 = -1, i25 = -1;
    for (int i = 0; i < frames; ++i) {
        double d = 10.0 * std::log10(edc[i] / edc[0] + 1e-30);
        if (i5 < 0 && d <= -5.0) i5 = i;
        if (i25 < 0 && d <= -25.0) { i25 = i; break; }
    }
    k->t60 = (i5 >= 0 && i25 > i5) ? 3.f * (float)(i25 - i5) / kSampleRate : 1.f;
    return k;
}

void generatePlate(std::vector<float>& L, std::vector<float>& R) {
    // Four octave-ish bands of independent noise per channel, each with its own decay (a steel plate
    // rings longest in the low mids and loses the top first), a 1.5 ms rise, a 180 Hz low cut.
    const int n = (int)(2.6f * kSampleRate);
    L.assign(n, 0.f); R.assign(n, 0.f);
    struct Band { int type; float f, q, t60, gain; };
    const Band bands[] = {{0, 500.f, 0.7f, 2.3f, 1.0f}, {2, 1400.f, 0.6f, 2.1f, 1.0f}, {2, 4000.f, 0.6f, 1.7f, 0.9f}, {1, 7000.f, 0.7f, 1.1f, 0.7f}};
    for (int c = 0; c < 2; ++c) {
        std::vector<float>& out = c == 0 ? L : R;
        for (const Band& b : bands) {
            Rng rng(0x51ED2701u + (uint32_t)(c * 977 + (int)b.f));
            Biquad f;
            if (b.type == 0) f.setLowpass(b.f, b.q); else if (b.type == 1) f.setHighpass(b.f, b.q); else f.setBandpass(b.f, b.q);
            const float dec = std::exp(-6.9078f / (b.t60 * kSampleRate));
            float env = b.gain;
            for (int i = 0; i < n; ++i) { out[i] += f.process(rng.bi()) * env; env *= dec; }
        }
        Biquad hp; hp.setHighpass(180.f, 0.7f);
        for (int i = 0; i < n; ++i) {
            float rise = std::min(1.f, i / (0.0015f * kSampleRate));
            float fade = i > n - (int)(0.4f * kSampleRate) ? 0.5f + 0.5f * std::cos(kPi * (float)(i - (n - (int)(0.4f * kSampleRate))) / (0.4f * kSampleRate)) : 1.f;
            out[i] = hp.process(out[i]) * rise * fade;
        }
    }
    double e = 0;
    for (int i = 0; i < n; ++i) e += (double)L[i] * L[i] + (double)R[i] * R[i];
    const float g = (float)(1.0 / std::sqrt(e / 2.0));
    for (int i = 0; i < n; ++i) { L[i] *= g; R[i] *= g; }
}

static uint32_t rd32(const uint8_t* p) { return p[0] | (p[1] << 8) | (p[2] << 16) | ((uint32_t)p[3] << 24); }
static uint16_t rd16(const uint8_t* p) { return (uint16_t)(p[0] | (p[1] << 8)); }

bool parseWav48(const uint8_t* d, size_t size, std::vector<float>& L, std::vector<float>& R, std::string* err) {
    auto fail = [&](const char* m) { if (err) *err = m; return false; };
    if (size < 44 || std::memcmp(d, "RIFF", 4) || std::memcmp(d + 8, "WAVE", 4)) return fail("not a WAV file");
    size_t pos = 12;
    int fmt = 0, ch = 0, bits = 0; uint32_t rate = 0;
    const uint8_t* data = nullptr; size_t dataLen = 0;
    while (pos + 8 <= size) {
        uint32_t len = rd32(d + pos + 4);
        const uint8_t* body = d + pos + 8;
        if (pos + 8 + len > size) len = (uint32_t)(size - pos - 8);
        if (!std::memcmp(d + pos, "fmt ", 4) && len >= 16) {
            fmt = rd16(body); ch = rd16(body + 2); rate = rd32(body + 4); bits = rd16(body + 14);
            if (fmt == 0xFFFE && len >= 26) fmt = rd16(body + 24);   // WAVE_FORMAT_EXTENSIBLE: sub-format GUID starts with the tag
        } else if (!std::memcmp(d + pos, "data", 4)) { data = body; dataLen = len; }
        pos += 8 + len + (len & 1);
    }
    if (!data || ch < 1 || ch > 2) return fail("missing data or unsupported channel count");
    if (rate != (uint32_t)kSampleRate) return fail("impulse responses must be 48 kHz");
    const int bps = bits / 8;
    if (!((fmt == 3 && bits == 32) || (fmt == 1 && (bits == 16 || bits == 24 || bits == 32)))) return fail("unsupported sample format");
    const size_t frames = dataLen / ((size_t)bps * ch);
    L.resize(frames); R.resize(frames);
    for (size_t i = 0; i < frames; ++i) {
        float v[2];
        for (int c = 0; c < ch; ++c) {
            const uint8_t* p = data + (i * ch + c) * bps;
            if (fmt == 3) { float f; std::memcpy(&f, p, 4); v[c] = f; }
            else if (bits == 16) v[c] = (int16_t)rd16(p) / 32768.f;
            else if (bits == 24) { int32_t s = (int32_t)((p[0] << 8) | (p[1] << 16) | ((uint32_t)p[2] << 24)) >> 8; v[c] = s / 8388608.f; }
            else v[c] = (int32_t)rd32(p) / 2147483648.f;
        }
        L[i] = v[0]; R[i] = ch == 2 ? v[1] : v[0];
    }
    return true;
}

// ---------------------------------------------------------------- bank
struct SpaceBank::Impl {
    std::mutex m, loadM;
    std::condition_variable cv;
    std::thread loader;
    bool quit = false;
    uint32_t queued = 0;
    std::vector<std::unique_ptr<ConvKernel>> owned;
};

SpaceBank& SpaceBank::instance() { static SpaceBank b; return b; }
SpaceBank::SpaceBank() : impl_(new Impl()) {
    for (auto& k : k_) k.store(nullptr);
    for (auto& s : state_) s.store(0);
}
SpaceBank::~SpaceBank() {
    { std::lock_guard<std::mutex> g(impl_->m); impl_->quit = true; }
    impl_->cv.notify_all();
    if (impl_->loader.joinable()) impl_->loader.join();
}

size_t SpaceBank::loadedBytes() const {
    size_t b = 0;
    for (auto& k : k_) if (const ConvKernel* x = k.load()) b += x->bytes();
    return b;
}

bool SpaceBank::loadNow(int id) {
    if (id <= 0 || id >= SPACE_COUNT) return false;
    std::lock_guard<std::mutex> lg(impl_->loadM);
    if (k_[id].load()) return true;
    state_[id].store(1);
    std::vector<float> L, R;
    if (id == SPACE_PLATE) {
        generatePlate(L, R);
    } else {
        std::vector<uint8_t> bytes;
        std::string err;
        if (!SampleSetBank::instance().readAsset(spaceAsset(id), bytes) || !parseWav48(bytes.data(), bytes.size(), L, R, &err)) {
            std::fprintf(stderr, "nigun: space %d (%s) not loaded %s\n", id, spaceAsset(id), err.c_str());
            state_[id].store(-1);
            return false;
        }
    }
    const float trim = dbToGain(spaceTrimDb(id));
    for (size_t i = 0; i < L.size(); ++i) { L[i] *= trim; R[i] *= trim; }
    ConvKernel* k = buildKernel(L.data(), R.data(), (int)L.size());
    if (!k) { state_[id].store(-1); return false; }
    {
        std::lock_guard<std::mutex> g(impl_->m);
        impl_->owned.emplace_back(k);
    }
    k_[id].store(k, std::memory_order_release);
    state_[id].store(2);
    return true;
}

void SpaceBank::loop() {
    std::unique_lock<std::mutex> lk(impl_->m);
    while (!impl_->quit) {
        uint32_t want = impl_->queued | pending_.exchange(0, std::memory_order_relaxed);
        impl_->queued = 0;
        if (want) {
            lk.unlock();
            for (int id = 1; id < SPACE_COUNT; ++id)
                if ((want & (1u << id)) && state_[id].load() != -1) loadNow(id);
            lk.lock();
            continue;
        }
        impl_->cv.wait_for(lk, std::chrono::milliseconds(50));
    }
}

void SpaceBank::requestAsync(int id) {
    if (id <= 0 || id >= SPACE_COUNT || k_[id].load()) return;
    if (state_[id].load() == -1) state_[id].store(0);   // an explicit request retries (the asset reader may be set now)
    {
        std::lock_guard<std::mutex> g(impl_->m);
        impl_->queued |= 1u << id;
        if (!impl_->loader.joinable() && !impl_->quit) impl_->loader = std::thread([this] { loop(); });
    }
    impl_->cv.notify_all();
}

// ---------------------------------------------------------------- convolver
Convolver::Convolver() {
    const int B = ConvKernel::kHeadB, N = ConvKernel::kTailN;
    fftH_.init(2 * B); fftT_.init(2 * N);
    win_.assign(2 * B, 0.f);
    fdlRe_.assign((size_t)ConvKernel::kHeadParts * ConvKernel::kHeadBins, 0.f); fdlIm_.assign(fdlRe_.size(), 0.f);
    yRe_.assign(ConvKernel::kTailBins, 0.f); yIm_.assign(ConvKernel::kTailBins, 0.f); yT_.assign(2 * N, 0.f);
    tIn_.assign(N, 0.f); tWin_.assign(2 * N, 0.f);
    tfRe_.assign((size_t)kMaxTailParts * ConvKernel::kTailBins, 0.f); tfIm_.assign(tfRe_.size(), 0.f);
    for (int c = 0; c < 2; ++c) {
        taRe_[c].assign(ConvKernel::kTailBins, 0.f); taIm_[c].assign(ConvKernel::kTailBins, 0.f);
        ring_[c].assign(kRing, 0.f);
    }
    for (float& w : hW_) w = 1.f;
    for (float& w : tW_) w = 1.f;
}

void Convolver::reset() {
    std::fill(win_.begin(), win_.end(), 0.f); fill_ = 0;
    std::fill(fdlRe_.begin(), fdlRe_.end(), 0.f); std::fill(fdlIm_.begin(), fdlIm_.end(), 0.f);
    std::fill(tIn_.begin(), tIn_.end(), 0.f); std::fill(tWin_.begin(), tWin_.end(), 0.f); tFill_ = 0;
    std::fill(tfRe_.begin(), tfRe_.end(), 0.f); std::fill(tfIm_.begin(), tfIm_.end(), 0.f);
    for (int c = 0; c < 2; ++c) std::fill(ring_[c].begin(), ring_[c].end(), 0.f);
    step_ = -1; headIdx_ = 0; tailBlock_ = 0; readIdx_ = -(int64_t)ConvKernel::kHeadB; settleIdx_ = 0;
    if (next_) { k_ = next_; next_ = nullptr; }
}

void Convolver::updateWeights(float size) {
    if (size == wSize_ && k_ == wFor_) return;
    wSize_ = size; wFor_ = k_;
    // size >= 0.7: the natural decay; below, the decay time scales down to 25 % at size 0
    const float f = clampf(0.25f + 0.75f * size / 0.7f, 0.25f, 1.f);
    const float t60 = k_ ? k_->t60 : 1.f;
    const float dbPerS = f >= 0.999f ? 0.f : 60.f / t60 * (1.f / f - 1.f);
    for (int p = 0; p < ConvKernel::kHeadParts; ++p)
        hW_[p] = dbToGain(-dbPerS * (p + 0.5f) * ConvKernel::kHeadB / kSampleRate);
    for (int p = 0; p < kMaxTailParts; ++p)
        tW_[p] = dbToGain(-dbPerS * (ConvKernel::kHeadLen + (p + 0.5f) * ConvKernel::kTailN) / kSampleRate);
}

void Convolver::headBlock() {
    const int B = ConvKernel::kHeadB, HB = ConvKernel::kHeadBins, P = ConvKernel::kHeadParts;
    const int64_t j = headIdx_;
    // a new kernel takes over where a tail block's computation starts
    if ((j & 7) == 0 && next_) {
        k_ = next_; next_ = nullptr;
        // tail blocks up to (j/8) were computed with the old kernel; from (j/8 + 1) on, the new one
        settleIdx_ = (j / 8 + 1) * (int64_t)ConvKernel::kTailN;
    }
    fdlPos_ = (fdlPos_ + 1) % P;
    fftH_.forward(win_.data(), &fdlRe_[(size_t)fdlPos_ * HB], &fdlIm_[(size_t)fdlPos_ * HB]);
    for (int c = 0; c < 2; ++c) {
        float* __restrict yr = yRe_.data(); float* __restrict yi = yIm_.data();
        std::fill(yr, yr + HB, 0.f); std::fill(yi, yi + HB, 0.f);
        for (int p = 0; p < P; ++p) {
            const int slot = (fdlPos_ - p + P) % P;
            const float* __restrict xr = &fdlRe_[(size_t)slot * HB]; const float* __restrict xi = &fdlIm_[(size_t)slot * HB];
            const float* __restrict hr = &k_->hRe[c][(size_t)p * HB]; const float* __restrict hi = &k_->hIm[c][(size_t)p * HB];
            const float w = hW_[p];
            for (int b = 0; b < HB; ++b) {
                const float ar = xr[b] * w, ai = xi[b] * w;
                yr[b] += ar * hr[b] - ai * hi[b];
                yi[b] += ar * hi[b] + ai * hr[b];
            }
        }
        fftH_.inverse(yr, yi, yT_.data());
        float* ring = ring_[c].data();
        const int64_t u0 = j * B;
        for (int i = 0; i < B; ++i) ring[(u0 + i) & (kRing - 1)] += yT_[B + i];
    }
    // the tail: one eighth of the previous tail block's work, then collect this block
    if (step_ >= 0) { tailStep(step_); if (++step_ == 8) step_ = -1; }
    std::memcpy(&tIn_[tFill_], &win_[B], sizeof(float) * B);
    tFill_ += B;
    if (tFill_ == ConvKernel::kTailN) {
        std::memcpy(tWin_.data(), tWin_.data() + ConvKernel::kTailN, sizeof(float) * ConvKernel::kTailN);
        std::memcpy(tWin_.data() + ConvKernel::kTailN, tIn_.data(), sizeof(float) * ConvKernel::kTailN);
        tFill_ = 0;
        tailBlock_ = j / 8;
        step_ = 0;
    }
    ++headIdx_;
}

void Convolver::tailStep(int s) {
    const int N = ConvKernel::kTailN, TB = ConvKernel::kTailBins;
    const int P = std::min(k_->tailParts, kMaxTailParts);
    if (s == 0) {
        tfPos_ = (tfPos_ + 1) % kMaxTailParts;
        fftT_.forward(tWin_.data(), &tfRe_[(size_t)tfPos_ * TB], &tfIm_[(size_t)tfPos_ * TB]);
        for (int c = 0; c < 2; ++c) { std::fill(taRe_[c].begin(), taRe_[c].end(), 0.f); std::fill(taIm_[c].begin(), taIm_[c].end(), 0.f); }
    }
    // partitions whose weight fell below -80 dB (a shortened decay) are skipped
    int pe = P;
    while (pe > 0 && tW_[pe - 1] < 1e-4f) --pe;
    const int p0 = pe * s / 8, p1 = pe * (s + 1) / 8;
    for (int p = p0; p < p1; ++p) {
        const int slot = (tfPos_ - p + kMaxTailParts) % kMaxTailParts;
        const float* __restrict xr = &tfRe_[(size_t)slot * TB]; const float* __restrict xi = &tfIm_[(size_t)slot * TB];
        const float w = tW_[p];
        const float* __restrict h0r = &k_->tRe[0][(size_t)p * TB]; const float* __restrict h0i = &k_->tIm[0][(size_t)p * TB];
        const float* __restrict h1r = &k_->tRe[1][(size_t)p * TB]; const float* __restrict h1i = &k_->tIm[1][(size_t)p * TB];
        float* __restrict a0r = taRe_[0].data(); float* __restrict a0i = taIm_[0].data();
        float* __restrict a1r = taRe_[1].data(); float* __restrict a1i = taIm_[1].data();
        for (int b = 0; b < TB; ++b) {
            const float ar = xr[b] * w, ai = xi[b] * w;
            a0r[b] += ar * h0r[b] - ai * h0i[b]; a0i[b] += ar * h0i[b] + ai * h0r[b];
            a1r[b] += ar * h1r[b] - ai * h1i[b]; a1i[b] += ar * h1i[b] + ai * h1r[b];
        }
    }
    if (s == 7) {
        const int64_t u0 = (tailBlock_ + 2) * (int64_t)N;
        for (int c = 0; c < 2; ++c) {
            fftT_.inverse(taRe_[c].data(), taIm_[c].data(), yT_.data());
            float* ring = ring_[c].data();
            for (int i = 0; i < N; ++i) ring[(u0 + i) & (kRing - 1)] += yT_[N + i];
        }
    }
}

void Convolver::process(const float* in, float* outL, float* outR, int n, const ConvKernel* kernel, float size) {
    if (kernel && kernel != k_) { if (!k_ || headIdx_ == 0) k_ = kernel; else next_ = kernel; }
    if (!k_) { std::memset(outL, 0, sizeof(float) * n); std::memset(outR, 0, sizeof(float) * n); return; }
    updateWeights(size);
    const int B = ConvKernel::kHeadB;
    int i = 0;
    while (i < n) {
        const int m = std::min(n - i, B - fill_);
        std::memcpy(&win_[B + fill_], in + i, sizeof(float) * m);
        float* r0 = ring_[0].data(); float* r1 = ring_[1].data();
        for (int k = 0; k < m; ++k) {
            const int idx = (int)(readIdx_ & (kRing - 1));
            outL[i + k] = r0[idx]; outR[i + k] = r1[idx];
            r0[idx] = 0.f; r1[idx] = 0.f;
            ++readIdx_;
        }
        fill_ += m; i += m;
        if (fill_ == B) {
            headBlock();
            std::memcpy(win_.data(), win_.data() + B, sizeof(float) * B);
            fill_ = 0;
        }
    }
}

}  // namespace nigun
