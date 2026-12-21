#pragma once
#include <string>
#include "Renderer.h"

namespace nigun {

struct OfflineRequest {
    const Song* song = nullptr;
    const ParamStore* params = nullptr;
    SamplePool* pool = nullptr;
    int64_t startTick = 0, endTick = 0;
    int soloSlot = -1;          // stems: render only this slot
    bool masterChain = true;
    bool limiter = true;        // false: the master chain without its limiter (mastering analysis)
    float tailSeconds = 2.f;    // let reverbs and releases ring out
    std::atomic<float>* progress = nullptr;
    std::atomic<bool>* cancel = nullptr;
};

// Renders into interleaved-free stereo buffers. Uses its own Renderer, so playback continues.
bool renderOfflineToBuffer(const OfflineRequest& r, std::vector<float>& L, std::vector<float>& R);
bool renderOfflineToWav(const OfflineRequest& r, const std::string& path, int bits, int64_t* framesOut);

}  // namespace nigun
