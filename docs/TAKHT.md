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

## Forms (composition assistant, guided song, Compose screen)

`composer/Forms.kt` (Arabic forms), `composer/Nigunim.kt` (freylekhs, slow nigun), `composer/Melody.kt`
(the shared craft), `composer/Continuation.kt` ("continue my phrase"). Chosen in the guided song's
first step ("Form") for the oriental group, and (round 6) on the Compose screen's "traditional form"
panel (`ui/screens/ComposeTradition.kt`): form, maqam or shtayger, tonic, tempo, length, the
taqsim's modulations (1 or 2), band on/off, and the seed with "another one". The panel shows the plan
(sections, meters, bars or seconds, maqamat) computed from the same seed before it is written; "write
it as a new song" makes a NEW project (the open one is saved and left alone) and opens it in the
studio. All are starting points to edit; the certainty of each structure is stored with the form and
shown on the panel in Hebrew and English.

The craft every form shares (round 6, `Melody.kt`): degrees are written in the maqam's descending
form when the line goes down into them (Rast's B-flat only on the way down, a repeated degree keeps
its form); ornaments stay in the maqam (grace notes from the degree above, mordents, slides played
legato: each note held into the next); phrases end on a goal and breathe (a rest); motifs are
developed (repeated with a variation, moved a step as a sequence, once or twice) rather than replaced.

