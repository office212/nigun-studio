// Real-time engine: owns the parameter store, sample pool and a Renderer, and moves data between
// UI threads and the audio thread without locks on the audio side:
//  - songs are swapped through an atomic pointer and retired back through an SPSC queue
//  - transport commands and live notes go through SPSC queues (producers serialise on a mutex)
//  - samples are freed only after the audio thread has provably left any callback using them
// The platform layer (Oboe) only calls audioCallback().
#pragma once
#include <mutex>
#include <string>
#include <thread>
#include <vector>
#include "Renderer.h"
#include "SampleSet.h"
#include "Wav.h"

namespace nigun {

struct EngineCommand {
    enum Type : uint8_t { Play, Stop, Seek, Loop, MidiRecord, ArmCapture, DisarmCapture, Reset, Calibrate, Arranger } type;
    double a = 0;
    int64_t b = 0, c = 0;
    int d = 0;
};

class Engine {
public:
    Engine();
    ~Engine();

    // ---- UI thread API
    bool commitSong(const uint8_t* data, size_t size, std::string* err);
    void setTrackParam(int slot, int id, float v);
    float trackParam(int slot, int id) const;
    void setMasterParam(int id, float v);
    float masterParam(int id) const;
    bool loadSample(int id, SampleBuffer* buf);   // takes ownership
    void freeSample(int id);
    const SampleBuffer* sample(int id) const;
    void play(double fromTick, int countInBars);
    void stop();
    void seek(double tick);
    void setLoop(bool on, int64_t start, int64_t end);
    void setMidiRecording(bool on);
    void live(const LiveEvent& e);
    void collectGarbage();
    // Sample packs (bit = pack id) that some track's parameters ask for (sampled instruments and kits).
    uint32_t samplePacksInUse() const;
    // every pack id the tracks use (user packs 64..127 too)
    void samplePacksInUse(std::bitset<kMaxSampleSets>& out) const;

    // ---- arranger band (engine/Arranger.h)
    bool setStyle(const uint8_t* data, size_t size, std::string* err);   // size 0 = no style
    void arrangerCommand(int cmd, int a, int b);
    void arrangerState(int* out, int n) const;
    bool ensureSlot(int slot) { return renderer_.ensureTrack(slot); }
    void resetDsp();

    double positionTick() const { return position_.load(std::memory_order_relaxed); }
    bool isPlaying() const { return playing_.load(std::memory_order_relaxed); }
    int pollRecorded(RecordedEvent* out, int max);

    // Audio recording to a WAV file (float32 mono). startTick: where capture begins.
    bool startRecording(const std::string& path, double startTick);
    struct RecordingResult { int64_t frames; double startTick; };
    RecordingResult stopRecording();
    bool isRecording() const { return recording_; }
    float inputPeak() { return inputPeak_.exchange(0.f); }

    // Round-trip latency measurement: emits clicks and listens for them on the input.
    void startLatencyCalibration();
    // -1 while running, -2 if no reliable result, otherwise round-trip frames.
    int latencyCalibrationResult() const { return calibResult_.load(); }
    void setOutputLatencyFrames(float f) { outLatencyFrames_.store(f); }

    // ---- audio thread
    void audioCallback(float* L, float* R, int frames, const float* input);

    Renderer& renderer() { return renderer_; }
    ParamStore& params() { return params_; }
    SamplePool& pool() { return pool_; }
    uint64_t callbackCount() const { return callbacks_.load(); }
    void setStreamRunning(bool r) { streamRunning_.store(r); }

private:
    void pushCommand(const EngineCommand& c);
    void waitForCallbacks(int n);
    void recorderLoop();
    void calibrationProcess(float* L, float* R, int frames, const float* input);

    ParamStore params_;
    SamplePool pool_;
    Renderer renderer_;

    std::atomic<Song*> pendingSong_{nullptr};
    Song* currentSong_ = nullptr;           // audio thread only
    Spsc<Song*, 64> retiredSongs_;
    std::vector<Song*> ownedSongs_;         // UI thread: songs not yet handed over
    std::atomic<ArrStyle*> pendingStyle_{nullptr};
    std::atomic<bool> styleClear_{false};
    ArrStyle* currentStyle_ = nullptr;      // audio thread only
    Spsc<ArrStyle*, 64> retiredStyles_;
    std::mutex songMutex_;

    Spsc<EngineCommand, 256> commands_;
    std::mutex commandMutex_;
    Mpsc<LiveEvent, 2048> live_;   // touches, MIDI and the band post here without a lock

    struct Retired { SampleBuffer* buf; uint64_t epoch; };
    std::vector<Retired> retiredSamples_;
    std::mutex sampleMutex_;

    std::atomic<uint64_t> callbacks_{0};
    std::atomic<bool> streamRunning_{false};
    std::atomic<double> position_{0.0};
    std::atomic<bool> playing_{false};

    // recording
    Spsc<float, (1 << 21)> captureRing_;
    std::thread recThread_;
    std::atomic<bool> recRun_{false};
    bool recording_ = false;
    WavWriter recWriter_;
    double recStartTick_ = 0;
    std::atomic<float> inputPeak_{0.f};
    std::atomic<float> outLatencyFrames_{0.f};

    // calibration (audio thread state)
    std::atomic<bool> calibrating_{false};
    std::atomic<int> calibResult_{-2};
    int64_t calFrame_ = 0;
    int64_t calLastEmit_ = -1;
    float calNoise_ = 0.f;
    bool calDetected_ = true;
    int calResults_[16];
    int calCount_ = 0;
};

}  // namespace nigun
