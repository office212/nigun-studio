# The takht, the iqa'at and the forms

How the app accompanies Arabic music: the band is a takht, not a pop band with a darbuka. This file
says what each part does, how each maqam family is accompanied, what is measured, and what is
uncertain (with the source used). Code: `arranger/Takht.kt`, `arranger/TakhtStyles.kt`,
`arranger/TakhtMaqam.kt`, `arranger/TaqsimFollower.kt`, `arranger/StyleVary.kt`,
`rhythm/Ornaments.kt`, `rhythm/RhythmLayers.kt`, `composer/Forms.kt`, `ui/wizard/FormBuilder.kt`,
`ui/perform/ModulationSheet.kt`, engine `app/src/main/cpp/engine/Arranger.*`.

## Iqa'at: skeletons from a source, ornaments in layers

Every core rhythm's variation A is its bare skeleton, checked against the source in
`SkeletonSourcesTest` (the source is also stored on the rhythm and shown with it). On 2026-12-20 the
skeletons of Maqsum, Baladi, Sa'idi, Malfuf, Ayyub, Wahda, Wahda Kabira, Masmudi Kabir, Sama'i
Thaqil, Sama'i Darij, Nawari and Zaffa were compared with the notation images of the MaqamWorld iqa'
pages (maqamworld.com/en/iqaa/&lt;name&gt;.php) and match. Not re-checked against an image: Wahda
w-Nuss, Dawr Hindi, Jurjina, Aqsaq (MaqamWorld's image did not load). Chiftetelli: MaqamWorld writes
the fuller first half D-TT-TT-; the library keeps the 3+3+2 reduction of the Turkish usul tables as
A and plays MaqamWorld's form as B.

Names: **Masmoudi Saghir** is the same rhythm as Baladi (Hossam Ramzy's method uses both names);
it is an alias of `baladi`, not a separate rhythm. **Nawari** is MaqamWorld's 4/4 "used in
Levantine folk music and dabke line dances". The dabke dance types (Shamaliyya, Karradiyya,
Sha'rawiyya, Dal'ona) are dances, not rhythm names; the sources found do not tie each to its own
iqa', so the app names none of them as a rhythm.

New rhythms: `dabke_wedding` (Nawari skeleton under a wedding tabl, with tak pickups and claps) and
`zaffa_wedding` (MaqamWorld's Zaffa under tabl and sagat). The skeletons are sourced; the
orchestration (what the tabl, sagat and claps do) is the app's own arrangement, not from a written
source.

**Ornament layers** (`rhythm/Ornaments.kt`) are derived from the skeleton, so they are exactly
specified: `ka` (a soft ka on every free eighth), `tekka` (tek-ka sixteenths: a soft tek on the
off-sixteenth of every second eighth, a ghost ka on the others), `roll` (a darbuka roll on the last
eighth of the cycle), `riq` (riq jingles: eighths accented, sixteenths ghosted), `sagat` (closed on
the beats, softer on the off-eighths), `claps` (hand claps on the backbeats). A darbuka stroke of a
layer is added only where the darbuka is free on that step, so a layer never moves a skeleton
stroke and switching it off gives back exactly the bare part (`OrnamentLayersTest` checks this
stroke by stroke for 18 rhythms). Each layer has a default per variation (usually ka on B-D, tek-ka
and riq on C-D, roll on D; A is always clean). The player switches layers on the rhythm screen
(`OrnamentLayerRow`, tags `layer.<rhythm>.<layer>`) or through `ArrangerControllerImpl.setLayer`;
the step sequencer (preview and apply) and the band (`StyleLibrary.current`, rebuilt and swapped
without stopping) both play the switches, which are stored in the prefs.

## Every style lives bar to bar (all styles)

- **Alternates**: each Main A-D is written four times (`StyleVary.kt`). The engine lets every part
  pick its own alternate each cycle (deterministic, never the same one twice in a row), so the
  parts recombine and the band does not loop one block. Drums: the groove, then a lead-in pickup on
  the last eighth of the block in the rhythm family's own language (tek-ka for a darbuka, a snare
  drag for a kit, a slap ending), with the player's ornaments on B and up. Bass: approach notes
  into the next bar, a passing note between low strokes, octave answers. Chords: a pushed last
  stroke, an inversion change. Phrases: shifted by an eighth, a neighbour-note turn.
- **Human feel** (engine, `BandStyle.feel`, per part `StylePart.lagMs`): every note a little behind
  the grid, never ahead (drums 2 ms, bass 5, chords 7, pad 9, phrases 6 by default; a jitter of
  3-6 ms around it, clamped to 0..25 ms), velocities varied by 6-8 %. Deterministic per note
  position, so offline arranging (the guided song) and live playing give the same notes.
- **Measured** (`BandLifeTest`, 32 bars of every named style at Main A and C, feel off for the
  content): no style has two consecutive bars identical in all parts; mean repeat rate (share of
  bars that are an exact copy of an earlier bar) 0.31, worst 0.68 (jazz swing at A; the test fails above 0.45). Timing (feel
  on, 16 bars of every style): every note 0..25 ms behind its grid position, each part with its own
  mean lag and a non-zero spread (e.g. darbuka 2.1 +- 1.5 ms, bass 5.2 +- 1.6, oud 7.3 +- 2.9).
  Engine tests: `arranger_alternates_vary_each_part_independently`,
  `arranger_humanised_timing_within_limits`.

## The takht's parts

Written from the maqam's knowledge (MaqamInfo: ghammaz, emphasis degrees, phrases, modulations,
accompaniment type), on C; the engine moves everything to the maqam's tonic and snaps it into the
maqam with its quarter tones (no chord following).

