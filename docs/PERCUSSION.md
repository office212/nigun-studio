# Arabic percussion: synthesised strokes, hands, rolls (round 4)

The percussion pack (`percussion.nsp`, pack 3; contents in [SAMPLE_SOURCES.md](SAMPLE_SOURCES.md)) has
recorded strokes for the darbuka (FreePats doum, tek, slap; VCSL ka and pop), the doholla key, the riq's
doum and tak and the mazhar's doum and jingles (cut from played rhythms on Freesound, CC BY 4.0), the
bendir's doum and tak (Freesound, CC0), the VCSL frame drums, a tambourine (riq jingles key) and finger
cymbals; `darbuka_metal.nsp` (pack 18) has an aluminium doumbek's doum, rim and mute. A kit that has a
pack plays its recordings; every other stroke is synthesised by `app/src/main/cpp/engine/Drums.cpp`.
This round rebuilt that synthesis for the Arabic instruments, gave strokes hands, made rolls and shakes
last as long as their note, and matched the synthesised strokes to the recorded ones in level and
spectrum. No listening was possible: everything below is measured, and the measurements are engine
tests (`engine-tests/percussion_tests.inc`).

## 1. What plays what

Pack 3 maps these hand-percussion keys: 84-90, 96, 97, 101-106, 108, 111. Pack 18 maps 84-87 and 111.
Synthesised in every preset that has no pack, and in every preset for the keys the packs lack:
**roll 107, riq tik 116 and shake 117, the daf (98-100), katem (114, 115), tabl (112, 113)**. Presets
without a pack (the world kit, the doholla, daf, katem, tabl presets) play every stroke synthesised.
The daf, katem and tabl have **no recording with a verified licence** anywhere in the packs; their
synthesis is what plays.

## 2. The model

Every stroke is a modal model (`DrumVoice`):

- **Modes as decaying rotations.** Up to 12 membrane, air and shell modes, each a damped complex
  rotation (radius from its T60, angle from its frequency). A stroke adds force to every mode, so a
  roll re-strikes a ringing head without a step in the waveform.
- **Contact force.** The hand or stick pushes for a half-sine pulse of its contact time (0.05 ms for
  finger cymbals, 0.3 ms for the tabl's stick, 0.5-0.8 ms for fingertips at the rim, 3-6 ms for a palm
  or a padded beater). A mode much slower than the contact gets its full amplitude, faster modes get
  less: soft and hard strokes differ in brightness for physical reasons. Harder hits shorten the
  contact.
- **Where the head is struck.** Membrane modes carry their (m, n) label; the hit's radius r weights
  each mode by |J_m(j_mn r)| relative to the stroke's nominal radius (ideal circular membrane, Fletcher
  & Rossing 1998 ch. 3; Bessel zeros from Abramowitz & Stegun table 9.5). A doum near the centre drives
  the (0, n) modes, a tek at r = 0.9 barely moves the (0,1) mode (measured: the 144 Hz partial is
  under 0.3x the 729 Hz one in a tek).
- **Pitch drop after a hard stroke** (tension modulation): every mode starts sharp by
  `tension x force^2` and settles with `tensionTime`. Measured on the renders: darbuka doum 0.5 %,
  katem 2.4 %, daf 5.1 %, tabl 6.2 % (velocity 1).
- **Hand damping.** Slap and pop: the hand stays on the head, every decay shortens after 30-50 ms.
  Closed sagat: the plates are pressed together after 4 ms.
- **Residual.** The head's dense upper modes and the hand's impact, which no 12-mode model has: band-
  passed or low-passed noise that rings with the stroke (rises over ~1 ms, never a step; re-struck by
  every stroke of a roll; its filter follows the hand). Its level, filter and decay were fitted to the
  recordings (section 3).
- **Contact noise.** A short filtered burst for the skin, finger or stick.
- **Jingles** (riq zils, mazhar, daf rings): 5-6 pairs, three resonators each, tuned once per instrument
  (the same riq always has the same zils); after a stroke the frame's energy makes each pair collide
  at random (exponential intervals, rate rising with the energy), every collision rings its pair and
  clicks briefly. This is the stochastic-collision idea of Cook's PhISEM (Perry Cook, "Physically
  Informed Sonic Modeling (PhISM): Synthesis of Percussive Sounds", Computer Music Journal 21(3),
  1997), not a copy of its code.
- **Snares** (bendir): noise gated by the (0,1) mode's swing into the snares, so they buzz in step with
  the head and stop when it no longer reaches them.
