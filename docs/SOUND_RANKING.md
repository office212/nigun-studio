# Sound, round 5: ranking, fits to reference recordings, velocity, default mix

The user's verdict on v0.1.16: "the sounds are still not 100 %". This round ranks every instrument
from weakest to strongest by what its sound is made of, works from the weakest up, and measures
everything it changes. **Nobody here can listen.** Every statement below is a measurement, a property
of the source material, or a design decision with its reason. Nothing here says "sounds better".

Contents: 1 ranking · 2 raw material, searched again · 3 model fits to reference recordings ·
4 touch velocity · 5 default mix · 6 what is left. The research log (sources found and rejected) is in
[SAMPLE_SOURCES.md](SAMPLE_SOURCES.md) section 7; the A/B files in [AB.md](AB.md).

## 1. Ranking, weakest first

How each instrument's sound is made decides how far it can be from the real thing, so the ranking
starts there: **recorded multisamples** (several dynamics, round robins: the attack, body and noise
are the real instrument's) > **partial recordings** (one dynamic, few notes, lossy sources) >
**physical models with a measured fit** > **models without any reference**. Within a group, the
measured distance to a reference recording decides (section 3: long-term spectrum, partials, decay),
then the velocity response (section 4: v0.1.16 played most presets 3-9 dB apart between a soft and a
hard touch, which by itself makes a good sample sound like a toy).

Drums, percussion and the rhythm styles are another worker's this round; they are ranked here for
completeness (their recorded kits are in the strong half) but not changed.

| Rank | Instrument (presets) | Source | Why it is here (measured where a number is given) | This round |
|---|---|---|---|---|
| 1 | **Oud** (world.oud, oud.turkish, oud.iraqi, oud.taqsim) | plucked-string model | no clean multisample exists (section 2); against three real ouds its long-term spectrum was 12.4-15.8 dB RMS off, its partials 2-6 were 13-35 dB RMS too weak (a near-sinusoid), and a soft stroke was as bright as a hard one (centroid x1.15) | body measured on a real oud, bridge-force radiation, decay and plectrum fitted: 5.0-8.6 dB, partials 3.2-5.2 dB (two refs), soft-to-hard centroid x1.9 |
| 2 | **Arabic violin** (violin.arabic, .tarab, .double) | bowed-string model | against a recorded violin (VSCO-2-CE through the same engine): spectrum 8.9 dB off (too much 200-450 Hz, too little above 2.5 kHz), a soft and a hard bow 3.8 dB apart (the recording: 15.5 dB) | half bridge-force radiation, body fitted: 5.6 dB; soft-to-hard 11.0 dB |
| 3 | **Kamancheh** | bowed-string model | no recording of a Persian kamancheh reachable; proxies (Turkish kemençe, Moroccan rebab, yayli tanbur) 5.7-9.3 dB off; the fitted body made low notes speak at their 2nd/3rd partial (engine test) and was not kept | velocity: 6.0 -> 11.8 dB soft-to-hard; body unchanged (section 3) |
| 4 | **Qanun model** (world.qanun, qanun.bright) | plucked-course model | against the recorded kanun: spectrum 19.2 dB off, partials 32 dB RMS too weak (a dull, muffled pluck) | bridge-force radiation, harder plectrum, nearer the bridge, longer decay: 7.9 dB, partials 12.0 dB |
| 5 | **Ney model** (wind.ney, ney.turkish) | jet-flute model | two real neys: 2nd partial 10-12 dB under the 1st, 3rd 22-25 dB under; the model inverts it (2nd 30 dB under, 3rd 13-15 dB under: a stopped pipe); breath between the partials 20 dB under the recorded ney | not changed: the jet offset that would give even partials moves the pitch, which the quarter-tone worker owns this round (section 6) |
| 6 | **Rebab** | bowed model, no reference | the Moroccan rebab recording found is a field recording of a different instrument | velocity only |
| 7 | **Buzuq, saz** | plucked model with buzz | against a Turkish tanbur (the nearest recorded long-neck lute): 8.2 / 8.9 dB; the bridge-force radiation made it worse (11.7 / 12.1 dB) and was not used | decay of the plectrum edge (shared), velocity |
| 8 | **Mizmar, duduk** (reed model) | reed model, no reference | no clean recording found | velocity |
| 9 | **Kawala** | jet-flute model | as the ney | velocity |
| 10 | **Santur** | hammered model, no reference | velocity spread was already the widest of the oriental models (13.7 dB) | velocity |
| 11 | **Bouzouki** | plucked model | against a real bouzouki (Freesound 115393): 11.9 dB off | bridge-force radiation: 6.7 dB, partials 14.6 -> 3.8 dB |
| 12 | Arabic cello, voice (formant), harp, harpsichord, mallets (FM), combo organs | models | no reference measured this round | velocity law |
| 13 | **Qanun (recorded)**, **ney (recorded)** | partial recordings: one dynamic, 33 / 16 notes, lossy sources | one recorded dynamic: a soft and a hard touch were 1.5 / 0.7 dB apart | velocity law for one-dynamic packs: 11.6 / 6.5 dB |
| 14 | Accordion (FreePats HN, one dynamic), clarinet sampled (3 layers), trumpet (2 layers), saxes (2 layers) | recorded | few layers; the alto sax's two layers are 3 dB apart | half the velocity law on top of the layers |
| 15 | Steel and nylon guitars (Meta, 3 layers), pizzicato, electric and upright bass (4 layers x 4 RR) | recorded | p and mf recorded 1 dB apart on the guitars: 3.0 dB soft-to-hard in v0.1.16 | 11.2 / 10.6 dB |
| 16 | Strings ensemble, solo violin (VSCO-2-CE), solo cello (bigcat, 4 layers x 2 bow strokes) | recorded | | |
| 17 | Tonewheel and church organs | models, tested key by key | an organ has no velocity: kept at 0 dB by design | |
| 18 | Grand piano (Salamander, 12 layers, release and pedal samples) | recorded | the strongest source; was 5.6 dB soft-to-hard (the touch), now 17.0 dB | |
| - | Drum kits (MuldjordKit, VCSL), darbuka, riq, mazhar, bendir (recorded), daf, tabl, katem (synthesised) | | another worker this round | |

**Top 10 weakest, in order:** oud, Arabic violin, kamancheh, qanun model, ney model, rebab, buzuq/saz,
mizmar/duduk, kawala, santur.

## 2. Raw material, searched again

Full log with links and licences: [SAMPLE_SOURCES.md](SAMPLE_SOURCES.md) section 7. In short:

- **Found, clean licence, recordist = uploader:** Freesound 115399 "oud.wav" (Xavier Serra, CompMusic;
  Hamza Zeytinoglu playing, Istanbul 2011), CC BY 4.0, 56 s of solo oud, and the same session's
  bouzouki, cümbüş, tanbur, yaylı tanbur and ney (CC BY 4.0); Freesound 162410 (hieronyme), an ud
  being tuned in Fez, CC BY 4.0; Freesound 640582 (gokalp_gonen), **knuckle taps on an oud's body**,
  CC0. None of them was found in round 4's searches.
- **Why no oud pack was built from them:** of the 204 notes in the Istanbul take, 15 ring 0.6 s or more
  before the next stroke (6 ring a full second), on 9 different semitones, in Turkish makam
  intonation (median 14 cents from equal temperament); the Fez tuning take has 19 such notes on 8
  semitones, drifting as the strings are tuned. That is not an instrument (a two-octave oud needs
  ~25 pitches with natural tails); packed as round 4 packed the kanun, every note would be cut by a
  fade within a second. They were used instead as **reference recordings for measurement**
  (section 3) and the body taps as the **measured oud body**.
- **Rejected:** Wikimedia Commons oud recordings (CC BY-SA 3.0: share-alike, the policy rejects it for
  bundled audio; one of them, "Oud open Strings", was used for measurement only), the CompMusic
  Arab-Andalusian corpus (CC BY-NC 4.0), Internet Archive uploads (performances with drum machine,
  re-uploads of stock music, field recordings of other people's performances), Karoryfer's kemençe and
  rebab (commercial), Pianobook (its licence does not allow redistribution as samples).

## 3. Model fits to reference recordings

**Method** (`scripts/oriental/fit.py`, `fitpair.py`; the references are not in the repository): the
reference's notes are found (onsets, YIN pitch, level), the model plays the same notes at the same
times through `render_spec` (dry: no reverb, no vibrato), and both are measured the same way:
- **spectrum**: 1/3-octave long-term spectrum, 90 Hz-9 kHz, mean removed, RMS difference (dB);
- **partials**: levels of partials 2-6 relative to the 1st over the first 0.3 s, median over notes,
  RMS difference to the reference (dB);
- **decay**: T60 per partial from its envelope (notes that ring 0.45 s or more), median per octave
  band, mean |log2(model / reference)| (0 = equal, 1 = a factor of 2);
- **attack noise**: energy between the partials in the first 40 ms, model minus reference (dB).

Where a recorded preset of the same instrument exists in the app (the kanun, the violin, the ney),
`fitpair.py` plays the same notes through both, through the same engine.

| Model | Reference (licence; use) | Spectrum dB, before -> after | Partials dB | Decay error | Attack noise dB |
|---|---|---|---|---|---|
| world.oud | Fez ud, Freesound 162410 (CC BY 4.0) | 12.4 -> **5.7** | 13.3 -> **5.2** | 0.54 -> 0.30 | +1.6 -> -0.1 |
| world.oud | "Oud open Strings", Wikimedia (CC BY-SA; measurement only) | 15.8 -> **8.6** | 35.2 -> 20.3 | 0.88 -> 0.73 | +5.5 -> +2.3 |
| oud.turkish | Istanbul oud, Freesound 115399 (CC BY 4.0) | 12.7 -> **5.0** | 18.2 -> **3.2** | 0.24 -> 0.42 | +2.3 -> +0.2 |
| world.qanun | the app's recorded kanun (qanun.recorded) | 19.2 -> **7.9** | 32.2 -> 12.0 | 0.34 -> 0.26 | +6.7 -> +1.5 |
| world.bouzouki | Istanbul bouzouki, Freesound 115393 (CC BY 4.0) | 11.9 -> **6.7** | 14.6 -> **3.8** | 0.56 -> 0.55 | +1.8 -> -2.5 |
| violin.arabic | the app's recorded violin (str.violin, VSCO-2-CE) | 8.9 -> **5.6** | 7.0 -> 5.6 | | +4.4 -> +0.9 |
| kamancheh | kemençe 194700 / yaylı tanbur 115401 / Moroccan rebab 338238 | 9.3 / 5.7 / 8.0 -> unchanged | 12.9 / 9.9 / 6.1 | | |
| buzuq / saz | Istanbul tanbur, Freesound 115400 (CC BY 4.0) | 8.2 / 8.9 -> 7.6 / 8.6 | 8.5 / 8.7 | | |
| wind.ney | Istanbul ney 115398 / the app's recorded ney | 8.8 / 8.4 -> unchanged | 13.9 / 13.8 | | |

(The oud.turkish decay error rose from 0.24 to 0.42: its preset's sustain was shortened to the
Istanbul oud's measured T60 at 1-2 kHz, 1.7 / 0.87 s, where the model had rung 4.2 / 1.2 s; the
low band, measured on only 6 notes, moved the other way.)

**What was wrong, and what changed** (`PhysicalModels.cpp`, `Waveguide.h`; excitation, body, decay
and radiation only: the vibrato block and the bowed intonation listener are untouched):

1. **The body heard the string's displacement, not the force on the bridge.** A plucked string drives
   its soundboard with the force at the bridge, which is the rate of change of the string's motion
   (+6 dB per octave over the displacement). The models radiated the displacement: their partials fell
   12-35 dB too fast. A new per-instrument `force` amount in the body table (`PostDef`) radiates the
   force: 1 for oud, qanun and bouzouki, 0.5 for the Arabic violin (fitted; 1 overshot to 7.6 dB), 0
   for buzuq and saz (the tanbur reference got worse with it), kamancheh, santur and the rest. The
   lost low-register level is made up (+10 dB at force 1) and the rest by PresetLevels.
2. **The oud's body is now a measured one.** Eight knuckle taps on a real oud (Freesound 640582, CC0)
   averaged: a broad air mode at 91 Hz (Q ~5), 138 Hz, the strongest top mode at 208 Hz, a cluster
   250-330 Hz, plate modes at 440, 557, 624, 885 Hz, and a fall of about 12 dB per octave above
   1 kHz. v0.1.16's table (105, 205, 250 ... 3000 Hz) was a design choice. The mid modes were then
   lowered (0.55 -> 0.3) when the fit showed the 2nd partial 4-7 dB too strong against the references
   (and an engine test read E4 an octave high).
3. **A soft stroke was as bright as a hard one.** The stroke removes its own mean over one period (a
   string fixed at both ends holds no DC); v0.1.16 did this with a hard step, an edge that radiates the
   same broadband click whatever the plectrum's hardness. With the bridge-force radiation that edge
   dominated a soft stroke's spectrum. It now follows the plectrum's own rise. Measured (engine test
   `oriental_velocity_changes_timbre`, velocity 0.25 -> 1): oud centroid x1.10 -> **x1.88**, qanun
   x1.13 -> **x1.72**. The plectrum's scrape noise now grows with the stroke's force too
   (0.3 + 0.7 v -> 0.15 + 0.85 v²).
4. **Decay**: oud loop lowpass 0.22 -> 0.10 and string T60 1.6 -> 1.9 s (the Fez ud's open strings ring
   1.8 s at 2 kHz and 1.25 s at 4 kHz; the model rang 0.95 / 0.87 s); qanun loop 0.06 -> 0.10 and T60
   3.0 -> 3.8 s (the kanun recording: 4.6 s at 250 Hz, 1.1 s at 2 kHz; the model 3.0 / 1.4 s). Presets:
   oud.turkish sustain K4 0.75 -> 0.5 (the Istanbul oud's T60), world.qanun plectrum K2 0.7 -> 0.95 and
   pluck point K3 0.5 -> 0.3 (the recorded kanun's partials 4-6 are within a few dB of the 1st).
5. **Arabic violin body**: the 380 / 440 Hz modes lowered (0.6 / 1.5 -> 0.4 / 0.8): the 400 Hz third
   octave was 16-20 dB above the recorded violin's.

**Kamancheh, honestly:** the fitted body (more 500-1000 Hz, less 2 kHz) improved the three proxy
spectra by 0.4-0.6 dB but made the D3 and A3 notes speak at their 3rd and 2nd partials (engine test
`physical_models_play_in_tune`); it was taken out. No recording of a Persian kamancheh with a usable
licence was reachable (Wikimedia's API refused this host).

Engine tests: all pass with the full suite (`engine-tests`, 4657 checks), including the oud, qanun and
kamancheh quarter tones within 0.4 cent and the random-settings stability test (loudest lute 1.80).

## 4. Touch velocity

**What was wrong, measured.** Two things together:
1. **The touch.** `strikeVelocity` multiplied the place on the key by the contact size: on simulated
   touches (light taps contact 0-0.3, firm strikes 0.7-1, anywhere on the key) the medians were
   **0.51 and 0.81**.
2. **The engine's velocity law** was a linear blend, (1 - s) + s x v^1.4, whose floor at 1 - s left a
   preset with VEL_SENS 0.4 only 4.4 dB of range from silence to full. One note per preset at velocity
   0.25 and 1.0 (dry, 0.8 s): median **7.4 dB** apart over 162 presets (organs excluded), a quarter of
   them under 5.2 dB; one-dynamic packs 1.9-3.8 dB.

The two together: a light tap and a firm strike on the grand piano were **5.6 dB** apart; on the oud
3.3 dB, the Arabic violin 2.3 dB, the recorded kanun 1.5 dB.

**What changed.**
- Engine (`Common.h velocityGain`): a straight line in dB, **-32 x VEL_SENS x (1 - v)**: VEL_SENS 0.75
  spans 18 dB between velocity 0.25 and 1, every velocity step the same 0.19 dB (no steps between
  neighbouring velocities; the engine's crossfade test still passes with 0.5-0.8 dB maximum steps).
  Recorded packs with **one** dynamic follow the same law; packs with several keep their recorded
  layers and get half the law on top (both anchored at velocity 0.8, where the packs were balanced:
  a hard touch plays louder than before, a soft one quieter). Drum kits are untouched.
- Presets: the bowed, flute and reed builders' VEL_SENS 0.4 / 0.4 / 0.45 -> 0.6 (a bow and a breath
  play from pp to ff: the recorded violin spans 15.5 dB from velocity 0.45 to 0.95).
- Touch (`Live.kt strikeVelocity`, `TouchCurve`): the contact size leads (72 %), the place on the key
  adds (28 %), through the player's curve: **Settings > Touch: Light / Normal / Firm** (exponent 0.9 /
  1.3 / 1.8 on the strike strength), saved in Prefs. The keyboard drawing is not changed.

**Measured after** (`TouchVelocityTest` and one note per preset through the engine):

| Simulated touches (median) | light tap | medium | firm strike |
|---|---|---|---|
| v0.1.16 | 0.51 | 0.66 | 0.81 |
| Light curve | 0.40 | 0.63 | 0.85 |
| **Normal curve (default)** | **0.28** | **0.52** | **0.79** |
| Firm curve | 0.19 | 0.41 | 0.72 |

| Preset | Light tap to firm strike, v0.1.16 (dB) | Now, normal curve (dB) |
|---|---|---|
| piano.grand | 5.6 | **17.0** (light curve 13.1, firm curve 19.4) |
| piano.modal | 5.6 | 16.8 |
| str.violin | 15.7 | 21.7 |
| str.ensemble | 10.0 | 16.0 |
| world.qanun | 4.5 | 20.0 |
| santur | 5.1 | 14.7 |
| world.oud | 3.3 | 13.6 |
| wind.sax | 7.7 | 13.8 |
| wind.ney | 2.6 | 12.3 |
| kamancheh | 6.0 | 11.8 |
| violin.arabic | 2.3 | 11.6 |
| qanun.recorded | 1.5 | 11.6 |
| synth.pluck | 3.2 | 11.5 |
| keys.tine | 3.0 | 11.3 |
| gtr.nylon / gtr.steel | 3.0 / 3.1 | 11.2 / 10.6 |
| wind.clarinet.sampled | 3.0 | 10.8 |
| bass.finger | 2.1 | 9.7 |
| ney.recorded | 0.7 | 6.5 |
| wind.accordion | 0.8 | 6.6 (bellows instrument: low on purpose) |
| organ.jazz | 0.0 | 0.0 (an organ has no velocity) |

Velocity 0.25 -> 1.0 per family, one note, mean (dB): piano 12.5 -> 21.6, strings 9.6 -> 18.3,
oriental strings 7.6 -> 18.4, oriental winds 5.3 -> 15.4, winds 7.6 -> 16.3, guitars 4.5 -> 12.6,
basses 6.4 -> 14.4, keys 7.3 -> 16.0, organs 0.4 -> 0.8. All presets: median 7.4 -> 16.8 dB.

PresetLevels.kt was regenerated (NIGUN_WRITE_LEVELS=1): the phrase at velocity 0.8 is back at
-20 LUFS for every preset; no new preset reaches the +12 dB GAIN limit.

StyleLevels.kt was regenerated too (NIGUN_WRITE_STYLE_LEVELS=1): band parts that play softly now play
softer, so each style's gain moved (most by under 1 dB). The two free taqsim bands (a cello and a soft
drone at velocity 0.34-0.5, parts at -6 / -9 dB) needed +12.5 / +13 dB, over the generator's old +9 dB
cap, which is now +13 dB; every style is again within 1.1 LU of the median. **Both files must be
regenerated once more after the round-5 merges** (the rhythm and style changes move them).

## 5. Default mix: the player in front, the band behind

**Measured before** (`scripts/demos/mixmeasure.py`: the four band passages of R4DemoSpec mixed as the
Play screen mixes them, with each scene's band, drums and melody offsets and the style's gain; the
melody and the band rendered apart with the master chain off, then the full mix):

| Scene | Melody minus band (LU) | Melody's own spectrum where the band is louder | Chord/pad/phrase parts' share of the band under 200 Hz / 200-500 Hz |
|---|---|---|---|
| Hasidic wedding (clarinet) | -1.1 | 21.8 % | -30.1 / -5.1 dB |
| Mizrahi in Rast (Arabic violin) | -1.7 | 48.4 % | -13.7 / -8.2 dB |
| Classical takht (Arabic violin) | -2.9 | 49.6 % | -13.0 / -3.3 dB |
| Dabke (mizmar) | -5.6 | 45.1 % | -12.7 / -4.1 dB |

The player's instrument was **under** the band in every scene, and in three of them the band was louder
than the melody in about half of the melody's own frequency bands: the band was on top of it.

**What changed** (`BandMix.kt`, `ArrangerControllerImpl`, the recorded take's tracks):
- the player's instrument plays 3 dB above its fader (`MELODY_FRONT_DB`; the band is not lowered as a
  whole, so StyleLevels stay valid);
- phrase parts (counter-melodies) -1.5 dB (`roleOffsetDb`); chord and pad parts keep their level (they
  carry a style's body, and its loudness in StyleLevels must not move);
- chord, pad and phrase parts get a low shelf of -9 dB under 220 Hz (pads 250 Hz) where the style has a
  bass part (the bass and the kick own the low end; a taqsim's drone keeps its low end), and a wide
  -4.5 dB dip at 2.2 kHz, where a melody's presence is (`partEq`). A preset that already uses a band
  of its equaliser keeps it;
- drums and bass keep their sound and level (the scene's). The reverb follows the scene's space as
  before.

**Measured after:**

| Scene | Melody minus band (LU) | Melody's own spectrum where the band is louder | Chord/pad/phrase parts under 200 Hz / 200-500 Hz | Full mix |
|---|---|---|---|---|
| Hasidic wedding | -1.1 -> **+3.2** | 21.8 -> **14.8 %** | -30.1 -> -38.7 / -5.1 -> -6.6 dB | -15.8 -> -14.5 LUFS |
| Mizrahi in Rast | -1.7 -> **+2.4** | 48.4 -> **26.8 %** | -13.7 -> -20.2 / -8.2 -> -11.4 dB | -16.3 -> -14.9 LUFS |
| Classical takht | -2.9 -> **0.0** | 49.6 -> **22.1 %** | -13.0 -> -28.1 / -3.3 -> -8.7 dB | -17.0 -> -15.6 LUFS |
| Dabke | -5.6 -> **-2.5** | 45.1 -> **31.4 %** | -12.7 -> -19.5 / -4.1 -> -6.2 dB | -15.5 -> -15.1 LUFS |

(Both sides use v0.1.16's style gains; this round's regenerated StyleLevels move these four bands by
-0.1..+0.3 dB. The "after" side is this round's engine and presets too: the oud, qanun and violin models, the
velocity law and PresetLevels; the melody's notes are the same.) The dabke's mizmar is still 2.5 LU
under its band: the drums are the scene's (+1 dB) and belong to the rhythm worker this round. The
mud measure says the chord, pad and phrase parts now put 6-15 dB less into the band's bottom octave
than v0.1.16 did; whether the low end is clean is for the ears.

No ducking was added: the engine has no side-chain, and the level and the spectral pocket bring the
masked share down without the band pumping.

## 6. What is left

- **Ney model:** its partials are a stopped pipe's (2nd 30 dB under the 1st where two real neys have
  10-12 dB). The jet offset that creates even partials also moves the pitch; with the quarter-tone
  worker owning the ney's pitch centre this round, it was measured and left. The ney's breath between
  the partials is 20 dB under the recorded ney's.
- **Kamancheh:** needs a real recording of the instrument to fit; the proxies disagree in detail.
- **Oud:** the long-term spectrum is now within 5-6 dB of two real ouds; the remaining difference
  is 800-1000 Hz (-5..-8 dB) and 1.6-3 kHz (Istanbul oud: the mizrap's attack). A hybrid (the
  recorded attacks of the Istanbul take over the model's string) is the next step if more single
  notes cannot be found.
- **Velocity on the phone:** the contact size is normalised per phone from the touches seen; the
  simulated spread assumes light taps use the lower third of that range. Check the Light / Normal /
  Firm choice by hand.

---

# Round 6: the weaknesses round 5 wrote down

Round 5 ended with: the oud is the weakest instrument, the ney's 2nd partial is ~30 dB under its 1st
where real neys have 10-20 dB, and in the dabke the player's melody sits under the band. Then the
Arabic violin and the kamancheh. As before, **nobody here can listen**: every number below is a
measurement made by the app's own engine (render_spec, the host build of the same C++), and every
"before" is v0.1.19 (a0fb241) measured the same way, today, with the same tools.

## R6.1 Raw material, searched once more

No new oud, ney or kamancheh multisample with a clean licence exists in the archives searched
(Freesound, Zenodo, CompMusic Dunya, Internet Archive, Europeana / BnF, Library of Congress); the
candidates and why each was rejected are in [SAMPLE_SOURCES.md](SAMPLE_SOURCES.md) section 8 (a
Yamaha-Motif ROM re-upload, a "CC BY" dataset cut from commercial Persian albums, BnF 78 rpm sides
whose own terms restrict commercial reuse, NC-ND datasets). So no recorded oud pack this round: the
models were fitted to the recordings round 5 found (measurement only, not bundled).

One correction to the measuring tool first: `scripts/oriental/fit.py` read some ney notes an octave
low (YIN locks on the octave below when the 2nd partial is strong); the spectrum now decides. Round 5's
numbers were measured without it, so the "before" column below is re-measured, not copied.

## R6.2 Fits to reference recordings, before (v0.1.19) -> after

Spectrum = 1/3-octave long-term spectrum, RMS difference after removing the mean (dB); partials =
partials 2-6 relative to the 1st, RMS difference (dB); decay = mean |log2| of the T60 ratio per octave
band (0 = equal). Lower is closer in every column.

| Model | Reference (licence; use) | Spectrum dB | Partials dB | Decay |
|---|---|---|---|---|
| world.oud | Fez ud, Freesound 162410 (CC BY 4.0) | 5.38 -> **4.78** | 6.96 -> **4.21** | 0.32 -> **0.22** |
| oud.turkish | Istanbul oud, Freesound 115399 (CC BY 4.0) | 5.71 -> **4.18** | 4.31 -> **3.15** | 0.37 -> 0.36 |
| world.oud | "Oud open Strings", Wikimedia (CC BY-SA; measurement only) | 8.58 -> **7.19** | 20.2 -> **17.6** | 0.66 -> **0.42** |
| wind.ney | four recorded neys (Freesound 115398 CC BY 4.0; 440815-7 CC0), mean | 9.38 -> **8.86** | 10.76 -> **4.53** | |
| wind.ney | the app's recorded ney (ney.recorded), same notes | 8.42 -> 8.86 | 13.8 -> **6.6** | |
| ney.turkish | the app's recorded ney | 7.32 -> **6.85** | 12.7 -> **6.4** | |
| violin.arabic | the app's recorded violin (str.violin), same notes | 5.62 -> 5.70 | 5.56 -> 5.46 | |
| violin.arabic.tarab | the app's recorded violin | 7.41 -> **5.84** | 6.98 -> **3.86** | |
| kamancheh | yaylı tanbur, Freesound 115401 (CC BY 4.0; proxy) | 6.55 -> **5.82** | 9.48 -> **6.48** | |
| kamancheh | Moroccan rebab, Freesound 338238 (CC0; proxy) | 8.58 -> **7.77** | 7.13 -> **5.74** | |
| kamancheh | Turkish kemençe, Freesound 194700 (CC BY 4.0; proxy) | 9.44 -> **8.38** | 12.2 -> 12.6 | |

**What changed** (`PhysicalModels.cpp`; every change passed the full engine suite, 4657 checks):

1. **Oud body** (the body table's mode levels, the share of the string's own sound and the radiation
   lowpass, plus the string's T60) fitted by a coordinate search against the Fez and Istanbul ouds
   (the Wikimedia open strings at a third of the weight): air mode 91 Hz and the 250-280 Hz cluster
   down, 138 Hz up, the plate modes 440-1250 Hz down, dry share 0.22 -> 0.44, radiation lowpass
   7.5 -> 12 kHz, T60 1.9 -> 2.4 s. The search also raised the 305 Hz mode; together with the 331 Hz
   one it made an anti-resonance at 320 Hz and E4 half-flat spoke at its octave (engine test
   `oriental_quarter_tones_exact_in_steady_state`: +1200 c), so that mode was put back (the scan of
   every key 45-79: 2nd minus 1st partial at most +13 dB, median -2.5 dB, as v0.1.19). The Turkish ud's
   sustain knob 0.5 -> 0.4 keeps its fitted decay.
2. **Ney: what is radiated** (flute model, on the ney presets and the kawala through K9 = 1; the
   Western flutes have no reference recording and keep K9 = 0, their round-5 sound). The bore loop
   sustains odd partials (the half-period jet works against the even ones): a stopped pipe's
   spectrum. Changing the loop moves the pitch (tried: jet ratio 0.4 is +56 c, other settings jump
   register), so the change is in the radiated sound only: a one-pole lowpass that follows the pitch
   (1.8 f at a medium breath, higher for a harder one) and an even-partial term (the square of that tone
   around its own mean, normalised by its own level). The bore, the jet, the pitch and the
   player's-ear listener are untouched: pitch of ten held notes D4-C6 without vibrato 0.0 c before and
   after; `QuarterToneHandsTest` (ney mean pitch within +-3 c of the table from a tap on the screen)
   passes.
3. **Arabic violin body** (12 mode levels) fitted against the recorded violin for violin.arabic and
   violin.arabic.tarab together: A0 262 Hz and B1+ 505 Hz down (1.3 -> 0.78), 440 Hz down, 380, 3100 and
   4200 Hz up. The tarab preset moved most; the plain preset stayed where it was (5.6 -> 5.7 dB).
4. **Kamancheh body** (levels, dry share, lowpass) fitted against three bowed proxies with its
   frequencies kept (round 5's fitted frequencies made D3 and A3 speak at their 2nd/3rd partials; this
   one passes `physical_models_play_in_tune`).
5. **Re-articulation without a step** (all blown and bowed models): a note re-struck at another
   velocity jumped to its new level on one sample, and the ney's breath pressure and jet gain jumped with
   it. Both now glide (8 ms / 20 ms). This was a real small click in v0.1.19, hidden in the engine test
   by the ney's brighter tone; the smoother tone of change 2 exposed it (24 clicks in the tremolo
   phrase), and it is gone (0).

## R6.3 The ney's partials

Partials 2-6 relative to the 1st (dB), median over the notes of each recording / of the model playing
the same notes:

| | 2nd | 3rd | 4th | 5th | 6th |
|---|---|---|---|---|---|
| Istanbul ney (115398) | -11.8 | -27.0 | -34.9 | -42.9 | -36.6 |
| avnonsen ney 440815 | -18.6 | -24.6 | -27.0 | -29.8 | -32.7 |
| avnonsen ney 440816 | -15.5 | -25.8 | -31.4 | -34.3 | -35.0 |
| avnonsen ney 440817 | -20.1 | -22.1 | -29.3 | -32.0 | -34.7 |
| wind.ney v0.1.19 (on 115398's notes) | **-30.5** | -14.6 | -37.3 | -24.7 | -43.0 |
| wind.ney now (on 115398's notes) | **-13.2** | -20.1 | -26.3 | -33.6 | -36.9 |
| wind.ney now, ten held notes D4-C6, velocity 0.15 / 0.75 / 1.0 | -13.5 / -13.1 / -12.8 | -24.7 / -17.1 / -17.6 | | | |

The 2nd partial is where the real neys are. The 3rd is still 3-8 dB stronger than theirs on held loud
notes (it was 10 dB too strong); a softer breath is darker, as on the instrument.

## R6.4 The player in front of the band, every scene

Measured by `SceneBalanceTest` (new): every built-in band scene loaded as one tap on the Play screen
loads it, the same 16-beat melody in the scene's scale on its instrument (velocity 0.82 on the beat,
0.68 between, as round 5's passages), the band's Main A under it; the band alone, the melody alone and
both, through the whole app with the master's compressor and limiter off; BS.1770 loudness. Masking
(`scripts/demos/scenebalance.py`): in 100 ms frames and third-octaves 200 Hz-5 kHz where the melody
is near its loudest, the share in which the band is louder than the melody.

| Scene | Melody minus band (LU), v0.1.19 -> now | Melody's spectrum where the band is louder |
|---|---|---|
| Hasidic wedding (clarinet) | +3.5 -> **+3.5** | 2.7 % -> 2.7 % |
| Slow nigun (violin) | +7.1 -> **+7.1** | 1.4 % -> 1.4 % |
| Mizrahi in Rast (tarab violin) | -0.7 -> **+3.5** | 23.6 % -> 8.3 % |
| Dabke (mizmar) | +0.9 -> **+3.6** | 10.4 % -> 5.7 % |
| Classical takht (tarab violin) | 0.0 -> **+3.5** | 20.9 % -> 5.1 % |
| Oud taqsim (drone) | +2.1 -> **+4.0** | 38.5 % -> 19.2 % |
| Qanun taqsim (drone) | +3.8 -> **+3.8** | 30.0 % -> 30.0 % |
| Levantine wedding (mizmar) | +0.4 -> **+3.1** | 20.3 % -> 9.6 % |
| Sama'i (tarab violin) | +0.1 -> **+3.9** | 12.3 % -> 4.6 % |
| Muwashshah (ney) | +3.0 -> **+2.9** | 2.4 % -> 4.7 % |
| Modern Mizrahi (lead) | +1.7 -> **+2.7** | 4.9 % -> 3.5 % |
| Pop (tine EP) | -0.3 -> **+2.7** | 6.9 % -> 4.6 % |
| Jazz (alto sax) | +0.8 -> **+2.8** | 2.8 % -> 1.8 % |

(The dabke is +0.9 LU here where round 5 measured -2.5 LU: a different melody, played on the Play
screen's own path, over the style as it is now. Round 5's passages are in the A/B files.)

**What changed:** the scenes' own balance (`Scenes.kt`), nothing else: melody fader +2 dB in Rast,
dabke, takht, Levantine wedding, sama'i, pop and jazz, +1 dB in modern Mizrahi and the oud taqsim;
drums 1 dB down in dabke, Levantine wedding, Rast and pop; the band (non-drum parts) 1 dB down in Rast,
takht, sama'i and pop. The band's loudness
(BS.1770, master off) moved by 0 to -1.0 LU: dabke -17.1 -> -17.8, Rast -17.7 -> -18.7, takht -17.3 ->
-17.9 LUFS. The whole scene, as heard (master chain on), plays 0 to 1.4 LU louder (dabke -11.0 ->
-9.7 LUFS, Rast -12.8 -> -11.4); its limiter peaks at -1.1 dBTP before and after. No style gain, preset
level or rhythm content changed for it (StyleLevelTest and
StyleDistinctnessTest pass unchanged). The test is a gate: every band scene must keep the player at
least 2 LU in front.

**Left:** the two taqsim scenes: their band is a sustained drone in the instrument's own register, and a
plucked note's tail falls under it (19 / 30 % of cells); that is how a taqsim over a drone sounds, and
the melody is 4 LU above it. Known and not changed: the melody fader on the Play screen goes to +6 dB,
but the instrument already plays 3 dB above its fader and the mixer stops at +6, so the top 3 dB of
that fader do nothing (a scene at +3 sits exactly there). It belongs to the Play screen.

## R6.5 Ranking now, weakest first

| Rank | Instrument | Why it is here (measured) | Round 6 |
|---|---|---|---|
| 1 | **Kamancheh** | still no recording of the instrument; three proxies 5.8 / 7.8 / 8.4 dB off | body fitted to the proxies |
| 2 | **Qanun model** | 7.9 dB off the recorded kanun, partials 12 dB (round 5) | not changed (the recorded qanun is the alternative) |
| 3 | **Ney model** | spectrum 8.9 dB off four (home and studio) recordings; partials 4.5 dB; 3rd partial still a few dB strong | 2nd partial fixed |
| 4 | **Buzuq, saz** | 7.6 / 8.6 dB off a Turkish tanbur (round 5) | not changed |
| 5 | **Rebab, mizmar, duduk** | no reference recording | not changed |
| 6 | **Arabic violin** | 5.7 / 5.8 dB off a recorded violin; a soft and a hard bow 11 dB apart where the recorded violin spans 20 dB | body fitted |
| 7 | **Oud** | 4.2-4.8 dB off two real ouds, partials 3.2-4.2 dB | body fitted |
| 8 | Kawala, santur, bouzouki, Arabic cello, voice, harp ... | as round 5 | kawala: the ney's radiation |
| 9+ | recorded instruments | as round 5 | |

## R6.6 A/B files

`docs/audio/r6-ab/` (index in [AB.md](AB.md)): round 5's passages, every side brought to -18 LUFS,
four versions: v0.1.12, v0.1.16, **v0.1.19** (round 5's release) and **after** (this round). Rendered by
`scripts/demos/render_ab_r6.sh` (round 5's script with an output-directory argument and the v0.1.19 side).

---

# Round 7

Round 7 measured the existing presets for what makes a sound tiring or fake (identical repeats, a touch
that changes only the level, uneven strokes, upper-mid excess, clicks, aliasing) and corrected what it
found: [SOUND_R7.md](SOUND_R7.md).
