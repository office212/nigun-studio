#include "Wav.h"
#include <vector>
#if defined(__ANDROID__) || defined(__linux__)
#include <unistd.h>
#endif

namespace nigun {

namespace {
void put16(FILE* f, uint16_t v) { fwrite(&v, 2, 1, f); }
void put32(FILE* f, uint32_t v) { fwrite(&v, 4, 1, f); }
void writeHeader(FILE* f, int ch, int bits, int rate, int64_t frames) {
    const bool fl = bits == 32;
    const uint32_t dataBytes = (uint32_t)std::min<int64_t>(frames * ch * (bits / 8), 0xFFFFFFF0LL);
    fseek(f, 0, SEEK_SET);
    fwrite("RIFF", 1, 4, f); put32(f, 36 + dataBytes); fwrite("WAVE", 1, 4, f);
    fwrite("fmt ", 1, 4, f); put32(f, 16); put16(f, fl ? 3 : 1); put16(f, (uint16_t)ch); put32(f, (uint32_t)rate);
    put32(f, (uint32_t)(rate * ch * (bits / 8))); put16(f, (uint16_t)(ch * (bits / 8))); put16(f, (uint16_t)bits);
    fwrite("data", 1, 4, f); put32(f, dataBytes);
}
}  // namespace

bool WavWriter::open(const std::string& path, int channels, int bits, int sampleRate) {
    close();
    f_ = fopen(path.c_str(), "wb+");
    if (!f_) return false;
    channels_ = channels; bits_ = bits; rate_ = sampleRate; frames_ = 0;
    writeHeader(f_, channels_, bits_, rate_, 0);
    return true;
}

void WavWriter::write(const float* x, int frames) {
    if (!f_ || frames <= 0) return;
    const int n = frames * channels_;
    if (bits_ == 32) {
        fwrite(x, sizeof(float), n, f_);
    } else if (bits_ == 16) {
        std::vector<int16_t> b(n);
        for (int i = 0; i < n; ++i) b[i] = (int16_t)std::lrint(clampf(x[i], -1.f, 1.f) * 32767.f);
        fwrite(b.data(), 2, n, f_);
    } else {
        std::vector<uint8_t> b((size_t)n * 3);
        for (int i = 0; i < n; ++i) {
            int32_t v = (int32_t)std::lrint(clampf(x[i], -1.f, 1.f) * 8388607.f);
            b[i * 3] = v & 0xff; b[i * 3 + 1] = (v >> 8) & 0xff; b[i * 3 + 2] = (v >> 16) & 0xff;
        }
        fwrite(b.data(), 1, b.size(), f_);
    }
    frames_ += frames;
}

void WavWriter::update() {
    if (!f_) return;
    long pos = ftell(f_);
    writeHeader(f_, channels_, bits_, rate_, frames_);
    fseek(f_, pos, SEEK_SET);
    fflush(f_);
#if defined(__ANDROID__) || defined(__linux__)
    fsync(fileno(f_));
#endif
}

void WavWriter::close() {
    if (!f_) return;
    writeHeader(f_, channels_, bits_, rate_, frames_);
    fflush(f_);
#if defined(__ANDROID__) || defined(__linux__)
    fsync(fileno(f_));
#endif
    fclose(f_);
    f_ = nullptr;
}

static bool resampleTo48k(std::vector<float>& ch, int rate) {
    if (rate == kSampleRate) return true;
    const double ratio = (double)rate / kSampleRate;
    const int64_t outN = (int64_t)((double)ch.size() / ratio);
    std::vector<float> out((size_t)outN);
    // windowed-sinc interpolation (16 taps), with anti-alias cutoff when downsampling
    const int taps = 16;
    const double cutoff = std::min(1.0, 1.0 / ratio) * 0.95;
    for (int64_t i = 0; i < outN; ++i) {
        double pos = i * ratio;
        int64_t c = (int64_t)pos;
        double acc = 0, wsum = 0;
        for (int k = -taps / 2 + 1; k <= taps / 2; ++k) {
            int64_t j = c + k;
            if (j < 0 || j >= (int64_t)ch.size()) continue;
            double x = (pos - (double)j);
            double sinc = std::fabs(x) < 1e-9 ? 1.0 : std::sin(3.14159265358979 * x * cutoff) / (3.14159265358979 * x * cutoff);
            double w = 0.5 + 0.5 * std::cos(3.14159265358979 * x / (taps / 2));
            acc += ch[(size_t)j] * sinc * w; wsum += sinc * w;
        }
        out[(size_t)i] = (float)(wsum != 0 ? acc / wsum : 0);
    }
    ch.swap(out);
    return true;
}

bool readWav(const std::string& path, SampleBuffer& out, std::string* err, int* originalRate) {
    FILE* f = fopen(path.c_str(), "rb");
    if (!f) { if (err) *err = "cannot open"; return false; }
    auto fail = [&](const char* m) { if (err) *err = m; fclose(f); return false; };
    char id[4]; uint32_t sz;
    if (fread(id, 1, 4, f) != 4 || std::memcmp(id, "RIFF", 4)) return fail("not RIFF");
    fread(&sz, 4, 1, f);
    if (fread(id, 1, 4, f) != 4 || std::memcmp(id, "WAVE", 4)) return fail("not WAVE");
    uint16_t fmt = 0, ch = 0, bits = 0; uint32_t rate = 0;
    bool haveFmt = false;
    std::vector<uint8_t> data;
    while (fread(id, 1, 4, f) == 4 && fread(&sz, 4, 1, f) == 1) {
        if (!std::memcmp(id, "fmt ", 4)) {
            std::vector<uint8_t> b(sz);
            if (fread(b.data(), 1, sz, f) != sz || sz < 16) return fail("bad fmt");
            std::memcpy(&fmt, &b[0], 2); std::memcpy(&ch, &b[2], 2); std::memcpy(&rate, &b[4], 4); std::memcpy(&bits, &b[14], 2);
            if (fmt == 0xFFFE && sz >= 26) std::memcpy(&fmt, &b[24], 2);  // WAVE_FORMAT_EXTENSIBLE subformat
            haveFmt = true;
        } else if (!std::memcmp(id, "data", 4)) {
            long here = ftell(f);
            fseek(f, 0, SEEK_END);
            long fileEnd = ftell(f);
            fseek(f, here, SEEK_SET);
            uint32_t avail = (uint32_t)std::max<long>(0, fileEnd - here);
            if (sz == 0 || sz > avail) sz = avail;   // tolerate unfinished recordings
            data.resize(sz);
            if (fread(data.data(), 1, sz, f) != sz) return fail("short data");
            break;
        } else {
            fseek(f, sz + (sz & 1), SEEK_CUR);
        }
    }
    fclose(f);
    if (!haveFmt || ch == 0 || rate == 0) { if (err) *err = "missing fmt"; return false; }
    const int bps = bits / 8;
    if (bps == 0) { if (err) *err = "bad bits"; return false; }
    const int64_t frames = (int64_t)data.size() / (bps * ch);
    std::vector<float> L((size_t)frames), R((size_t)frames);
    for (int64_t i = 0; i < frames; ++i) {
        for (int c = 0; c < std::min<int>(ch, 2); ++c) {
            const uint8_t* p = &data[(size_t)((i * ch + c) * bps)];
            float v = 0;
            if (fmt == 3 && bits == 32) { std::memcpy(&v, p, 4); }
            else if (fmt == 3 && bits == 64) { double d; std::memcpy(&d, p, 8); v = (float)d; }
            else if (bits == 8) v = (p[0] - 128) / 128.f;
            else if (bits == 16) { int16_t s; std::memcpy(&s, p, 2); v = s / 32768.f; }
            else if (bits == 24) { int32_t s = (p[0] | (p[1] << 8) | (p[2] << 16)); if (s & 0x800000) s |= ~0xFFFFFF; v = s / 8388608.f; }
            else if (bits == 32) { int32_t s; std::memcpy(&s, p, 4); v = s / 2147483648.f; }
            (c == 0 ? L : R)[(size_t)i] = v;
        }
        if (ch == 1) R[(size_t)i] = L[(size_t)i];
    }
    if (originalRate) *originalRate = (int)rate;
    resampleTo48k(L, (int)rate);
    resampleTo48k(R, (int)rate);
    out.left.swap(L); out.right.swap(R);
    out.frames = (int64_t)out.left.size();
    return true;
}

int64_t repairWav(const std::string& path) {
    FILE* f = fopen(path.c_str(), "rb+");
    if (!f) return -1;
    char id[4];
    if (fread(id, 1, 4, f) != 4 || std::memcmp(id, "RIFF", 4)) { fclose(f); return -1; }
    uint16_t ch = 0, bits = 0; uint32_t rate = 0;
    fseek(f, 22, SEEK_SET); fread(&ch, 2, 1, f); fread(&rate, 4, 1, f);
    fseek(f, 34, SEEK_SET); fread(&bits, 2, 1, f);
    fseek(f, 0, SEEK_END);
    long size = ftell(f);
    if (size < 44 || ch == 0 || bits == 0) { fclose(f); return -1; }
    int64_t frames = (size - 44) / (ch * (bits / 8));
    uint16_t fmt = bits == 32 ? 3 : 1;
    (void)fmt;
    writeHeader(f, ch, bits, (int)rate, frames);
    fclose(f);
    return frames;
}

bool writeWav(const std::string& path, const SampleBuffer& b, int bits, bool mono) {
    WavWriter w;
    if (!w.open(path, mono ? 1 : 2, bits)) return false;
    std::vector<float> buf(4096 * 2);
    for (int64_t i = 0; i < b.frames; i += 4096) {
        int n = (int)std::min<int64_t>(4096, b.frames - i);
        for (int k = 0; k < n; ++k) {
            if (mono) buf[k] = b.left[(size_t)(i + k)];
            else { buf[2 * k] = b.left[(size_t)(i + k)]; buf[2 * k + 1] = b.right[(size_t)(i + k)]; }
        }
        w.write(buf.data(), n);
    }
    w.close();
    return true;
}

}  // namespace nigun
