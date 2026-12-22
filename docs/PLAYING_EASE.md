# Playing ease: the Play screen measured before and after

The request: make playing easier, like other keyboard apps, by improving what exists (no new features).
Everything below is measured by `PlayingEaseTest` (app/src/test/java/studio/nigun/ui/perform/PlayingEaseTest.kt)
through the real app at the Galaxy S25 Ultra's size (891 × 411 dp landscape, 411 × 891 dp portrait, 560 dpi;
1 dp = 0.179 mm), in Hebrew and English. The flows are done with real clicks and checked against the app's state,
so a tap count is what a player does. Run it with `EASE_PHASE=before` on the old code to get the "before" files.

Screenshots: `docs/screenshots/ease/<before|after>-<he|en>-<land|port>-<dark|light>-<first-run|play>.png`, plus
`-dark-rast.png` (in a maqam) and, after, `-dark-more.png` (the More drawer at its new Keyboard item).

## Pass 2: maqam first (the user's own case: Umm Kulthum, "Alf Leila wa Leila")

The first pass measured mostly the western case. In a maqam the Play screen was still too dense, and reaching a
maqam was hard: the app opens in A minor with a pop band, and getting to Bayati took 3 taps through the style picker
(which also changed the band). The tuning itself was already correct; the problem was getting to it. Pass 2 measured
the maqam case and changed what was in the way, still using only existing controls. "Before" is origin/main
(25b479c), measured with the same test (`EASE_PHASE=main` on a checkout of it). Extra screenshots:
`docs/screenshots/ease/<before|after>-<tag>-<dark|light>-rast-playing.png`, `after-<tag>-dark-maqam-sheet.png`,
`instruments-<he-land|en-port>-<rast|bayati>.png`.

### Rast: keyboard and rows above it (Mizrahi-in-Rast scene, band playing; same with the band stopped)

| | he port | en port | he land | en land |
|---|---|---|---|---|
| Keyboard height | 212 → **435 dp** | 196 → **435 dp** | 215 → **225 dp** | 215 → **225 dp** |
| Share of the screen height | 24 → **49 %** | 22 → **49 %** | 52 → **55 %** | 52 → **55 %** |
| Control rows above the keys | 10 → **6** | 10 → **6** | 3 → 3 | 3 → 3 |

Targets: portrait at least 40 % and at most 6 rows. **Both met.** Landscape gained only 10 dp. The three control
rows were already at the 48 dp minimum, and the only further gain would be hiding the scenes row while the band
plays, which moves the keys under the fingers the moment Start is pressed. The 10 dp come from tighter spacing and
a 22 dp rail (was 26).

### Maqam taps (PlayingEaseTest, he + en, land + port; the same counts in all four)

| Flow | Before | After |
|---|---|---|
| Cold start (A minor, pop) → Bayati, instrument kept | 3 taps through the style picker, which changed the band too; or 1 scene tap, which changed the instrument | **2 taps** (maqam button, Bayati). Instrument kept. E retuned to −49 c and marked ½♭ at once |
| Any maqam, from any style | only in a maqam (the button showed only there) | **2 taps**: the maqam button is in every style |
| Back to a plain scale | style picker → a western style | **2 taps** (maqam button, Minor/Major) |
| → Farahfaza (Nahawand on G) | style picker / Maqam screen; tonic set by hand | **2 taps**, G set by itself; the sheet says "No quarter tones in this maqam" |
| Farahfaza → Rast → Farahfaza → Bayati → Farahfaza, band playing | the maqam button appeared only in a maqam; Farahfaza was not offered | **2 taps each**, on the next bar line, longest silence **0 ms** (C, G, D, G) |
| Tuning school | Screens → Maqam screen → scroll | **1 tap** in the maqam sheet: Bayati E½♭ −49.3 c (Levantine) → −60.0 c (Egyptian) |
| Same flows on the Instruments screen (piano, Pads & keys) | no maqam choice on that screen; the scale pill sat off-screen in landscape | **2 taps each** (maqam button first in its row, he-land and en-port) |

