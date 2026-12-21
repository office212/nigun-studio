package studio.nigun.audio

/**
 * JNI surface of the C++ engine (app/src/main/cpp). All functions are safe to call from any
 * non-audio thread; the engine hands data to its audio thread through lock-free queues.
 */
object NativeEngine {
    init { System.loadLibrary("nigun") }

    const val LIVE_NOTE_ON = 0
    const val LIVE_NOTE_OFF = 1
    const val LIVE_BEND = 2
    const val LIVE_EXPRESSION = 3
    const val LIVE_MOD = 4
    const val LIVE_SUSTAIN = 5
    const val LIVE_ALL_OFF = 6
    const val LIVE_TRILL = 7
    const val LIVE_VIBRATO = 8
    const val LIVE_SLIDE = 9
    /** track = pitch class 0..11 (255 = forget all), value = cents: a live retuning ahead of the song commit */
    const val LIVE_TUNE = 10

    const val MAX_TRACKS = 64
    const val METER_STRIDE = 3
    const val METER_SIZE = MAX_TRACKS * METER_STRIDE + 7

    external fun nativeCreate(): Boolean
    external fun nativeStart(withInput: Boolean, bufferBursts: Int, deviceId: Int): Boolean
    external fun nativeStop()
    external fun nativeIsRunning(): Boolean
    /**
     * [rate, burst, bufferFrames, latencyMs, xruns, inputOpen, exclusive, aaudio, cpuLoad, inputLatencyMs, voices,
     *  mmap, cpuPeak, perfHint, voicesStolen, stolenInAttack, cutShort, standInNotes, packsLoading, samplePcmMB]
     */
    external fun nativeStreamInfo(): FloatArray

    /** Returns null on success, otherwise the parse error. */
    external fun nativeCommitSong(bytes: ByteArray): String?
    external fun nativeSetTrackParam(slot: Int, id: Int, value: Float)
    external fun nativeSetTrackParams(slot: Int, values: FloatArray)
    external fun nativeSetMasterParam(id: Int, value: Float)

    external fun nativeLoadSampleWav(id: Int, path: String): Long
    external fun nativeFreeSample(id: Int)
    external fun nativeSampleFrames(id: Int): Long

    external fun nativePlay(fromTick: Double, countInBars: Int)
    external fun nativeStopTransport()
    external fun nativeSeek(tick: Double)
    external fun nativeSetLoop(on: Boolean, start: Long, end: Long)
    external fun nativePosition(): Double
    external fun nativeIsPlaying(): Boolean
    external fun nativeResetDsp()

    external fun nativeLive(type: Int, track: Int, note: Int, value: Float)
    external fun nativeSetMidiRecording(on: Boolean)
    external fun nativePollRecorded(ticks: LongArray, packed: IntArray, velocity: FloatArray): Int

    external fun nativeStartRecording(path: String, startTick: Double): Boolean
    /** [frames, startTick] */
    external fun nativeStopRecording(): DoubleArray
    external fun nativeInputPeak(): Float
    external fun nativeStartCalibration()
    /** -1 running, -2 failed, otherwise round-trip latency in frames at 48 kHz. */
    external fun nativeCalibrationResult(): Int

    external fun nativeMeters(out: FloatArray)
    external fun nativeSpectrum(out: FloatArray)
    external fun nativeEqResponse(slot: Int, freqs: FloatArray, out: FloatArray)

    external fun nativeRenderWav(song: ByteArray, path: String, startTick: Long, endTick: Long, soloSlot: Int,
                                 masterChain: Boolean, tailSeconds: Float, bits: Int): Long
    external fun nativeRenderProgress(): Float
    external fun nativeCancelRender()

    external fun nativePeaks(id: Int, start: Long, end: Long, buckets: Int): FloatArray
    external fun nativeDetectSlices(id: Int, maxSlices: Int): FloatArray
    external fun nativeSamplePeak(id: Int): Float
    external fun nativeProcessFile(op: Int, inPath: String, outPath: String, a: Float, b: Float, c: Float, d: Float): Boolean
    external fun nativeRepairWav(path: String): Long
    /** Pitch track of a sung / hummed WAV (engine/PitchTracker): [hop s, frames, then f0 Hz, voicing, dBFS, clarity per frame]; null if unreadable. */
    external fun nativeTrackPitchFile(path: String, hopSeconds: Float): FloatArray?
    /** The same for samples in memory (mono, any rate). */
    external fun nativeTrackPitch(samples: FloatArray, rate: Int, hopSeconds: Float): FloatArray
    external fun nativePitchCorrectTuned(inPath: String, outPath: String, root: Int, mask: Int, strength: Float, speedMs: Float, cents: FloatArray): Boolean
    external fun nativeTrackParamCount(): Int

