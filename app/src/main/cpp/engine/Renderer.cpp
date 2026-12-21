#include "Renderer.h"
#include <cstdio>

namespace nigun {

// Wet level of the convolution spaces (their responses have unit energy): matched to the classic
// reverb at its default size, so a send sounds as loud whichever space plays (engine test
// reverb_spaces_match_level).
static constexpr float kConvWetGain = 0.5f;
// Speaker profile: +2 dB into the limiter.
static const float kSpeakerDrive = 1.2589254f;

ParamStore::ParamStore() {
    for (auto& t : track)
        for (int i = 0; i < TP_COUNT; ++i) t[i].store(trackParamInfo(i).def, std::memory_order_relaxed);
    for (int i = 0; i < MP_COUNT; ++i) master[i].store(masterParamInfo(i).def, std::memory_order_relaxed);
}
void ParamStore::copyFrom(const ParamStore& o) {
    for (int t = 0; t < kMaxTracks; ++t)
        for (int i = 0; i < TP_COUNT; ++i) track[t][i].store(o.track[t][i].load(std::memory_order_relaxed), std::memory_order_relaxed);
    for (int i = 0; i < MP_COUNT; ++i) master[i].store(o.master[i].load(std::memory_order_relaxed), std::memory_order_relaxed);
}

TrackState::TrackState() {
    volL.setTime(0.01f); volR.setTime(0.01f);
    sendA.setTime(0.01f); sendB.setTime(0.01f);
    for (int i = 0; i < TP_COUNT; ++i) p[i] = trackParamInfo(i).def;
}

Renderer::Renderer(ParamStore* params, SamplePool* pool, bool realtime)
    : params_(params), pool_(pool), realtime_(realtime) {
    for (auto& t : trackPtr_) t.store(nullptr);
    // live playing: the master limiter looks 1 ms ahead instead of 3 (2 ms less touch-to-sound latency;
    // docs/PERFORMANCE.md section 1). Exports (realtime = false) keep the 3 ms window.
    if (realtime_) limiter_.setLookahead(Limiter::kLiveLook);
    masterVol_.setTime(0.02f);
    masterVol_.reset(1.f);
    std::memset(scope, 0, sizeof(scope));
    for (int i = 0; i < MP_COUNT; ++i) mp_[i] = masterParamInfo(i).def;
    preMem_.assign(8192, 0.f);
    pre_.init(preMem_.data(), 8192);
    preSm_.setTime(0.05f);
    convHp_.setHighpass(120.f, 0.6f);
    for (int c = 0; c < 2; ++c) {
        spkHp_[0][c].setHighpass(165.f, 0.54f);    // 4th-order Butterworth (two stages, Q 0.54 and 1.31)
        spkHp_[1][c].setHighpass(165.f, 1.31f);
        spkPres_[c].setPeak(3000.f, 1.5f, 0.7f);
    }
    spkSideHp_.setHighpass(220.f, 0.71f);
}

Renderer::~Renderer() = default;

bool Renderer::ensureTrack(int slot) {
    if (slot < 0 || slot >= kMaxTracks) return false;
    if (tracks_[slot]) return true;
    tracks_[slot].reset(new TrackState());
    for (int i = 0; i < TP_COUNT; ++i) tracks_[slot]->p[i] = params_->track[slot][i].load(std::memory_order_relaxed);
    trackPtr_[slot].store(tracks_[slot].get(), std::memory_order_release);
    return true;
}

void Renderer::setSong(const Song* song) {
    song_ = song;
    for (auto& tp : trackPtr_) {
        TrackState* ts = tp.load(std::memory_order_acquire);
        if (ts) { ts->dirtyCursor = true; ts->inst.releaseAll(true); }
    }
}

void Renderer::play(double fromTick, int countInBars) {
    const int64_t bar = song_ ? song_->barTicks() : (int64_t)kPPQ * 4;
    countInEnd_ = countInBars > 0 ? fromTick : -1e18;
    tick_ = fromTick - (double)countInBars * (double)bar;
    incl_ = tick_;
    playing_ = true;
    captureBegan_ = false;
    for (auto& tp : trackPtr_) if (TrackState* ts = tp.load(std::memory_order_acquire)) ts->dirtyCursor = true;
}

void Renderer::stop() {
    playing_ = false;
    countInEnd_ = -1e18;
    captureOn_ = false;
    for (auto& tp : trackPtr_) if (TrackState* ts = tp.load(std::memory_order_acquire)) ts->inst.releaseAll(true);
}

void Renderer::seek(double tick) {
    tick_ = tick;
    incl_ = tick;
    for (auto& tp : trackPtr_)
        if (TrackState* ts = tp.load(std::memory_order_acquire)) { ts->dirtyCursor = true; ts->inst.releaseAll(true); }
}

void Renderer::resetAll() {
    for (auto& tp : trackPtr_) {
        TrackState* ts = tp.load(std::memory_order_acquire);
        if (!ts) continue;
        ts->inst.killAll(); ts->eq.reset(); ts->comp.reset(); ts->filter.reset(); ts->delay.clear(); ts->reverb.clear(); ts->rotary.reset();
        ts->silentSlices = 0;
    }
    busA_.clear(); busB_.clear(); loudness_.reset();
    conv_.reset(); pre_.clear(); convHp_.reset(); damp_[0].reset(); damp_[1].reset();
}

double Renderer::samplesPerTick() const {
    float tempo = clampf(params_->master[MP_TEMPO].load(std::memory_order_relaxed), 30.f, 300.f);
    return (double)kSampleRate * 60.0 / ((double)tempo * kPPQ);
}

int Renderer::activeVoiceCount() const {
    int c = 0;
    for (auto& tp : trackPtr_) if (TrackState* ts = tp.load(std::memory_order_acquire)) c += ts->inst.activeVoices();
    return c;
}

void Renderer::voiceStats(uint32_t out[4]) const {
    out[0] = out[1] = out[2] = out[3] = 0;
    for (auto& tp : trackPtr_)
        if (TrackState* ts = tp.load(std::memory_order_acquire)) {
            const Instrument::Stats& s = ts->inst.stats();
            out[0] += s.steals; out[1] += s.attackSteals; out[2] += s.hardSteals; out[3] += s.fallbackNotes;
        }
}

float Renderer::eqResponseDb(int slot, float freq) {
    TrackState* ts = (slot >= 0 && slot < kMaxTracks) ? trackPtr_[slot].load(std::memory_order_acquire) : nullptr;
    return ts ? ts->eq.responseDb(freq) : 0.f;
}

void Renderer::handleLive(const LiveEvent& e) {
    if (e.type == LiveEvent::Tune) {
        if (e.track == 255) { liveTuneMask_ = 0; return; }
        if (e.track < 12) { liveTune_[e.track] = clampf(e.value, -200.f, 200.f); liveTuneMask_ |= (uint16_t)(1u << e.track); }
        // every instrument takes it now (the next block would too): the note that follows sounds retuned
        for (auto& tp : trackPtr_) if (TrackState* ts = tp.load(std::memory_order_acquire)) ts->inst.setTuning(currentTuning());
        return;
    }
    if (e.type == LiveEvent::AllOff) {
        if (realtime_) arranger_.playerAllOff();
        for (auto& tp : trackPtr_) if (TrackState* ts = tp.load(std::memory_order_acquire)) { ts->inst.releaseAll(false); ts->bend = 0; }
        return;
    }
    // the band listens to the Play screen's own instrument (its energy, its phrases: engine/Arranger.h)
    if (realtime_ && e.track == kLiveSlot && (e.type == LiveEvent::NoteOn || e.type == LiveEvent::NoteOff))
        arranger_.playerNote(e.note, e.value, e.type == LiveEvent::NoteOn && e.value > 0.f);
    if (e.track >= kMaxTracks) return;
    TrackState* ts = trackPtr_[e.track].load(std::memory_order_acquire);
    if (!ts) return;
    for (int i = 0; i < TP_COUNT; ++i) ts->p[i] = params_->track[e.track][i].load(std::memory_order_relaxed);
    ts->applyLiveOverrides();
    if (song_ || arranger_.tuningOverride() || liveTuneMask_) ts->inst.setTuning(currentTuning());
    const TrackData* td = (song_ && song_->slotToIndex[e.track] >= 0) ? &song_->tracks[song_->slotToIndex[e.track]] : nullptr;
    int sid = td ? td->sampleId : -1;
    const SampleBuffer* smp = (sid >= 0 && sid < kMaxSamples) ? pool_->slot[sid].load(std::memory_order_acquire) : nullptr;
    switch (e.type) {
        case LiveEvent::NoteOn: ts->inst.noteOn(e.note, e.value, true, ts->p, smp, td); ts->silentSlices = 0; break;
        case LiveEvent::NoteOff: ts->inst.noteOff(e.note, true, ts->p); break;
        case LiveEvent::Bend: ts->bend = e.value; break;
        case LiveEvent::Expression: ts->expr = clampf(e.value, 0.f, 1.5f); break;
        case LiveEvent::Mod: ts->mod = clampf(e.value, -1.f, 1.f); break;
        case LiveEvent::Sustain: ts->inst.setSustain(e.value > 0.5f, ts->p); break;
        case LiveEvent::Trill: ts->trill = clampf(e.value, -12.f, 12.f); if (ts->trill == 0.f) ts->trillPh = 0.f; break;
        case LiveEvent::Vibrato: ts->vibrato = clampf(e.value, 0.f, 2.f); break;
        case LiveEvent::Slide: ts->slide = clampf(e.value, 0.f, 2.f); break;
        default: break;
    }
    if (recordMidi_ && playing_ && tick_ >= countInEnd_ && (e.type == LiveEvent::NoteOn || e.type == LiveEvent::NoteOff)) {
        double spt = samplesPerTick();
        RecordedEvent r{(int64_t)std::llround(std::max(0.0, tick_ - latencyFrames_ / spt)), e.track, e.note,
                        (uint8_t)(e.type == LiveEvent::NoteOn ? 1 : 0), e.value};
        recEvents_.push(r);
    }
}

void Renderer::process(float* outL, float* outR, int frames, const float* input) {
    ScopedNoDenormals ftz;
    int done = 0;
    while (done < frames) {
        int n = std::min(kMaxBlock, frames - done);
        if (realtime_) {
            // the band's commands land on the first frame of the slice; a linked transport start
            // cuts the slice so the song starts on exactly the band's frame
            arranger_.beginSlice();
            int f = arranger_.framesUntilLink(samplesPerTick());
            if (f == 0) { play((double)arranger_.linkTick(), 0); arranger_.linkDone(); }
            else if (f > 0 && f < n) n = f;
            // a modulation cuts the slice too: its tuning starts exactly on the bar line
            const int g = arranger_.framesUntilModulation(samplesPerTick());
            if (g > 0 && g < n) n = g;
        }
        renderSlice(outL + done, outR + done, n, input ? input + done : nullptr);
        done += n;
    }
}

void Renderer::relocateCursors(double tick) {
    if (!song_) return;
    for (auto& td : song_->tracks) {
        TrackState* ts = trackPtr_[td.slot].load(std::memory_order_acquire);
        if (!ts) continue;
        auto it = std::lower_bound(td.events.begin(), td.events.end(), tick,
                                   [](const SeqEvent& e, double t) { return (double)e.tick < t; });
        ts->cursor = (size_t)(it - td.events.begin());
        ts->dirtyCursor = false;
    }
}

void Renderer::renderSlice(float* outL, float* outR, int n, const float* input) {
    for (int i = 0; i < MP_COUNT; ++i) mp_[i] = params_->master[i].load(std::memory_order_relaxed);
    const double spt = (double)kSampleRate * 60.0 / ((double)clampf(mp_[MP_TEMPO], 30.f, 300.f) * kPPQ);

    // ---- split the slice into transport segments (a loop wrap starts a new segment)
    Segment segs[4];
    int nseg = 0;
    if (playing_) {
        double t = tick_;
        double incl = std::min(incl_, tick_);
        int f = 0;
        while (f < n && nseg < 4) {
            int remain = n - f;
            double endTick = t + remain / spt;
            bool wrap = false;
            int fr = remain;
            if (loopOn_ && loopEnd_ > loopStart_ && t >= countInEnd_ && t < (double)loopEnd_ && endTick >= (double)loopEnd_) {
                double framesToEnd = ((double)loopEnd_ - t) * spt;
                int fe = (int)std::ceil(framesToEnd - 1e-9);
                if (fe < 1) fe = 1;
                if (fe <= remain) { fr = fe; wrap = true; }
            }
            double t1 = t + fr / spt;
            segs[nseg++] = {f, fr, t, wrap ? (double)loopEnd_ : t1, wrap, incl};
            t = wrap ? (double)loopStart_ + (t1 - (double)loopEnd_) : t1;
            // after a wrap the segment starts a fraction of a frame past loopStart; events exactly
            // on loopStart still belong to it
            incl = wrap ? (double)loopStart_ : t;
            f += fr;
        }
        tick_ = t;
        incl_ = incl;
    }

    // the song (or a modulation) has caught up with what the player retuned live: it rules again
    if (liveTuneMask_) {
        const float* o = arranger_.tuningOverride();
        const float* base = o ? o : (song_ ? song_->tuningCents : nullptr);
        if (base) for (int i = 0; i < 12; ++i)
            if (((liveTuneMask_ >> i) & 1) && std::fabs(base[i] - liveTune_[i]) < 0.02f) liveTuneMask_ &= (uint16_t)~(1u << i);
    }
    if (realtime_) {
        arranger_.run(n, spt);
        // the project has caught up with a modulation (its committed tuning is the modulation's): the song's tuning rules again
        if (const float* o = arranger_.tuningOverride()) {
            bool same = song_ != nullptr;
            for (int i = 0; i < 12 && same; ++i) same = std::fabs(song_->tuningCents[i] - o[i]) < 0.02f;
            if (same) arranger_.clearTuningOverride();
        }
        if (recordMidi_ && playing_ && nseg > 0) recordBand(segs, nseg, spt);
    }

    std::memset(mixL_, 0, sizeof(float) * n); std::memset(mixR_, 0, sizeof(float) * n);
    std::memset(aL_, 0, sizeof(float) * n); std::memset(aR_, 0, sizeof(float) * n);
    std::memset(bL_, 0, sizeof(float) * n); std::memset(bR_, 0, sizeof(float) * n);

    // Only tracks of the current song take part in solo: a slot whose track was deleted keeps its
    // last parameter values in the store and must not silence the rest of the mix.
    bool anySolo = false;
    for (int s = 0; s < kMaxTracks; ++s)
        if (trackPtr_[s].load(std::memory_order_relaxed) && (!song_ || song_->slotToIndex[s] >= 0) &&
            params_->track[s][TP_SOLO].load(std::memory_order_relaxed) > 0.5f) anySolo = true;

    for (int s = 0; s < kMaxTracks; ++s) {
        TrackState* ts = trackPtr_[s].load(std::memory_order_acquire);
        if (!ts) continue;
        const TrackData* td = (song_ && song_->slotToIndex[s] >= 0) ? &song_->tracks[song_->slotToIndex[s]] : nullptr;
        for (int i = 0; i < TP_COUNT; ++i) ts->p[i] = params_->track[s][i].load(std::memory_order_relaxed);
        if (td && playing_ && nseg > 0 && segs[0].tick0 >= 0.0)
            for (auto& lane : td->lanes)
                if (!lane.points.empty()) ts->p[lane.param] = lane.valueAt(segs[0].tick0);
        ts->applyLiveOverrides();
        ts->inst.setTuning(currentTuning());
        if (ts->dirtyCursor && song_) {
            if (td) {
                double at = nseg > 0 ? segs[0].tick0 : tick_;
                auto it = std::lower_bound(td->events.begin(), td->events.end(), at,
                                           [](const SeqEvent& e, double t) { return (double)e.tick < t; });
                ts->cursor = (size_t)(it - td->events.begin());
            }
            ts->dirtyCursor = false;
        }
        std::memset(tL_, 0, sizeof(float) * n); std::memset(tR_, 0, sizeof(float) * n);
        const bool perf = s >= kLiveSlot && !td;   // live instrument / band part: not in the song
        if (perf && s >= kBandFirstSlot && realtime_)
            renderTrack(*ts, td, segs, nseg, tL_, tR_, n, arranger_.events(s - kBandFirstSlot), arranger_.eventCount(s - kBandFirstSlot));
        else
            renderTrack(*ts, td, segs, nseg, tL_, tR_, n);

        // ---- insert effects
        const float* p = ts->p;
        bool quiet = ts->inst.activeVoices() == 0;
        if (quiet) {
            float pk = 0.f;
            for (int i = 0; i < n; ++i) pk = std::max(pk, std::fabs(tL_[i]) + std::fabs(tR_[i]));
            quiet = pk < 1e-7f;
        }
        ts->silentSlices = quiet ? ts->silentSlices + 1 : 0;
        // after ~5 s of silence the effect tails have died away: skip the chain to save CPU
        if (ts->silentSlices > (5 * kSampleRate) / kMaxBlock) {
            trackMeters[s].peakL.store(0.f, std::memory_order_relaxed);
            continue;
        }
        if (p[TP_EQ_ON] > 0.5f) {
            ts->eq.update(p[TP_EQ_LOW_F], p[TP_EQ_LOW_G], p[TP_EQ_MID1_F], p[TP_EQ_MID1_G], p[TP_EQ_MID1_Q],
                          p[TP_EQ_MID2_F], p[TP_EQ_MID2_G], p[TP_EQ_MID2_Q], p[TP_EQ_HIGH_F], p[TP_EQ_HIGH_G]);
            ts->eq.process(tL_, tR_, n);
        }
        if (p[TP_COMP_ON] > 0.5f) {
            ts->comp.process(tL_, tR_, n, p[TP_COMP_THRESH], p[TP_COMP_RATIO], p[TP_COMP_ATTACK], p[TP_COMP_RELEASE], p[TP_COMP_MAKEUP]);
            trackMeters[s].gr.store(ts->comp.gainReductionDb(), std::memory_order_relaxed);
        } else {
            trackMeters[s].gr.store(0.f, std::memory_order_relaxed);
        }
        if (p[TP_DIST_ON] > 0.5f) ts->dist.process(tL_, tR_, n, p[TP_DIST_DRIVE], p[TP_DIST_TONE], p[TP_DIST_MIX]);
        if (p[TP_SAT_ON] > 0.5f) ts->sat.process(tL_, tR_, n, p[TP_SAT_DRIVE], p[TP_SAT_MIX]);
        if (p[TP_FLT_ON] > 0.5f) ts->filter.process(tL_, tR_, n, (int)p[TP_FLT_FX_TYPE], p[TP_FLT_FX_CUTOFF], p[TP_FLT_FX_RESO]);
        if (p[TP_ROT_ON] > 0.5f) ts->rotary.process(tL_, tR_, n, p[TP_ROT_FAST] > 0.5f, p[TP_ROT_MIX]);
        if (p[TP_CHO_ON] > 0.5f) ts->chorus.process(tL_, tR_, n, p[TP_CHO_RATE], p[TP_CHO_DEPTH], p[TP_CHO_MIX]);
        if (p[TP_DLY_ON] > 0.5f)
            ts->delay.process(tL_, tR_, n, (float)(p[TP_DLY_BEATS] * 60.0 / mp_[MP_TEMPO]), p[TP_DLY_FEEDBACK], p[TP_DLY_MIX], p[TP_DLY_PINGPONG] > 0.5f);
        if (p[TP_REV_ON] > 0.5f) ts->reverb.process(tL_, tR_, n, p[TP_REV_SIZE], p[TP_REV_DAMP], p[TP_REV_MIX]);

        // A track whose instrument or inserts produced NaN/Inf (a bug, or a model driven out of range) is
        // silenced and reset instead of poisoning the mix, the buses and the meters.
        {
            bool bad = false;
            for (int i = 0; i < n; ++i) if (notFinite(tL_[i]) || notFinite(tR_[i])) { bad = true; break; }
            if (bad) {
#ifdef NIGUN_HOST
                std::fprintf(stderr, "nigun: track %d (kind %d) produced NaN/Inf; instrument reset\n", s, (int)ts->p[TP_KIND]);
#endif
                ts->inst.killAll(); ts->eq.reset(); ts->comp.reset(); ts->filter.reset(); ts->delay.clear(); ts->reverb.clear(); ts->rotary.reset();
                std::memset(tL_, 0, sizeof(float) * n); std::memset(tR_, 0, sizeof(float) * n);
            }
        }
        // ---- fader, pan, mute/solo
        const bool inSong = !song_ || td != nullptr;
        // the Play screen's instrument and the band are performance parts: a soloed project
        // track does not silence them (they are not in the song)
        bool audible = p[TP_MUTE] < 0.5f && (perf || !anySolo || (inSong && p[TP_SOLO] > 0.5f));
        if (soloSlot_ >= 0 && s != soloSlot_) audible = false;
        const float vol = audible ? dbToGain(p[TP_VOLUME_DB]) : 0.f;
        const float theta = (clampf(p[TP_PAN], -1.f, 1.f) + 1.f) * kPi * 0.25f;
        const float gl = vol * std::cos(theta) * 1.41421356f, gr = vol * std::sin(theta) * 1.41421356f;
        const float sa = p[TP_SEND_A], sb = p[TP_SEND_B];
        if (!ts->primed) { ts->volL.reset(gl); ts->volR.reset(gr); ts->sendA.reset(sa); ts->sendB.reset(sb); ts->primed = true; }
        float pkL = 0.f, pkR = 0.f;
        for (int i = 0; i < n; ++i) {
            float l = tL_[i] * ts->volL.next(gl), r = tR_[i] * ts->volR.next(gr);
            const float ga = ts->sendA.next(sa), gb = ts->sendB.next(sb);
            mixL_[i] += l; mixR_[i] += r;
            aL_[i] += l * ga; aR_[i] += r * ga;
            bL_[i] += l * gb; bR_[i] += r * gb;
            pkL = std::max(pkL, std::fabs(l)); pkR = std::max(pkR, std::fabs(r));
        }
        if (pkL > trackMeters[s].peakL.load(std::memory_order_relaxed)) trackMeters[s].peakL.store(pkL, std::memory_order_relaxed);
        if (pkR > trackMeters[s].peakR.load(std::memory_order_relaxed)) trackMeters[s].peakR.store(pkR, std::memory_order_relaxed);
    }

    // ---- send buses
    reverbBus(n);
    busB_.process(bL_, bR_, n, (float)(mp_[MP_BUS_B_BEATS] * 60.0 / mp_[MP_TEMPO]), mp_[MP_BUS_B_FEEDBACK], 1.f, true, true);
    for (int i = 0; i < n; ++i) { mixL_[i] += aL_[i] + bL_[i]; mixR_[i] += aR_[i] + bR_[i]; }

    // ---- master chain
    if (masterChain_ && mp_[MP_MASTERING_ON] > 0.5f) {
        // The user's low and high shelves, plus two fixed, gentle moves of a mastering engineer: a
        // -1 dB dip around 300 Hz (where a band's parts pile up into "boxiness") and +1 dB of air
        // above 12 kHz (a soft, wide bell, so nothing hisses).
        masterEq_.update(120.f, mp_[MP_MST_EQ_LOW_G], 300.f, -1.f, 0.8f, 14000.f, 1.f, 0.5f, 9000.f, mp_[MP_MST_EQ_HIGH_G]);
        masterEq_.process(mixL_, mixR_, n);
        // Glue compressor with automatic make-up: half of the gain reduction a signal 6 dB under full
        // scale would get is given back, so a firmer setting sounds denser and louder rather than just
        // quieter (without it the limiter behind cancelled most of the difference between presets).
        const float th = mp_[MP_MST_COMP_THRESH], ra = std::max(1.f, mp_[MP_MST_COMP_RATIO]);
        const float makeup = std::max(0.f, (-6.f - th) * (1.f - 1.f / ra)) * 0.5f;
        masterComp_.process(mixL_, mixR_, n, th, ra, 25.f, 250.f, makeup);
        if (mp_[MP_MST_SAT_DRIVE] > 0.001f) masterSat_.process(mixL_, mixR_, n, mp_[MP_MST_SAT_DRIVE], 1.f);
        const float w = mp_[MP_MST_WIDTH];
        if (std::fabs(w - 1.f) > 0.001f)
            for (int i = 0; i < n; ++i) {
                float m = 0.5f * (mixL_[i] + mixR_[i]), sd = 0.5f * (mixL_[i] - mixR_[i]) * w;
                mixL_[i] = m + sd; mixR_[i] = m - sd;
            }
    }
    if (masterChain_) outputProfile(n);
    const float mv = dbToGain(mp_[MP_MASTER_VOLUME_DB]);
    if (!masterPrimed_) { masterVol_.reset(mv); masterPrimed_ = true; }
    for (int i = 0; i < n; ++i) { float g = masterVol_.next(mv); mixL_[i] *= g; mixR_[i] *= g; }
    if (masterChain_ && mp_[MP_LIMITER_ON] > 0.5f) {
        limiter_.process(mixL_, mixR_, n, mp_[MP_LIMITER_CEILING], mp_[MP_LIMITER_GAIN]);
        masterMeters.limiterGr.store(limiter_.gainReductionDb(), std::memory_order_relaxed);
    } else {
        masterMeters.limiterGr.store(0.f, std::memory_order_relaxed);
    }

    // ---- meters and analyser feed
    loudness_.process(mixL_, mixR_, n);
    float pkL = 0.f, pkR = 0.f;
    uint32_t w = scopeWrite.load(std::memory_order_relaxed);
    for (int i = 0; i < n; ++i) {
        pkL = std::max(pkL, std::fabs(mixL_[i])); pkR = std::max(pkR, std::fabs(mixR_[i]));
        scope[(w + i) & (kScopeSize - 1)] = 0.5f * (mixL_[i] + mixR_[i]);
    }
    scopeWrite.store(w + n, std::memory_order_release);
    if (pkL > masterMeters.peakL.load(std::memory_order_relaxed)) masterMeters.peakL.store(pkL, std::memory_order_relaxed);
    if (pkR > masterMeters.peakR.load(std::memory_order_relaxed)) masterMeters.peakR.store(pkR, std::memory_order_relaxed);
    masterMeters.momentary.store(loudness_.momentary(), std::memory_order_relaxed);
    masterMeters.shortTerm.store(loudness_.shortTerm(), std::memory_order_relaxed);
    masterMeters.integrated.store(loudness_.integrated(), std::memory_order_relaxed);
    masterMeters.truePeak.store(loudness_.truePeakDb(), std::memory_order_relaxed);

    std::memcpy(outL, mixL_, sizeof(float) * n);
    std::memcpy(outR, mixR_, sizeof(float) * n);

    // ---- metronome / count-in (never part of an export)
    if (metronomeAllowed_ && playing_ && nseg > 0) metronome(segs, nseg, outL, outR);

    // ---- input: monitoring and capture
    if (input && realtime_) {
        const float ig = dbToGain(mp_[MP_INPUT_GAIN_DB]);
        if (mp_[MP_MONITOR_ON] > 0.5f) {
            const float mg = mp_[MP_MONITOR_GAIN] * ig;
            for (int i = 0; i < n; ++i) { outL[i] += input[i] * mg; outR[i] += input[i] * mg; }
        }
        if (captureOn_ && captureRing_ && captureStart_ < -1e17) {
            // free capture (sampler): independent of the transport
            captureBegan_ = true;
            for (int i = 0; i < n; ++i) if (captureRing_->push(input[i] * ig)) ++captured_;
        } else if (captureOn_ && captureRing_ && playing_) {
            for (int sgi = 0; sgi < nseg; ++sgi) {
                const Segment& sg = segs[sgi];
                for (int i = 0; i < sg.frames; ++i) {
                    double tk = sg.tick0 + i / spt;
                    if (tk < captureStart_) continue;
                    captureBegan_ = true;
                    if (captureRing_->push(input[sg.frame0 + i] * ig)) ++captured_;
                }
            }
        }
    }
}

// The reverb send. A measured (or generated) space through the convolver, or the classic FDN; while
// a space is still loading the classic one plays, so the reverb is never missing. A change of space
// ramps the return down (20 ms), switches, and ramps it back up.
void Renderer::reverbBus(int n) {
    const int type = (int)(mp_[MP_BUS_A_TYPE] + 0.5f);
    SpaceBank& bank = SpaceBank::instance();
    const ConvKernel* ker = type > 0 ? bank.get(type) : nullptr;
    if (type > 0 && !ker) bank.request(type);
    const int want = ker ? type : 0;
    if (busAMode_ < 0) busAMode_ = want;        // first slice: no ramp
    const float step = (float)n / (0.02f * kSampleRate);
    float f0 = busAFade_, f1;
    if (want != busAMode_ && f0 <= 0.f) {
        // silent since the previous block: switch now. A cleared reverb would see the running signal
        // start as a step (a click in its tail): its input fades in too
        if (want == 0) { busA_.clear(); busAInFade_ = 0.f; }
        else if (busAMode_ == 0) { conv_.reset(); pre_.clear(); convHp_.reset(); busAInFade_ = 0.f; }
        busAMode_ = want;
    }
    if (want != busAMode_) {
        f1 = std::max(0.f, f0 - step);          // ramp the old space down first
    } else if (busAMode_ > 0 && f0 <= 0.f && !conv_.settledOn(ker)) {
        f1 = 0.f;    // silent until the convolver has taken the new space and the old one has played out
    } else {
        f1 = std::min(1.f, f0 + step);
    }
    busAFade_ = f1;
    if (busAInFade_ < 1.f) {
        const float i0 = busAInFade_, i1 = std::min(1.f, i0 + step);
        for (int i = 0; i < n; ++i) {
            const float x = i0 + (i1 - i0) * (float)(i + 1) / (float)n;
            const float g = x * x * (3.f - 2.f * x);
            aL_[i] *= g; aR_[i] *= g;
        }
        busAInFade_ = i1;
    }
    if (busAMode_ == 0) {
        busA_.process(aL_, aR_, n, mp_[MP_BUS_A_SIZE], mp_[MP_BUS_A_DAMP], 1.f, true);
    } else {
        const ConvKernel* k = bank.get(busAMode_);
        // input: mono, low cut, pre-delay (the convolution adds its own 256-sample block)
        const float preTarget = std::max(0.f, mp_[MP_BUS_A_PREDELAY] * 0.001f * kSampleRate - (float)Convolver::latency());
        for (int i = 0; i < n; ++i) {
            pre_.write(convHp_.process(0.5f * (aL_[i] + aR_[i])));
            const float d = preSm_.next(preTarget);
            cIn_[i] = d < 2.f ? pre_.tap(1) : pre_.read(d + 1.f);
        }
        conv_.process(cIn_, cL_, cR_, n, k, mp_[MP_BUS_A_SIZE]);
        // return: damping as a high shelf at 4.5 kHz (0.45, the default, is the space as measured), width
        const float damp = mp_[MP_BUS_A_DAMP];
        if (damp != dampFor_) {
            dampFor_ = damp;
            const float g = clampf((0.45f - damp) * 20.f, -12.f, 3.f);
            for (auto& b : damp_) { Biquad t; t.setShelf(4500.f, g, true); b.b0 = t.b0; b.b1 = t.b1; b.b2 = t.b2; b.a1 = t.a1; b.a2 = t.a2; }
        }
        const float w = mp_[MP_BUS_A_WIDTH];
        for (int i = 0; i < n; ++i) {
            const float l = damp_[0].process(cL_[i]) * kConvWetGain, r = damp_[1].process(cR_[i]) * kConvWetGain;
            const float m = 0.5f * (l + r), s = 0.5f * (l - r) * w;
            aL_[i] = m + s; aR_[i] = m - s;
        }
    }
    if (f0 < 1.f || f1 < 1.f)
        for (int i = 0; i < n; ++i) {
            const float x = f0 + (f1 - f0) * (float)(i + 1) / (float)n;
            const float g = x * x * (3.f - 2.f * x);    // S-curve: no corner where the ramp starts or ends
            aL_[i] *= g; aR_[i] *= g;
        }
}

// Output profile: the phone's own speakers cannot play below ~200 Hz, and bass sent to them only
// eats headroom and makes them distort. The speaker profile keeps it out (4th-order high-pass at
// 165 Hz), makes the low end mono (the side signal is high-passed at 220 Hz), adds 1.5 dB of
// presence at 3 kHz and drives the limiter 2 dB harder. Headphones and external outputs get the
// mix untouched. The two are cross-faded (60 ms), so switching never clicks.
void Renderer::outputProfile(int n) {
    const float target = mp_[MP_OUTPUT_PROFILE] > 0.5f ? 1.f : 0.f;
    if (!profPrimed_) { profPos_ = target; profPrimed_ = true; }
    const float pstep = 1.f / (0.06f * kSampleRate);
    // the speaker path's filters always run (10 biquads), so their state is current when the
    // profile switches and the cross-fade starts from a settled signal
    for (int i = 0; i < n; ++i) {
        profPos_ = target > profPos_ ? std::min(target, profPos_ + pstep) : std::max(target, profPos_ - pstep);
        const float a = profPos_ * profPos_ * (3.f - 2.f * profPos_);   // S-curve cross-fade, 60 ms
        const float l = mixL_[i], r = mixR_[i];
        float m = 0.5f * (l + r), s = 0.5f * (l - r);
        s = spkSideHp_.process(s);
        float sl = m + s, sr = m - s;
        sl = spkPres_[0].process(spkHp_[1][0].process(spkHp_[0][0].process(sl)));
        sr = spkPres_[1].process(spkHp_[1][1].process(spkHp_[0][1].process(sr)));
        const float g = 1.f + a * (kSpeakerDrive - 1.f);
        mixL_[i] = (l + a * (sl - l)) * g;
        mixR_[i] = (r + a * (sr - r)) * g;
    }
}

void Renderer::recordBand(const Segment* segs, int nseg, double spt) {
    for (int part = 0; part < kBandMaxParts; ++part) {
        const int cnt = arranger_.eventCount(part);
        const BandEvent* ev = arranger_.events(part);
        for (int i = 0; i < cnt; ++i) {
            const int fr = ev[i].frame;
            const Segment* sg = &segs[0];
            for (int k = 0; k < nseg; ++k) if (fr >= segs[k].frame0) sg = &segs[k];
            const double tick = sg->tick0 + (double)(fr - sg->frame0) / spt;
            if (tick < countInEnd_ || tick < 0.0) continue;
            recEvents_.push(RecordedEvent{(int64_t)std::llround(tick), (uint8_t)(kBandFirstSlot + part), ev[i].note, ev[i].on, ev[i].vel});
        }
    }
}

void Renderer::renderTrack(TrackState& ts, const TrackData* td, const Segment* segs, int nseg, float* L, float* R, int n,
                           const BandEvent* bev, int nbev) {
    int sid = td ? td->sampleId : -1;
    const SampleBuffer* smp = (sid >= 0 && sid < kMaxSamples) ? pool_->slot[sid].load(std::memory_order_acquire) : nullptr;
    const double spt = (double)kSampleRate * 60.0 / ((double)clampf(mp_[MP_TEMPO], 30.f, 300.f) * kPPQ);
    // ornaments: a trill alternates the pitch with the next note (13 Hz, softened edges), vibrato is
    // a 5.6 Hz sine; both are evaluated per slice (~5 ms) and added to the track's bend
    float orn = 0.f;
    if (ts.trill != 0.f || ts.trillSm != 0.f) {
        ts.trillPh += 13.f * n / kSampleRate; if (ts.trillPh >= 1.f) ts.trillPh -= 1.f;
        float target = (ts.trill != 0.f && ts.trillPh >= 0.5f) ? ts.trill : 0.f;
        ts.trillSm += (target - ts.trillSm) * 0.6f;
        if (ts.trill == 0.f && std::fabs(ts.trillSm) < 1e-3f) ts.trillSm = 0.f;
        orn += ts.trillSm;
    }
    if (ts.vibrato > 0.f) {
        ts.vibPh += 5.6f * n / kSampleRate; if (ts.vibPh >= 1.f) ts.vibPh -= 1.f;
        orn += ts.vibrato * sin01(ts.vibPh);
    }
    const float bendNow = ts.bend + orn;
    int rendered = 0;
    auto renderTo = [&](int frame) {
        if (frame > rendered) {
            ts.inst.render(L + rendered, R + rendered, frame - rendered, ts.p, smp, bendNow, ts.expr, ts.mod);
            rendered = frame;
        }
    };
    // band notes (arranger): already ordered by frame; marked live so transport stops and
    // song swaps do not cut them
    for (int i = 0; i < nbev; ++i) {
        const BandEvent& e = bev[i];
        renderTo(std::max(0, std::min(n - 1, (int)e.frame)));
        if (e.on) { ts.inst.noteOn(e.note, e.vel, true, ts.p, smp, td); ts.silentSlices = 0; }
        else ts.inst.noteOff(e.note, true, ts.p);
    }
    for (int sgi = 0; sgi < nseg && td; ++sgi) {
        const Segment& sg = segs[sgi];
        const auto& ev = td->events;
        while (ts.cursor < ev.size() && (double)ev[ts.cursor].tick < sg.tick1) {
            const SeqEvent& e = ev[ts.cursor];
            if ((double)e.tick >= std::min(sg.tick0, sg.incl0)) {
                int fr = sg.frame0 + (int)std::floor(((double)e.tick - sg.tick0) * spt);
                fr = std::max(sg.frame0, std::min(sg.frame0 + sg.frames - 1, fr));
                renderTo(fr);
                if (e.type == SEQ_NOTE_ON) { ts.inst.noteOn(e.note, e.velocity, false, ts.p, smp, td); ts.silentSlices = 0; }
                else ts.inst.noteOff(e.note, false, ts.p);
            }
            ++ts.cursor;
        }
        if (!td->regions.empty()) {
            renderTo(sg.frame0 + sg.frames);  // keep instrument output ordered before adding audio
            renderRegions(ts, *td, sg, L, R);
        }
        if (sg.wrapAfter) {
            renderTo(sg.frame0 + sg.frames);
            ts.inst.releaseAll(true);
            auto it = std::lower_bound(ev.begin(), ev.end(), (double)loopStart_,
                                       [](const SeqEvent& e, double t) { return (double)e.tick < t; });
            ts.cursor = (size_t)(it - ev.begin());
        }
    }
    renderTo(n);
}

void Renderer::renderRegions(TrackState& ts, const TrackData& td, const Segment& sg, float* L, float* R) {
    const double spt = (double)kSampleRate * 60.0 / ((double)clampf(mp_[MP_TEMPO], 30.f, 300.f) * kPPQ);
    for (const auto& rg : td.regions) {
        if ((double)rg.startTick >= sg.tick1) break;
        if ((double)rg.endTick <= sg.tick0) continue;
        const SampleBuffer* smp = (rg.sampleId >= 0 && rg.sampleId < kMaxSamples) ? pool_->slot[rg.sampleId].load(std::memory_order_acquire) : nullptr;
        if (!smp || smp->frames == 0) continue;
        ts.silentSlices = 0;
        for (int i = 0; i < sg.frames; ++i) {
            double tk = sg.tick0 + i / spt;
            if (tk < (double)rg.startTick || tk >= (double)rg.endTick) continue;
            double pos = (double)rg.offsetFrames + (tk - (double)rg.startTick) * spt;
            int64_t i0 = (int64_t)pos;
            if (i0 < 0) continue;
            if (i0 + 1 >= smp->frames) break;
            float f = (float)(pos - (double)i0);
            float g = rg.gain;
            if (rg.fadeInTicks > 0 && tk - rg.startTick < rg.fadeInTicks) g *= (float)((tk - rg.startTick) / rg.fadeInTicks);
            if (rg.fadeOutTicks > 0 && rg.endTick - tk < rg.fadeOutTicks) g *= (float)((rg.endTick - tk) / rg.fadeOutTicks);
            L[sg.frame0 + i] += (smp->left[i0] * (1 - f) + smp->left[i0 + 1] * f) * g;
            R[sg.frame0 + i] += (smp->right[i0] * (1 - f) + smp->right[i0 + 1] * f) * g;
        }
    }
}

void Renderer::metronome(const Segment* segs, int nseg, float* L, float* R) {
    const int64_t beat = song_ ? song_->beatTicks() : kPPQ;
    const int64_t bar = song_ ? song_->barTicks() : (int64_t)kPPQ * 4;
    const bool on = mp_[MP_METRONOME_ON] > 0.5f;
    const float vol = mp_[MP_METRONOME_VOL];
    const double spt = (double)kSampleRate * 60.0 / ((double)clampf(mp_[MP_TEMPO], 30.f, 300.f) * kPPQ);
    const float decay = std::exp(-1.f / (0.018f * kSampleRate));
    for (int sgi = 0; sgi < nseg; ++sgi) {
        const Segment& sg = segs[sgi];
        int64_t k = (int64_t)std::ceil(sg.tick0 / (double)beat) * beat;
        int nextClick = sg.frames;
        double clickTick = 0;
        if ((double)k < sg.tick1) { nextClick = (int)std::floor(((double)k - sg.tick0) * spt); clickTick = (double)k; }
        for (int i = 0; i < sg.frames; ++i) {
            if (i == nextClick) {
                if (on || clickTick < countInEnd_) {
                    int64_t rel = (int64_t)clickTick;
                    bool accent = ((rel % bar) + bar) % bar == 0;
                    clickFreq_ = accent ? 1760.f : 1175.f;
                    clickEnv_ = accent ? 1.f : 0.7f;
                    clickPh_ = 0.f;
                }
                k += beat;
                if ((double)k < sg.tick1) { nextClick = (int)std::floor(((double)k - sg.tick0) * spt); clickTick = (double)k; }
                else nextClick = sg.frames;
            }
            if (clickEnv_ > 1e-4f) {
                float s = sin01(clickPh_) * clickEnv_ * vol * 0.5f;
                clickPh_ += clickFreq_ / kSampleRate; if (clickPh_ >= 1.f) clickPh_ -= 1.f;
                clickEnv_ *= decay;
                L[sg.frame0 + i] += s; R[sg.frame0 + i] += s;
            }
        }
    }
}

}  // namespace nigun
