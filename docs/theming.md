# Theming CasaAmp

This guide describes how CasaAmp gets its appearance, for someone who has not read the code. Settings, Appearance, Look holds four choices, each on its own:

| Row | What it decides | Choices today |
|---|---|---|
| **Colours** | where the whole app's colours come from | Dynamic (the artwork in view) |
| **Home** | how Home is laid out | Standard |
| **Now playing** | how now playing is laid out | Cover (the artwork, large), Vinyl (a record on a turntable) |
| **Library** | how Library is laid out | Standard |

Under them lies one theme for the whole app: its surfaces, backdrop, corner sizes, and the palette the colours come from. The looks all wear it.

## Choices

A choice is an entry of `ColorSource`, `HomeLook`, `NowPlayingLook` or `LibraryLook` in `core/.../core/theme/Looks.kt`. It is stored on the device, not per account, in the preferences `color_source`, `home_look`, `now_playing_look` and `library_look` as the entry's name in lower case; a stored value the app does not know shows the first one. `NowPlayingScreen` and `NowPlayingArt` take the look as a parameter. Nothing branches on the other three, as each has one entry.

A single stored `theme` used to cover the whole app. `Preferences` splits it once: `vinyl` becomes the Vinyl look of now playing, anything else leaves every choice at its first entry, and the old key is removed.

The looks of now playing:

- **Cover**: the large artwork fills the left of the screen at full height and fades into the backdrop to the right and the bottom. The title, details, progress bar and buttons sit over its lower part, and the lyrics take the right half. When there are no lyrics, or they are switched off, the artwork stands in the middle, fading away on both sides, with the details centred under it. A shade behind the title, as strong as the part of the artwork under it needs, keeps the secondary text at 4.5:1; it eases in over a quarter of the screen's height, so its start is no line. Over an artwork backdrop the shade is black; over a tonal backdrop it has the backdrop's own colour at each height, so it melts into the gradient, and its strength is worked out against the lightest point of the gradient under the text.
- **Vinyl**: a turntable drawn in code, seen from above and close by, filling the left half of a 16:9 screen from edge to edge: a plinth in the theme's surface tones, a platter, and a black record on it, larger than the screen is tall, so it runs off the left, top and bottom edges. The artwork is the record's label, with the title and artist lettered around it. The label and lettering turn once every five seconds while music plays (slower than a real record, which looked too fast on a TV). A tonearm with a counterweight, a headshell and a cartridge comes down from a round base at the top right of the plinth, with an armrest and a cue lever beside it; the rest of the plinth is bare. When music plays it swings onto the record, its stylus in the outer grooves, and creeps inward with the track in steps of a quarter of a degree, stopping short of the label; when it stops the arm returns to an armrest beside the platter (at once with "reduce effects"). In fractions of the screen's height, the record's diameter is 1.2, its centre is 0.16 from the left and 0.49 from the top, and the label is 0.526 of the record. The label is drawn at 90% over the vinyl and has a faint edge, so a white cover does not glare and a black one can be told from the record; with no artwork it has the palette's `fill`. The record, its label's size, the lettering, the arm and the plinth's finish are adapted from Mochy Music's turntable drawing (GPLv3, credited in the files and in `NOTICE`). The title, details, progress bar and buttons sit in the right half, with the lyrics between the title and the progress bar, smaller than in Cover and hidden while the buttons or a message show. Without lyrics the title moves to the middle of the column while the buttons are hidden.

A change of look keeps the screen, the back stack, open panels and the loaded artwork. Focus stays where it was, with one exception: on now playing with the controls shown, the new arrangement replaces the old one, so focus moves to its play button. With a panel open, focus stays in the panel, and closing it returns focus to the button that opened it, in whichever arrangement is shown.

### Add a look or a colour source

1. Add an entry to its enum in `Looks.kt`.
2. The compiler then points at each `when` to complete: its words in `LookSetting.kt` (`words`, with a line saying how it differs, for the picker) and, for now playing, what `NowPlayingArt` draws. The arrangement around it is in `NowPlayingScreen`. Home's or Library's second look is where their screens start to take the look as a parameter, and a second colour source is where `CasaAmpRoot` starts to pick the theme's `palette` by it.
3. The row in Settings needs nothing: with one choice it only shows its name, and with two or more it opens a list.

