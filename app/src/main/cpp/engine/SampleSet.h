// Multisampled instruments: recorded notes (piano, strings, drum and percussion hits) bundled as a
// "sample pack" asset (.nsp): a zone table plus one compressed stream per sample.
//
// ---------------------------------------------------------------- memory model (round 4)
// A pack is decoded ONCE (stb_vorbis, public domain / MIT, third_party/stb_vorbis.c) into a raw
// 16-bit PCM cache file on internal storage (setCacheDirectory), and the cache file is mmap'ed
// read-only. The audio thread reads the mapping exactly like it read decoded RAM before, but:
//  - the pages are file-backed and clean: under memory pressure the kernel drops them instead of
//    killing the app, and they count far less against the low-memory killer than heap memory;
//  - loading a pack after the first decode is an open() + mmap(): about a millisecond, so every
//    pack can be "loaded" at start and the first note never waits for a decode;
//  - a prefetch thread keeps the first kHeadSeconds of every sample of the packs in use resident
//    (re-touched every second) and reads ahead of every playing voice (kAheadSeconds), so the audio
//    thread does not page-fault in practice. A fault can still happen under extreme memory pressure:
//    it costs a flash read (~0.1-1 ms on UFS 4), not a crash.
// Without a cache directory (tests, or when the cache cannot be written) a pack is decoded into
// heap memory as before (counted against setMemoryBudget; least recently used packs are unloaded to
// make room). trim() answers Android's onTrimMemory: unused packs are unloaded, the cold parts of the
// packs in use are dropped from memory (they fault back in from the cache file through the prefetch).
//
// Lifetime: the audio thread only reads SampleSetBank::get() (one atomic load) and may ask for a
// load with request() (one atomic or). A voice holds a reference (SampleSet::voices) while it plays;
// an unloaded pack is freed only when no voice uses it and a grace period has passed.
//
// ---------------------------------------------------------------- pack layout (little endian)
// Written by scripts/samples/nsp.py write_pack().
//   char[4] "NSPK", u32 version (1 or 2), u32 sampleCount, u32 zoneCount, u32 flags, f32 gain
//   version 2 only: u32 zoneStride (bytes per zone record, >= 60), f32 autoXfade, u32 reserved[2]
//   sampleCount x { u32 offset, u32 size, u32 loopStart, u32 loopEnd }   (loopEnd 0 = no loop)
//   zoneCount x zone record:
//     v1 (36 bytes): u8 loKey, hiKey, loVel, hiVel, root, rrCount, rrIndex, flags; i8 choke; u8 pad[3];
//                    u32 sample; f32 tuneCents, gain, velGainLo, pan, decay
//     v2 (zoneStride bytes): the 36 bytes above, then
//                    u8 trigger (ZoneTrigger), u8 xfInHi, u8 xfOutLo, u8 reserved;
//                    f32 rtDecay; u32 offset, offsetRand, legatoOffset; f32 releaseTime
//                    (a larger stride is allowed: unknown trailing bytes are skipped)
//   ...sample streams at their offsets (from the start of the file): Ogg Vorbis ("OggS"), or raw
//   16-bit PCM: "NPCM", u16 channels, u16 reserved, u32 sampleRate, u32 frames, then int16 frames
//   (lossless, for short transient-critical hits and release noises).
//
// v2 fields (all optional: zero values mean "as in version 1"):
//   trigger      0 attack (played on note-on), 1 release (played on note-off, e.g. damper noise,
//                key release, string stop), 2 legato (replaces the attack zone of the DESTINATION note
//                of a legato transition: a recorded slurred onset), 3 pedal down, 4 pedal up noise.
//   xfInHi       velocity crossfade: the zone fades in (equal power) from loVel up to xfInHi and is
//   xfOutLo      at full level from xfInHi to xfOutLo, then fades out up to hiVel. Overlapping the
//                velocity ranges of two layers this way gives a seamless velocity crossfade.
//                0 = no explicit fade (xfInHi = loVel, xfOutLo = hiVel).
//   rtDecay      release zones: dB of attenuation per second the note was held (piano release noise
//                is quieter after a long note). 0 = none.
//   offset       frames to skip at the start of the sample (trimmed pre-roll); offsetRand: up to this
//                many more frames, random per note (start-point variation).
//   legatoOffset frames into the sample where a legato transition enters it (past the attack);
//                0 = automatic (the loop start, at most 90 ms, or 60 ms into a one-shot).
//   releaseTime  seconds of the natural release after note-off for this zone (0 = the preset's AMP_R).
//   header autoXfade: velocity units of automatic crossfade the engine adds at the boundary of
//                adjacent, non-overlapping velocity layers of the same key range (0 = engine default
//                of 8, < 0 = none). Version 1 packs always get the default.
// Pack flags: PACK_DAMPERS (a piano: sympathetic string resonance when the sustain pedal is down),
//   PACK_SEQUENTIAL_RR (round robins cycle in order instead of random-without-repeat).
// Round robins: zones with the same key/velocity range and rrCount > 1 are alternatives; the
// engine picks one at random per note, never the same as the previous note on that key.
#pragma once
#include <atomic>
#include <bitset>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>
#include "Common.h"

