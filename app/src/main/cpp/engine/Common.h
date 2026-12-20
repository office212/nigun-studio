// Nigun Studio audio engine - shared constants and small DSP building blocks.
// Everything in this header is real-time safe: no allocation, no locks, no syscalls.
#pragma once
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <algorithm>

namespace nigun {

constexpr int kSampleRate = 48000;     // engine always runs at 48 kHz (Oboe resamples if needed)
constexpr int kPPQ = 960;              // ticks per quarter note
constexpr int kMaxTracks = 64;
constexpr int kMaxVoices = 96;         // voice slots per track: kPolyphony sounding + room for stolen voices to fade out
constexpr int kPolyphony = 64;         // sounding voices per track before the quietest is stolen (Instrument::allocVoice)
constexpr int kModelVoices = 32;       // slots for the physical models (their delay lines are allocated per voice)
constexpr int kMaxBlock = 256;         // internal render slice; callbacks are split into slices
constexpr int kMaxSamples = 256;       // sample pool slots
constexpr float kPi = 3.14159265358979f;
constexpr float kTwoPi = 6.28318530717959f;
constexpr double kPiD = 3.14159265358979323846;

enum TrackParam : int {
#define P(name, def, mn, mx) TP_##name,
#include "TrackParams.def"
#undef P
    TP_COUNT
};
enum MasterParam : int {
#define M(name, def, mn, mx) MP_##name,
#include "MasterParams.def"
#undef M
    MP_COUNT
};

struct ParamInfo { float def, min, max; };
const ParamInfo& trackParamInfo(int id);
const ParamInfo& masterParamInfo(int id);

enum InstrumentKind : int {
    KIND_ANALOG = 0, KIND_FM = 1, KIND_PLUCK = 2, KIND_ORGAN = 3,
    KIND_PIANO = 4, KIND_FORMANT = 5, KIND_DRUMS = 6, KIND_SAMPLER = 7,
    // physical and specialised models
    KIND_BOWED = 8,      // bowed string waveguide: violin, Arabic violin, rebab, cello, kamancheh
    KIND_REED = 9,       // reed + bore waveguide: clarinet (cylindrical), sax, mizmar/zurna, duduk (conical)
    KIND_FLUTE = 10,     // jet + bore waveguide: ney, kawala, flute, shakuhachi-like
    KIND_BRASS = 11,     // lip valve + bore waveguide: trumpet, flugelhorn, trombone, horn
    KIND_HAMMERED = 12,  // hammered multi-course strings: santur, cimbalom, dulcimer
    KIND_LUTE = 13,      // plucked courses with body, buzz and sympathetic strings: oud, qanun, buzuq, saz, bouzouki
    KIND_PIPE = 14,      // church pipe organ, stops as ranks
    KIND_COMBO = 15,     // transistor combo organ
    KIND_FREEREED = 16,  // accordion, harmonium, melodica
    KIND_SAMPLED = 17,   // multisampled recordings (SampleSet.h): piano, string sections ...
    KIND_COUNT = 18
};

// Kinds rendered by the waveguide / physical-model code (PhysicalModels.cpp).
inline bool isModelKind(int k) { return k == KIND_PLUCK || (k >= KIND_BOWED && k <= KIND_FREEREED); }

// Flush denormals to zero for the lifetime of the object (audio callback / offline render).
// Decaying filter and reverb states otherwise fall into denormal range and cost 10-100x.
struct ScopedNoDenormals {
#if defined(__aarch64__)
    uint64_t saved;
    ScopedNoDenormals() {
        asm volatile("mrs %0, fpcr" : "=r"(saved));
        uint64_t v = saved | (1ull << 24);   // FZ
        asm volatile("msr fpcr, %0" : : "r"(v));
    }
    ~ScopedNoDenormals() { asm volatile("msr fpcr, %0" : : "r"(saved)); }
#elif defined(__x86_64__) || defined(__i386__)
    unsigned int saved;
    ScopedNoDenormals() {
        asm volatile("stmxcsr %0" : "=m"(saved));
        unsigned int v = saved | 0x8040;     // FTZ | DAZ
        asm volatile("ldmxcsr %0" : : "m"(v));
    }
    ~ScopedNoDenormals() { asm volatile("ldmxcsr %0" : : "m"(saved)); }
#else
    ScopedNoDenormals() {}
#endif
};

// NaN/Inf test that survives -ffast-math (which lets the compiler assume std::isfinite is always true).
inline bool notFinite(float x) { uint32_t b; std::memcpy(&b, &x, 4); return (b & 0x7f800000u) == 0x7f800000u; }

inline float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
inline float dbToGain(float db) { return db <= -96.f ? 0.f : std::pow(10.f, db * 0.05f); }
// Velocity -> level, the same law for every synthesised and modelled instrument: a straight line in
// dB, -32 x VEL_SENS x (1 - velocity). VEL_SENS 0.75 spans 18 dB between velocity 0.25 and 1.0, 1.0
// spans 24 dB, 0.6 spans 14.4 dB; every velocity step is the same size (0.19 dB at 0.75: no audible
// steps between neighbouring velocities). (Before round 5 it was a linear blend, (1 - s) + s x
// vel^1.4, whose floor at 1 - s left most presets 3-9 dB between a soft and a hard touch: median
// 6.7 dB over 179 presets.)
inline float velocityGain(float vel, float sens) {
    const float v = vel < 0.f ? 0.f : (vel > 1.f ? 1.f : vel);
    const float s = sens < 0.f ? 0.f : (sens > 1.f ? 1.f : sens);
    return std::pow(10.f, -1.6f * s * (1.f - v));   // 10^(-32 s (1 - v) / 20)
}
inline float gainToDb(float g) { return g <= 1e-6f ? -120.f : 20.f * std::log10(g); }
inline float midiToHz(float note) { return 440.f * std::exp2((note - 69.f) / 12.f); }
inline float fastTanh(float x) {
    // Pade approximation, accurate to ~1e-3 in [-3,3], clamped outside.
    if (x > 3.f) return 1.f;
    if (x < -3.f) return -1.f;
    float x2 = x * x;
    return x * (27.f + x2) / (27.f + 9.f * x2);
}

// Table sine: phase in cycles (any real), 4096-point table with linear interpolation.
// Max error ~3e-7 relative to std::sin, about 10x faster in voice loops.
struct SineTable {
    static constexpr int N = 4096;
    float t[N + 1];
    SineTable() { for (int i = 0; i <= N; ++i) t[i] = (float)std::sin(6.283185307179586 * i / N); }
};
inline const SineTable& sineTable() { static const SineTable s; return s; }
inline float sin01(float phase) {
    const SineTable& st = sineTable();
    phase -= std::floor(phase);
    float x = phase * SineTable::N;
    int i = (int)x;
    float f = x - (float)i;
    return st.t[i] + (st.t[i + 1] - st.t[i]) * f;
}

struct Rng {
    uint32_t s = 0x9E3779B9u;
    explicit Rng(uint32_t seed = 0x9E3779B9u) : s(seed ? seed : 1u) {}
    inline uint32_t next() { s ^= s << 13; s ^= s >> 17; s ^= s << 5; return s; }
    inline float uni() { return (next() >> 8) * (1.0f / 16777216.0f); }      // [0,1)
    inline float bi() { return uni() * 2.f - 1.f; }                            // [-1,1)
};

// One-pole parameter smoother (per-sample).
struct Smoother {
    float v = 0.f, coef = 0.999f;
    void setTime(float seconds) { coef = std::exp(-1.f / (std::max(seconds, 1e-4f) * kSampleRate)); }
    inline float next(float target) { v = target + (v - target) * coef; return v; }
    void reset(float x) { v = x; }
};

// ADSR envelope with exponential segments.
struct Adsr {
    enum Stage { Idle, Attack, Decay, Sustain, Release };
    Stage stage = Idle;
    float value = 0.f;
    float aRate = 0.f, dCoef = 0.f, sLevel = 1.f, rCoef = 0.f;
    void set(float a, float d, float s, float r) {
        aRate = 1.f / (std::max(a, 0.0005f) * kSampleRate);
        dCoef = std::exp(-4.6f / (std::max(d, 0.001f) * kSampleRate));
        sLevel = s;
        rCoef = std::exp(-4.6f / (std::max(r, 0.001f) * kSampleRate));
    }
    void gate(bool on) {
        if (on) stage = Attack;
        else if (stage != Idle) stage = Release;
    }
    void kill() { stage = Idle; value = 0.f; }
    inline float next() {
        switch (stage) {
            case Idle: return 0.f;
            case Attack:
                value += aRate;
                if (value >= 1.f) { value = 1.f; stage = Decay; }
                return value;
            case Decay:
                value = sLevel + (value - sLevel) * dCoef;
                if (std::fabs(value - sLevel) < 1e-4f) { value = sLevel; stage = Sustain; }
                return value;
            case Sustain: value = sLevel; return value;
            case Release:
                value *= rCoef;
                if (value < 1e-5f) { value = 0.f; stage = Idle; }
                return value;
        }
        return 0.f;
    }
    bool active() const { return stage != Idle; }
};

// Topology-preserving state variable filter (Zavalishin). mode 0=LP 1=HP 2=BP
struct Svf {
    float ic1 = 0.f, ic2 = 0.f;
    float g = 0.f, k = 1.f, a1 = 0.f, a2 = 0.f, a3 = 0.f;
    void set(float cutoff, float reso) {
        cutoff = clampf(cutoff, 20.f, 0.45f * kSampleRate);
        g = std::tan(kPi * cutoff / kSampleRate);
        k = 2.f - 2.f * clampf(reso, 0.f, 0.985f);
        a1 = 1.f / (1.f + g * (g + k));
        a2 = g * a1;
        a3 = g * a2;
    }
    inline float process(float v0, int mode) {
        float v3 = v0 - ic2;
        float v1 = a1 * ic1 + a2 * v3;
        float v2 = ic2 + a2 * ic1 + a3 * v3;
        ic1 = 2.f * v1 - ic1;
        ic2 = 2.f * v2 - ic2;
        if (mode == 0) return v2;
        if (mode == 1) return v0 - k * v1 - v2;
        return v1;
    }
    void reset() { ic1 = ic2 = 0.f; }
};

// RBJ biquad.
struct Biquad {
    float b0 = 1, b1 = 0, b2 = 0, a1 = 0, a2 = 0;
    float z1 = 0, z2 = 0;
    inline float process(float x) {
        float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return y;
    }
    void reset() { z1 = z2 = 0; }
    void setPeak(float f, float gainDb, float q) {
        float A = std::pow(10.f, gainDb / 40.f);
        float w = kTwoPi * clampf(f, 10.f, 0.45f * kSampleRate) / kSampleRate;
        float alpha = std::sin(w) / (2.f * q);
        float c = std::cos(w);
        float a0 = 1 + alpha / A;
        b0 = (1 + alpha * A) / a0; b1 = (-2 * c) / a0; b2 = (1 - alpha * A) / a0;
        a1 = (-2 * c) / a0; a2 = (1 - alpha / A) / a0;
    }
    void setShelf(float f, float gainDb, bool high, float slope = 1.f) {
        float A = std::pow(10.f, gainDb / 40.f);
        float w = kTwoPi * clampf(f, 10.f, 0.45f * kSampleRate) / kSampleRate;
        float c = std::cos(w), s = std::sin(w);
        float alpha = s / 2.f * std::sqrt((A + 1 / A) * (1 / slope - 1) + 2);
        float sa = 2 * std::sqrt(A) * alpha;
        float a0;
        if (!high) {
            a0 = (A + 1) + (A - 1) * c + sa;
            b0 = A * ((A + 1) - (A - 1) * c + sa) / a0;
            b1 = 2 * A * ((A - 1) - (A + 1) * c) / a0;
            b2 = A * ((A + 1) - (A - 1) * c - sa) / a0;
            a1 = -2 * ((A - 1) + (A + 1) * c) / a0;
            a2 = ((A + 1) + (A - 1) * c - sa) / a0;
        } else {
            a0 = (A + 1) - (A - 1) * c + sa;
            b0 = A * ((A + 1) + (A - 1) * c + sa) / a0;
            b1 = -2 * A * ((A - 1) + (A + 1) * c) / a0;
            b2 = A * ((A + 1) + (A - 1) * c - sa) / a0;
            a1 = 2 * ((A - 1) - (A + 1) * c) / a0;
            a2 = ((A + 1) - (A - 1) * c - sa) / a0;
        }
    }
    void setLowpass(float f, float q) {
        float w = kTwoPi * clampf(f, 10.f, 0.45f * kSampleRate) / kSampleRate;
        float alpha = std::sin(w) / (2.f * q), c = std::cos(w);
        float a0 = 1 + alpha;
        b0 = (1 - c) / 2 / a0; b1 = (1 - c) / a0; b2 = b0;
        a1 = -2 * c / a0; a2 = (1 - alpha) / a0;
    }
    void setHighpass(float f, float q) {
        float w = kTwoPi * clampf(f, 10.f, 0.45f * kSampleRate) / kSampleRate;
        float alpha = std::sin(w) / (2.f * q), c = std::cos(w);
        float a0 = 1 + alpha;
        b0 = (1 + c) / 2 / a0; b1 = -(1 + c) / a0; b2 = b0;
        a1 = -2 * c / a0; a2 = (1 - alpha) / a0;
    }
    void setBandpass(float f, float q) {
        float w = kTwoPi * clampf(f, 10.f, 0.45f * kSampleRate) / kSampleRate;
        float alpha = std::sin(w) / (2.f * q), c = std::cos(w);
        float a0 = 1 + alpha;
        b0 = alpha / a0; b1 = 0; b2 = -alpha / a0;
        a1 = -2 * c / a0; a2 = (1 - alpha) / a0;
    }
    // Magnitude response in dB at frequency f (used by the EQ graph).
    float magnitudeDb(float f) const {
        float w = kTwoPi * f / kSampleRate;
        float cr = std::cos(w), ci = -std::sin(w), c2r = std::cos(2 * w), c2i = -std::sin(2 * w);
        float nr = b0 + b1 * cr + b2 * c2r, ni = b1 * ci + b2 * c2i;
        float dr = 1 + a1 * cr + a2 * c2r, di = a1 * ci + a2 * c2i;
        float num = nr * nr + ni * ni, den = dr * dr + di * di;
        return 10.f * std::log10(std::max(num, 1e-20f) / std::max(den, 1e-20f));
    }
};

// PolyBLEP residual for band-limited saw/square.
inline float polyBlep(float t, float dt) {
    if (t < dt) { t /= dt; return t + t - t * t - 1.f; }
    if (t > 1.f - dt) { t = (t - 1.f) / dt; return t * t + t + t + 1.f; }
    return 0.f;
}

// Waveforms: 0 sine, 1 saw, 2 square/pulse, 3 triangle, 4 noise
struct Osc {
    float phase = 0.f, tri = 0.f;
    inline float next(int wave, float dt, float pw, Rng& rng) {
        float out;
        switch (wave) {
            case 0: out = sin01(phase); break;
            case 1: out = 2.f * phase - 1.f - polyBlep(phase, dt); break;
            case 2: {
                float t2 = phase + (1.f - pw); if (t2 >= 1.f) t2 -= 1.f;
                out = (phase < pw ? 1.f : -1.f) + polyBlep(phase, dt) - polyBlep(t2, dt);
                break;
            }
            case 3: {
                // integrated band-limited square -> triangle
                float t2 = phase + 0.5f; if (t2 >= 1.f) t2 -= 1.f;
                float sq = (phase < 0.5f ? 1.f : -1.f) + polyBlep(phase, dt) - polyBlep(t2, dt);
                tri = dt * 4.f * sq + (1.f - dt * 0.5f) * tri;  // leaky integrator
                out = tri;
                break;
            }
            default: out = rng.bi(); break;
        }
        phase += dt;
        if (phase >= 1.f) phase -= 1.f;
        return out;
    }
};

// Lock-free single-producer single-consumer ring of trivially copyable items.
template <typename T, int N>
class Spsc {
    static_assert((N & (N - 1)) == 0, "N must be a power of two");
public:
    bool push(const T& v) {
        uint32_t w = write_.load(std::memory_order_relaxed);
        uint32_t r = read_.load(std::memory_order_acquire);
        if (w - r >= (uint32_t)N) return false;
        buf_[w & (N - 1)] = v;
        write_.store(w + 1, std::memory_order_release);
        return true;
    }
    bool pop(T& v) {
        uint32_t r = read_.load(std::memory_order_relaxed);
        uint32_t w = write_.load(std::memory_order_acquire);
        if (r == w) return false;
        v = buf_[r & (N - 1)];
        read_.store(r + 1, std::memory_order_release);
        return true;
    }
private:
    T buf_[N];
    std::atomic<uint32_t> write_{0}, read_{0};
};


// Lock-free multi-producer single-consumer ring (D. Vyukov's bounded queue): every cell carries a
// sequence number, a producer claims a cell with one compare-and-swap, so a touch, the MIDI thread and
// the band's thread can all post at once without a mutex (a producer never waits for another one that
// the scheduler preempted while it held a lock). The audio thread pops without any atomic RMW.
template <typename T, int N>
class Mpsc {
    static_assert((N & (N - 1)) == 0, "N must be a power of two");
public:
    Mpsc() { for (int i = 0; i < N; ++i) cells_[i].seq.store((uint32_t)i, std::memory_order_relaxed); }
    bool push(const T& v) {
        uint32_t pos = enq_.load(std::memory_order_relaxed);
        for (;;) {
            Cell& c = cells_[pos & (N - 1)];
            const uint32_t seq = c.seq.load(std::memory_order_acquire);
            const int32_t dif = (int32_t)(seq - pos);
            if (dif == 0) {
                if (enq_.compare_exchange_weak(pos, pos + 1, std::memory_order_relaxed)) {
                    c.v = v;
                    c.seq.store(pos + 1, std::memory_order_release);
                    return true;
                }
            } else if (dif < 0) {
                return false;   // full
            } else {
                pos = enq_.load(std::memory_order_relaxed);
            }
        }
    }
    bool pop(T& v) {
        Cell& c = cells_[deq_ & (N - 1)];
        const uint32_t seq = c.seq.load(std::memory_order_acquire);
        if ((int32_t)(seq - (deq_ + 1)) < 0) return false;   // empty (or a producer is still writing it)
        v = c.v;
        c.seq.store(deq_ + N, std::memory_order_release);
        ++deq_;
        return true;
    }
private:
    struct Cell { std::atomic<uint32_t> seq; T v; };
    Cell cells_[N];
    alignas(64) std::atomic<uint32_t> enq_{0};
    alignas(64) uint32_t deq_ = 0;   // the consumer's own
};

}  // namespace nigun
