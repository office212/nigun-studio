# Performance: latency, CPU and memory (rounds 4-6)

**Nothing here was measured on the S25 Ultra.** Every number comes from the engine tests
(`engine-tests/`, `sampler_tests.inc`) and the Robolectric tests on the development host: a shared
4-core Intel Xeon at 2.1 GHz that other jobs were loading during these runs (load average 8 to 16), so
CPU figures drift by up to 2x between runs. Treat them as upper bounds and as ratios, not as phone
numbers. The phone's own counters are in the app (see "What the app shows" below).

## 1. Touch-to-sound latency

What the audio host (`app/src/main/cpp/android/OboeHost.cpp`) asks for:

| Setting | Value | Why |
|---|---|---|
| API | AAudio (Oboe 1.9.3), OpenSL ES only if AAudio fails | lowest latency path on Android 8.1+ |
| Performance mode | `LowLatency` | enables the fast mixer / MMAP path |
| Sharing mode | `Exclusive` | with LowLatency this asks for the **MMAP** path (no system mixer) where the device supports it |
| Format, rate | float, 48 kHz stereo | the engine's own format: no conversion in the callback |
| Callback size | one burst (Oboe's default when `setFramesPerDataCallback` is not set) | |
| Buffer | 2 bursts, grown by `oboe::LatencyTuner` only after an underrun; or a fixed number of bursts from Settings | double buffering is the lowest safe start |
| CPU performance hint | `setPerformanceHintEnabled(true)` + `reportWorkload(voices)` each callback (new) | ADPF (Android 12+) boosts the audio core before a heavy callback (a big chord) instead of after an underrun |
| Input (recording) | same flags, `VoicePerformance` preset, read non-blocking inside the output callback | full duplex without a second thread |

The app reports, live, whether the MMAP path is actually in use (`StreamInfo.mmap`, from
`OboeExtensions::isMMapUsed`), the burst, the buffer, AAudio's own output latency
(`calculateLatencyMillis`), xruns, and the touch-to-engine part measured per key press
(`TouchLatency.kt`). **Not verifiable here:** whether the S25 Ultra grants MMAP exclusive mode to this
app, its burst size and the resulting milliseconds. Settings shows all of it.

Things that add latency, to know about:
- The master **limiter's lookahead**: round 6 shortened it to 1 ms for live playing (the audio is
  delayed 59 samples = 1.2 ms instead of 155 = 3.2 ms); exports keep the 3 ms window. See section 7.
- A note handed to the engine waits for the next callback: on average half a burst.
- Bluetooth outputs add 100-250 ms (the app warns).

## 2. Memory model of the sample packs

Round 3 decoded every pack fully into 16-bit heap memory: 103 MB of PCM for the 9 MB of bundled Ogg,
decoded again on every start. With packs several times larger (more velocity layers, round robins,
release samples) that would cost hundreds of MB of heap, which is exactly what makes Android's
low-memory killer end an app in the background.

**Round 4: decode once into a PCM cache file, then mmap it** (`engine/SampleSet.h` explains it in detail).

- The first time a pack is used after install or an update, it is decoded (stb_vorbis, 3 threads) into
  `cacheDir/samples/<pack>.<hash>.pcm`: raw 16-bit PCM, every sample at a 4 KB page boundary. The hash
  covers the pack's tables and the app build, so an update re-decodes and the stale file is deleted.
  A small `.zones` file next to it keeps derived data (the phase alignment of velocity layers).
- Every later load opens and maps that file: **about 1 ms for the five packs bundled at the time**
  (decode was 1.2-2.2 s on this host). So the app preloads every bundled pack at start, at low
  priority, and a pack a track asks for jumps the queue (separate urgent loader thread).
- The pages are file-backed and clean. They count as the app's memory only while they are mapped in,
  and under pressure the kernel drops them instead of killing the app. A **prefetch thread** keeps the
  first 0.35 s of every sample of the packs in use resident (re-touched every second) and reads 0.6 s
  (x2 for notes pitched up) ahead of every playing voice, so the audio thread does not page-fault in
  practice. Under extreme memory pressure a fault can still happen: it costs a flash read (0.1-1 ms on
  UFS 4), not a crash. (`mlock` would rule it out, but apps get a very small locked-memory limit, so it
  is not relied on.)
