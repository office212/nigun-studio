// Convolution reverb: measured spaces (room, small hall, wedding hall, stone sanctuary) and a
// generated plate, played through a two-level partitioned FFT convolution on the reverb send bus.
//
// Design (all buffers allocated before the audio thread runs; process() never allocates or locks):
//  * Input: the send bus summed to mono, a 120 Hz low cut (the reverb does not muddy the bass), a
//    pre-delay line. Output: stereo (each space is a measured or decoded stereo pair).
//  * Head: uniformly partitioned overlap-save, 256-sample blocks (512-point real FFTs), covering the
//    first 4096 samples of the response. The wet signal is late by one block (5.3 ms), which the
//    pre-delay absorbs: a pre-delay of 5.3 ms or more is exact.
//  * Tail: 2048-sample blocks (4096-point FFTs) from sample 4096 on. A tail block's work (one
//    forward FFT, the multiply-accumulate of every tail partition, two inverse FFTs) is spread
//    evenly over the eight 256-sample head blocks that follow it, so no callback carries a burst;
//    its result is due 2048 samples after the block completes and is ready 256 samples early.
//  * Size: shortens the decay without re-computing the kernel, by weighting each partition with
//    an exponential envelope (piecewise constant at 5 ms / 43 ms steps inside a dense tail).
//  * Switching spaces (Renderer): the wet signal fades out (20 ms), the kernel is swapped at the next
//    tail boundary while silent, and the wet signal fades back in; the input history is kept, so the
//    new space rings at once with what was played before.
// Kernels are built off the audio thread by SpaceBank (decode the WAV asset, FFT every partition).
#pragma once
#include <atomic>
#include <memory>
#include <string>
#include <vector>
#include "Common.h"