## What a theme is

A theme is data. It is one `ThemeSpec` value in `core/src/commonMain/kotlin/com/skullpluggery/casaamp/core/theme/Themes.kt`. It picks from what the app already knows how to draw: a palette, a surface style, a backdrop style and corner sizes. The app draws `Themes.dynamic`. A second theme, Glass, is defined and tested but not used for now.

The `theme` module (`theme/src/main/kotlin/com/skullpluggery/casaamp/theme/`) turns a spec into what Compose draws. Screens ask the theme for a colour, a shape, a surface or the backdrop, and never hold a colour of their own.

## How a theme is applied

```mermaid
flowchart LR
    spec["ThemeSpec<br/>(core, Themes.dynamic)"] --> theme["CasaTheme<br/>(theme module)"]
    art["Artwork in view<br/>(the focused item's while browsing,<br/>the item's own on its page,<br/>the playing track's elsewhere;<br/>one small load per change)"] --> theme
    effects["Reduce effects<br/>(the viewer's setting)"] --> theme
    theme --> colors["CasaTheme.colors<br/>roles + derived fills"]
    theme --> shapes["CasaTheme.shapes"]
    theme --> backdrop["ThemedBackdrop<br/>ARTWORK or TONAL"]
    theme --> surfaces["ThemedSurface<br/>GLASS or TONAL"]
    look["NowPlayingLook<br/>(the viewer's choice)"] --> nowplaying["NowPlayingArt<br/>cover or turntable"]
    theme --> nowplaying
    colors --> screens["Screens"]
    shapes --> screens
    backdrop --> screens
    surfaces --> screens
    nowplaying --> screens
```

`CasaTheme` wraps the whole app. It loads the artwork in view once per change at 80 px, off the main thread. On Home and Library that is the hero's, the item focus has rested on (see `docs/superpowers/specs/2026-12-15-tv-browse-layout.md`), and on Search the focused result's. The page of an album, artist or playlist uses that item's own. Everywhere else, while nothing is focused, and on the page of an item without artwork, it is the playing track's. That one load gives the soft image behind the screens, the brightness behind now playing's title, and, for a theme whose palette follows the artwork, that palette itself.

## The fields of a theme

| Field | Allowed values | What it changes on screen |
|---|---|---|
| `palette` | `ThemePalette.Fixed(colors)` or `ThemePalette.FromArtwork(fallbackSeed)` | Every colour role (see "Colour roles"). |
| `surface` | `SurfaceStyle.GLASS`, `SurfaceStyle.TONAL` | Side panels, the top bar's compact player and the now-playing buttons, and the fill of every button, chip and placeholder. |
| `backdrop` | `BackdropStyle.ARTWORK`, `BackdropStyle.TONAL` | What sits behind every signed-in screen. |
| `shapes` | `ThemeShapes(cardDp, artDp, panelDp)`, whole dp | How round things are. |

### Palette

