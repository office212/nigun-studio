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
// Voice stealing: beyond kPolyphony sounding voices the quietest is faded out (equal power) over
// kStealFade while the new note takes one of the spare slots (kMaxVoices - kPolyphony: 32 fades can
// overlap); voices in their first kAttackGuard seconds go last.
constexpr float kStealFade = 0.006f;
constexpr float kAttackGuard = 0.05f;
constexpr float kDrumVelLaw = 0.6f;   // recorded drums: share of VEL_SENS in the velocity law (startSampled)
constexpr int kModelPolyphony = kModelVoices - 6;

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
    // the physical models' delay lines exist for the first kModelVoices voices only (allocVoice keeps
    // model notes there); the others play samples and synthesis
    ksPool_ = new float[(size_t)kModelVoices * kKsMax]();
    wgPool_ = new float[(size_t)kModelVoices * 3 * kWgAux]();
    for (int i = 0; i < kModelVoices; ++i) {
        Voice& v = voices_[i];
        v.ks = ksPool_ + (size_t)i * kKsMax;
        v.dl[0].init(v.ks, kKsMax);
        for (int k = 0; k < 3; ++k) v.dl[k + 1].init(wgPool_ + ((size_t)i * 3 + k) * kWgAux, kWgAux);
    }
    resoBuf_ = new float[(size_t)kResoStrings * kResoLen]();
    for (auto& q : resoQuiet_) q = true;
    std::memset(lastRr_, 0xff, sizeof lastRr_);
    (void)pipeTables();   // build the organ pipe tables here, never on the audio thread
    (void)SampleSetBank::instance();   // likewise the sample bank singleton
}

Instrument::~Instrument() {
    for (auto& v : voices_) dropSampled(v);
    delete[] ksPool_; delete[] wgPool_; delete[] resoBuf_;
}

int Instrument::countVoices() const {
    int c = 0;
    for (auto& v : voices_) c += v.active ? 1 : 0;
    return c;
}

// ---------------------------------------------------------------- voice allocation and stealing
void Instrument::dropSampled(Voice& v) {
    SampleSetBank& bank = SampleSetBank::instance();
    if (v.msStream >= 0) { bank.streamClose(v.msStream); v.msStream = -1; }
    if (v.msStream2 >= 0) { bank.streamClose(v.msStream2); v.msStream2 = -1; }
    if (v.msSet) { v.msSet->voices.fetch_sub(1, std::memory_order_acq_rel); v.msSet = nullptr; }
    v.ms = v.ms2 = nullptr;
    v.msFallback = false;
}

void Instrument::endVoice(Voice& v) {
    v.active = false; v.held = false; v.sustained = false;
    v.fadeTotal = v.fadeLeft = 0;
    v.amp.kill();
    v.drum.active = false;
    dropSampled(v);
}

void Instrument::beginFade(Voice& v, float seconds) {
    const int len = std::max(1, (int)(seconds * kSampleRate));
    v.held = false; v.sustained = false;
    if (v.fadeTotal > 0) {
        // already fading: only ever shorten, keeping the current gain (left/total) continuous
        if (v.fadeLeft <= len) return;
        v.fadeTotal = std::max(1, (int)((int64_t)len * v.fadeTotal / v.fadeLeft));
        v.fadeLeft = len;
        return;
    }
    v.fadeTotal = v.fadeLeft = len;
}

Voice* Instrument::pickVictim(int limit) {
    // released voices first, then pedal-sustained, then held; the quietest of a class first, then the oldest;
    // a voice still in its attack only when nothing else is left
    Voice* best = nullptr;
    float bestScore = 1e30f;
    for (int i = 0; i < limit; ++i) {
        Voice& v = voices_[i];
        if (!v.active || v.fadeTotal > 0) continue;
        int cls = (!v.held && !v.sustained) ? 0 : (v.sustained ? 1 : 2);
        if (v.time < kAttackGuard) cls += 3;
        const float age = (float)std::min<uint32_t>(ageCounter_ - v.age, 1000u);
        const float score = (float)cls * 100.f + std::min(v.level, 8.f) * 10.f - age * 0.001f;
        if (score < bestScore) { bestScore = score; best = &v; }
    }
    return best;
}

Voice* Instrument::allocVoice(int kind) {
    const bool model = isModelKind(kind);
    const int limit = model ? kModelVoices : kMaxVoices;
    const int poly = model ? kModelPolyphony : kPolyphony;
    Voice* freeV = nullptr;
    int sounding = 0;
    for (int i = 0; i < kMaxVoices; ++i) {
        Voice& v = voices_[i];
        if (!v.active) { if (!freeV && i < limit) freeV = &v; }
        else if (v.fadeTotal == 0) ++sounding;
    }
    if (!freeV || sounding >= poly) {
        if (Voice* victim = pickVictim(limit)) {
            ++stats_.steals;
            if (victim->time < kAttackGuard) ++stats_.attackSteals;
            beginFade(*victim, kStealFade);
        }
    }
    if (freeV) return freeV;
    // every slot busy, fading voices included: cut the fade that is closest to its end
    Voice* best = nullptr;
    for (int i = 0; i < limit; ++i) {
        Voice& v = voices_[i];
        if (v.fadeTotal > 0 && (!best || v.fadeLeft < best->fadeLeft)) best = &v;
    }
    if (!best) best = &voices_[0];
    ++stats_.hardSteals;
    endVoice(*best);
    return best;
}

// ---------------------------------------------------------------- notes
namespace {
// How a sampled kit voices the recorded kit pieces (GM notes below 60; hand percussion keeps its
// recordings as they are). semis: tuning; tilt: tone (+ brighter, - darker); velShift: which loudness
// layer a stroke takes (a rock drummer hits harder); decay: s, 0 = the recording's own tail; layer: the
// kit's synthesised stroke mixed under the recording at this fraction of the velocity (its body: a
// rock kick's drive, a wedding kick's click); synthOnly: the kit's own synthesised piece instead.
KitColour kitColourImpl(int kit, int note) {
    KitColour k;
    if (note >= 60) return k;
    const bool kick = note == 35 || note == 36, snare = note == 38 || note == 40 || note == 37 || note == 39;
    const bool tom = note == 41 || note == 43 || note == 45 || note == 47 || note == 48 || note == 50;
    const bool hat = note == 42 || note == 44 || note == 46, cym = note == 49 || note == 57 || note == 51 || note == 53 || note == 55 || note == 59;
    switch (kit) {
        case KIT_ROCK:   // big, hit hard, a little lower, the synthesised body with its drive under kick, snare and toms
            k.velShift = 18; k.gain = 1.f;
            if (kick) { k.semis = -1.5f; k.layer = 0.6f; k.tilt = -0.15f; }
            else if (snare) { k.semis = -2.f; k.layer = 0.45f; k.tilt = -0.1f; }
            else if (tom) { k.semis = -2.5f; k.layer = 0.4f; }
            else if (hat) { k.tilt = -0.15f; }
            else if (cym) { k.tilt = -0.25f; }
            break;
        case KIT_WEDDING:   // a live wedding kit: a clicky kick, a high, tight and bright snare, splashy cymbals
            if (kick) { k.layer = 0.55f; k.semis = 1.f; k.tilt = 0.3f; k.decay = 0.35f; }
            else if (snare) { k.semis = 2.5f; k.tilt = 0.45f; k.decay = 0.25f; k.velShift = 6; }
            else if (tom) { k.semis = 2.f; k.decay = 0.4f; }
            else if (hat) { k.tilt = 0.4f; }
            else if (note == 49 || note == 57) { k.synthOnly = true; }
            break;
        case KIT_ORIENTAL:   // the oriental ensemble's kit: low, dark and roomy under the darbuka
            k.velShift = -14;
            if (kick) { k.semis = -3.f; k.tilt = -0.55f; k.layer = 0.45f; }
            else if (snare) { k.semis = -2.5f; k.tilt = -0.5f; k.layer = 0.25f; }
            else if (tom) { k.semis = -2.f; k.tilt = -0.4f; k.layer = 0.25f; }
            else if (hat || cym) { k.tilt = -0.55f; }
            break;
        case KIT_JAZZ:   // (the jazz kit is synthesised; a pack on it plays soft and dark)
            k.velShift = -20; k.tilt = -0.3f;
            break;
        default: break;
    }
    return k;
}
}  // namespace

