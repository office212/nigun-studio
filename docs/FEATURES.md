# Screens and capabilities: 0.1.9 → round 3 → round 4

Nothing that existed in 0.1.9 was removed. Every screen still exists, and every one now belongs to one of
the six tabs. The automated screenshot test (`AppScreensTest`) opens all 18 screens in Hebrew and English,
portrait and landscape, dark and light, and fails if any text is cut off.

## Navigation

| 0.1.9 tabs | Round 3 tabs |
|---|---|
| Studio (home) · Song · Edit · Play · Mix | **Play** · **Rhythms** · **Instruments** · **Record** · **Studio** · **Create** |

The app now opens on **Play**: a keyboard with a band behind it.

## Every screen, before and after

| Screen in 0.1.9 | Where it is now | Changed |
|---|---|---|
| Home (hero, quick tiles, gallery, recent projects, tools) | **Create** tab | Content unchanged; it is the hub for composer, maqam, camera, export and settings |
| Projects | **Studio** → Projects (switcher), and Create | Now opens inside the app shell; three new demo songs (Mizrahi on Rast, Hasidic wedding, pop) |
| Song (timeline) | **Studio** → Song | Unchanged; takes recorded over a clip are kept (see Record) |
| Edit (piano roll, step sequencer, audio editor) | **Studio** → Edit | Unchanged |
| Play (drawn instruments, pads & keys, chords, theremin, sampler) | **Instruments** tab | Octave buttons stay inside each instrument's real range; wider qanun, harp, mallets and organ; winds sound in their real octave |
| Mix | **Studio** → Mix | Unchanged |
| FX | **Studio** → Mix → FX | Unchanged |
| Sound (synth editor) | **Instruments** → Sound | Unchanged |
| Compose | **Create** → Compose | Unchanged |
| Maqam & tuning | **Create** → Maqam & tuning | Unchanged |
| Rhythms (270 rhythms) | **Rhythms** tab | Unchanged; also reachable from the Play screen's style picker |
| Export | **Create** → Export, and Studio → Projects → Import | MIDI export now keeps quarter tones (per-tuning channels with a fixed pitch bend) |
| Air (camera) | **Instruments** → Air | Unchanged |
| Camera diagnostics | **Instruments** → Air → Diagnostics | Unchanged |
| Calibration | **Record** → Measure latency | Unchanged |
| Settings | **Create** → Settings | Adds touch-to-sound latency, measured on every key press |
| About | **Create** → About | Unchanged |
| More (list of tools) | Its items are all on **Create**; the screen itself is still there (back from a full-screen mixer) | Unchanged |
| — | **Play** (new) | Arranger keyboard: style, Start/Stop, tempo, Intro · A B C D · Fill · Break · Ending · Sync, record, band/drums/melody volume, 88-key scrolling keyboard with mini-map, split, chord modes, chord memory |
| — | **Record** (new) | Band take, microphone/instrument onto an audio track, note overdub, replace/overdub, punch in/out, gentle quantize, count-in, other takes (comping) |

Every screen also shows one sentence explaining what it is for; tap the sentence to hide it.

## Capabilities added in round 3

- Arranger engine on the audio thread: styles follow the left-hand chord (fingered or one finger), sections change on exact ticks, sync start, rubato.
- Recording from the Play screen: each band part becomes its own track, and the right hand gets a melody track named after its instrument.
- Takes and comping: replacing a take keeps the earlier one, which you can bring back; loop passes become separate takes.
- Punch in/out on the loop region; gentle (50%) or tight quantize of a new take.
- MIDI export with quarter tones.
- First-run guide that ends with your own recorded take.
- Measured touch-to-sound latency (Settings).
- Instrument range test by touch (`docs/RANGES.md`).

## Round 4: v0.1.12 → this version

Nothing that existed in v0.1.12 was removed: every screen, tab, instrument preset id, style id, rhythm,
button and setting is still there. Two leftover Play-screen rows (chord tools, balance sliders) moved into
the Play screen's **More** drawer, which holds every one of their controls. `AppScreensTest` now opens
20 screens plus the More drawer and the search sheet, in Hebrew and English, portrait and landscape, dark
and light, and fails on any cut-off text.

