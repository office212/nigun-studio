// Synthesised drum and percussion voices. No samples: every hit is built from sine modes with
// pitch envelopes, filtered noise, a six-oscillator metallic bank and burst envelopes.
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

struct DrumSpec {
    struct Mode { float freq = 0, decay = 0.1f, amp = 0; } modes[4];
    float pitchEnv = 0.f;      // extra frequency ratio at t=0 (e.g. 2 = starts 3x higher)
    float pitchTime = 0.03f;   // seconds
    float noiseAmp = 0, noiseDecay = 0.1f, noiseAttack = 0.0005f, noiseFreq = 5000, noiseQ = 0.7f;
    int noiseMode = 2;         // svf: 0 lp 1 hp 2 bp
    float metalAmp = 0, metalDecay = 0.1f, metalBase = 1.f, metalHp = 7000;
    float clickAmp = 0;
    int bursts = 1; float burstGap = 0.01f;
    bool burstModes = false;   // bursts re-strike the membrane too (darbuka roll), alternating hands
    float burstAlt = 1.f;      // level of every second stroke of a roll
    int metalBursts = 1; float metalGap = 0.02f;   // jingles colliding again (riq, daf, mazhar)
    float buzzAmp = 0.f, buzzFreq = 2800.f;         // snare buzz riding on the membrane (bendir)
    float drive = 0.f;
    float gain = 1.f;
    float pan = 0.f;
    int choke = -1;            // voices in the same choke group cut each other (hats)
    float lofi = 0.f;          // bit/sample-rate reduction amount
};

// Fills spec for a note in a kit. tune: semitones, decayMul, tone 0..1.
void makeDrumSpec(int note, int kit, float tune, float decayMul, float tone, float velocity, DrumSpec& s);

struct DrumVoice {
    DrumSpec spec;
    float t = 0.f;
    float modePh[4] = {0, 0, 0, 0};
    float modeEnv[4] = {0, 0, 0, 0};
    float modeCoef[4] = {0, 0, 0, 0};
    float noiseEnv = 0.f, noiseCoef = 0.f;
    float metalPh[6] = {0, 0, 0, 0, 0, 0};
    float metalEnv = 0.f, metalCoef = 0.f;
    float clickEnv = 0.f;
    Svf noiseFilter, metalBp, metalHp, toneLp, buzzF;
    int burstLeft = 0; float burstTimer = 0.f; int burstIdx = 0;
    int metalLeft = 0; float metalTimer = 0.f; float metalLevel = 1.f;
    float holdSample = 0.f; int holdCount = 0;
    float vel = 1.f;
    bool active = false;
    float fade = 1.f; bool choking = false;
    Rng rng;

    void trigger(const DrumSpec& s, float velocity, uint32_t seed);
    void choke() { choking = true; }
    // Renders and ADDS into L/R. Returns false when the voice has finished.
    bool render(float* L, float* R, int n);
};

}  // namespace nigun
