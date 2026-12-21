// The song renderer: transport, sample-accurate event scheduling, instruments, insert effects,
// mixer, send buses and master chain. The same class drives real-time playback (Engine) and
// offline export, so what you export is exactly what you hear.
#pragma once
#include <memory>
#include "Arranger.h"
#include "Common.h"
#include "Convolver.h"
#include "Effects.h"
#include "Instrument.h"
#include "Song.h"

namespace nigun {

struct ParamStore {
    std::atomic<float> track[kMaxTracks][TP_COUNT];
    std::atomic<float> master[MP_COUNT];
    ParamStore();
    void copyFrom(const ParamStore& o);
};

struct SamplePool {
    std::atomic<SampleBuffer*> slot[kMaxSamples];
    SamplePool() { for (auto& s : slot) s.store(nullptr); }
};

struct LiveEvent {
    // Trill: value = interval in semitones (fractional for quarter tones), 0 = off.
    // Vibrato: value = depth in semitones, 0 = off. Slide: value = glide seconds, 0 = off.
    // Tune: track = pitch class (0..11), value = cents from equal temperament: the player retuned that pitch
    // class while playing (quarter-tone buttons, the 24-tone keyboard). It applies at once, ahead of the song
    // commit that carries the same tuning, and gives way to the song when the song has caught up.
    // track = 255: forget every such retuning.
    enum Type : uint8_t { NoteOn, NoteOff, Bend, Expression, Mod, Sustain, AllOff, Trill, Vibrato, Slide, Tune };
    uint8_t type;
    uint8_t track;
    uint8_t note;
    float value;
};

struct RecordedEvent {
    int64_t tick;
    uint8_t track, note, on;
    float velocity;
};

struct TrackMeters {
    std::atomic<float> peakL{0.f}, peakR{0.f};
    std::atomic<float> gr{0.f};
};

struct MasterMeters {
    std::atomic<float> peakL{0.f}, peakR{0.f};
    std::atomic<float> momentary{-120.f}, shortTerm{-120.f}, integrated{-120.f}, truePeak{-120.f};
    std::atomic<float> limiterGr{0.f};
};

class TrackState {
public:
    TrackState();
    Instrument inst;
    Eq4 eq;
    Compressor comp;
    Distortion dist;
    Saturation sat;
    FilterFx filter;
    Rotary rotary;
    Chorus chorus;
    Delay delay;
    Reverb reverb;
    Smoother volL, volR;
    Smoother sendA, sendB;   // send levels glide like the fader: a knob move or an automation step never clicks
    size_t cursor = 0;
    float bend = 0.f, expr = 1.f, mod = 0.f;
    float p[TP_COUNT];   // per-slice parameter copy (atomics + automation)
    bool dirtyCursor = true;
    bool wasActive = false;
    int silentSlices = 0;
    bool sustain = false;
    bool primed = false;
    // live ornaments, advanced on the audio thread
    float trill = 0.f, trillPh = 0.f, trillSm = 0.f;
    float vibrato = 0.f, vibPh = 0.f;
    float slide = 0.f;
    void applyLiveOverrides() {
        if (slide > 0.f) { p[TP_GLIDE] = slide; p[TP_MONO] = 1.f; }
    }
};

class Renderer {
public:
    Renderer(ParamStore* params, SamplePool* pool, bool realtime);
    ~Renderer();

    void setSong(const Song* song);              // caller guarantees lifetime
    const Song* song() const { return song_; }
    // Real-time safe. `input` may be null; it is mono at 48 kHz.
    void process(float* outL, float* outR, int frames, const float* input = nullptr);

    // transport (call from the audio thread, or before rendering offline)
    void play(double fromTick, int countInBars);
    void stop();
    void seek(double tick);
    bool playing() const { return playing_; }
    double positionTick() const { return tick_; }
    void setLoop(bool on, int64_t start, int64_t end) { loopOn_ = on; loopStart_ = start; loopEnd_ = end; }
    void setMetronomeEnabled(bool on) { metronomeAllowed_ = on; }   // false for offline export
    void setSolo(int slot) { soloSlot_ = slot; }                     // stem export: -1 = full mix
    void setMasterEnabled(bool on) { masterChain_ = on; }

    void handleLive(const LiveEvent& e);
    bool ensureTrack(int slot);                   // allocate state for a slot (NOT real-time safe)
    void resetAll();                              // clears voices, effect tails, meters

    // Recording hooks (realtime engine only)
    void setMidiRecording(bool on) { recordMidi_ = on; }
    void setLatencyCompFrames(float frames) { latencyFrames_ = frames; }
    Spsc<RecordedEvent, 32768>& recordedEvents() { return recEvents_; }
    // Audio capture: frames of input taken once the transport passes recordStartTick.
    void armAudioCapture(double startTick, Spsc<float, (1 << 21)>* ring) { captureStart_ = startTick; captureRing_ = ring; captureOn_ = ring != nullptr; captured_ = 0; }
    int64_t capturedFrames() const { return captured_; }
    bool captureStarted() const { return captureBegan_; }

