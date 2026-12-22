# Sound, round 7: the existing instruments, measured and corrected

The request: make the instruments more pleasant and more real, no new features. As in every round,
**nobody here listened**. Every number below is a measurement of the app's own engine (the host build of
the same C++: `render_spec` offline, and the JNI engine in `SoundQualityR7Test`); every "before" is
v0.1.20 (25b479c) measured the same way, today, with the same tools. The A/B files are there for the ears.

## 1. What was measured

`R7ProbeSpec` plays the same probes on 30 presets (the most played and round 6's weakest: pianos,
strings, oud, qanun, ney, Arabic violin, kamancheh, clarinets, accordion, Mizrahi organ and lead, basses,
pads, nylon guitar, darbuka and two kits), sends and master chain off:

| Probe | What it measures | Column |
|---|---|---|
| the same note 8 times, velocity 0.8, 0.5 s apart | spectral variation between identical strokes (std of each third-octave's level over the 8, first 150 ms, mean over bands); level spread (std of the 8 levels) | repvar, replev (dB) |
| one note at velocity 0.3, then 1.0 | spectral centroid at 1.0 over 0.3 (first 0.4 s) | velcent |
| the typical phrase of `PresetLevelTest` | power 2-5 kHz minus power 200 Hz-2 kHz | harsh (dB) |
| a held note, released | onset clicks, release clicks, tail, vibrato depth and rate | in `audit-*.tsv` |
| a high note held | power off the harmonic series (aliasing lands there) | in `audit-*.tsv` |

`scripts/demos/r7audit.py` measures them offline on any engine build; `SoundQualityR7Test` measures
them through the JNI engine and gates the fixes below. References: the app's own recorded packs (their
recorded round robins and dynamic layers are what a real instrument does), and the recorded clarinet
for the clarinet model.

**Measured and found sound (no change):** no onset click on the melodic presets beyond the instrument's
own attack (the highest: the ouds' plectrum, its 1 ms peak above 5 kHz 10 dB under the stroke's first
150 ms; the organs' key click, by design), no release click (the large "release" readings on the plucked
models are a finger-damping noise 40 dB under the stroke, on a string that has already decayed 55 dB); no aliasing (the analog lead's off-harmonic energy is its detuned second
oscillator and delay; every oscillator is PolyBLEP); vibrato depth 12-28 cents (half peak-to-peak) at 4.6-6.8 Hz on the
bowed, blown and Mizrahi presets, within what violinists and singers use (Arabic violin 20-22 c, klezmer
fiddle 28 c).

## 2. What was wrong, what changed, before -> after

Numbers: `docs/audio/r7-ab/audit-v0120.tsv` -> `audit-r7.tsv` (offline), JNI table
`app/build/sound-r7/quality.tsv` (same values within 0.1 except where noted).

### 2.1 A soft touch on a recording with one dynamic was as bright as a hard one

The qanun, ney and accordion packs have one recorded dynamic: the engine scaled their level with the
velocity, and a 12 dB/octave lowpass near 10 kHz was the only tone change (centroid ratio 1.01-1.05).
The multi-layer recordings in the same app (piano, solo violin, cello section) measure **1.17-1.22**:
that is what a real instrument does between a light and a firm touch.

**Change** (`Instrument.cpp startSampled / renderSampled`): a shelf above 2.5 x the note's frequency
(500 Hz-3 kHz) follows the velocity: K1 x 30 dB down at velocity 0.25, 0 dB at 0.8 (where every pack and
PresetLevels were balanced, so a normal touch sounds as before), up to K1 x 8 dB brighter at 1.0; full
depth on one-dynamic packs, a third where recorded layers already carry the timbre. It replaces the
per-stroke tilt filter (one filter per voice, as before). Presets: accordion K1 0.2 -> 0.08 (a bellows
instrument changes less), recorded clarinet K1 0.15 -> 0.4.

