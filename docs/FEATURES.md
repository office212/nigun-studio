# Screens and capabilities: 0.1.9 → round 3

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