namespace nigun {

// Real FFT of a power-of-two size n via a complex FFT of n/2 (precomputed twiddles and bit
// reversal). forward(): n reals -> n/2+1 bins (re, im). inverse(): bins -> n reals, scaled by 1/n.
class RealFft {
public:
    void init(int n);                       // allocates; not real-time
    int size() const { return n_; }
    void forward(const float* in, float* re, float* im);
    void inverse(const float* re, const float* im, float* out);
private:
    void cfft(float* re, float* im, bool inv);
    int n_ = 0, m_ = 0;
    std::vector<float> wr_, wi_;            // complex FFT twiddles (m/2)
    std::vector<float> tr_, ti_;            // real split twiddles e^{-2 pi i k / n}, k < m
    std::vector<int> rev_;
    std::vector<float> zr_, zi_;            // work
};

// Space ids (MP_BUS_A_TYPE): 0 is the algorithmic FDN reverb of Effects.h.
enum SpaceId : int { SPACE_CLASSIC = 0, SPACE_ROOM = 1, SPACE_SMALL_HALL = 2, SPACE_WEDDING_HALL = 3, SPACE_STONE = 4,
                     SPACE_PLATE = 5, SPACE_COUNT = 6 };
const char* spaceAsset(int id);             // "ir/room.wav" ...; "" for classic and plate

struct ConvKernel {
    static constexpr int kHeadB = 256, kHeadBins = kHeadB + 1, kHeadParts = 16;
    static constexpr int kTailN = 2048, kTailBins = kTailN + 1;
    static constexpr int kHeadLen = kHeadB * kHeadParts;            // 4096: where the tail starts
    int tailParts = 0;
    int length = 0;                          // samples
    float t60 = 1.f;                         // broadband decay of the response (s), measured at build time
    std::vector<float> hRe[2], hIm[2];       // head partitions [part * kHeadBins + bin]
    std::vector<float> tRe[2], tIm[2];       // tail partitions [part * kTailBins + bin]
    size_t bytes() const;
};
// Builds a kernel from a stereo response at 48 kHz (not real-time). Returns nullptr if empty.
ConvKernel* buildKernel(const float* L, const float* R, int frames);
// The generated plate: dense from the first millisecond, bright, 2.2 s; unit energy.
void generatePlate(std::vector<float>& L, std::vector<float>& R);
// Parses a WAV (PCM 16/24/32 or float32, mono or stereo, 48 kHz) held in memory.
bool parseWav48(const uint8_t* data, size_t size, std::vector<float>& L, std::vector<float>& R, std::string* err);

class SpaceBank {
public:
    static SpaceBank& instance();
    // Real-time safe: nullptr until loaded.
    const ConvKernel* get(int id) const {
        return (id > 0 && id < SPACE_COUNT) ? k_[id].load(std::memory_order_acquire) : nullptr;
    }
    void request(int id) {               // audio thread: ask the loader (one atomic or)
        if (id > 0 && id < SPACE_COUNT && !k_[id].load(std::memory_order_relaxed)) pending_.fetch_or(1u << id, std::memory_order_relaxed);
    }
    void requestAsync(int id);           // not real-time: queue a background load
    bool loadNow(int id);                // blocking (export, tests)
    int state(int id) const { return (id > 0 && id < SPACE_COUNT) ? state_[id].load() : -1; }   // 0 none, 1 loading, 2 ready, -1 failed
    size_t loadedBytes() const;
private:
    SpaceBank();
    ~SpaceBank();
    void loop();
    struct Impl;
    std::unique_ptr<Impl> impl_;
    std::atomic<const ConvKernel*> k_[SPACE_COUNT];
    std::atomic<int> state_[SPACE_COUNT];
    std::atomic<uint32_t> pending_{0};
};

class Convolver {
public:
    static constexpr int kMaxTailParts = 96;      // 4096 + 96 * 2048 samples = 4.2 s (the longest space is 2.9 s)
    static constexpr int kRing = 8192;
    Convolver();
    // Real-time safe. in: mono; outL/outR are overwritten with the wet signal. `kernel` may change
    // between calls (the caller fades around a change). size 0..1 (>= 0.7: natural length),
    // returns false when no kernel was given (outputs silence).
    void process(const float* in, float* outL, float* outR, int n, const ConvKernel* kernel, float size);
    void reset();                                  // clears history (memsets only)
    static constexpr int latency() { return ConvKernel::kHeadB; }
    // True once `k` is in use and everything still queued from the previous kernel has played out
    // (a new kernel takes over at the next tail boundary, up to 43 ms after it was given, and the
    // old kernel's last tail block plays for 48 ms more): the caller keeps the wet signal silent
    // until then, so the hand-over is never heard.
    bool settledOn(const ConvKernel* k) const { return k_ == k && !next_ && readIdx_ >= settleIdx_; }
private:
    void headBlock();
    void tailStep(int step);
    void updateWeights(float size);
    const ConvKernel* k_ = nullptr;      // kernel of the current tail period
    const ConvKernel* next_ = nullptr;
    RealFft fftH_, fftT_;
    // head
    std::vector<float> win_;             // 512: [previous block, current block]
    int fill_ = 0;
    std::vector<float> fdlRe_, fdlIm_;   // kHeadParts x kHeadBins
    int fdlPos_ = 0;
    std::vector<float> yRe_, yIm_, yT_;  // accumulators / time-domain scratch (tail sized)
    // tail
    std::vector<float> tIn_, tWin_;      // 2048 being filled, 4096 window of the completed block
    int tFill_ = 0;
    std::vector<float> tfRe_, tfIm_;     // kMaxTailParts x kTailBins
    int tfPos_ = 0;
    std::vector<float> taRe_[2], taIm_[2];
    int step_ = -1;                      // 0..7 while a tail block is being computed
    int64_t tailBlock_ = 0;              // index of the tail block being computed
    // output ring, indexed by convolution output index
    std::vector<float> ring_[2];
    int64_t readIdx_ = -(int64_t)ConvKernel::kHeadB;   // output index of the next sample read
    int64_t headIdx_ = 0;                // head blocks completed
    int64_t settleIdx_ = 0;              // output index from which only the current kernel sounds
    // size envelope
    float wSize_ = -1.f; const ConvKernel* wFor_ = nullptr;
    float hW_[ConvKernel::kHeadParts];
    float tW_[kMaxTailParts];
};

}  // namespace nigun