namespace nigun {

// Ids 1..31: packs bundled in the APK (kPacks, ids stored in projects: append only; the engine tests use
// 20..31 for packs built in memory). 32..63: reserved for more bundled packs. 64..127: instruments the
// player built (ui/sampler, "My instruments"): pack files in app storage, registered at run time
// (registerUserPack); the id of each one is kept by the app (sampler/UserInstruments.kt).
constexpr int kMaxSampleSets = 128;
constexpr int kUserPackFirst = 64;
constexpr int kUserPackLast = 127;
constexpr float kHeadSeconds = 0.35f;    // kept resident by the prefetch thread for every sample in use
constexpr float kAheadSeconds = 0.6f;    // read ahead of every playing voice
constexpr int kStreamSlots = 256;        // voices the prefetch thread follows (all tracks together)

enum ZoneFlags : uint8_t {
    ZONE_ONESHOT = 1,       // ignores note-off (drum hits): plays to the end of the sample
    ZONE_UNDAMPED = 2,      // keeps ringing after note-off (piano top octaves have no dampers)
    ZONE_FIXED_PITCH = 4,   // does not follow the key (noises): plays at the recording's own pitch
};
enum ZoneTrigger : uint8_t { TRIG_ATTACK = 0, TRIG_RELEASE = 1, TRIG_LEGATO = 2, TRIG_PEDAL_DOWN = 3, TRIG_PEDAL_UP = 4 };
enum PackFlags : uint32_t { PACK_DAMPERS = 1, PACK_SEQUENTIAL_RR = 2 };
// What plays while a pack is still loading (samplePackFallback): a light synthesised stand-in.
enum PackFallback : uint8_t { FALLBACK_STRUCK = 0, FALLBACK_SUSTAINED = 1, FALLBACK_NONE = 2 };

struct SampleData {
    std::vector<int16_t> pcm;      // decoded into the heap (no cache), or empty when mapped
    const int16_t* mapped = nullptr;   // inside the pack's mmap'ed cache file
    int channels = 1;
    int64_t frames = 0;
    int64_t loopStart = 0, loopEnd = 0;   // loopEnd > loopStart: sustain loop (crossfaded in the pack)
    float rateRatio = 1.f;                // file sample rate / 48000
    const int16_t* data() const { return mapped ? mapped : pcm.data(); }
};

struct SampleZone {
    uint8_t loKey = 0, hiKey = 127, loVel = 0, hiVel = 127, root = 60, rrCount = 1, rrIndex = 0, flags = 0;
    int8_t choke = -1;
    uint32_t sample = 0;
    float tuneCents = 0.f;   // the recording's pitch relative to `root` (+ = sharp)
    float gain = 1.f;        // linear, balances zones against each other
    float velGainLo = 0.4f;  // gain at the bottom of the zone's velocity curve (1 at the top)
    float pan = 0.f;         // -1..1
    float decay = 0.f;       // seconds of extra exponential fade (0 = natural), used by choked/short variants
    // ---- version 2
    uint8_t trigger = TRIG_ATTACK;
    uint8_t xfInHi = 0, xfOutLo = 127;   // velocity crossfade (see the header comment)
    uint8_t curveLo = 0, curveHi = 127;  // velocity range of the gain curve (the layer's own range, before any crossfade)
    float rtDecay = 0.f;
    uint32_t offset = 0, offsetRand = 0, legatoOffset = 0;
    float releaseTime = 0.f;
    // derived at load: correlation of this zone's recording with its velocity-crossfade partner(s) over
    // their first 250 ms (1 = the same waveform: fade linearly; 0 = unrelated: fade at equal power)
    float xfRho = 0.5f;
    // derived at load: frames this zone starts later (< 0) or further in (> 0) so that it is in phase with
    // its crossfade partners (a few ms at most)
    int32_t alignOffset = 0;
    // derived at load: the level of the loudest velocity layer of this zone's keys relative to this
    // zone's layer (1 for the top layer), from the layers' velGainLo chain (velGainLo of a layer is the
    // level of the layer under it relative to it). Recorded drums take their level from the engine's
    // velocity law and their timbre from the layer: this brings every layer to the top layer's level first.
    float layerToTop = 1.f;
};

// A zone chosen for a note, with its crossfade weight (equal power).
struct ZonePick { const SampleZone* z = nullptr; float w = 1.f; };

struct Mapping;   // an mmap'ed cache file (SampleSet.cpp)

struct SampleSet {
    SampleSet();
    ~SampleSet();
    std::vector<SampleData> samples;
    std::vector<SampleZone> zones;
    uint32_t flags = 0;
    float gain = 1.f;
    float autoXfade = 0.f;   // header value (v2); 0 = default
    size_t bytes = 0;        // PCM bytes (heap or mapped)
    bool mappedFile = false;
    bool finalized = false;
    bool hasRelease = false, hasLegato = false, hasPedal = false, hasUndamped = false;
    std::shared_ptr<Mapping> mapping;
    // real-time bookkeeping
    mutable std::atomic<int> voices{0};          // voices playing this set (a set is freed only at 0)
    mutable std::atomic<uint32_t> lastUse{0};    // bank clock (seconds) of the last note

