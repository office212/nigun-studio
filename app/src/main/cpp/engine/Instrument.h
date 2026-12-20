// Polyphonic instrument for one track. One voice architecture with several synthesis engines:
// virtual analog, FM, Karplus-Strong plucked string, drawbar organ, modal piano, formant choir,
// drum synthesis and a sampler. All memory is owned by the object; render() never allocates.
#pragma once
#include "Common.h"
#include "Drums.h"
#include "SampleSet.h"
#include "Song.h"
#include "Waveguide.h"

namespace nigun {

constexpr int kKsMax = 4096;
constexpr int kWgAux = 2048;         // three auxiliary waveguide lines per voice (courses, sympathetic strings)
constexpr int kPianoPartials = 28;   // per string, two strings per note

struct Voice {
    bool active = false, live = false, held = false, sustained = false;
    int note = 60;
    float vel = 1.f;
    uint32_t age = 0;
    int kind = 0;
    float logFreq = 0.f, logTarget = 0.f;   // log2(Hz)
    Adsr amp, flt;
    float lfoPh = 0.f, lfoSh = 0.f, time = 0.f;
    Svf fL, fR;
    int coefCount = 0;
    Osc o1[7], o2[7], sub;
    Rng rng;
    // FM
    float cPh = 0, mPh = 0, tPh = 0, mEnv = 0, mCoef = 0, tEnv = 0, tCoef = 0, fb = 0;
    // pluck
    float* ks = nullptr; int ksLen = 0, ksW = 0; float ksLp = 0, ksApX = 0, ksApY = 0, ksAp = 0, ksGain = 0, ksDamp = 0;
    Biquad body1, body2;
    // organ
    float org[9] = {0}; float perc = 0;
    // piano: rotating phasors
    int nPart = 0;
    float pRe[2 * kPianoPartials], pIm[2 * kPianoPartials], pC[2 * kPianoPartials], pS[2 * kPianoPartials],
          pD[2 * kPianoPartials], pDr[2 * kPianoPartials];
    float pW[2 * kPianoPartials];        // base angular step of each partial (bend rescales it)
    float pBase = 440.f, pRatio = 1.f;
    float hammer = 0; Svf hammerF; float pianoPanL = 0.7f, pianoPanR = 0.7f;
    // formant
    Biquad fmt[3][2];
    float fmtGain[3] = {1, 0.5f, 0.1f};
    // sampler
    double sPos = 0, sRate = 1; int64_t sStart = 0, sEnd = 0; bool sLoop = false;
    // multisample (KIND_SAMPLED, and sampled hits of a drum kit)
    const SampleData* ms = nullptr;
    double msPos = 0.0;
    float msRootLog = 0.f;               // log2 of the frequency the sample plays at its own rate
    float msRate = 1.f;                  // file rate / engine rate
    float msFixedInc = 1.f;              // drums: fixed playback increment (no pitch tracking)
    float msGainL = 0.f, msGainR = 0.f;  // zone gain x velocity layer x pan
    float msEnv = 1.f, msEnvCoef = 1.f;  // extra exponential decay (short drum settings, chokes)
    int8_t msChoke = -1;
    bool msOneShot = false, msFixed = false, msUndamped = false;
    // drums
    DrumVoice drum;
    // ---- physical models (bowed, reed, flute, brass, hammered, lute; pluck uses dl[0] over ks)
    DelayBuf dl[4];
    float dlLen[4] = {0, 0, 0, 0};       // current delay of each line (samples), slewed per sample
    float dlGain[4] = {0, 0, 0, 0};      // loop gain per line
    float dlDet[4] = {1, 1, 1, 1};       // frequency ratio of each line to the note (course detune, octave strings)
    OnePole lp[4];                       // loop filters
    DcBlock dc[2];
    Biquad body[4]; float bodyG[4] = {0, 0, 0, 0}; float bodyDry = 1.f;
    Biquad lip;                          // brass lip resonator / reed formant
    OnePole tone;                        // post filter (darkness)
    int variant = 0;                     // model variant (body type, reed type, lute type ...)
    int strings = 1;                     // active strings in a course
    float z1 = 0, z2 = 0, z3 = 0, z4 = 0; // small per-model states
    float excCount = 0;                  // samples left of an excitation (mallet contact, pick)
    float excLen = 1, excAmp = 0;
    float tailE = 0;                     // output energy follower, frees voices whose tail has died away
    float scoop = 0;                     // attack pitch scoop in semitones, decays to zero
    float chiff = 0; Svf chiffF;         // attack noise (pipe chiff, flute chiff, reed onset)
    float ph[12] = {0}, rankEnv[12] = {0}, rankDet[12] = {0};
    float vibPh = 0;
    float relMute = 0.985f;              // loop gain factor applied when the note is released
    bool undamped = false;               // strings ring on after note-off (santur)
    // ---- articulation of the plucked, hammered, bowed and blown models (PhysicalModels.cpp)
    float excG[4] = {0, 0, 0, 0};        // share of the stroke each line receives (course strings, polarizations)
    float excOff[4] = {0, 0, 0, 0};      // when the stroke reaches each line (samples): course flam, micro timing
    float pickD = 0.f;                   // pluck position: the reflected half of the stroke arrives this much later
    float riseLen = 1.f;                 // stroke rise time (samples): plectrum hardness
    float contact = 0.f, contactG = 1.f, contactF = 1.f; // plectrum/mallet contact on a ringing string: samples left, gain now, gain reached
    float damp = 1.f, dampTarget = 1.f;  // loop gain factor per pass (a damping finger lowers it after note-off)
    float noteT = 0.f;                   // seconds since the last articulation (stroke, bow change, legato step)
    float prevTarget = 0.f;              // logTarget seen by the last block (detects legato steps)
    float slideFrom = 0.f, slideT = 1.f, slideLen = 0.f;   // S-shaped slide between legato notes
    float panL = 1.f, panR = 1.f;        // per-voice position (qanun and santur courses spread left to right)
    float vibDrift = 0.f, vibDepth = 1.f; // vibrato rate and depth wander (no two cycles alike)
    float breath = 0.f;                  // breath noise envelope of the flutes (outlasts the tone)
    float bowC = 1.f;                    // bow contact (the bow lifts off at note-off and the string rings free)
    float relNoise = 0.f;                // finger damping noise after note-off
    float puff = 0.f;                    // legato articulation transient (flutes, reeds)
    int lines = 0;                       // waveguide lines in use
};

class Instrument {
public:
    Instrument();
    ~Instrument();
    Instrument(const Instrument&) = delete;
    Instrument& operator=(const Instrument&) = delete;