Pitch under the finger on the Instruments screen's drawn piano (InstrumentsMaqamTest; keys pressed on screen,
steady organ, pitch measured from the rendered sound): Rast E½♭ −45.3 c (table −45.4), B½♭ −36.5 c (table −36.4),
Bayati E½♭ −49.3 c (table −49.3). All within 0.1 c of the table; the limit was 3 c.

### What changed in pass 2
- **Maqam button in every style** (`pf.modulate`, Play screen). It shows the maqam or the plain scale. While a band
  that follows chords plays, the chord and beat lights stand beside it; before, that display took the button's
  place, and when stopped it showed only "—".
- **The maqam sheet** (the existing modulation sheet, reorganised):
  - search in three scripts;
  - the usual moves from the current maqam, with "back to …" first;
  - the common maqamat: Rast, Bayati, Hijaz, Kurd, Nahawand, Farahfaza, Saba, Sikah, Huzam, Ajam;
  - "All maqamat";
  - Major/Minor, to leave the maqam;
  - the tonic (12 buttons);
  - the tuning school (from the Maqam screen; the school of existing projects is unchanged).
  - With the band playing, a choice goes through the existing bridge/bar-line modulation. With the band stopped, it
    applies at once.
  - Five buttons a row in landscape, three in portrait.
- **Instruments screen** (`ui/screens/PlayScreen.kt`):
  - The scale pill became the maqam button (tag `scale`), first in its row, so it is visible without scrolling in
    both orientations. It opens the same sheet; both screens share the project's scale.
  - The drawn piano and Pads & keys draw the Play screen's large ½♭/½♯ marks. The other drawn instruments keep their
    own marks.
  - The Trill glyph no longer overlaps its label.
- **Portrait Play screen** (6 rows):
  1. scenes;
  2. instrument / style / maqam / More, with names on up to two lines (no more "ראסט · …" or "חתונה מזרחית …");
  3. A–D, Fill, Ending;
  4. Start, Record, octave ◀ map ▶;
  5. quarter tones;
  6. the chord buttons in one row (in a maqam: the centres, then the moves, then the maqam/chords choice).
- **Listen chip label**: "play…" / "נגן…" → "listening…" / "מאזין…".

### Moved in pass 2

| Control | Before (pass 1) | After |
|---|---|---|
| Listen (`pf.listen`), portrait | beside Start | More → "Listen to me" (same switch, `pf.drawer.listen`); landscape keeps the chip |
| Start / Record, portrait | own row with Listen | row with the octave buttons |
| Chords switch (`pf.padToggle`), portrait | octave row | top of the bend column (as in landscape) |
| Layout switch, portrait, in a maqam on Piano | on screen | More → Keyboard (on screen when a layout other than Piano is on) |
| Maqam / Chords choice of the pad (`pad.view.*`), portrait | own row above the pad | end of the pad's row (scroll) |
| Maqam moves of the pad, portrait | own second row | same row as the centres (scroll); also in the maqam sheet |
| One-line hint, portrait | a row above the scenes | over the keys until the first note |
| Chord name + beat lights (`pf.chord`) | in place of the maqam button | beside the maqam button while a chord-following band plays |
| Instruments screen scale pill (`scale`) | last in the row, display only | first in the row, opens the maqam sheet |
| Modulation sheet in More (`pf.drawer.modulate`) | only in a maqam | always |

## What other apps do (brief survey)

Common patterns in touch keyboards and arranger-keyboard apps (GarageBand's keyboard touch instrument guide,
store listings of Android/iOS arranger and oriental keyboard apps):

- the app opens on a playable keyboard; one big Start/Stop for the band;
- octave down/up buttons always on screen, arranged like the keys they move;
- sustain you can hold, and lock on (GarageBand: drag the sustain control sideways to lock it);
- glissando / pitch-glide modes for slide playing; scale and quarter-tone (maqam) tuning on oriental keyboards;
- recent and favourite sounds first in the sound picker;
- rarely-changed settings behind a menu, playing controls at hand; targets ≥ 48 dp (Android guideline).

Nigun Studio already had most of these (opens on Play, scenes, Start, octave buttons, glide, follow-the-hand, big keys,
quarter-tone buttons, a More drawer, recent styles). The audit below found where they were hard to use.

## Pass 1: friction table, before → after

