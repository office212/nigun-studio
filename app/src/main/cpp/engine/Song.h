// Immutable song structure handed from the UI thread to the audio thread.
// The UI builds a binary blob (see SnapshotEncoder.kt), parse() turns it into a Song on the UI
// thread; the audio thread only ever reads it.
#pragma once
#include <cstdint>
#include <string>
#include <vector>
#include "Common.h"

namespace nigun {

enum SeqType : uint8_t { SEQ_NOTE_OFF = 0, SEQ_NOTE_ON = 1 };

struct SeqEvent {
    int64_t tick;
    uint8_t type;
    uint8_t note;
    float velocity;
};

struct AudioRegion {
    int64_t startTick;
    int64_t endTick;
    int32_t sampleId;
    int64_t offsetFrames;   // frames skipped at the start of the sample (trim + latency compensation)
    float gain;             // linear
    int64_t fadeInTicks;
    int64_t fadeOutTicks;
};

struct AutoPoint { int64_t tick; float value; };
struct AutoLane {
    int32_t param;
    std::vector<AutoPoint> points;
    float valueAt(double tick) const;
};

struct TrackData {
    int32_t slot = 0;
    int32_t kind = 0;
    int32_t sampleId = -1;              // sampler kind
    std::vector<float> slices;          // sampler pad mode: slice start positions (0..1)
    std::vector<SeqEvent> events;       // sorted by tick, note-offs before note-ons on equal ticks
    std::vector<AudioRegion> regions;   // sorted by start
    std::vector<AutoLane> lanes;
};

struct Song {
    int32_t tsNum = 4, tsDen = 4;
    // Cents offset for each pitch class C..B (quarter tones are -50/+50). Applies to every pitched
    // instrument whose TUNED parameter is on.
    float tuningCents[12] = {0};
    std::vector<TrackData> tracks;
    int64_t lengthTicks = 0;
    int16_t slotToIndex[kMaxTracks];   // -1 when the slot has no track in this song

    int64_t beatTicks() const { return (int64_t)kPPQ * 4 / tsDen; }
    int64_t barTicks() const { return beatTicks() * tsNum; }

    // Parses the binary snapshot. Returns nullptr and fills err on malformed input.
    static Song* parse(const uint8_t* data, size_t size, std::string* err);
    // Serialises back to the same format (used by tests and round-trip checks).
    std::vector<uint8_t> serialize() const;
    void finalize();  // sorts events/regions and computes lengthTicks
};

struct SampleBuffer {
    std::vector<float> left, right;   // always 48 kHz
    int64_t frames = 0;
};

}  // namespace nigun