- **`Fixed(colors)`**: the theme gives all twelve roles itself, as ARGB numbers in a `ThemeColors`. The colours never change.
- **`FromArtwork(fallbackSeed)`**: the colours follow the music. The app takes a seed colour from the artwork in view and builds the Material 3 dark scheme for it. It uses Google's Material colour utilities, through MaterialKolor's port (`com.materialkolor:material-color-utilities`).
  - **The seed.** The 80 px artwork is quantised to at most 128 colours. The seed is the colour a viewer would name as the cover's: only clearly coloured clusters count (tone 10 to 97, and a chroma of at least 16 up to tone 40, falling to 8 from tone 80, so the colour cast of printed blacks, paper whites and greys do not count while a pale pastel keeps its tint), clusters within 15° of hue count together as one colour, each weighs its share of the cover times its chroma (capped at 40, so a small vivid logo cannot outweigh a large softer area), and the heaviest colour wins. A cover where no colour covers 2% of it (black, white or grey artwork) gets a grey seed at its most common tone, so a neutral palette; so does an empty or fully transparent one. The pixels are sorted before quantising, so the same image always gives the same seed.
  - **The scheme.** A colourful seed gets the "tonal spot" scheme. A grey seed (chroma below 5) gets the monochrome scheme, so grey artwork gives a neutral palette instead of an invented hue. For a colourful seed the accent and the two surfaces are then taken in the seed's own hue: the accent at tone 80 and chroma 36, `surface` at tone 12 and chroma 12, `surfaceFocused` at tone 17 and chroma 16, and none of them above twice the seed's chroma, so a faint cover gets a quiet accent. Material's neutral surfaces (chroma 6) look grey, or tinted the opposite way, on the tinted backdrop.
  - **The roles** come from the scheme: `background` ← surface, `surface` and `surfaceFocused` as above (for a grey seed surfaceContainer and surfaceContainerHigh), `text` ← onSurface, `textSecondary` ← onSurfaceVariant, `textTertiary` ← the neutral-variant palette at tone 70, `accent` and `focus` as above (for a grey seed primary), `outline` ← outlineVariant, `track` ← onSurface at 25%, `error` ← error, `scrim` ← scrim at 55%. Material's own outline (tone 60) is meant for borders; as text on a raised fill it falls below 4.5:1, so tertiary text takes tone 70, and the raised fill is the high container rather than the highest.
  - **When it changes.** The scheme is built with the artwork, in the same load, off the main thread. The palette changes once per change of the artwork in view (a new track; on Home, Library and Search, a new item once focus has rested on it; a page opened), in one step, when the new artwork has been read. While the next artwork loads, the previous palette stays. With no artwork, or before the first artwork is read, the palette comes from `fallbackSeed`. A tonal backdrop fades to its new gradient over 600 ms; text, icons and surfaces switch at once.

### Surface style

Surfaces come in kinds, and each style draws each kind its own way.

| Kind | Where | `GLASS` | `TONAL` |
|---|---|---|---|
| Panel | the side panels (queue, speakers) | frosted: the backdrop's own soft image again, lined up with the backdrop behind the panel, under a dark tint, so it hides what lies behind it as a blur would. Nothing is blurred live. A hairline `outline` edge. | a solid `surface` fill with a hairline `outline` edge |
| Bar | the compact player in the top bar | `fill` (not frosted: it sits over the backdrop only) with an `outline` edge | `fill` with an `outline` edge |
| Control | the backing of each now-playing button | a dark translucent backing, `scrim` made opaque at 22%, with an `outline` edge, under a translucent button | nothing: the filled button is the whole control |

The fills of buttons, chips, the text field, skeleton placeholders and the top bar's current destination follow the surface style too (see `fill` and `fillFocused` under "Colours the app derives").

### Backdrop style

- **`ARTWORK`**: the artwork in view, softened on the CPU once per track and scaled up, under a left-to-right shade. It is darker while browsing than on now playing. It does not move: on the TV box every frame of a drifting backdrop took longer than a frame lasts. It crossfades over 600 ms when the artwork in view changes (with "reduce effects" it switches at once). With no artwork it is a neutral gradient of the palette.
- **`TONAL`**: a vertical gradient from a dark tone in the accent's hue at the top (tone 16, chroma at most 24; tone 11 when the palette has no hue, so a black cover does not look like a hole in a grey screen) to `background` at the bottom, so the music's colour reaches the whole screen. It never moves. It fades to the new gradient over 600 ms when the palette changes.

### Shapes

| Field | Used for |
|---|---|
| `cardDp` | media cards (and, at half its size, the small artwork inside a row or the compact player, so the two curves run parallel), track and queue rows, the compact player, the text field, settings rows, skeleton placeholders |
| `artDp` | the artwork on an album or playlist page, and the placeholder on now playing when nothing plays |
| `panelDp` | the two outer corners of a side panel |

Buttons, chips and the speaker pill are always fully round.

## Colour roles

Every role is an ARGB number. "Must contrast with" is the rule a palette has to keep (see "Contrast").

