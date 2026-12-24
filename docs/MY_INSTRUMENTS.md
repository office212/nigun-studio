# My instruments: build a playable instrument from recordings (round 6)

"I record a real instrument or any sound, and the app cuts, tunes, arranges layers and builds me a playable
instrument with quarter tones." Home → **My instruments / הכלים שלי** → **Build an instrument / בנה כלי**.
Every number below comes from `MyInstrumentTest` (real recordings, the app's own code path, the real engine);
the full per-key tables are written to `app/build/sampler/report-*.txt` by the test.

## The flow (ui/sampler/MyInstrumentsScreen.kt, screenshots in docs/screenshots/sampler)

1. **Two ways**: *one note per take* (guided) or *one take, many notes* (free).
2. **Guided plan**: lowest and highest note, a note every 1/2/3/4/6/12 semitones, 1-3 dynamics. The screen
   then asks "Play G3 · loud" take after take. Playing the note several times in one take gives round robins.
3. **Takes** come from the microphone (the engine's recorder, the same as audio tracks) or from any audio
   file the phone can decode (the same importer as the studio). Both arrive as a WAV in the session folder:
   one code path (`SamplerSession.addTake`).
4. **Build**: the takes with the notes cut from them drawn on the waveform, every note with its measured
   cents, layer and variant, what was left out and why (too short, too quiet, no clear pitch, extra repeats).
   Plucked/held is detected and can be overridden; name; what the Play screen draws (keys, oud, qanun ...).
5. **Save**: the instrument is playable at once on the Play keyboard, the maqam keyboard, in songs ("Add to
   the song"), in the instrument picker's "My instruments" family and in the search.

## Processing (audio/sampler, plain Kotlin, host-tested)

- **Onsets**: rise of the log spectrum in 40 bands (compressed relative to the take's loudest band, so the
  noise floor does not flicker), peak over 1.6 x the local median, plus a level rise of 5 dB against the 60 ms
  before (a new stroke, not the beating of a ringing string) and a gate over the noise floor. Two onsets
  closer than 200 ms: the first is kept (a flam) unless it is under half the second (a touch before the
  stroke). Each onset is moved back to where the attack rises; slices keep 3 ms before it, faded in.
- **Silence trim**: the slice ends where the level falls under max(noise floor + 6 dB, peak - 60 dB).
  The noise floor is the take's quietest 10 %, capped at 40 dB under its loudest (a held note has no silence).
- **Left out**: shorter than 0.25 s; under -40 dB from the take's peak; more than 20 dB under the median
  note of its take (a hand on the strings); unpitched among pitched notes in a free take.
- **Pitch**: YIN (threshold 0.12) over 46 ms frames, median of the voiced frames, then the exact frequency of
  the fundamental (Goertzel sweep +-30 c in 0.5 c steps, parabola) over 0.06-0.56 s after the attack (the
  2nd partial halved when the fundamental is 20 dB down). The measured cents go into the zone
  (`tuneCents`): the instrument plays in tune whatever tuning it was recorded in. The measurement always
  wins over the prompt (a note played an octave off lands where it really is).
- **Held notes**: the slow intonation drift is evened out (pitch every 50 ms, smoothed over 250 ms, the
  recording re-read at the speed that holds the median pitch; vibrato stays), a loop is found by waveform
  matching (normalised cross-correlation over 2.5 periods, every sample of the candidate range, longer loops
  preferred) and crossfaded (up to 80 ms; linear above 0.8 correlation, equal power below); the recorded
  release (time to fall 30 dB, doubled) becomes the zone's release time when the take has one.
- **Plucked notes** play out; their end is faded (30 ms + 2 % of the length).
- **Layers and variants**: slices of one key are split into velocity layers by the dynamic the guided flow
  asked for, or in a free take by loudness (a new layer 4 dB or more above the softest of the current one),
  at most 4 layers (closest neighbours merged) and 8 variants (round robins) per layer.
- **Levels**: the loudest layer of every key plays at -20 dBFS RMS (its first 0.4 s), softer layers keep
  their recorded distance under it, variants of a layer are levelled to the layer's mean; `velGainLo` of a
  layer is the level of the layer below, so the curve is continuous (the engine adds its crossfade and
  phase alignment, docs/SAMPLER.md).
- **Map**: every key 0..127 plays the nearest recorded note (zones split half-way between the roots); the
  instrument declares as "plays best" the recorded range +-4 keys.

## Pack and engine

- `NspWriter` writes **format 2** exactly as `scripts/samples/nsp.py` does, with lossless 16-bit "NPCM"
  streams at the take's own rate (no encoder on the phone). Stored as `filesDir/instruments/<uid>.nsp` with
  `<uid>.json` (name, engine id, range, notes, layers, look).
- **Engine**: `kMaxSampleSets` 32 → 128; ids 64..127 are user packs registered at run time
  (`SampleSetBank::registerUserPack(id, path, fallback)`); `kPacks` is untouched (bundled ids 1..31 and the
  reserved 32..63 stay as they were). The audio thread still only reads one atomic per pack; pending loads
  are four 32-bit words; `trim` keeps every id a track uses (user packs too). A user pack uses the same decode
  cache, prefetch and stand-in (struck or sustained) as a bundled one. `TP_SMP_SET` max 31 → 127.
- **Ids** are kept in each instrument's JSON. A project stores the preset id `user.<uid>` and the engine id;
  on open and on import the engine id is re-pointed by uid (`UserInstruments.remap`); an instrument that is
  not on the phone never plays another one's id.
- **Backups** (`data/ProjectBackup`): a project's (and its versions') user instruments go into the zip as
  `instruments/<uid>.nsp/.json`; import installs the missing ones and re-points the tracks. "Back up all" also
  carries the instruments no song uses, and the `.nigun` file (`ProjectIo.writePackage`) the ones its song plays.
- **Delete**: an instrument a song still uses is only hidden (the song keeps its sound).

## Measured (MyInstrumentTest, host build of the engine)

Input: real recordings only (app/src/test/resources/sampler/README.md).

| Instrument | Built from | Result |
|---|---|---|
| Kanun | **one free take**, 31.7 s, Freesound 211133 (CC0) | 12 notes found (G#5 down to A4), 3 sounds left out (a touch 23 dB under the notes, a 0.22 s blip, an unpitched noise); measured intonation -25..+21 c off equal temperament; plucked; built in 5.3-5.7 s on the host |
| Steel guitar | **guided**, 10 takes, E3..E4 every 3 semitones, soft + loud (Meta, CC0) | 2 layers on every key, 2 variants where C#4 was struck twice; 11 slices |
| Clarinet | **guided**, 2 held takes (VSCO-2-CE, CC0) | held: loops 2.7 s and 0.6 s long, correlation 0.992 / 0.997; drift evened out |

| Check | Kanun (F4..C6, 20 keys) | Guitar (C3..G#4, 21 keys) | Clarinet |
|---|---|---|---|
| Pitch of every key, equal temperament | worst **2.56 c** (F4, 4 keys under the lowest note), all others within 1.7 c | worst **0.27 c** | -0.01 / +0.02 c at 1 s / 7 s of a 9 s note |
| Rast E half-flat (table -45.4 c, Levantine) | E5 **-45.40 c** | E3 **-45.60**, E4 **-45.54 c** | E5 **-45.36 c** |
| First sound after note-on | 0.2-1.0 ms | 0.1-1.3 ms | |
| Start (step out of silence / attack's own largest step) | <= 0.006 | <= 0.014 | |
| End (4th difference / peak, release to silence) | <= 0.0023 | <= 0.0010 | |
| Velocity 0.3 → 1.0 | +19.1 dB (one dynamic: the engine's law) | +12.4..+20.0 dB and brighter: centroid 226→580 .. 468→2011 Hz | |
| Round robins | | two hard C#4 in a row correlate 0.92 (different recordings) | |
| Loop seam (4th difference at the seam / in the steady sound before it) | | | 0.043 / 0.043 and 0.053 / 0.072 |
| A held note 3x longer than the recording | | | level -0.3..-1.6 dB at 7 s; loudest 1 ms HF window 7.7-9.5 dB over the median (a click is > 20 dB) |

A song using the kanun instrument, backed up and imported on a "phone" where that engine id belongs to another
instrument: the instrument is installed from the backup under a new id and the track plays it
(`MyInstrumentsShotsTest.backupCarriesTheInstrument`).

Listen: `docs/audio/r6/my-instrument.mp3` — a phrase in Rast on C on the instrument built from the kanun
take (its room reverb, the app's master chain; peak-normalised to -1 dBFS; E half-flat in the file measured
-45.6 c). Encoded with `ffmpeg -i app/build/sampler/my-instrument.wav -b:a 192k`.

## Weaknesses (honest)

- The kanun source is a lossy MP3 preview and has **one dynamic**: that instrument has one layer; its soft
  notes are the same recording quieter (the engine's velocity law), not a softer stroke.
- Keys far outside the recorded notes are transposed recordings (every key sounds, but 12 keys away a kanun
  sounds like a small or a huge kanun). The flow tells the player the range it plays best.
- No release samples are cut from takes (only the release time is measured), no legato transitions, no
  time-stretching: a recording shorter than a held plucked note simply ends.
- Pitch detection needs a clear fundamental or second partial; very noisy rooms or chords are "no clear
  pitch". Free takes need the notes separated (let each ring, then the next).
- Building is not cancellable and runs 5 s for a 30 s take on the host (not measured on the S25 yet).
- Nothing here was listened to by a person: these are measurements.
