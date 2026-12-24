<p align="center">
  <img src="docs/assets/logo.svg" width="96" height="96" alt="The Nigun Studio app icon: three notes resting on a brass arc">
</p>

<h1 align="center">
  Nigun Studio <br>
  <sub>Quarter tones under your fingers. A band that follows&nbsp;you.</sub>
</h1>

<p align="center">
An Android arranger keyboard and recording studio for musicians who play Mizrahi, Arabic,
Hasidic and klezmer music, and need more than twelve notes and a metronome.
</p>

<p align="center">
  <a href="https://github.com/office212/nigun-studio/releases/latest"><img width="400" alt="Download Nigun Studio for Android, latest release" src="https://img.shields.io/github/v/release/office212/nigun-studio?style=for-the-badge&logo=android&logoColor=333333&label=Download%20for%20Android&labelColor=EBAA48&color=16181B"></a>
</p>

<p align="center">
  Free and open source&nbsp;· Android 8.0 or newer&nbsp;· Early&nbsp;release
</p>

<p align="center">
  <a href="#hear-it-before-you-install-it">Hear it</a> ·
  <a href="#six-things-to-try-first">See what it does</a> ·
  <a href="#before-you-take-it-on-stage">Know its limits</a> ·
  <a href="#build-it-change-it">Build it</a>
</p>

<p align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/assets/play-rast-still.png">
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/play-rast-light.gif">
    <img src="docs/assets/play-rast-dark.gif" width="100%" alt="The Play screen in use. A tap on the scene Mizrahi in Rast turns Start into Stop, and the E and B keys are marked as quarter tones, one half flat. The right hand plays a melody through E half-flat while the left hand moves the band from C to G and back.">
  </picture>
  <br>
  <sub>One tap on “Mizrahi in Rast” starts the band and lowers E and B to their quarter tones. The amber circles show each touch.</sub>
</p>

<div align="center">
<details>
<summary>תקציר בעברית</summary>
<br>
<div dir="rtl" align="right">

**ניגון סטודיו: קלידים, להקה ואולפן הקלטה בטלפון אנדרואיד אחד,** למי שמנגן מוזיקה מזרחית, ערבית, חסידית וכליזמר. האפליקציה חינמית, הקוד פתוח, והממשק זמין כולו בעברית.

<p>
<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/screenshots/ease/after-he-land-light-rast-playing.png">
  <img src="docs/screenshots/ease/after-he-land-dark-rast-playing.png" width="100%" alt="מסך הנגינה בעברית במקאם ראסט. הקלידים מי וסי מסומנים כרבעי טון, ומשמאל כפתורי האקורדים של המקאם.">
</picture>
</p>

- **רבעי הטונים נמצאים על הקלידים.** בוחרים אחד מ־30 מקאמים, והקלידים מתכווננים ומסומנים ב־<span dir="ltr">½♭</span> וב־<span dir="ltr">½♯</span>.
- **הלהקה הולכת אחריך.** יש 37 סגנונות, ויד שמאל מובילה את האקורדים. אפשר גם פשוט להתחיל לנגן: האפליקציה מזהה את המקאם או הסולם ואת הקצב, ומציעה להקה.
- **מזמזמים ניגון ומקבלים שיר עם להקה,** ואז עורכים, עושים מיקס ומייצאים.
- **בחתונה עוברים משיר לשיר** בלי רגע של שקט.

זו גרסה מוקדמת. ההשהיה, ההתחממות וצריכת הסוללה עוד לא נמדדו על טלפון אמיתי, לכן כדאי לעשות איתה חזרה לפני שעולים לבמה.

