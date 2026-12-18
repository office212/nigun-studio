#include "OboeHost.h"
#include <android/log.h>
#include <time.h>
#include <thread>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "NigunAudio", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "NigunAudio", __VA_ARGS__)

namespace nigun {

static int64_t nowNanos() {
    timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000000000LL + ts.tv_nsec;
}

bool OboeHost::start(bool withInput, int bufferBursts, int outputDeviceId) {
    std::lock_guard<std::mutex> lk(lock_);
    wantInput_ = withInput;
    bufferBursts_ = bufferBursts;
    deviceId_ = outputDeviceId;
    closeStreams();
    return openStreams();
}

void OboeHost::stop() {
    std::lock_guard<std::mutex> lk(lock_);
    closeStreams();
}

bool OboeHost::openStreams() {
    // Large scratch buffers up front: the callback must never allocate.
    L_.assign(16384, 0.f); R_.assign(16384, 0.f); in_buf_.assign(16384, 0.f);

    if (wantInput_) {
        oboe::AudioStreamBuilder ib;
        ib.setDirection(oboe::Direction::Input)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(oboe::SharingMode::Exclusive)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(oboe::ChannelCount::Mono)
            ->setSampleRate(kSampleRate)
            ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
            ->setInputPreset(oboe::InputPreset::VoicePerformance);
        oboe::Result r = ib.openStream(in_);
        if (r != oboe::Result::OK) {
            LOGE("input open failed: %s", oboe::convertToText(r));
            in_.reset();
        }
    }

    oboe::AudioStreamBuilder ob;
    ob.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setSampleRate(kSampleRate)
        ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setDataCallback(this)
        ->setErrorCallback(this);
    if (deviceId_ > 0) ob.setDeviceId(deviceId_);
    oboe::Result r = ob.openStream(out_);
    if (r != oboe::Result::OK) {
        LOGE("output open failed: %s", oboe::convertToText(r));
        out_.reset();
        if (in_) { in_->close(); in_.reset(); }
        return false;
    }
    const int burst = out_->getFramesPerBurst();
    if (bufferBursts_ > 0) {
        out_->setBufferSizeInFrames(burst * bufferBursts_);
        tuner_.reset();
    } else {
        // start at two bursts (double buffering); the tuner grows it only if underruns happen
        out_->setBufferSizeInFrames(burst * 2);
        tuner_.reset(new oboe::LatencyTuner(*out_));
    }
    LOGI("output: %s %s rate %d burst %d buffer %d", out_->getAudioApi() == oboe::AudioApi::AAudio ? "AAudio" : "OpenSL",
         out_->getSharingMode() == oboe::SharingMode::Exclusive ? "exclusive" : "shared", out_->getSampleRate(), burst,
         out_->getBufferSizeInFrames());

    inputDrain_ = 0;
    if (in_) {
        in_->requestStart();
        inputDrain_ = 1;   // first callback drains stale input to minimise latency
    }
    engine_->setStreamRunning(true);
    r = out_->requestStart();
    if (r != oboe::Result::OK) {
        LOGE("start failed: %s", oboe::convertToText(r));
        engine_->setStreamRunning(false);
        closeStreams();
        return false;
    }
    running_ = true;
    return true;
}

void OboeHost::closeStreams() {
    running_ = false;
    if (out_) { out_->stop(); out_->close(); out_.reset(); }
    if (in_) { in_->stop(); in_->close(); in_.reset(); }
    tuner_.reset();
    engine_->setStreamRunning(false);
}

oboe::DataCallbackResult OboeHost::onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) {
    const int64_t t0 = nowNanos();
    float* out = static_cast<float*>(audioData);
    const float* input = nullptr;
    int done = 0;
    if (in_) {
        if (inputDrain_) {
            // throw away whatever accumulated before the output started
            int32_t avail = 0;
            do {
                auto res = in_->read(in_buf_.data(), std::min(numFrames, (int32_t)in_buf_.size()), 0);
                avail = res ? res.value() : 0;
            } while (avail > 0);
            inputDrain_ = 0;
        }
    }
    while (done < numFrames) {
        int n = std::min(numFrames - done, (int)L_.size());
        if (in_) {
            auto res = in_->read(in_buf_.data(), n, 0);
            int got = res ? res.value() : 0;
            if (got < n) std::memset(in_buf_.data() + std::max(0, got), 0, sizeof(float) * (n - std::max(0, got)));
            input = in_buf_.data();
        }
        engine_->audioCallback(L_.data(), R_.data(), n, input);
        for (int i = 0; i < n; ++i) {
            out[2 * (done + i)] = L_[i];
            out[2 * (done + i) + 1] = R_[i];
        }
        done += n;
    }
    if (tuner_) tuner_->tune();
    const double period = (double)numFrames / kSampleRate * 1e9;
    float load = (float)((nowNanos() - t0) / period);
    cpuLoad_.store(0.9f * cpuLoad_.load(std::memory_order_relaxed) + 0.1f * load, std::memory_order_relaxed);
    (void)stream;
    return oboe::DataCallbackResult::Continue;
}

void OboeHost::onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) {
    // Typically ErrorDisconnected: headphones unplugged, Bluetooth switched, USB device removed.
    // Re-open on the default device from a separate thread (never from the callback thread).
    LOGI("stream closed: %s - reopening", oboe::convertToText(error));
    (void)stream;
    restarts_++;
    std::thread([this] {
        std::lock_guard<std::mutex> lk(lock_);
        running_ = false;
        if (out_) { out_.reset(); }
        if (in_) { in_->close(); in_.reset(); }
        deviceId_ = 0;
        for (int attempt = 0; attempt < 5; ++attempt) {
            if (openStreams()) break;
            std::this_thread::sleep_for(std::chrono::milliseconds(200 * (attempt + 1)));
        }
    }).detach();
}

OboeHost::Info OboeHost::info() {
    std::lock_guard<std::mutex> lk(lock_);
    Info i{};
    if (!out_) return i;
    i.sampleRate = (float)out_->getSampleRate();
    i.framesPerBurst = (float)out_->getFramesPerBurst();
    i.bufferFrames = (float)out_->getBufferSizeInFrames();
    auto lat = out_->calculateLatencyMillis();
    i.latencyMs = lat ? (float)lat.value() : -1.f;
    if (i.latencyMs > 0) engine_->setOutputLatencyFrames(i.latencyMs * 0.001f * kSampleRate);
    auto x = out_->getXRunCount();
    i.xruns = x ? (float)x.value() : 0.f;
    i.inputOpen = in_ ? 1.f : 0.f;
    i.exclusive = out_->getSharingMode() == oboe::SharingMode::Exclusive ? 1.f : 0.f;
    i.aaudio = out_->getAudioApi() == oboe::AudioApi::AAudio ? 1.f : 0.f;
    i.cpuLoad = cpuLoad_.load();
    if (in_) {
        auto il = in_->calculateLatencyMillis();
        i.inputLatencyMs = il ? (float)il.value() : -1.f;
    } else {
        i.inputLatencyMs = -1.f;
    }
    return i;
}

}  // namespace nigun
