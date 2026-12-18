#pragma once
#include <cstdio>
#include <string>
#include "Song.h"

namespace nigun {

// Streaming WAV writer (PCM 16/24 bit or 32-bit float). Header is rewritten on update()/close()
// so a file interrupted by a crash or power loss can be repaired (see repairWav).
class WavWriter {
public:
    bool open(const std::string& path, int channels, int bits, int sampleRate = kSampleRate);
    void write(const float* interleaved, int frames);
    void update();   // rewrite header with current length and flush to disk
    void close();
    int64_t frames() const { return frames_; }
    ~WavWriter() { close(); }
private:
    FILE* f_ = nullptr;
    int channels_ = 2, bits_ = 24, rate_ = kSampleRate;
    int64_t frames_ = 0;
};

// Reads PCM 8/16/24/32 or float32/64 WAV, any channel count, any rate; resamples to 48 kHz.
bool readWav(const std::string& path, SampleBuffer& out, std::string* err, int* originalRate = nullptr);
// Fixes the size fields of a WAV whose writer never closed it. Returns frame count or -1.
int64_t repairWav(const std::string& path);
// Writes a SampleBuffer as WAV.
bool writeWav(const std::string& path, const SampleBuffer& b, int bits, bool mono = false);

}  // namespace nigun
