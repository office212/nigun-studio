# The studio in the phone (round 6)

What a singer or a wedding player can do between recording and a finished file: record a voice, fix its
pitch in the maqam, add harmonies, cut and nudge clips with a finger, mix with sends and automation,
master to a loudness target with one tap, and export WAV, stems and MIDI with quarter tones.

## Audit: what existed before round 6, and the gaps

Audited 2026-12-20 on the round-5 main plus project safety and hum-to-song.

| area | existed | gap found |
|---|---|---|
| Voice recording | Audio tracks, arm + record (RecordScreen), latency compensation, takes, punch | — |
| Pitch correction | `correctPitch` (AudioTools.cpp): YIN per 5 ms frame, snaps each frame to the nearest tuned degree of `scaleMask` with the project's cents (round 4), 25 ms smoothing, a two-grain delay-line shifter. UI: one strength slider | Every frame is snapped on its own, so vibrato is flattened at full strength and a slow scoop jumps between degrees; no retune speed control; no "keep vibrato"; the shifter is not formant-aware (a granular resampler); the descent form is a union mask, so a descending Rast phrase can be pulled to the ascending B half-flat and vice versa; nothing measured the corrected pitch |
| Harmonies | none | everything |
| Audio clip editing | Arrange: drag to move (snap bar/beat/off), resize both edges (audio keeps sample offset), split at playhead, duplicate, pinch zoom. Clip editor: trim and fade handles on the whole-take waveform, gain slider, normalise, noise reduction, revert | No nudge, no split at a chosen point in the editor, the editor waveform cannot zoom (a 3-minute take is 600 px), no gesture tests |
| MIDI editing | Piano roll: draw / move / resize / erase / rubber-band select / velocity lane / quantize / scale lock, undo with gesture coalescing | Tests cover NoteOps, not the gestures |
| Mixer | Volume, pan, mute, solo, sends A (reverb spaces) and B (tempo delay) per strip, inserts on the FX screen, meters, GR | Sends were real but stepped once per ~5 ms block (not glided like the fader), not automatable |
| Automation | Model (`AutomationLane`), wire format, engine reads lanes once per ~5 ms slice; volume smoothed. Lanes drawn only inside the piano roll of a MIDI clip: volume, pan, filter | Audio tracks (the voice!) could not get automation at all; no send lanes; no way to record knob moves; not shown on the arrange screen; nothing measured that the rendered level follows the curve |
| Mastering | Master EQ / glue comp / saturation / width / limiter with 5 presets (Clean, Gentle, Warm, Loud, Wide), LUFS M/S/I and true-peak meters | No loudness target: a preset gives whatever loudness the song happens to reach; no one-tap "master to −14 LUFS" with a measured result |
| Export | WAV 16/24, AAC, stems (one WAV per audible track, master chain off, same range and tail), MIDI with per-channel pitch bend for quarter tones, project package, backup | Stems were never checked against the mix; stems cannot be made with the master on |

## What round 6 added

See the sections below; every number is produced by a test in `app/src/test` and printed in its output.

### 1. Voice: pitch correction into the maqam, and harmonies (engine/Vocal.cpp, edit/VocalTools.kt)

- **Analysis**: the pYIN tracker (PitchTracker.cpp, 5 ms hop), each voiced frame's period refined at 48 kHz
  (difference function within ±3 %, parabolic peak). The note under the vibrato is a running median over one
  vibrato cycle; notes are segmented with hysteresis (a new degree must be 15 c nearer for 30 ms).