    // Up to two zones for a key and velocity (0..127) with crossfade weights. trigger selects
    // attack/release/legato/pedal zones. rrRand is a random number; lastRr (per key, may be null)
    // makes consecutive notes on a key avoid repeating the same round robin. Real-time safe.
    int select(int key, int vel127, uint8_t trigger, uint32_t rrRand, uint8_t* lastRr, ZonePick out[2]) const;
    // Compatibility: the single zone for a key and velocity (attack trigger, round robin rr % count).
    const SampleZone* find(int key, int vel127, uint32_t rr) const;
    bool hasKey(int key) const;
    // Computes the derived flags and the automatic velocity crossfades. Called by the decoder and by install().
    void finalize(bool autoCrossfade = true, bool measure = true);
    void measureCrossfades();   // fills SampleZone::alignOffset and xfRho (needs the PCM)
};

// Parses and decodes a pack held in memory into the heap. Returns nullptr and fills err on malformed data.
// threads > 1 decodes samples in parallel.
SampleSet* decodeSamplePack(const uint8_t* data, size_t size, std::string* err, int threads = 3);
// Parses only the header and zone table (no audio). Fills `table` with the size needed when it is larger
// than `size` (returns nullptr then, err "short"). Used to map a cached pack without reading its streams.
SampleSet* parsePackHeader(const uint8_t* data, size_t size, std::string* err, size_t* tableBytes,
                           std::vector<uint32_t>* streamOffsets = nullptr, std::vector<uint32_t>* streamSizes = nullptr);

// File name (relative to the app's assets) of each pack id; "" = unused id (and for user packs, which are
// files registered with SampleSetBank::registerUserPack).
const char* samplePackAsset(int id);
// What a track plays while the pack is still loading (real-time safe, also for user packs).
PackFallback samplePackFallback(int id);

class SampleSetBank {
public:
    static SampleSetBank& instance();
    // ---- real-time safe
    const SampleSet* get(int id) const {
        return (id > 0 && id < kMaxSampleSets) ? sets_[id].load(std::memory_order_acquire) : nullptr;
    }
    void request(int id) {
        if (id > 0 && id < kMaxSampleSets && !sets_[id].load(std::memory_order_relaxed))
            pending_[id >> 5].fetch_or(1u << (id & 31), std::memory_order_relaxed);
    }
    uint32_t clock() const { return clock_.load(std::memory_order_relaxed); }
    void audioTick() { epoch_.fetch_add(1, std::memory_order_relaxed); }
    // Prefetch registry: a playing voice of a mapped sample registers its read position so the
    // prefetch thread reads ahead of it. Lock free; -1 when the sample is in the heap or the table is full.
    int streamOpen(const SampleData& sd, int64_t frame);
    void streamPos(int slot, int64_t frame) {
        if (slot >= 0) streams_[slot].pos.store(frame, std::memory_order_relaxed);
    }
    void streamClose(int slot) {
        if (slot >= 0) streams_[slot].sd.store(nullptr, std::memory_order_release);
    }