    void noteOn(int note, float vel, bool live, const float* p, const SampleBuffer* smp, const TrackData* td);
    void noteOff(int note, bool live, const float* p);
    void setSustain(bool on);
    void releaseAll(bool sequencedOnly);
    void killAll();
    void render(float* L, float* R, int n, const float* p, const SampleBuffer* smp, float bend, float expr, float mod);
    int activeVoices() const;
    /** Cents per pitch class, copied from the song on the audio thread (no allocation). */
    void setTuning(const float* cents12) { for (int i = 0; i < 12; ++i) tuning_[i] = cents12 ? cents12[i] : 0.f; }
    /** Fractional MIDI pitch of a note after tuning (when the track's TUNED switch is on). */
    float tunedPitch(int note, const float* p) const { return p[TP_TUNED] > 0.5f ? (float)note + tuning_[note % 12] * 0.01f : (float)note; }

private:
    Voice* allocVoice(int note);
    void startVoice(Voice& v, int note, float vel, bool live, const float* p, const SampleBuffer* smp,
                    const TrackData* td, bool retrigger);
    void renderVoice(Voice& v, float* L, float* R, int n, const float* p, const SampleBuffer* smp, float bend, float mod);
    // physical and specialised models (PhysicalModels.cpp)
    void startModel(Voice& v, int note, float vel, const float* p, float f0, bool wasActive);
    void renderModel(Voice& v, float* L, float* R, int n, const float* p, float bend, float mod);
    void releaseModel(Voice& v);
    // shared body, sympathetic strings and radiation of the string models (PhysicalModels.cpp)
    void modelPost(float* L, float* R, int n, const float* p);
    // multisample voices (KIND_SAMPLED and sampled drum hits)
    void renderSampled(Voice& v, float* L, float* R, int n, const float* p, float bend);
    bool startSampled(Voice& v, const SampleSet& set, const SampleZone& z, int note, float vel, const float* p, bool drum, float pan);
    void chokeGroup(int group, const Voice* except);

    Voice voices_[kMaxVoices];
    float* ksPool_ = nullptr;
    float* wgPool_ = nullptr;
    uint32_t ageCounter_ = 0;
    bool sustain_ = false;
    int monoStack_[16]; int monoCount_ = 0;
    Rng rng_{12345};
    float tuning_[12] = {0};
    float tmpL_[kMaxBlock], tmpR_[kMaxBlock];
    uint8_t rr_[128] = {0};              // round-robin counter per key
    // hand percussion: which hand played each instrument's last stroke and when (samples), so fast
    // passages alternate hands (Drums.h drumHandFamily)
    int64_t drumClock_ = 0;
    int64_t handLast_[8] = {0, 0, 0, 0, 0, 0, 0, 0};
    int8_t handPrev_[8] = {-1, -1, -1, -1, -1, -1, -1, -1};
    int pickHand(int note, const DrumSpec& spec);
    // a small room around multisampled instruments: a few early reflections (decorrelates mono samples)
    static constexpr int kErSize = 2048;
    float erBuf_[kErSize] = {0};
    int erW_ = 0;
    float erLp_ = 0.f;
    bool erActive_ = false;
    ModelPost post_;                     // the instrument body and its open strings, shared by all voices
};

}  // namespace nigun