- **Degrees**: every tuned degree of the project's scale with the project's own cents (`Project.tuning()`:
  school, descent, the player's offsets). With descent AUTO a falling line takes the descending form and a
  rising one the ascending form (Rast: B half-flat up, B-flat down) unless the singer clearly sang the other.
- **Correction**: Natural (80 ms retune, vibrato kept), Tight (25 ms, half), Hard (0 ms, flat), plus
  strength and keep-vibrato sliders. Always from the original take; Revert restores it.
- **Shifter**: TD-PSOLA (pitch marks on the glottal peaks, two-period Hann grains spaced by the exact
  period / ratio). Formants stay with the singer's mouth.
- **Harmony** (new audio track under the voice, same placement, panned, −5 dB, same sends): Western
  scales get the scale's own third above / below (major or minor as the scale has it). A maqam is not
  harmonised in thirds (its thirds are neutral and the tradition is heterophonic), so the choice is a
  **fourth below** (the maqam degree nearest a pure fourth, so it stays in the maqam: under E half-flat it
  is B half-flat) and an **ison / qarar** drone: the tonic or the fifth held under the melody (it holds
  while it stays between a step and an octave under the melody, then moves).

Measured (`VocalToolsTest`, pitch of the written file):

| test | before | after |
|---|---|---|
| Rast line on C, 15 notes sung 15–35 c off with ±45 c vibrato and a scoop, **Hard** | 24 c from the degrees | median 0.5 c, worst 0.9 c (independent Goertzel meter: all within ±1.0 c); vibrato s.d. 28.5 c → 1.1 c |
| same, **Natural** (vibrato kept) | 24 c | median 4.5 c, worst 6.5 c; vibrato s.d. 28.5 c → 28.9 c (kept) |
| E half-flat (354.6 c over C, Levantine) | +31 c | +0.3 c |
| B going up / B going down in Rast | — | 70.645 (B half-flat 70.636) / 69.970 (B-flat 69.961) |
| hum worker's synthetic Rast hum (42 notes, singer 14 c sharp), Tight | median 15.2 c | 1.4 c; its nine E half-flats within ±1.4 c |
| real CC0 hum (Freesound 183565) to 12-TET | 25.1 c from the nearest semitone | 9.7 c (Tight, a real voice glides between notes) |
| QuarterToneChainTest stage 8 / 8b (E half-flat, descending B-flat) | +22 c | +0.00 c / +0.01 c |

Harmony intervals, measured between the voice and the harmony file, note by note:

| voice | intervals (c) | error |
|---|---|---|
| 3rd above, G major tune | 400 300 300 401 400 401 300 300 399 299 400 | median 0.4 c, max 0.9 c |
| 3rd below | −301 −299 −401 −300 −301 −300 −401 −300 −301 −401 −301 | median 1.1 c, max 1.5 c |
| 4th below, Rast on C (E half-flat → B half-flat = −491) | −498 −499 −491 −499 −497 −498 −491 −497 −499 | median 0.6 c, max 1.6 c |
| ison, Rast on C (the fifth G held under C D E½♭ F G F E½♭ D C) | −498 −703 −854 −995 −1199 −997 −852 −701 −497 | median 0.8 c, max 1.1 c |

Formants: a vowel moved down a fourth by PSOLA has a 300–3000 Hz spectral centroid of 668 Hz; the same
synthetic singer singing that note has 663 Hz, a resampler would give 581 Hz.

Listen: `docs/audio/r6/studio-vocal-rast-before.mp3`, `…-corrected-hard.mp3`, `…-corrected-natural.mp3`,
`studio-real-hum-corrected-12tet.mp3` (input: `hum-to-song-real-voice-input.mp3`),
`studio-harmony-major-thirds.mp3`, `studio-harmony-rast-fourth-ison.mp3` (voice centre, harmonies left/right).
The test voices are synthetic (additive harmonics under vowel formants); the real hum is the only real voice.

### 2. Finger editing

Clip editor: zoom buttons and Fit, a finger drag away from the handles scrolls the zoomed view, a double tap
splits the clip there, nudge by the grid or by 10 ms. The editors now fill only the space under the clip
header (before, the bottom of the clip editor — Revert, and now Harmony — was pushed under the navigation
bar and could not be scrolled to). Proved by `StudioGestureTest` through the real screens: piano roll draw,
move (+1 beat, +2 semitones), resize from the end, rubber-band select + move-many, velocity lane, then six
undos give the empty clip back; audio trim start (offset 0.25 of the take, the end stays put), fade in,
nudge (+19 ticks = 10 ms at 120 BPM), zoom, double-tap split, four undos restore the clip; the Hard
correction and the 3rd-above harmony buttons; undo removes the harmony track.

### 3. Mixer: sends and automation

- Send levels now glide sample by sample like the fader instead of stepping once per block.
- Automatable: volume, pan, reverb send, delay send, filter (FX screen card, piano roll lanes, and new):
  **an automation lane on the Arrange screen** (button "Automation"): pick the parameter, draw with a finger
  (a stroke replaces its time range), tap to add a point, long-press to remove one, clear; the curves are drawn
  over every track's clips. Works for audio tracks (the voice) too, which before had no way to get a lane.
- **Write**: with Write on (Arrange lane or Mix screen), moving a track's volume / pan / send / filter while the
  song plays records the move into its lane (touch mode: replaces what was there since the last write);
  a knob gesture is one undo step.

Measured (`StudioMixTest`, rendered WAV): a V-shaped volume lane (0 → −24 → 0 dB) against the same song
without it, 149 windows of 100 ms: mean |error| 0.04 dB, worst 0.06 dB. Pan lane −1 → +1: R−L balance within
0.4 dB of the equal-power law at 7 points. Reverb send lane closed then open: wet signal −175 dB (none) while
closed, −1.8 dB re dry while open. Write: six knob moves while playing became a lane in time order; one undo
removes the whole pass; without Write a move changes the knob and leaves no lane.

### 4. One-tap mastering

Mix screen, card "Master": a loudness target (−16 / −14 / −11 / −9 LUFS, stored with the project as
`MST_TARGET_LUFS`) and the button. It renders the song once through the master chain without the limiter,
then finds the limiter drive that lands the integrated loudness on the target (only the limiter and the
BS.1770 meter run again, secant steps, ≤ 6 passes). If a loud target needs more than the limiter's full
18 dB, the glue compressor is pushed 6 dB lower (ratio +1) and it measures again (at most twice) — the
card says so. Character, width, EQ and ceiling are the existing chain and knobs. One undo step.

Measured on the exported WAV (demo song, ceiling −1 dBTP): target −14 → **−14.00 LUFS**, −1.09 dBTP (drive
+5.8 dB, 3 passes); −9 → **−9.02 LUFS**, −1.08 dBTP (glue pushed once, drive +9.3 dB); −16 → −16.00 LUFS.

### 5. Export

Stems (the Export screen's path, master chain off): 6 files, all the same length as the mix render
(1 121 740 frames); summed they equal the mix rendered with the master chain off to **−65 dB** residual
(24-bit files). MIDI: one track chunk per instrument/drum track plus the conductor, quarter tones as
per-channel pitch bend (also `MidiQuarterToneTest`). Project package and backup are unchanged.

### Screenshots

`docs/screenshots/studio/`: `10-piano-roll-*.png`, `20-audio-clip-zoomed.png`, `21-audio-clip-vocal-tools.png`,
`30-arrange-automation-lane.png`, `40-mix-master-button.png`.

### Weak, honestly

- Test voices for the exact numbers are synthetic; on the one real hum the result is 9.7 c from the
  semitones, not 1 c (a real voice glides; the correction holds the note centres, not the glides).
- PSOLA artefacts on breathy or creaky voice and on octave errors of the tracker are not measured; a
  harmony more than a fourth away (the ison down to an octave) sounds more synthetic than the fourth.
- Harmony timing is the voice's own (no humanised offset), so the voices are perfectly together.
- Automation is read every engine slice (~5 ms) and smoothed for volume / pan / sends; the filter steps per slice.
- Stems are made with the master chain off (by design: they sum to the mix); there is no "stems through the master".
- MIDI tuning is the project's one table: a mid-song modulation (chord-track maqam) is not re-bent in the MIDI file.
