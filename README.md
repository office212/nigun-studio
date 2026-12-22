<div align="center">

<img src="docs/readme/hero.png" alt="Nigun Studio: an oriental keyboard, a full studio and an accompanist that listens, in one phone" width="100%">

<br>

[![Build](https://github.com/office212/nigun-studio/actions/workflows/android.yml/badge.svg)](https://github.com/office212/nigun-studio/actions/workflows/android.yml)
[![Release](https://img.shields.io/github/v/release/office212/nigun-studio?label=download%20APK&color=E8A33D&labelColor=16181B)](https://github.com/office212/nigun-studio/releases/latest)
[![Android 8+](https://img.shields.io/badge/Android-8.0%2B%20·%20arm64-6FC98F?labelColor=16181B&logo=android&logoColor=6FC98F)](#install)
[![No internet permission](https://img.shields.io/badge/internet%20permission-none-4FB3A9?labelColor=16181B)](#privacy)
[![License: MIT](https://img.shields.io/badge/license-MIT-D9824B?labelColor=16181B)](LICENSE)

**[Download](https://github.com/office212/nigun-studio/releases/latest)** ·
**[Listen](#listen-first)** ·
**[What it does](#what-it-does)** ·
**[Screens](#more-screens)** ·
**[Build](#build-it-yourself)** ·
**[Changelog](CHANGELOG.md)**

<br>

<img src="docs/readme/numbers.png" alt="202 sounds, 37 band styles, 272 rhythms, 30 maqamat, 0 ms silence between songs, 408 tests" width="100%">

</div>

<br>

**Nigun Studio** is a native Android music studio for Mizrahi, Arabic, Hasidic and klezmer music, and
everything else too. It opens on a keyboard with a live band. Quarter tones sit under your fingers, and
the band follows your left hand and listens to your right. Underneath is a full multitrack studio:
record, edit, mix, master and export.

It is made for the Samsung Galaxy S25 Ultra and runs on any arm64 phone with Android 8.0 or newer. The
interface is in Hebrew (RTL) and English, with Arabic maqam names. It has no account, no server, no ads
and no analytics, and it does not even ask for the internet permission.

<div dir="rtl">

> **בעברית.** ניגון סטודיו הוא קלידים מזרחיים, אולפן שלם ומלווה שמקשיב, בטלפון אחד.
> פותחים, בוחרים סגנון ומנגנים. הלהקה עוקבת אחרי האקורדים ומקשיבה למנגינה, ורבעי הטונים (½♭ ½♯) נמצאים מתחת לאצבעות.
> מזמזמים ניגון, ומקבלים שיר עם להקה. בחתונה עוברים משיר לשיר בלי שנייה של שקט.
> מקליטים כל צליל, והוא הופך לכלי. בסוף מקליטים, עורכים, מערבבים ומייצאים.
> הכול מקומי, בלי חשבון ובלי אינטרנט.

</div>

<br>

## Listen first

Every file below was rendered by the app itself, through the same engine that plays on the phone.

| | Demo | What you hear |
|:-:|---|---|
| 💍 | [**A wedding evening**](docs/audio/r6/wedding-evening.mp3) | Three songs straight through in live mode: a Hasidic wedding in Ahava Rabbah, then Rast with its E½♭, then a dabke in Bayati. The longest silence between songs is 0 ms. |
| 🎙️ | [**Hum → song**](docs/audio/r6/hum-to-song-real-voice-input.mp3) → [**result**](docs/audio/r6/hum-to-song-real-voice.mp3) | A real person humming (CC0), and the song the app builds from it. |
| 🪕 | [**Taqsim with a companion**](docs/audio/r6/taqsim-with-companion.mp3) | Free improvisation over a drone. A qanun answers at the end of each phrase. |
| 👂 | [**The accompanist starts the band**](docs/audio/r6/listener-starts-band.mp3) | A melody played with no setup. The app works out the maqam and the tempo, then brings in the band. |
| 🥁 | [**Hasidic wedding**](docs/audio/r6/hasidic-wedding.mp3) · [**Dabke**](docs/audio/r6/dabke.mp3) · [**Takht**](docs/audio/r6/takht.mp3) | Bands that breathe: energy that follows the player, fills that answer, and endings. |
| 🎚️ | [**My instrument**](docs/audio/r6/my-instrument.mp3) | One recorded take turned into a playable instrument across the whole range, with quarter tones. |
| 📜 | [**Taqsim**](docs/audio/r6/composer-taqsim-bayati.mp3) · [**Longa**](docs/audio/r6/composer-longa.mp3) · [**Sama'i**](docs/audio/r6/composer-samai.mp3) · [**Freylekhs**](docs/audio/r6/composer-freylekhs.mp3) · [**Slow nigun**](docs/audio/r6/composer-slow-nigun.mp3) | Written by the tradition-aware composer. |
| 🎤 | [**Vocal before**](docs/audio/r6/studio-vocal-rast-before.mp3) → [**corrected**](docs/audio/r6/studio-vocal-rast-corrected-natural.mp3) | Pitch correction that lands on the maqam's own degrees, quarter tones included. |

Want more? There are 56 sounds compared with the previous release, all at the same loudness, in
[`docs/audio/r6-ab/`](docs/audio/r6-ab/). Every band style is in [`docs/audio/styles/`](docs/audio/styles/).

<br>

## What it does

### 🎹 A keyboard with a band, and quarter tones in your hands

Pick a style and press Start. Hold a chord on the big chord buttons, or with your left hand, and play
the melody with your right. Drums, bass, chords, pads and phrases follow the chord, and Intro,
Main A–D, Fill, Break and Ending change on the beat.

- **37 hand-written band styles:** Mizrahi, Arabic takht, Hasidic, klezmer, Israeli, dabke, pop, rock,
  jazz and Latin. Every one of the **272 rhythms** also plays with a band
  ([STYLES](docs/STYLES.md), [RHYTHMS](docs/RHYTHMS.md)).
- **Quarter tones you can reach:**
  - quarter-tone buttons (½♭ / ½♯ on any note, while playing);
  - keys marked with their real pitch;
  - a maqam keyboard that shows only the maqam's notes;
  - a 24-tone keyboard.
  - Measured from screen presses: every key is within 0.1 cent of the table.
- **Any maqam in two taps,** from any style and on both keyboards, keeping your instrument. The tonic and the
  tuning school (Levantine, Egyptian, Iraqi, Turkish) are in the same sheet.
- **30 maqamat with their ajnas, schools and modulations** ([MAQAMAT](docs/MAQAMAT.md)). Modulations
  pass through a drone bridge, as a player would do it.
- **A band that breathes:**
  - energy rises with your playing;
  - fills answer your phrases;
  - ornaments change from bar to bar;
  - the takht plays heterophony behind you;
  - there are four kinds of real endings.
- **Playing feel:** a lock-free path to the audio thread, real touch dynamics, glide and legato,
  big keys by default and a keyboard that follows your hand. Turning the phone mid-song never stops
  the music.

<div align="center"><img src="docs/readme/hum.png" alt="Hum a nigun, get a song" width="100%"></div>

### 🎙️ Hum a nigun, get a song

Hum or sing into the microphone, or open any recording. A pYIN pitch tracker in the C++ engine finds
the notes, **quarter tones included**, along with the tempo and the maqam. The app then dresses the
melody as a Hasidic or Mizrahi song with a full band. The result is an ordinary project: edit it,
mix it and export it. It is not a gimmick. The quarter tone you sang is still there in the exported
file.

<div align="center"><img src="docs/readme/listen.png" alt="An accompanist that listens" width="100%"></div>

### 👂 An accompanist that listens

Just play. While you play, the listener works out the maqam or scale, the tonic, the tempo and your
phrases. On the test matrix it was right in **90 of 90 runs for maqam and tonic, and 90 of 90 for
tempo**. Then it starts the band in your key and tempo. In **taqsim mode** it holds a drone and
answers you on the qanun at the end of each phrase.

<div align="center"><img src="docs/readme/live.png" alt="Live wedding mode" width="100%"></div>

### 💍 Live wedding mode

The whole evening on one landscape stage screen:

- **Registration memories:** 8 per song. A memory holds instrument, style, variation, tempo, maqam
  with its quarter tones, balance and hall. Recalling one never stops the band.
- **Setlists:** they survive a restart or a crash and travel in your backups.
- **No silence between songs:** the band moves to the next song through a drone bridge, a fill, or an
  ending into an intro.
- **Stage-safe:** the screen stays on, a stray Back press asks before it leaves, and a Bluetooth page
  turner moves to the next song.

<div align="center"><img src="docs/readme/sampler.png" alt="Any sound becomes an instrument" width="100%"></div>

### 🎚️ My instruments: any sound becomes an instrument

Record a qanun, a clarinet, your voice or a glass. The sampler finds the notes, slices them, tunes
them, layers soft and loud takes, and builds an instrument that plays the full range, quarter tones
included. A guided mode can also walk you through the notes to record, one take at a time. You can keep up to 64 instruments of
your own, and they go into your backups ([MY_INSTRUMENTS](docs/MY_INSTRUMENTS.md)).

<div align="center"><img src="docs/readme/composer.png" alt="A composer that knows the tradition" width="100%"></div>

### 📜 A composer that knows the tradition

It is rule-based and local, and it is labelled as an algorithm, not AI. It knows these forms:

- a taqsim path that modulates and returns home;
- the longa and the sama'i, with their real structure;
- the freylekhs;
- a slow nigun that breathes.

Give it the start of a phrase and it continues in the maqam. Everything it writes is ordinary,
editable notes.

<div align="center"><img src="docs/readme/studio.png" alt="A finished studio" width="100%"></div>

### 🎛️ A finished studio

- Multitrack recording.
- Editing by finger: piano roll, step drums, and audio clips with zoom, split and nudge. With the S Pen
  you can draw melodies and curves.
- **Vocal pitch correction in the maqam** (TD-PSOLA, keeping the singer's vibrato) and harmony voices
  that use the scale's own intervals.
- A mixer with sends, automation lanes and per-track inserts. The master chain has EQ, compression,
  saturation and a true-peak limiter.
- **One-tap mastering** to a loudness target that you choose.
- Export to WAV, stems, MIDI with the quarter tones kept as pitch bend, and AAC ([STUDIO](docs/STUDIO.md)).

### 🔊 The sound

- **202 presets and 42 instruments**, every preset balanced to the same loudness
  ([INSTRUMENTS](docs/INSTRUMENTS.md), [SOUND](docs/SOUND.md)). The instruments include oud, qanun,
  buzuq, saz, santur, rebab, Arabic violin, kamancheh, ney, kawala, mizmar, darbuka, riq, daf, bendir,
  mazhar, klezmer clarinet, accordion, grand piano and organs.
- **18 recorded sample packs** with real velocity layers and round robins: a Yamaha C5 grand
  (8 layers), guitars, strings, brass, reeds, an acoustic kit, two darbukas, riq, frame drums, and more.
  They are decoded on the phone into a memory-mapped cache.
- **Physical models** for the rest: bowed, reed, flute, brass, hammered and plucked instruments. Also
  tonewheel, pipe and combo organs with a rotary speaker, a modal piano and a formant choir.
- **Four measured halls:** room, small hall, wedding hall and synagogue.

### 🛡️ Your songs are safe

- Every save is atomic, with a backup and a fallback chain.
- Version history keeps 20 recent versions and one a day for 30 days.
- Crash recovery keeps the broken file aside.
- You can back up everything to one file, and importing never overwrites anything.
- A project from a newer version of the app is refused rather than damaged.
- Every release is signed with the same key, so updates install over the previous version.

### <a id="privacy"></a>🔒 Private by construction

The app has no internet permission at all. There are no accounts, analytics, ads or Google services.
Camera hand tracking (CameraX + MediaPipe) runs on the phone only.

<br>

## More screens

<table>
<tr>
<td width="50%"><img src="docs/screenshots/s25/he-land-play-piano-chordpad.png" alt="Play screen with chord buttons, Hebrew"></td>
<td width="50%"><img src="docs/screenshots/s25/en-land-maqam-keyboard.png" alt="Maqam keyboard, English"></td>
</tr>
<tr>
<td align="center"><sub>Chord buttons and quarter-tone keys · כפתורי אקורדים ורבעי טונים</sub></td>
<td align="center"><sub>The maqam keyboard: only the maqam's notes</sub></td>
</tr>
<tr>
<td><img src="docs/screenshots/play/land-dark-qanun.png" alt="Drawn qanun"></td>
<td><img src="docs/screenshots/s25/en-land-quarter24-keyboard.png" alt="24-tone keyboard"></td>
</tr>
<tr>
<td align="center"><sub>Instruments drawn in code: a qanun with quarter-tone courses</sub></td>
<td align="center"><sub>The 24-tone keyboard</sub></td>
</tr>
<tr>
<td><img src="docs/screenshots/screens/he-land-light-home.png" alt="Home, light theme, Hebrew"></td>
<td><img src="docs/screenshots/screens/en-land-dark-mix.png" alt="Mixer, dark theme, English"></td>
</tr>
<tr>
<td align="center"><sub>Light theme · ערכת נושא בהירה</sub></td>
<td align="center"><sub>The mixer</sub></td>
</tr>
</table>

<details>
<summary><b>Portrait, phones and more</b></summary>
<br>
<p align="center">
<img src="docs/screenshots/maqam/he-rast.png" width="19%" alt="Maqam Rast">
<img src="docs/screenshots/play/port-dark-oud.png" width="19%" alt="Oud">
<img src="docs/screenshots/play/port-dark-ney.png" width="19%" alt="Ney">
<img src="docs/screenshots/play/port-light-darbuka.png" width="19%" alt="Darbuka">
<img src="docs/screenshots/s25/he-port-maqam-keyboard.png" width="19%" alt="Maqam keyboard, portrait">
</p>

Every screen in both themes, both languages and both orientations is in
[`docs/screenshots/`](docs/screenshots/). They are regenerated by the UI tests, and
[VISUAL_IDENTITY](docs/VISUAL_IDENTITY.md) shows the design system before and after.
</details>

<br>

## <a id="install"></a>Install

Every push to `main` builds a signed APK in GitHub Actions and publishes it under
**[Releases](https://github.com/office212/nigun-studio/releases/latest)**. Download the `.apk` on the
phone and open it. When One UI asks, allow "install unknown apps" for your browser or My Files. Pull
requests get the APK as a workflow artifact.

Releases are signed with the repository's release key, so each one installs over the last and keeps
your projects (see [Signing](#signing)).

## Build it yourself

Requirements: JDK 17+, Android SDK with platform 35, NDK `27.2.12479018`, CMake `3.22.1`.

```bash
git clone https://github.com/office212/nigun-studio.git
cd nigun-studio
echo "sdk.dir=$ANDROID_HOME" > local.properties
sdkmanager "platforms;android-35" "ndk;27.2.12479018" "cmake;3.22.1"
./gradlew :app:assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest        # Kotlin unit tests + Robolectric UI tests on the real engine
cmake -S engine-tests -B engine-tests/build && cmake --build engine-tests/build && ./engine-tests/build/engine_tests
```

The engine tests are plain C++ and run on any Linux or macOS machine; no Android is needed.
`testDebugUnitTest` also builds the engine for the host (CMake) and runs Robolectric UI tests. These
drive the real screens, ViewModel, JNI and C++ engine together and measure the rendered sound.
Screenshots of every screen land in `app/build/outputs/roborazzi/`.

The README artwork is rendered from those screenshots with `node scripts/readme/render.js`.

### Testing: measured, not assumed

The suite has **408 JVM and UI tests and 4,709 engine checks**, and CI runs all of them on every push.
They measure the sound the app actually renders:

- quarter tones from screen presses, within 0.1 cent;
- the style similarity table (no two band styles too close);
- the first note of each of 238 cases (none silent);
- silence between songs in live mode;
- maqam and tempo detection by the listener;
- stems that sum to the mix;
- nothing from a previous release ever going missing (`NothingRemovedTest`).

### <a id="signing"></a>Signing

**The release key already exists** and is stored only in the repository secrets. v0.1.5 and every
later release are signed with it (certificate SHA-256
`398d4870a9f0dc82e8a80ecc1bb05fcd7f0d41827893aaf66715c84a341d258f`). Do not create a new key or rename
the secrets: Android installs an update over an existing app only if it carries the same signature.

For a fork, `scripts/make-release-key.sh` creates a keystore and prints the four repository secrets the
workflow reads: `NIGUN_KEYSTORE_BASE64`, `NIGUN_KEYSTORE_PASSWORD`, `NIGUN_KEY_ALIAS` and
`NIGUN_KEY_PASSWORD`. Locally, you can instead create `keystore.properties` (gitignored) with
`storeFile`, `storePassword`, `keyAlias` and `keyPassword`.

<br>

## Architecture

```mermaid
flowchart LR
    subgraph UI["Kotlin · Jetpack Compose"]
        Screens["Screens<br/>Play · Live · Hum · Studio<br/>My instruments · Composer"]
        VM["StudioViewModel<br/>undo · autosave · history"]
        Arr["Arranger + Listener<br/>styles · chords · maqam & tempo detection"]
    end
    subgraph Native["C++17 engine"]
        Eng["Engine<br/>lock-free queue to the audio thread"]
        Ren["Renderer<br/>sample-accurate events · mixer · buses · master"]
        Ins["Instruments<br/>sample packs · physical models · synths"]
        Ana["Analysis<br/>pYIN pitch tracker · PSOLA · loudness"]
    end
    Oboe(["Oboe · AAudio<br/>low-latency exclusive stream"])
    Screens --> VM --> Arr
    VM -- "binary song snapshot · JNI" --> Eng
    Arr -- "live notes · chords" --> Eng
    Eng --> Ren --> Ins
    Ren --> Oboe
    VM -. "export · stems · MIDI" .-> Ren
    Screens -. "hum · vocal" .-> Ana
```

<details>
<summary><b>Source map</b></summary>

```
app/src/main/cpp/engine      portable C++ engine (also compiled by engine-tests/)
  Song.*        immutable song snapshot (binary format shared with Kotlin)
  Renderer.*    transport, sample-accurate events, instruments, inserts, mixer, buses, master
  Instrument.*  voices: analog / FM / pluck / organ / piano / formant / sampler / multisample
  SampleSet.*   sample packs (assets/samples/*.nsp, format v1/v2): zones, velocity crossfades, round robins,
                release/legato/pedal zones; decoded once (third_party/stb_vorbis.c) into an mmap'ed PCM
                cache; loader, prefetch and memory trimming (docs/PERFORMANCE.md)
  Drums.*       drum and world percussion synthesis (and recorded strokes from the percussion pack)
  Effects.*     EQ, compressor, distortion, saturation, filter, chorus, delay, FDN reverb,
                true-peak limiter, BS.1770 loudness + true peak
  Engine.*      lock-free hand-off to the audio thread, recording, latency calibration
  Offline.*     export renderer (same code path as playback)
  PitchTracker.* pYIN-style pitch tracking (hum to song, vocal tools)
  Vocal.*       TD-PSOLA pitch correction and harmony voices
  AudioTools.*  noise reduction, slicing, spectrum
app/src/main/cpp/android     Oboe host and JNI
app/src/main/java/studio/nigun
  model/        Project, clips, notes, snapshot encoder, demo song
  data/         JSON + zip package + MIDI, atomic repository with backup, history, setlists, prefs
  arranger/     band styles, arranger controller, listener (maqam / tempo / phrase detection)
  audio/        AudioController, hum analysis, sampler (my instruments), foreground service
  composer/     rule-based, tradition-aware composition
  edit/         quantise, swing, humanise, arpeggio, chords, vocal tools, undo stack
  instruments/  presets and drum patterns
  camera/       hand tracking and air instruments
  export/ midi/ exporting/importing, USB and Bluetooth MIDI input
  ui/           Compose screens (perform, live, hum, sampler, studio, maqam, ...)
```

Parameters (mixer, synth, effects) live in one shared table: `TrackParams.def` in C++ and
`ParamIds.kt` in Kotlin, checked against each other by `ParamTablesTest`. The song structure travels
as a binary snapshot. The C++ suite parses a fixture written by the Kotlin encoder
(`engine-tests/fixtures/demo_snapshot.bin`), so both sides are tested against the same bytes.
</details>

<details>
<summary><b>Design decisions worth knowing</b></summary>

* **Time runs left to right in every language.** The timeline, piano roll, keyboard and step grid
  stay LTR in Hebrew, like a real piano and staff notation. All text and menus are RTL.
* **Landscape is the playing mode.** It has a full-height keyboard, chord buttons and the stage screen.
  Portrait is the comfortable mode for editing.
* **"Compose" is an algorithm, not AI.** It uses forms and paths from the tradition, a Markov chain
  over scale degrees and rhythmic motifs, and it is labelled as such in the app.
* **No MP3 export.** Android has no built-in MP3 encoder and the free encoders (LAME) are LGPL. AAC
  (.m4a) is offered through the platform encoder instead.
* **Offline analysis is IEEE-exact.** The pitch tracker and PSOLA are built without `-ffast-math`; the
  real-time audio path keeps it.
</details>

<br>

## Third-party components

Every dependency has a licence compatible with shipping inside an MIT app.

<details open>
<summary><b>Libraries, fonts, samples and impulse responses</b></summary>
<br>

| Component | Use | Licence |
|---|---|---|
| Oboe 1.9.3 (Google) | audio I/O (AAudio / OpenSL ES) | Apache-2.0 |
| Kotlin, kotlinx.coroutines, kotlinx.serialization | language, JSON project format | Apache-2.0 |
| AndroidX: Compose (BOM 2024.12.01), Activity, Lifecycle, Core, ProfileInstaller | UI, startup profile | Apache-2.0 |
| CameraX 1.4.1 | camera for air instruments | Apache-2.0 |
| MediaPipe Tasks Vision 0.10.26.1 + `hand_landmarker.task` model | on-device hand landmarks | Apache-2.0 |
| Heebo (The Heebo Project Authors) | body font | SIL OFL 1.1 (`licenses/OFL-Heebo.txt`) |
| Frank Ruhl Libre (The Frank Ruhl Libre Project Authors) | display font | SIL OFL 1.1 (`licenses/OFL-FrankRuhlLibre.txt`) |
| stb_vorbis 1.25 (Sean Barrett) | decodes the sample packs | MIT or public domain (`licenses/stb_vorbis-MIT-or-PublicDomain.txt`) |
| Salamander Grand Piano V3 (Alexander Holm) | grand piano samples (`samples/piano_grand.nsp`), modified: mono, 8 of 16 layers, trimmed, re-encoded | CC BY 3.0 (`licenses/CC-BY-3.0.txt`) |
| MuldjordKit (Lars Muldjord, DrumGizmo; FreePats stereo edition) | kick, snare, hi-hats, toms, cymbals (`samples/percussion.nsp`), modified: selected hits, trimmed, levelled, re-encoded | CC BY 4.0 (`licenses/CC-BY-4.0.txt`) |
| VS Chamber Orchestra: Community Edition (Versilian Studios) | violin and cello sections, section pizzicato, solo violin, trumpet, clarinet | CC0 1.0 (`licenses/CC0-1.0.txt`) |
| Versilian Community Sample Library (Versilian Studios) | tenor saxophone; cross-stick, claps, pedal hat, darbuka ka and pop, frame drums, tambourine, finger cymbals, hand percussion | CC0 1.0 |
| Meta Open Sound: Meta Steel Guitar, Meta Nylon Guitar (Meta) | steel and nylon guitars | CC0 1.0 |
| Karoryfer Samples: Karoryfer x bigcat cello, Meatbass, Growlybass, Weresax | solo cello, upright bass, electric bass, alto sax | CC0 1.0 |
| FreePats: Button Accordion HN (Jeff Stauffer, michael02022), World Percussion (Xavimart, Gonzalo, Roberto) | accordion; darbuka doum/tek/slap, riq jingles | CC0 1.0 |
| Freesound: 211133 and 140291 (Barış Bozkurt, CompMusic; bendir by Eren Ergen), 440815-440817 (avnonsen) | kanun notes, bendir strokes, ney notes | CC0 1.0 |
| Freesound: pack 23315 (pjcohen), 394882 (musicbrain), 244152 (Metzik), 194637 (ajaysm) | aluminium doumbek; riq and mazhar strokes; ney notes; modified: cut, trimmed, re-encoded | CC BY 4.0 |
| Impulse responses: meeting room "Spirit", TU Berlin (H. Wierstorf, M. Geier, zenodo 160751); Brahmssaal and Konzerthaus, Detmold University of Music (S. V. Amengual Garí et al., zenodo 4116247); St. Nicholas Chapel, Aachen Cathedral (M. Zerwas, S. Kayku, zenodo 23312556) | reverb spaces room, small hall, wedding hall, synagogue (`ir/`), modified: trimmed, resampled, tail extended, normalised (`scripts/ir/build_irs.py`) | CC BY 4.0 |
| JUnit 4, Robolectric, Roborazzi, Compose UI test, Playwright (tests and README artwork only) | unit and UI tests, README images | EPL-1.0 / MIT / Apache-2.0 (not shipped) |

No icon packs or images are bundled. Icons and instrument illustrations are drawn in code
(`ui/components/Glyphs.kt`, `ui/components/InstrumentArt.kt`, `ui/instruments/`).

The fonts are the two OFL fonts above. SIL OFL allows bundling them in an MIT app, and they keep
their own licence.

The audio samples are the eighteen packs above. Most are CC0. The piano (CC BY 3.0), the drum kit and
four Freesound recordings (CC BY 4.0) require the attribution given here and in the app's credits.
The reverb spaces are four measured impulse responses (CC BY 4.0), credited the same way.

The provenance of the model and of every sample pack (source URL, author, licence, files used and
processing) is recorded in `app/src/main/assets/THIRD_PARTY_ASSETS.md`. The build scripts are in
`scripts/samples/`. The search for further sources, and why each rejected one was rejected, is in
[SAMPLE_SOURCES](docs/SAMPLE_SOURCES.md).
</details>

<br>

## Honest limits

These are the known weak points, listed so you hear them first:

- **No recorded oud pack.** No source with a clean licence was found, so the oud is a physical model.
- **The listener** needs 6–8 bars to understand what you play, and it understands 4/4 only.
- **Real amateur humming** is weak when the singer drifts 40 cents or more.
- **One tuning per note name.** C and C½♯ cannot sound at the same time.
- **Not yet measured on a real S25 Ultra:** latency, heat and battery over a whole evening.

The full, measured account of each round, including what did not make it and why, is in
[CHANGELOG](CHANGELOG.md). Ideas that were not built are in [SUGGESTIONS](SUGGESTIONS.md).

<br>

<div align="center">

**MIT** · [LICENSE](LICENSE)

<sub>Made for the people who play the wedding, the kumzitz and the haflah.</sub><br>
<sub dir="rtl">נבנה בשביל מי שמנגן בחתונה, בקומזיץ ובחפלה.</sub>

</div>
