# A/B listening files

## Round 7: the existing instruments (docs/SOUND_R7.md)

`docs/audio/r7-ab/`: one passage per preset this round changed, `<preset>-v0120.mp3` (v0.1.20's engine
and presets) and `<preset>-r7.mp3`, both at -18 LUFS (`levels.md`); the probes' measurements of both
sides in `audit-v0120.tsv` / `audit-r7.tsv`. `docs/audio/r7-ab/band/`: the four round-6 band demos
(hasidic-wedding, dabke, takht, wedding-evening) as published (`-v0120`, decoded from their 160 kbps MP3)
and re-rendered this round (`-r7`), both at -18 LUFS. Script: `scripts/demos/render_ab_r7.sh`.

## Round 6: four versions, and the scenes' balance

`docs/audio/r6-ab/`: round 5's passages again (R4DemoSpec's piano, strings, drums and four band
passages; OrientalDemoSpec's oud, qanun, ney, Arabic violin, kamancheh, santur and buzuq phrases),
every side at -18 LUFS as in round 5, with a fourth side:

- `v0112`, `v0116`: as round 5;
- `v0119`: release v0.1.19 (a0fb241, round 5 merged), presets frozen in
  `scripts/demos/specs/r4-v0119.spec` and `oriental-v0119.spec`;
- `after`: this round (oud, ney, Arabic violin and kamancheh changed; docs/SOUND_RANKING.md, round 6).

One command: `scripts/demos/render_ab_r6.sh` (round 5's script with the output directory as an
argument and `WITH_V0119=1`). Measurements of every file in `docs/audio/r6-ab/levels.md` (every side
at -18.0 LUFS except the drums at -19.2; clicks: 0 on every `after` and `v0119` file).

The band passages use the demo's own mix, not a scene's, so the dabke passage sounds the same in
v0119 and after: the scenes' new balance is in **`docs/audio/r6-ab/scenes/`**:
`scene-<dabke|rast|takht|levant_wedding|samai|pop>-<v0119|after>.mp3`, SceneBalanceTest's "mix" take
(the scene loaded as one tap loads it, the same melody on its instrument, the master chain on), the two
sides matched to -18 LUFS so that only the balance differs (`scenes/levels.md`).

Listen for: the oud (a fuller low end, a longer ring, less 1-2 kHz box), the ney (a stronger octave
partial: less hollow, more "ney"), the tarab violin and the kamancheh (body), and in the scenes the
melody in front of the band.

## Round 5: loudness-matched, three versions

Round 4's files below differ in loudness between the sides (up to 4 LU), and a louder file tends to
sound "better". Round 5 renders **the same passages** (R4DemoSpec's piano, strings, drums and four
band passages; OrientalDemoSpec's oud, qanun, ney, Arabic violin, kamancheh, santur and buzuq phrases)
with **three** versions, each through its own engine, sample packs, presets and default master chain:

- `v0112`: release v0.1.12 (c8dcafe), the same "before" as round 4;
- `v0116`: release v0.1.16 (0328bdd), the version the user last heard (presets frozen in
  `scripts/demos/specs/r4-v0116.spec` and `oriental-v0116.spec`);
- `after`: this tree.

Then every side of a passage is set to the **same integrated loudness, -18 LUFS** (ITU-R BS.1770,
gated) by a plain gain, and the whole passage is set lower together if any side would peak above
-1 dBTP (true peak, 4x oversampled): no limiting, no clipping, the sides stay matched
(`scripts/demos/loudmatch.py`). 192 kbps MP3, `docs/audio/r5-ab/<passage>-<side>.mp3`; the
measurements of every file are written next to them in `docs/audio/r5-ab/levels.md`.

**One command** (from the repository root; runs the two export tests through Gradle, builds the
three engines, renders, matches, encodes and measures):

    scripts/demos/render_ab_r5.sh

**Status:** the scripts are ready and were run on this branch (levels.md is that run: every side of
every passage at -18.0 LUFS, except the drums passage at -19.2 LUFS, lowered together because
v0.1.16's and this tree's drums peak at -1.0 dBTP there; clicks: 0 on every v0116 and after file,
1-23 on v0112's as in round 4). **The MP3s are not committed from this branch**: the lead re-renders
after all round-5 branches are merged (the drums, styles and quarter-tone changes land in other
branches and change these passages), with the command above.

What the files can and cannot show: the band passages use R4DemoSpec's own mix (part volumes and a
lead at -2 dB), not the Play screen's new default mix (BandMix, measured separately in
[SOUND_RANKING.md](SOUND_RANKING.md) section 5); velocities are the demo's (0.55-0.95), so the new
velocity law shows as a wider dynamic inside each passage, not as a level difference (the levels are
matched).

## Round 4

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
