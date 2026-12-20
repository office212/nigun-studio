# Oriental instruments: physical models, round 4

No verified-licence multisamples of oud, qanun, ney, kamancheh or the Arabic violin were found (see
docs/SOUND.md, round 3), so these instruments are physical models. This round rebuilt the models'
mechanics where they were weakest, and measured every change. **Nobody here can listen.** Everything
below is a measurement or a design decision with its reason; whether it now *sounds* like an oud is
for the ears, with the before/after files at the end.

## Round 6 (summary; details and numbers in [SOUND_RANKING.md](SOUND_RANKING.md), "Round 6")

The oud's body (mode levels, direct share, radiation lowpass, string T60), the Arabic violin's and
the kamancheh's body levels were fitted by a coordinate search against the reference recordings
(oud: Fez and Istanbul ouds, long-term spectrum 5.4 / 5.7 -> 4.8 / 4.2 dB off; tarab violin against the
recorded violin 7.4 -> 5.8 dB; kamancheh against three bowed proxies 6.6-9.4 -> 5.8-8.4 dB). The ney
(and the kawala, K9 = 1) radiates its tone through a pitch-following lowpass with an even-partial term,
fitted to four recorded neys, without touching the bore loop or the pitch. Blown and bowed notes
re-struck at another velocity glide to the new level (it stepped on one sample).

## Round 5 (summary; details and numbers in [SOUND_RANKING.md](SOUND_RANKING.md) section 3)

The models were measured against reference recordings this round (a real oud's body taps, two real
ouds, a bouzouki, a tanbur, the app's recorded kanun and violin) and changed where the measurement
said so: the plucked models (oud, qanun, bouzouki) and the Arabic violin radiate the **force on the
bridge** instead of the string's displacement (their partials 2-6 were 13-35 dB too weak); the oud's
body modes are **measured** (Freesound 640582, CC0: 91, 138, 208, 250-330, 440-885 Hz) instead of
designed; the stroke's DC compensation follows the plectrum's rise (a hard step made a soft stroke as
bright as a hard one); oud and qanun decay and two presets' plectrum and sustain were fitted. The
kamancheh's body and the ney were measured and left (reasons there). The vibrato and the bowed
intonation listener are unchanged. Sections 1-7 below describe round 4.

## 1. What changed, per instrument

### Oud (`world.oud`, `oud.turkish`, `oud.iraqi`, `oud.taqsim`)
- **The risha stroke is a force on the strings, not a filled buffer.** The plectrum pushes the
  course aside and releases it: a pulse whose width is the pluck point's share of the period and
  whose edges are the plectrum's release time (hardness x velocity). It is fed into the strings over
  time, so a stroke on a course that is still ringing *adds* to it (the plectrum first damps it
  briefly, as in reality). v0.1.12 refilled the delay line on every stroke: a discontinuity, measured
  as 11-20 clicks in every tremolo.
- **Pluck point from the neck.** The risha lands at a fixed distance from the bridge; a stopped
  (shorter) string is therefore plucked relatively further from its end. The stopped length comes
  from the oud's open courses (Arabic tuning C2 F2 A2 D3 G3 C4).
- **Double courses, two polarizations.** Each of the two strings of a course vibrates in a vertical
  polarization (coupled to the soundboard: louder, shorter) and a horizontal one (weaker, rings
  longer): the prompt-sound / after-sound two-stage decay of real plucked strings. The strings are
  slightly detuned (beating) and coupled at the bridge; the plectrum reaches the two strings of a
  course 0.4-0.8 ms apart (course flam).
- **Risha down and up.** Strokes less than 0.22 s apart alternate down/up (tremolo, fast runs); a
  stroke after a pause starts down. Up-strokes are lighter (-2.4 dB measured), softer, reach the
  course from below (string order reversed, opposite polarity, more into the horizontal
  polarization) and further along the string. Measured spectral-shape difference between down and up
  strokes in a tremolo: 0.9 dB RMS (engine test band profile), 3.3 dB RMS (FFT bands, lab).
- **Stroke-to-stroke variation**: pluck point ±15 %, hardness ±15 %, level ±0.8 dB, stroke angle,
  0-2.5 ms timing, intonation ±0.5 cent (fretless), course balance.
- **Fretless slides**: legato (overlapping notes on the mono `oud.taqsim`) slides on an S-shaped path
  (slow start, fast middle, exact landing) instead of an exponential that never arrives.
- **Tension modulation**: a strong stroke starts up to ~2 cents sharp and settles in ~0.1 s.
- **Note-off**: the finger damps the string: loop losses rise over ~10 ms, the highs first, with a
  faint damping noise. Release time from AMP_R and K9.
- **Body and open courses** (shared by all voices of a track, see 2): bowl-back body modes (air mode
  105 Hz, top 205 Hz, plate modes up to ~3 kHz) and the six open courses ringing in sympathy.

### Qanun (`world.qanun`, `qanun.bright`)
- **Triple courses**: three strings per course (mezzo detune ±1.6 cents x K5, each string ±0.3 cent),
  plus the middle string's second polarization; coupled at the bridge more strongly than the oud's
  (the bridge stands on skin).
- **Plectrum (rish)** stroke as for the oud, but nearly simultaneous on the three strings; pluck
  point moves up the range as the strings shorten (zither geometry).
- **Skin bridge + wooden top**: the body has the spruce top's measured fixed-plate modes (106, 187,
  268, 359, 431, 461, 555 Hz, Ömeroğlu 2020) and broad, damped skin modes (0.8-5 kHz): bright attack,
  quickly decaying highs.
