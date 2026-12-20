// Multisampled instruments: recorded notes (piano, strings, drum and percussion hits) bundled as a
// "sample pack" asset (.nsp): a zone table plus one Ogg Vorbis stream per sample, decoded at load
// time by stb_vorbis (public domain / MIT, third_party/stb_vorbis.c) into 16-bit memory.
//
// Packs are loaded lazily on a background thread the first time a track uses them, and are never
// freed while the engine runs (the audio thread holds plain pointers). The audio thread only reads
// SampleSetBank::get() (one atomic load) and may ask for a load with request() (one atomic or).
//
// Pack layout (little endian), written by scripts/samples/build_packs.py:
//   char[4] "NSPK", u32 version (1), u32 sampleCount, u32 zoneCount, u32 flags, f32 gain
//   sampleCount x { u32 offset, u32 size, u32 loopStart, u32 loopEnd }   (loopEnd 0 = no loop)
//   zoneCount x { u8 loKey, hiKey, loVel, hiVel, root, rrCount, rrIndex, flags; i8 choke; u8 pad[3];
//                 u32 sample; f32 tuneCents, gain, velGainLo, pan, decay }
//   ...Ogg streams at their offsets (from the start of the file)
#pragma once
#include <atomic>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>
#include "Common.h"

namespace nigun {

constexpr int kMaxSampleSets = 32;

enum ZoneFlags : uint8_t {
    ZONE_ONESHOT = 1,     // ignores note-off (drum hits): plays to the end of the sample
    ZONE_UNDAMPED = 2,    // keeps ringing after note-off (piano top octaves have no dampers)
};

struct SampleData {
    std::vector<int16_t> pcm;     // interleaved, `channels` per frame, 48 kHz
    int channels = 1;
    int64_t frames = 0;
    int64_t loopStart = 0, loopEnd = 0;   // loopEnd > loopStart: sustain loop (crossfaded in the pack)
    float rateRatio = 1.f;                // file sample rate / 48000
};

struct SampleZone {
    uint8_t loKey = 0, hiKey = 127, loVel = 0, hiVel = 127, root = 60, rrCount = 1, rrIndex = 0, flags = 0;
    int8_t choke = -1;
    uint32_t sample = 0;
    float tuneCents = 0.f;   // the recording's pitch relative to `root` (+ = sharp)
    float gain = 1.f;        // linear, balances zones against each other
    float velGainLo = 0.4f;  // gain at the bottom of the zone's velocity range (1 at the top)
    float pan = 0.f;         // -1..1
    float decay = 0.f;       // seconds of extra exponential fade (0 = natural), used by choked/short variants
};

struct SampleSet {
    std::vector<SampleData> samples;
    std::vector<SampleZone> zones;
    uint32_t flags = 0;
    float gain = 1.f;
    size_t bytes = 0;        // decoded memory
    // Finds the zone for a key and velocity (0..127). rr picks among round-robin alternatives.
    const SampleZone* find(int key, int vel127, uint32_t rr) const;
    bool hasKey(int key) const;
};

// Parses and decodes a pack held in memory. Returns nullptr and fills err on malformed data.
// threads > 1 decodes samples in parallel.
SampleSet* decodeSamplePack(const uint8_t* data, size_t size, std::string* err, int threads = 3);

// File name (relative to the app's assets) of each pack id; "" = unused id.
const char* samplePackAsset(int id);

class SampleSetBank {
public:
    static SampleSetBank& instance();
    // Real-time safe.
    const SampleSet* get(int id) const {
        return (id > 0 && id < kMaxSampleSets) ? sets_[id].load(std::memory_order_acquire) : nullptr;
    }
    void request(int id) {
        if (id > 0 && id < kMaxSampleSets && !sets_[id].load(std::memory_order_relaxed))
            pending_.fetch_or(1u << id, std::memory_order_relaxed);
    }
    // Starts the background loader (which also serves request() from the audio thread).
    void start();
    // Not real-time safe: queues a background load and wakes the loader.
    void requestAsync(int id);
    // Blocking load (export, tests). Returns true when the set is loaded.
    bool loadNow(int id);
    // 0 not loaded, 1 loading, 2 loaded, -1 failed
    int state(int id) const { return (id > 0 && id < kMaxSampleSets) ? state_[id].load() : -1; }
    // Where packs come from: a reader for an asset name (Android: AAssetManager), and/or a directory.
    using Reader = bool (*)(void* ctx, const char* name, std::vector<uint8_t>& out);
    void setReader(Reader r, void* ctx);
    void setDirectory(const std::string& dir);
    std::string directory() const;
    size_t loadedBytes() const;
    // Reads any asset through the same reader / directories as the packs (impulse responses ...).
    bool readAsset(const char* name, std::vector<uint8_t>& out);
    // Installs a set built in memory (tests). Takes ownership.
    void install(int id, SampleSet* set);

private:
    SampleSetBank();
    ~SampleSetBank();
    bool readPack(int id, std::vector<uint8_t>& out);
    void loaderLoop();
    struct Impl;
    std::unique_ptr<Impl> impl_;
    std::atomic<const SampleSet*> sets_[kMaxSampleSets];
    std::atomic<int> state_[kMaxSampleSets];
    std::atomic<uint32_t> pending_{0};
};

}  // namespace nigun
