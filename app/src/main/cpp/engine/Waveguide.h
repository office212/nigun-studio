// Building blocks for the physical models (bowed string, reeds, jet flute, lip brass, hammered and
// plucked courses): fractional delay lines that can be re-tuned every sample (so pitch bend, trills,
// slides and vibrato move the actual resonator), loop filters with known phase delay (so the loop
// can be compensated and the pitch comes out exact, including quarter tones), and the static
// band-limited wavetables of the pipe organ. Everything here is real-time safe.
#pragma once
#include "Common.h"

namespace nigun {

// Delay line over caller-owned memory (size must be a power of two). read(d) returns the sample
// written d samples ago, with 4-point cubic (Catmull-Rom) interpolation; d must be >= 2.
struct DelayBuf {
    float* b = nullptr;
    int mask = 0, w = 0;
    void init(float* mem, int size) { b = mem; mask = size - 1; w = 0; std::memset(b, 0, sizeof(float) * (size_t)size); }
    void clear() { if (b) std::memset(b, 0, sizeof(float) * (size_t)(mask + 1)); w = 0; }
    inline void write(float x) { b[w] = x; w = (w + 1) & mask; }
    inline float read(float d) const {
        float pos = (float)w - d;
        int i = (int)std::floor(pos);
        float f = pos - (float)i;
        float xm1 = b[(i - 1) & mask], x0 = b[i & mask], x1 = b[(i + 1) & mask], x2 = b[(i + 2) & mask];
        float c1 = 0.5f * (x1 - xm1);
        float c2 = xm1 - 2.5f * x0 + 2.f * x1 - 0.5f * x2;
        float c3 = 0.5f * (x2 - xm1) + 1.5f * (x0 - x1);
        return ((c3 * f + c2) * f + c1) * f + x0;
    }
    inline float tap(int d) const { return b[(w - d) & mask]; }
    int size() const { return mask + 1; }
};

// Phase delay in samples of H(z) = (b0 + b1 z^-1) / (1 + a1 z^-1) at normalised angular frequency w.
inline float phaseDelay1(float b0, float b1, float a1, float w) {
    float nr = b0 + b1 * std::cos(w), ni = -b1 * std::sin(w);
    float dr = 1.f + a1 * std::cos(w), di = -a1 * std::sin(w);
    float ph = std::atan2(ni, nr) - std::atan2(di, dr);
    return -ph / std::max(w, 1e-6f);
}
// One-pole lowpass y = (1-a) x + a y[n-1]
inline float onePoleDelay(float a, float w) { return phaseDelay1(1.f - a, 0.f, -a, w); }
// DC blocker y = x - x[n-1] + R y[n-1] (negative delay at low frequencies)
inline float dcBlockDelay(float R, float w) { return phaseDelay1(1.f, -1.f, -R, w); }

struct OnePole {
    float a = 0.f, y = 0.f;
    inline float process(float x) { y = (1.f - a) * x + a * y; return y; }
    void setCutoff(float hz) { a = std::exp(-kTwoPi * clampf(hz, 10.f, 0.49f * kSampleRate) / kSampleRate); }
};
struct DcBlock {
    float R = 0.995f, x1 = 0.f, y1 = 0.f;
    inline float process(float x) { float y = x - x1 + R * y1; x1 = x; y1 = y; return y; }
    void reset() { x1 = y1 = 0.f; }
};

// The body and the open strings of a string instrument, shared by every voice of a track (one oud
// has one soundboard and one set of open courses, however many notes ring on it). The voices of the
// plucked, hammered and bowed models write their bridge signal into inL/inR; modelPost() drives the
// sympathetic strings with it and radiates string + sympathetic strings through a modal body (up to
// kModes resonances: the Helmholtz air mode, the plate and skin modes), heard by two microphone
// positions (the modes weigh differently left and right, as on a real instrument recorded in stereo).
struct ModelPost {
    static constexpr int kModes = 14, kSymp = 8, kSympLen = 2048;
    float inL[kMaxBlock] = {0}, inR[kMaxBlock] = {0};
    bool pending = false;        // voices wrote into inL/inR this block
    bool active = false;         // body or sympathetic strings still ringing
    int key = -1;                // kind * 16 + variant the coefficients were built for
    int nModes = 0, nSymp = 0;
    Biquad mode[kModes];
    float gL[kModes] = {0}, gR[kModes] = {0};
    float dry = 1.f;
    OnePole toneL, toneR;
    DcBlock dcL{0.9995f, 0.f, 0.f}, dcR{0.9995f, 0.f, 0.f};
    float prevL = 0.f, prevR = 0.f;   // last radiated sample (bridge-force radiation)   // the jawari's one-sided buzz must not leave an offset
    // sympathetic strings
    float symBuf[kSymp][kSympLen] = {{0}};
    int symW[kSymp] = {0};
    float symD[kSymp] = {0}, symG[kSymp] = {0}, symA[kSymp] = {0}, symY[kSymp] = {0};
    float symHz[kSymp] = {0};    // nominal pitch of each open string (before the maqam tuning)
    float symCoup = 0.f, symOut = 0.f;
    // the plate's dense high modes: a short allpass diffusion per microphone (the bridge force reaches
    // the air through the wood, not as a bare pulse train)
    static constexpr int kAp = 4, kApLen = 128;
    float apBuf[2][kAp][kApLen] = {{{0}}};
    int apW = 0;
    float energy = 0.f;
    // the plectrum's direction alternates on quick successions of strokes (risha down-up)
    int64_t clock = 0, lastStroke = -1000000;
    int strokeDir = 0;
    void reset() {
        std::memset(inL, 0, sizeof(inL)); std::memset(inR, 0, sizeof(inR));
        std::memset(symBuf, 0, sizeof(symBuf));
        std::memset(apBuf, 0, sizeof(apBuf)); apW = 0;
        for (int k = 0; k < kModes; ++k) mode[k].reset();
        for (int s = 0; s < kSymp; ++s) { symY[s] = 0.f; symW[s] = 0; }
        toneL.y = toneR.y = 0.f;
        dcL.R = dcR.R = 0.9995f; dcL.reset(); dcR.reset();
        prevL = prevR = 0.f;
        pending = active = false; energy = 0.f; clock = 0; lastStroke = -1000000; strokeDir = 0;
    }
};

// Pipe organ rank timbres, as mip-mapped single-cycle tables (one per octave, harmonics limited
// below Nyquist). Built once, off the audio thread (Instrument's constructor touches them).
enum PipeTimbre { PIPE_PRINCIPAL = 0, PIPE_STOPPED = 1, PIPE_OPEN_FLUTE = 2, PIPE_REED = 3, PIPE_STRING = 4, PIPE_TIMBRES = 5 };
struct PipeTables {
    static constexpr int N = 2048, OCT = 10;
    float t[PIPE_TIMBRES][OCT][N + 1];
    PipeTables();
    // octave table index for a fundamental frequency
    static int octaveFor(float f) {
        int o = (int)std::floor(std::log2(std::max(f, 16.f) / 32.70f));
        return o < 0 ? 0 : (o >= OCT ? OCT - 1 : o);
    }
    inline float read(int timbre, int oct, float phase) const {
        const float* tb = t[timbre][oct];
        float x = phase * N;
        int i = (int)x;
        float f = x - (float)i;
        return tb[i] + (tb[i + 1] - tb[i]) * f;
    }
};
const PipeTables& pipeTables();

}  // namespace nigun