    TrackMeters trackMeters[kMaxTracks];
    MasterMeters masterMeters;
    float eqResponseDb(int slot, float freq);     // UI helper (reads filter coefficients; approximate thread safety is fine)
    // Spectrum feed (post-limiter mono) for the analyser.
    static constexpr int kScopeSize = 8192;
    float scope[kScopeSize];
    std::atomic<uint32_t> scopeWrite{0};
    int activeVoiceCount() const;
    // The instrument of a slot (tests and statistics; read-only use from other threads is approximate).
    const Instrument* instrument(int slot) const {
        TrackState* ts = (slot >= 0 && slot < kMaxTracks) ? trackPtr_[slot].load(std::memory_order_acquire) : nullptr;
        return ts ? &ts->inst : nullptr;
    }
    // Voice-stealing statistics summed over all tracks: steals, steals in an attack, hard steals, stand-in notes.
    void voiceStats(uint32_t out[4]) const;
    Arranger& arranger() { return arranger_; }
    // the tuning the instruments play with: a modulation's (until the project catches up), else the song's
    const float* currentTuning() const {
        const float* o = arranger_.tuningOverride();
        const float* base = o ? o : (song_ ? song_->tuningCents : nullptr);
        if (!liveTuneMask_) return base;
        for (int i = 0; i < 12; ++i) tuneBuf_[i] = (liveTuneMask_ >> i) & 1 ? liveTune_[i] : (base ? base[i] : 0.f);
        return tuneBuf_;
    }
    double samplesPerTick() const;

private:
    // pitch classes the player retuned live (LiveEvent::Tune) until the song's tuning catches up
    float liveTune_[12] = {0};
    uint16_t liveTuneMask_ = 0;
    mutable float tuneBuf_[12] = {0};
    struct Segment { int frame0, frames; double tick0, tick1; bool wrapAfter; double incl0; };  // incl0: lowest event tick that belongs here
    void renderSlice(float* outL, float* outR, int n, const float* input);
    void renderTrack(TrackState& ts, const TrackData* td, const Segment* segs, int nseg, float* L, float* R, int n,
                     const BandEvent* bev = nullptr, int nbev = 0);
    void recordBand(const Segment* segs, int nseg, double spt);
    void renderRegions(TrackState& ts, const TrackData& td, const Segment& seg, float* L, float* R);
    void metronome(const Segment* segs, int nseg, float* L, float* R);
    void relocateCursors(double tick);
    void reverbBus(int n);
    void outputProfile(int n);

    ParamStore* params_;
    SamplePool* pool_;
    bool realtime_;
    const Song* song_ = nullptr;
    std::unique_ptr<TrackState> tracks_[kMaxTracks];
    std::atomic<TrackState*> trackPtr_[kMaxTracks];
    // transport
    bool playing_ = false;
    double tick_ = 0.0;
    double incl_ = 0.0;   // inclusive lower event bound carried across slices (loop wraps)
    double countInEnd_ = -1e18;
    bool loopOn_ = false; int64_t loopStart_ = 0, loopEnd_ = 0;
    bool metronomeAllowed_ = true;
    int soloSlot_ = -1;
    bool masterChain_ = true;
    // metronome synth
    float clickPh_ = 0.f, clickEnv_ = 0.f, clickFreq_ = 1000.f;
    // buses and master
    Reverb busA_;            // the classic algorithmic space (and the fallback while a measured one loads)
    Convolver conv_;         // measured / generated spaces
    std::vector<float> preMem_;
    DelayBuf pre_;
    Smoother preSm_;
    Biquad convHp_, damp_[2];
    float dampFor_ = -100.f;
    int busAMode_ = -1;      // space now sounding (0 classic, >0 convolution)
    float busAFade_ = 1.f;   // de-click ramp around a space change (output)
    float busAInFade_ = 1.f; // and of the input of a reverb that was cleared
    float cIn_[kMaxBlock], cL_[kMaxBlock], cR_[kMaxBlock];
    Delay busB_;
    // output profile (0 headphones/external, 1 phone speaker), cross-faded
    float profPos_ = 0.f;
    Biquad spkHp_[2][2], spkSideHp_, spkPres_[2];
    bool profPrimed_ = false;
    Eq4 masterEq_;
    Compressor masterComp_;
    Saturation masterSat_;
    Limiter limiter_;
    LoudnessMeter loudness_;
    Smoother masterVol_;
    bool masterPrimed_ = false;
    float mixL_[kMaxBlock], mixR_[kMaxBlock], aL_[kMaxBlock], aR_[kMaxBlock], bL_[kMaxBlock], bR_[kMaxBlock];
    float tL_[kMaxBlock], tR_[kMaxBlock];
    float mp_[MP_COUNT];
    // recording
    bool recordMidi_ = false;
    float latencyFrames_ = 0.f;
    Spsc<RecordedEvent, 32768> recEvents_;
    bool captureOn_ = false, captureBegan_ = false;
    double captureStart_ = 0.0;
    Spsc<float, (1 << 21)>* captureRing_ = nullptr;
    int64_t captured_ = 0;
    // arranger band (real-time only)
    Arranger arranger_;
};

}  // namespace nigun