| Role | What it is for | Where the app uses it | Must contrast with |
|---|---|---|---|
| `background` | the darkest tone of the theme | the Connect screen's fill, the bottom of a tonal backdrop, the base of an artwork backdrop's shade, TV Material's background | text roles: 4.5:1; `accent`, `focus`: 3:1 |
| `surface` | panels, one step above the background | side panels (tonal; glass only until the backdrop is first painted), the message chip, the start of an artwork backdrop's gradient when there is no artwork | text roles: 4.5:1; `accent`, `focus`: 3:1 |
| `surfaceFocused` | a step above `surface` | under tonal surfaces, the resting fill of every button, chip and placeholder (`fill`), and the tone the focused fill steps up from; under glass surfaces it is not drawn | text roles: 4.5:1 |
| `text` | primary text and icons | titles, row names, button icons, the played part and thumb of the progress bar, focused labels | every fill text can sit on (see "Contrast"): 4.5:1 |
| `textSecondary` | secondary text | subtitles, times, artist lines, unselected chips | every fill text can sit on: 4.5:1 |
| `textTertiary` | the quietest text and icons | track numbers and durations in rows, hints and the empty text field, disabled items, placeholder icons, the dimmed speaker label | every fill text can sit on: 4.5:1 |
| `accent` | "this is the one playing" and "on" | the playing dot on the speaker button, the current queue item, the selected speaker, shuffle and repeat when on | `background`, `surface`, `fill`, the top of a tonal backdrop: 3:1 |
| `focus` | the focus ring | the ring around the focused card, row, button and progress bar | `background`, `surface`, `fill`, the top of a tonal backdrop: 3:1 |
| `outline` | hairline edges | the edge of panels, of the compact player and of glass controls | decorative, no minimum |
| `track` | the unplayed part of a bar | the progress bar's track, the speakers' volume bar, the quality badge's border | decorative, no minimum |
| `error` | errors | the Connect screen's error, error messages in the message chip and panels | `background`, `surface`: 4.5:1 |
| `scrim` | dimming behind an overlay | behind a side panel, the play glyph on a card; made opaque, the text shade on an artwork backdrop and TV Material's scrim | — |

`background`, `surface`, `surfaceFocused`, `text`, `accent`, `focus` and `error` must be opaque. `textSecondary`, `textTertiary`, `outline`, `track` and `scrim` may be translucent; Glass uses white and black at reduced opacity.

### Colours the app derives

A theme does not set these. The theme module derives them from the roles and the surface style, so every theme gets them right.

| Colour | Under `GLASS` | Under `TONAL` |
|---|---|---|
| `fill`: resting fill of buttons, chips, the text field, placeholders, the top bar's current destination, the current queue row | `text` at 8% | `surfaceFocused` |
| `fillFocused`: the same when focused | `text` at 16% | the accent's hue, its chroma capped at 24, seven tones lighter than `surfaceFocused` |
| `overArt`, `overArtCurrent`, `overArtFocused`: the backings of the top bar's items, which sit over the hero | the shade (`scrim` made opaque) at 60%; `surfaceFocused` mixed 14% toward `accent`, opaque; `fillFocused` laid over that | the same |

`BarOverHeroTest` checks, for every defined theme and a range of artwork palettes, that `text` (and `textSecondary` on a resting item) keeps 4.5:1 on these backings over the brightest hero, and that the current item stands apart from the others.

Lyrics are drawn in `text`: the current line opaque, the lines next to it at 55% where that keeps 4.5:1 over the lightest point of the backdrop behind the lyrics (more over a bright cover), the lines further away at 30%.

The top of a tonal backdrop is the accent's hue at tone 16 (11 without a hue), its chroma capped at 24. Glass panels are the backdrop's image tinted with `scrim` made opaque at 40%. The artwork backdrop's shade is `background` mixed 30% toward opaque `scrim`, and its neutral gradient (no artwork) starts from `surface` mixed 2.5% toward `text`.

## The themes

### Glass (defined, not used for now)

```kotlin
private val dark = ThemeColors(
    background = 0xFF0B0B0F.toInt(),
    surface = 0xFF17171D.toInt(),
    surfaceFocused = 0xFF3C3C41.toInt(),
    text = 0xFFFFFFFF.toInt(),
    textSecondary = 0xB3FFFFFF.toInt(),
    textTertiary = 0x73FFFFFF,
    accent = 0xFF5BD68A.toInt(),
    focus = 0xFFFFFFFF.toInt(),
    outline = 0x1FFFFFFF,
    track = 0x40FFFFFF,
    error = 0xFFFF8A80.toInt(),
    scrim = 0x8C000000.toInt(),
)

val glass = ThemeSpec(
    palette = ThemePalette.Fixed(dark),
    surface = SurfaceStyle.GLASS,
    backdrop = BackdropStyle.ARTWORK,
    shapes = ThemeShapes(cardDp = 8, artDp = 16, panelDp = 24),
)
```

