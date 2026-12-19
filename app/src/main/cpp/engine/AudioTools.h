// Offline (non real-time) audio processing used by the editor: never called on the audio thread.
#pragma once
#include <vector>
#include "Song.h"

namespace nigun {

// Spectral-gating noise reduction. The noise profile is estimated from the quietest frames.
// amount 0..1. Returns a new buffer.
SampleBuffer reduceNoise(const SampleBuffer& in, float amount);

// Gentle pitch correction toward the notes of a scale. scaleMask bit k = pitch class (root+k)
// is in the scale. strength 0..1 (fraction of the correction applied), speedMs: smoothing.
// `cents` (12 entries, pitch classes C..B, may be null) is the project's tuning: targets are the tuned
// degrees, so a maqam's quarter tones are kept rather than pulled to equal temperament.
SampleBuffer correctPitch(const SampleBuffer& in, int root, int scaleMask, float strength, float speedMs, const float* cents = nullptr);

// YIN fundamental estimate for a mono frame, 0 if unvoiced. Exposed for tests.
float detectPitchYin(const float* x, int n, float threshold = 0.12f);

// min/max pairs for drawing a waveform with `buckets` columns over [start,end) frames.
void computePeaks(const SampleBuffer& b, int64_t start, int64_t end, int buckets, float* outMinMax);

// Onset-based slice points (0..1 positions) for the sampler's pad mode.
std::vector<float> detectSlices(const SampleBuffer& b, int maxSlices);

float peakLevel(const SampleBuffer& b);

// Magnitude spectrum in dB of the latest `n` samples of a ring buffer, mapped to `bins`
// logarithmically spaced bands between 20 Hz and 20 kHz.
void spectrumFromRing(const float* ring, int ringSize, uint32_t writePos, int bins, float* outDb);

}  // namespace nigun