- **Sagat**: two plates per pair, partials measured from the VCSL finger cymbals (3102/3171,
  6712/6895, 9293, 10708, 11931/11998 Hz; the split pairs are the two plates, beating). The left hand's
  pair is tuned 1.7 % higher (my assumption: two pairs are never identical).
- **Doholla, clay darbuka**: the measured aluminium darbuka scaled (doholla 0.64 x, clay 0.9 x with a
  drier body and a softer skin). The oriental kit plays the aluminium darbuka the measurements come
  from; every other kit plays clay.

## 3. Calibration against the recordings

`scripts/percussion/vcsl_profiles.py` measures each VCSL stroke as 1/3-octave levels from 63 Hz to
12.5 kHz in two windows, the attack (0-30 ms) and the ring (30-150 ms), in dB of the stroke's energy,
so both the spectrum and its decay count. `scripts/percussion/calibrate.cpp` fits the synthesised
stroke to that: mode amplitudes per band (bounded to x1/8..x8 of the previous values) and the residual
(filter type, centre, Q and decay on a grid, amplitude fitted). The fitted numbers are in `Drums.cpp`.

Band-profile error (RMS over the 48 bands, dB; engine test `percussion_band_profiles_match_the_recordings`,
four varied hits averaged):

| Stroke | v0.1.12 synthesis | now |
|---|---|---|
| darbuka doum 84 | 7.9 | **3.5** |
| tek 85 | 13.8 | **5.0** |
| ka 86 | 18.4 | **6.6** |
| slap 87 | 21.7 | **5.8** |
| pop 108 | 31.5 | 13.8 |
| frame drum low 89 | 12.8 | **4.8** |
| frame drum high 90 | 14.9 | **6.0** |

Centroid of the first 50 ms and decay to -20 dB, same measurement on the recordings (both round robins
of the louder layer) and on the renders:

| Stroke | VCSL centroid / T20 | v0.1.12 | now |
|---|---|---|---|
| doum | 1144-1218 Hz / 330 ms | 1064 Hz / 250 ms | 1207 Hz / 300 ms |
| tek | 1918-2178 Hz / 60-65 ms | 3380 Hz / 55 ms | 1952 Hz / 75 ms |
| ka | 1983-2461 Hz / 50-55 ms | 2914 Hz / 20 ms | 2370 Hz / 75 ms |
| slap | 2767-3164 Hz / 70-75 ms | 3252 Hz / 20 ms | 2558 Hz / 55 ms |
| pop | 2886-2997 Hz / 60-90 ms | 3619 Hz / 15 ms | 2385 Hz / 60 ms |

The doum's fundamental is 144.6 Hz (recording 144 Hz); the tek's strongest partials sit at the
recording's 729 and 1079 Hz.

Against the pack's own recordings (engine test `percussion_band_profiles_match_the_pack`, measured live
from the pack: 6 recorded hits against 4 synthesised; fundamentals re-measured from the recordings: riq
288 Hz, bendir 92 Hz, mazhar 108 Hz):

| Stroke | before the refit | now |
|---|---|---|
| riq doum 96 | 11.4 | **7.7** |
| riq tak 97 | 10.4 | **6.0** |
| bendir doum 101 | 15.0 | **8.5** |
| bendir tak 102 | 7.8 | 8.2 |
| mazhar doum 103 | 15.9 | **11.8** |
| mazhar jingles 104 | 26.2 | 16.9 |

The riq and mazhar recordings are strokes cut from played rhythms (the previous stroke can still ring),
so these references are themselves approximate; the mazhar's jingle stroke is the weakest fit.

The daf, katem and tabl strokes are calibrated by proxy, and that is weaker: katem and the frame drums'
doums use the VCSL large frame drum's residual, the taks the small one's; the tabl's doum and tak were
fitted to the same proxies (4.6 and 6.1 dB). The jingle drums (riq, daf, mazhar) and the bendir only
borrow those residual settings: their jingles and snares are not compared with any recording except the
riq jingles' range (centroid 8.1 kHz, tambourine cluster 6.3-6.6 kHz).

## 4. Hit-to-hit variation

