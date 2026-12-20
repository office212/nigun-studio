# Nigun Studio · ניגון סטודיו

A native Android music studio, open source under the MIT license. Hebrew (RTL) and English
interface. No account, no server, no ads, no analytics, no Google services — the app does not
even request the INTERNET permission. Built first for the Samsung Galaxy S25 Ultra, and it runs
on any arm64 phone with Android 8.0 (API 26) or newer.

* **An arranger keyboard first, a studio underneath**: the app opens on a keyboard with a band.
  Pick a style, press Start, hold a chord with the left hand and play the melody with the right —
  drums, bass, chords, pad and phrases follow the chord, with Intro, Main A–D, Fill, Break and Ending
  changing on the beat. 25 complete styles (Mizrahi, Arabic, Hasidic, klezmer, Israeli, pop, rock,
  jazz, Latin, dance) plus a band for every one of the 272 rhythms ([docs/STYLES.md](docs/STYLES.md)).
  Record the take and every band part becomes its own track to edit, mix and export.
* Kotlin + Jetpack Compose for the interface
* A C++ audio engine on [Oboe](https://github.com/google/oboe) (AAudio, low-latency exclusive
  streams) with sample-accurate scheduling on the audio thread — no UI timers, no allocation in
  the callback (enforced by a test)
* Recorded instruments with real velocity layers and different hits per stroke: a Yamaha C5 grand
  piano with 8 velocity layers (Salamander, CC BY 3.0), steel and nylon guitars, solo violin and
  cello, string sections and pizzicato, upright and electric basses, trumpet, clarinet, tenor and alto
  sax, button accordion, an acoustic drum kit (MuldjordKit, CC BY 4.0), two darbukas, riq, mazhar, bendir, frame
  drums and hand percussion, plus partial recordings of a kanun and a ney (the rest CC0), as compressed sample
  packs decoded on the phone (about 55 MB in the APK; sources and licences below, in
  [THIRD_PARTY_ASSETS.md](app/src/main/assets/THIRD_PARTY_ASSETS.md) and in
  [docs/SAMPLE_SOURCES.md](docs/SAMPLE_SOURCES.md)).
* Everything else is synthesised (virtual analog, FM, Karplus-Strong strings, physical models of
  bowed, reed, flute, brass, hammered and plucked instruments, tonewheel/pipe/combo organs with a
  rotary speaker, modal piano, formant choir, drum synthesis). The oud, qanun and ney stay physical
  models: no recordings of them with a verifiable free licence were found.
  188 presets, 42 instruments — oud, qanun, buzuq, saz, santur, rebab, Arabic violin, ney, kawala,
  mizmar, darbuka, riq, daf, bendir, mazhar, sagat, klezmer clarinet, accordion and more
  ([docs/INSTRUMENTS.md](docs/INSTRUMENTS.md)); every preset is level-balanced to the same loudness
  ([docs/SOUND.md](docs/SOUND.md), with before/after recordings).
* Quarter tones and maqamat (Rast, Bayati, Hijaz, Saba, Nahawand, Kurd, Ajam, Sikah …) and Jewish
  modes, with per-degree tuning that every instrument, the piano roll and the composer follow.
* 272 editable rhythms — Arabic iqa'at, Turkish/Balkan, Mizrahi, Hasidic and klezmer, Western
  ([docs/RHYTHMS.md](docs/RHYTHMS.md)).
* Light and dark themes, Hebrew and English.

* Camera hand tracking (CameraX + MediaPipe Hand Landmarker) runs on the phone only.

![The Play screen, Hebrew, landscape](docs/screenshots/flow/he-land-play.png)

## Install without building

Every push to `main` builds a signed APK in GitHub Actions and publishes it under
**Releases**. Download the `.apk` on the phone and open it (allow "install unknown apps" for
your browser or My Files when One UI asks). Pull requests get the APK as a workflow artifact.

Releases are signed with the repository's release key when the `NIGUN_KEYSTORE_*` secrets are
set (see "Signing" below); otherwise with a one-off key generated for that build, in which case an update needs
uninstalling the previous build first.

## Build it yourself

Requirements: JDK 17+, Android SDK with platform 35, NDK `27.2.12479018`, CMake `3.22.1`.

```bash
git clone https://github.com/office212/nigun-studio.git
cd nigun-studio
echo "sdk.dir=$ANDROID_HOME" > local.properties
sdkmanager "platforms;android-35" "ndk;27.2.12479018" "cmake;3.22.1"
./gradlew :app:assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest        # Kotlin unit tests
cmake -S engine-tests -B engine-tests/build && cmake --build engine-tests/build && ./engine-tests/build/engine_tests
```