    // ---- loading (not real-time)
    void start();                                // starts the loader and prefetch threads
    void requestAsync(int id, bool urgent = true);   // queues a background load
    void preload(uint32_t mask);                 // low-priority background loads (bit = id)
    bool loadNow(int id);                        // blocking load (export, tests)
    // 0 not loaded, 1 loading, 2 loaded, -1 failed
    int state(int id) const { return (id > 0 && id < kMaxSampleSets) ? state_[id].load() : -1; }
    float progress(int id) const { return (id > 0 && id < kMaxSampleSets) ? progress_[id].load() : 0.f; }
    bool cachedOnDisk(int id) const;             // a cache file for this pack exists (next load is a map)
    // Where packs come from: a reader for an asset name (Android: AAssetManager), and/or a directory.
    // maxBytes 0 = the whole file, otherwise at most that many bytes from the start.
    using Reader = bool (*)(void* ctx, const char* name, size_t maxBytes, std::vector<uint8_t>& out);
    void setReader(Reader r, void* ctx);
    void setDirectory(const std::string& dir);
    std::string directory() const;
    // Decoded PCM cache (mmap). buildTag invalidates caches of an older app build. "" dir = heap only.
    void setCacheDirectory(const std::string& dir, const std::string& buildTag);
    void setMemoryBudget(size_t heapBytes) { budget_.store(heapBytes); }

    // ---- memory
    size_t loadedBytes() const;                  // PCM of loaded packs (heap + mapped)
    size_t heapBytes() const;                    // of which in the heap
    size_t residentBytes() const;                // in RAM for this process now: heap packs + mapped pages (smaps Rss)
    // Unloads a pack (freed once no voice plays it). Returns false if it was not loaded.
    bool unload(int id);
    // onTrimMemory: level is Android's ComponentCallbacks2 level; keepMask = packs the tracks use.
    // Returns the PCM bytes released or dropped from memory.
    size_t trim(int level, uint32_t keepMask);
    size_t trim(int level, const std::bitset<kMaxSampleSets>& keep);   // every id (user packs too)
    // ---- user packs (ids kUserPackFirst..kUserPackLast): a pack file anywhere on the device, e.g. an
    // instrument the player built from recordings. Registering an id again with another file unloads the
    // old pack (voices that play it finish first). Returns false for an id outside the range.
    bool registerUserPack(int id, const std::string& path, PackFallback fallback);
    void unregisterUserPack(int id);
    std::string userPackPath(int id) const;
    PackFallback userPackFallback(int id) const {
        return (id >= kUserPackFirst && id <= kUserPackLast) ? (PackFallback)userFallback_[id].load(std::memory_order_relaxed) : FALLBACK_STRUCK;
    }
    // Reads any asset through the same reader / directories as the packs (impulse responses ...);
    // maxBytes = 0: the whole file.
    bool readAsset(const char* name, std::vector<uint8_t>& out, size_t maxBytes = 0);
    // Installs a set built in memory (tests). Takes ownership.
    void install(int id, SampleSet* set);
    // statistics for tests and the UI
    struct Stats { uint64_t pagesPrefetched, headTouches; int streamsActive; int retiredPending; double lastLoadMs; bool lastLoadMapped; };
    Stats stats() const;
    // Frees retired sets whose grace period has passed (also done by the prefetch thread).
    void collect(bool force = false);

private:
    SampleSetBank();
    ~SampleSetBank();
    bool readPack(int id, size_t maxBytes, std::vector<uint8_t>& out);
    std::string packName(int id) const;   // the asset name, or the user pack's path
    SampleSet* loadMapped(int id, const std::string& name, std::string* err);
    void loaderLoop(bool urgent);
    void prefetchLoop();
    void makeRoom(size_t need, int except);
    struct Impl;
    std::unique_ptr<Impl> impl_;
    std::atomic<const SampleSet*> sets_[kMaxSampleSets];
    std::atomic<int> state_[kMaxSampleSets];
    std::atomic<float> progress_[kMaxSampleSets];
    std::atomic<uint32_t> pending_[kMaxSampleSets / 32];
    std::atomic<uint8_t> userFallback_[kMaxSampleSets];
    std::atomic<uint32_t> clock_{0};
    std::atomic<uint64_t> epoch_{0};
    std::atomic<size_t> budget_{(size_t)768 << 20};
    struct Stream { std::atomic<const SampleData*> sd{nullptr}; std::atomic<int64_t> pos{0}; };
    Stream streams_[kStreamSlots];
};

}  // namespace nigun