Every hit draws, deterministically from the engine's seed (a render is reproducible, tested): force
(+-10 %, which moves brightness, contact time and pitch drop), level (+-0.7 dB), strike radius
(+-0.05 in the middle of the head, +-0.02 at the rim, where the Bessel weights change fast), pitch
(+-0.3 %, about +-5 cents), each mode's weight (+-12 %, the fingers never land the same way), the
noise, the jingle collisions, and a late onset of up to 1.2 ms (hand percussion only; kit drums stay
on the frame, the arranger's onset test requires it). Kit drums get the lighter part of the same
variation (+-0.4 % pitch, +-0.6 dB, force).

16 hits 300 ms apart (`percussion_repeated_hits_vary_within_limits`):

| Stroke | spectral distance hit to hit (mean / max) | level SD |
|---|---|---|
| doum | 2.9 / 3.1 dB | 0.88 dB |
| tek | 2.4 / 2.6 dB | 0.67 dB |
| ka | 2.6 / 2.8 dB | 0.68 dB |
| slap | 2.4 / 2.6 dB | 0.47 dB |
| riq tak | 3.0 / 3.4 dB | 0.88 dB |
| daf doum | 1.9 / 2.4 dB | 0.79 dB |
| sagat open | 1.5 / 2.8 dB | 1.16 dB |
| tabl doum | 1.8 / 2.1 dB | 0.48 dB |

In the A/B grooves (section 8) v0.1.12's doums were the same sound every time (0.08 dB spectral
distance, 0.01 dB level SD in the maqsum); now 1.9 dB and 0.87 dB.

## 5. Hands

A stroke has a natural hand (doum, tek, slap, pop: right; ka, riq tik, tabl tak: left). In a fast
passage the player alternates: an edge stroke that follows the same hand's stroke on the same
instrument within 160 ms is played by the other hand (`Instrument::pickHand`, families per instrument:
darbuka, riq, daf, bendir, mazhar, tabl, katem, sagat). Doums and slaps keep their hand. The other hand
is weaker (x0.78), fleshier (contact x1.3), a little further from the rim (-0.03 of the radius), with
darker contact noise and residual (x0.85); the sagat's other hand is another pair of cymbals. A roll
alternates by itself.

Measured (`percussion_hands_alternate_and_differ`), 16 teks as sixteenths at 120 bpm: right hand
-28.3 dB / 1895 Hz, left hand -31.1 dB / 1681 Hz; slow teks all come from one hand; fast doums do not
alternate.

The rhythm library already writes doum / tek / ka, which is the hand distinction that drummers notate,
so no separate L/R drum notes were added. Recorded strokes (the pack) are played by the sampler and do
not get the hand logic.

## 6. Rolls and shakes

A darbuka roll (107) is a stream of strokes inside one voice: 24 strokes per second alternating hands
(the left hand a little late), each re-striking the ringing head; it swells from 0.72 to full level
over 350 ms, keeps going while the note is held and stops at note-off after at least 4 strokes
(8 s at most without a note-off). The riq shake (117, new) and the daf ring shake (100) re-throw the
jingles the same way (11 and 12 throws per second, alternating strong and weak). Note-off now reaches
drum voices for this; every other stroke is still a one-shot.

