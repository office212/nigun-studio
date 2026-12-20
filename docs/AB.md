# A/B listening files (round 4)

Same notes, same tempo, same tuning: **before** = v0.1.12 (its own engine, presets and samples, rebuilt
from the tag), **after** = this version. Rendered offline by the scripts named below, through each side's
default master chain, 128 kbps MP3. Nobody listened to these before you: the numbers are measurements.

Loudness differs between the sides (shown below) because each side plays through its own presets and
master chain. A louder file tends to sound "better"; if you want a fair comparison, set your volume by
ear for each pair.

| Passage | Files | Before: LUFS / dBTP / clicks | After: LUFS / dBTP / clicks |
|---|---|---|---|
| Piano (C Am F G ×2, 80 bpm) | `audio/r4-ab/piano-*.mp3` | -18.5 / -2.9 / 0 | -19.9 / -5.3 / 0 |
| Strings (8 chords, 72 bpm) | `audio/r4-ab/strings-*.mp3` | -14.1 / -1.1 / 0 | -14.3 / -1.6 / 0 |
| Drums (8 bars with fills, 100 bpm) | `audio/r4-ab/drums-*.mp3` | -16.0 / -0.8 / 19 | -19.3 / -1.1 / 0 |
| Hasidic wedding (band + clarinet, Ahava Rabbah, 138 bpm) | `audio/r4-ab/hasidic-wedding-*.mp3` | -14.8 / -0.7 / 0 | -14.7 / -1.1 / 0 |
| Mizrahi wedding in Rast (band + Arabic violin, 128 bpm) | `audio/r4-ab/mizrahi-rast-*.mp3` | -14.0 / -0.9 / 7 | -14.5 / -1.1 / 0 |
| Classical takht (Bayati, 96 bpm; before: v0.1.12's closest style, oriental.hijaz) | `audio/r4-ab/takht-*.mp3` | -16.8 / -0.9 / 5 | -16.7 / -1.1 / 0 |
| Dabke (Bayati, mizmar lead, 132 bpm) | `audio/r4-ab/dabke-*.mp3` | -16.1 / -0.9 / 1 | -14.8 / -1.1 / 0 |
| Oud solo (Rast taqsim line, tremolo, slides) | `audio/oriental/oud-*.mp3` | -18.9 / -6.6 / 20 | -21.4 / -7.5 / 0 |
| Qanun solo (runs, two-hand tremolo, octaves) | `audio/oriental/qanun-*.mp3` | -16.5 / -3.5 / 0 | -19.8 / -6.2 / 0 |
| Ney (Bayati, breath, grace notes, octave leap) | `audio/oriental/ney-*.mp3` | -18.6 / -11.5 / 0 | -19.8 / -13.8 / 0 |
| Arabic violin (tarab slides, double stops) | `audio/oriental/violin-arabic-*.mp3` | -15.8 / -6.1 / 7 | -19.7 / -9.2 / 0 |
| Kamancheh, santur, buzuq | `audio/oriental/*-*.mp3` | see `docs/ORIENTAL_MODELS.md` | 0 clicks each |
| Percussion grooves: maqsum, baladi, saidi with tabl, riq (synthesised strokes only, both at -18 LUFS) | `audio/percussion/*-*.mp3` | | see `docs/PERCUSSION.md` |
| Whole dabke and a bashraf over the takht (new side only) | `audio/takht/*.mp3` | | see `docs/TAKHT.md` |

"Clicks" is `scripts/oriental/clicks.py`: a sudden jump of high-frequency energy. It was written for
plucked strings, so on drums it also flags some genuine hard attacks; the counts are comparable between
the sides, not absolute.

Re-render:

    ./gradlew :app:testDebugUnitTest --tests 'studio.nigun.sound.R4DemoExportTest' --tests 'studio.nigun.sound.OrientalDemoExportTest'
    scripts/demos/render_r4.sh
    scripts/demos/render_oriental.sh