| Part | What it does |
|---|---|
| Qanun | holds the melody: the maqam's characteristic phrases (heterophony), answering at A, every bar at B, octave doublings at C, a tremolo on an emphasised degree then a run at D. Never a chord. |
| Oud | ornaments: a lower-neighbour / upper-neighbour turn into the tonic, ghammaz or an emphasised degree on the tek strokes; one string at a time. |
| Violins | in unison, never triads: the ghammaz then the tonic held (B), the phrase's long notes (C), the phrase itself (D). |
| Cello / bass | the tonic on the first doum, the ghammaz and the emphasised degrees on the others, a scale step into the next bar. Only anchors that make no triad with the drone go to the bass. |
| Drone | tonic and ghammaz held (drone and melodic families); two notes at most for the light-chords families. |
| Percussion | the iqa' with its ornament layers (riq shakes included) leads. |

## Per family: how the accompaniment avoids Western harmony

The type comes from `MaqamInfo.accompaniment` (the built-in table in `TakhtMaqam.kt` until the
maqam content has the maqam).

- **Drone families** (Sikah, Huzam, Saba, Hijaz, Hijaz Kar): no harmony at all. Drone on tonic +
  ghammaz, the bass only on tonic and ghammaz (Sikah's emphasised B half-flat would stack thirds
  with E half-flat and G, so it goes to the melody lines), qanun/violins/oud melodic.
  Measured: 0 triads in the accompaniment (bass + drone) for every drone-family takht.
- **Melodic families** (Bayati, Kurd, Nikriz, Nawa Athar, Suznak): lines, no chords. Drone on tonic
  + ghammaz every other bar, the bass on tonic / ghammaz / the emphasised degrees that make no triad.
  Measured: 0 triads in the accompaniment.
- **Light-chords families** (Rast, Nahawand, Ajam, Jiharkah): dyads may sound: tonic-fifth, and the
  jins' third with the fifth on alternate bars, never more than two voices in one part. The bass with
  the dyad can make a triad here (measured: 19-170 of the onsets, by design for these families).
- Every family: no part ever sounds more than two pitch classes at once (measured on all takht,
  wedding and modern styles, Main A-D, 16 bars each). Triads that appear only when a melody line
  passes over the drone are counted and reported, not forbidden: that is heterophony, not chords.
- Bass (measured, `TakhtTest`): 100 % of the bass notes in the maqam, 82-96 % on tonic / ghammaz /
  emphasis, every bass note on a downbeat on an anchor (the dabke bands start on the doum after
  the downbeat tek, so they have none there).

## Styles and scenes