- **Mandals that work while playing**: the voices read the maqam table every 16 samples; when a
  degree changes (mandal flip, maqam change) a ringing course glides to the new pitch in 60 ms.
  Measured (engine test `qanun_course_follows_its_mandal`): E natural 329.65 Hz (+0.13 c) → after the
  flip 320.24 Hz (-0.04 c from E half-flat), no click. The sympathetic strings are retuned too.
- **Tremolo on one course** (two hands alternating) re-strikes the ringing strings without clicks.
- **Sympathetic strings**: eight open courses of the scale (G2 C3 G3 C4 D4 E4 F4 G4, tuned from the
  maqam table) ring with what is played; strings are not damped at note-off unless the release says
  so (a qanun is mostly played undamped).
- Preset fixes: v0.1.12's qanun presets had the knob for jawari buzz at its default 0.5 (a qanun has
  no buzz): now 0. Velocity sensitivity 0.6 → 0.75.

### Ney (`wind.ney`, `ney.turkish`) and kawala
- **Breath through the bore**: the air noise now excites a resonator as long as the whole pipe. In the
  overblown registers (the ney's usual range) the pipe's own fundamental lies an octave or a twelfth
  below the sounding note, so the breath rings at those sub-partials too. The breath is ~10 dB
  stronger than v0.1.12 (noise-to-harmonic ratio of the mid note: -46 → -34 dB) and its strength
  varies breath to breath (±20 %).
- **The tone speaks after the air** (jet pressure follows the breath with a 20 ms lag); **the air
  outlasts the tone** at note ends (140 ms breath tail).
- **Legato without re-attack**: a mono legato step is a finger change: a quick move of the pitch
  (glide 0.035 s on the presets: finger, not slide), a small dip of the jet (-22 %) and a puff of air.
  Grace notes (very short overlapping notes) are fingered, not bent. Measured: level during a legato
  step -2.8..+0.4 dB of the note before (no new attack), lands within 0.15 cent.
- **Velocity**: a harder breath is louder, brighter and saturates the jet more (harmonic centroid
  x1.33 from velocity 0.25 to 1).
- **Breath vibrato** shares the pitch vibrato's (fading-in, wandering) phase.

### Arabic violin (`violin.arabic`, `violin.arabic.tarab`, new `violin.arabic.double`), kamancheh, rebab
- **Bow lift**: at note-off the bow's friction coupling fades out (60 ms) and the string rings by
  itself, damped by the finger (T60 ≈ 3 x AMP_R); v0.1.12 kept the stopped bow on the string.
- **Bow weight follows bow speed** in the attack and release (no full-weight scratch on a slow bow).
- **Rosin noise** proportional to bow speed and weight, radiated with the string.
- **Bow position** at a fixed distance from the bridge (relatively further on stopped strings).
- **Intonation listener**: the stick-slip junction's phase depends on pressure, bow position and
  damping, which no fixed constant captures (v0.1.12: the kamancheh's B5 was 3.6 cents flat, its E5
  2 cents). The model now measures its own period (zero crossings of the fundamental) and trims the
  string length slowly, as a violinist's finger settles. Steady-state error ≤ 0.2 cent on every note
  tested 64-83 (see the tests).
- **Vibrato**: fades in after each note (and restarts partly on a legato step), its rate and depth
  wander (±7 %, ±10 %). The tarab presets keep their wide, late vibrato (34 cents, 0.4 s).
- **Slides**: S-shaped, length growing with the interval.
- **Double stops**: the new polyphonic preset `violin.arabic.double` plays two keys as two strings
  (the mono presets treat two keys as a legato step, as before).
- Bodies: violin (A0 275, CBR 400, B1- 470, B1+ 540 Hz, bridge hill ~2.5 kHz), the Arabic violin (same
  family, slightly lower and darker), kamancheh (skin over a bowl: an air mode ~330 Hz, skin modes
  0.5-4.4 kHz), rebab (skin on a small box).

### Relatives
- **Buzuq, saz, bouzouki, mandolin**: the oud's stroke, polarizations, variation, damping and body
  machinery, each with its own body and open strings (buzuq drones C3 G3 C4); the jawari buzz is kept.
  The buzz is one-sided, so the body output is DC-blocked.
- **Santur, cimbalom, dulcimer**: mallet strokes on a ringing course no longer clear the strings
  (v0.1.12: 12-23 clicks per tremolo); level ±0.7 dB and hardness ±12 % per hit; course detune
  zero-mean (the course is in tune as a whole); the strike-position tap uses every string of the
  course; the mallet's one-signed push is balanced over the first period (v0.1.12's santur carried a
  DC offset of 0.10 of full scale, 0.28 in the louder new body before this fix).