(Pass 1 numbers, western case. Pass 2, above, changed the portrait layout again: Listen moved to More, and Start/Record now share the octave row.)

| Measure | he land | en land | he port | en port |
|---|---|---|---|---|
| Taps, cold start → first note (keyboard on screen at launch) | 0 → 0 | 0 → 0 | 0 → 0 | 0 → 0 |
| Taps, cold start → band playing (Start, or one scene) | 1 → 1 | 1 → 1 | 1 → 1 | 1 → 1 |
| Taps, change instrument (quick list) | 2 → 2 | 2 → 2 | 2 → 2 | 2 → 2 |
| Taps, back to an instrument played before (not in the quick list, Arabic violin) | 3 + 1 scroll → **2** | 3 + 1 scroll → **2** | 3 + 1 scroll → **2** | 3 + 1 scroll → **2** |
| Taps, western style → maqam style, instrument kept (style, maqam filter, style) | 3 → 3 | 3 → 3 | 3 → 3 | 3 → 3 |
| Taps, maqam → another maqam while the band plays | 2 → 2 | 2 → 2 | 2 → 2 | 2 → 2 |
| Tap targets on screen (besides keys, bend, sustain) | 46 → 46 | 46 → 46 | 55 → **52** | 54 → **51** |
| … of them under 48 dp | 17 → **6** | 18 → **7** | 15 → **7** | 14 → **6** |
| Octave ◀ ▶ buttons | 48 × 44 → **48 × 48** dp | same | same | same |
| Keyboard-layout switch segments (Piano / Maqam notes / 24) | 34 dp → **48 dp** high (6.0 → 8.6 mm) | same | same | same |
| A B C D buttons (landscape) | 44–45 → **≥ 48 dp** wide | same | — | — |
| Chords on/off switch | 46 → **52 dp** wide | same | 44 → **48 dp** high | same |
| Quarter-tone ½♭/½♯ buttons on the sharps | 33 × 28 → 33 × **31** dp | same | 32 × 28 → 32 × **36** dp | same |
| Quarter-tone reset | 44 → **48 dp** wide | same | same | same |
| Listen switch (portrait) | — | — | 96 × 44 → **≈ 99 × 58 dp** | same |
| Tempo − / + (drawer, tempo menu, Live stage) | 44 → **48 dp** | same | same | same |
| Octave-up button on the high side of the keys | **no** (mirrored in Hebrew) → yes | yes → yes | **no** → yes | yes → yes |
| Keyboard height, portrait, before the first note | — | — | 252 → **289 dp** (28 → 32 % of the screen) | 236 → **273 dp** (26 → 31 %) |
| Keyboard height, portrait, once you have played | — | — | 252 → **312 dp** (45 → 56 mm, 35 %) | 236 → **312 dp** |
| Keyboard, landscape | 645 × 215 → 639 × 215 dp; keys 9.6 → 9.5 mm | same | — | — |
| A hint covers the upper keys (landscape) | until Start → **until the first note or Start** | same | — | — |
| Text labels on screen | 56 → 56 | 56 → 56 | 71 → **68** | 70 → **67** |
| Sustain can be kept on without holding a finger on it | no → **yes** (slide off it; tap to let go) | same | same | same |
| Chords on/off survives a restart | no → **yes** | same | same | same |

The remaining targets under 48 dp: the five quarter-tone sharps (drawn as the black keys of a small piano, the layout
oriental arranger keyboards use; 31–36 dp tall, the naturals under them are 48–49 dp wide and 52–60 dp tall); a scene
chip or a landscape chord button counted while half scrolled out of its row (full size once scrolled in: scene chips are
48 dp high, landscape chord buttons 86 dp wide); and in portrait the last chord button of a row of seven, 47 × 58 dp
(the chord grid was left as it is).

## What changed, per screen

**Play screen, both orientations**
- Octave ◀ ▶ and the map of the 88 keys between them always run left to right, as the keys do; in Hebrew ◀ (down)
  used to sit on the right and ▶ (up) on the left, so "up" was on the low side of the keyboard. In landscape the whole
  row (layout switch, octave, quarter tones) is left to right like the keyboard under it.
