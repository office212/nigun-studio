// Insert effects, send buses, mastering chain and metering. All buffers are allocated in the
// constructors; process() is real-time safe.
#pragma once
#include <vector>
#include "Common.h"
#include "Waveguide.h"

namespace nigun {

// Four-band EQ. Settings glide to a new value in about 10 ms (gain, frequency and Q move together,
// the filters are re-computed every 32 samples while they move): a dragged knob does not step.
class Eq4 {
public:
    void update(float lf, float lg, float m1f, float m1g, float m1q, float m2f, float m2g, float m2q, float hf, float hg);
    void process(float* L, float* R, int n);
    void reset();
    // Combined magnitude response (dB) of the current settings, for the touch EQ graph.
    float responseDb(float f) const;
private:
    void compute();
    void glide();
    Biquad b_[4][2];
    float cur_[10] = {0}, tgt_[10] = {0};
    bool primed_ = false, moving_ = false;
};

class Compressor {
public:
    void process(float* L, float* R, int n, float threshDb, float ratio, float attackMs, float releaseMs, float makeupDb);
    float gainReductionDb() const { return grDb_; }
    void reset() { env_ = 0.f; grDb_ = 0.f; primed_ = false; }   // (settings snap at the next call)
private:
    float env_ = 0.f;   // detector level in dB above threshold domain
    float grDb_ = 0.f;
    Smoother makeup_;
    bool primed_ = false;
};

// 4x oversampling for the waveshapers: Kaiser-windowed sinc FIRs (97 taps at 192 kHz, pass band to
// 20 kHz, stop band from 28 kHz at about -65 dB), polyphase interpolation up, decimation down.
// Latency exactly 24 samples at 48 kHz (the dry path of a wet/dry mix is delayed to match).
class Oversampler4 {
public:
    static constexpr int F = 4, TP = 24, N = F * TP + 1, kLatency = TP;
    Oversampler4();
    void up(float x, float* out4);
    float down(const float* in4);
    void reset();
private:
    float h_[N];
    float ux_[2 * (TP + 1)] = {0}; int up_ = 0;
    float dx_[2 * N] = {0}; int dp_ = 0;
};

// Overdrive / distortion: tanh waveshaper with a bias (even harmonics), run 4x oversampled so its
// harmonics above 24 kHz do not fold back as inharmonic aliases; tone low-pass; drive and mix glide.
class Distortion {
public:
    void process(float* L, float* R, int n, float drive, float tone, float mix);
private:
    Oversampler4 os_[2];
    float lpL_ = 0, lpR_ = 0;
    float dcxL_ = 0, dcyL_ = 0, dcxR_ = 0, dcyR_ = 0;
    float dry_[2][32] = {{0}}; int dp_ = 0;
    Smoother drive_, mix_;
    bool primed_ = false;
};

// Tape-like asymmetric soft clipper, 4x oversampled; drive and mix glide.
class Saturation {
public:
    void process(float* L, float* R, int n, float drive, float mix);
private:
    Oversampler4 os_[2];
    float dcxL_ = 0, dcyL_ = 0, dcxR_ = 0, dcyR_ = 0;
    float dry_[2][32] = {{0}}; int dp_ = 0;
    Smoother drive_, mix_;
    bool primed_ = false;
};

class FilterFx {
public:
    void process(float* L, float* R, int n, int type, float cutoff, float reso);
    void reset() { l_.reset(); r_.reset(); sm_.reset(-1.f); }
private:
    Svf l_, r_;
    Smoother sm_;
};

// Two-voice stereo chorus; cubic interpolation of the modulated reads, depth and mix glide.
class Chorus {
public:
    Chorus();
    void process(float* L, float* R, int n, float rate, float depth, float mix);
private:
    std::vector<float> bl_, br_;
    int w_ = 0;
    float ph_ = 0.f;
    Smoother depth_, mix_;
    bool primed_ = false;
};

// Tempo delay (stereo or ping-pong). The repeats are filtered in the loop (high-pass 120 Hz, low-pass
// 6.5 kHz: each repeat a little thinner and darker, never a build-up of mud), a time change glides
// (tape-like, no zipper), mix and feedback glide.
class Delay {
public:
    explicit Delay(float maxSeconds = 2.5f);
    void process(float* L, float* R, int n, float seconds, float feedback, float mix, bool pingPong, bool wetOnly = false);
    void clear();
private:
    std::vector<float> bl_, br_;
    int w_ = 0;
    Smoother time_, fb_, mix_;
    float lpL_ = 0, lpR_ = 0, hpL_ = 0, hpR_ = 0;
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
    Smoother mix_;
    bool primed_ = false;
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
    Smoother mix_;
    bool mixPrimed_ = false;
    Biquad inHp_;            // keeps the bass out of the tail (a reverb that does not muddy the mix)
};

// True-peak lookahead limiter. The input is band-limited to 20 kHz first (an 8th-order low-pass:
// content between 20 and 24 kHz is inaudible, and it is what makes peaks between samples
// unpredictable); the gain each sample needs is then taken from an 8x oversampled estimate of the
// signal (24 taps per phase, aimed 0.1 dB under the ceiling), so peaks between samples stay under it
// too: the ceiling is in dBTP (engine test limiter_true_peak_never_over_ceiling checks it against a
// 16x reference). The needed gain is held at its minimum over the 3 ms
// lookahead window and then averaged over the same window: the gain reaches every peak's need
// exactly when the delayed peak passes (a guarantee, not an approximation), in a smooth 3 ms ramp.
// Release is program-dependent: 60 ms after isolated peaks, up to 300 ms while it is working hard
// continuously, so dense mixes are held down without pumping.
class Limiter {
public:
    Limiter();
    void process(float* L, float* R, int n, float ceilingDb, float inputGainDb);
    float gainReductionDb() const { return grDb_; }
    /** Gain reduction averaged over the last block (dB), for headroom measurements. */
    float meanGainReductionDb() const { return meanGrDb_; }
    static constexpr int kLook = 144;  // 3 ms lookahead (the audio is delayed 155 samples: 143 + the detector's 12)
    /** Live playing (round 6): 1 ms (48 samples; the audio is delayed 59 samples instead of 155). Same
     *  guarantee (nothing over the ceiling), a 1 ms gain ramp instead of 3 ms. Exports keep kLook. */
    static constexpr int kLiveLook = 48;
    /** Window length in samples (16..kLook); a change resets the limiter's state. */
    void setLookahead(int samples);
    int lookahead() const { return look_; }
    /** Samples the limiter delays the audio by. */
    int delaySamples() const { return look_ - 1 + kTaps / 2; }
    static constexpr int kOs = 8;      // detector oversampling
    static constexpr int kTaps = 24;   // per phase of the interpolator
private:
    float dl_[kLook + kTaps] = {0}, dr_[kLook + kTaps] = {0};
    int pos_ = 0;
    float hist_[2][2 * kTaps] = {{0}};   // newest first, doubled so reads are contiguous
    Biquad band_[2][4];                // 8th-order Butterworth low-pass at 20 kHz in front of everything
    float taps_[kOs][kTaps];             // per phase
    int hpos_ = 0;
    // sliding minimum (monotonic queue of window positions) and the moving average of it
    int64_t dqT_[kLook + 1] = {0}; float dqV_[kLook + 1] = {0}; int dqHead_ = 0, dqTail_ = 0;
    float hold_[kLook] = {0};
    double holdSum_ = kLook;
    int64_t t_ = 0;
    int look_ = kLook;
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
