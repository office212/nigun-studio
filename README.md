# Nigun Studio · ניגון סטודיו

A native Android music studio, open source under the MIT license. Hebrew (RTL) and English
interface. No account, no server, no ads, no analytics, no Google services — the app does not
even request the INTERNET permission. Built first for the Samsung Galaxy S25 Ultra, and it runs
on any arm64 phone with Android 8.0 (API 26) or newer.

* Kotlin + Jetpack Compose for the interface
* A C++ audio engine on [Oboe](https://github.com/google/oboe) (AAudio, low-latency exclusive
  streams) with sample-accurate scheduling on the audio thread — no UI timers, no allocation in
  the callback (enforced by a test)
* All instruments are synthesised (virtual analog, FM, Karplus-Strong strings, drawbar organ,
  modal piano, formant choir, drum synthesis). No samples are shipped.
* Camera hand tracking (CameraX + MediaPipe Hand Landmarker) runs on the phone only.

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

### Signing

`scripts/make-release-key.sh` creates a keystore and prints the four repository secrets the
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
| JUnit 4 (tests only) | unit tests | EPL-1.0 (not shipped) |

No icon packs or fonts are bundled: icons are drawn in code (`ui/components/Glyphs.kt`) and the
system font is used with tabular figures for numbers. No audio samples are bundled.
Model provenance is recorded in `app/src/main/assets/THIRD_PARTY_ASSETS.md`.

## Architecture

```
app/src/main/cpp/engine      portable C++ engine (also compiled by engine-tests/)
  Song.*        immutable song snapshot (binary format shared with Kotlin)
  Renderer.*    transport, sample-accurate events, instruments, inserts, mixer, buses, master
  Instrument.*  voices: analog / FM / pluck / organ / piano / formant / sampler
  Drums.*       drum and world percussion synthesis
  Effects.*     EQ, compressor, distortion, saturation, filter, chorus, delay, FDN reverb,
                limiter, BS.1770 loudness + true peak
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