Fixed dark colours and frosted glass over the artwork. On its own background, `textTertiary` is 4.5:1 and `textSecondary` 9.7:1.

### Dynamic

```kotlin
val dynamic = ThemeSpec(
    palette = ThemePalette.FromArtwork(fallbackSeed = 0xFF6750A4.toInt()),
    surface = SurfaceStyle.TONAL,
    backdrop = BackdropStyle.TONAL,
    shapes = ThemeShapes(cardDp = 16, artDp = 28, panelDp = 28),
)
```

Android TV has no wallpaper colours to follow, so the palette follows the music, as a Material 3 tonal scheme built from the artwork: dark surfaces in the artwork's hue, solid tonal panels, filled tonal buttons, the artwork's primary colour for focus and "playing", a static gradient behind everything that starts dark in the artwork's hue at the top, and rounder corners. The fallback seed is Material 3's baseline purple. "Material You", a theme that follows the system's own colours, is not built yet.

## Change or add a theme

1. Open `core/src/commonMain/kotlin/com/skullpluggery/casaamp/core/theme/Themes.kt` and change `Themes.dynamic`, or write another `ThemeSpec` with one value for each field and give it to `CasaTheme` in `CasaAmpRoot`. Settings offers the colours and the looks, not whole themes.
2. With a fixed palette, write a `ThemeColors` and check its contrast (see "Contrast"). With `FromArtwork`, choose a fallback seed; the contrast of artwork palettes is already tested.
3. Run `./gradlew :core:jvmTest :theme:testDebugUnitTest`.
4. Look at it on the emulator: Home, an album page, now playing in both looks with the controls shown, a side panel, the top bar, and Home with an item under focus (the hero), over a very bright, a very dark and a missing artwork.

Any combination of the field values works. The test `ThemeMappingTest.anotherThemeNeedsOnlyASpec` maps a theme that combines a palette from the artwork with glass surfaces and the artwork backdrop, and every role comes out set.

## What a theme cannot change

These are app code, not theme choices, so that every theme stays usable from a sofa with a remote:

- **Layouts.** Where things sit on each screen belongs to the screens and to the look chosen for them (see "Looks").
- **Type sizes and spacing** (`CasaType`, `CasaSpace`). They are sized for reading at TV distance.
- **D-pad behaviour**: what is focusable, where focus goes, what each key does, how far a focused item grows (5%, 2% for wide rows) and the focus ring's width (3 dp).
- **The quality badges.** The gold `HI-RES` and silver `LOSSLESS` badges (`theme/.../QualityBadge.kt`) keep fixed colours in every theme, drawn in code in CasaAmp's own shape; `QualityBadgeTest` checks the gold lettering on its fill, the gold fill and edge against every theme's fills and the brightest art, and that the silver lettering reads wherever secondary text does.
- **New surface styles or backdrops.** Adding a value to `SurfaceStyle` or `BackdropStyle` is code in the theme module, done once, which every theme can then use.
- **"Reduce effects".** It belongs to the viewer, not the theme: a person on a slow box turns it on, and it applies on top of any theme. It means no motion: the lyrics and the title do not ease, the record stands still and the tonearm moves without a swing, and the backdrop and the hero switch without a crossfade. Nothing is blurred live in any case.

## Contrast

- **Every text role** (`text`, `textSecondary`, `textTertiary`) needs at least 4.5:1 on every fill text can sit on: `background`, `surface`, `surfaceFocused`, `fill` and `fillFocused`, and, with a tonal backdrop, the lightest point of that backdrop (its top). The focused row is the one the viewer is reading, so the quietest text must still read there.
- **`error`** needs 4.5:1 on `background` and `surface`.
- **`accent` and `focus`** need at least 3:1 on `background`, `surface`, `fill` and the top of a tonal backdrop, so the ring is unmistakable around a focused button.
- **The focused fill is a visible step up** from the resting fill (at least 1.15:1 between them), on top of the ring and the slight growth of the focused item.
- **Keep `background`, `surface`, `surfaceFocused`, `text`, `accent`, `focus` and `error` opaque.** A translucent one would take its contrast from whatever is behind it.
- **Over artwork the app keeps the contrast itself.** The title on now playing gets as much shade as that artwork needs for `textSecondary` to reach 4.5:1.
- **`ArtworkPaletteTest` checks every rule above** for palettes taken from the artwork, over 24 seeds around the hue wheel plus black, white, mid-grey and the fallback seed.
- **A fixed palette is checked by its author**, with any contrast checker. Glass meets the text rules on its own background and surface; its fills are translucent over the backdrop, and it does not draw `surfaceFocused`.

