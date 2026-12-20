// Synthesised drum and percussion voices (no samples). Every hit is a modal model: a bank of
// decaying resonators (membrane, air and shell modes, plates) driven by a contact-force pulse whose
// length is the hand's or stick's contact time, plus filtered contact noise, a metallic bank for kit
// cymbals, jingle pairs that collide at random after the stroke, and snares that buzz with the head.
//
// Hand percussion (darbuka, riq, daf, bendir, mazhar, katem, sagat, tabl) is physically informed:
// mode frequencies measured from CC0 recordings (VCSL) or from membrane theory (Bessel zeros), mode
// amplitudes from where the head is struck (|J_m(j_mn r)|), brightness from the contact time, pitch
// drop after a hard stroke from tension modulation, hand damping for muted strokes, and per-hit
// variation (position, force, timing, tension) that is deterministic for a given seed. Strokes know
// which hand played them; rolls and shakes are scheduled inside one voice for as long as the note is
// held. See docs/PERCUSSION.md.
#pragma once
#include "Common.h"

namespace nigun {

enum DrumKit { KIT_ACOUSTIC = 0, KIT_BOOM = 1, KIT_PUNCH = 2, KIT_LOFI = 3, KIT_WORLD = 4,
               KIT_WEDDING = 5, KIT_ORIENTAL = 6, KIT_JAZZ = 7, KIT_ROCK = 8, KIT_COUNT = 9 };

// The kit knob (K1) has nine positions, 0, 1/8 ... 1. The five original kits keep their old knob
// values (0, .25, .5, .75, 1) so saved projects sound the same; the new kits sit between them.
inline int drumKitFromKnob(float k) {
    static const int table[9] = {KIT_ACOUSTIC, KIT_WEDDING, KIT_BOOM, KIT_JAZZ, KIT_PUNCH, KIT_ROCK, KIT_LOFI, KIT_ORIENTAL, KIT_WORLD};
    int i = (int)(clampf(k, 0.f, 1.f) * 8.f + 0.5f);
    return table[i < 0 ? 0 : (i > 8 ? 8 : i)];
}

// Drum notes beyond General MIDI that the hand-percussion models add (see rhythm/Rhythm.kt Dn).
enum DrumNote : int {
    DN_DOUM = 84, DN_TEK = 85, DN_KA = 86, DN_SLAP = 87, DN_RIQ = 88, DN_RIQ_DOUM = 96, DN_RIQ_TAK = 97,
    DN_DAF_DOUM = 98, DN_DAF_TAK = 99, DN_DAF_JINGLE = 100, DN_BENDIR_DOUM = 101, DN_BENDIR_TAK = 102,
    DN_MAZHAR_DOUM = 103, DN_MAZHAR_JINGLE = 104, DN_SAGAT_OPEN = 105, DN_SAGAT_CLOSED = 106,
    DN_DARBUKA_ROLL = 107, DN_DARBUKA_POP = 108, DN_DOHOLLA = 111, DN_TABL_DOUM = 112, DN_TABL_TAK = 113,
    DN_KATEM_DOUM = 114, DN_KATEM_TAK = 115, DN_RIQ_TIK = 116, DN_RIQ_SHAKE = 117,
};

enum DrumHand : int { HAND_RIGHT = 0, HAND_LEFT = 1, HAND_NATURAL = -1 };

constexpr int kDrumModes = 12;
constexpr int kJingleModes = 18;      // up to 6 jingle pairs x 3 modes

struct DrumSpec {
    struct Mode {
        float freq = 0, decay = 0.1f, amp = 0;
        float glide = 1.f;    // how much this mode follows the pitch glide (air modes follow less)
        int8_t bessel = -1;   // index into the ideal-membrane table (m, j_mn) for strike-position weighting
    } modes[kDrumModes];
    float pitchEnv = 0.f;      // extra frequency ratio at t=0 (e.g. 2 = starts 3x higher)
    float pitchTime = 0.03f;   // seconds
    float tension = 0.f;       // tension modulation: frequency rise at full force, falling as the head settles
    float tensionTime = 0.08f; // seconds
    float contact = 0.f;       // force pulse length in seconds (0 = an impulse: the mode starts at full amplitude)
    float position = -1.f;     // strike radius r/a (0 centre .. 1 rim) the mode amplitudes were set for; -1 = no weighting
    float dampAt = 0.f, dampMul = 1.f;   // the hand stays on the head: after dampAt s every decay is multiplied by dampMul
    float noiseAmp = 0, noiseDecay = 0.1f, noiseAttack = 0.0005f, noiseFreq = 5000, noiseQ = 0.7f;
    int noiseMode = 2;         // svf: 0 lp 1 hp 2 bp
    // the head's dense upper modes, too many to model one by one: band-passed noise that rings with
    // the stroke (re-struck by every stroke of a roll)
    float resAmp = 0.f, resDecay = 0.04f, resFreq = 3000.f, resQ = 0.5f; int resMode = 2;   // svf mode
    float metalAmp = 0, metalDecay = 0.1f, metalBase = 1.f, metalHp = 7000;
    float clickAmp = 0;
    int bursts = 1; float burstGap = 0.01f;   // hand claps: the noise re-strikes
    int metalBursts = 1; float metalGap = 0.02f;
    float buzzAmp = 0.f, buzzFreq = 2800.f, buzzThresh = 0.15f;   // snares riding on the head (bendir)
    // jingle pairs (riq zils, mazhar, daf rings): resonators excited by random collisions after the stroke
    int jPairs = 0;
    float jBase = 6400.f, jSpread = 0.04f, jDecay = 0.1f, jAmp = 0.f, jRate = 250.f, jTime = 0.06f, jNoise = 0.3f;
    float jRatio2 = 1.37f, jRatio3 = 2.1f;
    // rolls and shakes: strokes scheduled inside the voice while the note is held
    bool roll = false;         // re-strikes the modes (darbuka roll), alternating hands
    bool shake = false;        // re-throws only the jingles (riq / daf shake)
    float rollRate = 22.f;     // strokes per second
    int rollMin = 3;           // strokes played even for a very short note
    float rollMax = 8.f;       // seconds, if no note-off arrives
    // hands: how the other hand differs from the stroke's natural one
    int naturalHand = HAND_RIGHT;
    float handLevel = 0.78f, handContact = 1.3f, handPos = -0.03f, handNoise = 0.85f;
    float handPitch = 1.f;     // the other hand's instrument is tuned differently (sagat: one pair per hand)
    // per-hit variation (0 = none): pitch ratio, level dB, position, force, onset delay s
    float varPitch = 0.004f, varLevel = 0.6f, varPos = 0.f, varForce = 0.08f, varTime = 0.f;
    float drive = 0.f;
    float gain = 1.f;
    float pan = 0.f;
    int choke = -1;            // voices in the same choke group cut each other (hats)
    float lofi = 0.f;          // bit/sample-rate reduction amount
};

// How a sampled kit plays the recorded kit pieces (Instrument::noteOn): see Instrument.cpp.
struct KitColour { float semis = 0.f, tilt = 0.f, decay = 0.f, layer = 0.f, gain = 1.f; int velShift = 0; bool synthOnly = false; };
KitColour kitColour(int kit, int note);

// Fills spec for a note in a kit. tune: semitones, decayMul, tone 0..1.
void makeDrumSpec(int note, int kit, float tune, float decayMul, float tone, float velocity, DrumSpec& s);

// Hand family of a drum note (strokes of one player alternate hands); -1 = no hand logic.
int drumHandFamily(int note);
// Whether a stroke may be played by either hand (edge strokes) or always by its natural hand (doum, slap).
bool drumStrokeAlternates(int note);

struct DrumVoice {
    DrumSpec spec;
    float t = 0.f;
    // modal resonators: state (x, y), rotation (c, s) times radius r; y is the output
    int nModes = 0;
    float mx[kDrumModes], my[kDrumModes], mc[kDrumModes], ms[kDrumModes], mr[kDrumModes], mrDamp[kDrumModes];
    float mf[kDrumModes];          // base frequency of this hit (variation applied)
    float wR[kDrumModes], wL[kDrumModes];   // excitation weight per mode for each hand
    float contactH[2] = {0, 0}, levelH[2] = {1, 1}, noiseFH[2] = {5000, 5000};   // per hand: contact s, level, noise Hz
    float modeNorm0 = 1.f;         // amplitude of mode 0 right after the stroke (buzz threshold)
    bool glides = false; int coefCount = 0; bool damped = false;
    float tensionNow = 0.f, tensionCoef = 1.f;
    // contact pulse
    int pulseLen = 0, pulsePos = 0; float pulseAmp = 0.f, pulseNorm = 0.f; const float* pulseW = nullptr;
    float pulseInc = 0.f;
    // contact noise and kit extras
    float noiseEnv = 0.f, noiseCoef = 0.f, noiseLevel = 1.f, noiseAge = 1.f, clickAge = 0.f;
    float resEnv = 0.f, resTarget = 0.f, resCoef = 0.f, resFH[2] = {3000, 3000}; Svf resF;
    float metalPh[6] = {0, 0, 0, 0, 0, 0};
    float metalEnv = 0.f, metalCoef = 0.f;
    float clickEnv = 0.f;
    Svf noiseFilter, metalBp, metalHp, toneLp, buzzF;
    int burstLeft = 0; float burstTimer = 0.f; int burstIdx = 0;
    int metalLeft = 0; float metalTimer = 0.f; float metalLevel = 1.f;
    // jingles
    int nJ = 0;
    float jx[kJingleModes], jy[kJingleModes], jc[kJingleModes], js[kJingleModes], jr[kJingleModes];
    float jEnergy = 0.f, jEnergyCoef = 1.f, jNext[6] = {0, 0, 0, 0, 0, 0};
    float jClick = 0.f; Svf jNoiseF;
    // rolls / shakes
    bool rolling = false, held = false; int rollIdx = 0; float rollNext = 0.f, rollT = 0.f;
    int hand = HAND_RIGHT;
    float force = 1.f;
    int delay = 0;                 // onset delay in samples (micro-timing)
    float holdSample = 0.f; int holdCount = 0;
    float vel = 1.f, level = 1.f;
    bool active = false;
    float fade = 1.f; bool choking = false;
    Rng rng;

    // hand: HAND_RIGHT / HAND_LEFT / HAND_NATURAL (the stroke's own hand).
    void trigger(const DrumSpec& s, float velocity, uint32_t seed, int hand = HAND_NATURAL);
    void choke() { choking = true; }
    // Note-off: a roll or shake stops scheduling strokes (after its minimum); everything rings out.
    void release() { held = false; }
    bool isHeld() const { return rolling && held; }
    // Renders and ADDS into L/R. Returns false when the voice has finished.
    bool render(float* L, float* R, int n);

private:
    void strike(float f, int hnd);
    void throwJingles(float amount);
};

}  // namespace nigun