The engine tests are plain C++ and run on any Linux/macOS machine (no Android needed).
`testDebugUnitTest` also builds the engine for the host (CMake) and runs Robolectric UI tests that drive
the real screens, ViewModel, JNI and C++ engine together and measure the rendered sound; screenshots
of every screen land in `app/build/outputs/roborazzi/`.

### Signing

**The release key already exists** and is stored only in the repository secrets; v0.1.5 and every
later release are signed with it (certificate SHA-256
`398d4870a9f0dc82e8a80ecc1bb05fcd7f0d41827893aaf66715c84a341d258f`). Do not create a new key or rename
the secrets: Android installs an update over an existing app only if it carries the same signature.

For a fork: `scripts/make-release-key.sh` creates a keystore and prints the four repository secrets the
workflow reads: `NIGUN_KEYSTORE_BASE64`, `NIGUN_KEYSTORE_PASSWORD`, `NIGUN_KEY_ALIAS`,
`NIGUN_KEY_PASSWORD`. Locally you can instead create `keystore.properties` (gitignored) with
`storeFile`, `storePassword`, `keyAlias`, `keyPassword`.

## Third-party components

Every dependency has a licence compatible with shipping inside an MIT app.

| Component | Use | Licence |
|---|---|---|
| Oboe 1.9.3 (Google) | audio I/O (AAudio / OpenSL ES) | Apache-2.0 |
| Kotlin, kotlinx.coroutines, kotlinx.serialization | language, JSON project format | Apache-2.0 |
| AndroidX: Compose (BOM 2024.12.01), Activity, Lifecycle, Core | UI | Apache-2.0 |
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
| JUnit 4, Robolectric, Roborazzi, Compose UI test (tests only) | unit and UI tests | EPL-1.0 / MIT / Apache-2.0 (not shipped) |

No icon packs or images are bundled: icons and instrument illustrations are drawn in code
(`ui/components/Glyphs.kt`, `ui/components/InstrumentArt.kt`, `ui/instruments/`). Fonts are the two
OFL fonts above (SIL OFL allows bundling them in an MIT app; they keep their own licence). The audio
samples are the eighteen packs above (CC0, and CC BY for the piano (3.0), the drum kit and four
Freesound recordings (4.0), which require the attribution given here and in the app's credits). The
reverb spaces are four measured impulse responses (CC BY 4.0, credited the same way). Provenance of the model and of every sample pack (source URL,
author, licence, files used, processing) is recorded in `app/src/main/assets/THIRD_PARTY_ASSETS.md`;
the build scripts are in `scripts/samples/`.

## Architecture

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
  AudioTools.*  noise reduction, pitch correction, slicing, spectrum
app/src/main/cpp/android     Oboe host and JNI
app/src/main/java/studio/nigun
  model/        Project, clips, notes, snapshot encoder, demo song
  data/         JSON + zip package + MIDI, atomic repository with backup, prefs
  edit/         quantise, swing, humanise, arpeggio, chords, undo stack
  composer/     rule-based composition assistant
  instruments/  presets and drum patterns
  audio/        AudioController (engine sync, focus, device changes), foreground service
  camera/       hand tracking and air instruments
  export/ midi/ exporting/importing, USB and Bluetooth MIDI input
  ui/           Compose screens
```

Parameters (mixer, synth, effects) are a shared table: `TrackParams.def` in C++ and
`ParamIds.kt` in Kotlin, checked against each other by `ParamTablesTest`. The song structure
travels as a binary snapshot; the C++ suite parses a fixture written by the Kotlin encoder
(`engine-tests/fixtures/demo_snapshot.bin`) so both sides are tested against the same bytes.

## Design decisions worth knowing

* **Time runs left to right in every language.** The timeline, piano roll, keyboard and step
  grid stay LTR in Hebrew (like a real piano and staff notation); all text and menus are RTL.
* **Landscape** uses a side rail instead of the bottom bar to give the timeline and piano roll
  the full height; portrait uses the bottom navigation.
* **"Compose" is an algorithm, not AI**: genre templates + a Markov chain over scale degrees +
  rhythmic motifs. It is labelled as such in the app.
* **MP3 export is not offered**: Android has no built-in MP3 encoder and the free encoders
  (LAME) are LGPL. AAC (.m4a) is offered through the platform encoder instead.

See [CHANGELOG.md](CHANGELOG.md) for what was built and what was actually tested, and
[SUGGESTIONS.md](SUGGESTIONS.md) for ideas that were not built.

## License

MIT — see [LICENSE](LICENSE).