- **Mizmar / zurna / duduk** (reed model): only the shared changes (no filter resets on a sounding
  voice, S-shaped legato, wandering vibrato).

## 2. Shared machinery (`ModelPost`, Waveguide.h / PhysicalModels.cpp)

One body per track for the plucked, hammered and bowed models (an oud has one soundboard, however
many notes ring): up to 14 modal resonances, a short allpass diffusion (the plate's dense high modes;
it also lowers the bare pulse train's crest factor), radiation lowpass, a DC blocker, and up to eight
open strings driven by the bridge and tuned from the maqam table. The two output channels weigh the
modes differently (and a few in opposite phase): a stereo image from the instrument itself, not from
panning. The voices of these kinds write their bridge signal into the body's input; the rest of the
engine is untouched except one call in `Instrument::render` and `post_.reset()` in `killAll`.

Mono/legato: the model kinds follow "fingered portamento": a new articulation (stroke, bow, breath)
starts at its own pitch; only legato steps (mono, overlapping notes) slide.

## 3. Sources, and how sure each number is

Read in this session (numbers taken from the text):
- C. Ömeroğlu, *Top plate vibration analysis of the kanun*, RAST Musicology Journal 7(3), 2020,
  doi 10.12975/pp2280-2295 — kanun with 22-27 triple courses, ~3.5 octaves, 95-100 x 38-40 x 5 cm;
  spruce top fixed-boundary modes 106, 187, 268, 359, 431, 461, 555 Hz; a skin membrane beside the
  top under the bridge; the triple courses' "chorus effect"; mandals tune in cents. Used for the
  qanun body table and course count.
- E. Değirmenli, *Türk Müziği Telli Çalgılarının Akustik Analizlerinde Kullanılan Yöntemler*, GU J Sci
  Part C 5(2):23-35, 2017 — resonance profiles and long-term spectra of oud, tanbur and kanun
  (figures only; no numbers were taken from it).

Standard acoustics, quoted from memory of the textbooks, **not re-checked in this session**:
- N. H. Fletcher, T. D. Rossing, *The Physics of Musical Instruments*, 2nd ed., Springer 1998: guitar
  family air mode ~100 Hz and coupled top mode ~200 Hz (used as the order of magnitude for the oud's
  bowl-back body, whose exact modes I could not find in a readable source); violin A0 ~275 Hz,
  B1-/B1+ ~470/540 Hz, bridge hill 2-3 kHz; flute jet-edge mechanism and overblowing; the plucked
  string's bridge force as a pulse train whose width is the pluck point.
- G. Weinreich, *Coupled piano strings*, JASA 62, 1977: detuned coupled strings give a two-stage
  decay (used for the courses).
- M. Karjalainen, V. Välimäki, T. Tolonen, *Plucked-string models: from the Karplus-Strong algorithm
  to digital waveguides and beyond*, Computer Music Journal 22(3), 1998: two polarizations, commuted
  excitation.
- J. Woodhouse, *The acoustics of the violin: a review*, Rep. Prog. Phys. 77, 2014: bow force/position
  (Schelleng) regimes; pitch flattening with bow force (why the intonation listener exists).
- J. O. Smith, *Physical Audio Signal Processing* (online book, CCRMA): waveguides, bowed-string
  friction junction, DC in string loops.

**Uncertain, my design choices** (no measurement of the real instrument used): (round 4: the oud's body modes
above the air mode, measured in round 5), the skin-mode frequencies of qanun and kamancheh, pluck points (oud 0.17 of the
open string, qanun 0.16 at C4), the ney's noise-to-harmonic ratio (target ~-30 dB for "breathy"; I
found no measured value), the ney's "strong fundamental, weak even harmonics" spectrum (kept from
round 3: H2 ≈ -33 dB, H3 ≈ -11 dB under H1 at G4; a real ney, open at both ends, may have stronger
even partials), the risha's up/down differences, kamancheh body modes. A ney impedance study exists
(E. Mohammady Talvar, A. Banoushi, M. Broghany, *Input acoustic impedance measurement of Ney with
pulse reflectometry*, Modares Mech. Eng. 2016, in Persian) but I could not read it here.

