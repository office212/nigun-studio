// Oboe (AAudio / OpenSL ES) host for the engine. One low-latency float output stream, plus an
// optional input stream read non-blocking inside the output callback (full duplex).
#pragma once
#include <oboe/Oboe.h>
#include <atomic>
#include <memory>
#include <mutex>
#include <vector>
#include "Engine.h"

namespace nigun {

class OboeHost : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    explicit OboeHost(Engine* engine) : engine_(engine) {}
    ~OboeHost() { stop(); }

    // bufferBursts: 0 = automatic tuning (grows on underruns), otherwise fixed number of bursts.
    bool start(bool withInput, int bufferBursts, int outputDeviceId);
    void stop();
    bool isRunning() const { return running_.load(); }

    struct Info {
        float sampleRate, framesPerBurst, bufferFrames, latencyMs, xruns, inputOpen, exclusive, aaudio, cpuLoad, inputLatencyMs;
    };
    Info info();

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    bool openStreams();
    void closeStreams();

    Engine* engine_;
    std::mutex lock_;
    std::shared_ptr<oboe::AudioStream> out_, in_;
    std::unique_ptr<oboe::LatencyTuner> tuner_;
    std::atomic<bool> running_{false};
    bool wantInput_ = false;
    int bufferBursts_ = 0;
    int deviceId_ = 0;
    std::vector<float> L_, R_, in_buf_;
    int inputDrain_ = 0;
    std::atomic<float> cpuLoad_{0.f};
    std::atomic<int> restarts_{0};
};

}  // namespace nigun
