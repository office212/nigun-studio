// JNI bridge for studio.nigun.audio.NativeEngine. Every call here runs on a UI/worker thread;
// the audio thread is only ever touched through Engine's lock-free queues.
#include <jni.h>
#include <memory>
#include <string>
#include "AudioTools.h"
#include "Engine.h"
#include "Offline.h"
#include "ArrangeOffline.h"
#include <algorithm>
#ifdef NIGUN_HOST
#include "HeadlessHost.h"
#else
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include "OboeHost.h"
#endif
#include "SampleSet.h"
#include "Convolver.h"
#include "Wav.h"
#include "PitchTracker.h"
#include "Vocal.h"
#include "Effects.h"

using namespace nigun;

namespace {
std::unique_ptr<Engine> gEngine;
std::unique_ptr<OboeHost> gHost;
std::atomic<float> gRenderProgress{0.f};
std::atomic<bool> gRenderCancel{false};

std::string str(JNIEnv* env, jstring s) {
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string r(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return r;
}
std::unique_ptr<Song> parseSong(JNIEnv* env, jbyteArray bytes, std::string* err) {
    jsize n = env->GetArrayLength(bytes);
    std::vector<uint8_t> buf((size_t)n);
    env->GetByteArrayRegion(bytes, 0, n, reinterpret_cast<jbyte*>(buf.data()));
    return std::unique_ptr<Song>(Song::parse(buf.data(), buf.size(), err));
}
}  // namespace

#define FN(ret, name) extern "C" JNIEXPORT ret JNICALL Java_studio_nigun_audio_NativeEngine_##name

FN(jboolean, nativeCreate)(JNIEnv*, jobject) {
    if (!gEngine) {
        gEngine.reset(new Engine());
        gHost.reset(new OboeHost(gEngine.get()));
    }
    return JNI_TRUE;
}

FN(jboolean, nativeStart)(JNIEnv*, jobject, jboolean withInput, jint bursts, jint deviceId) {
    return gHost && gHost->start(withInput, bursts, deviceId) ? JNI_TRUE : JNI_FALSE;
}
FN(void, nativeStop)(JNIEnv*, jobject) { if (gHost) gHost->stop(); }
FN(jboolean, nativeIsRunning)(JNIEnv*, jobject) { return gHost && gHost->isRunning() ? JNI_TRUE : JNI_FALSE; }

FN(jfloatArray, nativeStreamInfo)(JNIEnv* env, jobject) {
    OboeHost::Info i = gHost ? gHost->info() : OboeHost::Info{};
    uint32_t vs[4] = {0, 0, 0, 0};
    if (gEngine) gEngine->renderer().voiceStats(vs);
    int loading = 0;
    SampleSetBank& bank = SampleSetBank::instance();
    for (int id = 1; id < kMaxSampleSets; ++id) loading += bank.state(id) == 1 ? 1 : 0;
    // [rate, burst, bufferFrames, latencyMs, xruns, inputOpen, exclusive, aaudio, cpuLoad, inputLatencyMs, voices,
    //  mmap, cpuPeak, perfHint, voicesStolen, stolenInAttack, cutShort, standInNotes, packsLoading, samplePcmMB]
    float v[20] = {i.sampleRate, i.framesPerBurst, i.bufferFrames, i.latencyMs, i.xruns, i.inputOpen, i.exclusive,
                   i.aaudio, i.cpuLoad, i.inputLatencyMs, gEngine ? (float)gEngine->renderer().activeVoiceCount() : 0.f,
                   i.mmap, i.cpuPeak, i.perfHint, (float)vs[0], (float)vs[1], (float)vs[2], (float)vs[3], (float)loading,
                   (float)(bank.loadedBytes() / 1e6)};
    jfloatArray a = env->NewFloatArray(20);
    env->SetFloatArrayRegion(a, 0, 20, v);
    return a;
}

FN(jstring, nativeCommitSong)(JNIEnv* env, jobject, jbyteArray bytes) {
    jsize n = env->GetArrayLength(bytes);
    std::vector<uint8_t> buf((size_t)n);
    env->GetByteArrayRegion(bytes, 0, n, reinterpret_cast<jbyte*>(buf.data()));
    std::string err;
    if (gEngine->commitSong(buf.data(), buf.size(), &err)) return nullptr;
    return env->NewStringUTF(err.c_str());
}

FN(void, nativeSetTrackParam)(JNIEnv*, jobject, jint slot, jint id, jfloat v) { gEngine->setTrackParam(slot, id, v); }
FN(void, nativeSetTrackParams)(JNIEnv* env, jobject, jint slot, jfloatArray values) {
    jsize n = std::min<jsize>(env->GetArrayLength(values), TP_COUNT);
    float v[TP_COUNT];
    env->GetFloatArrayRegion(values, 0, n, v);
    for (int i = 0; i < n; ++i) gEngine->setTrackParam(slot, i, v[i]);
}
FN(void, nativeSetMasterParam)(JNIEnv*, jobject, jint id, jfloat v) { gEngine->setMasterParam(id, v); }

FN(jlong, nativeLoadSampleWav)(JNIEnv* env, jobject, jint id, jstring path) {
    auto* b = new SampleBuffer();
    std::string err;
    if (!readWav(str(env, path), *b, &err)) { delete b; return -1; }
    jlong frames = b->frames;
    gEngine->loadSample(id, b);
    return frames;
}
FN(void, nativeFreeSample)(JNIEnv*, jobject, jint id) { gEngine->freeSample(id); }
FN(jlong, nativeSampleFrames)(JNIEnv*, jobject, jint id) {
    const SampleBuffer* b = gEngine->sample(id);
    return b ? b->frames : -1;
}

FN(void, nativePlay)(JNIEnv*, jobject, jdouble from, jint countIn) { gEngine->play(from, countIn); }
FN(void, nativeStopTransport)(JNIEnv*, jobject) { gEngine->stop(); }
FN(void, nativeSeek)(JNIEnv*, jobject, jdouble tick) { gEngine->seek(tick); }
FN(void, nativeSetLoop)(JNIEnv*, jobject, jboolean on, jlong s, jlong e) { gEngine->setLoop(on, s, e); }
FN(jdouble, nativePosition)(JNIEnv*, jobject) { return gEngine->positionTick(); }
FN(jboolean, nativeIsPlaying)(JNIEnv*, jobject) { return gEngine->isPlaying() ? JNI_TRUE : JNI_FALSE; }
FN(void, nativeResetDsp)(JNIEnv*, jobject) { gEngine->resetDsp(); }

FN(void, nativeLive)(JNIEnv*, jobject, jint type, jint track, jint note, jfloat value) {
    gEngine->live({(uint8_t)type, (uint8_t)track, (uint8_t)note, value});
}
FN(void, nativeSetMidiRecording)(JNIEnv*, jobject, jboolean on) { gEngine->setMidiRecording(on); }
FN(jint, nativePollRecorded)(JNIEnv* env, jobject, jlongArray ticks, jintArray packed, jfloatArray vel) {
    RecordedEvent ev[512];
    int max = std::min<int>(512, env->GetArrayLength(ticks));
    int n = gEngine->pollRecorded(ev, max);
    for (int i = 0; i < n; ++i) {
        jlong t = ev[i].tick;
        jint p = ev[i].track | (ev[i].note << 8) | (ev[i].on << 16);
        jfloat v = ev[i].velocity;
        env->SetLongArrayRegion(ticks, i, 1, &t);
        env->SetIntArrayRegion(packed, i, 1, &p);
        env->SetFloatArrayRegion(vel, i, 1, &v);
    }
    return n;
}

FN(jboolean, nativeStartRecording)(JNIEnv* env, jobject, jstring path, jdouble startTick) {
    return gEngine->startRecording(str(env, path), startTick) ? JNI_TRUE : JNI_FALSE;
}
FN(jdoubleArray, nativeStopRecording)(JNIEnv* env, jobject) {
    auto r = gEngine->stopRecording();
    double v[2] = {(double)r.frames, r.startTick};
    jdoubleArray a = env->NewDoubleArray(2);
    env->SetDoubleArrayRegion(a, 0, 2, v);
    return a;
}
FN(jfloat, nativeInputPeak)(JNIEnv*, jobject) { return gEngine->inputPeak(); }
FN(void, nativeStartCalibration)(JNIEnv*, jobject) { gEngine->startLatencyCalibration(); }
FN(jint, nativeCalibrationResult)(JNIEnv*, jobject) { return gEngine->latencyCalibrationResult(); }

// meters: [slot*3 + 0/1/2] = peakL, peakR, compressor GR for 64 slots, then master
// peakL, peakR, momentary, short-term, integrated, true peak, limiter GR
FN(void, nativeMeters)(JNIEnv* env, jobject, jfloatArray out) {
    float v[kMaxTracks * 3 + 7];
    Renderer& r = gEngine->renderer();
    for (int s = 0; s < kMaxTracks; ++s) {
        v[s * 3] = r.trackMeters[s].peakL.exchange(0.f);
        v[s * 3 + 1] = r.trackMeters[s].peakR.exchange(0.f);
        v[s * 3 + 2] = r.trackMeters[s].gr.load();
    }
    float* m = v + kMaxTracks * 3;
    m[0] = r.masterMeters.peakL.exchange(0.f);
    m[1] = r.masterMeters.peakR.exchange(0.f);
    m[2] = r.masterMeters.momentary.load();
    m[3] = r.masterMeters.shortTerm.load();
    m[4] = r.masterMeters.integrated.load();
    m[5] = r.masterMeters.truePeak.load();
    m[6] = r.masterMeters.limiterGr.load();
    jsize n = std::min<jsize>(env->GetArrayLength(out), kMaxTracks * 3 + 7);
    env->SetFloatArrayRegion(out, 0, n, v);
}

FN(void, nativeSpectrum)(JNIEnv* env, jobject, jfloatArray out) {
    jsize bins = env->GetArrayLength(out);
    std::vector<float> v((size_t)bins);
    Renderer& r = gEngine->renderer();
    spectrumFromRing(r.scope, Renderer::kScopeSize, r.scopeWrite.load(std::memory_order_acquire), bins, v.data());
    env->SetFloatArrayRegion(out, 0, bins, v.data());
}

FN(void, nativeEqResponse)(JNIEnv* env, jobject, jint slot, jfloatArray freqs, jfloatArray out) {
    jsize n = env->GetArrayLength(freqs);
    std::vector<float> f((size_t)n), o((size_t)n);
    env->GetFloatArrayRegion(freqs, 0, n, f.data());
    for (jsize i = 0; i < n; ++i) o[i] = gEngine->renderer().eqResponseDb(slot, f[i]);
    env->SetFloatArrayRegion(out, 0, n, o.data());
}

FN(jlong, nativeRenderWav)(JNIEnv* env, jobject, jbyteArray songBytes, jstring path, jlong startTick, jlong endTick,
                           jint solo, jboolean master, jfloat tail, jint bits) {
    std::string err;
    auto song = parseSong(env, songBytes, &err);
    if (!song) return -1;
    OfflineRequest r;
    r.song = song.get(); r.params = &gEngine->params(); r.pool = &gEngine->pool();
    r.startTick = startTick; r.endTick = endTick; r.soloSlot = solo; r.masterChain = master; r.tailSeconds = tail;
    gRenderProgress = 0.f; gRenderCancel = false;
    r.progress = &gRenderProgress; r.cancel = &gRenderCancel;
    int64_t frames = 0;
    return renderOfflineToWav(r, str(env, path), bits, &frames) ? frames : -1;
}
// One-tap mastering (round 6): renders the song once through the master chain without its limiter,
// then finds the limiter drive that puts the integrated loudness (BS.1770) on `target` with the
// ceiling at `ceilingDb`, by running only the limiter and the meter again (secant steps).
// Returns [drive dB, integrated LUFS, true peak dBTP, LUFS before the limiter, iterations] or null.
static void measureLimited(const std::vector<float>& L, const std::vector<float>& R, float ceil, float drive, float* lufs, float* tp) {
    auto lim = std::make_unique<Limiter>();
    auto meter = std::make_unique<LoudnessMeter>();
    const int B = 1024;
    std::vector<float> l(B), r(B);
    for (size_t i = 0; i < L.size(); i += B) {
        const int n = (int)std::min<size_t>(B, L.size() - i);
        std::copy(L.begin() + i, L.begin() + i + n, l.begin()); std::copy(R.begin() + i, R.begin() + i + n, r.begin());
        lim->process(l.data(), r.data(), n, ceil, drive);
        meter->process(l.data(), r.data(), n);
    }
    *lufs = meter->integrated(); *tp = meter->truePeakDb();
}
FN(jfloatArray, nativeMasterToTarget)(JNIEnv* env, jobject, jbyteArray songBytes, jlong startTick, jlong endTick, jfloat target, jfloat ceilingDb) {
    std::string err;
    auto song = parseSong(env, songBytes, &err);
    if (!song) return nullptr;
    OfflineRequest r;
    r.song = song.get(); r.params = &gEngine->params(); r.pool = &gEngine->pool();
    r.startTick = startTick; r.endTick = endTick; r.masterChain = true; r.limiter = false; r.tailSeconds = 1.f;
    gRenderProgress = 0.f; gRenderCancel = false;
    r.progress = &gRenderProgress; r.cancel = &gRenderCancel;
    std::vector<float> L, R;
    if (!renderOfflineToBuffer(r, L, R) || L.empty()) return nullptr;
    float pre = -120.f, preTp = 0.f;
    {
        auto meter = std::make_unique<LoudnessMeter>();
        meter->process(L.data(), R.data(), (int)std::min<size_t>(L.size(), (size_t)INT32_MAX));
        pre = meter->integrated(); preTp = meter->truePeakDb();
    }
    if (pre < -69.f) return nullptr;   // silence: nothing to master
    const float lo = 0.f, hi = 18.f;
    float g0 = clampf(target - pre, lo, hi), l0, t0;
    measureLimited(L, R, ceilingDb, g0, &l0, &t0);
    float g = g0, l = l0, tp = t0;
    int it = 1;
    float gPrev = g0, lPrev = l0;
    // limiting eats loudness: step by the miss, then secant, at most 6 passes, stop within 0.1 LU
    float g1 = clampf(g0 + (target - l0), lo, hi);
    while (it < 6 && std::fabs(l - target) > 0.1f && !(g >= hi && l < target) && !(g <= lo && l > target)) {
        float l1, t1;
        measureLimited(L, R, ceilingDb, g1, &l1, &t1);
        ++it;
        g = g1; l = l1; tp = t1;
        const float slope = std::fabs(g1 - gPrev) > 1e-3f ? (l1 - lPrev) / (g1 - gPrev) : 1.f;
        const float s = clampf(slope, 0.2f, 1.2f);
        gPrev = g1; lPrev = l1;
        g1 = clampf(g1 + (target - l1) / s, lo, hi);
        if (std::fabs(g1 - g) < 0.01f) break;
    }
    (void)preTp;
    float v[5] = {g, l, tp, pre, (float)it};
    jfloatArray a = env->NewFloatArray(5);
    env->SetFloatArrayRegion(a, 0, 5, v);
    return a;
}
// Loudness of a WAV file: [integrated LUFS, true peak dBTP, sample peak dBFS, seconds]; null if unreadable.
FN(jfloatArray, nativeMeasureLoudness)(JNIEnv* env, jobject, jstring path) {
    SampleBuffer in;
    std::string err;
    if (!readWav(str(env, path), in, &err)) return nullptr;
    auto meter = std::make_unique<LoudnessMeter>();
    float pk = 0.f;
    const int B = 4096;
    for (int64_t i = 0; i < in.frames; i += B) {
        const int n = (int)std::min<int64_t>(B, in.frames - i);
        meter->process(in.left.data() + i, in.right.data() + i, n);
        for (int k = 0; k < n; ++k) pk = std::max(pk, std::max(std::fabs(in.left[(size_t)(i + k)]), std::fabs(in.right[(size_t)(i + k)])));
    }
    float v[4] = {meter->integrated(), meter->truePeakDb(), pk > 0.f ? 20.f * std::log10(pk) : -120.f, (float)in.frames / kSampleRate};
    jfloatArray a = env->NewFloatArray(4);
    env->SetFloatArrayRegion(a, 0, 4, v);
    return a;
}
FN(jfloat, nativeRenderProgress)(JNIEnv*, jobject) { return gRenderProgress.load(); }
FN(void, nativeCancelRender)(JNIEnv*, jobject) { gRenderCancel = true; }

FN(jfloatArray, nativePeaks)(JNIEnv* env, jobject, jint id, jlong start, jlong end, jint buckets) {
    jfloatArray a = env->NewFloatArray(buckets * 2);
    const SampleBuffer* b = gEngine->sample(id);
    if (!b || buckets <= 0) return a;
    std::vector<float> v((size_t)buckets * 2);
    computePeaks(*b, start, end < 0 ? b->frames : end, buckets, v.data());
    env->SetFloatArrayRegion(a, 0, buckets * 2, v.data());
    return a;
}
FN(jfloatArray, nativeDetectSlices)(JNIEnv* env, jobject, jint id, jint maxSlices) {
    const SampleBuffer* b = gEngine->sample(id);
    std::vector<float> s = b ? detectSlices(*b, maxSlices) : std::vector<float>{};
    jfloatArray a = env->NewFloatArray((jsize)s.size());
    env->SetFloatArrayRegion(a, 0, (jsize)s.size(), s.data());
    return a;
}
FN(jfloat, nativeSamplePeak)(JNIEnv*, jobject, jint id) {
    const SampleBuffer* b = gEngine->sample(id);
    return b ? peakLevel(*b) : 0.f;
}

// op 0: noise reduction (a = amount). op 1: pitch correction (a = root, b = scale mask, c = strength, d = speed ms)
FN(jboolean, nativeProcessFile)(JNIEnv* env, jobject, jint op, jstring inPath, jstring outPath, jfloat a, jfloat b, jfloat c, jfloat d) {
    SampleBuffer in;
    std::string err;
    if (!readWav(str(env, inPath), in, &err)) return JNI_FALSE;
    SampleBuffer out = op == 0 ? reduceNoise(in, a) : correctPitch(in, (int)a, (int)b, c, d);
    return writeWav(str(env, outPath), out, 32) ? JNI_TRUE : JNI_FALSE;
}
// Pitch correction toward the project's tuned scale (maqam quarter tones included).
FN(jboolean, nativePitchCorrectTuned)(JNIEnv* env, jobject, jstring inPath, jstring outPath, jint root, jint mask, jfloat strength, jfloat speedMs, jfloatArray cents12) {
    SampleBuffer in;
    std::string err;
    if (!readWav(str(env, inPath), in, &err)) return JNI_FALSE;
    float c[12] = {0};
    if (cents12 && env->GetArrayLength(cents12) == 12) env->GetFloatArrayRegion(cents12, 0, 12, c);
    SampleBuffer out = correctPitch(in, root, mask, strength, speedMs, c);
    return writeWav(str(env, outPath), out, 32) ? JNI_TRUE : JNI_FALSE;
}
// Round 6 vocal tools (engine/Vocal.h). The scale: root, ascending and descending masks, cents per
// pitch class. Correction returns [notes, voiced frames, mean error before (c), predicted after (c)];
// harmony returns [notes, mean |interval| (semitones)]. Null if a file cannot be read or written.
static VocalScale vocalScale(JNIEnv* env, jint root, jint maskAsc, jint maskDesc, jfloatArray cents12) {
    VocalScale s; s.root = root; s.maskAsc = maskAsc; s.maskDesc = maskDesc;
    if (cents12 && env->GetArrayLength(cents12) == 12) env->GetFloatArrayRegion(cents12, 0, 12, s.cents);
    return s;
}
FN(jfloatArray, nativeCorrectVocal)(JNIEnv* env, jobject, jstring inPath, jstring outPath, jint root, jint maskAsc, jint maskDesc,
                                    jfloatArray cents12, jfloat amount, jfloat speedMs, jfloat vibrato) {
    SampleBuffer in;
    std::string err;
    if (!readWav(str(env, inPath), in, &err)) return nullptr;
    VocalCorrectOptions o; o.amount = amount; o.speedMs = speedMs; o.vibrato = vibrato;
    float rep[4] = {0};
    SampleBuffer out = correctVocal(in, vocalScale(env, root, maskAsc, maskDesc, cents12), o, rep);
    if (!writeWav(str(env, outPath), out, 32)) return nullptr;
    jfloatArray a = env->NewFloatArray(4);
    env->SetFloatArrayRegion(a, 0, 4, rep);
    return a;
}
FN(jfloatArray, nativeHarmonizeVocal)(JNIEnv* env, jobject, jstring inPath, jstring outPath, jint root, jint maskAsc, jint maskDesc,
                                      jfloatArray cents12, jint mode) {
    SampleBuffer in;
    std::string err;
    if (!readWav(str(env, inPath), in, &err)) return nullptr;
    float rep[2] = {0};
    SampleBuffer out = harmonizeVocal(in, vocalScale(env, root, maskAsc, maskDesc, cents12), mode, rep);
    if (!writeWav(str(env, outPath), out, 32)) return nullptr;
    jfloatArray a = env->NewFloatArray(2);
    env->SetFloatArrayRegion(a, 0, 2, rep);
    return a;
}
FN(jfloat, nativeHarmonyTarget)(JNIEnv* env, jobject, jint root, jint maskAsc, jint maskDesc, jfloatArray cents12, jfloat melody, jint mode, jfloat prev) {
    return harmonyTarget(vocalScale(env, root, maskAsc, maskDesc, cents12), melody, mode, prev);
}
// Pitch track of a sung / hummed take (the "hum a song" screen): [hop seconds, frame count, then per
// frame f0 Hz (0 = unvoiced), voicing 0..1, level dBFS, clarity 0..1]. Null if the file cannot be read.
static jfloatArray pitchTrackArray(JNIEnv* env, const std::vector<PitchFrame>& fr, float hop) {
    std::vector<float> v(2 + fr.size() * 4);
    v[0] = hop; v[1] = (float)fr.size();
    for (size_t i = 0; i < fr.size(); ++i) { v[2 + i * 4] = fr[i].f0; v[3 + i * 4] = fr[i].voicing; v[4 + i * 4] = fr[i].rmsDb; v[5 + i * 4] = fr[i].clarity; }
    jfloatArray a = env->NewFloatArray((jsize)v.size());
    env->SetFloatArrayRegion(a, 0, (jsize)v.size(), v.data());
    return a;
}
FN(jfloatArray, nativeTrackPitchFile)(JNIEnv* env, jobject, jstring path, jfloat hop) {
    SampleBuffer in;
    std::string err;
    if (!readWav(str(env, path), in, &err)) return nullptr;
    std::vector<float> mono((size_t)in.frames);
    for (int64_t i = 0; i < in.frames; ++i) mono[(size_t)i] = 0.5f * (in.left[(size_t)i] + in.right[(size_t)i]);
    return pitchTrackArray(env, trackPitch(mono.data(), in.frames, kSampleRate, hop), hop);
}
FN(jfloatArray, nativeTrackPitch)(JNIEnv* env, jobject, jfloatArray samples, jint rate, jfloat hop) {
    jsize n = env->GetArrayLength(samples);
    std::vector<float> x((size_t)n);
    env->GetFloatArrayRegion(samples, 0, n, x.data());
    return pitchTrackArray(env, trackPitch(x.data(), n, rate, hop), hop);
}
FN(jlong, nativeRepairWav)(JNIEnv* env, jobject, jstring path) { return repairWav(str(env, path)); }
FN(jint, nativeTrackParamCount)(JNIEnv*, jobject) { return TP_COUNT; }
FN(jint, nativeMasterParamCount)(JNIEnv*, jobject) { return MP_COUNT; }

// Runs one audio callback on the calling thread. Only for tests on a machine without an audio
// device (the host build): there the "stream" is driven by the test, exactly as the Oboe thread
// drives it on a phone. Refused while a real Oboe stream is running.
FN(jboolean, nativeRenderBlock)(JNIEnv* env, jobject, jfloatArray outL, jfloatArray outR, jfloatArray input) {
#ifndef NIGUN_HOST
    if (gHost && gHost->isRunning()) return JNI_FALSE;
#endif
    jsize n = env->GetArrayLength(outL);
    std::vector<float> L((size_t)n), R((size_t)n), in;
    if (input) { in.resize((size_t)n); env->GetFloatArrayRegion(input, 0, n, in.data()); }
    gEngine->audioCallback(L.data(), R.data(), n, input ? in.data() : nullptr);
    env->SetFloatArrayRegion(outL, 0, n, L.data());
    env->SetFloatArrayRegion(outR, 0, n, R.data());
    return JNI_TRUE;
}
FN(jfloat, nativeGetTrackParam)(JNIEnv*, jobject, jint slot, jint id) { return gEngine->trackParam(slot, id); }
FN(jfloat, nativeGetMasterParam)(JNIEnv*, jobject, jint id) { return gEngine->masterParam(id); }

// ---- arranger band (engine/Arranger.h, studio.nigun.arranger.ArrangerApi)
FN(jstring, nativeSetStyle)(JNIEnv* env, jobject, jbyteArray bytes) {
    std::vector<uint8_t> buf;
    if (bytes) {
        jsize n = env->GetArrayLength(bytes);
        buf.resize((size_t)n);
        env->GetByteArrayRegion(bytes, 0, n, reinterpret_cast<jbyte*>(buf.data()));
    }
    std::string err;
    if (gEngine->setStyle(buf.data(), buf.size(), &err)) return nullptr;
    return env->NewStringUTF(err.c_str());
}
FN(void, nativeArrCommand)(JNIEnv*, jobject, jint cmd, jint a, jint b) { gEngine->arrangerCommand(cmd, a, b); }
FN(void, nativeArrState)(JNIEnv* env, jobject, jintArray out) {
    int v[AST_COUNT];
    gEngine->arrangerState(v, AST_COUNT);
    jsize n = std::min<jsize>(env->GetArrayLength(out), AST_COUNT);
    env->SetIntArrayRegion(out, 0, n, reinterpret_cast<jint*>(v));
}
FN(jboolean, nativeEnsureSlot)(JNIEnv*, jobject, jint slot) { return gEngine->ensureSlot(slot) ? JNI_TRUE : JNI_FALSE; }
// ---------------------------------------------------------------- sample packs (assets/samples/*.nsp)
#ifndef NIGUN_HOST
namespace {
jobject gAssetRef = nullptr;
AAssetManager* gAssets = nullptr;
bool readAsset(void* ctx, const char* name, size_t maxBytes, std::vector<uint8_t>& out) {
    auto* am = static_cast<AAssetManager*>(ctx);
    if (!am) return false;
    AAsset* a = AAssetManager_open(am, name, maxBytes ? AASSET_MODE_RANDOM : AASSET_MODE_STREAMING);
    if (!a) return false;
    off_t n = AAsset_getLength(a);
    if (maxBytes && (size_t)n > maxBytes) n = (off_t)maxBytes;
    out.resize((size_t)n);
    size_t got = 0;
    while (got < (size_t)n) {
        int r = AAsset_read(a, out.data() + got, (size_t)n - got);
        if (r <= 0) break;
        got += (size_t)r;
    }
    AAsset_close(a);
    return got == (size_t)n;
}
}  // namespace
#endif

/** Where sample packs come from: the APK's assets (Android) or a directory (host tests). Starts the loader. */
FN(void, nativeInitAssets)(JNIEnv* env, jobject, jobject assetManager, jstring dir) {
    SampleSetBank& bank = SampleSetBank::instance();
#ifndef NIGUN_HOST
    if (assetManager && !gAssetRef) {
        gAssetRef = env->NewGlobalRef(assetManager);   // keeps the Java AssetManager alive for the native pointer
        gAssets = AAssetManager_fromJava(env, gAssetRef);
        bank.setReader(readAsset, gAssets);
    }
#else
    (void)assetManager;
#endif
    if (dir) bank.setDirectory(str(env, dir));
    bank.start();
    // the reverb space in use loads now that the assets can be read
    if (gEngine) {
        const int space = (int)(gEngine->masterParam(MP_BUS_A_TYPE) + 0.5f);
        if (space > 0) SpaceBank::instance().requestAsync(space);
    }
}
/** Reverb spaces (MasterParam.BUS_A_TYPE): blocking load (tests, export) and state (0 none, 1 loading, 2 ready, -1 failed). */
FN(jboolean, nativeLoadSpace)(JNIEnv*, jobject, jint id) { return SpaceBank::instance().loadNow(id) ? JNI_TRUE : JNI_FALSE; }
FN(jint, nativeSpaceState)(JNIEnv*, jobject, jint id) { return SpaceBank::instance().state(id); }
FN(jlong, nativeSpaceBytes)(JNIEnv*, jobject) { return (jlong)SpaceBank::instance().loadedBytes(); }
FN(void, nativeRequestSampleSet)(JNIEnv*, jobject, jint id) { SampleSetBank::instance().requestAsync(id); }
/** Blocking load (export, tests). */
FN(jboolean, nativeLoadSampleSet)(JNIEnv*, jobject, jint id) { return SampleSetBank::instance().loadNow(id) ? JNI_TRUE : JNI_FALSE; }
/** 0 not loaded, 1 loading, 2 loaded, -1 failed. */
FN(jint, nativeSampleSetState)(JNIEnv*, jobject, jint id) { return SampleSetBank::instance().state(id); }
FN(jlong, nativeSampleSetBytes)(JNIEnv*, jobject) { return (jlong)SampleSetBank::instance().loadedBytes(); }


// ---- guided song: the band arranged offline (engine/ArrangeOffline.h)
/** Returns 5 longs per event: tick, part, note, on (1/0), velocity x 1000; null if the style is invalid. */
FN(jlongArray, nativeArrangeOffline)(JNIEnv* env, jobject, jbyteArray style, jlongArray ticks, jintArray cmds, jlong endTick) {
    std::vector<uint8_t> buf((size_t)env->GetArrayLength(style));
    env->GetByteArrayRegion(style, 0, (jsize)buf.size(), reinterpret_cast<jbyte*>(buf.data()));
    jsize n = env->GetArrayLength(ticks);
    std::vector<jlong> t((size_t)n); env->GetLongArrayRegion(ticks, 0, n, t.data());
    std::vector<jint> c((size_t)n * 3); env->GetIntArrayRegion(cmds, 0, n * 3, c.data());
    std::vector<OfflineArrCmd> list;
    for (jsize k = 0; k < n; ++k) list.push_back({(int64_t)t[(size_t)k], c[(size_t)k * 3], c[(size_t)k * 3 + 1], c[(size_t)k * 3 + 2]});
    std::stable_sort(list.begin(), list.end(), [](const OfflineArrCmd& x, const OfflineArrCmd& y) { return x.tick < y.tick; });
    std::vector<OfflineArrEvent> ev; std::string err;
    if (!arrangeOffline(buf.data(), buf.size(), list, (int64_t)endTick, ev, &err)) return nullptr;
    std::vector<jlong> outv(ev.size() * 5);
    for (size_t k = 0; k < ev.size(); ++k) {
        outv[k * 5] = ev[k].tick; outv[k * 5 + 1] = ev[k].part; outv[k * 5 + 2] = ev[k].note;
        outv[k * 5 + 3] = ev[k].on ? 1 : 0; outv[k * 5 + 4] = (jlong)(ev[k].vel * 1000.f);
    }
    jlongArray r = env->NewLongArray((jsize)outv.size());
    env->SetLongArrayRegion(r, 0, (jsize)outv.size(), outv.data());
    return r;
}
/** The decoded-PCM cache (mmap'ed): a directory on internal storage and the app build (a new build decodes again). */
FN(void, nativeSetSampleCache)(JNIEnv* env, jobject, jstring dir, jstring buildTag) {
    SampleSetBank::instance().setCacheDirectory(dir ? str(env, dir) : std::string(), buildTag ? str(env, buildTag) : std::string());
}
/** Heap budget for packs decoded without the cache (least recently used packs are unloaded beyond it). */
FN(void, nativeSetSampleBudget)(JNIEnv*, jobject, jlong bytes) { SampleSetBank::instance().setMemoryBudget((size_t)std::max<jlong>(bytes, 64 << 20)); }
/** Background loads at low priority (bit = pack id): a request for a pack a track needs still goes first. */
FN(void, nativePreloadSampleSets)(JNIEnv*, jobject, jint mask) { SampleSetBank::instance().preload((uint32_t)mask); }
/** States and progress of every pack id at once: out states[32] (0 not loaded, 1 loading, 2 loaded, -1 failed), progress[32] 0..1. */
FN(void, nativeSampleSetStates)(JNIEnv* env, jobject, jintArray states, jfloatArray progress) {
    SampleSetBank& bank = SampleSetBank::instance();
    jint st[kMaxSampleSets]; jfloat pr[kMaxSampleSets];
    for (int id = 0; id < kMaxSampleSets; ++id) { st[id] = id == 0 ? 0 : bank.state(id); pr[id] = id == 0 ? 0.f : bank.progress(id); }
    env->SetIntArrayRegion(states, 0, std::min<jsize>(env->GetArrayLength(states), kMaxSampleSets), st);
    env->SetFloatArrayRegion(progress, 0, std::min<jsize>(env->GetArrayLength(progress), kMaxSampleSets), pr);
}
/** True when a pack has been decoded into the cache before (its next load only maps it). */
FN(jboolean, nativeSampleSetCached)(JNIEnv*, jobject, jint id) { return SampleSetBank::instance().cachedOnDisk(id) ? JNI_TRUE : JNI_FALSE; }
/** Sample memory: [PCM of loaded packs, of it in the heap, in RAM for this process now (heap + mapped pages)] in bytes. Not cheap (reads /proc/self/smaps): call from a worker, at most every second. */
FN(jlongArray, nativeSampleMemory)(JNIEnv* env, jobject) {
    SampleSetBank& bank = SampleSetBank::instance();
    jlong v[3] = {(jlong)bank.loadedBytes(), (jlong)bank.heapBytes(), (jlong)bank.residentBytes()};
    jlongArray a = env->NewLongArray(3);
    env->SetLongArrayRegion(a, 0, 3, v);
    return a;
}
/** onTrimMemory(level): unloads packs no track uses, drops the cold parts of the ones in use. Returns bytes released. */
FN(jlong, nativeTrimMemory)(JNIEnv*, jobject, jint level) {
    std::bitset<kMaxSampleSets> keep;
    if (gEngine) gEngine->samplePacksInUse(keep);
    return (jlong)SampleSetBank::instance().trim(level, keep);
}
/** Instruments the player built (ids 64..127): the pack file and what plays while it loads (sustained or struck). */
FN(jboolean, nativeRegisterUserPack)(JNIEnv* env, jobject, jint id, jstring path, jboolean sustained) {
    return SampleSetBank::instance().registerUserPack(id, str(env, path), sustained ? FALLBACK_SUSTAINED : FALLBACK_STRUCK) ? JNI_TRUE : JNI_FALSE;
}
FN(void, nativeUnregisterUserPack)(JNIEnv*, jobject, jint id) { SampleSetBank::instance().unregisterUserPack(id); }
/** Packs (bit = id) some track uses now. */
FN(jint, nativeSamplePacksInUse)(JNIEnv*, jobject) { return gEngine ? (jint)gEngine->samplePacksInUse() : 0; }
