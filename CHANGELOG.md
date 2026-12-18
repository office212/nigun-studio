# Changelog

## 0.1.0 — first build (not yet released to `main`)

### Built

**Engine (C++17, Oboe)**
- One real-time renderer for playback and export. Events are scheduled on the audio thread
  with sample accuracy (also across loop wraps and tempo changes); no UI timers, no locks or
  allocation in the callback.
- Instruments, all synthesised: virtual analog (PolyBLEP oscillators, unison up to 7, sub,
  noise, SVF filter, two ADSRs, LFO with delay, glide, mono/legato), FM electric piano / bells /
  mallets, Karplus-Strong guitars, basses and world strings, nine-drawbar organ with percussion
  and key click, modal piano (two strings per partial, inharmonicity, two-stage decay, hammer
  noise), formant choir (vowel morphing), drum and percussion synthesis (5 kits incl. darbuka,
  riq, frame drum, tabla, cajon, udu), sampler (keys mode and slice-pads mode). 32 voices per
  track, 64 tracks.
- Per-track inserts: 4-band EQ, compressor, distortion, saturation, filter, chorus, tempo-synced
  ping-pong delay, 8-line FDN reverb. Two send buses (reverb, delay). Volume/pan/mute/solo.
- Master: mastering chain (EQ, glue compressor, saturation, width), look-ahead limiter,
  BS.1770 loudness (momentary / short-term / gated integrated), 4× oversampled true peak,
  spectrum feed.
- Automation of any track parameter (UI draws volume, pan and filter).
- Recording: full-duplex input, streaming to WAV on a writer thread with periodic header
  updates; latency-compensated placement; crash/power-loss recovery of an interrupted take.
  MIDI recording of everything played live (touch, MIDI keyboards, camera).
- Round-trip latency measurement, offline export, noise reduction (spectral gating), gentle
  pitch correction (YIN + grain shifter), onset slicing.
- Stream handling: exclusive low-latency AAudio, burst-based buffer with automatic tuning,
  reopen on disconnect, restart on headphone/USB/Bluetooth changes, audio focus (calls),
  "becoming noisy" stop, foreground service + wake lock while recording.

**App (Kotlin, Compose)** — Hebrew RTL and English
- Song (timeline): tracks, drag to move (also between tracks), trim start/end, extend (MIDI
  content loops), split at playhead, duplicate, delete, loop region by dragging the ruler,
  pinch zoom, snap. Mute/solo/arm per track. Add instrument, drum, audio or sampler tracks.
- Edit: piano roll (draw, select, erase, resize, move, velocity lane, automation lanes,
  quantise, swing, humanise, arpeggio, legato, transpose, scale lock, diatonic chord drawing).
  S Pen: pressure → velocity, side button erases. Step sequencer for drums with 16 editable
  genre patterns (incl. maqsum, baladi, saidi, ayoub). Audio clip editor (trim, fades, gain,
  normalise, noise reduction, pitch correction, revert).
- Play: multi-touch keyboard (velocity from strike position and contact size, glissando),
  4×4 pads, guitar neck with chord shapes and strumming, chord strip, theremin, sampler set-up
  (record/import, trim, root, slices). Haptics via vibration primitives. USB and Bluetooth LE
  MIDI input.
- Air (camera): on-device hand tracking with keys, drums, guitar and theremin modes,
  calibration, smoothing, confidence threshold, hand-lost indicator, latency panel, lens choice
  and exposure/focus lock.
- Mix: channel strips with live meters, faders, pan, sends, FX screen with an interactive EQ
  graph; master with LUFS, true peak, spectrum, mastering presets, limiter.
- Composition assistant (rule-based, labelled as such), per-part variations.
- Projects: autosave after every edit (atomic write + backup), list, duplicate, delete, rename.
- Export: WAV 16/24-bit, AAC (.m4a), stems, MIDI, project package; Save to Music, Save as,
  Share (Quick Share). Import project packages and any audio the phone can decode.