Library: `takht.classic` (maqsum, Bayati), `takht.samai` (sama'i thaqil, Rast), `takht.muwashshah`
(dawr hindi, Hijaz), `takht.longa` (malfuf, Nahawand), `takht.wahda` (wahda, Saba),
`takht.sikah` (baladi, Sikah), `wedding.dabke` (tabl and reed, Bayati), `wedding.levant` (tabl,
claps, mizmar, keyboard dyads, violins, Rast), `wedding.zaffa` (tabl, sagat, mizmar, trumpet, Rast),
`mizrahi.synth_maqam` (modern Mizrahi: synth lead in the maqam's quarter tones, synth drone),
`taqsim.bayati`, `taqsim.rast`. Any of them for another maqam: `"<id>@<maqam id>"`, the taqsim band:
`"taqsim.<maqam id>"` (built on demand).

The presets are stand-ins where the app has no dedicated instrument: the dabke's reed uses the
`mizmar` preset (a mijwiz is a double clarinet; the app has no mijwiz sound).

Scenes (Play screen, one tap): Classical takht, Oud taqsim, Qanun taqsim, Levantine wedding, Dabke,
Sama'i, Muwashshah, Modern Mizrahi (synth, quarter tones). Maqam scenes put the whole keyboard on the
melody; the band sits on the maqam's tonic by itself.

## Free taqsim

`PerformController.startTaqsim()` (also from the taqsim scenes): the band in free time (no clock, no
drums), a cello on the tonic and a drone of tonic + ghammaz. `TaqsimFollower` weighs your notes by
how long you dwell on them (last 6 s, at most 2.5 s per note): more than 60 % of the time on the
ghammaz and above (measured from the tonic you actually play) moves the drone to the ghammaz, below
35 % brings it back; a tonic held 1.2 s (a qafla) brings it home at once. Measured through the app
(`TakhtPlayTest`): the drone moves to G after a passage on the upper jins of Bayati, the band's
audio then has G strongest, and it returns to D on the qafla.

## Modulation while playing

`PerformController.modulate(maqamId)`: the new maqam's tonic is placed by its conventional tonic
relative to the current one (Rast C -> Bayati D, Hijaz D -> Bayati D, Rast C -> Sikah E half-flat)
[uncertain: some modulations sit elsewhere, e.g. Nahawand on G inside Rast]. The band takes the new
scale, the new tuning and (for maqam bands) the new tonic on its next bar line (engine
`ARR_MODULATE`, the audio slice is cut exactly at the bar); the project's key, maqam and tuning
follow when the band reports it; maqam bands are swapped for the same band in the new maqam (the
bass and drone on its own tonic and ghammaz) without stopping. In free time it lands at once and the
drone is struck again in the new tuning. The sheet (`ModulationSheet`) offers the maqam's usual
modulations (MaqamInfo.modulations) and, once you have moved, the return home first.

Measured: engine `arranger_modulation_audio_pitch_at_the_bar` (E-flat 311.127 Hz before the bar, E
half-flat 320.244 Hz after, both within 0.01 cent), `arranger_modulation_lands_on_the_bar_without_stopping`
(every drum hit on its frame across the bar); through the app (`TakhtPlayTest`): Hijaz -> Bayati
with the takht playing, the band never stops, no 20 ms window around the bar line is silent (min
rms 0.039), the player's E measures 329.4 Hz before the bar and 320.2 Hz after it (-50.5 cents).

### Round 6: a transition, not a switch

A modulation from the Play screen (the sheet, the chord pad's modulation buttons) now plays a bridge
(`ModulationBridge`, engine `startTransition`): the pivot is a note both maqamat share at the same
pitch (the new tonic first, then its ghammaz, then the old tonic); before the bar line the band's
first phrase part (qanun, oud, keyboard) plays only the pivot and a shared neighbour, so every note is
in tune in both maqamat; the drums play the fill's last two beats into the bar line; on the bar line
the new tuning starts and the bridge walks to the new tonic and outlines the new jins (tonic, 2nd,
3rd, 2nd, tonic held), so the new quarter tone is heard at once; the cello takes the pivot, then the
new tonic. A modulation asked for in the last beat of a bar lands on the bar after (the bridge needs
room). The drone is struck again on the new tonic on the bar line (a step, not a continuous glide:
the band's slots have no per-part pitch bend).

Measured (`BandBreathesDemoTest.bridgeNotesInTheNewTuning`, Hijaz -> Bayati on D in the muwashshah,
everything muted but the qanun): pivot D +0.0 c before the bar line; after it E half-flat +0.5 c /
+0.5 c and F +0.0 c from the project's Bayati tuning (E -49.3 c, F -5.9 c); the bridge spans 2 beats
before the bar line and 4 after (3.5 s at 104 BPM); the qanun alone is never silent through it (min
20 ms rms 0.0013). Engine `arranger_modulation_bridge_pivot_then_new_jins`: C G C before, C D E D C
after on the 16th grid from the bar line, no silent 16th from the press to two beats after.

## The band listens (round 6)

The Play screen's own instrument (slot 55) reaches the band inside the engine (`Renderer::handleLive`
-> `Arranger::playerNote`; offline `CMD_PLAYER`). Setting: *The band follows me* (More drawer, on by
default, `Prefs.bandFollows`, `CMD_FOLLOW`).

- **Energy.** Velocity and density of the last 8 beats, smoothed over a bar and limited to 0.15 a bar,
  0.5 = neutral (a player who plays nothing leaves the band exactly as written: `BandListensTest`
  checks bars 0-3 are identical). The band's velocities x0.75..x1.25, ghost strokes and the band's
  own phrases thinned below 0.4, the main stepped up through a fill above 0.68 / 0.84 and down below
  0.26 (hysteresis, at most once in two bars, in the second half of a bar). Measured (Hasidic wedding,
  offline): quiet half notes -> band gain x0.77, notes x0.68; eighths -> x1.12, band weight x1.47;
  sixteenths -> x1.25, notes x1.31 (a busier main); silent again -> x1.00 in 5 bars; the largest
  bar-to-bar change of the gain 0.078.
- **Answers.** A phrase (3+ notes over a beat or more) followed by half a beat of rest: the drums play
  their fill's last beats from the next eighth (to the bar line when it is within two beats; a 32nd
  roll on the fill's highest sound where the fill is sparser than the groove). Measured from the last
  note-off: 217 ms (Hasidic wedding), 246 ms (Levantine wedding), 313 ms (Mizrahi Rast, pop), 417 ms
  (classical takht at 96 BPM). At most one answer a bar.
- **Runs.** 4+ notes within a beat: the band's own phrase parts rest, chords x0.75, pad x0.85, for a
  beat after the run (16 phrase notes -> 0 during a two-bar run, Mizrahi Rast).
- **The takht listens**: the qanun (`Listen.FOLLOW`) plays the player's notes a 48th behind
  (heterophony; its own phrases rest while the player plays), the oud (`ORNAMENT`) turns around a note
  held a beat (upper step, the note, lower step, the note), the violins (`ANSWER`) echo the phrase's
  last four notes in the rest after it.
- **Bars**: every part picks its alternate per bar (not per cycle); the fourth alternate of a darbuka
  groove with a riq plays call and response (the darbuka's tek-ka run with the riq silent, then the
  riq's jingles with the darbuka on its doums).
- **Endings** by family (`EndingKind`): STOP (dance bands: in tempo, a 32nd roll into one short unison
  stroke), HELD (8 % ritardando), BROAD (slow songs, 18 %), CLASSICAL (the takht: 30 %, the lead's
  cadence); maqam bands land on the maqam's tonic whatever drone is held (qafla). `BandListensTest`
  presses Ending on three beats of a bar for every clocked style: it starts on the next bar line, the
  final bass on the tonic, a ritardando stretches it where the family has one.

Demos (`BandBreathesDemoTest.demos`, the whole app, scripted melody): `docs/audio/r6/hasidic-wedding.mp3`,
`dabke.mp3`, `takht.mp3` (the takht modulates Bayati -> Saba and back, its qafla at the end).

## The accompanist that listens (round 6)

*Listen* on the Play screen (a chip in the control strip, on by default; More: *Listen to me*, *Start
by itself* (off by default), *The qanun answers my taqsim* (on)). While no band plays,
`Accompanist` feeds `Listener` every melody note (pitch class plus its cents from the project's
tuning, so E half-flat from the quarter-tone button or the 24-tone keyboard is heard as such; chord-zone
keys are ignored) and, off the UI thread, estimates:

- **maqam / scale and tonic**: the hum-to-song matcher (`ScaleDetector.rank`, 15 candidates x 12 roots in
  cents) on the last 40 notes up to the last phrase end; played notes are exact, so its sung-pitch prior is
  softened (prior^0.2); phrase finals (+0.10 x their share on the root) and the opening note (+0.03) weigh
  for the tonic. Same notes under two names go by the instrument (oud/qanun/ney... -> Hijaz, Nahawand;
  otherwise the scale's own family: Ahava Rabbah, harmonic minor). Hysteresis: a first answer must win
  twice; a different one twice with the second at a phrase end (once if its confidence is >= 0.9).
- **pulse**: `TempoTracker.estimate` on the onsets, phase refined on the beat, the bar's "one" where accented,
  long and phrase-opening notes fall (4/4 assumed). *Clocked* = confidence >= 0.30 and onsets within 0.10
  of a sixteenth on average; free time (a taqsim) = confidence < 0.20 or > 0.14 sixteenths off.
- **phrases**: a rest after every key is up (0.9 beat, 280-700 ms; 450 ms in free time) or a long note
  (1.75 beats; 1.2 s free).

**Card / auto start**: after 4 bars with two phrase ends and a stable key (or 8 bars), "Sounds like Bayati
on D, 96 BPM - Start Classical takht"; the style from `HumSong.defaultStyle` (quarter-tone maqam -> takht
family, Western/shtayger -> Hasidic family, by tempo). On Start the key/maqam is applied as soon as no held
note would be retuned, the style and tempo are loaded, and `CMD_START` goes out on the predicted bar line
(within half a frame). While it plays the accompanist follows: tempo drift (local grid fit +-8 %, two bars
agreeing by >= 1.5 BPM), a new stable maqam at a phrase end (`modulate(id, heardRoot)` with the bridge;
maqam bands), chords under the melody for chord-following bands (triads of the scale on beats 1 and 3,
the note on the beat first, I/V/IV preferred; stops when the player touches a chord button), and when the
player rests two bars after ending on the tonic, the band plays its ending.

**Taqsim companion**: free time -> card "A taqsim in Saba on D - Drone and qanun" -> `startTaqsim()` on the
detected maqam and tonic (the drone follows with `TaqsimFollower`). In any free taqsim (also from a scene)
each phrase (3+ notes) ending in a 450 ms rest is answered on band slot 63 by a qanun (an oud if the player
plays the qanun): `TaqsimAnswer` echo / turn / qafla made from the phrase's last notes, ending on its last
note or the tonic with a tremolo. A player note stops it: note-offs and a fade of the slot (the engine's
21 ms fader smoothing).

Measured (`ListenerPlayTest`, whole app, scripted player with 6 ms jitter, 60 Hz tick, 5 ms audio blocks;
nothing set up beforehand):

| case | heard | tempo | card after | band start vs player's bar line |
|---|---|---|---|---|
| Bayati on D 96, E half-flat by button | Bayati D | 96.0 | 6 bars | 0 ms (prediction -0.2 ms) |
| Hijaz on D 120, oud | Hijaz D | 120.0 | 8 bars | 0 ms (prediction -6.2 ms) |
| Major tune in F 140, piano | Major F | 139.5 | 8 bars | +22 ms (prediction +27 ms) |
| Rast on C 100, 24-tone keyboard | Rast C | 100.0 | 8 bars | 0 ms (prediction -1.2 ms) |
| Saba on D, free taqsim | Saba D, free | - | after 4 phrases | taqsim; drone on D |

Band beats stay within 5-22 ms of the player's for 12 beats. Taqsim answers start 450-460 ms after the
phrase's last note-off; the qanun is 37-42 dB down 30 ms into a player note and > 90 dB down 100 ms in.
`ListenerMatrixTest` (synthetic generated phrases, 10 scales x 3 tonics x 3 tempi): 90/90 maqam+tonic,
90/90 tempo within 3 %. `ListenUiTest`: the same through touches on the Play screen (screenshots in
docs/screenshots/listen/). Demos: `docs/audio/r6/listener-starts-band.mp3`, `taqsim-with-companion.mp3`.

Not done / weak: 4/4 only (no 3/4 or 10/8 detection); the card needs 6-8 bars on these melodies; a
melody whose first phrases end off the tonic can be heard on the wrong tonic until later phrases correct it
(then a running maqam band modulates); the answers are not recorded into a take; the band's phase is not
corrected after the start (only its tempo follows).

## Forms (composition assistant, guided song)

`composer/Forms.kt`, chosen in the guided song's first step ("Form") for the oriental group. All are
starting points to edit; the certainty of each structure is stored with the form and shown.

- **Taqsim**: opening on the tonic area (ends with a qafla), the ghammaz, the upper jins up to the
  octave, a modulation to one of the maqam's usual modulations (one that the project's single tuning
  can play: every pitch class it uses has the same cents), the return down to the tonic and a held
  qafla. Free rhythm (long notes on anchors, quick runs). In the guided song a drone track follows
  the sections. Path per MaqamWorld's sayr descriptions; the order is the common one, not a rule.
- **Sama'i**: khana 1 - taslim - khana 2 - taslim - khana 3 (rises and modulates) - taslim - khana 4
  in 3/4 - taslim, in sama'i thaqil 10/8; the taslim repeats note for note. The fourth khana's meter
  varies between pieces (6/8 or 3/4; here 3/4 over a sama'i darij takht).
- **Longa**: the same khana/taslim plan in fast 2/4, last khana in 3/4 [uncertain: common, not
  universal].
- **Bashraf**: four khanat and the taslim, written in 4/4 bars over the takht on maqsum [uncertain:
  real bashraf use long iqa'at such as muhajjar or fakhit].
- **Muwashshah**: dawr twice, khana (higher, modulating when playable), qafla (the dawr returns), on
  dawr hindi 7/8 (many muwashshahat use other iqa'at).
- **Dulab**: one short phrase, played twice, ending on the tonic.

Measured (`FormsTest`): the taqsim's sections are opening -> ghammaz -> upper -> modulation -> return
for Bayati, Rast, Hijaz, Saba and Sikah, every note in its section's maqam, the ghammaz section ends
on and dwells on the ghammaz, the modulation is to a listed related maqam and ends on its tonic, the
last note is the home tonic held three beats or more; sama'i / longa / bashraf have four khanat
each followed by the identical taslim, every section ends on its tonic, the sama'i's third khana
modulates and its fourth is in 3/4; the muwashshah's qafla repeats the dawr.

## A/B audio

`docs/audio/takht/dabke.mp3` (a whole Levantine wedding dabke in Rast: two-bar intro, Main A-D four
bars each with a fill into each, the ending) and `docs/audio/takht/takht-classic.mp3` (a bashraf in
Bayati over the classical takht, violin melody): the new side, rendered by `TakhtDemoRenderTest`
with the app's engine and exporter (the arrangement is defined in the test). Rendered by that test on its own, both files come out
byte-identical (checked); rendered inside the whole test suite the takht file differs slightly,
because some instruments' noise state carries over from earlier tests in the same process. The old side is added by a later step. Measured in the render: every block of the
dabke sounds (rms 0.082, 0.096, 0.100, 0.110 from A to D) and it ends in silence.

## What is not done or not sure

- The maqam facts used by the takht come from MaqamContent when it has the maqam; until then from
  the small built-in table (14 maqamat): ghammaz and family per MaqamWorld, but the emphasis
  degrees, the phrases and the order of the modulations are this app's reading [uncertain].
- The instruments' sounds (qanun mandals, oud technique, ney breath...) are not part of this work.
- Modulations to a maqam whose tuning differs on a pitch class the project uses work live (the band
  retunes at the bar) but a composed piece keeps one tuning per project, so the form generators only
  modulate where the tuning agrees.
