# Playing ease: the Play screen measured before and after

The request: make playing easier, like other keyboard apps, by improving what exists (no new features).
Everything below is measured by `PlayingEaseTest` (app/src/test/java/studio/nigun/ui/perform/PlayingEaseTest.kt)
through the real app at the Galaxy S25 Ultra's size (891 × 411 dp landscape, 411 × 891 dp portrait, 560 dpi;
1 dp = 0.179 mm), in Hebrew and English. The flows are done with real clicks and checked against the app's state,
so a tap count is what a player does. Run it with `EASE_PHASE=before` on the old code to get the "before" files.

Screenshots: `docs/screenshots/ease/<before|after>-<he|en>-<land|port>-<dark|light>-<first-run|play>.png`, plus
`-dark-rast.png` (in a maqam) and, after, `-dark-more.png` (the More drawer at its new Keyboard item).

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

## Friction table, before → after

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

- **Taps to reach a maqam from a western style (3)**: one tap on a maqam scene does it (with that scene's band and
  instrument); a shortcut that keeps your instrument would be a new feature.
- **Quarter-tone sharps under 48 dp**: the piano-shaped row is the layout oriental keyboards use and players know;
  making the sharps 48 dp would need a row about 80 dp high and take that from the keyboard. They grew 3–8 dp instead.
- **Landscape keyboard**: already 9.5 mm keys at 52 % of the height; the control rows were not shrunk below 48 dp.
- **The 7.8 sp "24 quarter tones" label in the English landscape layout switch** (it shrinks to fit its 68 dp
  segment): readable at 560 dpi, and widening the switch would narrow the octave map.
- **First-run guide**: it already leads to playing and recording in 5 steps and can be skipped; unchanged.
- **Sound, presets, engine**: another worker's scope.