| Preset | velcent before -> after | velocity 0.3 -> 1.0 level, dB |
|---|---|---|
| qanun.recorded | 1.03 -> **1.25** | 16.4 -> 22.1 |
| wind.accordion | 1.01 -> **1.25** | 9.3 -> 11.9 |
| str.ensemble | 1.04 -> **1.20** | 24.7 -> 26.4 |
| str.slow | 0.98 -> **1.19** | 21.0 -> 23.3 |
| str.violin | 1.22 -> 1.30 | 29.4 -> 30.1 |
| str.cello | 1.19 -> 1.30 | 30.3 -> 30.8 |
| piano.grand | 1.17 -> 1.23 | 20.4 -> 21.3 |
| ney.recorded | 1.01 -> 1.03 (its energy is in the fundamental: the shelf takes 9 dB off what is above 2.5 f0 at velocity 0.25, the centroid hardly moves) | 9.3 -> 10.0 |
| wind.clarinet.sampled | 1.05 -> 1.05 (not moved by the centroid; level +0.2) | 12.8 -> 13.0 |

### 2.2 Eight identical notes on a recording were eight identical copies

Played eight times at one velocity, the recorded instruments varied **0.20-0.27 dB** per third-octave
between strokes: the same recording, a machine gun. The recorded round robins in the app's own packs
(finger bass, four takes per note; the acoustic kit) vary **1.2-1.4 dB**: a human player.

**Change:** the same shelf moves per stroke by +-7 x K4 dB (K4 is the preset's existing "hit-to-hit
variation": 0.2-0.35 on these presets, so +-1.4..2.5 dB above the pivot), in place of the old +-0.25 x K4
tilt at 2.5 kHz. Pitch and level scatter are unchanged (the quarter-tone pitch test still reads 0.001 c).

| Preset | repvar before -> after (dB) | replev before -> after (dB) |
|---|---|---|
| piano.grand | 0.22 -> **0.41** | 0.20 -> 0.31 |
| piano.bright | 0.20 -> 0.36 | 0.14 -> 0.21 |
| str.violin | 0.21 -> **0.61** | 0.18 -> 0.62 |
| str.ensemble | 0.27 -> **0.59** | 0.16 -> 0.54 |
| str.cello | 0.29 -> 0.62 | 0.37 -> 0.54 |
| gtr.nylon | 0.25 -> **0.94** | 0.24 -> 0.40 |
| qanun.recorded | 0.25 -> **0.95** | 0.19 -> 1.01 |
| ney.recorded | 0.23 -> 0.62 | 0.25 -> 0.28 |
| wind.clarinet.sampled | 0.23 -> 0.49 | 0.16 -> 0.18 |
| wind.accordion | 0.67 -> 0.87 | 0.17 -> 0.26 |

All stay under the recorded round robins (1.2-1.4 dB): a player, not a different instrument each time.

### 2.3 The plucked models: the same stroke, 7.8 dB apart

The opposite problem on the oud and qanun models: eight strokes at one velocity spread from -25.7 to
-17.9 dB (oud.turkish; std 2.7 dB), where recorded round robins spread 0.3-0.7 dB. Measured one random term
at a time: the stroke hardness's +-15 % (it sets the plectrum's rise time on an exponential scale, and
with the bridge-force radiation of round 5 a faster rise is several dB louder), then the flam between
the strings of a course (+-30 %: the two strings' fundamentals meet in or out of phase) and the pluck
point (+-15 %).

**Change** (`PhysicalModels.cpp`, lute): hardness +-15 % -> +-2 %, flam 0.7-1.3 -> 0.9-1.1, pluck point
+-15 % -> +-8 %. The stroke angle, the course share, the micro timing, the decay and the scrape noise
still vary.

| Preset | replev before -> after (dB) | repvar before -> after (dB) | harsh (dB) |
|---|---|---|---|
| oud.turkish | 2.67 -> **1.01** | 3.44 -> 1.64 | -6.8 -> -5.8 |
| world.oud | 1.20 -> **0.54** | 2.69 -> 1.64 | -26.1 -> -24.6 |
| world.qanun | 1.84 -> **1.37** | 3.10 -> 2.12 | -19.9 -> -20.5 |

The qanun's remaining spread is the string still ringing when it is plucked again (with the notes 3 s
apart it is 0.57 dB). Honestly: with fewer soft strokes in the mix the two ouds' average is 1-1.5 dB
brighter at 2-5 kHz than v0.1.20, and round 6's fits to the Fez and Istanbul ouds were made with the
old scatter; the references are not in the repository, so the fit was not re-run.

### 2.4 The clarinet model was 4 dB too bright in its upper mids, and the touch did not change it

