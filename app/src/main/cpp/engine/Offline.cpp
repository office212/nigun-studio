#include "Offline.h"
#include <memory>
#include "Wav.h"

namespace nigun {

namespace {
template <typename Sink>
bool runOffline(const OfflineRequest& r, Sink&& sink) {
    if (!r.song || !r.params || !r.pool || r.endTick <= r.startTick) return false;
    auto params = std::make_unique<ParamStore>();
    params->copyFrom(*r.params);
    params->master[MP_METRONOME_ON].store(0.f);
    params->master[MP_MONITOR_ON].store(0.f);
    params->master[MP_OUTPUT_PROFILE].store(0.f);   // an export is never made for the phone speaker
    if (!r.limiter) params->master[MP_LIMITER_ON].store(0.f);
    auto ren = std::make_unique<Renderer>(params.get(), r.pool, false);
    for (auto& t : r.song->tracks) {
        ren->ensureTrack(t.slot);
        // an export must not miss notes while a sample pack loads: load what the song uses first
        const int kind = (int)params->track[t.slot][TP_KIND].load();
        const int sid = (int)(params->track[t.slot][TP_SMP_SET].load() + 0.5f);
        if (sid > 0 && (kind == KIND_SAMPLED || kind == KIND_DRUMS)) SampleSetBank::instance().loadNow(sid);
    }
    // likewise the reverb's space
    const int space = (int)(params->master[MP_BUS_A_TYPE].load() + 0.5f);
    if (space > 0) SpaceBank::instance().loadNow(space);
    ren->setSong(r.song);
    ren->setMetronomeEnabled(false);
    ren->setSolo(r.soloSlot);
    ren->setMasterEnabled(r.masterChain);
    ren->setLoop(false, 0, 0);
    ren->play((double)r.startTick, 0);
    const double spt = ren->samplesPerTick();
    const int64_t musicFrames = (int64_t)std::ceil((double)(r.endTick - r.startTick) * spt);
    const int64_t total = musicFrames + (int64_t)(r.tailSeconds * kSampleRate);
    const int block = 1024;
    std::vector<float> L(block), R(block);
    int64_t done = 0;
    while (done < total) {
        if (r.cancel && r.cancel->load()) return false;
        int n = (int)std::min<int64_t>(block, total - done);
        if (ren->playing() && done + n > musicFrames) {
            int first = (int)(musicFrames - done);
            if (first > 0) ren->process(L.data(), R.data(), first);
            ren->stop();
            ren->process(L.data() + std::max(0, first), R.data() + std::max(0, first), n - std::max(0, first));
        } else {
            ren->process(L.data(), R.data(), n);
        }
        sink(L.data(), R.data(), n);
        done += n;
        if (r.progress) r.progress->store((float)done / (float)total);
    }
    return true;
}
}  // namespace

bool renderOfflineToBuffer(const OfflineRequest& r, std::vector<float>& L, std::vector<float>& R) {
    L.clear(); R.clear();
    return runOffline(r, [&](const float* l, const float* rr, int n) {
        L.insert(L.end(), l, l + n);
        R.insert(R.end(), rr, rr + n);
    });
}

bool renderOfflineToWav(const OfflineRequest& r, const std::string& path, int bits, int64_t* framesOut) {
    WavWriter w;
    if (!w.open(path, 2, bits)) return false;
    std::vector<float> inter;
    bool ok = runOffline(r, [&](const float* l, const float* rr, int n) {
        inter.resize((size_t)n * 2);
        for (int i = 0; i < n; ++i) { inter[2 * i] = l[i]; inter[2 * i + 1] = rr[i]; }
        w.write(inter.data(), n);
    });
    if (framesOut) *framesOut = w.frames();
    w.close();
    return ok;
}

}  // namespace nigun
