# Visual identity

One look across the app: the warm graphite (dark) and ivory-and-walnut (light) palettes that were
already there, now with shared measures, one work-panel style for the studio screens, the Arabic
name beside every maqam, jins and iqa', and one Hebrew voice. Landscape is the playing mode;
portrait stays comfortable. Every button still does what it did; no feature was removed.

Before images: `docs/screenshots/identity/before/` (copied before regenerating). After images: the
regenerated screenshots in their usual folders.

## The system

| Piece | Where | What |
|---|---|---|
| Colours | `ui/theme/Palette.kt`, `C` in `Theme.kt` | unchanged palettes; new `C.onSage` (ink on the green "go/on" fill: dark ink in dark theme, ivory in light) |
| Measures | `ui/theme/Tokens.kt` | `Dim` spacing steps (4/6/8/12/16), gutter 12, radii small 8 / medium 10 / large 14, touch 48 / 56, toolbar 56; `Shapes.small/medium/large` |
| Work panel | `ui/components/WorkPanels.kt` | `WorkPanel`: thin header strip (brass tick, title, controls at the end), hairline, dense body. `WorkToolbar`: one row of 48 dp controls on the surface tier with a hairline under it. `ToolbarLabel` |
| Names | `ui/theme/Names.kt` | `Names.maqam(m, hebrew)` = "ראסט · راست" / "Rast · راست"; `Names.withArabic(local, ar)` for jins, iqa' and scale names. The Arabic always comes from the data (`Maqamat`, rhythm library), never from a translated string |

Corner radii: 139 hand-written radii (8, 10, 12, 14, 16, 18 dp) on the screens now use the three
`Shapes`; `Modifier.panel()` defaults to the medium radius. Drawn instruments keep their own shapes.

## By screen

- **Studio (Arrange, piano roll, step sequencer)**: the top tool rows and the selected-clip action
  row are `WorkToolbar`s (surface tier, hairline, the same 6 dp rhythm), so the three editors read
  as one tool.
- **FX, Record, Export, Calibration, About** (everything built on `MxCard`): cards became work
  panels with a header strip; the on/off switch sits in the strip. EQ band buttons take the theme's
  accents (they were dark-theme colours on ivory too); the handles in the dark display well keep
  the bright hues.
- **Hum**: the result is a column of work panels (what was heard + the note strip and the fix hint;
  style; maqam/scale and tonic; tempo and transpose with "straighten the timing"; band, melody
  instrument and repeats) instead of loose section titles. The hint above the screen is shorter
  (it no longer comes close to its two-line limit in English portrait).
- **Play / Live**: Start/Stop read **התחל / עצור** in Hebrew (they were English); the text on
  the green and red buttons, the record button, glide, pad and sustain uses theme ink instead of
  white (white on the dark theme's light green was hard to read). The tap-tempo button is
  translated (**הקש**).
- **Maqam names everywhere**: the scale picker, Play's scale pill, the Play screen's maqam chip
  (it used to drop the Arabic), the modulation sheet, the Live song's key note, the Listener chip
  and card, the Hum results, the composer, search, the Maqam screen (title, both ajnas, modulation
  targets, saved tunings), the style picker's maqam filter. Hebrew strings used to carry their own
  Arabic in brackets with a different spelling (رست against the data's راست); those brackets are
  gone and the data's spelling is shown everywhere, in English too.
- **Rhythms**: each iqa' shows "name · Arabic" in its title (the Arabic used to sit in a separate
  small line), the other language below.
- **Hebrew voice**: every Hebrew string now speaks in the singular imperative like the rest of the
  app: Hum (זמזם, שיר, שנה, נסה, החזק), Live (החזק, לחץ, גרור, הוסף, חבר, תן), Mix/Settings/
  Calibration (הוסף, גרור, צבוט, פתח, חבר, ודא, בחר, העבר, נסה, מדוד, הגבר, הצמד, קרב, הקש),
  Rhythms, Home, Maqam and Play (גרור, בחר, ראה); "שלכם" → "שלך". טאח'ת and ½♭/½♯ were already
  consistent.

## Before / after

| Before | After |
|---|---|
| ![](screenshots/identity/before/screens_he-land-light-perform.png) | ![](screenshots/screens/he-land-light-perform.png) |
| Play, Hebrew, light: "Start" in English, white on green | התחל, theme ink |
| ![](screenshots/identity/before/live_s25-he-land-live-rast.png) | ![](screenshots/live/s25-he-land-live-rast.png) |
| Live, Rast: English Start, key note without the Arabic | התחל; "ראסט · راست · C · 124 BPM" |
| ![](screenshots/identity/before/en-port-dark-fx.png) | ![](screenshots/identity/after/en-port-dark-fx.png) |
| FX: loose cards | work panels with header strips |
| ![](screenshots/identity/before/screens_he-port-dark-record.png) | ![](screenshots/screens/he-port-dark-record.png) |
| Record | the same blocks as work panels |
| ![](screenshots/identity/before/hum_02-rast-detected.png) | ![](screenshots/hum/02-rast-detected.png) |
| Hum result: section titles over loose rows, plural Hebrew | work panels, singular Hebrew, Arabic beside the maqam |
| ![](screenshots/identity/before/studio_10-piano-roll-empty.png) | ![](screenshots/studio/10-piano-roll-empty.png) |
| Piano roll toolbar on the background | toolbar on the surface tier with a hairline |
| ![](screenshots/identity/before/maqam_he-rast.png) | ![](screenshots/maqam/he-rast.png) |
| Maqam screen | Arabic beside both ajnas and every modulation target |
| ![](screenshots/identity/before/screens_en-port-light-rhythms.png) | ![](screenshots/screens/en-port-light-rhythms.png) |
| Rhythms | "Maqsum · مقسوم" in the title |
| ![](screenshots/identity/before/listen_01-card-bayati-he.png) | ![](screenshots/listen/01-card-bayati-he.png) |
| Listener card | the data's Arabic spelling |

## Not done yet

- Instruments have no Arabic names in the data or docs, so none are shown (no spellings were
  invented). Adding an `ar` field to `Presets` would let the instrument picker show them.
- The Composer (genre mode), Settings and My instruments keep their section-title layout (radii and
  panels follow the tokens, the structure is unchanged).
- The mixer's channel strips were already a dense console and were left as they are.