**[להורדת הגרסה האחרונה](https://github.com/office212/nigun-studio/releases/latest)**

</div>
</details>
</div>

## The note between E♭ and E

Maqam Rast is one of the main modes of Middle Eastern music. Start it on C, and its third note falls about
halfway between E♭ and E. A piano has no key for that note, so the melody is out of tune before you begin. Here the
E key itself becomes E½♭, and the band, your recording and the exported file all use the same pitch.

## Hear it before you install it

**Start with [a wedding evening](docs/audio/r6/wedding-evening.mp3?raw=true) (0:56).** A Hasidic wedding in
Ahava Rabbah, then Mizrahi in Rast, then a dabke in Bayati, with no silence between the songs.

- **[Someone hums a tune](docs/audio/r6/hum-to-song-real-voice-input.mp3?raw=true) (0:20)**, and
  **[the app makes it a song](docs/audio/r6/hum-to-song-real-voice.mp3?raw=true) (1:03)**.
- **[A melody played without choosing a band](docs/audio/r6/listener-starts-band.mp3?raw=true) (1:38).** The app works out
  maqam and tempo and starts one by itself. That is an option; normally it asks first.
- **[A free taqsim over a drone](docs/audio/r6/taqsim-with-companion.mp3?raw=true) (0:40).** A qanun answers at the
  ends of phrases.
- **A vocal in Rast, [before](docs/audio/r6/studio-vocal-rast-before.mp3?raw=true) and
  [after](docs/audio/r6/studio-vocal-rast-corrected-natural.mp3?raw=true) pitch correction (0:09 each).** It lands on
  the quarter tones too.

<sub>GitHub can't play sound on this page, so each link downloads an MP3. The humming is a real person (CC0) and the vocal is a synthetic test voice. The app's own engine rendered everything else, from scripted playing.</sub>

<details>
<summary><b>More recordings: bands, composed pieces and 34 styles</b></summary>
<br>

- **Bands:** [Hasidic wedding](docs/audio/r6/hasidic-wedding.mp3?raw=true) ·
  [dabke](docs/audio/r6/dabke.mp3?raw=true) · [takht](docs/audio/r6/takht.mp3?raw=true). The energy follows the
  player, fills answer, and the endings are real endings.
- **One recorded take turned into an instrument:** [My instrument](docs/audio/r6/my-instrument.mp3?raw=true).
- **Written by the composer:** [taqsim](docs/audio/r6/composer-taqsim-bayati.mp3?raw=true) ·
  [longa](docs/audio/r6/composer-longa.mp3?raw=true) · [sama'i](docs/audio/r6/composer-samai.mp3?raw=true) ·
  [freylekhs](docs/audio/r6/composer-freylekhs.mp3?raw=true) ·
  [slow nigun](docs/audio/r6/composer-slow-nigun.mp3?raw=true).
- **34 of the 37 band styles,** one recording each: [`docs/audio/styles/`](docs/audio/styles/).
- **How the sound changed from release to release,** matched in loudness: [`docs/audio/r6-ab/`](docs/audio/r6-ab/) and
  [`docs/audio/r7-ab/`](docs/audio/r7-ab/), with an index in [AB](docs/AB.md).

</details>

## Six things to try first

### Play the notes a piano leaves out

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/quarter24-keyboard-light.png">
  <img align="right" width="480" src="docs/screenshots/s25/en-land-quarter24-keyboard.png" alt="The 24-tone keyboard in Maqam Rast: ordinary notes in white and black rows, quarter tones between them in a warm tint, and dots on the notes that belong to the maqam.">
</picture>

Choose a maqam and the keys retune, with every quarter tone marked ½♭ or ½♯. While the band plays, the change waits for
the bar line. You can also show only the maqam's own notes, or all 24 notes to the octave.

Ten of the **30 maqamat** are two taps away, the others at most three, and your instrument stays. Measured from
touches on the screen with a steady organ sound, the quarter-tone keys land within **0.2 cent** of their tuning table.

<br clear="both">

### Lead the band with your left hand

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/play-chords-light.png">
  <img align="right" width="480" src="docs/screenshots/s25/en-land-play-piano-chordpad.png" alt="The Play screen with the piano: chord buttons for A minor on the left with likely next chords outlined in green, the keyboard on the right, and variations A to D, Fill and Ending above.">
</picture>

Tap a chord, and the bass, the chords and the phrases move with it. Fill, Ending and variations A to D wait for the
beat, so every change lands in time.

There are **37 band styles**, written by hand: Hasidic wedding, klezmer, dabke, takht, Mizrahi, Israeli, pop, rock, jazz
and Latin. All **272 rhythms** in the library can play with a band too.

<br clear="both">

### Or just play, and let the band find you

The app listens to your melody, names the maqam or scale and the tempo, and offers a band to match. In its automated
test it got the scale and tonic right for **90 of 90** generated melodies, 63 of them in a maqam, and the tempo for
all 90. Real playing is less tidy: give it six to eight bars, in 4/4.

<p align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/assets/listener-still.png">
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/listener-light.gif">
    <img src="docs/assets/listener-dark.gif" width="100%" alt="A melody is played on the keys. A card appears: Sounds like Bayati on D, 94 BPM, with the buttons Start Classical takht and Not now. A tap on Start brings in the band, and the keyboard changes to Maqam Bayati.">
  </picture>
  <br>
  <sub>Six bars into a tune, the card says “Sounds like Bayati on D, 94 BPM”. One tap, and a takht (a small classical ensemble) comes in on the bar line.</sub>
</p>

### Hum a nigun, leave with a song

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/hum-detected-light.png">
  <img align="right" width="480" src="docs/screenshots/hum/22-landscape-en-detected.png" alt="The Hum a song screen after listening: Rast on C, 42 notes, 92 BPM, and the note that 10 notes are quarter tones and stay quarter tones in the song. The melody is drawn note by note below.">
</picture>

A nigun is a tune, often sung without words. Hum one into the microphone, or open a recording. The app finds the
notes, the tempo and the maqam or scale, and arranges it for a Hasidic or a Mizrahi band.

What you get is an ordinary project to edit, mix and export. An automated test follows an **E½♭** from a computer-made
hum into the exported WAV and MIDI, and it is still E½♭ there.

<br clear="both">

### Play a whole wedding without a gap

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/screenshots/live/s25-en-land-light-live-rast.png">
  <img align="right" width="480" src="docs/screenshots/live/s25-en-land-live-rast.png" alt="Live mode, song 2 of 3: Mizrahi in Rast at 124 BPM, next up Dabke, with a large Next song button, eight memory slots, variations A to D, Fill and Ending, and the keyboard below.">
</picture>

Live mode puts the evening on one screen: a setlist, eight sound memories for each song, and one button that carries the
band into the next song.

Across a three-song test evening the longest silence was **0 ms**. The screen stays on, the Back button asks before
it leaves, and a Bluetooth page turner can call the next song.

<br clear="both">

### Finish the recording on the same phone

Record voices and instruments over the band, edit with a finger or the S Pen, tune a vocal to the maqam, mix, and master
with one tap. A test song mastered to −14 LUFS, about the level streaming services use, came out at **−14.0**. Export WAV,
AAC, separate stems, or MIDI that keeps the quarter tones as pitch bend.

<table>
<tr>
<td width="33%"><picture><source media="(prefers-color-scheme: light)" srcset="docs/assets/arrange-automation-light.png"><img src="docs/screenshots/studio/30-arrange-automation-lane.png" alt="The Song screen in portrait: tracks for keys, bass, drums, pad, melody and shaker, with a volume curve drawn under them."></picture></td>
<td width="33%"><picture><source media="(prefers-color-scheme: light)" srcset="docs/assets/vocal-tools-light.png"><img src="docs/screenshots/studio/21-audio-clip-vocal-tools.png" alt="The Edit screen for a recorded clip: noise reduction, pitch correction set to Hard with the result 28 cents off reduced to 0, and buttons that add a harmony a third above or below."></picture></td>
<td width="33%"><picture><source media="(prefers-color-scheme: light)" srcset="docs/assets/mix-master-light.png"><img src="docs/screenshots/studio/40-mix-master-button.png" alt="The Mix screen after mastering: loudness target −14 LUFS and the measured result, −14.0 LUFS with a true peak of −1.1 dBTP."></picture></td>
</tr>
<tr>
<td align="center"><sub>Arrange, and draw a volume curve</sub></td>
<td align="center"><sub>Tune a vocal, add a harmony</sub></td>
<td align="center"><sub>Master to a loudness you choose</sub></td>
</tr>
</table>

<details>
<summary><b>Everything else it does</b></summary>
<br>

**Playing**

- **Quarter-tone buttons** change any note to ½♭ or ½♯ while you play. The tonic and the tuning school (Levantine,
  Egyptian, Iraqi or Turkish) are in the same sheet as the maqam. Every maqam comes with its ajnas and its usual
  modulations ([MAQAMAT](docs/MAQAMAT.md)).
- **Feel:** a note gets louder the more of your finger lands. There is glide and legato, the keys are big by default,
  and the keyboard follows your hand. Turning the phone in the middle of a song doesn't stop the music.
- **Drawn instruments:** play an oud, a qanun with its quarter-tone courses, a saz, a violin, a ney, an accordion, a
  darbuka and others the way they look. They are drawn in code, not photographed.
- **Camera instruments:** play keys, drums, a guitar or a theremin in the air in front of the phone.
- **MIDI keyboards** connect by themselves over USB, or over Bluetooth from Settings.

**The band**

- Its energy rises with your playing, fills answer your phrases, ornaments change from bar to bar, and the takht plays
  heterophony behind you. There are four kinds of endings. Intro, Break and a synchronized start are in the More menu.
- Modulations pass through a short bridge on a note that both maqamat share, as a player would do it.
- In taqsim mode it holds a drone, and a qanun answers at the ends of your phrases. If you play the qanun, an oud
  answers.
- Lists: [STYLES](docs/STYLES.md) and [RHYTHMS](docs/RHYTHMS.md).

**On stage**

- A sound memory holds the instrument, style, variation, tempo, maqam, balance and hall. Recalling one never stops the
  band.
- The band moves to the next song through a bridge, a fill, or an ending into an intro.
- Setlists survive a restart or a crash, and they travel in your backups.

**Making songs**

- **My instruments:** record a qanun, a clarinet, your voice or a glass. The app finds the notes, slices and tunes
  them, layers soft and loud takes, and builds an instrument that plays the full range, quarter tones included. A
  guided mode asks for one note at a time. You can keep 64 of them, and “Back up all” saves every one
  ([MY_INSTRUMENTS](docs/MY_INSTRUMENTS.md)).
- **A composer that knows the forms:** a taqsim that modulates and returns home, the longa and the sama'i with their real
  structure, the freylekhs, and a slow nigun that breathes. Give it the start of a phrase and it continues in the maqam.
  It works by musical rules and chance, and what it writes is ordinary, editable notes.
- **Editing:** piano roll, step drums, and audio clips with zoom, split and nudge. With the S Pen you can draw
  melodies and curves.
- **Vocals:** pitch correction that lands on the maqam's degrees and can keep the singer's vibrato, and harmony voices
  that use the scale's own intervals.
- **Mixer:** sends, automation lanes and inserts on every track. The master chain has EQ, compression, saturation and a
  true-peak limiter ([STUDIO](docs/STUDIO.md)).

**The sound**

- **202 presets on 42 instruments,** nearly all balanced to the same loudness. Among them: oud, qanun, buzuq, saz,
  santur, rebab, Arabic violin, kamancheh, ney, kawala, mizmar, darbuka, riq, daf, bendir, mazhar, klezmer clarinet,
  accordion, grand piano and organs ([INSTRUMENTS](docs/INSTRUMENTS.md), [SOUND](docs/SOUND.md)).
- **18 recorded sample packs,** most of them in several velocity layers: a Yamaha C5 grand in 12 layers, guitars, strings,
  brass, reeds, an acoustic kit, two darbukas, riq, frame drums and more.
- **Physical models** for the rest: bowed, reed, flute, brass, hammered and plucked instruments, plus tonewheel, pipe and
  combo organs with a rotary speaker, a modal piano and a formant choir.
- **Four measured rooms** for the reverb: a meeting room, a chamber hall, a concert hall (called “Wedding hall” in the
  app) and a stone chapel (called “Synagogue”). No measured synagogue with a clean license was found.

**Keeping your songs safe**

- Every save is atomic and has a backup behind it. History keeps the last 20 versions, and one a day for 30 days.
- After a crash the broken file is set aside, not overwritten.
- One “Back up all” file holds every project with its history, your setlists, saved rhythms, scenes and maqam tunings,
  and every instrument you built. Your settings go in too, except those that belong to one phone, such as the measured
  latency and the app's language. Importing never overwrites anything. (v0.1.45 and older saved only the projects, the
  setlists and the instruments your songs use, so make a new file after you update.)
- A project from a newer version of the app is refused rather than damaged.

</details>

## <a id="install"></a>From download to a playing band

<img align="right" width="150" src="docs/assets/download-qr.svg" alt="QR code. Scan it with your phone to open the latest Nigun Studio release.">

1. **Download.** On your phone, open the [latest release](https://github.com/office212/nigun-studio/releases/latest) or scan
   this code. Under Assets, tap the file that ends in `.apk` (about 100 MB).
2. **Install.** Android asks whether to allow apps from your browser or file manager. Allow it once.
3. **Play.** The app opens on the keyboard. Tap a scene such as “Mizrahi in Rast” and the band starts. A five-step guide
   takes you from there to your first recorded take.

The first launch, and the first after each update, unpacks the recorded instruments in the background. They take about
720 MB, so leave 1 GB free. Every release is signed with the same key, so an update installs over the last version and
keeps your songs.

## Before you take it on stage

**This is an early release:** version 0.1, first published on December 18, 2026. More than 400 app tests and 4,700
checks on the sound engine run on every change to the app, all of them on a computer.

**Not measured on a real phone yet:** latency, heat, battery over a long evening, touch dynamics, the S Pen, MIDI
keyboards, page turners, and the camera with a real hand. The sounds were balanced by measurement, not by ear.
Rehearse on your own phone first.

**Known limits:**

- **The oud is a physical model.** No recording with a clean license and enough notes was found.
- **A song has one maqam tuning.** If you change maqam while recording, the whole take plays back in the last one.
- **The listener and humming know 15 scales, eight of them maqamat:** Rast, Bayati, Saba, Sikah, Huzam, Kurd, Nahawand and
  Hijaz.
- **The listener follows 4/4 only,** and a tune that comes to rest on its home note late can be heard in the wrong key at
  first. A hummed tune starts in 4/4 too, until you choose the Hasidic waltz or slow nigun style.
- **Humming needs fairly clean singing.** The one real recording in the tests, which you can hear above, sits about 40 cents
  from the scale, and the app was unsure of its scale and tempo. Other voices have not been measured.
- **Each note name has one tuning at a time,** so C and C½♯ can't sound together.
- **The Egyptian and Iraqi tunings are marked uncertain** in the project's own tables. The default is Levantine.
- **The studio is not a desktop DAW:** no plug-ins, no MIDI import, no MP3 export, and one tempo and time signature per
  song.

The [CHANGELOG](CHANGELOG.md) has the measured account of every round, including what did not make it and why. Ideas for
later, some of them built since, are in [SUGGESTIONS](SUGGESTIONS.md).

## Questions

<details>
<summary><b>Is it really free?</b></summary>
<br>

Yes. The code is under the [MIT license](LICENSE), and the app has no ads, no purchases and no account.
</details>

<details>
<summary><b>Will it run on my phone?</b></summary>
<br>

It needs Android 8.0 or newer and a 64-bit processor. The layout was designed for the Samsung Galaxy S25 Ultra: sideways
for playing, upright for editing. There is no iPhone version. The interface is in Hebrew (right to left) and English, and
maqam names appear in Arabic as well.
</details>

<details>
<summary><a id="privacy"></a><b>Does it work offline, and what leaves my phone?</b></summary>
<br>

Everything works offline, and nothing leaves your phone unless you export or share it: no account, no server, no
analytics. The app has no internet permission, so it cannot send anything by itself. It asks for the microphone, the
camera and Bluetooth only when you use them. On Android 11 and older, searching for a Bluetooth keyboard needs the
location permission instead.

- **The camera instruments** use Google's MediaPipe library to find your hand. The picture is processed on the phone. That
  library normally
  [sends Google performance and usage figures](https://developers.google.com/edge/mediapipe/solutions/privacy). The app
  removes the internet permission the library brings in, so those figures have no way out. (v0.1.45 and older still had
  that permission.)
- **Your songs** are kept in the app's private storage, and
  [Android's own backup](https://developer.android.com/identity/data/autobackup) to your Google account is turned off for
  this app. A new phone therefore does not get them back by itself: save a “Back up all” file (in Projects) before you
  change phones or remove the app.
</details>

<details>
<summary><b>Android warns me about the file. How do I know it is genuine?</b></summary>
<br>

Android shows that warning for any app installed from outside a store. Every release is built in public by
[GitHub Actions](https://github.com/office212/nigun-studio/actions/workflows/android.yml) and signed with one certificate.
To check a download on a computer with the Android SDK, run `apksigner verify --print-certs` on the file and compare the
SHA-256:

`398d4870a9f0dc82e8a80ecc1bb05fcd7f0d41827893aaf66715c84a341d258f`
</details>

<details>
<summary><b>Can I take my songs somewhere else?</b></summary>
<br>

Yes. You can export WAV (16 or 24 bit), AAC, one file per track, MIDI, or the whole project as one file. In MIDI the
quarter tones are kept as pitch bend. MP3 is missing because Android has no built-in MP3 encoder and the free ones
are LGPL.

The project file also carries the instruments you built that the song plays. (One made with v0.1.45 or older leaves them
out: update, then export the song again.) To take the song's history along too, choose “Back up this project” instead.
</details>

<details>
<summary><b>Is there AI in it?</b></summary>
<br>

Not in the music. The composer and the listener are rules and signal processing. The only machine-learning model inside is
Google's hand tracker, for the camera instruments.
</details>

## Build it, change it

[![Build, test and release](https://github.com/office212/nigun-studio/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/office212/nigun-studio/actions/workflows/android.yml)

You need the Android SDK and JDK 17, the version CI uses. JDK 21 works too.

```bash
git clone https://github.com/office212/nigun-studio.git
cd nigun-studio
sdkmanager "platforms;android-35" "ndk;27.2.12479018" "cmake;3.22.1"
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew :app:assembleDebug
```

The app lands in `app/build/outputs/apk/debug/app-debug.apk`.<br>
Its tests run with `./gradlew :app:testDebugUnitTest`. That also builds the engine for your computer, so you need CMake
and a C++ compiler on your `PATH`.

The sound engine is plain C++17. Its tests run on Linux, without Android (macOS is untested):

```bash
cmake -S engine-tests -B engine-tests/build
cmake --build engine-tests/build
./engine-tests/build/engine_tests
```

**Three things would help most right now:**

- **A report from a real phone:** how it feels to play, how long the sound takes, how warm it gets.
- **A recorded oud** with a license that allows sharing, such as CC0 or CC BY.
- **A correction from someone who plays Egyptian or Iraqi maqam,** where the tuning tables are uncertain.

Open an [issue](https://github.com/office212/nigun-studio/issues) or a pull request. Every pull request is built and
tested, and gets an APK you can try. From a fork, that APK [can't be installed over the released app](#signing).

<details>
<summary><b>How it is put together</b></summary>
<br>

```mermaid
%%{init: {"flowchart": {"wrappingWidth": 420, "nodeSpacing": 30, "rankSpacing": 26, "padding": 10}}}%%
flowchart TB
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

</details>

<details>
<summary><b>Source map</b></summary>
<br>

```
app/src/main/cpp/engine      portable C++ engine (also compiled by engine-tests/)
  Song.*        immutable song snapshot (binary format shared with Kotlin)
  Renderer.*    transport, sample-accurate events, instruments, inserts, mixer, buses, master
  Instrument.*  voices: analog / FM / pluck / organ / piano / formant / sampler / multisample
  SampleSet.*   sample packs (assets/samples/*.nsp, format v1/v2): zones, velocity crossfades,
                round robins, release/legato/pedal zones; decoded once
                (third_party/stb_vorbis.c) into an mmap'ed PCM cache; loader, prefetch and
                memory trimming (docs/PERFORMANCE.md)
  PhysicalModels.cpp, Waveguide.h
                bowed, reed, flute, brass, hammered and plucked models
  Drums.*       drum and world percussion synthesis (and recorded strokes from the percussion pack)
  Arranger.*    the band: plays a style and moves it to the chord the left hand holds
  Effects.*     EQ, compressor, distortion, saturation, filter, chorus, delay, FDN reverb,
                true-peak limiter, BS.1770 loudness + true peak
  Convolver.*   reverb from the measured rooms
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
  rhythm/       rhythm library, ornament layers, the player's own rhythms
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
<br>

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

The visual identity, before and after, is in [VISUAL_IDENTITY](docs/VISUAL_IDENTITY.md).
</details>

<details>
<summary><b>What the tests measure</b></summary>
<br>

The app tests drive the real screens, ViewModel, JNI and C++ engine together on the JVM and measure the sound that comes
out. CI runs all of them on every pull request and on every push to `main` that changes the app:

- quarter tones from screen presses (the test fails if one is more than 3 cents off);
- the style similarity table (no two band styles too close);
- the first note after choosing a sound, in 238 cases (none silent);
- silence between songs in live mode;
- maqam and tempo detection by the listener;
- stems that sum to the mix;
- every preset, style, rhythm, maqam, scale and screen of v0.1.19 still being there (`NothingRemovedTest`).

They also save screenshots. A selection, in both themes, both languages and both orientations, is in
[`docs/screenshots/`](docs/screenshots/). A local run leaves its own in `app/build/outputs/roborazzi/`.
</details>

<details>
<summary><a id="signing"></a><b>Releases, signing and forks</b></summary>
<br>

Every push to `main` that changes the app builds a signed APK and publishes it under
[Releases](https://github.com/office212/nigun-studio/releases). A push that changes only the README or the docs starts no
build and publishes nothing. Pull requests get the APK as a workflow artifact. From a fork it is signed with a throw-away
key, because forks don't receive the secrets. To try one you must first remove the released app, which deletes everything
in it: save a “Back up all” file first, and import it afterwards.

**The release key already exists** and is stored only in the repository secrets. v0.1.5 and every later release are
signed with it (certificate SHA-256 `398d4870a9f0dc82e8a80ecc1bb05fcd7f0d41827893aaf66715c84a341d258f`). Do not create
a new key or rename the secrets: Android installs an update over an existing app only if it carries the same
signature.

For a fork, `scripts/make-release-key.sh` creates a keystore and prints the four repository secrets the workflow
reads: `NIGUN_KEYSTORE_BASE64`, `NIGUN_KEYSTORE_PASSWORD`, `NIGUN_KEY_ALIAS` and `NIGUN_KEY_PASSWORD`. Locally, you
can instead create `keystore.properties` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Git ignores
that file. Don't share it: it holds your passwords.
</details>

## License and credits

Nigun Studio is under the [MIT license](LICENSE). It stands on open libraries and on musicians who recorded their
instruments and gave them away. The CC BY recordings and measured rooms require the credit in this table.

<details>
<summary><b>Libraries, fonts, recorded instruments and rooms</b></summary>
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
| Salamander Grand Piano V3 (Alexander Holm) | grand piano samples (`samples/piano_grand.nsp`), modified: mono, 12 of 16 layers, trimmed, re-encoded | CC BY 3.0 (`licenses/CC-BY-3.0.txt`) |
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

<p align="center">
  <b>Quarter tones under your fingers. A band that follows&nbsp;you.</b>
</p>

<p align="center">
  <a href="https://github.com/office212/nigun-studio/releases/latest"><b>Download the latest release for Android</b></a>
</p>

<p align="center">
  <sub>Made for the people who play the wedding, the kumzitz and the haflah.</sub><br>
  <sub dir="rtl">נבנה בשביל מי שמנגן בחתונה, בקומזיץ ובחפלה.</sub>
</p>