| In v0.1.12 | In round 4 | Changed |
|---|---|---|
| Play screen: instrument, style, Start/Stop, tempo, Intro, A-D, Fill, Break, Ending, Sync, record, three volume sliders, chord tools, keyboard | **Play**: a row of one-tap **scenes** and a search button on top; instrument, style, chord (or, in a maqam, the maqam and its modulation), Record, **More**; A-D, Fill, Ending, Start; octave and mini-map; keyboard | Tempo + tap tempo, left-hand mode, split, hold chord, balance, Intro, Break, Sync, hall, save scene moved into the **More** drawer, each with one sentence of explanation. A "loading piano…" note while recordings load |
| — | **Scenes** (new): Hasidic wedding, slow nigun, Mizrahi Rast, dabke, piano solo, pop, jazz, classical takht, oud taqsim, qanun taqsim, Levantine wedding, sama'i, muwashshah, modern Mizrahi; plus your own saved scenes | One tap sets instrument, style, tempo, maqam, balance and hall, and band scenes start playing (tested: first sound 3-5 ms after the tap) |
| — | **Search** (new, Play and Create): scenes, instruments, styles, rhythms, maqamat (Hebrew, Arabic, English and alternate spellings), projects and screens; with an empty query, favourites and recents | |
| — | **Make a song** (new, Create): style → chords (picked or played) → form (intro/verse/chorus, or for oriental styles taqsim, sama'i, longa, bashraf, muwashshah, dulab) → melody → a full song in the studio and a WAV | |
| — | **Modulation sheet** (new, Play): the usual modulations from the current maqam and the way home; the band moves on the next bar line without stopping | |
| Maqam & tuning | Same screen, plus a **maqam page** per maqam (30): degrees on a keyboard and an oud neck, ajnas, ghammaz, sayr, phrases, play the scale or a phrase; tuning schools (Levantine, Egyptian, Iraqi, Turkish); per-degree fine tuning saved with the project | |
| Rhythms (270) | Same, plus **ornament layers** per rhythm (ka, tek-ka, rolls, riq shakes, sagat, claps) and two new wedding rhythms (272 in all) | |
| Instruments | Same screens; 18 sample packs instead of 5 (piano 12 velocity layers, recorded drum kit, solo violin, cello, upright and electric bass, steel and nylon guitar, trumpet, tenor and alto sax, accordion, recorded qanun and ney notes); physical models of oud, qanun, ney, Arabic violin, kamancheh rebuilt; new katem | Every old preset id still loads; where a recording replaced a model, the model stays under a `.model` id |
| Mix | Same, plus a **reverb space** picker (room, small hall, wedding hall, synagogue (stone chapel), plate, classic) with pre-delay and width | Projects saved before round 4 now open with the small hall instead of the old algorithmic reverb; "Classic" brings the old one back |
| Settings | Same, plus **sound for** speaker / headphones / automatic, the audio thread's peak load, MMAP, voices faded to make room, and memory of the instrument recordings | |
| Last screen | The app reopens on the tab you were on | |

## Round 5: v0.1.16 → this version

Nothing was removed. Changes per place:

| In v0.1.16 | In round 5 |
|---|---|
| Play screen, one layout stretched for both orientations | Landscape has its own layout (keyboard over most of the screen, thin control strip, quarter-tone row, chord buttons on the left); portrait keeps its structure with the new rows; true full screen in landscape; rotation keeps the music playing |
| Left-hand chords on the keyboard (default) | Chord buttons are the default; left-hand chords (full / one finger) unchanged and selectable; an install that used them keeps them |
| — | Quarter-tone buttons, marked quarter-tone keys, maqam keyboard, 24-tone keyboard, bend range |
| — | Chord track (Studio → Arrange: chord names on the ruler, an editor, play the band again from it) |
| Tab rail always visible | In landscape Play it opens from a "Screens" button (overlay); everywhere else unchanged |
| Settings | Adds the touch curve (Light / Normal / Firm) |
| Styles and rhythms | Same ids, same names (takht now spelled טאח'ת); they sound different now (see CHANGELOG) |

## Round 6: v0.1.19 → this version

Nothing was removed: `NothingRemovedTest` compares every preset, style, rhythm, maqam, scale and screen id
with a list made on v0.1.19's code (all 608 present). New places:

| In v0.1.19 | In round 6 |
|---|---|
| — | **Hum** (Home, search): hum or open a recording → song |
| — | **My instruments** (Instruments, search): record → playable instrument |
| — | **Live** (Home tile, Play → More): stage screen, setlists, memories |
| Play screen | Adds the listen chip (accompanist), "band follows me" switch, glide switch, "More keys", octave strip, follow-hand scrolling |
| Composer | Adds tradition forms (taqsim path, longa, sama'i, freylekhs, slow nigun) and "continue my phrase" |
| Studio | Adds vocal correction and harmonies, clip zoom/split/nudge, automation lanes, one-tap mastering, pen draw |
| Projects | Adds History (versions), Back up all, Import backup |
| Settings | Adds the startup trace |

## Round 6: the camera and the S Pen as extra instruments

| What | Where | Measured / tested |
|---|---|---|
| Air readiness strip: permission, camera + hand model, light (brightness and contrast), hand (count and detector confidence), fps and detection ms, keyboard placed; and which fingers are down (playing fingers by name and note, resting ones as a count) | **Instruments** → Air, under the picture | `DiagnosticsReadinessTest` (contrast from a frame buffer, light verdicts, fps/detection EMA, readiness levels) |
| Key names on the air keyboard with the project's quarter tones (E½♭ in Rast), a 0.3 s hit flash on the struck key, rings on fingers that are down | Air overlay | `AirPipelineTest`, `AirOverlayShotTest`, docs/screenshots/air/ |
| Early trigger (latency compensation), 0-40 ms, default 20: a fast finger plays when its extrapolated depth reaches the key | Air → Keys | Replayed fixture `three_taps.lm`: mean onset after the true contact 55.3 ms at 0 ms, 44.2 ms at 10, 21.9 ms at 20 (one note per tap, same keys); jitter and slow lowering still silent at 20 and 40 ms |
| Record hand motion (10 s of landmarks, no picture) and share as text; the tests replay such files | Air → bottom of the panel | `LandmarkLog` round trip in `AirPipelineTest` |
| Pen draw mode in the piano roll: a pen line becomes notes in the scale or maqam (quarter-tone degrees, ascending/descending form by direction), pressure is velocity, a pause re-strikes; in a volume/pan/filter lane a smoothed, simplified curve; hover shows the degree under the pen. Fingers keep scrolling/zooming; without any pen seen, one finger draws | **Studio** → Edit (piano roll) → Pen draw; also in search | `PenDrawTest` (contour → notes, forms, pressure, pause, automation, synthetic stylus MotionEvents), `PenDrawUiTest` (real roll, stylus events through Compose), docs/screenshots/pen/ |

Not testable without a phone: real MediaPipe landmarks and camera timing (the fixture is synthetic), S Pen hover delivery on One UI, how 20 ms early trigger feels with real fingers.