KitColour kitColour(int kit, int note) { return kitColourImpl(kit, note); }

void Instrument::noteOn(int note, float vel, bool live, const float* p, const SampleBuffer* smp, const TrackData* td) {
    note = std::max(0, std::min(127, note));
    vel = clampf(vel, 0.f, 1.f);
    const int kind = (int)p[TP_KIND];
    if (kind == KIND_DRUMS) {
        DrumSpec spec;
        makeDrumSpec(note, drumKitFromKnob(p[TP_K1]), (p[TP_K2] - 0.5f) * 24.f, expMap(p[TP_K3], 0.3f, 3.f),
                     p[TP_K4], vel, spec);
        // Sampled hits: a kit with a sample pack plays the recorded strokes it has and synthesises the rest.
        // The kit pieces (GM notes) take the kit's own character (K1, see kitColour): the same recordings
        // tuned, struck, damped and voiced as that kit, with its own synthesised body layered under them
        // where the kit has one, so a rock kit, a wedding kit and an oriental kit sound like themselves
        // (round 5: they all played the one recorded kit). K4 (tone) brightens or darkens every recorded hit.
        const int sid = (int)(p[TP_SMP_SET] + 0.5f);
        const KitColour kc = kitColour(drumKitFromKnob(p[TP_K1]), note);
        float synthVel = vel;
        if (sid > 0 && !kc.synthOnly) {
            SampleSetBank& bank = SampleSetBank::instance();
            if (const SampleSet* set = bank.get(sid)) {
                ZonePick pk[2];
                const int v127 = std::max(1, std::min(127, (int)(vel * 127.f + 0.5f) + kc.velShift));
                const int np = set->select(note, v127, TRIG_ATTACK, rng_.next(), lastRr_, pk);
                if (np > 0) {
                    const int group = pk[0].z->choke >= 0 ? pk[0].z->choke : spec.choke;
                    if (group >= 0) chokeGroup(group, nullptr);
                    Voice* v = allocVoice(KIND_SAMPLED);
                    v->note = note; v->vel = vel; v->live = live; v->held = false; v->sustained = false;
                    v->age = ++ageCounter_;
                    v->rng = Rng(rng_.next());
                    if (startSampled(*v, *set, pk, np, note, vel, p, true, spec.pan, START_ATTACK)) {
                        v->msChoke = (int8_t)group; v->msSetId = sid;
                        if (note < 60) {
                            const float pr = std::exp2(kc.semis / 12.f);
                            v->msFixedInc *= pr; v->msFixedInc2 *= pr;
                            v->msTilt = clampf(v->msTilt + kc.tilt + (p[TP_K4] - 0.5f) * 0.9f, -0.9f, 1.6f);
                            v->msGainL *= kc.gain; v->msGainR *= kc.gain; v->ms2GainL *= kc.gain; v->ms2GainR *= kc.gain;
                            if (kc.decay > 0.f) {
                                const float c = std::exp(-1.f / (kc.decay * kSampleRate));
                                v->msEnvCoef = std::min(v->msEnvCoef, c);
                            }
                        }
                    } else endVoice(*v);
                    if (kc.layer <= 0.f) return;
                    synthVel = vel * kc.layer;   // the kit's own body under the recording
                }
            } else {
                bank.request(sid);   // synthesised until the pack has loaded
            }
        }
        if (synthVel != vel) {
            makeDrumSpec(note, drumKitFromKnob(p[TP_K1]), (p[TP_K2] - 0.5f) * 24.f, expMap(p[TP_K3], 0.3f, 3.f), p[TP_K4], vel, spec);
            spec.gain *= synthVel / std::max(1e-4f, vel);
            spec.choke = -1;
            vel = synthVel;
        }
        if (spec.choke >= 0) chokeGroup(spec.choke, nullptr);
        const int hand = pickHand(note, spec);
        Voice* v = allocVoice(KIND_DRUMS);
        dropSampled(*v);
        v->kind = KIND_DRUMS; v->note = note; v->vel = vel; v->live = live; v->held = false; v->sustained = false;
        v->age = ++ageCounter_; v->active = true; v->time = 0.f; v->fadeTotal = v->fadeLeft = 0; v->level = vel;
        v->drum.trigger(spec, vel, rng_.next(), hand);
        v->held = v->drum.isHeld();   // rolls and shakes last until their note-off
        return;
    }
    if (p[TP_MONO] > 0.5f) {
        // Monophonic with legato: keep a stack of held notes so releasing returns to the previous one.
        if (monoCount_ < 16) monoStack_[monoCount_++] = note;
        if (kind == KIND_SAMPLED) { monoSampledOn(note, vel, live, p, smp, td); return; }
        Voice& v = voices_[0];
        bool legato = v.active && v.held && v.kind == kind && v.fadeTotal == 0;
        for (int i = 1; i < kMaxVoices; ++i) if (voices_[i].active) voices_[i].amp.gate(false);
        startVoice(v, note, vel, live, p, smp, td, !legato);
        return;
    }
    if (kind == KIND_SAMPLED) {
        // The same key struck again: the note it is playing gives way over 60 ms (the hammer stops the
        // string it strikes), and the new note gets its own voice: no restart of a sounding sample, no click.
        for (auto& x : voices_)
            if (x.active && x.kind == KIND_SAMPLED && x.note == note && x.live == live && x.fadeTotal == 0 && !x.msOneShot)
                beginFade(x, 0.06f);
        Voice* v = allocVoice(kind);
        startVoice(*v, note, vel, live, p, smp, td, true);
        return;
    }
    Voice* v = nullptr;
    for (auto& x : voices_)  // same key retriggers its own voice (no stacked duplicates)
        if (x.active && x.note == note && x.live == live && x.kind == kind && x.fadeTotal == 0) { v = &x; break; }
    if (!v) v = allocVoice(kind);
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
    if (retrigger || !v.active) {
        if (v.msSet || v.ms || v.msFallback) dropSampled(v);
        if (v.fadeTotal > 0) { v.active = false; v.fadeTotal = v.fadeLeft = 0; }
    }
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
            if (!set) {
                // the pack is still loading: a light synthesised stand-in plays now, and hands over to
                // the recording as soon as it is there (render())
                bank.request(sid);
                if (sid <= 0 || samplePackFallback(sid) == FALLBACK_NONE) { endVoice(v); return; }
                startFallback(v, sid, note, vel, p);
                break;
            }
            ZonePick pk[2];
            const int np = set->select(lookupKey(note, p), (int)(vel * 127.f + 0.5f), TRIG_ATTACK, rng_.next(), lastRr_, pk);
            if (np == 0 || !startSampled(v, *set, pk, np, note, vel, p, false, 0.f, START_ATTACK)) { endVoice(v); return; }
            v.msSetId = sid;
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

void Instrument::noteOff(int note, bool live, const float* p) {
    const int kind = (int)p[TP_KIND];
    if (p[TP_MONO] > 0.5f && kind != KIND_DRUMS) {
        // remove from stack; glide back to the previous held note if any
        int w = 0;
        for (int i = 0; i < monoCount_; ++i) if (monoStack_[i] != note) monoStack_[w++] = monoStack_[i];
        monoCount_ = w;
        Voice& v = voices_[kind == KIND_SAMPLED ? monoVoice_ : 0];
        if (!v.active || v.note != note || v.fadeTotal > 0) return;
        if (monoCount_ > 0) {
            int prev = monoStack_[monoCount_ - 1];
            if (v.kind == KIND_SAMPLED) {
                const float glide = p[TP_GLIDE] > 0.001f ? p[TP_GLIDE] : 0.04f;
                Voice* nv = handOver(v, prev, v.vel, p, clampf(glide * 1.5f, 0.035f, 0.2f), glide, true);
                if (nv && nv != &v) { monoVoice_ = (int)(nv - voices_); ++stats_.legatoTransitions; }
                return;
            }
            v.note = prev;
            v.logTarget = std::log2(midiToHz(tunedPitch(prev, p)));
            if (p[TP_GLIDE] <= 0.001f) v.logFreq = v.logTarget;
            return;
        }
        if (sustain_) { v.sustained = true; v.held = false; return; }
        v.held = false;
        if (v.kind == KIND_SAMPLED) { if (!v.msOneShot && !v.msUndamped) releaseSampled(v, p); return; }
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
        if (v.kind == KIND_SAMPLED) { if (!v.msUndamped) releaseSampled(v, p); continue; }   // no damper: rings out
        if (isModelKind(v.kind)) { releaseModel(v); continue; }
        v.amp.gate(false); v.flt.gate(false);
        if (v.kind == KIND_PIANO)
            for (int i = 0; i < 2 * v.nPart; ++i) { float r = v.pDr[i] / v.pD[i]; v.pC[i] *= r; v.pS[i] *= r; v.pD[i] = v.pDr[i]; }
    }
}

void Instrument::setSustain(bool on, const float* p) {
    const bool was = sustain_;
    sustain_ = on;
    // the pedal's own noise (pedal-down / pedal-up zones of the pack), when there are any
    if (p && on != was && (int)p[TP_KIND] == KIND_SAMPLED) {
        const int sid = (int)(p[TP_SMP_SET] + 0.5f);
        const SampleSet* set = SampleSetBank::instance().get(sid);
        if (set && set->hasPedal) triggerAux(*set, sid, 60, 0.7f, on ? TRIG_PEDAL_DOWN : TRIG_PEDAL_UP, 0.f, true, p);
    }
    if (on) return;
    for (auto& v : voices_) {
        if (v.active && v.sustained) {
            v.sustained = false;
            if (v.kind == KIND_SAMPLED) { if (!v.msOneShot && !v.msUndamped) releaseSampled(v, p); continue; }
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
    for (auto& v : voices_) { endVoice(v); v.flt.kill(); v.drum.active = false; }
    activeCount_ = 0;
    drumClock_ = 0;
    for (int i = 0; i < 8; ++i) { handLast_[i] = 0; handPrev_[i] = -1; }
    monoCount_ = 0;
    monoVoice_ = 0;
    rng_ = Rng(12345);   // a DSP reset makes the next render reproducible (noise, plucks, breath)
    std::memset(erBuf_, 0, sizeof(erBuf_)); erW_ = 0; erLp_ = 0.f; erActive_ = false;
    std::memset(lastRr_, 0xff, sizeof(lastRr_));
    std::memset(resoBuf_, 0, sizeof(float) * (size_t)kResoStrings * kResoLen);
    std::memset(resoLp_, 0, sizeof resoLp_); std::memset(resoSend_, 0, sizeof resoSend_); std::memset(resoG_, 0, sizeof resoG_);
    resoW_ = 0; resoEnergy_ = 0.f;
    for (auto& q : resoQuiet_) q = true;
    resoQuietCount_ = kResoStrings;
    fallbackActive_ = false;
    post_.reset();
}

void Instrument::render(float* L, float* R, int n, const float* p, const SampleBuffer* smp, float bend, float expr, float mod) {
    drumClock_ += n;
    std::memset(tmpL_, 0, sizeof(float) * n);
    std::memset(tmpR_, 0, sizeof(float) * n);
    const int kindNow = (int)p[TP_KIND];
    // stand-in notes whose pack has finished loading hand over to the recording (80 ms crossfade)
    if (fallbackActive_) {
        bool any = false;
        for (int i = 0; i < kMaxVoices; ++i) {
            Voice& v = voices_[i];
            if (!v.active || !v.msFallback) continue;
            any = true;
            if (v.fadeTotal > 0 || !(v.held || v.sustained) || kindNow != KIND_SAMPLED) continue;
            if (!SampleSetBank::instance().get(v.msSetId)) continue;
            Voice* nv = handOver(v, v.note, v.vel, p, 0.08f, 0.f, true);
            if (nv && nv != &v) { ++stats_.upgrades; if (monoVoice_ == i) monoVoice_ = (int)(nv - voices_); }
        }
        fallbackActive_ = any;
    }
    const float dtBlock = (float)n / kSampleRate;
    int alive = 0;
    for (auto& v : voices_) {
        if (!v.active) continue;
        ++alive;
        float* oL = tmpL_;
        float* oR = tmpR_;
        if (v.fadeTotal > 0) {   // fading out (stolen, legato hand-over): render aside, then apply the fade
            std::memset(fadeL_, 0, sizeof(float) * n);
            std::memset(fadeR_, 0, sizeof(float) * n);
            oL = fadeL_; oR = fadeR_;
        }
        if (v.kind == KIND_DRUMS) {
            v.active = v.drum.render(oL, oR, n);
            v.time += dtBlock;
            v.level *= 0.85f;
        } else {
            renderVoice(v, oL, oR, n, p, smp, bend, mod);
            if (v.kind != KIND_SAMPLED) v.level = isModelKind(v.kind) ? v.tailE : v.amp.value;
        }
        if (oL == fadeL_) {
            const float inv = 1.f / (float)v.fadeTotal;
            int k = 0;
            for (; k < n && v.fadeLeft > 0; ++k, --v.fadeLeft) {
                const float g = sin01((float)v.fadeLeft * inv * 0.25f);   // cos quarter: equal power
                tmpL_[k] += fadeL_[k] * g; tmpR_[k] += fadeR_[k] * g;
            }
            if (v.fadeLeft <= 0) endVoice(v);
        } else if (!v.active && v.msSet) {
            dropSampled(v);
        }
        if (!v.active) --alive;
    }
    activeCount_ = alive;
    // sympathetic strings of a sampled piano (pedal down)
    if (kindNow == KIND_SAMPLED && p[TP_SYMPATHY] > 0.001f) {
        const SampleSet* set = SampleSetBank::instance().get((int)(p[TP_SMP_SET] + 0.5f));
        if (set && ((set->flags & PACK_DAMPERS) || set->hasUndamped)) sympathetic(tmpL_, tmpR_, n, p, set);
    }
    modelPost(tmpL_, tmpR_, n, p);   // string models: shared body and sympathetic strings (PhysicalModels.cpp)
    // The room of a multisampled instrument: three early reflections per side from a darkened mono
    // sum, delayed 6-25 ms. It gives mono recordings width and a body without a reverb tail.
    // Physical models get the same small room by default: their voices are mono, and a dry mono
    // string or flute in the middle of the mix is what made them sound cheap.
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
    const float velGain = velocityGain(v.vel, p[TP_VEL_SENS]);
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

// ================================================================ multisampled voices
namespace {
// 4-point Hermite read of 16-bit PCM at a fractional frame. Past the loop end it continues from the
// loop start (the pack crossfades the loop so the seam is smooth); past the last frame it reads 0.
struct PcmReader {
    const int16_t* d = nullptr; int ch = 1; int64_t frames = 0, ls = 0, le = 0;
    inline float at(int64_t k, int c) const {
        if (le > ls && k >= le) k = ls + (k - le) % (le - ls);
        if (k < 0 || k >= frames) return 0.f;
        return (float)d[k * ch + c];
    }
    inline float read(double pos, int c) const {
        const int64_t i = (int64_t)pos;
        const float f = (float)(pos - (double)i);
        float xm1, x0, x1, x2;
        if (i >= 1 && i + 2 < (le > ls ? le : frames)) {   // away from the loop seam and the ends: direct
            const int16_t* q = d + (i - 1) * ch + c;
            xm1 = (float)q[0]; x0 = (float)q[ch]; x1 = (float)q[2 * ch]; x2 = (float)q[3 * ch];
        } else {
            xm1 = at(i - 1, c); x0 = at(i, c); x1 = at(i + 1, c); x2 = at(i + 2, c);
        }
        const float cc = (x1 - xm1) * 0.5f, vv = x0 - x1, w = cc + vv, a = w + vv + (x2 - x0) * 0.5f, b = w + a;
        return (((a * f - b) * f + cc) * f + x0) * (1.f / 32768.f);
    }
};
constexpr float kEndFadeFrames = 192.f;   // a one-shot that the pack did not fade fades over its last 4 ms
}  // namespace

int Instrument::lookupKey(int note, const float* p) const {
    // the zone whose root is nearest the TUNED pitch: a quarter-tone E half-flat that sits closer to
    // D# than to E is played from the D# recording, shifted less
    if (p[TP_TUNED] <= 0.5f) return note;
    return std::max(0, std::min(127, (int)std::lround(tunedPitch(note, p))));
}

bool Instrument::startSampled(Voice& v, const SampleSet& set, const ZonePick* pk, int np, int note, float vel, const float* p,
                              bool drum, float pan, StartMode mode) {
    const SampleZone& z0 = *pk[0].z;
    const SampleData& sa = set.samples[z0.sample];
    if (sa.frames < 8) return false;
    dropSampled(v);
    SampleSetBank& bank = SampleSetBank::instance();
    v.kind = KIND_SAMPLED;
    v.active = true;
    v.time = 0.f;
    v.fadeTotal = v.fadeLeft = 0;
    v.msSet = &set;
    set.voices.fetch_add(1, std::memory_order_acq_rel);
    set.lastUse.store(bank.clock(), std::memory_order_relaxed);
    v.ms = &sa;
    v.ms2 = (np > 1 && set.samples[pk[1].z->sample].frames >= 8) ? &set.samples[pk[1].z->sample] : nullptr;
    v.msOneShot = drum || (z0.flags & ZONE_ONESHOT) || mode == START_AUX;
    v.msUndamped = !drum && (z0.flags & ZONE_UNDAMPED);
    v.msFixed = drum || (z0.flags & ZONE_FIXED_PITCH);
    v.msFallback = false;
    v.msChoke = z0.choke;
    v.msEnv = 1.f;
    v.msFadeIn = 1.f; v.msFadeInInc = 0.f;
    v.msGlide = 0.f;
    const int v127 = (int)(vel * 127.f + 0.5f);
    v.msVel127 = (uint8_t)v127;
    // hit-to-hit variation: level, pitch, tone and start point move a little, as no two strokes are
    // the same. Drums always vary (a 16th-note hi-hat from one recording is the sound of a machine);
    // melodic instruments by K4.
    const float human = drum ? 0.6f : clampf(p[TP_K4], 0.f, 1.f);
    const float gVar = dbToGain(v.rng.bi() * 1.5f * human);
    const float detune = v.rng.bi() * (drum ? 10.f : 4.f) * human;   // cents
    v.msTilt = v.rng.bi() * 0.25f * human;
    v.msTiltL = v.msTiltR = 0.f;
    v.msDynK = 0.f; v.msDynL = v.msDynR = 0.f;
    const float vs = clampf(p[TP_VEL_SENS], 0.f, 1.f);
    float gl[2], gr[2];
    float level = 0.f;
    for (int k = 0; k < (v.ms2 ? 2 : 1); ++k) {
        const SampleZone& z = *pk[k].z;
        const SampleData& sd = set.samples[z.sample];
        // velocity inside the layer: from velGainLo at the bottom of its own range up to 1 at the top
        // (inside a crossfade the curve continues past the layer's own range, so that the two layers'
        // levels meet on one line instead of each staying flat)
        const float span = (float)std::max(1, (int)z.curveHi - (int)z.curveLo);
        const float tr = (float)(v127 - (int)z.curveLo) / span;
        const bool inZone = v127 >= z.loVel && v127 <= z.hiVel;
        const float t = inZone ? clampf(tr, -0.6f, 1.6f) : clampf(tr, 0.f, 1.f);
        float g = std::max(0.02f, z.velGainLo + (1.f - z.velGainLo) * t);
        g = 1.f - vs * (1.f - g);
        // Melodic packs:
        // - one recorded dynamic for every velocity (qanun, ney, accordion): the level follows the same
        //   law as the synthesised instruments, or a soft touch sounds nearly as loud as a hard one;
        // - several recorded dynamics: the recordings carry the timbre and part of the level; half the
        //   law on top gives the range a player expects (recorded layers are often levelled closer
        //   together than the instrument plays: Meta's guitars p and mf 1 dB apart, Weresax 3 dB).
        // Both are anchored at velocity 0.8 (the level the packs and PresetLevels were balanced at): a
        // harder touch plays louder than before, a softer one quieter.
        if (!drum) {
            if (z.loVel <= 1 && z.hiVel >= 127) g = velocityGain(vel, vs) / velocityGain(0.8f, vs);
            else g *= velocityGain(vel, 0.5f * vs) / velocityGain(0.8f, 0.5f * vs);
        } else {
            // Recorded drums: the layer carries the timbre (a soft doum is rounder, a hard one slaps),
            // the engine's velocity law the level, from the top layer's level at full velocity down:
            // 0.6 x VEL_SENS, 19 dB across the range at VEL_SENS 1 (13 dB from velocity 0.31 to 1, 3.8 dB
            // at 0.8), close to the synthesised strokes in the upper half. (Before round 6 the level
            // followed the recorded layers alone: the FreePats darbuka's two layers sit 1.5 dB apart, so
            // a light tap and a firm strike were 3 dB apart; a full-velocity hit plays as before.)
            g = z.layerToTop * velocityGain(vel, kDrumVelLaw * vs);
        }
        g *= gVar * z.gain * set.gain * pk[k].w;
        float pk2 = drum ? clampf(pan + z.pan, -1.f, 1.f) : clampf((note - 64) / 40.f * p[TP_K2] + z.pan, -1.f, 1.f);
        if (sd.channels == 2) { gl[k] = g * std::min(1.f, 1.f - pk2); gr[k] = g * std::min(1.f, 1.f + pk2); }   // keep a stereo image
        else { gl[k] = g * std::sqrt(0.5f * (1.f - pk2)) * 1.41421356f; gr[k] = g * std::sqrt(0.5f * (1.f + pk2)) * 1.41421356f; }
        level += g;
        const float rate = sd.rateRatio;
        float inc = 1.f, rootLog = 0.f;
        if (drum) inc = rate * std::exp2(((p[TP_K2] - 0.5f) * 24.f + (float)(note - z.root) - z.tuneCents * 0.01f + detune * 0.01f) / 12.f);
        else if (v.msFixed) inc = rate * std::exp2((-z.tuneCents * 0.01f + detune * 0.01f) / 12.f);
        else rootLog = std::log2(midiToHz((float)z.root + z.tuneCents * 0.01f - detune * 0.01f));
        if (k == 0) { v.msGainL = gl[0]; v.msGainR = gr[0]; v.msRate = rate; v.msFixedInc = inc; v.msRootLog = rootLog; }
        else { v.ms2GainL = gl[1]; v.ms2GainR = gr[1]; v.msRate2 = rate; v.msFixedInc2 = inc; v.msRootLog2 = rootLog; }
    }
    v.level = level * 0.3f;
    // start point
    int64_t off = 0;
    if (mode == START_LEGATO) {
        // a legato hand-over enters the new recording past its attack
        if (z0.legatoOffset) off = z0.legatoOffset;
        else if (sa.loopEnd > sa.loopStart) off = std::min<int64_t>(sa.loopStart, (int64_t)(0.09f * kSampleRate * sa.rateRatio));
        else off = std::min<int64_t>((int64_t)(0.06f * kSampleRate * sa.rateRatio), sa.frames / 4);
    } else {
        off = z0.offset;
        if (z0.offsetRand) off += (int64_t)(v.rng.next() % (z0.offsetRand + 1));
        if (v.msOneShot && human > 0.f) off += (int64_t)(v.rng.uni() * 0.0005f * kSampleRate * human);
    }
    off = std::max<int64_t>(0, std::min<int64_t>(off, sa.frames - 8));
    // each layer starts at its own phase alignment (SampleZone::alignOffset: a few ms; negative = later)
    v.msPos = (double)(off + z0.alignOffset);
    if (v.ms2) {
        const SampleZone& z1 = *pk[1].z;
        const int64_t off1 = off - (int64_t)z0.offset + (int64_t)z1.offset;
        v.msPos2 = (double)std::min<int64_t>(off1 + z1.alignOffset, v.ms2->frames - 8);
    }
    // pitch
    if (drum) {
        v.logFreq = v.logTarget = std::log2(midiToHz((float)note));
    } else {
        v.logTarget = std::log2(midiToHz(tunedPitch(note, p)));
        v.logFreq = v.logTarget;
    }
    // Round 7, the touch's tone (melodic packs, not fixed-pitch noises). A real string, reed or air
    // column played softly has fewer upper partials, not only less level; one recorded dynamic (qanun,
    // ney, accordion) had a soft touch exactly as bright as a hard one (centroid ratio 1.01-1.05, where
    // the multi-layer recordings of piano, violin and cello measure 1.17-1.22). A shelf above ~2.5 x f0
    // follows the velocity: K1 x 30 dB down at velocity 0.25, 0 dB at 0.8 (where the packs were levelled),
    // up to K1 x 8 dB brighter at 1.0; a third of that where recorded layers already carry the timbre.
    // Each stroke also moves the same shelf a little (K4: a hand never strikes twice alike; round 6
    // measured 0.2 dB of variation between eight identical piano hits, recorded round robins 1.2-1.4 dB).
    if (!drum && !v.msFixed && mode != START_AUX) {
        const bool oneDyn = z0.loVel <= 1 && z0.hiVel >= 127;
        const float depth = clampf(p[TP_K1], 0.f, 1.f) * (oneDyn ? 1.f : 0.35f);
        float dynDb = vel < 0.8f ? -30.f * depth * (0.8f - vel) / 0.55f : 8.f * depth * (vel - 0.8f) / 0.2f;
        dynDb = clampf(dynDb, -18.f, 3.f) + v.rng.bi() * 7.f * human;
        const float f0 = std::exp2(v.logTarget);
        const float pivot = clampf(2.5f * f0, 500.f, 3000.f);
        v.msDynC = 1.f - std::exp(-6.2831853f * pivot / kSampleRate);
        v.msDynK = dbToGain(dynDb) - 1.f;
        v.msTilt = 0.f;   // the stroke's variation is in this shelf now (one filter per voice, as before)
    }
    // envelope and natural release: low notes ring a little longer after the key is let go
    float decayTau = z0.decay > 0.f ? z0.decay : 0.f;
    if (drum) {
        float decayMul = expMap(p[TP_K3], 0.3f, 3.f);
        if (decayMul < 0.9f) decayTau = decayTau > 0.f ? std::min(decayTau, 1.2f * decayMul) : 1.2f * decayMul;
        v.amp.set(0.0003f, 1.f, 1.f, 0.03f);
    } else if (mode == START_AUX) {
        v.amp.set(0.0005f, 1.f, 1.f, 0.05f);
    } else {
        const float keyScale = clampf(std::exp2((60.f - (float)note) / 36.f), 0.75f, 1.5f);
        const float rel = z0.releaseTime > 0.f ? z0.releaseTime : std::max(0.02f, p[TP_AMP_R]) * keyScale;
        v.amp.set(std::max(0.0008f, p[TP_AMP_A]), p[TP_AMP_D], p[TP_AMP_S], rel);
    }
    v.amp.value = 0.f;
    v.amp.gate(true);
    v.fL.reset(); v.fR.reset();
    v.msEnvCoef = decayTau > 0.f ? std::exp(-1.f / (decayTau * kSampleRate)) : 1.f;
    // the prefetch thread follows the voice through a mapped recording
    v.msStream = bank.streamOpen(sa, std::max<int64_t>(0, (int64_t)v.msPos));
    v.msStream2 = v.ms2 ? bank.streamOpen(*v.ms2, std::max<int64_t>(0, (int64_t)v.msPos2)) : -1;
    return true;
}

void Instrument::startFallback(Voice& v, int sid, int note, float vel, const float* p) {
    dropSampled(v);
    v.kind = KIND_SAMPLED;
    v.active = true;
    v.msFallback = true;
    v.msSetId = sid;
    v.time = 0.f;
    v.fadeTotal = v.fadeLeft = 0;
    v.msOneShot = v.msUndamped = v.msFixed = false;
    v.msFadeIn = 1.f; v.msFadeInInc = 0.f; v.msGlide = 0.f; v.msEnv = 1.f; v.msEnvCoef = 1.f;
    v.msVel127 = (uint8_t)(vel * 127.f + 0.5f);
    for (int h = 0; h < 6; ++h) v.ph[h] = 0.f;
    v.logTarget = v.logFreq = std::log2(midiToHz(tunedPitch(note, p)));
    if (samplePackFallback(sid) == FALLBACK_STRUCK) v.amp.set(0.002f, 1.f, 1.f, std::max(0.05f, p[TP_AMP_R]));
    else v.amp.set(std::max(0.01f, p[TP_AMP_A]), p[TP_AMP_D], p[TP_AMP_S], std::max(0.05f, p[TP_AMP_R]));
    v.amp.value = 0.f;
    v.amp.gate(true);
    v.fL.reset(); v.fR.reset();
    v.level = vel * 0.3f;
    fallbackActive_ = true;
    ++stats_.fallbackNotes;
}

void Instrument::releaseSampled(Voice& v, const float* p) {
    v.amp.gate(false);
    if (!p || v.msFallback || v.msOneShot || !v.msSet || !v.msSet->hasRelease) return;
    triggerAux(*v.msSet, v.msSetId, v.note, v.vel, TRIG_RELEASE, v.time, v.live, p);
}

void Instrument::triggerAux(const SampleSet& set, int sid, int note, float vel, uint8_t trigger, float heldSeconds, bool live,
                            const float* p) {
    ZonePick pk[2];
    const int key = trigger == TRIG_RELEASE ? lookupKey(note, p) : note;
    const int np = set.select(key, (int)(vel * 127.f + 0.5f), trigger, rng_.next(), nullptr, pk);
    if (np == 0) return;
    // release noise is quieter after a long note (rtDecay dB per second held)
    const float att = pk[0].z->rtDecay > 0.f ? dbToGain(-pk[0].z->rtDecay * heldSeconds) : 1.f;
    if (att < 0.01f) return;
    Voice* nv = allocVoice(KIND_SAMPLED);
    nv->note = note; nv->vel = vel; nv->live = live; nv->held = false; nv->sustained = false;
    nv->age = ++ageCounter_;
    nv->rng = Rng(rng_.next());
    if (!startSampled(*nv, set, pk, np, note, vel, p, false, 0.f, START_AUX)) { endVoice(*nv); return; }
    nv->msSetId = sid;
    nv->msGainL *= att; nv->msGainR *= att; nv->ms2GainL *= att; nv->ms2GainR *= att;
    ++stats_.releaseSamples;
}

Voice* Instrument::handOver(Voice& from, int note, float vel, const float* p, float xf, float glide, bool legatoStart) {
    const float target = std::log2(midiToHz(tunedPitch(note, p)));
    auto glideOnly = [&]() -> Voice* {
        from.note = note; from.logTarget = target; from.msGlide = glide > 0.f ? glide : 0.001f;
        return &from;
    };
    const int sid = from.msSetId;
    const SampleSet* set = SampleSetBank::instance().get(sid);
    if (!set) return glideOnly();   // a stand-in voice while the pack loads: it glides
    ZonePick pk[2];
    const int v127 = (int)(vel * 127.f + 0.5f);
    int np = (legatoStart && set->hasLegato) ? set->select(lookupKey(note, p), v127, TRIG_LEGATO, rng_.next(), nullptr, pk) : 0;
    const bool recorded = np > 0;   // a recorded legato onset plays from its start
    if (!np) np = set->select(lookupKey(note, p), v127, TRIG_ATTACK, rng_.next(), lastRr_, pk);
    if (!np) return glideOnly();
    Voice* nv = allocVoice(KIND_SAMPLED);
    if (nv == &from) return glideOnly();
    nv->note = note; nv->vel = vel; nv->live = from.live; nv->held = from.held; nv->sustained = from.sustained;
    nv->age = ++ageCounter_;
    nv->rng = Rng(rng_.next());
    if (!startSampled(*nv, *set, pk, np, note, vel, p, false, 0.f, recorded ? START_ATTACK : START_LEGATO)) { endVoice(*nv); return glideOnly(); }
    nv->msSetId = sid;
    // continuity: the new recording starts at the old note's pitch and both glide to the new one; the
    // envelope, the vibrato phase and its fade-in carry on (no new attack, no vibrato restart)
    nv->logFreq = from.logFreq; nv->logTarget = target; nv->msGlide = glide;
    from.logTarget = target; from.msGlide = glide > 0.f ? glide : 0.001f;
    from.note = note;
    if (!recorded) {
        nv->amp.value = from.amp.value;
        nv->amp.stage = from.amp.stage == Adsr::Idle ? Adsr::Sustain : from.amp.stage;
    }
    nv->time = from.time; nv->lfoPh = from.lfoPh;
    nv->msFadeIn = 0.f; nv->msFadeInInc = 1.f / std::max(1.f, xf * kSampleRate);
    beginFade(from, xf);
    return nv;
}

void Instrument::monoSampledOn(int note, float vel, bool live, const float* p, const SampleBuffer* smp, const TrackData* td) {
    Voice& cur = voices_[monoVoice_];
    const bool legato = cur.active && cur.held && cur.kind == KIND_SAMPLED && cur.fadeTotal == 0;
    if (legato) {
        // legato: the new note's recording takes over from the sounding one without a new attack
        const float glide = p[TP_GLIDE] > 0.001f ? p[TP_GLIDE] : 0.04f;
        Voice* nv = handOver(cur, note, vel, p, clampf(glide * 1.5f, 0.035f, 0.2f), glide, true);
        if (nv && nv != &cur) { monoVoice_ = (int)(nv - voices_); ++stats_.legatoTransitions; }
        return;
    }
    // a detached note: the previous one keeps its natural release; portamento from it when GLIDE is set
    const bool porta = cur.active && cur.kind == KIND_SAMPLED && p[TP_GLIDE] > 0.001f;
    const float from = cur.logFreq;
    Voice* v = allocVoice(KIND_SAMPLED);
    startVoice(*v, note, vel, live, p, smp, td, true);
    if (v->active) {
        monoVoice_ = (int)(v - voices_);
        if (porta) v->logFreq = from;
    }
}

float Instrument::sampledPitch(Voice& v, const float* p, float bend, int m) {
    const float gt = v.msGlide > 0.f ? v.msGlide : p[TP_GLIDE];
    if (gt > 0.001f) v.logFreq += (v.logTarget - v.logFreq) * (1.f - std::exp(-(float)m / (gt * 0.35f * kSampleRate)));
    else v.logFreq = v.logTarget;
    float vib = 0.f;
    const float depth = p[TP_LFO_PITCH];
    if (depth > 0.001f) {
        // vibrato that grows in: nothing for the first half of LFO_DELAY, then a smooth rise over about
        // LFO_DELAY; the rate settles from slightly slower, as a player's does
        const float d = p[TP_LFO_DELAY];
        float amt = 1.f;
        if (d > 0.001f) { const float x = clampf((v.time - 0.5f * d) / std::max(0.12f, d), 0.f, 1.f); amt = x * x * (3.f - 2.f * x); }
        vib = sin01(v.lfoPh) * amt * depth / 1200.f;
        v.lfoPh += p[TP_LFO_RATE] * (0.88f + 0.12f * amt) * (float)m / kSampleRate;
        if (v.lfoPh >= 1.f) v.lfoPh -= 1.f;
    }
    return v.logFreq + bend / 12.f + vib;
}

void Instrument::renderSampled(Voice& v, float* L, float* R, int n, const float* p, float bend) {
    if (v.msFallback) { renderFallback(v, L, R, n, p, bend); return; }
    const SampleData& sa = *v.ms;
    const SampleData* sb = v.ms2;
    const PcmReader ra{sa.data(), sa.channels, sa.frames, sa.loopStart, sa.loopEnd};
    PcmReader rb;
    if (sb) rb = PcmReader{sb->data(), sb->channels, sb->frames, sb->loopStart, sb->loopEnd};
    const bool loopA = sa.loopEnd > sa.loopStart, loopB = sb && sb->loopEnd > sb->loopStart;
    const double lenA = (double)(sa.loopEnd - sa.loopStart), lenB = sb ? (double)(sb->loopEnd - sb->loopStart) : 0.0;
    const float dtS = 1.f / kSampleRate;
    // tone: velocity darkens soft notes (K1), CUTOFF is the overall tone
    float cutoff = p[TP_CUTOFF];
    if (!v.msFixed && p[TP_K1] > 0.001f) cutoff = std::min(cutoff, 18000.f * std::exp2(-p[TP_K1] * 4.f * (1.f - v.vel)));
    const bool filtered = cutoff < 17500.f;
    const int fmode = (int)p[TP_FILTER_TYPE];
    if (filtered) {
        v.fL.set(cutoff, std::min(p[TP_RESONANCE], 0.5f));
        v.fR.a1 = v.fL.a1; v.fR.a2 = v.fL.a2; v.fR.a3 = v.fL.a3; v.fR.g = v.fL.g; v.fR.k = v.fL.k;
    }
    const float tiltC = 0.279f;   // one-pole low-pass at 2.5 kHz: the tilt pivots there
    const bool tilt = v.msTilt != 0.f;
    const bool dyn = v.msDynK != 0.f;
    bool aliveA = v.msPos < (double)(sa.frames - 1);
    bool aliveB = sb && v.msPos2 < (double)(sb->frames - 1);
    float pk = 0.f;
    for (int i0 = 0; i0 < n; i0 += kControl) {
        const int m = std::min(kControl, n - i0);
        double incA, incB = 0.0;
        if (v.msFixed) {
            incA = v.msFixedInc; incB = v.msFixedInc2;
        } else {
            const float lf = sampledPitch(v, p, bend, m);
            incA = (double)v.msRate * std::exp2((double)(lf - v.msRootLog));
            if (sb) incB = (double)v.msRate2 * std::exp2((double)(lf - v.msRootLog2));
        }
        for (int k = 0; k < m; ++k) {
            const int i = i0 + k;
            float aL = 0.f, aR = 0.f, bL = 0.f, bR = 0.f;
            if (aliveA) {
                if (loopA && v.msPos >= (double)sa.loopEnd) v.msPos -= lenA;
                if (v.msPos >= (double)(sa.frames - 1)) aliveA = false;
                else {
                    if (sa.channels == 2) { aL = ra.read(v.msPos, 0); aR = ra.read(v.msPos, 1); }
                    else { aL = aR = ra.read(v.msPos, 0); }
                    if (!loopA) { const float e = (float)((double)(sa.frames - 1) - v.msPos) * (1.f / kEndFadeFrames); if (e < 1.f) { aL *= e; aR *= e; } }
                    v.msPos += incA;
                }
            }
            if (aliveB) {
                if (loopB && v.msPos2 >= (double)sb->loopEnd) v.msPos2 -= lenB;
                if (v.msPos2 >= (double)(sb->frames - 1)) aliveB = false;
                else {
                    if (sb->channels == 2) { bL = rb.read(v.msPos2, 0); bR = rb.read(v.msPos2, 1); }
                    else { bL = bR = rb.read(v.msPos2, 0); }
                    if (!loopB) { const float e = (float)((double)(sb->frames - 1) - v.msPos2) * (1.f / kEndFadeFrames); if (e < 1.f) { bL *= e; bR *= e; } }
                    v.msPos2 += incB;
                }
            }
            if (!aliveA && !aliveB) { endVoice(v); return; }
            float sL = aL * v.msGainL + bL * v.ms2GainL, sR = aR * v.msGainR + bR * v.ms2GainR;
            if (tilt) {
                v.msTiltL += tiltC * (sL - v.msTiltL); v.msTiltR += tiltC * (sR - v.msTiltR);
                sL += v.msTilt * (sL - v.msTiltL); sR += v.msTilt * (sR - v.msTiltR);
            }
            if (dyn) {
                v.msDynL += v.msDynC * (sL - v.msDynL); v.msDynR += v.msDynC * (sR - v.msDynR);
                sL += v.msDynK * (sL - v.msDynL); sR += v.msDynK * (sR - v.msDynR);
            }
            if (filtered) { sL = v.fL.process(sL, fmode); sR = v.fR.process(sR, fmode); }
            v.msEnv *= v.msEnvCoef;
            float a = v.amp.next() * v.msEnv * 0.32f;
            if (v.msFadeIn < 1.f) { v.msFadeIn = std::min(1.f, v.msFadeIn + v.msFadeInInc); a *= sin01(v.msFadeIn * 0.25f); }
            sL *= a; sR *= a;
            L[i] += sL; R[i] += sR;
            pk = std::max(pk, std::fabs(sL) + std::fabs(sR));
        }
        v.time += m * dtS;
        if (!v.amp.active() || v.msEnv < 1e-4f) { endVoice(v); return; }
    }
    SampleSetBank& bank = SampleSetBank::instance();
    bank.streamPos(v.msStream, (int64_t)v.msPos);
    bank.streamPos(v.msStream2, (int64_t)v.msPos2);
    v.level = std::max(pk * 2.f, v.level * 0.8f);
}

void Instrument::renderFallback(Voice& v, float* L, float* R, int n, const float* p, float bend) {
    // A light stand-in while the pack loads: a few harmonics, decaying like a struck string or held
    // like a bowed/blown one. It follows the same pitch, glide, vibrato and envelope as the samples.
    const bool struck = samplePackFallback(v.msSetId) == FALLBACK_STRUCK;
    const float dtS = 1.f / kSampleRate;
    const float vs = clampf(p[TP_VEL_SENS], 0.f, 1.f);
    const float velG = velocityGain(v.vel, vs);
    float pk = 0.f;
    for (int i0 = 0; i0 < n; i0 += kControl) {
        const int m = std::min(kControl, n - i0);
        const float f = std::exp2(sampledPitch(v, p, bend, m));
        float amp[6], inc[6];
        int H = 0;
        for (int h = 1; h <= 6; ++h) {
            const float fh = f * (float)h;
            if (fh > 12000.f) break;
            amp[H] = struck ? std::pow((float)h, -1.3f) * std::exp(-v.time * (0.9f + 0.9f * h)) : (h == 1 ? 1.f : 0.6f / (float)h);
            inc[H] = fh * dtS;
            ++H;
        }
        for (int k = 0; k < m; ++k) {
            float s = 0.f;
            for (int h = 0; h < H; ++h) { s += sin01(v.ph[h]) * amp[h]; v.ph[h] += inc[h]; if (v.ph[h] >= 1.f) v.ph[h] -= 1.f; }
            float a = v.amp.next() * 0.32f * 0.35f * velG;
            if (v.msFadeIn < 1.f) { v.msFadeIn = std::min(1.f, v.msFadeIn + v.msFadeInInc); a *= sin01(v.msFadeIn * 0.25f); }
            const float o = s * a;
            L[i0 + k] += o; R[i0 + k] += o;
            pk = std::max(pk, 2.f * std::fabs(o));
        }
        v.time += m * dtS;
        if (!v.amp.active() || (struck && v.time > 6.f)) { endVoice(v); return; }
    }
    v.level = std::max(pk * 2.f, v.level * 0.8f);
}

void Instrument::sympathetic(float* L, float* R, int n, const float* p, const SampleSet* set) {
    // Open strings of a piano ring with what is played while the sustain pedal holds the dampers off:
    // one comb (a string: delay line at its period, a damping low-pass, a loop gain for its decay) per
    // note A1..G#5, tuned to the track's tuning (maqam quarter tones included). Strings whose own note
    // is sounding take no input (that string is already in the recording). With the pedal up the
    // dampers stop them within ~0.1 s, and the bank costs nothing once it is quiet.
    // Level: a string driven at its exact pitch settles at -20 dB x SYMPATHY/0.3 of its input, so a
    // played note's partials leave a halo some 25-35 dB under the note in the strings that share them.
    (void)set;
    const float amount = clampf(p[TP_SYMPATHY], 0.f, 1.f);
    const bool pedal = sustain_;
    if (!pedal && resoQuietCount_ == kResoStrings) return;
    bool sounding[kResoStrings] = {false};
    for (auto& v : voices_) {
        if (!v.active || v.fadeTotal > 0 || v.kind != KIND_SAMPLED || v.msOneShot) continue;
        const int s = v.note - kResoFirst;
        if (s >= 0 && s < kResoStrings) sounding[s] = true;
    }
    constexpr int mask = kResoLen - 1;
    const float lpA = 0.55f;
    const float lpDelay = (1.f - lpA) / lpA;   // the damping filter's own delay at low frequencies
    float x[kMaxBlock], oL[kMaxBlock], oR[kMaxBlock];
    for (int i = 0; i < n; ++i) { x[i] = 0.5f * (L[i] + R[i]); oL[i] = oR[i] = 0.f; }
    float e = 0.f;
    for (int s = 0; s < kResoStrings; ++s) {
        const int note = kResoFirst + s;
        const float t60u = clampf(4.f * std::exp2(-(float)(note - 45) / 24.f), 1.2f, 6.f);
        const float d = clampf((float)kSampleRate / midiToHz(tunedPitch(note, p)) - lpDelay, 2.f, (float)kResoLen - 3.f);
        const float gU = std::pow(10.f, -3.f * d / ((float)kSampleRate * t60u));
        const float gT = pedal ? gU : std::pow(10.f, -3.f * d / ((float)kSampleRate * 0.08f));
        const float sendT = (pedal && !sounding[s]) ? amount * (1.f - gU) * 0.4f : 0.f;
        if (sendT == 0.f && resoSend_[s] == 0.f && resoQuiet_[s]) { resoG_[s] = gT; continue; }   // silent: nothing to compute
        if (resoQuiet_[s]) { resoQuiet_[s] = false; --resoQuietCount_; }
        const int di = (int)d;
        const float fr = d - (float)di;
        float* buf = resoBuf_ + s * kResoLen;
        float g = resoG_[s], send = resoSend_[s], lp = resoLp_[s];
        const float gInc = (gT - g) / (float)n, sInc = (sendT - send) / (float)n;
        float* o = (s & 1) ? oR : oL;
        int w = resoW_;
        float es = 0.f;
        for (int i = 0; i < n; ++i) {
            // read d samples back (linear interpolation between d+1 and d)
            const float y = buf[(w - di) & mask] * (1.f - fr) + buf[(w - di - 1) & mask] * fr;
            lp += lpA * (y - lp);
            g += gInc; send += sInc;
            buf[w] = x[i] * send + g * lp;
            o[i] += lp;
            es += std::fabs(lp);
            w = (w + 1) & mask;
        }
        resoG_[s] = gT; resoSend_[s] = sendT; resoLp_[s] = lp;
        if (es < 1e-7f * n && sendT == 0.f) {
            std::memset(buf, 0, sizeof(float) * kResoLen); resoLp_[s] = 0.f;
            resoQuiet_[s] = true; ++resoQuietCount_;
        }
        e += es;
    }
    resoW_ = (resoW_ + n) & mask;
    for (int i = 0; i < n; ++i) { L[i] += oL[i] + 0.35f * oR[i]; R[i] += oR[i] + 0.35f * oL[i]; }
    resoEnergy_ = e / (float)n;
}

}  // namespace nigun
