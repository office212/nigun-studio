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
    // voice management (all kinds)
    int fadeLeft = 0, fadeTotal = 0;     // fade-out in progress (stolen voice, legato hand-over): ends at 0
    float level = 0.f;                   // recent output level (voice stealing takes the quietest)
    // multisample (KIND_SAMPLED, and sampled hits of a drum kit). Two layers play together inside a
    // velocity crossfade; a voice holds a reference on its SampleSet (msSet) while it plays.
    const SampleSet* msSet = nullptr;
    int msSetId = 0;
    const SampleData* ms = nullptr;
    const SampleData* ms2 = nullptr;
    double msPos = 0.0, msPos2 = 0.0;
    float msRootLog = 0.f, msRootLog2 = 0.f;   // log2 of the frequency each layer plays at its own rate
    float msRate = 1.f, msRate2 = 1.f;         // file rate / engine rate
    float msFixedInc = 1.f, msFixedInc2 = 1.f; // fixed-pitch layers (drums, noises): playback increment
    float msGainL = 0.f, msGainR = 0.f, ms2GainL = 0.f, ms2GainR = 0.f;   // zone gain x velocity x crossfade x pan
    float msEnv = 1.f, msEnvCoef = 1.f;  // extra exponential decay (short drum settings, chokes)
    float msTilt = 0.f, msTiltL = 0.f, msTiltR = 0.f;   // per-note tone variation (tilt around 2.5 kHz)
    // round 7: the touch's tone (melodic packs): a shelf above a pivot that follows the note, its gain
    // from the velocity (soft = darker) and the stroke's own variation (y = x + k (x - lowpass(x)))
    float msDynK = 0.f, msDynC = 0.f, msDynL = 0.f, msDynR = 0.f;
    float msFadeIn = 1.f, msFadeInInc = 0.f;            // equal-power fade-in (legato hand-over, fallback upgrade)
    float msGlide = 0.f;                 // glide time of a legato transition (s); 0 = the track's GLIDE
    int16_t msStream = -1, msStream2 = -1;   // prefetch registry slots (mapped samples)
    int8_t msChoke = -1;
    uint8_t msVel127 = 0;
    bool msOneShot = false, msFixed = false, msUndamped = false, msFallback = false;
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
    // p (optional) lets the pedal play the pack's pedal noises and the release samples of the notes it lets go.
    void setSustain(bool on, const float* p = nullptr);
    void releaseAll(bool sequencedOnly);
    void killAll();
    void render(float* L, float* R, int n, const float* p, const SampleBuffer* smp, float bend, float expr, float mod);
    // Voices sounding after the last render() (or note-on since): cheap, for meters and the quiet check.
    int activeVoices() const { return activeCount_; }
    int countVoices() const;   // exact, walks every voice
    /** Cents per pitch class, copied from the song on the audio thread (no allocation). */
    void setTuning(const float* cents12) { for (int i = 0; i < 12; ++i) tuning_[i] = cents12 ? cents12[i] : 0.f; }
    /** Fractional MIDI pitch of a note after tuning (when the track's TUNED switch is on). */
    float tunedPitch(int note, const float* p) const { return p[TP_TUNED] > 0.5f ? (float)note + tuning_[note % 12] * 0.01f : (float)note; }

    struct Stats {
        uint32_t steals = 0;         // voices faded out to make room (6 ms equal-power fade)
        uint32_t attackSteals = 0;   // of which still in their first 50 ms (only when nothing else could go)
        uint32_t hardSteals = 0;     // no slot even for a fade: a fading voice was cut short
        uint32_t fallbackNotes = 0;  // notes played by the stand-in while their pack was loading
        uint32_t upgrades = 0;       // held stand-in notes handed over to the recording once it loaded
        uint32_t legatoTransitions = 0, releaseSamples = 0;
    };
    const Stats& stats() const { return stats_; }
    void resetStats() { stats_ = Stats(); }

private:
    Voice* allocVoice(int kind);
    Voice* pickVictim(int limit);
    void beginFade(Voice& v, float seconds);
    void endVoice(Voice& v);
    void dropSampled(Voice& v);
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
    enum StartMode { START_ATTACK = 0, START_LEGATO = 1, START_AUX = 2 };
    void renderSampled(Voice& v, float* L, float* R, int n, const float* p, float bend);
    void renderFallback(Voice& v, float* L, float* R, int n, const float* p, float bend);
    float sampledPitch(Voice& v, const float* p, float bend, int m);
    bool startSampled(Voice& v, const SampleSet& set, const ZonePick* picks, int npicks, int note, float vel, const float* p,
                      bool drum, float pan, StartMode mode);
    void startFallback(Voice& v, int sid, int note, float vel, const float* p);
    int lookupKey(int note, const float* p) const;
    void releaseSampled(Voice& v, const float* p);
    void triggerAux(const SampleSet& set, int sid, int note, float vel, uint8_t trigger, float heldSeconds, bool live, const float* p);
    // legato and the stand-in's upgrade: a new voice takes over from `from` (crossfade xf seconds, glide seconds)
    Voice* handOver(Voice& from, int note, float vel, const float* p, float xf, float glide, bool legatoStart);
    void monoSampledOn(int note, float vel, bool live, const float* p, const SampleBuffer* smp, const TrackData* td);
    void chokeGroup(int group, const Voice* except);
    void sympathetic(float* L, float* R, int n, const float* p, const SampleSet* set);

    Voice voices_[kMaxVoices];
    float* ksPool_ = nullptr;
    float* wgPool_ = nullptr;
    uint32_t ageCounter_ = 0;
    bool sustain_ = false;
    int monoStack_[16]; int monoCount_ = 0;
    int monoVoice_ = 0;                  // the voice of a mono track (sampled legato hands it over)
    Rng rng_{12345};
    float tuning_[12] = {0};
    float tmpL_[kMaxBlock], tmpR_[kMaxBlock];
    float fadeL_[kMaxBlock], fadeR_[kMaxBlock];   // a fading voice renders here first
    uint8_t lastRr_[128];                // last round robin per key (no immediate repeats)
    Stats stats_;
    bool fallbackActive_ = false;
    int activeCount_ = 0;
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
    // sympathetic strings (sampled pianos): one comb resonator per open string, A1..G#5
    static constexpr int kResoStrings = 48, kResoFirst = 33, kResoLen = 1024;
    float* resoBuf_ = nullptr;
    int resoW_ = 0;
    float resoLp_[kResoStrings] = {0}, resoSend_[kResoStrings] = {0}, resoG_[kResoStrings] = {0};
    float resoEnergy_ = 0.f;
    bool resoQuiet_[kResoStrings];       // string silent and its delay line cleared
    int resoQuietCount_ = kResoStrings;
};

}  // namespace nigun