## Performance

A TV box has little GPU to spare, and a dropped frame is a failure. On the owner's box (Mali-G31, the app drawing at 1920x1080) each blended draw the size of the screen costs a few milliseconds, so the budget is counted in those: **at most two full-screen-sized blended draws on any screen, plus the content.**

- **No live blur.** The TV box's graphics chip showed it as a grainy mosaic and could not afford it. Glass panels are frosted with the backdrop's own soft image instead: one draw the size of the panel.
- **The artwork backdrop is one opaque image.** The shade and the dim level are baked into it once per track, off the main thread, one image for now playing and one for browsing; only the half-second ease between them draws both. Nothing is drawn over it.
- **No offscreen layer at rest.** The cover's fade is baked into its image once per track, as the hero's is: eased without a corner at either end, dithered so it shows no stripes, and with a cover that is bright all over dimmed to an average of 82%. Covers, the hero and the backdrop change with the app's own `Crossfade`, over the same 600 ms and at once with "reduce effects"; Coil's own crossfade leaves the previous image showing through a faded cover. Lists fade their cut edge by painting what is behind them over it (`fadingIntoBackground`), not through a layer. The window has no background under Compose. The turntable is baked into images: the plinth, platter, record and the arm's base, armrest and cue lever into one, half the screen; the lettering into an alpha-only ring, off the main thread, once per track; the arm and its shadow, drawn once at rest, into two small ones. A frame draws each as one image, the ring without its empty middle.
- **At rest, keep redraws to the progress bar.** Neither backdrop moves, so at rest nothing else redraws. The record turns while music plays, unless "reduce effects" is on: only the label and the lettering move, over a still image of the vinyl. The tonearm turns its images about its pivot only when it swings on or off, or when the track has moved it a visible step.
- **The hero is one image.** On Home and Library the focused item's artwork is loaded at 1024 px, decoded no larger than it takes to fill the hero's box, only after focus has rested on it for 350 ms, so moving along a shelf loads nothing. It fills the box's width (60% of the screen) and is cropped to its height, mostly from below (the drawn image is about 37% of the screen), never enlarged past 1.2 times: a smaller image stays at the right edge. Its crop and its fade at the left edge and the lower part, and a light shade under the top bar, are baked into the image once per item, off the main thread: a frame draws it as one image over the opaque backdrop. It stays where it is while the rows under it scroll, so scrolling never redraws it. When it changes, the new image fades in over the old one for 600 ms with the theme's own crossfade (the backdrop's), at the same time as the backdrop, so for that half-second the screen has the backdrop's two images and the hero's two (about one and three quarters full-screen draws together); with "reduce effects" both switch at once. The next hero's palette and softened backdrop are read ahead while its image loads, so its name, colours and image change in the same frame.
- **The artwork in view is read once per change**, at 80 px, off the main thread. The backdrop, the title's shade and the palette share that one load, and the palette's scheme is built there too.
- **A palette from the artwork changes once per change of the artwork in view**, at most once per settled focus. Every colour reader then recomposes once; the colours are provided apart from the spec and shapes, so a reader of those alone does not. Animating colours instead would recompose the whole screen on every frame, so only what is drawn without recomposing (the tonal backdrop) fades.
- **Lyrics redraw only when the line changes:** a line's size changes at once and only its brightness and the list's position ease, over 300 ms (nothing eases with motion off). Nothing is drawn between lines, and no lyric line is blurred or drawn offscreen.
- **What costs frames:** the record's turning, and track-change crossfades (600 ms each). A new theme that only picks from the existing values adds no new cost.