- **onTrimMemory** (`AudioController` registers `ComponentCallbacks2`) calls `nativeTrimMemory(level)`:
  packs no track uses are unloaded (in the background: all of them; when memory runs low: those not
  played in the last 20 s), and the cold part of every sample of the packs in use is dropped
  (`madvise(MADV_DONTNEED)`; it comes back from the file through the prefetch).
- Unloading is safe while voices play: a voice holds a reference on its pack, and a pack is freed only
  when no voice uses it and two seconds have passed.
- Without a cache (the directory cannot be written, or the engine tests) packs are decoded into the
  heap as before, within a budget (`nativeSetSampleBudget`, default 1/8 of the phone's RAM); least
  recently used packs are unloaded to make room.

Measured with the five packs bundled at the time (engine tests, 102.9 MB of PCM; today's 18 packs hold
about 720 MB):

| | Round 3 (heap) | Round 4 (mapped cache) |
|---|---|---|
| Start: load all packs | decode every start (1.2-2.2 s of CPU on 3 threads) | first start after install/update: same decode, once; every later start: **1.2 ms** |
| One pack (guitar) | decode 50-200 ms | map **0.1-0.3 ms** |
| Sample memory in RAM right after loading | 102.9 MB (heap, not reclaimable) | heads: 4.5 MB for the guitar pack; 37 MB for all five in the JVM test (the kernel maps 64 KB around each touched page) |
| After 16 s of an 8-part band | 102.9 MB heap, process RSS 131 MB | 51.8 MB of the mapping in RAM, process RSS 85 MB |
| After `trim(RUNNING_LOW)` with every pack in use | no change possible | 85.8 MB dropped, 16.6 MB left, process RSS 52 MB |
| Disk | none | the decoded PCM, in `cacheDir`: 103 MB for these five packs, about 720 MB for the 18 packs the app has today (Android may clear it; it is then rebuilt on the next start) |

## 3. CPU

Host numbers (see the caveat at the top); per voice-second = microseconds of one core per second of
one voice.

| What | Measured |
|---|---|
| Sampled piano voice, one velocity layer | 845-1320 us per voice-second |
| Sampled piano voice inside a velocity crossfade (two layers read) | 1150-1480 us per voice-second; the same benchmark on main (round 3, one layer, no variation) 1.3x cheaper, run back to back |
| Physical models for comparison (per_kind_cpu_cost, same run) | 3500-8000 us per voice-second |
| Sympathetic strings (48 comb strings, pedal down) | 0.6-0.9 % of one host core per piano track, only while the pedal is down or the strings still ring; nothing when quiet |
| Voice stealing | a stolen voice keeps rendering for its 6 ms fade |
| **8-part band**: sampled piano, strings, nylon guitar, clarinet (mono, vibrato), sampled kit, darbuka, analog bass, oud model; insert EQ and reverb on every part, compressor on the kit, bus reverb; recording to WAV at the same time; 16 s in 192-frame (4 ms) callbacks | mean 376-622 us per callback = **9-16 % of one host core**; p99 430-760 us on a quiet moment of the host (4.5 ms when other jobs ran); up to 34 voices |

Not included: the convolution reverb another worker is building (its cost adds to the band figure).

Polyphony: 64 sounding voices per track (96 slots: the spare ones let up to 32 stolen voices fade out
at the same moment); physical models 26 per track (their delay lines exist for 32 slots). Memory per
track grows by about 0.4 MB (voice slots 117 -> 343 KB, sympathetic strings 196 KB): some 7 MB for a
song with a band.

Background threads: the urgent loader polls the audio thread's load requests every 25 ms; the prefetch
thread wakes every 4 ms while voices stream from mapped samples, every 40 ms when idle, every 200 ms
after a minute without voices (a new note plays its resident 0.35 s head until the next wake-up).

## 4. What the app shows (for the UI)

`AudioController.info: StateFlow<StreamInfo>` (call `refreshInfo()` every 0.5-1 s while a screen shows it):

- `cpuLoad` (smoothed share of the callback period, 1 = glitches) and `cpuPeak` (worst callback of the
  last second): show as a small "engine load" bar; warn above 0.7.
- `voices`, `voicesStolen` (since start; if it climbs while playing, the polyphony is the limit).
- `mmap`, `exclusive`, `aaudio`, `burst`, `bufferFrames`, `latencyMs`, `perfHint`: the latency path.
- `samplePcmMb` (PCM of the loaded packs), `sampleRamMb` (of it in RAM now), `appRamMb` (whole app RSS),
  refreshed every 2 s off the UI thread (`refreshMemory()` forces it).
- `standInNotes`, `packsLoading`.

`AudioController.sampleLoading: StateFlow<SampleLoadState>`: `loading` (pack ids loading now),
`progress` (0..1), `firstDecode` (true on the first start after install/update, when decoding takes
seconds), `ready(pack)`, and every pack's state. Suggested UI: a small spinner with
"טוען פסנתר..." / "Loading piano..." next to the instrument name while its pack is in `loading`, and on
`firstDecode` a one-line note "preparing instruments for the first time". A note played while loading
is **not** silent: a light synthesised stand-in plays it and crossfades into the recording when it
arrives (80 ms), so the UI should never block playing.

`AudioController.preload(packs, urgent)`: call with `urgent = false` when an instrument or a style is
highlighted (before it is chosen) and `urgent = true` when it is chosen. All bundled packs are already
preloaded at start; this matters for packs added later and after a trim.

## 5. How to reproduce

```bash
cmake -S engine-tests -B engine-tests/build && cmake --build engine-tests/build -j2
./engine-tests/build/engine_tests sampler          # crossfades, round robins, release, legato, pedal, quarter tones, stealing, first note, band CPU
./engine-tests/build/engine_tests sample_          # PCM cache, trim, pack format v2
./gradlew :app:testDebugUnitTest --tests studio.nigun.sound.SampleLoadingTest
```


## 6. Sound chain under full load (round 4: convolution reverb, effects, master, recording)

Measured by the engine test `full_band_with_convolution_and_recording_cpu`
(`engine-tests/fx_tests.inc`) on the build host: an x86-64 virtual machine with 4 shared cores,
the engine built `-O3 -ffast-math` as for the app. **These are host numbers, not phone numbers**; the
phone reports its own load in Settings (AudioController `StreamInfo.cpuLoad`).

The load: the 8-part arranger band (drums, bass, two chord parts, pad, three phrases; drum synth,
analog, piano model, bowed, accordion, plucked, reed and lute models) with the live melody slot, every
part through its EQ, compressor and insert reverb and sending to the reverb bus, a chord change every
0.4 s, a melody note every 0.2 s, the default master chain (EQ, glue compressor, true-peak limiter),
MIDI recording of the band and audio capture of the microphone input to a WAV file, 192-frame
callbacks (4 ms at 48 kHz), 15 s.

| Configuration | Time per 4 ms callback (mean) | Share of one host core |
|---|---|---|
| Band, classic (FDN) reverb | 550 us | 13.8 % |
| Band + convolution reverb (wedding hall, 1.9 s response) | 569 us | 14.2 % |
| + phone-speaker profile + MIDI and audio recording | 594 us | 14.8 % |

No allocation in the audio callback in any of them (checked by the test's allocation counter). The
worst single callback on this shared machine varied between 1.2 and 5.6 ms from run to run (the
machine's load average was about 7 on its 4 cores while measuring: other jobs); the mean is the
stable figure (three runs within 5 %).

The pieces on their own (one host core, per second of stereo audio):

| Piece | ms of CPU per second of audio |
|---|---|
| Convolution, room (0.69 s response) | 7.2 |
| Convolution, small hall (1.61 s) | 9.7 |
| Convolution, wedding hall (1.89 s) | 10.7 |
| Convolution, plate (2.60 s) | 12.4 |
| Convolution, stone sanctuary (2.90 s) | 14.3 |
| True-peak limiter (20 kHz band limit, 8x detector) | 4.1 |
| Classic FDN reverb | 4.9 |
| Distortion, 4x oversampled (only when switched on) | 8.4 |

The convolution's work per 256-sample block is even: the head (16 partitions of 256) is computed
every block, the tail (2048-sample partitions) one eighth per block, so there is no burst every
2048 samples.

### Memory

| What | Size |
|---|---|
| Reverb spaces in the APK (`assets/ir/*.wav`, float) | 2.7 MB |
| One loaded space (kernel spectra): room / small hall / wedding hall / stone / plate | 0.6 / 1.2 / 1.5 / 2.2 / 2.0 MB |
| All five loaded | 7.5 MB |
| Convolver state (input spectra for up to 4.2 s, output ring) | 1.6 MB per renderer |

Only the space in use is loaded (in the background, 2-10 ms of work on the host); the classic
reverb plays until it is ready.

### Estimate for the S25 Ultra

Not measured on the phone. The Snapdragon 8 Elite's performance cores are at least as fast per core
as this virtual machine's, and the engine's inner loops (the convolution's multiply-accumulate over
split complex arrays, the limiter's interpolator) are plain loops that the NDK's clang vectorises
for NEON (checked with the NDK's clang, `-Rpass=loop-vectorize`: the head and tail multiply-accumulate
loops are vectorised 4 wide). Expect the shares above or lower; the convolution adds about 1 % of one core, the whole
round-4 chain (convolution, limiter, speaker profile) about 2 %.


## 7. Playing feel (round 6): latency, touch velocity, glide, key size

All numbers below come from the tests named, on the development host (JVM + host-built engine), not
from the S25 Ultra. Reproduce: `./engine-tests/build/engine_tests live_` and
`./gradlew :app:testDebugUnitTest --tests 'studio.nigun.ui.perform.PlayFeelTest' --tests 'studio.nigun.ui.perform.DrawnInstrumentVelocityTest'`.

### Touch to sound, piece by piece

| Step | Before (round 5) | Now | How it is measured |
|---|---|---|---|
| Touch event -> note handed to the Play screen's sink | same call stack | same call stack, **median 0.56-0.87 ms, p95 4-11 ms on the loaded host JVM** | `PlayFeelTest.touchReaches...`: a real MotionEvent into the app's view, `System.nanoTime` before dispatch and in the sink; the test asserts the note arrives *before `dispatchTouchEvent` returns* (no frame, no recomposition, no main-thread hop) |
| -> note in the engine's queue | posted under a `std::mutex` shared with MIDI and the band | **lock-free MPSC ring** (`Mpsc` in `engine/Common.h`), median 0.76-1.3 ms after the touch on the host | same test; engine test `live_queue_is_lock_free_and_loses_nothing` (4 threads x 20 000 events, none lost or reordered) |
| Waiting for the next callback | on average half a burst | unchanged (half a burst: 1 ms at a 96-frame burst) | |
| Note-on -> first non-zero sample in that callback | instrument starts at frame 0-1, then **155 samples of limiter delay (3.2 ms)** | instrument starts at frame 0-1 (hammered model: 93, its own hammer travel; bowed: 25), then **59 samples (1.2 ms)** | engine test `live_note_sounds_in_the_first_burst` (9 engine families, 96-frame callbacks: first sample at frame 59-152 now, 155-248 before); `PlayFeelTest`: 40 of 40 key presses sound in the first 96-frame callback after the touch, first sample at frame 0..61 |
| Buffer | 2 bursts, `LatencyTuner` grows it on underruns | unchanged (Oboe's own minimum; MMAP exclusive + LowLatency + performance hint were already on) | |

Saved on every note: **2.0 ms** (limiter window), plus no lock between a touch and the audio thread. The
limiter keeps its guarantee with the 1 ms window: engine test
`live_limiter_window_is_1ms_and_still_never_over_ceiling` (drums + bass driven +15 dB: -1.08 dBTP
against the -1 dBTP ceiling, 16x reference). Settings now gets the touch -> engine part to the
microsecond on Android 14+ (`MotionEvent.getEventTimeNanos`; whole milliseconds before).

### Touch velocity, end to end (light tap high on the key vs firm strike at its front)

Real MotionEvents with the finger's contact size (34 px vs 96 px of touch major), through the Play
screen keyboard, the engine and its master chain; peak level of 20 ms windows. Velocities sent:
0.14 / 0.45 / 0.98 (light / medium / firm).

| Instrument | Light -> firm |
|---|---|
| Grand piano | 28.5 dB |
| Electric piano (tine) | 17.1 dB |
| Nylon guitar | 18.7 dB |
| Violin (sampled) | 30.8 dB |
| Arabic violin | 19.4 dB |
| Oud | 30.3 dB |
| Qanun (recorded) | 17.1 dB |
| Ney | 19.8 dB |
| Clarinet / klezmer clarinet | 17.3 / 16.6 dB |
| Marimba | 16.5 dB |
| Mizrahi lead | 19.0 dB |
| Organ (jazz) | 1.5 dB: no touch dynamics, by design (swell pedal = expression) |
| Maqam keyboard: oud / Arabic violin / qanun | 20.1 / 18.8 / 16.0 dB |
| Drawn piano / drum kit snare | 28.9 / 13.3 dB (snare 11.4 dB before round 6's fix below) |
| Drawn darbuka, doum (recorded pack) | 13.3 dB (3.0 dB before round 6's fix below) |

Every melodic family lands between 16 and 31 dB; the drum kit and the darbuka 13 dB. Round 6 fixed
the weak spot of the recorded drums: their level followed the recorded velocity layers alone, and the
FreePats darbuka doum's two layers are 1.5 dB apart (3.0 dB from a light tap to a firm strike). Now
every recorded stroke takes its level from the engine's velocity law (0.6 x VEL_SENS: 19 dB over the
whole range, 13.2 dB from velocity 0.31 to 1.0, -3.8 dB at 0.8) and its timbre from the layer; each
layer is first brought to the level of the top layer (the loudest 10 ms of its first 300 ms, measured
when the pack loads). A hit at full velocity plays the top layer as before. Measured per stroke
(`SamplePackTest.recordedDrumsHaveATouchRange`, velocity 0.31 -> 1.0): darbuka doum / tek / slap
13.5 / 13.3 / 13.5 dB, Egyptian darbuka 13.2 / 13.2, riq 13.3 / 12.8 / 13.3, bendir 13.2 / 13.2,
tof 13.1 / 13.3, mazhar 13.1 / 13.2, acoustic kit kick / snare / closed hat / tom 11.9 / 12.9 /
11.7 / 13.3 dB. The drum presets' typical phrase (velocity 0.8) then sat 1-3 dB lower: their
PresetLevels gains were regenerated (+0.1 to +2.8 dB; the rock kit, already at the +12 dB limit, got
4 dB compressor make-up), and StyleLevels after them; the style table still has 0 too-close pairs.
Drum tracks saved in older projects keep their stored gain, so there they play 1-3 dB softer at
velocity 0.8 and as before at full velocity. The spread (piano and oud near
30 dB, qanun and marimba near 16) is in the instruments' own velocity response (sound models and
packs, not touched here). Note: the first hit of a fresh process can sound on the stand-in while a
pack loads (the tests load the packs first).

### Legato, glide and vibrato

- **Glide** (Play screen, beside the bend wheel; shown only for instruments that play one note at a time:
  violins, ney, clarinets, saxes, voices, leads; on by default; kept across restarts). A finger sliding
  along the piano keys or the maqam keys strikes the next note *before* letting go of the last one, and
  sends the engine a glide time equal to the time the finger took between the two keys (30-150 ms), so
  the pitch follows the finger. Chord-zone keys always strike. The piano and other polyphonic
  instruments never glide (no button, no glide sent: `PlayFeelTest.pianoNeverGlides...`).
- Proof (`PlayFeelTest.slidingAlongTheKeysGlidesOnMonoInstruments`, Arabic violin, E4 -> A4 in 190 ms):
  with Glide the pitch passes between the semitones (10 frames of 5 ms off the semitone grid, largest
  step between frames 43-138 cents) and the level never dips more than 0.8 dB (no new attack); with
  Glide off the pitch only sits on semitones (0 frames between, steps of 199 cents). Listen:
  `docs/audio/feel/violin-slide-glide.wav` and `violin-slide-strike.wav`.
- Before: the Play screen had no glide at all (the Slide ornament lived on the single-instrument
  screen only), and its sink sent glide to the selected track instead of the Play screen's slot.
- **Vibrato** by moving a held finger up or down its key (existing; verified): a steady synth lead
  A4 held still: 0 cents of pitch spread; finger rocking 0.25-0.45 of the key's height: 45 cents
  (`wobblingAHeldFingerAddsVibrato`).
- Overlapping fingers on a mono instrument = legato: unchanged (engine).

### Key size and scrolling (S25 Ultra, 1 dp = 0.178 mm)

| Layout | Keyboard | White keys | White key |
|---|---|---|---|
| Landscape, big keys (new default), chord buttons hidden | 833 x 215 dp | 15 | 55.5 dp = **9.9 mm** |
| Landscape, big keys, chord buttons shown | 645 x 215 dp | 12 | 53.7 dp = **9.6 mm** |
| Landscape, More keys, hidden / shown (round 5) | 833 / 645 dp | 23 / 21 | 36.2 / 30.7 dp = 6.5 / 5.5 mm |
| Portrait, big keys | 343 x 377 dp | 7 | 49 dp = **8.7 mm** |
| Portrait, More keys (round 5) | 343 dp | 9 | 38 dp = 6.8 mm |

- **More -> Keys**: Big keys / More keys, and "Keyboard follows my hand" (kept across restarts).
- **Follows the hand**: playing the outermost white key (or the black key beside it) moves the
  keyboard a third of its width that way once every finger is up (a held key never slides away),
  in a 160 ms glide, on whole keys. Off = locked. With left-hand chords on the keyboard the keys stay
  put, the split a third in from the left.
- **The strip over the keys** (octave names): drag it and the keys follow the finger, settling on whole
  keys; a quick swipe moves exactly one octave (left = higher). It never plays a note.
- The mini-map and the octave buttons are unchanged.
- Screenshots: `docs/screenshots/s25/*-play-piano-*.png` (big keys), `*-3oct-*` (More keys),
  `*-play-violin-glide.png` (the Glide switch).


## 8. Speed on the S25 Ultra (round 6): cold start, the first note, the whole load at once

**Nothing in this section was measured on the S25 Ultra** (there is no phone here, and the emulator
has no hardware acceleration). Every number is from the development host: a shared x86-64 VM with 4
cores, load average 3-9 from other jobs while measuring, the JVM + Robolectric for the app and the
engine's host build (same C++ sources, `-O3 -ffast-math`). Host numbers are good for *which step costs
what* and for ratios; they are not phone milliseconds. **The phone now measures its own start** and
shows it in Settings (below).

### 8.1 What the phone reports (new)

`StartupTrace` (app/src/main/java/studio/nigun/StartupTrace.kt) times every step before the first frame
in an `android.os.Trace` section (visible in a Perfetto capture of the phone) and keeps four
milestones, in ms since Android started the process (`Process.getStartUptimeMillis`):

| Milestone | When |
|---|---|
| first frame | the first draw of the window (`ViewTreeObserver.OnDrawListener`) |
| song on screen | the first frame drawn with the project open (the Play screen); also `reportFullyDrawn()`, so `adb shell am start -W` and Android's startup vitals see it |
| sound ready | the audio stream is running (a key plays from here on) |
| instrument recording | the Play-screen instrument's own recording is mapped (before that its notes play on the light stand-in) |

**Settings -> Audio -> live stream -> Startup** shows "song on screen" as the row's value, a line
with all four, and the four slowest main-thread steps by name (e.g. `vm.create 40 ms, audio.start 12 ms`).
The same report goes to logcat (tag `Nigun`, "startup: ...") when the song is on screen. Sections:
`app.fonts`, `vm.create` (with `vm.prefs`, `vm.repo`, `vm.audioController`, `vm.midi`, `vm.myRhythms`,
`vm.userInstruments`, `vm.arranger` inside), `projects.list`, `demo.build`/`demo.save` (first install
only), `project.read`, `engine.create`, `engine.assets`, `engine.stream`, `audio.start`, `project.open`,
`vm.perform`, `perform.ensureReady`.

### 8.2 Cold start: what ran before the first frame, and what moved

Measured by `StartupTimingTest` (the real MainActivity through Robolectric: create, start, resume,
measure + layout + draw at 1440 x 3120, then the draw listeners; twice: the first start after install,
then a later start with the project and the PCM cache on disk). Robolectric's clock is simulated, so
the wall-clock lines come from the test; the sections are real `System.nanoTime` durations.

| Step (thread) | Cold JVM, first start after install | Later start (warm JVM) | Notes |
|---|---|---|---|
| `vm.create` (main): prefs, repo, audio controller, MIDI, my rhythms, my instruments, arranger | 150-450 ms | 3-17 ms | the cold figure is the JVM loading classes (coroutines, flows, the arranger): ART with the baseline profile below does this ahead of time |
| `projects.list` (save thread) | 0.3-28 ms | 1.4-12 ms | already off the main thread |
| `demo.build` + `demo.save` (save thread) | 70-140 + 16-140 ms | - | first install only |
| **`project.read`** (JSON parse) | 1.4-29 ms | 0.9-8.9 ms | **was on the main thread inside `project.open`; now on the save thread** |
| `audio.start` (main) | 75-122 ms | 2.5-15 ms | engine create 0-5 ms, assets 0-3 ms; the host has no AAudio, the phone adds the stream open |
| `project.open` (main) | 39-85 ms (before: 60-65 ms incl. the read) | **1.1-5.4 ms** (before: 10.9-14.6 ms incl. the read) | applying the opened project (undo, engine sync) |
| `vm.perform` + `perform.ensureReady` (main, first composition) | 50-95 ms | 0.4 ms | |
| Activity create/start/resume, wall clock | 7.3-9.4 s | 0.75-1.6 s | dominated by a cold JVM + Robolectric + Compose class loading; not a phone figure |
| First measure + layout + draw, wall clock | 0.45-1.3 s | 0.11-0.21 s | software canvas on the host |

Project files: reading and parsing them (`StartupTimingTest.projectReadCost`): the demo (404 notes,
34 KB) 4.5-7.2 ms warm, 25-82 ms on the first read of a cold JVM; a big song (6 464 notes, 368 KB)
**20.6-26.2 ms warm**: that much main-thread time before the first frame is gone at every start.

What changed (behaviour the same):

1. **The project is read on the save thread** at startup (`StudioViewModel` init reads it right after
   listing the projects, while nothing is open; `openProject(id)` everywhere else is unchanged).
2. **No second stream open at startup.** On the phone `onAppForeground` (process ON_START) already starts
   the stream; the init then called `audio.start(false)` unconditionally, and `OboeHost::start` always
   closes and reopens the streams: one AAudio close + open (an MMAP exclusive stream; tens of ms of binder
   calls on phones generally, not measured here) on the main thread before the song appears. Now it
   reopens only if the stream is not running or the microphone is open (the same end state as before:
   running, microphone closed). The host's stand-in for Oboe cannot show this saving.
3. **Baseline profile for the app's own code** (`app/src/main/baseline-prof.txt`) and
   `androidx.profileinstaller` declared. The release APK already carried the Compose/activity/lifecycle
   libraries' profiles (2 009 rules merged by AGP) but **no rule for the app's code**, so on the phone
   the app's classes (startup, Play screen, keyboards, arranger, accompanist) ran interpreted and were
   JIT-compiled during the first starts and the first minutes of playing. Now: 14 818 app rules after
   wildcard expansion; the R8-rewritten profile grows from 8 765 to 15 062 lines; the binary
   `assets/dexopt/baseline.prof` from 4 615 to 5 638 bytes (checked with `:app:compileReleaseArtProfile`).
   On a sideloaded install profileinstaller writes the profile at the first start and ART compiles it
   at the phone's next idle dexopt (charging, idle), so the effect shows **from the second day**, or at
   once after `adb shell cmd package compile -f -m speed-profile studio.nigun`. Google's published
   figure for Compose apps is roughly 30 % faster cold start with a profile; **not measured here**.

Not changed, by measurement: the style library, rhythms, presets and maqam tables are already lazy and
cost under a millisecond on the warm path; fonts are installed as lazy `FontFamily` descriptions; the
hand-landmarker model loads only when the camera screen opens; all sample packs are preloaded at low
priority **after** the engine exists (mapping all of them takes about 1 ms after the first start).
On the first start after an install or update the packs decode (seconds of background CPU); the
Play-screen instrument then got its recording 2-4.5 s after the song appeared on the host, and plays
on the stand-in until then.

### 8.3 No instrument is silent on its first note

`FirstNoteTest`: every preset of the app (201 without the two empty samplers, which play a sample the
player puts on a song track and are not offered on the Play screen) plus an instrument built from a
recording (the kanun take), chosen on the Play screen's melody slot with a note in the **same moment**
(no callback between the choice and the note), 96-frame callbacks. Each recorded instrument twice:
pack mapped, and right after `onTrimMemory(COMPLETE)` unloaded it. 238 cases:

| | Result |
|---|---|
| Silent first note (nothing above -80 dBFS within 4 callbacks = 8 ms) | **0 of 238** |
| First sound in the first callback / the second / the 3rd-4th | 194 / 43 / 1 |
| First sound after the choice | median **1.31 ms**, max 6.25 ms (Slow Strings: their attack is slow by design) |
| Recording unloaded at the choice | 37 cases, every one sounds in the first or second callback (the stand-in or the pack mapped in time) |

Why some come in the second callback: a sample can only come out 59 frames after the callback starts
(the master limiter's 1.2 ms look-ahead, section 7), so an instrument whose own sound starts later than
37 frames into its note (the hammer of the upright, a bow, the first millisecond of quiet in the
percussion pack's darbuka/riq/bendir recordings) lands in the next callback: 1.3-3 ms, not silence.
Nothing needed fixing. The table per preset is written to `app/build/firstnote/first-note-table.txt`.

### 8.4 Smooth with band, reverb, recording and listening together

`FullLoadBenchmarkTest`: the Play screen through the app stack: a 6-part band (the most parts any
style of the library has; the one with the most recorded instruments: `oriental.baladi`, then the
`takht.classic` with the qanun's heterophony and `wedding.levant`), energy following and answers on,
the melody on the recorded solo violin with glide (a note every 150 ms, velocities varying), the
convolution reverb (wedding hall), each part's inserts, the microphone monitored with a sung signal at
its input and captured to WAV, the take recorded (Play-screen MIDI recording), volume and filter
automation on every song track, and the listening accompanist ticking at 120 Hz. Per callback; thread
CPU time excludes the moments the shared host took the core away (wall clock in brackets).

| Style, callback | mean | p99 | worst | budget |
|---|---|---|---|---|
| baladi, 96 frames (2 ms) | 201 us = **10.1 %** | 310-328 us = **15.5-16.4 %** (wall 326-359) | 457 us (one run: 2 277 us; wall up to 6 ms when other jobs ran) | 2 000 us |
| baladi, 192 frames (4 ms) | 401-406 us = 10.1 % | 496-531 us = 12.4-13.3 % | 665-758 us | 4 000 us |
| takht.classic, 96 frames | 211-213 us = 10.6 % | 373-399 us = 18.7-19.9 % | 568-1 201 us | 2 000 us |
| wedding.levant, 96 frames | 161 us = 8.1 % | 338-355 us = 17.3 % | 414-628 us | 2 000 us |

Up to 23 voices. The accompanist's tick on the UI thread: mean 1-10 us, p99 under 62 us per frame
(the 120 Hz frame is 8 333 us). p99 is far under half the budget in every case, so no engine hot spot
was changed this round. Engine test `arranger_listening_band_does_not_allocate_96_frames` (new): 8
parts of which 3 listen (heterophony, echo, ornaments), a player alternating phrases, rests, runs and
held notes, 20 s of 96-frame callbacks: **0 allocations in the audio callback**, mean 202-204 us, p99
263-269 us; denormals are flushed in the callback (`ScopedNoDenormals`, FPCR on ARM).

**Estimate for the S25 Ultra** (not measured): the Snapdragon 8 Elite's cores are at least as fast per
core as this VM's, and the inner loops vectorise for NEON (section 6), so expect these shares or lower:
roughly 10 % of one core on average, under 20 % at p99, at the 2 ms burst. The phone's own figure is in
Settings (CPU and CPU peak, xruns).

### 8.5 Reproduce

```bash
./gradlew :app:testDebugUnitTest --tests 'studio.nigun.perf.StartupTimingTest'      # run alone for cold-JVM figures
./gradlew :app:testDebugUnitTest --tests 'studio.nigun.perf.FirstNoteTest'          # build/firstnote/first-note-table.txt
./gradlew :app:testDebugUnitTest --tests 'studio.nigun.perf.FullLoadBenchmarkTest'  # build/perf/full-load.txt
./engine-tests/build/engine_tests arranger_listening
./gradlew :app:compileReleaseArtProfile   # app/build/intermediates/r8_art_profile, binary_art_profile
```
On the phone: Settings -> Startup; or `adb logcat -s Nigun | grep startup`; or a Perfetto trace with the
app's sections (`adb shell perfetto -o /data/misc/perfetto-traces/t -t 10s -a studio.nigun sched gfx view am`).
