// Offline monophonic pitch tracker for sung / hummed melodies (the "hum a song" screen).
// Never called on the audio thread.
#pragma once
#include <cstdint>
#include <vector>

namespace nigun {

struct PitchFrame {
    float f0 = 0.f;        // Hz, 0 = unvoiced (after the Viterbi pass)
    float voicing = 0.f;   // 0..1: probability that the frame is voiced (sum of candidate probabilities)
    float rmsDb = -120.f;  // level of the frame, dBFS
    float clarity = 0.f;   // 1 - YIN aperiodicity of the chosen candidate
};

// pYIN-style tracker: YIN's cumulative mean normalised difference, candidate periods weighted
// over a distribution of thresholds (Mauch & Dixon 2014), then a Viterbi pass over the
// candidates that pays for pitch jumps (octave errors cost more than steps) and for switching
// between voiced and unvoiced. `x` is mono at `sampleRate`; frames are `hopSeconds` apart, the
// first centred at 0. Range 65..1000 Hz (a bass hum to a soprano whistle).
std::vector<PitchFrame> trackPitch(const float* x, int64_t n, int sampleRate, float hopSeconds = 0.01f);

}  // namespace nigun