- Demo project "Evening Light" (8 bars, 6 tracks).
- Settings: language, buffer, stream info, monitoring, input gain, background behaviour,
  battery optimisation shortcut, haptics, MIDI devices. Latency calibration (loopback and tap).
- CI: engine tests, unit tests, signed release APK, GitHub Release on every push to `main`.

### Tested — what actually ran

| Acceptance test | What ran | Result |
|---|---|---|
| APK builds in CI, signed, installs clean | `assembleRelease` locally: 29 MB, `apksigner verify` OK, min API 26 / target 35, arm64-v8a + x86_64. Installed and launched on an **Android 14 x86_64 emulator** (software CPU emulation). CI run on GitHub: see the PR checks. | pass locally |
| Demo plays all tracks in sync; loop returns without a jump | Engine test `loop_wraps_without_jump`: odd callback sizes, notes on the downbeat and right before the loop end land on exactly the same sample every pass. `kotlin_snapshot_fixture_parses`: every one of the 6 demo tracks renders audio. On the emulator Play starts and the transport moves, but the emulator is far too slow for real-time audio, so **I have not listened to it**. | pass (measured) |
| Drawn note is heard, saved and survives force-close | `drawnNoteSurvivesSaveAndReload` (JVM, same save path as autosave, fresh repository instance). On the emulator: force-stop and relaunch reopened the project. Drawing a note by hand on the emulator was not practical (touch input is delayed by tens of seconds). | pass |
| Every effect changes the sound; every mixer control changes the mix | `every_insert_effect_changes_the_sound` (EQ +12.0 dB at 1 kHz, compressor dynamic range 9.1→2.8 dB, distortion/saturation harmonics, filter −38 dB at 5 kHz, chorus difference, delay/reverb tails) and `mixer_controls_change_the_mix` (volume −6 dB exact, pan, mute, solo, both sends, master volume). | pass |
| WAV export opens outside the app with the right length; project export/import restores state | Exported WAV read by Python's `wave` module and `ffprobe` (24-bit, 48 kHz, stereo, 6.3334 s = 2 bars at 90 BPM + 1 s tail). `packageExportImportRestoresTheSameState` and `jsonRoundTripIsExact`. | pass |
| Composer: two different results with the same settings; every clip editable | `sameSettingsGiveDifferentSongs`, `everyGenreMoodAndStructureProducesPlayableEditableClips` (all 10 genres × 6 moods × 4 structures), `variationChangesOnlyItsTrack`. | pass |
| Engine unit tests in the repo, running in CI | `engine-tests/` — 671 checks: timing, loop, mix, effects, loudness/true peak, limiter, instruments, drums, sampler, no allocation in the callback, recording alignment, crash repair, latency measurement (simulated), export length, metronome not exported, noise reduction, pitch correction, slicing, CPU throughput, cross-language snapshot. | pass |
| Kotlin unit tests | 56 tests: formats, repository, editing, undo, composer, parameter tables vs C++, WCAG contrast, export headers, MIDI parser, EQ maths, gesture engine for the camera. | pass |

### Not tested on a real phone — honestly
Nothing ran on a physical device. **Not tested:** real audio output and latency, microphone
recording, monitoring, Bluetooth/USB headphones, MIDI hardware, the S Pen, haptics, both
cameras, MediaPipe on a real hand (gesture logic is tested only with synthetic hand paths),
the GPU delegate, export to MediaStore and sharing, background recording with the screen off,
calls interrupting playback. Use the five-minute checklist in the pull request description on
the S25 Ultra.

### Known limitations
- One audio thread renders everything (see SUGGESTIONS.md).
- Audio clips are not time-stretched when the tempo changes.
- Stems are rendered with the current mute/solo state.
- Integrated loudness accumulates from when the project was opened.
- MP3 export is not offered (no MIT-compatible encoder on Android; AAC is offered).