    // ---- round 6 studio: vocal tools (engine/Vocal.h) and one-tap mastering
    /** Pitch correction into the maqam / scale (TD-PSOLA, formants kept). Returns [notes, voiced frames, mean error before c, predicted after c] or null. */
    external fun nativeCorrectVocal(inPath: String, outPath: String, root: Int, maskAsc: Int, maskDesc: Int, cents: FloatArray,
                                    amount: Float, speedMs: Float, vibrato: Float): FloatArray?
    /** A harmony voice from a vocal take (mode: 0 third up, 1 third down, 2 fourth down, 3 ison). Returns [notes, mean |interval| semitones] or null. */
    external fun nativeHarmonizeVocal(inPath: String, outPath: String, root: Int, maskAsc: Int, maskDesc: Int, cents: FloatArray, mode: Int): FloatArray?
    /** The harmony degree (fractional MIDI) the harmonizer gives a melody degree. */
    external fun nativeHarmonyTarget(root: Int, maskAsc: Int, maskDesc: Int, cents: FloatArray, melody: Float, mode: Int, prev: Float): Float
    /** Limiter drive that masters the song to [target] LUFS: [drive dB, LUFS, true peak dBTP, LUFS before the limiter, passes] or null. */
    external fun nativeMasterToTarget(song: ByteArray, startTick: Long, endTick: Long, target: Float, ceilingDb: Float): FloatArray?
    /** [integrated LUFS, true peak dBTP, sample peak dBFS, seconds] of a WAV, or null. */
    external fun nativeMeasureLoudness(path: String): FloatArray?
    /** Runs one audio callback now (tests on a machine without audio; refused while a real stream runs). */
    external fun nativeRenderBlock(left: FloatArray, right: FloatArray, input: FloatArray?): Boolean
    external fun nativeGetTrackParam(slot: Int, id: Int): Float
    external fun nativeGetMasterParam(id: Int): Float
    external fun nativeMasterParamCount(): Int

    // ---- arranger band (engine/Arranger.h, arranger/ArrangerApi.kt)
    /** Style blob from StyleEncoder (null = no style). Returns null on success, otherwise the parse error. */
    external fun nativeSetStyle(bytes: ByteArray?): String?
    external fun nativeArrCommand(cmd: Int, a: Int, b: Int)
    /** Fills ArrangerApi.ST_* (size 16). */
    external fun nativeArrState(out: IntArray)
    /** The band arranged offline over a command timeline: 5 longs per event (tick, part, note, on, velocity x 1000). */
    external fun nativeArrangeOffline(style: ByteArray, ticks: LongArray, cmds: IntArray, endTick: Long): LongArray?
    /** Allocates engine state for a slot that is not a song track (live slot 55). */
    external fun nativeEnsureSlot(slot: Int): Boolean
    /** Sample packs (assets/samples): where they come from, and their loading. Ids: SampleSetIds. */
    external fun nativeInitAssets(assetManager: Any?, dir: String?)
    external fun nativeRequestSampleSet(id: Int)
    /** Blocking load (export, tests). */
    external fun nativeLoadSampleSet(id: Int): Boolean
    /** 0 not loaded, 1 loading, 2 loaded, -1 failed. */
    external fun nativeSampleSetState(id: Int): Int
    external fun nativeSampleSetBytes(): Long
    /**
     * Instruments the player built (sampler/UserInstruments): pack ids 64..127 read from a file in app
     * storage. [sustained] picks the stand-in that plays while the pack loads. False for an id out of range.
     */
    external fun nativeRegisterUserPack(id: Int, path: String, sustained: Boolean): Boolean
    external fun nativeUnregisterUserPack(id: Int)

    // ---- sample pack memory (engine/SampleSet.h): decoded-PCM cache, preloading, trimming
    /** Decoded PCM cache on internal storage (mmap'ed); buildTag: a new build decodes again. Empty dir = heap only. */
    external fun nativeSetSampleCache(dir: String?, buildTag: String?)
    /** Heap budget for packs decoded without the cache. */
    external fun nativeSetSampleBudget(bytes: Long)
    /** Low-priority background loads, bit = pack id. */
    external fun nativePreloadSampleSets(mask: Int)
    /** Fills states[32] (0 not loaded, 1 loading, 2 loaded, -1 failed) and progress[32] (0..1) of every pack id. */
    external fun nativeSampleSetStates(states: IntArray, progress: FloatArray)
    /** True when the pack was decoded into the cache before (its next load is instant). */
    external fun nativeSampleSetCached(id: Int): Boolean
    /** [PCM bytes of loaded packs, of which in the heap, bytes in RAM for this process now]. Reads /proc: call off the UI thread. */
    external fun nativeSampleMemory(): LongArray
    /** ComponentCallbacks2.onTrimMemory: unloads unused packs, drops cold parts of the ones in use. Returns bytes released. */
    external fun nativeTrimMemory(level: Int): Long
    /** Packs (bit = id) the tracks use now. */
    external fun nativeSamplePacksInUse(): Int
    /** Reverb spaces (MasterParam.BUS_A_TYPE, see ReverbSpace): blocking load, state (0 none, 1 loading, 2 ready, -1 failed), memory. */
    external fun nativeLoadSpace(id: Int): Boolean
    external fun nativeSpaceState(id: Int): Int
    external fun nativeSpaceBytes(): Long
}
