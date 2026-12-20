#include "SampleSet.h"
#include <chrono>
#include <cstdlib>
#include <condition_variable>
#include <cstdio>
#include <mutex>
#include <thread>

// stb_vorbis v1.25 (Sean Barrett, public domain / MIT, see third_party/stb_vorbis.c). Compiled here
// as part of this translation unit so every build (Android, host JNI, engine tests) uses it.
#if defined(__clang__)
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Wunused-value"
#pragma clang diagnostic ignored "-Wunused-function"
#elif defined(__GNUC__)
#pragma GCC diagnostic push
#pragma GCC diagnostic ignored "-Wunused-value"
#pragma GCC diagnostic ignored "-Wunused-function"
#pragma GCC diagnostic ignored "-Wmaybe-uninitialized"
#endif
#define STB_VORBIS_NO_STDIO
#define STB_VORBIS_NO_PUSHDATA_API
#include "third_party/stb_vorbis.c"
#if defined(__clang__)
#pragma clang diagnostic pop
#elif defined(__GNUC__)
#pragma GCC diagnostic pop
#endif
#undef L
#undef C
#undef R

namespace nigun {

const char* samplePackAsset(int id) {
    switch (id) {
        case 1: return "samples/piano_grand.nsp";
        case 2: return "samples/strings_ensemble.nsp";
        case 3: return "samples/percussion.nsp";
        case 4: return "samples/guitar_nylon.nsp";
        case 5: return "samples/clarinet.nsp";
        case 6: return "samples/guitar_steel.nsp";
        case 7: return "samples/violin_solo.nsp";
        case 8: return "samples/cello_solo.nsp";
        case 9: return "samples/strings_pizz.nsp";
        case 10: return "samples/bass_upright.nsp";
        case 11: return "samples/bass_electric.nsp";
        case 12: return "samples/trumpet.nsp";
        case 13: return "samples/sax_tenor.nsp";
        case 14: return "samples/sax_alto.nsp";
        case 15: return "samples/accordion.nsp";
        case 16: return "samples/qanun_rec.nsp";
        case 17: return "samples/ney_rec.nsp";
        case 18: return "samples/darbuka_metal.nsp";
        default: return "";
    }
}

const SampleZone* SampleSet::find(int key, int vel127, uint32_t rr) const {
    // Zones are few (tens to a few hundred): a linear scan on note-on is cheap and allocation free.
    const SampleZone* first = nullptr;
    int count = 0;
    for (const auto& z : zones) {
        if (key < z.loKey || key > z.hiKey || vel127 < z.loVel || vel127 > z.hiVel) continue;
        if (!first) first = &z;
        if (z.rrCount <= 1) return &z;
        if ((int)(rr % z.rrCount) == z.rrIndex) return &z;
        ++count;
    }
    if (first) return first;
    // velocity outside every range for this key: take the nearest velocity layer
    const SampleZone* best = nullptr;
    int bestD = 1 << 30;
    for (const auto& z : zones) {
        if (key < z.loKey || key > z.hiKey) continue;
        int d = vel127 < z.loVel ? z.loVel - vel127 : vel127 - z.hiVel;
        if (d < bestD) { bestD = d; best = &z; }
    }
    (void)count;
    return best;
}

bool SampleSet::hasKey(int key) const {
    for (const auto& z : zones) if (key >= z.loKey && key <= z.hiKey) return true;
    return false;
}

namespace {
struct Reader {
    const uint8_t* p; size_t n, pos = 0; bool ok = true;
    uint32_t u32() { if (pos + 4 > n) { ok = false; return 0; } uint32_t v = p[pos] | p[pos + 1] << 8 | p[pos + 2] << 16 | (uint32_t)p[pos + 3] << 24; pos += 4; return v; }
    float f32() { uint32_t v = u32(); float f; std::memcpy(&f, &v, 4); return f; }
    uint8_t u8() { if (pos + 1 > n) { ok = false; return 0; } return p[pos++]; }
};
}  // namespace

SampleSet* decodeSamplePack(const uint8_t* data, size_t size, std::string* err, int threads) {
    auto fail = [&](const char* m) -> SampleSet* { if (err) *err = m; return nullptr; };
    if (!data || size < 24 || std::memcmp(data, "NSPK", 4) != 0) return fail("not a sample pack");
    Reader r{data, size, 4};
    const uint32_t version = r.u32();
    if (version != 1) return fail("unsupported pack version");
    const uint32_t ns = r.u32(), nz = r.u32();
    if (ns == 0 || ns > 4096 || nz == 0 || nz > 8192) return fail("bad counts");
    std::unique_ptr<SampleSet> set(new SampleSet());
    set->flags = r.u32();
    set->gain = r.f32();
    struct Entry { uint32_t off, len, ls, le; };
    std::vector<Entry> ent(ns);
    for (auto& e : ent) { e.off = r.u32(); e.len = r.u32(); e.ls = r.u32(); e.le = r.u32(); }
    set->zones.resize(nz);
    for (auto& z : set->zones) {
        z.loKey = r.u8(); z.hiKey = r.u8(); z.loVel = r.u8(); z.hiVel = r.u8();
        z.root = r.u8(); z.rrCount = r.u8(); z.rrIndex = r.u8(); z.flags = r.u8();
        z.choke = (int8_t)r.u8(); r.u8(); r.u8(); r.u8();
        z.sample = r.u32();
        z.tuneCents = r.f32(); z.gain = r.f32(); z.velGainLo = r.f32(); z.pan = r.f32(); z.decay = r.f32();
        if (z.sample >= ns) return fail("zone points past the samples");
        if (z.rrCount == 0) z.rrCount = 1;
    }
    if (!r.ok) return fail("truncated header");
    for (auto& e : ent) if ((size_t)e.off + e.len > size || e.len < 28) return fail("sample data out of range");

    set->samples.resize(ns);
    std::atomic<int> next{0};
    std::atomic<bool> bad{false};
    auto work = [&]() {
        for (;;) {
            int i = next.fetch_add(1);
            if (i >= (int)ns || bad.load()) return;
            int ch = 0, sr = 0;
            short* out = nullptr;
            int frames = stb_vorbis_decode_memory(data + ent[i].off, (int)ent[i].len, &ch, &sr, &out);
            if (frames <= 0 || !out || ch < 1 || ch > 2 || sr < 8000) { if (out) std::free(out); bad = true; return; }
            SampleData& s = set->samples[i];
            s.channels = ch;
            s.frames = frames;
            s.pcm.assign(out, out + (size_t)frames * ch);
            std::free(out);
            s.rateRatio = (float)sr / (float)kSampleRate;
            s.loopStart = ent[i].ls; s.loopEnd = ent[i].le;
            if (s.loopEnd > (int64_t)frames || s.loopEnd <= s.loopStart + 16) s.loopStart = s.loopEnd = 0;
        }
    };
    threads = std::max(1, std::min(threads, 8));
    std::vector<std::thread> pool;
    for (int t = 1; t < threads; ++t) pool.emplace_back(work);
    work();
    for (auto& t : pool) t.join();
    if (bad) return fail("an Ogg stream did not decode");
    for (auto& s : set->samples) set->bytes += s.pcm.size() * sizeof(int16_t);
    return set.release();
}

// ---------------------------------------------------------------- bank
struct SampleSetBank::Impl {
    std::mutex m;
    std::condition_variable cv;
    std::thread loader;
    bool quit = false;
    uint32_t queued = 0;
    Reader reader = nullptr;
    void* readerCtx = nullptr;
    std::string dir;
    std::vector<std::unique_ptr<SampleSet>> owned;
    std::mutex loadM;   // one load at a time (loader thread and loadNow)
};

SampleSetBank& SampleSetBank::instance() { static SampleSetBank b; return b; }

SampleSetBank::SampleSetBank() : impl_(new Impl()) {
    for (auto& s : sets_) s.store(nullptr);
    for (auto& s : state_) s.store(0);
    const char* env = std::getenv("NIGUN_ASSET_DIR");
    if (env && *env) impl_->dir = env;
}

SampleSetBank::~SampleSetBank() {
    {
        std::lock_guard<std::mutex> g(impl_->m);
        impl_->quit = true;
    }
    impl_->cv.notify_all();
    if (impl_->loader.joinable()) impl_->loader.join();
}

void SampleSetBank::setReader(Reader r, void* ctx) {
    std::lock_guard<std::mutex> g(impl_->m);
    impl_->reader = r; impl_->readerCtx = ctx;
    for (auto& st : state_) if (st.load() == -1) st.store(0);   // a load that failed for want of a source may now succeed
}
void SampleSetBank::setDirectory(const std::string& dir) {
    std::lock_guard<std::mutex> g(impl_->m);
    impl_->dir = dir;
    for (auto& st : state_) if (st.load() == -1) st.store(0);
}
std::string SampleSetBank::directory() const {
    std::lock_guard<std::mutex> g(impl_->m);
    return impl_->dir;
}
size_t SampleSetBank::loadedBytes() const {
    size_t b = 0;
    for (auto& s : sets_) if (const SampleSet* x = s.load()) b += x->bytes;
    return b;
}

bool SampleSetBank::readPack(int id, std::vector<uint8_t>& out) {
    const char* name = samplePackAsset(id);
    if (!*name) return false;
    Reader rd; void* ctx; std::string dir;
    {
        std::lock_guard<std::mutex> g(impl_->m);
        rd = impl_->reader; ctx = impl_->readerCtx; dir = impl_->dir;
    }
    if (rd && rd(ctx, name, out)) return true;
    // directory: the configured one, then the source tree (host tests run from app/ or the repo root)
    const std::string tries[] = {dir, "src/main/assets", "app/src/main/assets", "../app/src/main/assets"};
    for (const auto& d : tries) {
        if (d.empty()) continue;
        std::string path = d + "/" + name;
        FILE* f = std::fopen(path.c_str(), "rb");
        if (!f) continue;
        std::fseek(f, 0, SEEK_END);
        long n = std::ftell(f);
        std::fseek(f, 0, SEEK_SET);
        if (n <= 0) { std::fclose(f); continue; }
        out.resize((size_t)n);
        size_t got = std::fread(out.data(), 1, (size_t)n, f);
        std::fclose(f);
        if (got == (size_t)n) return true;
    }
    return false;
}

void SampleSetBank::install(int id, SampleSet* set) {
    if (id <= 0 || id >= kMaxSampleSets || !set) { delete set; return; }
    std::lock_guard<std::mutex> g(impl_->m);
    impl_->owned.emplace_back(set);
    sets_[id].store(set, std::memory_order_release);
    state_[id].store(2);
}

bool SampleSetBank::loadNow(int id) {
    if (id <= 0 || id >= kMaxSampleSets) return false;
    std::lock_guard<std::mutex> lg(impl_->loadM);
    if (sets_[id].load()) return true;
    if (state_[id].load() == -1) return false;   // failed before: don't retry on every note
    state_[id].store(1);
    std::vector<uint8_t> bytes;
    if (!readPack(id, bytes)) { state_[id].store(-1); return false; }
    std::string err;
    SampleSet* s = decodeSamplePack(bytes.data(), bytes.size(), &err);
    if (!s) { std::fprintf(stderr, "nigun: sample pack %d: %s\n", id, err.c_str()); state_[id].store(-1); return false; }
    install(id, s);
    return true;
}

void SampleSetBank::loaderLoop() {
    std::unique_lock<std::mutex> lk(impl_->m);
    while (!impl_->quit) {
        uint32_t want = impl_->queued | pending_.exchange(0, std::memory_order_relaxed);
        impl_->queued = 0;
        if (want) {
            lk.unlock();
            for (int id = 1; id < kMaxSampleSets; ++id) if (want & (1u << id)) loadNow(id);
            lk.lock();
            continue;
        }
        // the audio thread cannot notify: poll its request bits a few times a second
        impl_->cv.wait_for(lk, std::chrono::milliseconds(40));
    }
}

void SampleSetBank::start() {
    std::lock_guard<std::mutex> g(impl_->m);
    if (!impl_->loader.joinable() && !impl_->quit) impl_->loader = std::thread([this] { loaderLoop(); });
}

void SampleSetBank::requestAsync(int id) {
    if (id <= 0 || id >= kMaxSampleSets || sets_[id].load() || state_[id].load() == -1) return;
    {
        std::lock_guard<std::mutex> g(impl_->m);
        impl_->queued |= 1u << id;
        if (!impl_->loader.joinable() && !impl_->quit) impl_->loader = std::thread([this] { loaderLoop(); });
    }
    impl_->cv.notify_all();
}

}  // namespace nigun