- All playing controls ≥ 48 dp: octave buttons 48 × 48, layout-switch segments 48 high, A–D ≥ 48 wide (landscape
  weights moved from the instrument/style chips to the section buttons), chords switch 52 wide, quarter-tone reset
  48 wide, quarter-tone naturals 48 wide, tempo − / + 48.
- The one-line hint ("Pick a scene or press Start…") goes once you have played a note; in landscape it lay over the
  upper third of the keys until the band started, in portrait it took two lines for good.
- Sustain: still a hold-to-sustain button; now sliding the finger off it (about 24 dp) keeps it on ("held", brass) and
  the next tap lets go, as GarageBand's lockable sustain. Taller (52 → 56 dp).
- The chords on/off choice is remembered across restarts (Prefs `perform.chordPad`).
- The layout switch's unselected labels were dark text on a dark well in the light theme (unreadable); now on the
  normal button surface.

**Play screen, portrait**
- A B C D, Fill and Ending in one row (A–D ≈ 52 dp each, Fill/Ending ≈ 82 dp); Start/Stop (large), Record and Listen
  in the row under it. Before: A–D, then Fill, Ending, Record, Start; Listen sat beside the octave map.
- The octave row now holds the chords switch (before: the layout switch and the chords switch had their own row).
- The keyboard-layout switch shows on the Play screen while you play in a maqam, or whenever a layout other than the
  piano is chosen; otherwise it is in More → Keyboard. The quarter-tone row stays on screen and is taller (52 → 60 dp).
- Net: the keyboard is 289 dp high at once and 312 dp after the first note (before 252 dp).

**Instrument picker**
- The instruments you played last (the app already kept them, up to 8, for search) come first in the first tab, now
  named "Recent and favourites" / "אחרונים ומועדפים"; the fixed favourites follow. Going back to an instrument from
  another family: 2 taps instead of 3 and a scroll.

**More drawer**
- New item "Keyboard" (מקלדת) with the same layout switch (tags `kb.*`); when the switch is already on the Play screen
  the item names the current layout instead (one switch on screen at a time).

**Live stage**
- Tempo − / + 44 → 48 dp; the tempo row 44 → 52 dp in portrait; the shared layout switch and quarter-tone row got the
  sizes above.

## Where every moved control now lives

| Control (tag) | Before | After |
|---|---|---|
| Listen switch (`pf.listen`), portrait | beside the octave map | beside Start and Record |
| Fill (`pf.fill`), Ending (`pf.ending`), portrait | row with Record and Start | row with A B C D |
| Record (`pf.record`), Start (`pf.start`), portrait | row with Fill and Ending | own row with Listen; Start first and largest |
| Chords switch (`pf.padToggle`), portrait | row with the layout switch | row with the octave buttons |
| Layout switch (`kb.PIANO`, `kb.MAQAM`, `kb.QUARTER24`), portrait | always on screen | on screen in a maqam or when not on piano; always in More → Keyboard |
| Layout switch, landscape | row 3, right end in Hebrew | row 3, left end in both languages (the row runs like the keys) |
| Octave buttons (`pf.octDown`, `pf.octUp`) in Hebrew | mirrored (up on the left) | down left, up right |

Nothing was removed: every control and every action is still on the Play screen or one tap away in More, as before.
NothingRemovedTest (preset, style, rhythm, maqam, scale and screen ids) passes.

## Deliberately not changed

- **Taps to reach a maqam from a western style (3, pass 1)**: done in pass 2 (2 taps, see above).
- **Quarter-tone sharps under 48 dp**: the piano-shaped row is the layout oriental keyboards use and players know;
  making the sharps 48 dp would need a row about 80 dp high and take that from the keyboard. They grew 3–8 dp instead.
- **Landscape keyboard**: already 9.5 mm keys at 52 % of the height; the control rows were not shrunk below 48 dp.
- **The 7.8 sp "24 quarter tones" label in the English landscape layout switch** (it shrinks to fit its 68 dp
  segment): readable at 560 dpi, and widening the switch would narrow the octave map.
- **First-run guide**: it already leads to playing and recording in 5 steps and can be skipped; unchanged.
- **Sound, presets, engine**: another worker's scope.
