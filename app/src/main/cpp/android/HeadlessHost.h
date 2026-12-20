// Host-build stand-in for OboeHost: no audio device. The test thread calls the engine's audio
// callback itself (nativeRenderBlock), so everything from JNI down is the same code as on a phone.
#pragma once
#include "Engine.h"

namespace nigun {

class OboeHost {
public:
    explicit OboeHost(Engine* e) : engine_(e) {}
    bool start(bool, int, int) { engine_->setStreamRunning(true); running_ = true; return true; }
    void stop() { engine_->setStreamRunning(false); running_ = false; }
    bool isRunning() const { return running_; }
    struct Info { float sampleRate, framesPerBurst, bufferFrames, latencyMs, xruns, inputOpen, exclusive, aaudio, cpuLoad, inputLatencyMs,
                  mmap, cpuPeak, perfHint; };
    Info info() { return Info{48000.f, 192.f, 384.f, 8.f, 0.f, 0.f, 0.f, 0.f, 0.f, -1.f, 0.f, 0.f, 0.f}; }
private:
    Engine* engine_;
    bool running_ = false;
};

}  // namespace nigun