## 4. Method: improvement rounds with measurements

`scripts/oriental/lab.py` renders, for one preset, through `render_spec` (any engine tree): a velocity
ladder (0.2-1.0), eight identical repeated notes, long notes in four registers, and a short idiomatic
phrase; and measures level and centroid per velocity, stroke-to-stroke variation (level SD, best
normalised cross-correlation of the first 50 ms, band-profile difference), T60 (fit -5..-35 dB on the
10 ms envelope), release, attack (10-90 %), noise-to-harmonic ratio (energy outside ±3 % of the
harmonics, 60 Hz-12 kHz), pitch of the fundamental against the maqam table (Rast/Bayati), clicks
(`scripts/oriental/clicks.py`: an isolated second-difference spike, 5x above anything within
1-20 ms, so a pluck's recurring sharp edge is not a click), stereo correlation. Round 0 is v0.1.12
(c8dcafe). All rounds use v0.1.12's preset parameters (the probe sets vibrato depth to 0 and turns
the insert reverb off) so the numbers compare the models; the preset changes of this round come on
top. The "pitch" column is the spectral peak of the fundamental in 0.3-0.8 s; where the radiated
fundamental is very weak (kamancheh at E3: 20-40 dB under the body's strongest peak) it is noise
(the +6.7 c below); the engine tests use YIN on the whole waveform.

Rounds: **1** stroke-as-force, polarizations, contact damping, finger damping, shared body +
sympathetic strings, bow lift, breath through the bore, S slides; levels re-matched, sympathetic
coupling lowered (the first version left the oud ringing at -60 dB for 9-16 s after note-off),
crest factor reduced by the plate diffusion, bowed bow-position correction (a first version made
A4 flip to the octave). **2** per-stroke variation everywhere, the intonation listener (bowed,
flutes), breathier ney, kamancheh air mode. **3** velocity drives stroke hardness, bow brightness and
breath. **4** what the new engine tests found: zero-mean strokes (DC), up-strokes, santur course
tuning, ney comb Q, kawala jet saturation, DC-free output.


#### Oud (`world.oud`)

| Round | Dynamic range v0.2→1.0 (dB RMS) | Centroid v0.2 → v1.0 (Hz) | Repeats: level SD (dB) / waveform similarity / spectral diff (dB) | Clicks (probe + phrase) | T60 low / high note (s) | NHR mid note (dB) | Pitch error, 4 registers (cents) |
|---|---|---|---|---|---|---|---|
| 0 (v0.1.12) | 5.3 | 366 → 399 | 0.10 / 1.000 / 0.91 | 11 | 2.39 / 1.12 | -39.5 | +0.07, +0.00, +0.01, +1.76 |
| 1 | 5.9 | 334 → 481 | 0.30 / 0.979 / 4.06 | 0 | 3.23 / 1.16 | -39.6 | -0.09, -0.00, -0.05, +0.51 |
| 2 | 6.5 | 332 → 498 | 0.48 / 0.979 / 4.22 | 0 | 3.26 / 1.16 | -39.7 | -0.08, -0.00, -0.05, +0.51 |
| 3 | 7.4 | 270 → 486 | 0.49 / 0.981 / 4.47 | 0 | 3.26 / 1.16 | -39.7 | -0.08, +0.00, -0.05, +0.51 |
| 4 (final) | 7.2 | 313 → 499 | 0.48 / 0.979 / 2.89 | 0 | 3.33 / 1.12 | -39.8 | -0.03, -0.02, -0.05, +0.51 |

#### Qanun (`world.qanun`)

| Round | Dynamic range v0.2→1.0 (dB RMS) | Centroid v0.2 → v1.0 (Hz) | Repeats: level SD (dB) / waveform similarity / spectral diff (dB) | Clicks (probe + phrase) | T60 low / high note (s) | NHR mid note (dB) | Pitch error, 4 registers (cents) |
|---|---|---|---|---|---|---|---|
| 0 (v0.1.12) | 6.7 | 1045 → 1097 | 0.11 / 0.999 / 1.01 | 0 | 3.36 / 2.49 | -41.4 | -0.34, -0.64, -5.15, -1.52 |
| 1 | 5.5 | 2500 → 2561 | 0.41 / 0.974 / 1.79 | 0 | 3.51 / 2.73 | -38.9 | -0.19, -0.12, -0.06, +1.16 |
| 2 | 5.5 | 2465 → 2499 | 0.63 / 0.976 / 1.86 | 0 | 3.61 / 2.73 | -39.4 | -0.19, -0.12, -0.05, +1.17 |
| 3 | 5.0 | 2132 → 2502 | 0.66 / 0.977 / 1.81 | 0 | 3.65 / 2.74 | -40.0 | -0.19, -0.11, -0.03, +1.18 |
| 4 (final) | 8.1 | 1720 → 2264 | 0.68 / 0.983 / 2.04 | 0 | 4.42 / 2.70 | -43.1 | -0.35, -0.32, -0.27, +0.40 |

#### Ney (`wind.ney`)

| Round | Dynamic range v0.2→1.0 (dB RMS) | Centroid v0.2 → v1.0 (Hz) | Repeats: level SD (dB) / waveform similarity / spectral diff (dB) | Clicks (probe + phrase) | T60 low / high note (s) | NHR mid note (dB) | Pitch error, 4 registers (cents) |
|---|---|---|---|---|---|---|---|
| 0 (v0.1.12) | 5.2 | 1326 → 1207 | 0.13 / 0.285 / 2.50 | 1 | 0.13 / 0.10 | -45.6 | +1.07, +0.17, -0.02, +1.08 |
| 1 | 5.0 | 1318 → 1445 | 0.11 / 0.236 / 2.16 | 0 | 0.15 / 0.11 | -46.1 | +0.96, +0.14, +0.02, +0.91 |
| 2 | 5.9 | 1714 → 1758 | 0.32 / 0.199 / 3.04 | 0 | 0.15 / 0.14 | -31.7 | -0.09, -0.21, -0.20, -0.43 |
| 3 | 7.1 | 1577 → 1944 | 0.30 / 0.192 / 2.99 | 0 | 0.15 / 0.13 | -31.7 | -0.09, -0.21, -0.20, -0.44 |
| 4 (final) | 9.2 | 1151 → 2049 | 0.26 / 0.337 / 2.87 | 0 | 0.19 / 0.21 | -34.1 | -0.12, -0.19, -0.20, -0.43 |

#### Arabic violin (`violin.arabic`)

| Round | Dynamic range v0.2→1.0 (dB RMS) | Centroid v0.2 → v1.0 (Hz) | Repeats: level SD (dB) / waveform similarity / spectral diff (dB) | Clicks (probe + phrase) | T60 low / high note (s) | NHR mid note (dB) | Pitch error, 4 registers (cents) |
|---|---|---|---|---|---|---|---|
| 0 (v0.1.12) | 5.0 | 1984 → 1903 | 1.18 / 0.901 / 4.05 | 11 | 1.16 / 0.43 | -30.8 | +1.01, -0.82, -0.82, -2.11 |
| 1 | 4.8 | 2255 → 2499 | 0.68 / 0.976 / 3.63 | 0 | 0.26 / 0.11 | -32.5 | -1.54, -0.32, -0.01, +0.04 |
| 2 | 6.2 | 2267 → 2300 | 0.47 / 0.966 / 4.69 | 0 | 0.29 / 0.30 | -38.8 | +0.65, +0.08, -0.27, +0.14 |
| 3 | 6.7 | 1831 → 2241 | 0.47 / 0.967 / 4.69 | 0 | 0.29 / 0.30 | -39.0 | +0.65, +0.08, -0.27, +0.14 |
| 4 (final) | 7.3 | 1646 → 2241 | 0.47 / 0.967 / 4.69 | 0 | 0.29 / 0.30 | -39.0 | +0.65, +0.08, -0.27, +0.14 |

#### Kamancheh (`kamancheh`)

| Round | Dynamic range v0.2→1.0 (dB RMS) | Centroid v0.2 → v1.0 (Hz) | Repeats: level SD (dB) / waveform similarity / spectral diff (dB) | Clicks (probe + phrase) | T60 low / high note (s) | NHR mid note (dB) | Pitch error, 4 registers (cents) |
|---|---|---|---|---|---|---|---|
| 0 (v0.1.12) | 7.3 | 2508 → 2349 | 0.59 / 0.851 / 4.18 | 6 | 0.65 / 0.46 | -32.1 | -0.91, -1.20, -1.92, -3.62 |
| 1 | 4.3 | 2780 → 2782 | 0.89 / 0.717 / 5.91 | 0 | 0.26 / 0.12 | -31.5 | -1.62, -1.34, -2.33, -5.55 |
| 2 | 4.9 | 2731 → 2932 | 1.32 / 0.654 / 5.00 | 0 | 0.26 / 0.13 | -33.0 | +6.71, -1.08, -0.26, +0.14 |
| 3 | 5.3 | 2149 → 2856 | 1.33 / 0.658 / 5.00 | 0 | 0.26 / 0.13 | -33.3 | +6.71, -1.08, -0.26, +0.14 |
| 4 (final) | 5.9 | 1933 → 2856 | 1.33 / 0.659 / 5.00 | 0 | 0.26 / 0.13 | -33.4 | +6.71, -1.08, -0.26, +0.14 |

#### Santur (`santur`)

| Round | Dynamic range v0.2→1.0 (dB RMS) | Centroid v0.2 → v1.0 (Hz) | Repeats: level SD (dB) / waveform similarity / spectral diff (dB) | Clicks (probe + phrase) | T60 low / high note (s) | NHR mid note (dB) | Pitch error, 4 registers (cents) |
|---|---|---|---|---|---|---|---|
| 0 (v0.1.12) | 13.7 | 501 → 890 | 0.28 / 0.999 / 2.51 | 12 | 21.27 / 2.95 | -31.0 | -0.48, -1.89, -1.98, +3.40 |
| 1 | 16.0 | 578 → 959 | 0.20 / 0.983 / 3.54 | 0 | 215.94 / 3.48 | -25.3 | -0.50, -1.53, -2.40, +3.53 |
| 2 | 16.4 | 573 → 991 | 0.28 / 0.977 / 4.06 | 0 | 227.42 / 3.48 | -24.5 | -0.50, -1.51, -2.40, +3.52 |
| 3 | 16.4 | 573 → 991 | 0.28 / 0.977 / 4.06 | 0 | 227.42 / 3.48 | -24.5 | -0.50, -1.51, -2.40, +3.52 |
| 4 (final) | 16.5 | 608 → 989 | 0.89 / 0.988 / 3.82 | 0 | 5.56 / 0.84 | -23.0 | -0.30, -2.15, -1.03, -0.93 |

#### Buzuq (`buzuq`)

| Round | Dynamic range v0.2→1.0 (dB RMS) | Centroid v0.2 → v1.0 (Hz) | Repeats: level SD (dB) / waveform similarity / spectral diff (dB) | Clicks (probe + phrase) | T60 low / high note (s) | NHR mid note (dB) | Pitch error, 4 registers (cents) |
|---|---|---|---|---|---|---|---|
| 0 (v0.1.12) | 6.4 | 1466 → 1443 | 0.21 / 0.999 / 0.73 | 5 | 5.11 / 4.16 | -45.6 | -1.26, +0.43, -0.37, +2.91 |
| 1 | 4.4 | 1863 → 2442 | 0.55 / 0.950 / 3.08 | 0 | 4.19 / 2.88 | -39.1 | -0.73, +0.82, +0.54, +2.28 |
| 2 | 4.8 | 1880 → 2476 | 0.60 / 0.948 / 3.21 | 0 | 4.21 / 2.86 | -39.1 | -0.73, +0.83, +0.55, +2.29 |
| 3 | 4.7 | 1752 → 2483 | 0.60 / 0.952 / 3.10 | 0 | 4.24 / 2.92 | -39.0 | -0.73, +0.84, +0.56, +2.27 |
| 4 (final) | 7.2 | 1351 → 2113 | 0.58 / 0.938 / 3.25 | 0 | 4.98 / 3.01 | -44.7 | -1.05, +0.57, +0.20, +0.99 |

## 5. Engine tests (engine-tests/oriental_tests.inc), final numbers

Settings follow the presets. All pass (`./engine-tests/build/engine_tests oriental`, plus
`qanun_course_follows_its_mandal`, `oud_risha_alternates_down_and_up`).

| Model | Velocity 0.25 → 1: centroid, level | Repeated notes: level SD, waveform similarity | Clicks (tremolo, runs, legato, releases) | Rast E / B half-flat, steady state | CPU per voice (host core, 48 kHz) |
|---|---|---|---|---|---|
| oud | x1.10, +10.3 dB | 0.75 dB, 0.786 | 0 | +0.32 / +0.37 c | 0.40 % |
| qanun | x1.13, +11.2 dB | 1.07 dB, 0.813 | 0 | -0.03 / +0.04 c | 0.40 % |
| buzuq | x1.21, +8.9 dB | 0.77 dB, 0.829 | 0 | +0.57 / +0.39 c | 0.42 % |
| santur | x1.37, +15.6 dB | 0.59 dB, 0.828 | 0 | -0.02 / +0.25 c | 0.52 % |
| Arabic violin | x1.08, +5.6 dB | 0.62 dB, 0.748 | 0 | +0.05 / +0.11 c | 0.28 % |
| kamancheh | x1.45, +6.5 dB | 0.45 dB, 0.512 | 0 | B +0.11 / E5 +0.16 c | 0.28 % |
| ney | x1.33 (harmonic centroid), +6.4 dB | 0.28 dB, 0.340 | 0 | B +0.13 / E5 +0.10 c | 0.35 % |
| kawala | x1.08 (harmonic centroid), +5.5 dB | 0.33 dB, 0.367 | 0 | B +0.08 / E5 +0.06 c | 0.34 % |

- Low courses ring longer (T60 an octave below / above the preset's note): oud 2.46 / 1.12 s,
  qanun 2.69 / 0.80 s, santur 5.52 / 2.33 s.
- Legato (mono): Arabic violin level during the step -4.7..+1.1 dB of the note before, lands +0.02 c;
  kamancheh -0.4..+1.7 dB, +0.09 c; ney -2.8..+0.4 dB, +0.15 c; no clicks.
- Mandal flip on a ringing qanun course: +0.13 c before, -0.04 c after (target E half-flat), no click.
- Risha tremolo: up-strokes 2.4 dB lighter than down-strokes, spectral shape 0.9 dB RMS apart.
- CPU: the per-voice figures include the track's shared body and sympathetic strings divided over 12
  voices. The existing per-kind test: lute 4.2 ms, hammered 4.1 ms, flute 3.3 ms, bowed 2.8 ms of host
  CPU per voice-second (v0.1.12: 3.9, 3.8, 2.9, 2.7). The phone (S25 Ultra) has not been measured.
- No allocation in the audio callback (the existing `realtime_process_does_not_allocate` covers every
  kind, the body included).

## 6. Before / after recordings (docs/audio/oriental)

The same notes, tempo and tuning (OrientalDemoSpec.kt), v0.1.12 (engine and presets of c8dcafe; its
presets frozen in scripts/demos/specs/oriental-before.spec) against this round, each through its
default master chain. 128 kbps MP3. Reproduce: `OrientalDemoExportTest`, then
`scripts/demos/render_oriental.sh`. Measured on the 24-bit WAVs (ffmpeg ebur128; crest = sample peak
over RMS; clicks by scripts/oriental/clicks.py):

| Phrase | v0.1.12: LUFS, dBTP, LRA, crest, clicks | This round | Listen |
|---|---|---|---|
| Oud: Rast taqsim line, risha tremolo, chord, fretless slides | -18.9, -6.6, 13.7, 16.9, **20** | -21.0, -6.8, 12.2, 18.8, 0 | [before](audio/oriental/oud-before.mp3) / [after](audio/oriental/oud-after.mp3) |
| Qanun: runs, two-hand tremolo, octave doubling, arpeggio | -16.5, -3.5, 6.8, 16.8, 0 | -17.8, -4.4, 6.0, 16.9, 0 | [before](audio/oriental/qanun-before.mp3) / [after](audio/oriental/qanun-after.mp3) |
| Ney: Bayati, breath, grace notes, octave leap | -18.6, -11.5, 4.6, 7.2, 0 | -19.1, -13.2, 4.6, 6.6, 0 | [before](audio/oriental/ney-before.mp3) / [after](audio/oriental/ney-after.mp3) |
| Arabic violin: tarab slides, then double stops | -15.8, -6.1, 5.0, 11.8, **7** | -19.2, -8.7, 7.2, 13.0, 0 | [before](audio/oriental/violin-arabic-before.mp3) / [after](audio/oriental/violin-arabic-after.mp3) |
| Kamancheh: the tarab line, high register | -19.6, -9.4, 4.7, 13.3, **1** | -19.5, -8.8, 4.5, 13.4, 0 | [before](audio/oriental/kamancheh-before.mp3) / [after](audio/oriental/kamancheh-after.mp3) |
| Santur: run, mallet tremolo, descent (Bayati) | -17.6, -2.9, 7.0, 12.9, **23** | -17.1, -4.4, 9.1, 16.5, 0 | [before](audio/oriental/santur-before.mp3) / [after](audio/oriental/santur-after.mp3) |
| Buzuq: line and plectrum tremolo | -17.1, -8.6, 3.1, 12.1, **7** | -17.0, -5.0, 3.1, 16.5, 0 | [before](audio/oriental/buzuq-before.mp3) / [after](audio/oriental/buzuq-after.mp3) |

v0.1.12's "before" side of the Arabic violin double stops is `violin.arabic` played polyphonically
(that preset did not exist). The oud is 2 LU quieter and the violin 3.4 LU quieter in these phrases
although both are balanced by PresetLevelTest's phrase: listen at matched level. v0.1.12's santur
also carried a DC offset of 0.10 of full scale (now 0).

## 7. Honest weaknesses left

- **These are still models.** A good multisampled oud or qanun recording would beat them on realism
  of the attack and the body; none with a verifiable licence was found.
- The oud's body modes above the air mode, the skin modes and the pluck points are design choices,
  not measurements of real instruments (section 3).
- The risha's down/up difference is small in spectral terms (0.9 dB RMS); whether it is audible as a
  real up-stroke needs ears.
- Bowed attacks: low kamancheh notes (below G3) still wander for 0.1-0.3 s while
  the bow's Helmholtz motion establishes (the fundamental-peak estimate reads up to 20-35 cents there,
  an unreliable number on a note whose radiated fundamental is 20-40 dB down; v0.1.12 read up to 13);
  in the steady state they are in
  tune. Velocity changes the Arabic violin's brightness only modestly (x1.08).
- The ney's harmonic spectrum (weak even partials) is kept from round 3 and may be too "stopped pipe"
  for a ney; its breath level is a choice (NHR ≈ -30 dB), not a measured value. **Round 6:** the
  radiated partials were fitted to four recorded neys (2nd partial ~31 -> ~13 dB under the 1st; the
  neys 12-20 dB; partials 2-6 10.8 -> 4.5 dB RMS off; [SOUND_RANKING.md](SOUND_RANKING.md) round 6);
  the 3rd partial is still a few dB stronger than theirs on loud held notes, and the breath level is
  still a choice.
- Qanun and santur are now wide in stereo (L/R correlation 0.3-0.7 on the phrases; a mono sum is
  ~2 dB quieter than a fully correlated one), no phase cancellation measured, but check on the
  phone's speakers.
- The intonation listener corrects the steady pitch; deliberate expressive intonation (a slightly
  high leading note) must come from the performer (bend/glide), not from the model.
- Octave doubling, tremolo and grace notes are played by the notes (the phrase), not generated by the
  model.

## 8. Notes for the rest of the app

- **Mandals**: feasible and implemented on the model side: notes started after a tuning change use
  the new table, and a ringing course follows a changed degree with a 60 ms glide (any model kind,
  only when the change is less than ~1 semitone, so a key change does not make held notes slide).
  The mandal UI only needs to update the song's tuning table.
- `ModelPost` lives in `Instrument` (one per track, ~75 KB). `Instrument.cpp` changes: one call in
  `render()`, `post_.reset()` in `killAll()`.
- PresetLevels.kt was regenerated (NIGUN_WRITE_LEVELS=1) with this engine; if other engine changes
  land with it, regenerate once more after the merge.
