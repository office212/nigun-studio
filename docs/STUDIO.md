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
| Mixer | Volume, pan, mute, solo, sends A (reverb spaces) and B (tempo delay) per strip, inserts on the FX screen, meters, GR | Sends were real but not smoothed (a knob move clicked), not automatable |
| Automation | Model (`AutomationLane`), wire format, engine reads lanes once per ~5 ms slice; volume smoothed. Lanes drawn only inside the piano roll of a MIDI clip: volume, pan, filter | Audio tracks (the voice!) could not get automation at all; no send lanes; no way to record knob moves; not shown on the arrange screen; nothing measured that the rendered level follows the curve |
| Mastering | Master EQ / glue comp / saturation / width / limiter with 5 presets (Clean, Gentle, Warm, Loud, Wide), LUFS M/S/I and true-peak meters | No loudness target: a preset gives whatever loudness the song happens to reach; no one-tap "master to −14 LUFS" with a measured result |
| Export | WAV 16/24, AAC, stems (one WAV per audible track, master chain off, same range and tail), MIDI with per-channel pitch bend for quarter tones, project package, backup | Stems were never checked against the mix; stems cannot be made with the master on |

## What round 6 added

See the sections below; every number is produced by a test in `app/src/test` and printed in its output.
