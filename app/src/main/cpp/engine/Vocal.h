// Offline vocal tools for the studio (round 6): pitch correction that keeps a maqam's own degrees,
// and harmony voices made from the singer's own take. Never called on the audio thread.
//
// Both are built on one analysis (the pYIN tracker of PitchTracker.h at 5 ms) and one shifter:
// TD-PSOLA (pitch-synchronous overlap-add). PSOLA moves the glottal pulses closer together or further
// apart and leaves each pulse's waveform (the vocal tract's resonances) alone, so the formants stay
// where the singer's mouth put them: a voice moved up a fourth does not turn into a chipmunk.
#pragma once
#include <cstdint>
#include <vector>
#include "Song.h"

namespace nigun {

// The scale the voice is corrected into. Bit k of a mask = the degree (root + k) is in that form.
// `cents` is the project's tuning (pitch classes C..B), so Rast's E half-flat is 354.6 c over C.
struct VocalScale {
    int root = 0;
    int maskAsc = 0xAB5;      // ascending form (major by default)
    int maskDesc = 0xAB5;     // descending form (= maskAsc when the scale has one form)
    float cents[12] = {0};
};

struct VocalNote {
    int firstFrame = 0, lastFrame = 0;   // analysis frames (hop kVocalHop), inclusive
    float sung = 0.f;                    // median sung pitch, fractional MIDI
    float target = 0.f;                  // the tuned degree it was assigned, fractional MIDI
};

constexpr int kVocalHop = 240;           // 5 ms at 48 kHz

struct VocalAnalysis {
    std::vector<float> midi;    // per frame, 0 = unvoiced
    std::vector<float> center;  // the sung pitch without vibrato (running median over one vibrato cycle)
    std::vector<float> target;  // per frame: the degree of its note, 0 = unvoiced
    std::vector<int> note;      // per frame: index into notes, -1 = unvoiced
    std::vector<VocalNote> notes;
};

// Pitch track + note segmentation with hysteresis. A note's degree comes from the descending form
// when the melody is falling and the ascending form when it rises (Rast's B half-flat going up,
// B-flat coming down), unless the singer clearly sang the other one.
VocalAnalysis analyseVocal(const std::vector<float>& mono, const VocalScale& s);

struct VocalCorrectOptions {
    float amount = 1.f;    // 0..1: how far toward the degree
    float speedMs = 20.f;  // retune time: 0 = hard (robotic), 50-150 = natural
    float vibrato = 0.f;   // 0..1: how much of the singer's own vibrato and drift around the note is kept
};

// report (may be null, 4 floats): [notes, voiced frames, mean |sung - degree| in cents before,
// the same predicted after]. The real "after" is measured by tracking the output again (tests).
SampleBuffer correctVocal(const SampleBuffer& in, const VocalScale& s, const VocalCorrectOptions& o, float* report);

// Harmony voices. Western scales: a diatonic third above / below (the scale's own third on every
// degree: major or minor as the scale has it). Maqam: a parallel fourth below (the nearest degree of
// the maqam to a pure fourth, so it stays inside the maqam) and an ison / qarar drone: the tonic (or
// the fifth) held under the melody, as a choir's ison or a second singer's hum does.
enum HarmonyMode { HARM_THIRD_UP = 0, HARM_THIRD_DOWN = 1, HARM_FOURTH_DOWN = 2, HARM_ISON = 3 };

// report (may be null, 2 floats): [notes, mean |interval| in semitones]
SampleBuffer harmonizeVocal(const SampleBuffer& in, const VocalScale& s, int mode, float* report);

// The harmony's degree for a melody degree (fractional MIDI); `prev` is the previous harmony pitch
// (the ison holds where it can), 0 for none. Exposed for tests.
float harmonyTarget(const VocalScale& s, float melodyTarget, int mode, float prev);

// TD-PSOLA: shifts `x` by `ratio[frame]` (frames of kVocalHop) using the pitch `hz[frame]` (0 = unvoiced,
// passed through) to place the pitch marks. Exposed for tests.
std::vector<float> psolaShift(const std::vector<float>& x, const std::vector<float>& hz, const std::vector<float>& ratio);

}  // namespace nigun
