// Synthesised drum and percussion voices. No samples: every hit is built from sine modes with
// pitch envelopes, filtered noise, a six-oscillator metallic bank and burst envelopes.
#pragma once
#include "Common.h"

namespace nigun {

enum DrumKit { KIT_ACOUSTIC = 0, KIT_BOOM = 1, KIT_PUNCH = 2, KIT_LOFI = 3, KIT_WORLD = 4 };

struct DrumSpec {
    struct Mode { float freq = 0, decay = 0.1f, amp = 0; } modes[3];
    float pitchEnv = 0.f;      // extra frequency ratio at t=0 (e.g. 2 = starts 3x higher)
    float pitchTime = 0.03f;   // seconds
    float noiseAmp = 0, noiseDecay = 0.1f, noiseAttack = 0.0005f, noiseFreq = 5000, noiseQ = 0.7f;
    int noiseMode = 2;         // svf: 0 lp 1 hp 2 bp
    float metalAmp = 0, metalDecay = 0.1f, metalBase = 1.f, metalHp = 7000;
    float clickAmp = 0;
    int bursts = 1; float burstGap = 0.01f;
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
    float modePh[3] = {0, 0, 0};
    float modeEnv[3] = {0, 0, 0};
    float modeCoef[3] = {0, 0, 0};
    float noiseEnv = 0.f, noiseCoef = 0.f;
    float metalPh[6] = {0, 0, 0, 0, 0, 0};
    float metalEnv = 0.f, metalCoef = 0.f;
    float clickEnv = 0.f;
    Svf noiseFilter, metalBp, metalHp, toneLp;
    int burstLeft = 0; float burstTimer = 0.f;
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
