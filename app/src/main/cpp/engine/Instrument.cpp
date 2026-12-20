#include "Instrument.h"

namespace nigun {

namespace {
inline float expMap(float x, float lo, float hi) { return lo * std::pow(hi / lo, clampf(x, 0.f, 1.f)); }
const float kOrganRatios[9] = {0.5f, 1.5f, 1.f, 2.f, 3.f, 4.f, 5.f, 6.f, 8.f};
const float kFmRatios[16] = {0.5f, 1.f, 1.5f, 2.f, 2.5f, 3.f, 3.5f, 4.f, 5.f, 6.f, 7.f, 8.f, 9.f, 11.f, 14.f, 16.f};
// Vowel formants (Hz) and relative gains: a e i o u
const float kVowelF[5][3] = {{800, 1150, 2900}, {400, 1600, 2700}, {350, 1700, 2700}, {450, 800, 2830}, {325, 700, 2530}};
const float kVowelG[5][3] = {{1.f, 0.5f, 0.025f}, {1.f, 0.2f, 0.1f}, {1.f, 0.1f, 0.1f}, {1.f, 0.3f, 0.01f}, {1.f, 0.15f, 0.01f}};
constexpr int kControl = 16;

inline float hermite(const float* d, int64_t n, double pos) {
    int64_t i = (int64_t)pos;
    float f = (float)(pos - (double)i);
    auto at = [&](int64_t k) { return (k < 0 || k >= n) ? 0.f : d[k]; };
    float xm1 = at(i - 1), x0 = at(i), x1 = at(i + 1), x2 = at(i + 2);
    float c = (x1 - xm1) * 0.5f;
    float v = x0 - x1;
    float w = c + v;
    float a = w + v + (x2 - x0) * 0.5f;
    float b = w + a;
    return ((a * f - b) * f + c) * f + x0;
}
}  // namespace

Instrument::Instrument() {
    ksPool_ = new float[(size_t)kMaxVoices * kKsMax]();
    wgPool_ = new float[(size_t)kMaxVoices * 3 * kWgAux]();
    for (int i = 0; i < kMaxVoices; ++i) {
        Voice& v = voices_[i];
        v.ks = ksPool_ + (size_t)i * kKsMax;
        v.dl[0].init(v.ks, kKsMax);
        for (int k = 0; k < 3; ++k) v.dl[k + 1].init(wgPool_ + ((size_t)i * 3 + k) * kWgAux, kWgAux);
    }
    (void)pipeTables();   // build the organ pipe tables here, never on the audio thread
    (void)SampleSetBank::instance();   // likewise the sample bank singleton
}

Instrument::~Instrument() { delete[] ksPool_; delete[] wgPool_; }

int Instrument::activeVoices() const {
    int c = 0;
    for (auto& v : voices_) c += v.active ? 1 : 0;
    return c;
}

Voice* Instrument::allocVoice(int note) {
    Voice* best = nullptr;
    for (auto& v : voices_) if (!v.active) return &v;
    // steal: prefer the oldest voice already in release, then the oldest overall
    for (auto& v : voices_)
        if (!v.held && (!best || v.age < best->age)) best = &v;
    if (!best) for (auto& v : voices_) if (!best || v.age < best->age) best = &v;
    (void)note;
    return best;
}

void Instrument::noteOn(int note, float vel, bool live, const float* p, const SampleBuffer* smp, const TrackData* td) {
    note = std::max(0, std::min(127, note));
    vel = clampf(vel, 0.f, 1.f);
    const int kind = (int)p[TP_KIND];
    if (kind == KIND_DRUMS) {
        DrumSpec spec;
        makeDrumSpec(note, drumKitFromKnob(p[TP_K1]), (p[TP_K2] - 0.5f) * 24.f, expMap(p[TP_K3], 0.3f, 3.f),
                     p[TP_K4], vel, spec);
        // Sampled hits: a kit with a sample pack plays the recorded strokes it has and synthesises the rest.
        const int sid = (int)(p[TP_SMP_SET] + 0.5f);
        if (sid > 0) {
            SampleSetBank& bank = SampleSetBank::instance();
            if (const SampleSet* set = bank.get(sid)) {
                if (const SampleZone* z = set->find(note, (int)(vel * 127.f + 0.5f), rr_[note]++)) {
                    const int group = z->choke >= 0 ? z->choke : spec.choke;
                    if (group >= 0) chokeGroup(group, nullptr);
                    Voice* v = allocVoice(note);
                    v->note = note; v->vel = vel; v->live = live; v->held = false; v->sustained = false;
                    v->age = ++ageCounter_;
                    v->rng = Rng(rng_.next());
                    if (startSampled(*v, *set, *z, note, vel, p, true, spec.pan)) v->msChoke = (int8_t)group;
                    return;
                }
            } else {
                bank.request(sid);   // synthesised until the pack has loaded
            }
        }
        if (spec.choke >= 0) chokeGroup(spec.choke, nullptr);
        const int hand = pickHand(note, spec);
        Voice* v = allocVoice(note);
        v->kind = KIND_DRUMS; v->note = note; v->vel = vel; v->live = live; v->held = false;
        v->age = ++ageCounter_; v->active = true;
        v->drum.trigger(spec, vel, rng_.next(), hand);
        v->held = v->drum.isHeld();   // rolls and shakes last until their note-off
        return;
    }
    if (p[TP_MONO] > 0.5f) {
        // Monophonic with legato: keep a stack of held notes so releasing returns to the previous one.
        if (monoCount_ < 16) monoStack_[monoCount_++] = note;
        Voice& v = voices_[0];
        bool legato = v.active && v.held && v.kind == kind;
        for (int i = 1; i < kMaxVoices; ++i) if (voices_[i].active) voices_[i].amp.gate(false);
        startVoice(v, note, vel, live, p, smp, td, !legato);
        return;
    }
    Voice* v = nullptr;
    for (auto& x : voices_)  // same key retriggers its own voice (no stacked duplicates)
        if (x.active && x.note == note && x.live == live && x.kind == kind) { v = &x; break; }
    if (!v) v = allocVoice(note);
    startVoice(*v, note, vel, live, p, smp, td, true);
}

// A player alternates hands in fast passages: an edge stroke that follows the same hand's stroke on
// the same instrument within 160 ms is played by the other hand. Doums and slaps keep their own hand.
int Instrument::pickHand(int note, const DrumSpec& spec) {
    const int fam = drumHandFamily(note);
    if (fam < 0) return HAND_NATURAL;
    int hand = spec.naturalHand;
    const bool fast = handPrev_[fam] >= 0 && drumClock_ - handLast_[fam] < (int64_t)(0.16f * kSampleRate);
    if (drumStrokeAlternates(note) && fast && handPrev_[fam] == hand) hand = 1 - hand;
    handPrev_[fam] = (int8_t)hand;
    handLast_[fam] = drumClock_;
    return hand;
}

void Instrument::startVoice(Voice& v, int note, float vel, bool live, const float* p, const SampleBuffer* smp,
                            const TrackData* td, bool retrigger) {
    const int kind = (int)p[TP_KIND];
    const bool wasActive = v.active;
    v.kind = kind; v.note = note; v.vel = vel; v.live = live; v.held = true; v.sustained = false;
    v.age = ++ageCounter_;
    v.logTarget = std::log2(midiToHz(tunedPitch(note, p)));
    if (!wasActive || p[TP_GLIDE] <= 0.001f || (retrigger && !wasActive)) v.logFreq = v.logTarget;
    if (!retrigger && wasActive) return;  // legato: pitch glides, envelopes continue

    v.active = true;
    v.time = 0.f;
    v.rng = Rng(rng_.next());
    if (kind == KIND_PIANO) v.amp.set(0.0015f, 1.f, 1.f, expMap(p[TP_K7], 0.06f, 1.2f));
    else if (kind == KIND_PLUCK || kind == KIND_LUTE || kind == KIND_HAMMERED) v.amp.set(0.001f, 1.f, 1.f, std::max(0.03f, p[TP_AMP_R]));
    else v.amp.set(p[TP_AMP_A], p[TP_AMP_D], p[TP_AMP_S], p[TP_AMP_R]);
    v.flt.set(p[TP_FLT_A], p[TP_FLT_D], p[TP_FLT_S], p[TP_FLT_R]);
    if (!wasActive || v.amp.stage == Adsr::Idle) { v.fL.reset(); v.fR.reset(); v.amp.value = 0.f; v.flt.value = 0.f; }
    v.amp.gate(true);
    v.flt.gate(true);
    v.coefCount = 0;
    if (p[TP_LFO_DELAY] > 0.f || !wasActive) v.lfoPh = 0.f;
    for (int u = 0; u < 7; ++u) {
        if (!wasActive) { v.o1[u].phase = v.rng.uni(); v.o2[u].phase = v.rng.uni(); v.o1[u].tri = v.o2[u].tri = 0.f; }
    }
    const float f0 = midiToHz(tunedPitch(note, p));

    switch (kind) {
        case KIND_FM: {
            v.cPh = v.mPh = v.tPh = 0.f; v.fb = 0.f;
            v.mEnv = 1.f; v.mCoef = std::exp(-4.6f / (expMap(p[TP_K3], 0.02f, 6.f) * kSampleRate));
            v.tEnv = p[TP_K5]; v.tCoef = std::exp(-4.6f / (expMap(p[TP_K6], 0.005f, 0.6f) * kSampleRate));
            break;
        }
        case KIND_ORGAN: {
            for (auto& ph : v.org) ph = v.rng.uni();
            // percussion is single-trigger, as on a tonewheel organ: only when no other key is down
            bool other = false;
            for (auto& o : voices_) if (&o != &v && o.active && o.held && o.kind == KIND_ORGAN) other = true;
            v.perc = other ? 0.f : p[TP_OSC2_LEVEL];
            // each drawbar's busbar contact closes at a slightly different moment: the key click
            for (int b = 0; b < 9; ++b) v.rankDet[b] = v.rng.uni() * 0.004f;
            break;
        }
        case KIND_PIANO: {
            const float hard = clampf(p[TP_K1] * (0.35f + 0.65f * vel), 0.f, 1.f);
            const float B = (0.00004f + p[TP_K3] * 0.0007f) * std::exp2((note - 60) / 24.f);
            float tBase = expMap(p[TP_K2], 0.35f, 2.2f) * 13.f * std::exp2(-(note - 40) / 17.f);
            tBase = clampf(tBase, 0.5f, 28.f);
            const float detCents = 0.2f + 2.f * p[TP_K4];
            float norm = 0.f;
            int n = 0;
            for (int k = 1; k <= kPianoPartials; ++k) {
                float fk = k * f0 * std::sqrt(1.f + B * k * k);
                if (fk > 15000.f) break;
                float amp = std::pow((float)k, -(2.3f - 1.5f * hard)) * (0.25f + std::fabs(std::sin(kPi * k / 7.7f)));
                float tk = tBase / (1.f + 0.0016f * k * k * (f0 / 220.f) + 0.04f * k);
                for (int s = 0; s < 2; ++s) {
                    int idx = 2 * (k - 1) + s;
                    float det = (s == 0 ? -1.f : 1.f) * detCents * (0.6f + 0.4f * v.rng.uni());
                    float w = kTwoPi * fk * std::exp2(det / 1200.f) / kSampleRate;
                    float t = s == 0 ? tk * 0.55f : tk * 1.5f;     // two-stage decay
                    float a = s == 0 ? amp : amp * 0.45f;
                    float d = std::exp(-6.9f / (t * kSampleRate));
                    v.pD[idx] = d;
                    v.pDr[idx] = std::exp(-6.9f / (expMap(p[TP_K7], 0.06f, 1.2f) * kSampleRate / (1.f + 0.15f * k)));
                    v.pW[idx] = w;
                    v.pC[idx] = std::cos(w) * d;
                    v.pS[idx] = std::sin(w) * d;
                    v.pRe[idx] = a; v.pIm[idx] = 0.f;
                    norm += a;
                }
                n = k;
            }
            v.nPart = n;
            v.pBase = f0; v.pRatio = 1.f;
            float sc = 0.9f / std::max(norm, 0.5f) * (0.5f + 1.1f * vel);
            for (int i = 0; i < 2 * n; ++i) v.pRe[i] *= sc;
            v.hammer = p[TP_K5] * vel * 0.6f;
            v.hammerF.reset(); v.hammerF.set(std::min(9000.f, f0 * 5.f), 0.3f);
            float pan = clampf((note - 64) / 40.f * p[TP_K6], -1.f, 1.f);
            v.pianoPanL = std::sqrt(0.5f * (1.f - pan)); v.pianoPanR = std::sqrt(0.5f * (1.f + pan));
            break;
        }
        case KIND_FORMANT:
            for (auto& bank : v.fmt) { bank[0].reset(); bank[1].reset(); }
            break;
        case KIND_SAMPLER: {
            if (!smp || smp->frames < 2) { v.active = false; return; }
            const int64_t frames = smp->frames;
            int64_t start = (int64_t)(clampf(p[TP_K1], 0.f, 1.f) * (float)frames);
            int64_t end = (int64_t)(clampf(p[TP_K2], 0.f, 1.f) * (float)frames);
            if (end <= start + 32) end = std::min(frames, start + 32);
            double rate = 1.0;
            bool pads = p[TP_K5] > 0.5f && td && !td->slices.empty();
            if (pads) {
                int idx = note - 36;
                if (idx < 0 || idx >= (int)td->slices.size()) { v.active = false; return; }
                start = (int64_t)(clampf(td->slices[idx], 0.f, 1.f) * (float)frames);
                end = idx + 1 < (int)td->slices.size() ? (int64_t)(td->slices[idx + 1] * (float)frames) : frames;
                if (end <= start + 32) end = std::min(frames, start + 32);
            } else {
                int root = 24 + (int)std::lround(p[TP_K3] * 72.f);
                rate = std::exp2((tunedPitch(note, p) - root) / 12.0);
            }
            v.sStart = start; v.sEnd = end; v.sPos = (double)start; v.sRate = rate;
            v.sLoop = p[TP_K4] > 0.5f && !pads;
            break;
        }
        case KIND_SAMPLED: {
            const int sid = (int)(p[TP_SMP_SET] + 0.5f);
            SampleSetBank& bank = SampleSetBank::instance();
            const SampleSet* set = bank.get(sid);
            const SampleZone* z = set ? set->find(note, (int)(vel * 127.f + 0.5f), rr_[note]++) : nullptr;
            if (!set) bank.request(sid);
            if (!z || !startSampled(v, *set, *z, note, vel, p, false, 0.f)) { v.active = false; v.held = false; return; }
            break;
        }
        default:
            if (isModelKind(kind)) startModel(v, note, vel, p, f0, wasActive);
            break;
    }
}

void Instrument::chokeGroup(int group, const Voice* except) {
    const float fast = std::exp(-1.f / (0.012f * kSampleRate));
    for (auto& o : voices_) {
        if (!o.active || &o == except) continue;
        if (o.kind == KIND_DRUMS && o.drum.spec.choke == group) o.drum.choke();
        else if (o.kind == KIND_SAMPLED && o.msOneShot && o.msChoke == group) o.msEnvCoef = std::min(o.msEnvCoef, fast);
    }
}

bool Instrument::startSampled(Voice& v, const SampleSet& set, const SampleZone& z, int note, float vel, const float* p,
                              bool drum, float pan) {
    const SampleData& sd = set.samples[z.sample];
    if (sd.frames < 8) return false;
    v.kind = KIND_SAMPLED;
    v.active = true;
    v.time = 0.f;
    v.ms = &sd;
    v.msPos = 0.0;
    v.msRate = sd.rateRatio;
    v.msOneShot = drum || (z.flags & ZONE_ONESHOT);
    v.msUndamped = !drum && (z.flags & ZONE_UNDAMPED);
    v.msFixed = drum;
    v.msChoke = z.choke;
    v.msEnv = 1.f;
    // velocity inside the zone's layer: from the level of the layer below up to this layer's own level
    const int v127 = (int)(vel * 127.f + 0.5f);
    const float span = (float)std::max(1, (int)z.hiVel - (int)z.loVel);
    const float t = clampf((float)(v127 - (int)z.loVel) / span, 0.f, 1.f);
    float g = z.velGainLo + (1.f - z.velGainLo) * t;
    const float vs = clampf(p[TP_VEL_SENS], 0.f, 1.f);
    g = 1.f - vs * (1.f - g);
    // hit-to-hit variation: a little level and pitch scatter, as no two strokes are the same
    const float human = drum ? 0.35f : clampf(p[TP_K4], 0.f, 1.f);
    g *= dbToGain(v.rng.bi() * 0.8f * human);
    const float detune = v.rng.bi() * 3.f * human;   // cents
    g *= z.gain * set.gain;
    float decayTau = z.decay > 0.f ? z.decay : 0.f;
    if (drum) {
        float tune = (p[TP_K2] - 0.5f) * 24.f + (float)(note - z.root) - z.tuneCents * 0.01f + detune * 0.01f;
        v.msFixedInc = sd.rateRatio * std::exp2(tune / 12.f);
        float decayMul = expMap(p[TP_K3], 0.3f, 3.f);
        if (decayMul < 0.9f) decayTau = decayTau > 0.f ? std::min(decayTau, 1.2f * decayMul) : 1.2f * decayMul;
        pan = clampf(pan + z.pan, -1.f, 1.f);
        v.amp.set(0.0003f, 1.f, 1.f, 0.03f);
        v.amp.value = 0.f;
        v.amp.gate(true);
        v.logFreq = v.logTarget = std::log2(midiToHz((float)note));
    } else {
        v.msRootLog = std::log2(midiToHz((float)z.root + z.tuneCents * 0.01f - detune * 0.01f));
        pan = clampf((note - 64) / 40.f * p[TP_K2] + z.pan, -1.f, 1.f);
        v.amp.set(std::max(0.0008f, p[TP_AMP_A]), p[TP_AMP_D], p[TP_AMP_S], std::max(0.02f, p[TP_AMP_R]));
        v.amp.value = 0.f;
        v.amp.gate(true);
        v.fL.reset(); v.fR.reset();
    }
    v.msEnvCoef = decayTau > 0.f ? std::exp(-1.f / (decayTau * kSampleRate)) : 1.f;
    if (sd.channels == 2) {
        // stereo recording: keep its image, the pan only balances it
        v.msGainL = g * std::min(1.f, 1.f - pan); v.msGainR = g * std::min(1.f, 1.f + pan);
    } else {
        v.msGainL = g * std::sqrt(0.5f * (1.f - pan)) * 1.41421356f;
        v.msGainR = g * std::sqrt(0.5f * (1.f + pan)) * 1.41421356f;
    }
    return true;
}

void Instrument::noteOff(int note, bool live, const float* p) {
    if (p[TP_MONO] > 0.5f && (int)p[TP_KIND] != KIND_DRUMS) {
        // remove from stack; glide back to the previous held note if any
        int w = 0;
        for (int i = 0; i < monoCount_; ++i) if (monoStack_[i] != note) monoStack_[w++] = monoStack_[i];
        monoCount_ = w;
        Voice& v = voices_[0];
        if (!v.active || v.note != note) return;
        if (monoCount_ > 0) {
            int prev = monoStack_[monoCount_ - 1];
            v.note = prev;
            v.logTarget = std::log2(midiToHz(tunedPitch(prev, p)));
            if (p[TP_GLIDE] <= 0.001f) v.logFreq = v.logTarget;
            return;
        }
        if (sustain_) { v.sustained = true; v.held = false; return; }
        v.held = false;
        if (v.kind == KIND_SAMPLED && (v.msOneShot || v.msUndamped)) return;
        if (isModelKind(v.kind)) releaseModel(v);
        else { v.amp.gate(false); v.flt.gate(false); }
        return;
    }
    for (auto& v : voices_) {
        if (!v.active || v.note != note || v.live != live || !v.held) continue;
        v.held = false;
        if (v.kind == KIND_DRUMS) { v.drum.release(); continue; }   // one-shots; a roll stops rolling
        if (v.kind == KIND_SAMPLED && v.msOneShot) continue;   // drums are one-shots
        if (sustain_) { v.sustained = true; continue; }
        if (v.kind == KIND_SAMPLED && v.msUndamped) continue;   // no damper: rings out
        if (isModelKind(v.kind)) { releaseModel(v); continue; }
        v.amp.gate(false); v.flt.gate(false);
        if (v.kind == KIND_PIANO)
            for (int i = 0; i < 2 * v.nPart; ++i) { float r = v.pDr[i] / v.pD[i]; v.pC[i] *= r; v.pS[i] *= r; v.pD[i] = v.pDr[i]; }
    }
}

void Instrument::setSustain(bool on) {
    sustain_ = on;
    if (on) return;
    for (auto& v : voices_) {
        if (v.active && v.sustained) {
            v.sustained = false;
            if (v.kind == KIND_SAMPLED && (v.msOneShot || v.msUndamped)) continue;
            if (isModelKind(v.kind)) { releaseModel(v); continue; }
            v.amp.gate(false); v.flt.gate(false);
            if (v.kind == KIND_PIANO)
                for (int i = 0; i < 2 * v.nPart; ++i) { float r = v.pDr[i] / v.pD[i]; v.pC[i] *= r; v.pS[i] *= r; v.pD[i] = v.pDr[i]; }
        }
    }
}

void Instrument::releaseAll(bool sequencedOnly) {
    for (auto& v : voices_) {
        if (!v.active || (sequencedOnly && v.live)) continue;
        v.held = false; v.sustained = false;
        if (v.kind == KIND_DRUMS) { v.drum.release(); continue; }
        if (v.kind == KIND_SAMPLED && v.msOneShot) continue;
        if (isModelKind(v.kind)) {
            // a stop/seek must silence ringing strings too
            if (!sequencedOnly || !v.live) { bool u = v.undamped; v.undamped = false; releaseModel(v); v.undamped = u; }
            continue;
        }
        v.amp.gate(false); v.flt.gate(false);
        if (v.kind == KIND_PIANO)
            for (int i = 0; i < 2 * v.nPart; ++i) { float r = v.pDr[i] / v.pD[i]; v.pC[i] *= r; v.pS[i] *= r; v.pD[i] = v.pDr[i]; }
    }
    if (!sequencedOnly) monoCount_ = 0;
}

void Instrument::killAll() {
    for (auto& v : voices_) { v.active = false; v.amp.kill(); v.flt.kill(); v.drum.active = false; }
    drumClock_ = 0;
    for (int i = 0; i < 8; ++i) { handLast_[i] = 0; handPrev_[i] = -1; }
    monoCount_ = 0;
    rng_ = Rng(12345);   // a DSP reset makes the next render reproducible (noise, plucks, breath)
    std::memset(erBuf_, 0, sizeof(erBuf_)); erW_ = 0; erLp_ = 0.f; erActive_ = false;
    std::memset(rr_, 0, sizeof(rr_));
    post_.reset();
}

void Instrument::render(float* L, float* R, int n, const float* p, const SampleBuffer* smp, float bend, float expr, float mod) {
    drumClock_ += n;
    std::memset(tmpL_, 0, sizeof(float) * n);
    std::memset(tmpR_, 0, sizeof(float) * n);
    for (auto& v : voices_) {
        if (!v.active) continue;
        if (v.kind == KIND_DRUMS) { v.active = v.drum.render(tmpL_, tmpR_, n); continue; }
        renderVoice(v, tmpL_, tmpR_, n, p, smp, bend, mod);
    }
    modelPost(tmpL_, tmpR_, n, p);   // string models: shared body and sympathetic strings (PhysicalModels.cpp)
    // The room of a multisampled instrument: three early reflections per side from a darkened mono
    // sum, delayed 6-25 ms. It gives mono recordings width and a body without a reverb tail.
    // Physical models get the same small room by default: their voices are mono, and a dry mono
    // string or flute in the middle of the mix is what made them sound cheap.
    const int kindNow = (int)p[TP_KIND];
    float er = 0.f;
    switch (kindNow) {
        case KIND_SAMPLED: er = clampf(p[TP_K3], 0.f, 1.f); break;
        case KIND_LUTE: case KIND_HAMMERED: case KIND_PLUCK: er = 0.3f; break;
        case KIND_BOWED: case KIND_FLUTE: er = 0.28f; break;
        case KIND_REED: case KIND_BRASS: case KIND_FREEREED: er = 0.2f; break;
        default: break;
    }
    if (er > 0.001f || erActive_) {
        static const int tapL[3] = {331, 587, 1013}, tapR[3] = {419, 761, 1201};
        static const float tapG[3] = {0.42f, 0.3f, 0.2f};
        const float lpA = std::exp(-kTwoPi * 4500.f / kSampleRate);
        float e = 0.f;
        for (int i = 0; i < n; ++i) {
            const float x = 0.5f * (tmpL_[i] + tmpR_[i]);
            erLp_ = (1.f - lpA) * x + lpA * erLp_;
            erBuf_[erW_] = erLp_;
            float l = 0.f, r = 0.f;
            for (int k = 0; k < 3; ++k) {
                l += erBuf_[(erW_ - tapL[k]) & (kErSize - 1)] * tapG[k];
                r += erBuf_[(erW_ - tapR[k]) & (kErSize - 1)] * tapG[k];
            }
            erW_ = (erW_ + 1) & (kErSize - 1);
            tmpL_[i] += l * er; tmpR_[i] += r * er;
            e += std::fabs(erLp_);
        }
        erActive_ = er > 0.001f || e > 1e-6f;
    }
    const float g = dbToGain(p[TP_GAIN]) * expr;
    for (int i = 0; i < n; ++i) { L[i] += tmpL_[i] * g; R[i] += tmpR_[i] * g; }
}

void Instrument::renderVoice(Voice& v, float* L, float* R, int n, const float* p, const SampleBuffer* smp, float bend, float mod) {
    const int kind = v.kind;
    if (isModelKind(kind)) { renderModel(v, L, R, n, p, bend, mod); return; }
    if (kind == KIND_SAMPLED) { renderSampled(v, L, R, n, p, bend); return; }
    const float dtS = 1.f / kSampleRate;
    const float velGain = (1.f - p[TP_VEL_SENS]) + p[TP_VEL_SENS] * std::pow(v.vel, 1.4f);
    const int U = std::max(1, std::min(7, (int)(p[TP_UNISON] + 0.5f)));
    const int w1 = (int)p[TP_OSC1_WAVE], w2 = (int)p[TP_OSC2_WAVE];
    const float l1 = p[TP_OSC1_LEVEL], l2 = p[TP_OSC2_LEVEL];
    const float pw = p[TP_PULSE_WIDTH];
    const int fmode = (int)p[TP_FILTER_TYPE];
    const float drive = p[TP_FILTER_DRIVE];
    const float glideCoef = p[TP_GLIDE] > 0.001f ? 1.f - std::exp(-(float)kControl / (p[TP_GLIDE] * 0.35f * kSampleRate)) : 1.f;
    float uGainL[7], uGainR[7], uRatio[7];
    for (int u = 0; u < U; ++u) {
        float pos = U == 1 ? 0.f : (float)u / (U - 1) * 2.f - 1.f;
        float pan = pos * p[TP_UNISON_SPREAD];
        uGainL[u] = std::sqrt(0.5f * (1.f - pan)) / std::sqrt((float)U) * 1.414f;
        uGainR[u] = std::sqrt(0.5f * (1.f + pan)) / std::sqrt((float)U) * 1.414f;
        uRatio[u] = std::exp2(pos * p[TP_UNISON_DETUNE] / 1200.f);
    }
    const float osc2Ratio = std::exp2((p[TP_OSC2_SEMI] + p[TP_OSC2_DETUNE] / 100.f) / 12.f);
    const float osc1Ratio = std::exp2(std::round(p[TP_OSC1_OCT]));
    // FM setup
    const float fmRatio = kFmRatios[std::min(15, (int)(p[TP_K1] * 15.99f))];
    const float fmIndex = p[TP_K2] * 12.f * ((1.f - p[TP_K8]) + p[TP_K8] * v.vel);
    const float fmSus = p[TP_K7];
    const float fmFb = p[TP_K4] * 0.6f;
    // organ drawbars
    float bars[9]; float barSum = 0.f;
    for (int k = 0; k < 9; ++k) { bars[k] = p[TP_K1 + k]; barSum += bars[k]; }
    const float barNorm = 0.6f / std::max(1.f, barSum);
    const float percCoef = std::exp(-4.6f / (0.28f * kSampleRate));
    const float clickLvl = p[TP_NOISE_LEVEL];
    // tonewheel leakage: every wheel of the note bleeds faintly into the output, drawn or not
    const float leak = p[TP_SUB_LEVEL] * 0.012f;
    float barInc[9];
    {
        const float fNow = std::exp2(v.logFreq + bend / 12.f);
        for (int b = 0; b < 9; ++b) {
            float r = kOrganRatios[b];
            // foldback: the wheels end near 6 kHz, upper drawbars repeat the octave below
            while (fNow * r > 5900.f && r > 0.5f) r *= 0.5f;
            barInc[b] = r;
        }
    }

    for (int i0 = 0; i0 < n; i0 += kControl) {
        const int m = std::min(kControl, n - i0);
        // ---- control rate
        float lfoFade = p[TP_LFO_DELAY] > 0.001f ? clampf(v.time / p[TP_LFO_DELAY], 0.f, 1.f) : 1.f;
        float lfo;
        int shape = (int)p[TP_LFO_SHAPE];
        if (shape == 0) lfo = sin01(v.lfoPh);
        else if (shape == 1) lfo = 1.f - 4.f * std::fabs(v.lfoPh - 0.5f);
        else if (shape == 2) lfo = v.lfoPh < 0.5f ? 1.f : -1.f;
        else lfo = v.lfoSh;
        lfo *= lfoFade;
        v.lfoPh += p[TP_LFO_RATE] * m * dtS;
        if (v.lfoPh >= 1.f) { v.lfoPh -= 1.f; v.lfoSh = v.rng.bi(); }
        v.logFreq += (v.logTarget - v.logFreq) * glideCoef;
        const float logF = v.logFreq + bend / 12.f + lfo * p[TP_LFO_PITCH] / 1200.f;
        const float f = std::exp2(logF);
        float fe = 0.f;
        // advance filter envelope at control rate (m steps)
        for (int k = 0; k < m; ++k) fe = v.flt.next();
        const float keyOct = p[TP_KEY_TRACK] * (v.note - 60) / 12.f;
        float cutoff = p[TP_CUTOFF] * std::exp2(p[TP_FILTER_ENV] * fe + p[TP_LFO_CUTOFF] * lfo + keyOct + mod * 3.f
                                                 + 0.6f * (v.vel - 0.7f) * p[TP_VEL_SENS]);
        cutoff = clampf(cutoff, 25.f, 20000.f);
        v.fL.set(cutoff, p[TP_RESONANCE]);
        v.fR.a1 = v.fL.a1; v.fR.a2 = v.fL.a2; v.fR.a3 = v.fL.a3; v.fR.g = v.fL.g; v.fR.k = v.fL.k;
        const float ampLfo = 1.f - p[TP_LFO_AMP] * (0.5f + 0.5f * lfo);
        if (kind == KIND_PIANO) {
            // bend, trill, vibrato and glide re-tune every partial's rotation (control rate)
            const float ratio = f / v.pBase;
            if (std::fabs(ratio - v.pRatio) > 1e-6f) {
                v.pRatio = ratio;
                for (int q = 0; q < 2 * v.nPart; ++q) {
                    float w = std::min(v.pW[q] * ratio, 3.1f);
                    v.pC[q] = std::cos(w) * v.pD[q]; v.pS[q] = std::sin(w) * v.pD[q];
                }
            }
        }
        const float dt1 = f * osc1Ratio * dtS, dt2 = f * osc1Ratio * osc2Ratio * dtS;
        if (kind == KIND_FORMANT) {
            float morph = clampf(p[TP_K1], 0.f, 1.f) * 4.f;
            int a = std::min(3, (int)morph); float t = morph - a;
            float shift = expMap(p[TP_K3], 0.75f, 1.35f);
            for (int k = 0; k < 3; ++k) {
                float fk = (kVowelF[a][k] * (1 - t) + kVowelF[a + 1][k] * t) * shift;
                v.fmtGain[k] = kVowelG[a][k] * (1 - t) + kVowelG[a + 1][k] * t;
                v.fmt[k][0].setBandpass(fk, 9.f + k * 3.f);
                v.fmt[k][1].b0 = v.fmt[k][0].b0; v.fmt[k][1].b1 = v.fmt[k][0].b1; v.fmt[k][1].b2 = v.fmt[k][0].b2;
                v.fmt[k][1].a1 = v.fmt[k][0].a1; v.fmt[k][1].a2 = v.fmt[k][0].a2;
            }
        }
        // ---- audio rate
        for (int k = 0; k < m; ++k) {
            const int i = i0 + k;
            float sL = 0.f, sR = 0.f, direct = 0.f;
            switch (kind) {
                case KIND_ANALOG:
                case KIND_FORMANT: {
                    for (int u = 0; u < U; ++u) {
                        float a = v.o1[u].next(w1, dt1 * uRatio[u], pw, v.rng) * l1;
                        if (l2 > 0.001f) a += v.o2[u].next(w2, dt2 * uRatio[u], pw, v.rng) * l2;
                        sL += a * uGainL[u]; sR += a * uGainR[u];
                    }
                    if (p[TP_SUB_LEVEL] > 0.001f) {
                        float s = v.sub.next(0, dt1 * 0.5f, 0.5f, v.rng) * p[TP_SUB_LEVEL];
                        sL += s; sR += s;
                    }
                    if (p[TP_NOISE_LEVEL] > 0.001f) {
                        float nz = v.rng.bi() * p[TP_NOISE_LEVEL];
                        sL += nz; sR += nz;
                    }
                    if (kind == KIND_FORMANT) {
                        float br = v.rng.bi() * p[TP_K2] * 0.6f;
                        float xl = sL + br, xr = sR + br, yl = 0.f, yr = 0.f;
                        for (int q = 0; q < 3; ++q) {
                            yl += v.fmt[q][0].process(xl) * v.fmtGain[q];
                            yr += v.fmt[q][1].process(xr) * v.fmtGain[q];
                        }
                        sL = yl * 2.2f + xl * 0.04f; sR = yr * 2.2f + xr * 0.04f;
                    }
                    break;
                }
                case KIND_FM: {
                    float modOut = sin01(v.mPh + v.fb * fmFb * 0.15915494f);
                    v.fb = modOut;
                    float tine = sin01(v.tPh) * v.tEnv * 3.f;
                    float out = sin01(v.cPh + (modOut * fmIndex * v.mEnv + tine) * 0.15915494f);
                    const float fc = f * osc1Ratio;
                    v.cPh += fc * dtS; if (v.cPh >= 1.f) v.cPh -= 1.f;
                    v.mPh += fc * fmRatio * dtS; if (v.mPh >= 1.f) v.mPh -= 1.f;
                    v.tPh += fc * 14.f * dtS; if (v.tPh >= 1.f) v.tPh -= 1.f;
                    v.mEnv = fmSus + (v.mEnv - fmSus) * v.mCoef;
                    v.tEnv *= v.tCoef;
                    if (l2 > 0.001f) out += v.o2[0].next(w2, dt2, pw, v.rng) * l2 * 0.5f;
                    sL = sR = out * 0.8f;
                    break;
                }
                case KIND_ORGAN: {
                    float out = 0.f;
                    for (int b = 0; b < 9; ++b) {
                        const float inc = barInc[b] * f * dtS;
                        // busbar contact: each drawbar's tone starts when its contact closes (key click)
                        const bool on = v.time + k * dtS >= v.rankDet[b];
                        const float lvl = on ? bars[b] * barNorm + leak : leak;
                        if (lvl > 0.f || (b == 4 && v.perc > 0.001f)) {
                            float s = sin01(v.org[b]);
                            out += s * lvl;
                            if (b == 4) out += s * v.perc * 0.35f;
                            const float since = v.time + k * dtS - v.rankDet[b];
                            if (clickLvl > 0.001f && on && since < 0.0025f && bars[b] > 0.01f)
                                direct += v.rng.bi() * clickLvl * 0.3f * bars[b] * (1.f - since / 0.0025f);
                        }
                        v.org[b] += inc; if (v.org[b] >= 1.f) v.org[b] -= 1.f;
                    }
                    v.perc *= percCoef;
                    out = fastTanh(out * 1.3f) * 0.85f;   // gentle tonewheel / preamp saturation
                    sL = sR = out;
                    break;
                }
                case KIND_PIANO: {
                    float out = 0.f;
                    const int np = 2 * v.nPart;
                    for (int q = 0; q < np; ++q) {
                        float re = v.pRe[q], im = v.pIm[q];
                        v.pRe[q] = re * v.pC[q] - im * v.pS[q];
                        v.pIm[q] = re * v.pS[q] + im * v.pC[q];
                        out += v.pIm[q];
                    }
                    if (v.hammer > 1e-4f) { out += v.hammerF.process(v.rng.bi(), 0) * v.hammer; v.hammer *= 0.9982f; }
                    sL = out * v.pianoPanL * 1.41f; sR = out * v.pianoPanR * 1.41f;
                    break;
                }
                case KIND_SAMPLER: {
                    if (!smp || v.sPos >= (double)v.sEnd || v.sEnd > smp->frames) { v.amp.kill(); break; }
                    sL = hermite(smp->left.data(), smp->frames, v.sPos);
                    sR = hermite(smp->right.data(), smp->frames, v.sPos);
                    v.sPos += v.sRate * std::exp2(bend / 12.f);
                    if (v.sLoop && v.sPos >= (double)v.sEnd) v.sPos = (double)v.sStart + (v.sPos - (double)v.sEnd);
                    break;
                }
                default: break;
            }
            if (drive > 0.001f) { float dg = 1.f + drive * 5.f; sL = fastTanh(sL * dg) / std::sqrt(dg); sR = fastTanh(sR * dg) / std::sqrt(dg); }
            const bool filtered = !(kind == KIND_PIANO || kind == KIND_PLUCK || kind == KIND_ORGAN) || p[TP_CUTOFF] < 17500.f;
            if (filtered) { sL = v.fL.process(sL, fmode); sR = v.fR.process(sR, fmode); }
            const float a = v.amp.next() * velGain * ampLfo * 0.32f;
            L[i] += sL * a;
            R[i] += sR * a;
            if (direct != 0.f) { const float dg = velGain * 0.32f; L[i] += direct * dg; R[i] += direct * dg; }   // key click: before the envelope
        }
        v.time += m * dtS;
        if (!v.amp.active()) { v.active = false; v.held = false; return; }
    }
    // free voices whose piano partials have decayed to silence
    if (kind == KIND_PIANO && v.time > 0.2f) {
        float e = 0.f;
        for (int q = 0; q < 2 * v.nPart; ++q) e += std::fabs(v.pRe[q]) + std::fabs(v.pIm[q]);
        if (e < 2e-5f) { v.active = false; v.held = false; }
    }
    if (kind == KIND_PLUCK && v.time > 0.2f && !v.held) {
        float e = 0.f;
        for (int q = 0; q < v.ksLen; q += 8) e += std::fabs(v.ks[q]);
        if (e < 1e-5f) { v.active = false; }
    }
}

namespace {
// 4-point Hermite read of 16-bit PCM at a fractional frame. Past the loop end it continues from the
// loop start (the pack crossfades the loop so the seam is smooth); past the last frame it reads 0.
struct PcmReader {
    const int16_t* d; int ch; int64_t frames, ls, le;
    inline float at(int64_t k, int c) const {
        if (le > ls && k >= le) k = ls + (k - le) % (le - ls);
        if (k < 0 || k >= frames) return 0.f;
        return (float)d[k * ch + c];
    }
    inline float read(double pos, int c) const {
        const int64_t i = (int64_t)pos;
        const float f = (float)(pos - (double)i);
        const float xm1 = at(i - 1, c), x0 = at(i, c), x1 = at(i + 1, c), x2 = at(i + 2, c);
        const float cc = (x1 - xm1) * 0.5f, vv = x0 - x1, w = cc + vv, a = w + vv + (x2 - x0) * 0.5f, b = w + a;
        return (((a * f - b) * f + cc) * f + x0) * (1.f / 32768.f);
    }
};
}  // namespace

void Instrument::renderSampled(Voice& v, float* L, float* R, int n, const float* p, float bend) {
    const SampleData& sd = *v.ms;
    const PcmReader rd{sd.pcm.data(), sd.channels, sd.frames, sd.loopStart, sd.loopEnd};
    const bool looped = sd.loopEnd > sd.loopStart;
    const double loopLen = (double)(sd.loopEnd - sd.loopStart);
    const float dtS = 1.f / kSampleRate;
    const float glideCoef = p[TP_GLIDE] > 0.001f ? 1.f - std::exp(-(float)kControl / (p[TP_GLIDE] * 0.35f * kSampleRate)) : 1.f;
    // tone: velocity darkens soft notes (K1), CUTOFF is the overall tone
    float cutoff = p[TP_CUTOFF];
    if (!v.msFixed && p[TP_K1] > 0.001f) cutoff = std::min(cutoff, 18000.f * std::exp2(-p[TP_K1] * 4.f * (1.f - v.vel)));
    const bool filtered = cutoff < 17500.f;
    const int fmode = (int)p[TP_FILTER_TYPE];
    if (filtered) {
        v.fL.set(cutoff, std::min(p[TP_RESONANCE], 0.5f));
        v.fR.a1 = v.fL.a1; v.fR.a2 = v.fL.a2; v.fR.a3 = v.fL.a3; v.fR.g = v.fL.g; v.fR.k = v.fL.k;
    }
    const float lfoDepth = p[TP_LFO_PITCH];
    for (int i0 = 0; i0 < n; i0 += kControl) {
        const int m = std::min(kControl, n - i0);
        double inc;
        if (v.msFixed) {
            inc = v.msFixedInc;
        } else {
            v.logFreq += (v.logTarget - v.logFreq) * glideCoef;
            float lfo = 0.f;
            if (lfoDepth > 0.001f) {
                const float fade = p[TP_LFO_DELAY] > 0.001f ? clampf(v.time / p[TP_LFO_DELAY], 0.f, 1.f) : 1.f;
                lfo = sin01(v.lfoPh) * fade;
                v.lfoPh += p[TP_LFO_RATE] * m * dtS; if (v.lfoPh >= 1.f) v.lfoPh -= 1.f;
            }
            inc = (double)v.msRate * std::exp2((double)(v.logFreq + bend / 12.f + lfo * lfoDepth / 1200.f - v.msRootLog));
        }
        for (int k = 0; k < m; ++k) {
            const int i = i0 + k;
            if (looped && v.msPos >= (double)sd.loopEnd) v.msPos -= loopLen;
            if (v.msPos >= (double)(sd.frames - 1)) { v.amp.kill(); break; }
            float sL, sR;
            if (sd.channels == 2) { sL = rd.read(v.msPos, 0); sR = rd.read(v.msPos, 1); }
            else { sL = sR = rd.read(v.msPos, 0); }
            v.msPos += inc;
            if (filtered) { sL = v.fL.process(sL, fmode); sR = v.fR.process(sR, fmode); }
            v.msEnv *= v.msEnvCoef;
            const float a = v.amp.next() * v.msEnv * 0.32f;
            L[i] += sL * a * v.msGainL;
            R[i] += sR * a * v.msGainR;
        }
        v.time += m * dtS;
        if (!v.amp.active() || v.msEnv < 1e-4f) { v.active = false; v.held = false; return; }
    }
}

}  // namespace nigun
