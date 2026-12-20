// Insert effects, send buses, mastering chain and metering. All buffers are allocated in the
// constructors; process() is real-time safe.
#pragma once
#include <vector>
#include "Common.h"
#include "Waveguide.h"

namespace nigun {

class Eq4 {
public:
    void update(float lf, float lg, float m1f, float m1g, float m1q, float m2f, float m2g, float m2q, float hf, float hg);
    void process(float* L, float* R, int n);
    void reset();
    // Combined magnitude response (dB) of the current settings, for the touch EQ graph.
    float responseDb(float f) const;
private:
    Biquad b_[4][2];
    float last_[10] = {-1};
};

class Compressor {
public:
    void process(float* L, float* R, int n, float threshDb, float ratio, float attackMs, float releaseMs, float makeupDb);
    float gainReductionDb() const { return grDb_; }
    void reset() { env_ = 0.f; grDb_ = 0.f; }
private:
    float env_ = 0.f;   // detector level in dB above threshold domain
    float grDb_ = 0.f;
};

class Distortion {
public:
    void process(float* L, float* R, int n, float drive, float tone, float mix);
private:
    float lpL_ = 0, lpR_ = 0;
    float dcxL_ = 0, dcyL_ = 0, dcxR_ = 0, dcyR_ = 0;
};

class Saturation {
public:
    void process(float* L, float* R, int n, float drive, float mix);
private:
    float dcxL_ = 0, dcyL_ = 0, dcxR_ = 0, dcyR_ = 0;
};

class FilterFx {
public:
    void process(float* L, float* R, int n, int type, float cutoff, float reso);
    void reset() { l_.reset(); r_.reset(); sm_.reset(-1.f); }
private:
    Svf l_, r_;
    Smoother sm_;
};

class Chorus {
public:
    Chorus();
    void process(float* L, float* R, int n, float rate, float depth, float mix);
private:
    std::vector<float> bl_, br_;
    int w_ = 0;
    float ph_ = 0.f;
};

class Delay {
public:
    explicit Delay(float maxSeconds = 2.5f);
    void process(float* L, float* R, int n, float seconds, float feedback, float mix, bool pingPong, bool wetOnly = false);
    void clear();
private:
    std::vector<float> bl_, br_;
    int w_ = 0;
    Smoother time_;
    float lpL_ = 0, lpR_ = 0;
    bool primed_ = false;
};

// Rotary speaker: the signal is split at 800 Hz; the treble goes to a spinning horn (strong
// Doppler and amplitude modulation), the bass to a rotating drum (mostly amplitude). Two virtual
// microphones 90 degrees apart give the stereo image. Slow/fast changes speed with the inertia of
// the real rotors: the light horn gets there in about a second, the heavy drum takes several.
class Rotary {
public:
    Rotary();
    void process(float* L, float* R, int n, bool fast, float mix);
    void reset();
    float hornHz() const { return hornHz_; }
    float drumHz() const { return drumHz_; }
private:
    std::vector<float> mem_;
    DelayBuf hornL_, hornR_, drumL_, drumR_;
    Svf split_;
    float hornPh_ = 0.f, drumPh_ = 0.25f, hornHz_ = 0.8f, drumHz_ = 0.67f;
};

class Reverb {
public:
    Reverb();
    void process(float* L, float* R, int n, float size, float damp, float mix, bool wetOnly = false);
    void clear();
private:
    static constexpr int kLines = 8;
    std::vector<float> line_[kLines];
    int len_[kLines] = {0};
    int w_[kLines] = {0};
    float lp_[kLines] = {0};
    std::vector<float> pre_;
    int preW_ = 0;
    std::vector<float> ap_[4];
    int apW_[4] = {0};
    float lastSize_ = -1.f;
    float g_[kLines] = {0};
    float modPh_ = 0.f;
    Biquad inHp_;            // keeps the bass out of the tail (a reverb that does not muddy the mix)
};

// True-peak lookahead limiter. The gain it needs is taken from a 4x oversampled estimate of the
// signal (so peaks between samples stay under the ceiling too: the ceiling is in dBTP), applied
// over a 3 ms lookahead, and released program-dependently: in 60 ms after isolated peaks, up to 300 ms
// while it is working hard continuously, so dense mixes are held down without pumping.
class Limiter {
public:
    Limiter();
    void process(float* L, float* R, int n, float ceilingDb, float inputGainDb);
    float gainReductionDb() const { return grDb_; }
    /** Gain reduction averaged over the last block (dB), for headroom measurements. */
    float meanGainReductionDb() const { return meanGrDb_; }
    static constexpr int kLook = 144;  // 3 ms lookahead
private:
    float dl_[kLook] = {0}, dr_[kLook] = {0};
    float need_[kLook] = {0};
    float hist_[2][12] = {{0}};
    float taps_[48];
    int hpos_ = 0;
    int pos_ = 0;
    float gain_ = 1.f;
    float slowGr_ = 0.f;
    float grDb_ = 0.f, meanGrDb_ = 0.f;
};

// ITU-R BS.1770-4 / EBU R128 loudness: momentary (400 ms), short-term (3 s), gated integrated,
// and true peak via 4x oversampling.
class LoudnessMeter {
public:
    LoudnessMeter();
    void process(const float* L, const float* R, int n);
    void reset();
    float momentary() const { return momentary_; }
    float shortTerm() const { return shortTerm_; }
    float integrated() const;
    float truePeakDb() const { return gainToDb(truePeak_); }
    void resetTruePeak() { truePeak_ = 0.f; }
private:
    Biquad k1_[2], k2_[2];
    double blockSum_ = 0.0; int blockCount_ = 0;
    float blocks_[30] = {0}; int blockIdx_ = 0; int blocksFilled_ = 0;
    float momentary_ = -120.f, shortTerm_ = -120.f;
    // histogram of 400 ms gating blocks (0.1 LU bins from -70 to +10 LUFS) for integrated loudness
    static constexpr int kBins = 800;
    double histE_[kBins] = {0}; uint32_t histN_[kBins] = {0};
    float tpHist_[2][12] = {{0}}; int tpPos_ = 0;
    float tpTaps_[48];
    float truePeak_ = 0.f;
};

}  // namespace nigun