Measured (`percussion_rolls_follow_the_note_without_clicks`): a 0.25 s roll ends at 0.25 s, a 1 s roll
at 0.96 s; no clicks by the second-difference detector of the oriental tests, neither in rolls nor in
a fast doum-tek-ka passage; a held shake rattles on (rms > 4x the short one's at 0.7 s).

## 7. Levels: recorded and synthesised strokes side by side

Each synthesised stroke has a measured trim (`kLevelTrim` in `Drums.cpp`) so that its RMS over the
first 300 ms at velocity 0.9, power-averaged over 8 hits, equals the recorded stroke of the same key in
pack 3 (8 hits through its round robins). Strokes the pack lacks sit with their family: daf and katem
doums at the recorded darbuka doum, the tabl's doum 1.5 dB above it, daf and katem taks at the
recorded bendir tak, the tabl's stick 1 dB under the recorded tek, the roll 1.9 dB over the recorded
tek, riq tik 5 dB under the recorded riq tak, the shakes at the tambourine's level (+1.6 / +3.6 dB).

`percussion_levels_match_the_recordings` (dB, RMS of 300 ms, velocity 0.9):

| Key | 84 | 85 | 86 | 87 | 88 | 89 | 90 | 96 | 97 | 101 | 102 | 103 | 104 | 105 | 106 | 108 | 111 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| recorded | -27.8 | -28.8 | -36.0 | -33.6 | -47.7 | -26.3 | -30.7 | -27.8 | -36.3 | -24.4 | -32.7 | -29.4 | -27.4 | -31.4 | -42.5 | -35.6 | -26.8 |
| synthesised | -27.8 | -28.8 | -36.0 | -33.6 | -47.7 | -26.3 | -30.8 | -27.9 | -36.3 | -24.4 | -32.7 | -29.4 | -27.4 | -31.5 | -42.6 | -35.7 | -26.8 |

Family references: daf doum 98 -27.7, katem doum 114 -27.8, tabl doum 112 -26.3, daf tak 99 -32.8,
katem tak 115 -32.7, tabl tak 113 -29.8 dB, each within 0.1 dB of its target. The drum and percussion
presets' gains were re-measured with `PresetLevelTest` (writer, drum and percussion entries only); all of
them sit in the -20 +-1.5 LUFS window.

## 8. Before / after (docs/audio/percussion)

The same grooves, synthesised strokes only (no pack), oriental kit, small room, default master chain,
each file at -18 LUFS: v0.1.12's engine (commit c8dcafe) and this one. `scripts/percussion/render_ab.sh`.

| Groove | before | after |
|---|---|---|
| Maqsum, darbuka (walking, slaps, fill) | [maqsum-before](audio/percussion/maqsum-before.mp3) | [maqsum-after](audio/percussion/maqsum-after.mp3) |
| Baladi, darbuka | [baladi-before](audio/percussion/baladi-before.mp3) | [baladi-after](audio/percussion/baladi-after.mp3) |
| Saidi, darbuka and tabl, roll in the fill | [saidi-before](audio/percussion/saidi-before.mp3) | [saidi-after](audio/percussion/saidi-after.mp3) |
| Maqsum on the riq | [riq-before](audio/percussion/riq-before.mp3) | [riq-after](audio/percussion/riq-after.mp3) |

Clicks (second-difference detector) per groove before / after: maqsum 0 / 0, baladi 1 / 0, saidi
13 / 0, riq 0 / 0. Doum hit-to-hit spectral distance before / after: 0.08 / 1.9 dB (maqsum),
0.23 / 1.6 dB (baladi); riq doum level SD 0.00 / 0.44 dB.

## 9. CPU

Per sounding voice on the host (x86, -O3), 12 voices rendered directly (`percussion_realtime_safe_and_cpu`):
doum 0.08 %, tek 0.12 %, riq tak 0.15 %, daf doum 0.16 %, roll 0.13 %, sagat 0.07 % of one core;
0.8-1.8x the cost of the synthesised kick. Instruction counts (callgrind) against v0.1.12: doum 223
vs 260 instructions per sample, sagat 245 vs 327, daf doum 470 vs 337 (18 jingle resonators). The
mode bank is vectorised; dead high modes are dropped. No allocation in the audio callback with every
stroke, rolls and shakes held and released (tested). Phone numbers were not measured.

## 10. Sources, and how sure each number is

| What | Source | Certainty |
|---|---|---|
| Darbuka partials 144, 300, 470, 728/757, 1079, 1204, 1398, 1690 Hz, decays, centroids | measured from VCSL Darbuka (CC0), this round | measured; one instrument, one player |
| (m, n) labels of the darbuka partials, the 2150 Hz mode | my assignment | **uncertain** |
| Ideal-membrane ratios, Bessel weighting | Fletcher & Rossing, *The Physics of Musical Instruments* (2nd ed., 1998), ch. 3 and 18; Abramowitz & Stegun 9.5 | textbook; real heads deviate (air loading, the goblet), which is why the darbuka uses measured partials |
| Frame-drum mode ratios 1, 1.71, 2.35, 2.95, 3.28, 4.06, 4.23, 5.83 | measured from the VCSL small frame drum | measured; used for riq, daf, bendir, mazhar, katem: **uncertain** for those |
| Fundamentals: riq 190, daf 66, bendir 86, mazhar 78, katem 58, tabl 55/79 Hz, doholla 92 Hz | my estimates from typical sizes | **uncertain** |
| Pitch drop magnitudes | darbuka from VCSL (145 -> 143.5 Hz); frame drums my choice (the VCSL large frame drum drops 100 -> 82 Hz in 350 ms, which may include beating) | **uncertain** beyond the darbuka |
| Contact times | typical hand/mallet contact (ms range) as in Fletcher & Rossing's treatment of struck instruments | order of magnitude |
| Jingle model | Cook 1997 (PhISEM idea); tambourine cluster 6.3-6.6 kHz from VCSL Tambourine 2 | the riq's zils are not recorded: **uncertain** |
| Sagat partials | VCSL finger cymbals | measured; left pair +1.7 % is my assumption |
| What a katem is | the brief describes a deep frame drum without jingles with a low long doum; I found no source to check this against, so the model follows the brief | **uncertain** |
| Hand differences (x0.78 level, x1.3 contact, 160 ms alternation threshold) | my choice | **uncertain**, measurable but not checked against players |

## 11. Honest weaknesses

- **No licensed recordings for the daf, katem or tabl.** These are physically informed models calibrated
  by proxy (the VCSL frame drums), not against their own sound. The riq, bendir and mazhar models are
  fitted to recordings cut from played rhythms (one take for the bendir).
- **The pop stroke** is still 13.8 dB from its recording in band profile; its choked air pocket is not
  modelled.
- The residual layer was fitted to recordings that include their room, so part of the synthesised
  "ring" is room; in a preset with reverb the room is counted twice (the samples have the same issue).
- The roll's swell follows elapsed time, not the note's length (the engine does not look ahead to the
  note-off); a 1 s roll is detected as 18 strokes by the onset detector (24 are played: the residual
  masks some onsets).
- Hand logic exists only for synthesised strokes; the sampled darbuka's left and right hands come from
  the pack's own ka/tek recordings and round robins (another worker's sampler round).
