#include "Engine.h"
#include "Convolver.h"
#include <chrono>

namespace nigun {

Engine::Engine() : renderer_(&params_, &pool_, true) {}

Engine::~Engine() {
    if (recording_) stopRecording();
    if (Song* s = pendingSong_.exchange(nullptr)) delete s;
    delete currentSong_;
    Song* s;
    while (retiredSongs_.pop(s)) delete s;
    delete pendingStyle_.exchange(nullptr);
    delete currentStyle_;
    ArrStyle* st;
    while (retiredStyles_.pop(st)) delete st;
    for (auto& slot : pool_.slot) delete slot.exchange(nullptr);
    for (auto& r : retiredSamples_) delete r.buf;
}

void Engine::pushCommand(const EngineCommand& c) {
    std::lock_guard<std::mutex> lk(commandMutex_);
    commands_.push(c);
}

bool Engine::commitSong(const uint8_t* data, size_t size, std::string* err) {
    Song* s = Song::parse(data, size, err);
    if (!s) return false;
    for (auto& t : s->tracks) renderer_.ensureTrack(t.slot);
    std::lock_guard<std::mutex> lk(songMutex_);
    Song* old = pendingSong_.exchange(s, std::memory_order_acq_rel);
    delete old;  // never reached the audio thread
    collectGarbage();
    if (!streamRunning_.load()) {
        // No callbacks running: adopt immediately so offline state queries see it.
        Song* p = pendingSong_.exchange(nullptr, std::memory_order_acq_rel);
        if (p) {
            Song* prev = currentSong_;
            currentSong_ = p;
            renderer_.setSong(p);
            delete prev;
        }
    }
    return true;
}

bool Engine::setStyle(const uint8_t* data, size_t size, std::string* err) {
    ArrStyle* s = nullptr;
    if (size > 0) {
        s = ArrStyle::parse(data, size, err);
        if (!s) return false;
        for (int i = 0; i < (int)s->parts.size(); ++i) renderer_.ensureTrack(kBandFirstSlot + i);
    }
    std::lock_guard<std::mutex> lk(songMutex_);
    if (s) delete pendingStyle_.exchange(s, std::memory_order_acq_rel);
    else { delete pendingStyle_.exchange(nullptr, std::memory_order_acq_rel); styleClear_.store(true); }
    collectGarbage();
    if (!streamRunning_.load()) {
        ArrStyle* p = pendingStyle_.exchange(nullptr, std::memory_order_acq_rel);
        if (p || styleClear_.exchange(false)) {
            renderer_.arranger().setStyle(p);
            delete currentStyle_;
            currentStyle_ = p;
        }
    }
    return true;
}

void Engine::arrangerCommand(int cmd, int a, int b) { pushCommand({EngineCommand::Arranger, 0, a, b, cmd}); }

void Engine::arrangerState(int* out, int n) const {
    const Arranger& ar = const_cast<Engine*>(this)->renderer_.arranger();
    for (int i = 0; i < n && i < AST_COUNT; ++i) out[i] = ar.state(i);
}

void Engine::setTrackParam(int slot, int id, float v) {
    if (slot < 0 || slot >= kMaxTracks || id < 0 || id >= TP_COUNT) return;
    const auto& inf = trackParamInfo(id);
    params_.track[slot][id].store(clampf(v, inf.min, inf.max), std::memory_order_relaxed);
    // a track that uses a sample pack starts loading it now, before its first note
    if (id == TP_SMP_SET && v >= 0.5f) SampleSetBank::instance().requestAsync((int)(v + 0.5f), true);
}
float Engine::trackParam(int slot, int id) const {
    if (slot < 0 || slot >= kMaxTracks || id < 0 || id >= TP_COUNT) return 0.f;
    return params_.track[slot][id].load(std::memory_order_relaxed);
}
void Engine::setMasterParam(int id, float v) {
    if (id < 0 || id >= MP_COUNT) return;
    const auto& inf = masterParamInfo(id);
    params_.master[id].store(clampf(v, inf.min, inf.max), std::memory_order_relaxed);
    // the reverb's space loads in the background as soon as it is chosen (the classic one plays meanwhile)
    if (id == MP_BUS_A_TYPE && v >= 0.5f) SpaceBank::instance().requestAsync((int)(v + 0.5f));
}
float Engine::masterParam(int id) const {
    return (id >= 0 && id < MP_COUNT) ? params_.master[id].load(std::memory_order_relaxed) : 0.f;
}

bool Engine::loadSample(int id, SampleBuffer* buf) {
    if (id < 0 || id >= kMaxSamples) { delete buf; return false; }
    SampleBuffer* old = pool_.slot[id].exchange(buf, std::memory_order_acq_rel);
    if (old) {
        std::lock_guard<std::mutex> lk(sampleMutex_);
        retiredSamples_.push_back({old, callbacks_.load()});
    }
    collectGarbage();
    return true;
}

void Engine::freeSample(int id) {
    if (id < 0 || id >= kMaxSamples) return;
    SampleBuffer* old = pool_.slot[id].exchange(nullptr, std::memory_order_acq_rel);
    if (old) {
        std::lock_guard<std::mutex> lk(sampleMutex_);
        retiredSamples_.push_back({old, callbacks_.load()});
    }
    collectGarbage();
}

const SampleBuffer* Engine::sample(int id) const {
    return (id >= 0 && id < kMaxSamples) ? pool_.slot[id].load(std::memory_order_acquire) : nullptr;
}

uint32_t Engine::samplePacksInUse() const {
    uint32_t mask = 0;
    for (int s = 0; s < kMaxTracks; ++s) {
        const int kind = (int)params_.track[s][TP_KIND].load(std::memory_order_relaxed);
        const int id = (int)(params_.track[s][TP_SMP_SET].load(std::memory_order_relaxed) + 0.5f);
        if ((kind == KIND_SAMPLED || kind == KIND_DRUMS) && id > 0 && id < kMaxSampleSets) mask |= 1u << id;
    }
    return mask;
}

void Engine::samplePacksInUse(std::bitset<kMaxSampleSets>& out) const {
    out.reset();
    for (int s = 0; s < kMaxTracks; ++s) {
        const int kind = (int)params_.track[s][TP_KIND].load(std::memory_order_relaxed);
        const int id = (int)(params_.track[s][TP_SMP_SET].load(std::memory_order_relaxed) + 0.5f);
        if ((kind == KIND_SAMPLED || kind == KIND_DRUMS) && id > 0 && id < kMaxSampleSets) out.set((size_t)id);
    }
}

void Engine::collectGarbage() {
    Song* s;
    while (retiredSongs_.pop(s)) delete s;
    ArrStyle* st;
    while (retiredStyles_.pop(st)) delete st;
    std::lock_guard<std::mutex> lk(sampleMutex_);
    const uint64_t now = callbacks_.load();
    const bool running = streamRunning_.load();
    for (size_t i = 0; i < retiredSamples_.size();) {
        // A callback that might have held the pointer finishes by incrementing the counter;
        // two increments guarantee a full callback started after the swap.
        if (!running || now >= retiredSamples_[i].epoch + 2) {
            delete retiredSamples_[i].buf;
            retiredSamples_[i] = retiredSamples_.back();
            retiredSamples_.pop_back();
        } else {
            ++i;
        }
    }
}

void Engine::play(double fromTick, int countInBars) {
    pushCommand({EngineCommand::Play, fromTick, 0, 0, countInBars});
    if (!streamRunning_.load()) { renderer_.play(fromTick, countInBars); playing_ = true; }
}
void Engine::stop() {
    pushCommand({EngineCommand::Stop});
    if (!streamRunning_.load()) { renderer_.stop(); playing_ = false; }
}
void Engine::seek(double tick) {
    pushCommand({EngineCommand::Seek, tick});
    position_.store(tick);
}
void Engine::setLoop(bool on, int64_t start, int64_t end) { pushCommand({EngineCommand::Loop, 0, start, end, on ? 1 : 0}); }
void Engine::setMidiRecording(bool on) { pushCommand({EngineCommand::MidiRecord, 0, 0, 0, on ? 1 : 0}); }
void Engine::resetDsp() { pushCommand({EngineCommand::Reset}); }

void Engine::live(const LiveEvent& e) {
    // lock-free (Mpsc): a key press never waits behind another thread posting a note
    live_.push(e);
}

int Engine::pollRecorded(RecordedEvent* out, int max) {
    int n = 0;
    while (n < max && renderer_.recordedEvents().pop(out[n])) ++n;
    return n;
}

void Engine::waitForCallbacks(int n) {
    if (!streamRunning_.load()) return;
    const uint64_t target = callbacks_.load() + n;
    for (int i = 0; i < 200 && callbacks_.load() < target; ++i)
        std::this_thread::sleep_for(std::chrono::milliseconds(2));
}

bool Engine::startRecording(const std::string& path, double startTick) {
    if (recording_) stopRecording();
    if (!recWriter_.open(path, 1, 32)) return false;
    float drop;
    while (captureRing_.pop(drop)) {}
    recRun_ = true;
    recording_ = true;
    recStartTick_ = startTick;
    recThread_ = std::thread([this] { recorderLoop(); });
    pushCommand({EngineCommand::ArmCapture, startTick});
    return true;
}

void Engine::recorderLoop() {
    std::vector<float> buf(8192);
    auto lastSync = std::chrono::steady_clock::now();
    while (true) {
        bool run = recRun_.load();
        int n = 0;
        float x;
        while (n < (int)buf.size() && captureRing_.pop(x)) buf[n++] = x;
        if (n > 0) recWriter_.write(buf.data(), n);
        auto now = std::chrono::steady_clock::now();
        if (now - lastSync > std::chrono::milliseconds(1000)) { recWriter_.update(); lastSync = now; }
        if (!run && n == 0) break;
        if (n < (int)buf.size()) std::this_thread::sleep_for(std::chrono::milliseconds(10));
    }
}

Engine::RecordingResult Engine::stopRecording() {
    if (!recording_) return {0, 0};
    pushCommand({EngineCommand::DisarmCapture});
    waitForCallbacks(2);
    recRun_ = false;
    if (recThread_.joinable()) recThread_.join();
    recWriter_.close();
    recording_ = false;
    return {recWriter_.frames(), recStartTick_};
}

void Engine::startLatencyCalibration() { pushCommand({EngineCommand::Calibrate}); calibResult_.store(-1); }

void Engine::calibrationProcess(float* L, float* R, int frames, const float* input) {
    // Every 0.5 s emit a 3 kHz, 2 ms Hann-windowed burst; find its arrival on the input.
    const int period = kSampleRate / 2;
    const int burst = kSampleRate / 500;
    for (int i = 0; i < frames; ++i, ++calFrame_) {
        int64_t phase = calFrame_ % period;
        float out = 0.f;
        if (phase < burst) {
            if (phase == 0) {
                if (!calDetected_ && calLastEmit_ >= 0) { /* missed one: ignored */ }
                calLastEmit_ = calFrame_;
                calDetected_ = false;
            }
            float w = 0.5f - 0.5f * std::cos(kTwoPi * (float)phase / burst);
            out = 0.8f * w * std::sin(kTwoPi * 3000.f * (float)phase / kSampleRate);
        }
        L[i] = R[i] = out;
        float in = input ? std::fabs(input[i]) : 0.f;
        int64_t since = calFrame_ - calLastEmit_;
        if (since > period - 4000) calNoise_ = 0.999f * calNoise_ + 0.001f * in;   // quiet tail: noise floor
        if (!calDetected_ && calLastEmit_ >= 0 && since > 16 && since < period - 4000) {
            float thr = std::max(0.02f, calNoise_ * 10.f);
            if (in > thr) {
                calDetected_ = true;
                if (calCount_ < 16) calResults_[calCount_++] = (int)since;
            }
        }
    }
    if (calFrame_ > (int64_t)period * 11) {
        calibrating_ = false;
        if (calCount_ >= 5) {
            std::sort(calResults_, calResults_ + calCount_);
            int med = calResults_[calCount_ / 2];
            // require consistency: most results within 2 ms of the median
            int ok = 0;
            for (int k = 0; k < calCount_; ++k) ok += std::abs(calResults_[k] - med) < kSampleRate / 500 ? 1 : 0;
            calibResult_.store(ok * 2 >= calCount_ ? med : -2);
        } else {
            calibResult_.store(-2);
        }
    }
}

void Engine::audioCallback(float* L, float* R, int frames, const float* input) {
    // adopt a new song if one is pending
    if (Song* s = pendingSong_.exchange(nullptr, std::memory_order_acq_rel)) {
        Song* old = currentSong_;
        currentSong_ = s;
        renderer_.setSong(s);
        if (old && !retiredSongs_.push(old)) { /* queue full: leak rather than free on the audio thread */ }
    }
    ArrStyle* ns = pendingStyle_.exchange(nullptr, std::memory_order_acq_rel);
    if (ns || styleClear_.exchange(false, std::memory_order_acq_rel)) {
        renderer_.arranger().setStyle(ns);
        if (currentStyle_ && !retiredStyles_.push(currentStyle_)) { /* queue full: leak rather than free here */ }
        currentStyle_ = ns;
    }
    EngineCommand c;
    while (commands_.pop(c)) {
        switch (c.type) {
            case EngineCommand::Play: renderer_.play(c.a, c.d); break;
            case EngineCommand::Stop: renderer_.stop(); break;
            case EngineCommand::Seek: renderer_.seek(c.a); break;
            case EngineCommand::Loop: renderer_.setLoop(c.d != 0, c.b, c.c); break;
            case EngineCommand::MidiRecord: renderer_.setMidiRecording(c.d != 0); break;
            case EngineCommand::ArmCapture: renderer_.armAudioCapture(c.a, &captureRing_); break;
            case EngineCommand::DisarmCapture: renderer_.armAudioCapture(0, nullptr); break;
            case EngineCommand::Reset: renderer_.resetAll(); break;
            case EngineCommand::Arranger: renderer_.arranger().command(c.d, (int)c.b, (int)c.c); break;
            case EngineCommand::Calibrate:
                calibrating_ = true; calFrame_ = 0; calLastEmit_ = -1; calCount_ = 0; calNoise_ = 0.f; calDetected_ = true;
                break;
        }
    }
    renderer_.setLatencyCompFrames(outLatencyFrames_.load(std::memory_order_relaxed));
    LiveEvent e;
    while (live_.pop(e)) renderer_.handleLive(e);

    if (input) {
        float pk = 0.f;
        for (int i = 0; i < frames; ++i) pk = std::max(pk, std::fabs(input[i]));
        if (pk > inputPeak_.load(std::memory_order_relaxed)) inputPeak_.store(pk, std::memory_order_relaxed);
    }
    if (calibrating_.load(std::memory_order_relaxed)) {
        calibrationProcess(L, R, frames, input);
    } else {
        renderer_.process(L, R, frames, input);
    }
    position_.store(renderer_.positionTick(), std::memory_order_relaxed);
    playing_.store(renderer_.playing(), std::memory_order_relaxed);
    callbacks_.fetch_add(1, std::memory_order_acq_rel);
    SampleSetBank::instance().audioTick();
}

}  // namespace nigun