- **Taqsim**: opening in the lower jins closing on the tonic, the ghammaz (reached, left for an
  emphasis below, reached again and held), the upper jins up to the octave (the climax), one or two
  modulations to the maqam's usual modulations that the project's single tuning can play (every
  pitch class they use has the same cents), each entered on a pivot note both maqamat share at the
  same pitch (ModulationBridge's rule: the new tonic, its ghammaz, the old tonic, in that order), and
  the return through a pivot to the opening motif and the maqam's own cadence phrase slowing into
  the tonic, held (the qafla). Free rhythm: every length pushed 0.88-1.12x off the beat, runs
  accelerate, goals held; 60 BPM so a beat is a second. A drone track follows the sections. Path
  per MaqamWorld's sayr descriptions; the order is the common one, not a rule.
- **Sama'i**: four khanat, each followed by the taslim (written once, repeated note for note), in
  sama'i thaqil 10/8 grouped 3+2+2+3; khana 1 in the lower jins, khana 2 modulates, khana 3 in the
  upper register closing on the upper tonic, khana 4 in 3/4 (eight bars) over a sama'i darij takht.
  Source: Wikipedia "Saz semai": "The teslim and the first three hane are usually in rhythm structure
  10/8"; the fourth hane's meter is "commonly 6/4, 3/4, or 6/8". The plan of khanat 2 and 3 is the
  common one [uncertain: not a rule].
- **Longa**: the same plan in fast 2/4 with sixteenth-note runs (eight-bar khanat and taslim), the
  last khana in 3/4. Source: Wikipedia "Longa (Middle Eastern music)": "It generally uses an iqa'
  equivalent to 2/4", "The last khana is generally in 3/4" ("generally": not every longa).
- **Bashraf**: four khanat and the taslim, written in 4/4 bars over the takht on maqsum [uncertain:
  real bashraf use long iqa'at such as muhajjar or fakhit].
- **Muwashshah**: dawr twice, khana (higher, modulating when playable), qafla (the dawr returns), on
  dawr hindi 7/8 (many muwashshahat use other iqa'at). Unchanged in round 6.
- **Dulab**: one short phrase, played twice, ending on the tonic. Unchanged in round 6.
- **Freylekhs** (round 6): 2/4, A A B B C C (short: A A B B; long: + A A), each section two four-bar
  phrases (statement, sequence, variation, cadence: a half cadence then the tonic), repeated note for
  note; klezmer bar rhythms (eighth + two sixteenths, the bulgar's 3+3+2, running sixteenths); B
  higher than A, C on descending sequences; grace notes from above on some long notes. The band
  (hasidic.freylekhs) gets one chord a bar from the mode's own major/minor triads (Ahava Rabbah on
  D: D, G minor, E-flat; Mi Sheberach: D minor, E). Sources: Wikipedia "Freylekhs": the freylekhs in
  2/4, freygish/Ahava Rabbah "a flat second but also a permanent raised third", Mi Sheberakh "a
  minor mode which has a raised fourth". The A/B/C plan in 4- and 8-bar phrases is the common shape
  of klezmer dance tunes [uncertain: not stated as a rule by a source here].
- **Slow nigun** (round 6): 3/4, A (two four-bar phrases, a breath after each), A' (varied), B (higher,
  rising to the climax, the highest note of the piece), A again note for note, the last note held;
  "ya-ba-BAM" pick-ups (two short notes into a held one). Band hasidic.slow_nigun with the mode's
  chords. Source for the vocables: Wikipedia "Nigun" ("bim-bim-bam", "lai-lai-lai"); the 3/4 meter
  and the A A' B A plan are this app's reading of a common multi-part nigun [uncertain]; many
  nigunim are in free rhythm.

**Continue my phrase** (round 6, piano roll: functions menu, `ui/screens/ContinuePhrase.kt`): the
selected notes (or the whole clip) are continued for 1, 2 or 4 bars, ending on the tonic or the
ghammaz (the fifth for a scale that is not a maqam), three options at a time with their seeds,
"three more", listen, insert. The model: a second-order n-gram over scale-degree steps (back-off to
first order and to the step counts) trained on the player's phrase (counted three times) plus the
maqam's phrases and the shared neighbour-turn contours (and klezmer turns for the shtaygers); the
rhythm is the phrase's own onsets cycled with merges/splits; cadence planning walks to the goal by
step when the notes left are as few as the steps to it; the first new note is the same degree or a
step or two from the phrase's last note. Inserted as a new track (same instrument and sound) in a
clip on the bar where the continuation starts: one undoable edit.

Measured (`FormsTest`, `TraditionComposerTest`; numbers printed by the tests):
- Taqsim over 7 maqamat x 4 seeds, two modulations: path in order, every note in its section's
  maqam, the regions climb (opening < ghammaz < upper by mean pitch), every modulation and the return
  entered on a note of the previous maqam in tune in both, the qafla on the tonic held, breath
  (rests / length) 0.09-0.10, 15 phrases of at least 4 different lengths, developed motifs (share of
  4-note step patterns heard more than once) 0.65-0.84, novelty (distinct / all) 0.39-0.51; 314 grace
  notes / mordents and 201 legato joins over the 28 pieces. Rast over 6 seeds: every B-flat reached
  from above, every B half-flat from below, never the two back to back.
- Sama'i (Bayati) and longa (Nahawand): sections, meters and bar counts exact (khana 10/8 x4 bars
  three times, khana 3/4 x8, taslim 10/8 x4; longa 2/4 x8, last khana 3/4 x8, taslim 2/4 x8), every
  bar has a downbeat note, every note on the sixteenth grid and in its section's maqam, every section
  ends on its tonic, the taslim identical each time, four different khanat, khana 2 modulates, khana
  3 the highest; phrases exactly four bars; the longa runs in sixteenths far more than the sama'i.
- Freylekhs (Ahava Rabbah, Mi Sheberach; 3 seeds): A A B B C C, sections of 8 bars, 12 phrases of
  exactly 4 bars, repeats note for note, sections end on the tonic, B higher than A, chords are
  triads of the mode with D major among them.
- Slow nigun (5 seeds): A A2 B A, phrases exactly 4 bars, the first part returns note for note, the
  climax only in B, ends on the tonic held, breath 0.08, 6-12 "ya-ba-BAM" figures.
- Continuation (Bayati phrase, 12 seeds x 3 endings): starts within two degrees of the phrase's last
  note, lands on the asked tonic/ghammaz and holds it, every note in the maqam, at least 80% steps,
  deterministic per seed, 24 different melodies of 36 requests; Rast's descending form only on the
  way down; a freygish phrase stays in freygish.

Demos (`ComposerDemoTest`, projects built by the app, rendered by its engine): `docs/audio/r6/`
`composer-taqsim-bayati.mp3`, `composer-samai.mp3`, `composer-longa.mp3`, `composer-freylekhs.mp3`,
`composer-slow-nigun.mp3`, `composer-continue.mp3` (a Bayati phrase twice, each followed by its
continuation inserted by "continue my phrase"). Screenshots: `docs/screenshots/composer/`.

## A/B audio

`docs/audio/takht/dabke.mp3` (a whole Levantine wedding dabke in Rast: two-bar intro, Main A-D four
bars each with a fill into each, the ending) and `docs/audio/takht/takht-classic.mp3` (a bashraf in
Bayati over the classical takht, violin melody): the new side, rendered by `TakhtDemoRenderTest`
with the app's engine and exporter (the arrangement is defined in the test). Rendered by that test on its own, both files come out
byte-identical (checked); rendered inside the whole test suite the takht file differs slightly,
because some instruments' noise state carries over from earlier tests in the same process. The old side is added by a later step. Measured in the render: every block of the
dabke sounds (rms 0.150, 0.148, 0.148, 0.154 from A to D) and it ends in silence. Round 6: both songs are
now built the way the wizard builds them (a new project, opened) and rendered at their own tempo; the
round-5 files had been rendered at the tempo and instruments of the project that happened to be open
(92 BPM: the dabke ran 56.8 s instead of 40.2 s at 132 BPM, the takht 90.7 s instead of 87.0 s at 96).
The test now checks each file's length against the song's tempo.

## What is not done or not sure

- The maqam facts used by the takht come from MaqamContent when it has the maqam; until then from
  the small built-in table (14 maqamat): ghammaz and family per MaqamWorld, but the emphasis
  degrees, the phrases and the order of the modulations are this app's reading [uncertain].
- The instruments' sounds (qanun mandals, oud technique, ney breath...) are not part of this work.
- Modulations to a maqam whose tuning differs on a pitch class the project uses work live (the band
  retunes at the bar) but a composed piece keeps one tuning per project, so the form generators only
  modulate where the tuning agrees.
