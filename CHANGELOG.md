# Changelog

## After round 7: what leaves the phone, and what a backup holds

- **No internet permission in the built app.** Every release up to v0.1.45 had it (INTERNET and ACCESS_NETWORK_STATE),
  although the About screen said otherwise: MediaPipe's hand tracker brings them in to send Google its usage figures.
  Both are now taken out, so the figures have no way out. `PermissionsTest` fails if a library brings one back.
- **Android's own backup is off** (`allowBackup`). Songs are no longer copied to a Google account, so a new phone does
  not get them back by itself: save a "Back up all" file before you change phones. A copy that v0.1.45 or older left
  there does not come back into this version either. If it is all you have, install v0.1.45 first, check that your songs
  are there, then update. (Is this version already on the phone? Save a "Back up all" file before you remove it.)
- **"Back up all" holds the rest too:** saved rhythms, scenes and maqam tunings, favourite styles, ornament switches,
  settings, and the built instruments no song uses. Until now it held the songs, the setlists and the instruments the
  songs use, so make a new file after this update. What belongs to one phone stays out (latency, audio buffer, speaker
  or headphones, live monitoring, the app's language). An import replaces nothing: songs come in as new ones, even those
  that are here already, and of the rest it adds what is missing. Versions from v0.1.29 on can read the new file; they
  take the songs and setlists.
- **A setlist whose songs were changed after the backup** comes in beside the one on the phone, marked "(imported)" if
  its name is taken. Until now it was left out without a word.
- **The project file (`.nigun`) carries the built instruments its song plays.** One made with v0.1.45 or older leaves
  them out: export those songs again. The import now says when an instrument is missing.
- **Import:** setlists imported after the live mode was opened are no longer lost at its next change, a backup without
  songs can be imported, a backup that unpacks to more than 8 GB is no longer refused, and the message says what came in
  and what could not. An instrument a song plays that found no free place (there are 64) stays with that song and goes
  into the next backup too; one that no song plays is then only in the file you imported, so keep that file. "Back up
  all" says when a song, a recording or a saved list could not be read.
- **Ornament switches** changed on the Rhythms screen before the Play screen was opened are kept. Until now they were
  lost.
- **The search no longer crashes** on common words such as "edit", "notes" or "audio" (in Hebrew "תופים", "תווים",
  "עריכה"). The Edit screen was in the results twice under one key.
- **Numbers put right:** 272 rhythms (the app said 270), 12 piano layers (the docs said 8 and 4), about 720 MB of
  unpacked samples (the docs said 103 MB), 70 MB of sample packs (the round 4 entry below said 54 MB).
- A push that changes only the README or the docs no longer builds and publishes a release.

## Round 7: easier to play, kinder to the ear

### Playing ease: fewer steps, bigger keys (docs/PLAYING_EASE.md)
- **Any maqam in 2 taps, from any style, keeping your instrument** (was 3 taps, and it changed the band). The
  maqam button is always on the Play screen. Its sheet holds search, the usual moves with "back to ...", the
  common maqamat, major / minor, the tonic and the tuning school. It says when a maqam has no quarter tones
  (Farahfaza, for example). While the band plays, a change lands on the bar line with 0 ms of silence.
- **The Instruments screen's keyboard chooses a maqam too**, from the same sheet, with the same large half-flat
  marks. The two screens share one scale. Keys pressed there are within 0.1 cent of the table.
- **Portrait keyboard in a maqam: 24 % -> 49 % of the screen**, control rows above it 10 -> 6. Landscape gained
  little (52 -> 55 %): its rows were already at the minimum touch size.
- Tap targets under 48 dp fell from 14-18 to 6-7 per screen. Octave buttons follow the keys in Hebrew, sustain
  can be held on, recent instruments come first, and the hint leaves the keys after the first note.
- Nothing was removed; docs/PLAYING_EASE.md lists where each moved control now lives.

### The instruments' sound

Measured, not listened to (docs/SOUND_R7.md, `SoundQualityR7Test`, A/B at -18 LUFS in docs/audio/r7-ab/).
No new features, no preset removed.
- Recorded instruments with one dynamic (qanun, ney, accordion) and the string sections now sound darker
  when touched softly (centroid ratio soft-to-hard 1.01-1.05 -> 1.19-1.25, as the multi-layer piano and
  violin recordings measure); eight identical notes on a recording are no longer eight identical copies
  (0.2 -> 0.4-0.95 dB between strokes, recorded round robins 1.2-1.4).
- Oud and qanun models: identical strokes jump less in level (oud.turkish 2.7 -> 1.7 dB spread, world.oud
  1.2 -> 0.5), at the same brightness as before (within 0.35 dB at 2-5 kHz).
- Bowed models (kamancheh, rebab, fiddles, Arabic violins): a note no longer starts on its octave (13 of 468 test
  strokes before, 0 now), and identical notes keep their level (kamancheh 2.7 -> 0.5 dB spread).
  The price: the presets that needed a heavier bow are 1.1-1.8 dB brighter at 2-5 kHz.
- Mizrahi organ, Mizrahi lead and the pads were measured and left alone: none stood out from its family.
- Clarinet models: upper mids where the recorded clarinet's are (-15.7 -> -19.9 dB, recording -19.5),
  and a soft breath is darker (every reed model).

## Round 6: an oriental keyboard, a studio and an accompanist that listens

Measured, not listened to; every claim below has a test or a file to hear (docs/audio/r6/). Nothing that
existed was removed: `NothingRemovedTest` checks every preset, style, rhythm, maqam, scale and screen id of
v0.1.19 (202 / 37 / 272 / 30 / 45 / 22, all present; 3 new screens).

### The heart
- **Sound:** oud model refitted, ney 2nd harmonic (tone filter), an 8 ms level glide that clicked fixed,
  violin and kamancheh bodies; scene balance so the melody sits over the dabke band (`SceneBalanceTest`).
  A/B of 56 sounds against v0.1.19 at −18 LUFS in docs/audio/r6-ab/; ranking in docs/SOUND_RANKING.md;
  the new source search (university archives, CompMusic) and why each source was rejected in
  docs/SAMPLE_SOURCES.md §8.
- **Recorded drums answer the touch:** a light tap and a firm strike on the darbuka were 3 dB apart, now
  13.3 dB; every recorded drum 11.7–13.5 dB (`SamplePackTest`, `DrawnInstrumentVelocityTest`).
- **Playing feel:** lock-free note queue to the audio thread, a 1 ms live limiter look-ahead, a glide
  switch, bigger keys by default (landscape ~9.7 mm, portrait 8.7 mm; "More keys" for the old range),
  the keyboard follows the hand, an octave drag strip; the melody fader is audible to its top (+6 dB).
- **A band that breathes:** it hears the player (slot 55): energy follows the playing, fills answer a
  phrase, runs, per-bar alternates, the takht plays heterophony with the melody, four kinds of endings;
  modulations go through a drone bridge (`BandListensTest`, demos hasidic-wedding, dabke, takht).
  The style similarity table is still 0 too-close pairs.

### The crazy part
- **Hum → song:** a hum or a recording becomes notes with quarter tones (YIN/pYIN pitch tracker in the
  engine), tempo and maqam, then a Hasidic or Mizrahi song with a band, editable and exportable
  (`HumToSongTest`, real CC0 hum included; hum-to-song-*.mp3).
- **The accompanist that listens:** detects the maqam/scale, tempo and phrases while you play; starts the
  band; taqsim mode with a drone and a qanun answering at phrase ends (`ListenerMatrixTest`,
  `ListenerPlayTest`; taqsim-with-companion.mp3, listener-starts-band.mp3).
- **Live wedding mode:** one stage screen, 8 registration memories per song, setlists that survive a
  restart and travel in backups, songs one into the next without silence (bridge, fill or ending →
  intro), keep-screen-on, Bluetooth page turner. Measured: a 3-song evening, longest silence 0 ms
  (`WeddingEveningTest`; wedding-evening.mp3).
- **My instruments:** record any sound → a sliced, tuned, layered instrument that plays the whole range
  with quarter tones; up to 64 own instruments (my-instrument.mp3).
- **Tradition-aware composer:** taqsim path (modulation and return), longa and sama'i forms, freylekhs, a
  slow nigun with breaths, "continue my phrase" (composer-*.mp3).
- **Studio:** vocal pitch correction that respects the maqam, harmonies, clip editing (zoom/split/nudge),
  automation lanes, one-tap mastering to a loudness target, WAV / stems / MIDI with quarter tones
  (docs/STUDIO.md; studio-*.mp3).
- **Camera and S Pen:** air-piano readiness diagnostics, early trigger, pen-drawn melodies and curves.

### Product
- **One look:** shared tokens, work panels and toolbars on the studio screens, Arabic maqam names next to
  every maqam name, singular Hebrew throughout, Start/Stop translated (docs/VISUAL_IDENTITY.md).
- **Speed:** startup trace in Settings, project read off the main thread, a baseline profile; 238 first
  notes, none silent (`FirstNoteTest`); docs/PERFORMANCE.md §7–8. Not measured on an S25.
- **Safe projects:** autosave fallback chain, version history (History), crash recovery (.broken kept),
  backup / import of everything (never overwrites), newer project formats refused instead of damaged.

### Test infrastructure and CI
- Compose tests no longer hang when run after certain others in one JVM (a queued snapshot-apply message
  is drained after every test); the harness resets engine slots between tests.
- The CI image moved to Ubuntu 26.04. Its compiler built the pitch tracker so that the Viterbi pass chose
  "unvoiced" for every frame (`PitchTrackerJniTest` measured it there: candidates present, 1 of 2228 frames
  voiced). The offline analysis code (pitch tracker, vocal PSOLA) is now built without -ffast-math and
  never lets a NaN into the path search; on CI 1998 of 2228 frames voiced, as here. The phone's engine is
  built by the NDK's clang, which was not affected.
- `NothingRemovedTest`: every preset, style, rhythm, maqam, scale and screen id of v0.1.19 still exists.
- Install over v0.1.19: the CI APK carries the same release certificate (SHA-256 398d4870…258f) and a
  higher versionCode, and the project file saved on a device by round 5's app opens and saves in this
  version without losing a field (`ProjectSafetyTest`). The emulator could not complete the physical
  install tonight (its system process was killed by Android's watchdog every few minutes under software
  emulation), so that step was not done on Android itself.

## Round 5: quarter tones in the hands, chord buttons, landscape, rhythms that sound like themselves

Measured, not listened to. Nothing that existed was removed (docs/FEATURES.md).

### What was really wrong (found before building)
- **The rhythms sounded alike** because Start and every scene play variation A, and A was the bare
  dum/tek skeleton (every ornament layer was off on A by default); the skeletons of maqsum, saidi,
  baladi and dabke differ by one stroke, every style ended its bar with the same pickup, 88 pairs of
  styles shared the same bass line, and a drum kit with recordings played the same recordings whatever
  kit was chosen (acoustic, pop, rock, oriental and klezmer kits measured 0.1-1.1 dB apart).
- **The quarter tones did not reach the hands** because nothing on the screen showed them or let a
  finger reach them; the engine tuned the keys right. On top of that the physical models' vibrato could
  grow to 4x its setting (up to +-136 cents on the Arabic violin), smearing the half-flat.
- **Rotating the phone stopped the band**: the portrait and landscape screens were two separate trees,
  and leaving the Play screen's tree stops the band.

### Rhythms
- Variation A plays its ornaments (a little softer than D); bars vary; fills and pickups belong to each
  style; every named style has its own bass line; each rhythm family has its own bass and comping.
- Kits with their own character (the recorded kit takes the kit's tuning, tone, decay and body); 808 for
  pop, brushes for jazz and the slow nigun, riq-led takht, clay or aluminium darbuka, tabl, claps,
  doholla and def where idiomatic, the poyk in the Hasidic wedding kit.
- `StyleDistinctnessTest` renders 8 bars of every style and fails if two are too close (pattern and
  audio); table in docs/STYLE_SIMILARITY.md, the bars in docs/audio/styles/. Honest library count in
  the same doc.

### Quarter tones in the hands
- A row of quarter-tone buttons (half-flat / half-sharp per note, while playing, saved with the scene
  and the project); the piano keys marked with ½♭/½♯ and the note name; a maqam keyboard (only the
  maqam's notes, big, tonic and ghammaz marked); a 24-tone keyboard; bend range from a quarter tone to
  an octave; oud and qanun positions named. Measured by pressing the key on the screen: 7 maqamat and
  the buttons, every key on the table within 0.1 c.
- The Arabic violin, kamancheh, rebab and ney: a narrower vibrato centred on the note.

### Chord buttons
- The default way to steer the band: the key's own chords first, then majors, minors, sevenths,
  diminished; suggestions for what comes next; tap = the band moves on the finger's touch, hold = a
  passing chord. In a maqam: tonic, ghammaz, jins centres and the usual modulations. Chords played while
  recording go into an editable chord track; the band can be played again from it.

### Landscape
- A layout of its own: the keyboard fills the screen (21 white keys with the chord buttons, 23
  without), a thin control strip, the quarter-tone row and the keyboard choice without a drawer, chord
  buttons on the left (can be hidden), true full screen; rotation no longer stops the music.

### Sound
- Instruments ranked weakest first (docs/SOUND_RANKING.md); the oud and qanun models fitted to real
  recordings (oud spectrum error 12.4 -> 5.7 dB); touch velocity with a real range (light to firm on
  the piano: 5.6 -> 17 dB) and a Light / Normal / Firm choice; a mix that puts your instrument in front
  and keeps the band's low end clean; A/B files matched to the same loudness (docs/AB.md).
- Spelling: טאח'ת (takht).

## Round 4: professional sound, Arabic music as a pillar, and easier to use

Measured, not listened to: every number below comes from a test or a render script in the repository.
The A/B files (same notes and tempo, v0.1.12 vs this version) are in `docs/audio/`. Nothing that existed
was removed (before/after list: docs/FEATURES.md).

### Sound
- **18 sample packs instead of 5** (70 MB in the APK, decoded once into a memory-mapped cache): grand
  piano with 12 velocity layers, a recorded drum kit with real alternate hits, solo violin, cello, section
  pizzicato, upright and electric bass, steel and nylon guitar, trumpet, tenor and alto sax, clarinet,
  accordion, and partial recorded qanun and ney notes. Every source and licence is in
  docs/SAMPLE_SOURCES.md and THIRD_PARTY_ASSETS.md; anything with an unclear licence was not used
  (the list of rejected sources and why is there too). No clean oud recording exists anywhere, so the
  oud stays a physical model.
- **Sampler engine**: smooth velocity crossfades (phase-aligned), round robins plus per-hit variation,
  release samples, legato that skips the attack, a sustain pedal with sympathetic resonance, quarter
  tones without distortion, 64 voices per track with quiet stealing, and never a silent first note: a
  light stand-in plays until a pack is loaded (measured: first sound within 2.5 ms).
- **Oriental physical models rebuilt**: oud with double courses, down/up strokes, tremolo and fretless
  slides; qanun with triple strings and mandals that retune while playing (60 ms glide); ney with breath,
  air noise and octave leaps; Arabic violin and kamancheh with legato, portamento, vibrato and double
  stops. docs/ORIENTAL_MODELS.md.
- **Arabic percussion** rebuilt as modal synthesis calibrated against recordings: dum, tek, ka, slap
  as separate strokes, left and right hands that differ, rolls that last as long as the note, riq
  jingles, daf, bendir, mazhar, tabl, new katem. docs/PERCUSSION.md.
- **Mix chain**: convolution reverb with measured spaces (room, small hall, wedding hall, synagogue (a
  stone chapel: no measured synagogue with a clean licence exists), plate), CC BY 4.0, credited in About;
  oversampled distortion and saturation, glides on every knob (no zipper noise); a true-peak limiter
  that keeps -1 dBTP; output profiles for the phone's speaker and for headphones, switched automatically;
  every style balanced to the same loudness (spread now -1.0 to +0.1 LU, was -8.3 to +14.3).

### Arabic music
- **30 maqamat** with ajnas, tonic, ghammaz, sayr, emphasised and passing notes, modulations, Hebrew,
  Arabic and English names with alternate spellings, a source for each (MaqamWorld; Turkish values from
  AEU). Cents per degree for four schools (Levantine and Egyptian by default; Egyptian and Iraqi values
  marked uncertain where the sources disagree). Per-degree fine tuning saved with the project.
  docs/MAQAMAT.md, docs/MAQAM_MEASURED.md.
- **Quarter tones survive every stage** (samples, legato, recording, editing, MIDI export, pitch
  correction, quantize): measured within ±0.5 cent through the whole chain.
- **A page per maqam**: degrees on a keyboard and on an oud neck, ajnas, path, buttons that play the scale
  and a phrase.
- **Takht accompaniment**: qanun in heterophony, oud ornaments, violins in unison, bass on the maqam's
  anchor degrees, percussion leading; Sikah, Saba and Hijaz families get a drone instead of chords.
  docs/TAKHT.md.
- **Iqa'at** with checked skeletons and switchable ornament layers; new dabke and zaffa wedding rhythms.
- **Forms**: free taqsim with a drone that follows you, sama'i, longa, bashraf, muwashshah, dulab.
- **Modulation while playing**, with suggestions; the band moves on the next bar line and never stops
  (measured: 0 ms of silence across the bar).

### Easier to use
- **Scenes** on the Play screen: one tap sets instrument, style, tempo, maqam, balance and hall, and the
  band starts (Hasidic wedding, slow nigun, Mizrahi Rast, dabke, piano solo, pop, jazz, classical takht,
  oud taqsim, qanun taqsim, Levantine wedding, sama'i, muwashshah, modern Mizrahi); save your own.
- **A cleaner Play screen**: the rest is in one **More** drawer, each control with one sentence of
  explanation.
- **One search** for everything (scenes, instruments, styles, rhythms, maqamat, projects, screens), with
  favourites and recents on top.
- **Make a song**, step by step: style → chords → form → melody → a song in the studio and a WAV.
- The app **reopens where you were**.
- **Velocity from the finger**: where on the key and how much of the finger touches it (touch pressure is
  unreliable on phones; the S Pen still uses pressure).
- Settings shows the touch-to-sound latency, the audio thread's peak load, voices, and sample memory.

### Accompaniment
- Every style plays four written versions of each main section plus humanised timing (0-25 ms behind
  the grid per role) and velocities: no two consecutive bars identical (measured over 32 bars of every
  style). Bass lines with approach and passing notes.

## Round 3 — an arranger keyboard you can play, record and finish a song on

What you reported on 0.1.9: hard to play, unclear, the organ showed few notes, nothing sounded good, and
no way to start a rhythm while playing. Nothing that existed was removed (list of every screen before and
after: docs/FEATURES.md).

### The Play screen is the home
- Opens on a keyboard with a band: instrument, style, **Start/Stop**, tempo, **Intro · A B C D · Fill ·
  Break · Ending · Sync start**, **Record**, separate band / drums / melody volume, chord display with
  beat lights. Press Start and play: two taps from a cold start to a melody over the rhythm (measured
  by test).
- Keyboard over the full 88 keys: smooth scrolling, big octave buttons, a mini-map of where you are;
  about three octaves visible in landscape; two stacked keyboards in portrait (chords below, melody
  above); pitch-bend wheel, hold-to-sustain, vibrato by moving a held finger, velocity from where you
  strike (S Pen: pressure).
- Six tabs: **Play · Rhythms · Instruments · Record · Studio · Create**. Every screen explains itself
  in one sentence (tap to hide).
- First-run guide that ends with your own recorded take; three demo songs to play over (Mizrahi on
  Rast, Hasidic wedding, pop) and "play over the open song" mode.

### Auto-accompaniment that follows your chords
- Native arranger on the audio thread: the left hand's chord moves drums, bass, chords, pad and
  phrases; sections change on exact ticks with no gap (tested: 0 ms silence across six changes; every
  hit on its beat frame with any callback size). Movable split, full-chord or one-finger chords,
  chord memory, chord name shown, sync start, smooth voice leading (1.33 semitones average movement
  over I-IV-V-vi).
- **25 complete styles** (each Intro, Main A-D, a Fill per main, Break, Ending): Mizrahi (maqsum),
  Mizrahi wedding (Rast), Baladi, Saidi, Dabke, Hijaz, Chiftetelli, Mizrahi ballad (Nahawand), Maqsum
  pop, Hasidic wedding, Freylekhs, Klezmer bulgar, Hora, Waltz, Slow nigun 3/4, Slow nigun (rubato),
  Pop 8-beat, Pop ballad, Rock, Jazz swing, Bossa nova, Salsa, Electronic/house, Reggae, Country/folk —
  and **a whole band for every one of the 270 rhythms**. docs/STYLES.md.
- Quarter tones survive: a maqam style on Rast plays its E and B half-flat (measured on the band's
  recorded qanun: E4 at 320.04 Hz, −1.1 cents; B3 at 239.94 Hz).

### Rhythms
- Any rhythm plays with a band on the Play screen in one tap; style picker with search (Hebrew and
  English), group, maqam and meter filters, favourites and recent.
- **My rhythms**: save an edited drum clip as your own rhythm; it gets its own band.
- Avigdor's review: chiftetelli is clean by default; rubato mode for slow nigun; Rast and Nahawand
  descend differently (B-flat; A-flat and B-flat) with a choice on the Maqam screen; a test compares 17
  core skeletons with their sources (all match).

### Instruments
- A test touches every drawn instrument and fails if it shows too few notes or cannot reach its real
  range (docs/RANGES.md). Fixed: organ manuals now three octaves each in landscape; qanun and harp
  show 50 semitones; mallets three octaves; winds were an octave too low (the ney started at C3);
  octave buttons stay inside each instrument's range.

### Sound
- Real samples where synthesis sounded cheap: piano (Salamander Grand V3, CC BY 3.0), strings
  (VSCO-2-CE, CC0), percussion incl. darbuka and frame drums (VCSL, CC0), nylon guitar and clarinet
  (FreePats, CC0). 9.2 MB. Oud, qanun and ney stay synthesised (no verifiable open samples found);
  their models got body, room, per-stroke variation and sympathetic strings.
- Every preset level-balanced to −20 LUFS ±1.5 (before: −40 to −2 LUFS); gentler reverb; true-peak
  limiter (−1 dBTP) that barely works on a full band (0.2 dB average).
- Before/after demos of the same passages: docs/audio/before-after/ (docs/SOUND.md).
- Fixed: reverb, delay and chorus read one sample past their buffers (found with AddressSanitizer; also
  in 0.1.9). A track that produces NaN/Inf is silenced and reset, and the loudness meter can no longer
  crash on it (it did, once, in a test export).

### Recording
- Record on the Play screen: band and melody, Stop → each band part and your melody are separate
  tracks in the Studio; export WAV (tested end to end).
- Takes and comping: replacing material keeps the old take to switch back to; loop passes become
  takes; punch in/out on the loop region; replace or overdub; gentle (50 %) or tight quantize.
- Record screen: microphone/instrument onto an audio track, note overdub, count-in, input gain,
  latency calibration, other takes.
- MIDI export keeps quarter tones (a channel per tuning offset with fixed pitch bend).
- Touch-to-sound latency measured on every key press (Settings shows it with its parts).

### Tested — what actually ran (Linux host + Robolectric; not on a phone)
See the pull request for numbers. Not tested on a phone: listening on the S25 speaker and headphones,
real touch latency, sample-pack load time and memory, the camera with a real hand, S Pen, MIDI hardware.

## 0.2 — round 2: maqamat, oriental and Hasidic instruments, rhythms, camera fix, light theme

### Fixed (reported broken in 0.1.5)
- **Air piano never reached a playing state.** Causes found in the code: 60 fps was forced on both
  camera streams (`[60,60]` AE range via Camera2Interop) without checking the stream map, so a camera
  that cannot stream that combination failed asynchronously — black picture, no error; an empty lens
  list or failed provider also left a black picture; GPU delegate first with `detectAsync` failures
  swallowed; Keys required calibration with no skip, and Calibrate did nothing when no frames came;
  the confidence slider filtered on left/right certainty instead of hand presence. Now: a ladder of
  camera configurations (30 fps capped sizes → auto fps → camera defaults → analysis only) on any bind
  exception, stream error or "no frame within 3 s", remembering what worked per lens; hand model on
  CPU by default (GPU opt-in with automatic fallback); failures shown on the Air screen with Try again /
  Safer settings / Diagnostics; calibration can be skipped (default keyboard); permission flow cannot
  loop. New **camera diagnostics screen** (Hebrew/English): camera opened, every bind attempt with the
  exact exception, model loaded and delegate, fps, hands, brightness, last error, copy/share report.
- **Mix did not behave as expected.** A new test drives the real mixer screen with simulated touches
  (Compose UI → ViewModel → JNI → C++ engine) and measures the rendered audio for every control.
  Bugs it found and that are fixed: a deleted track's stale SOLO silenced the mix; the master strip
  crashed in portrait (unbounded scroll); mastering presets were almost inaudible (glue compressor had
  no make-up gain — now Clean −20.6 vs Loud −12.1 dBFS); a maqam change alone did not reach the engine.
- **No organ / sounds alike.** Three real organs (tonewheel with nine pullable drawbars, percussion,
  key click, leakage and rotary speaker; church pipe organ with stops; combo organ), harmonium, and
  a measured distinctness test over every preset (see docs/INSTRUMENTS.md).

### New
- **Quarter tones and maqamat.** Rast, Bayati, Hijaz, Saba, Nahawand, Kurd, Ajam, Sikah and more
  (14 maqamat) plus Jewish modes (Ahava Rabbah/Freygish, Mi Sheberach, Adonai Malach, Magen Avot).
  Song format v2 carries a 12-step cents table; every pitched engine plays through it (keyboard,
  piano roll, composer, MIDI input, recordings' pitch correction). Maqam & tuning screen: tonic,
  cents ruler, per-degree sliders with ±50/0 detents, play the scale. Piano roll marks quarter-tone
  rows with their tuned names.
- **Ornaments while playing:** trill, vibrato and slide buttons next to every instrument, evaluated
  on the audio thread.
- **Instruments:** physical models (bowed, reed, flute/ney, brass, hammered, lute) — oud, qanun,
  buzuq, saz, bouzouki, santur, rebab, Arabic violin, kamancheh, ney, kawala, mizmar, zurna, duduk,
  klezmer clarinet/violin/accordion/trumpet, wedding drums, darbuka, riq, daf, bendir, mazhar, sagat,
  tabl. **180 presets, 42 instruments, 19 families.**
- **Instruments drawn as themselves** (38 drawn instruments, original vector art in code), each with
  an instrument view and a pads/keys view; the choice is saved per instrument.
- **Rhythm library: 270 rhythms** (47 Arabic, 17 Turkish/Greek/Balkan, 14 Mizrahi, 12 Hasidic & wedding,
  11 klezmer, the rest Western), each with variations, fill, intro and ending; search, style/meter/tempo
  filters, one-tap preview over the playing song, switch without stopping, apply into the drum track
  and edit in the step sequencer. Full list: docs/RHYTHMS.md.
- **Composer:** Arabic (tarab) and Hasidic & klezmer genres; maqam/shtayger picker; idiomatic
  drums from the rhythm library, maqam ostinati, oom-pah, seyir-shaped melodies with grace notes.
- **Design:** new Home screen (music-reactive play button and spectrum, quick tiles, instrument
  gallery, recent projects); finished light and dark themes (not an inversion), instant switch,
  saved; bundled Heebo and Frank Ruhl Libre fonts (SIL OFL); labels shrink to fit instead of being
  cut; numbers with units read left-to-right in Hebrew; back arrows mirror in RTL.
- Pitch correction snaps to the maqam's quarter tones instead of the nearest semitone.

### Tested — what actually ran (on this branch, Linux host + Robolectric; not on a phone)
| Test | Result |
|---|---|
| Engine tests (`engine-tests/`) | 2272 checks, 0 failures — incl. quarter-tone tuning on every engine, trill/vibrato, pitch correction keeps maqam quarter tones, stale solo |
| Kotlin/JVM tests | all pass (Robolectric UI tests drive the real engine through JNI) |
| Mixer UI → sound (`MixChainTest`, portrait + landscape at S25 Ultra size) | every strip, insert and master control changes the rendered audio by a measured amount |
| Rast quarter tone | E half-flat above C4 measured 320.25 Hz vs 320.24 Hz expected (≤ 0.11 cent) |
| Instruments distinct | 178 rendered presets, smallest distance 1.04 audible units (≥ 1.0 required) |
| Rhythms distinct | 270, measured per drum role under all rotations |
| Every screen, he/en × portrait/landscape × dark/light | screenshots + no cut-off text (`AppScreensTest`, `PlayTextFit*`) |
| Contrast | 104 measured text/background pairs in both themes, all ≥ WCAG AA (lowest 4.69:1) |

**Not tested on a real phone:** the camera on a real hand, audio through the S25 speaker, S Pen, haptics,
MIDI hardware. See the 2-minute camera test in the pull request.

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
