# Arabic percussion: synthesised strokes, hands, rolls (round 4)

The percussion pack (`percussion.nsp`, VCSL, CC0) has recordings of the darbuka's doum, tek, ka, slap
and pop, two frame drums, a tambourine and finger cymbals. A kit that has the pack plays those
recordings; every other stroke is synthesised by `app/src/main/cpp/engine/Drums.cpp`. This round
rebuilt that synthesis for the Arabic instruments, gave strokes hands, made rolls and shakes last as
long as their note, and matched the synthesised strokes to the recorded ones in level and spectrum.
No listening was possible: everything below is measured, and the measurements are engine tests
(`engine-tests/percussion_tests.inc`).

## 1. What plays what

| Instrument (preset) | Strokes (drum notes) | Recorded (where the preset has the pack) | Synthesised |
|---|---|---|---|
| Darbuka (`perc.darbuka`, clay, pack) | doum 84, tek 85, ka 86, slap 87, pop 108, roll 107 | 84-87, 108 | roll 107 |
| Egyptian darbuka (`perc.darbuka.egyptian`, aluminium) | same | none | all |
| Doholla (`perc.doholla`) | 111, 84, 86 | none | all |
| Riq (`perc.riq`, pack) | doum 96, tak 97, jingles 88, **tik 116**, **shake 117** | 88 (tambourine) | 96, 97, 116, 117 |
| Daf (`perc.daf`) | doum 98, tak 99, ring shake 100 | none | all |
| Bendir (`perc.bendir`) | doum 101, tak 102 | none | all |
| Mazhar (`perc.mazhar`) | doum 103, jingles 104 | none | all |
| **Katem (`perc.katem`, new)** | **doum 114, tak 115** | none | all |
| Tabl baladi (`perc.tabl`) | doum 112, tak 113 | none | all |
| Sagat (`perc.sagat`, pack) | open 105, closed 106 | 105, 106 | none in this preset |
| Tof (`perc.tof`, pack) | 89, 90 | 89, 90 | none in this preset |
| Oriental ensemble kit (`drums.oriental`, pack) | all of the above | 84-90, 105, 106, 108, 111 | the rest |
| World kit (`drums.world`) | darbuka, riq, frame drums ... | none | all |

So the riq's skin, the daf, bendir, mazhar, katem, tabl, the doholla, the Egyptian darbuka and every
roll are synthesised in every preset. There are **no recordings with a verified licence** for them in
the pack today; the synthesis below is what plays.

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

Strokes without a recording were calibrated by proxy, and that is weaker: katem and the frame drums'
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
first 300 ms at velocity 0.9 equals the recorded stroke of the same key in the pack, and strokes the
pack lacks sit with their family: doums at the recorded doum's level, taks at the recorded tek's
(`percussion_levels_match_the_recordings`: all 11 recorded keys within 0.1 dB; at velocities 0.3-1.0
the darbuka doum, tek and ka stay within 2.5 dB of the recordings). Before this round a synthesised doum was
9 dB louder than the recorded one. The percussion presets' gains were re-measured with
`PresetLevelTest` (they now sit between +3.2 and +12 dB, like the sampled presets, instead of -4.5 to
+9.8 dB).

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

- **No licensed recordings for the riq's skin, daf, bendir, mazhar, katem, tabl or doholla.** These are
  physically informed models calibrated by proxy (the VCSL frame drums), not against their own sound.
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
  fails and the trims must be measured again (the trim script is the loop in this document's method:
  render at velocity 0.9, compare RMS over 300 ms, adjust).
- All CPU numbers are host numbers.
- Nothing here was listened to.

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