On the recorded clarinet's own notes, the reed model put **-15.7 dB** into 2-5 kHz (re 200 Hz-2 kHz)
where the recording has **-19.5 dB**; the klezmer clarinet **-9.7 dB**. A real clarinet's tone-hole
lattice passes little above ~2 kHz; the model radiated through a 5.5 kHz lowpass only. And its breath
barely moved its tone: centroid ratio 0.97 (klezmer: 0.88, a soft note brighter than a hard one), where
published clarinet spectra show the partials above ~1.5 kHz rising 15-20 dB more than the fundamental
from pp to ff.

**Change** (`PhysicalModels.cpp`, reed): a second pole at 2 kHz on the clarinet (variant 0; fitted by
minimising the third-octave distance to the recording over 250 Hz-8 kHz: 1 kHz fits 0.2 dB better but
darkens far more than one recording justifies); the radiation lowpass of every reed model (clarinet,
sax, mizmar, duduk) follows the velocity: unchanged at 0.8, two octaves lower at 0.3.

| Preset | harsh before -> after (dB) | third-octave distance to the recording (dB RMS) | velcent |
|---|---|---|---|
| wind.clarinet | -15.7 -> **-19.9** (recording -19.5) | 8.2 -> **7.0** | 0.97 -> **1.16** |
| klezmer.clarinet | -9.7 -> **-13.9** | 10.6 -> 8.8 | 0.88 -> **1.20** |

The klezmer clarinet stays 5.6 dB brighter than the recording: its preset's brightness, reed and +3 dB
at 2.4 kHz are its style, and were left.

### 2.5 Levels and the band

PresetLevels.kt regenerated (`NIGUN_WRITE_LEVELS=1`): 40 presets moved, 34 of them by 0.1-0.5 dB, the reed
clarinets by +0.5 to +3.2 dB (the new pole). Every preset is again within the balance window
(`PresetLevelTest`). StyleLevelTest passes unchanged (no style gain moved).

## 3. Cost

The sampler keeps one tone filter per voice (the shelf replaces the tilt). Piano, 24 voices, host CPU
(`sampled_voices_do_not_allocate_and_cost`, the same build with v0.1.20's `Instrument.cpp` swapped in):
1530-2050 us per voice-second before, 1556-1593 after (the spread is the shared machine). The clarinet's
extra pole is one multiply-add per sample. No allocation on the audio thread (the engine test passes).

## 4. Files to hear

`docs/audio/r7-ab/`: one passage per changed preset (a line with varied velocities and a held chord;
Rast tuning on the oriental ones), **`<preset>-v0120.mp3`** (v0.1.20's engine and presets) and
**`<preset>-r7.mp3`** (this round), both at -18 LUFS (`levels.md`): piano.grand, piano.bright,
str.ensemble, str.slow, str.violin, str.cello, world.oud, oud.turkish, world.qanun, qanun.recorded,
ney.recorded, wind.clarinet.sampled, wind.clarinet, klezmer.clarinet, wind.accordion, bass.finger,
bass.upright, gtr.nylon. Rendered by `scripts/demos/render_ab_r7.sh`.

`docs/audio/r7-ab/band/`: the four band demos you know from round 6 (hasidic-wedding, dabke, takht,
wedding-evening), **`-v0120`** (the round-6 files as published) and **`-r7`** (re-rendered by the same
tests today), both at -18 LUFS. `docs/audio/r6/` now holds the re-rendered ones.

## 5. Still weak, and why

- **Kamancheh and the klezmer fiddle re-bowed on a ringing string.** Eight identical kamancheh notes
  spread 2.7 dB; in two of the eight the 2nd partial is 14-27 dB over the 1st during the first 0.3 s (the
  string speaks its octave before it settles); on a silent string the spread is 1.3 dB but the octave
  still appears once in eight. The klezmer fiddle spreads 1.4 dB. A damped re-bow was tried and did not
  help; the bowed model's start needs its own round.
- **Recorded clarinet:** its three recorded layers barely differ in tone (centroid ratio 1.05 before and
  after); the shelf is a third of the depth on multi-layer packs and does not move it.
- **Ney model, organ, Mizrahi lead, pads:** measured, not changed: no reference recording in the repo
  to fit against; the organ is bright by its drawbars (harsh -4.5 dB), as the Mizrahi wedding organ is.
- **Clarinet model:** 7.0 dB RMS from the recording; the rest is in the odd/even partial pattern, not
  the tilt.
- Drums were measured (repeat variation 0.8-1.9 dB, from recorded round robins) and not changed.