- The doum's centroid sits inside the recordings' range; the tek and ka ring 10-25 ms longer to -20 dB
  than the recordings, the slap 15-20 ms shorter, and the slap and pop are darker than theirs.
- Level trims are tied to the current pack: if the pack is re-levelled, `percussion_levels_match_the_recordings`
  fails and the trims must be measured again (render 8 hits at velocity 0.9, compare RMS over 300 ms
  with the pack's, adjust `kLevelTrim`).
- All CPU numbers are host numbers.
- Nothing here was listened to.

## 11b. Drum kits that sound like themselves (round 5)

Before round 5 a drum kit preset with a sample pack (`drums.acoustic`, `drums.tight`, `drums.rock`,
`drums.oriental`, `klezmer.drums`) played the one recorded kit (MuldjordKit) and its K1 (kit) and K4 (tone)
were ignored, so 156 of the 272 rhythms and most named styles came out on the same drums; only K2 (tune) and
a shortening K3 (decay) reached the recording. Now (`Instrument.cpp`, `kitColour`) the kit pieces (GM notes
below 60; hand percussion keeps its recordings as they are) take the kit's character:

| kit (K1) | kick | snare | toms | hats / cymbals |
|---|---|---|---|---|
| acoustic | the recording | the recording | the recording | the recording |
| rock | -1.5 st, hit harder (+18 velocity), the rock kit's synthesised kick (drive) under it at 60 % | -2 st, harder, synthesised body at 45 % | -2.5 st, body at 40 % | darker |
| wedding | +1 st, brighter, short (0.35 s), the wedding kit's clicky kick under it at 55 % | +2.5 st, bright, tight (0.25 s) | +2 st, short | bright hats; the crash is the kit's synthesised splash |
| oriental | -3 st, dark, softer layers, body at 45 % | -2.5 st, dark | -2 st, dark | dark |

K4 (tone) tilts every recorded kit piece brighter or darker (`drums.tight`: K4 0.85, bright). The jazz kit
(synthesised) plays brushes: the snare is a brush tap (no stick click, the wires' spray) and snare 2 (note
40) a brush sweep (a slow swish); `jazz.swing` sweeps once per half bar, `latin.bossa` and
`hasidic.slow_nigun` play on it. No new recording was added: the brushes are synthesised (no brush
recording was searched for or licence-checked in this round).

Measured (`StyleDistinctnessTest.everyKitSoundsLikeItself`): one groove on every kit the styles use, the mean
spectrum compared; the closest pair must differ by at least 1.5 dB RMS over 24 bands. See
docs/STYLE_SIMILARITY.md for the styles themselves.

## 12. Files

- `app/src/main/cpp/engine/Drums.h`, `Drums.cpp`: the models, hands, rolls, shakes, trims.
- `app/src/main/cpp/engine/Instrument.h`, `Instrument.cpp`: hand choice per instrument family, note-off
  to drum voices (rolls), drum clock.
- `rhythm/Rhythm.kt` (Dn: KATEM_DOUM 114, KATEM_TAK 115, RIQ_TIK 116, RIQ_SHAKE 117, names in English
  and Hebrew, roles), `instruments/DrumKits.kt` (oriental rows), `instruments/Presets.kt`
  (`perc.katem`), `instruments/PresetLevels.kt`, `ui/instruments/Drums.kt` (katem on the frame-drum
  stage, riq tik and shake pads), `res/values*/strings_play.xml` (`play_tik`).
- `engine-tests/percussion_tests.inc`: the measurements above as tests.
- `scripts/percussion/`: `vcsl_profiles.py`, `calibrate.cpp`, `perc_render.cpp`, `grooves.py`,
  `render_ab.sh`.
- `docs/audio/percussion/`: the A/B recordings.
