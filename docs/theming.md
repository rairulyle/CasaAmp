# Theming CasaAmp

This guide describes how CasaAmp gets its appearance, for someone who has not read the code. Settings, Appearance, Look holds four choices, each on its own:

| Row | What it decides | Choices today |
|---|---|---|
| **Colors** | where the whole app's colors come from | Dynamic (the artwork in view), OLED black (black and grays) |
| **Home** | how Home is laid out | Standard |
| **Now playing** | how now playing is laid out | Cover (the artwork, large), Vinyl (a record on a turntable) |
| **Library** | how Library is laid out | Standard |

Under them lies one theme for the whole app: its corner sizes, and the seed color its palette falls back to without artwork. The looks all wear it.

## Choices

A choice is an entry of `ColorSource`, `HomeLook`, `NowPlayingLook` or `LibraryLook` in `core/.../core/theme/Looks.kt`. It is stored on the device, not per account, in the preferences `color_source`, `home_look`, `now_playing_look` and `library_look` as the entry's name in lower case; a stored value the app does not know shows the first one. `NowPlayingScreen` and `NowPlayingArt` take the look as a parameter. `CasaTheme` takes the color source. Nothing branches on the other two, as each has one entry.

A single stored `theme` used to cover the whole app. `Preferences` splits it once: `vinyl` becomes the Vinyl look of now playing, anything else leaves every choice at its first entry, and the old key is removed.

The color sources:

- **Dynamic**, the default: the whole palette comes from the artwork (see "Palette").
- **OLED black**: for screens whose black pixels are off (see "OLED black").

The looks of now playing:

- **Cover**: the large artwork fills the left of the screen at full height and fades into the backdrop to the right and the bottom. The title, details, progress bar and buttons sit over its lower part, and the lyrics take the right half. When there are no lyrics, or they are switched off, the artwork stands in the middle, fading away on both sides, with the details centered under it. A shade behind the title, as strong as the part of the artwork under it needs, keeps the secondary text at 4.5:1; it eases in over a quarter of the screen's height, so its start is no line. The shade has the backdrop's own color at each height, so it melts into the gradient, and its strength is worked out against the lightest point of the gradient under the text.
  On a touch screen the text never stands over the artwork. `CoverStage` spans the whole window: the artwork from edge to edge, over the full width above the text in an upright window, over the full height at the left (44% of the width) in a wide one, and over the first half at a fold (`coverPlace`). Over its last 40% it melts into a surface made of the artwork itself, blurred, which mirrors it past its end and lies behind everything else. The surface keeps the artwork's hues but is never lighter than tone 26, so every text color reads on it at 4.5:1 whatever the cover, with no shade. On OLED black there is no such surface: the artwork melts into pure black. Without artwork the placeholder stands in the same place over the backdrop. The blur is worked out once per track, at 96 px, off the main thread, and is the same on every Android version; a frame draws two images.
- **Vinyl**: a turntable drawn in code, seen from above, the same on every device: a plinth in the theme's surface tones with rounded corners, an edge that catches the light and a soft shadow on the backdrop, a platter, and a black record on it. The artwork is the record's label, with the title and artist lettered around it in the run-out, between the label and the last groove. The label and lettering turn once every five seconds while music is heard (slower than a real record, which looked too fast on a TV). A tonearm with a counterweight, a headshell and a cartridge comes down from a round base beside the platter, with an armrest and a cue lever beside it; the rest of the plinth is bare. When music plays it swings onto the record, its stylus in the outer grooves, and creeps inward with the track in steps of a quarter of a degree, stopping where the grooves end, so it never comes over the lettering or the label. When the music stops or pauses it returns to the armrest (at once with "reduce effects"). While a track is only starting, as for about a second after each skip, it stays where it is, though the record already stands; it goes to its rest once the wait shows (`armPlace` in `core`). The label is drawn at 90% over the vinyl and has a faint edge, so a white cover does not glare and a black one can be told from the record; with no artwork it has the palette's `fill`. The record, its label's size, the lettering, the arm and the plinth's finish are adapted from Mochy Music's turntable drawing (GPLv3, credited in the files and in `NOTICE`).
  Only its place and size follow the window, and it runs off the window on one side at most: over the top where the text is under it, over the left where the text is beside it. On the other sides the whole plinth ends inside the window. The arm with all its parts and the label with its lettering are always whole (`TurntableFit` and `placeIn` in `theme`, `VinylPlace` in `ui/tv/nowplaying`, `docs/tablet.md`). On a TV it has the left half of the screen, as high as the screen. The title, details, progress bar and buttons sit in the right half there, with the lyrics between the title and the progress bar, smaller than in Cover and hidden while a message or the buttons show, which make way for them while they have focus. The title stays at the top of the column, with lyrics or without, and whether the buttons show or not.

A change of look keeps the screen, the back stack, open panels and the loaded artwork. Focus stays where it was, with one exception: on now playing with the controls shown, the new arrangement replaces the old one, so focus moves to its play button. With a panel open, focus stays in the panel, and closing it returns focus to the button that opened it, in whichever arrangement is shown.

### Add a look or a color source

1. Add an entry to its enum in `Looks.kt`.
2. The compiler then points at each `when` to complete: its words in `LookSetting.kt` (`words`, with a line saying how it differs, for the picker) and, for now playing, what `NowPlayingArt` draws. The arrangement around it is in `NowPlayingScreen`. Home's or Library's second look is where their screens start to take the look as a parameter, and a color source is mapped to its colors in `themeColors` (`CasaTheme.kt`).
3. The row in Settings needs nothing: with one choice it only shows its name, and with two or more it opens a list. By touch, holding now playing offers its looks as cards (`LookPicker`); it lists the enum, draws each card with the real screen and writes the same preference, so it needs nothing either.

## What a theme is

A theme is data. It is one `ThemeSpec` value in `core/src/commonMain/kotlin/com/skullpluggery/casaamp/core/theme/Themes.kt`. It holds a fallback seed color and corner sizes. The app draws `Themes.dynamic`, the only one. How surfaces and the backdrop are drawn is the same for every theme.

The `theme` module (`theme/src/main/kotlin/com/skullpluggery/casaamp/theme/`) turns a spec into what Compose draws. Screens ask the theme for a color, a shape, a surface or the backdrop, and never hold a color of their own.

## How a theme is applied

```mermaid
flowchart LR
    spec["ThemeSpec<br/>(core, Themes.dynamic)"] --> theme["CasaTheme<br/>(theme module)"]
    art["Artwork in view<br/>(the focused item's while browsing,<br/>the item's own on its page,<br/>the playing track's elsewhere;<br/>one small load per change)"] --> theme
    effects["Reduce effects<br/>(the viewer's setting)"] --> theme
    theme --> colors["CasaTheme.colors<br/>roles + derived fills"]
    theme --> shapes["CasaTheme.shapes"]
    theme --> backdrop["ThemedBackdrop"]
    theme --> surfaces["ThemedSurface"]
    look["NowPlayingLook<br/>(the viewer's choice)"] --> nowplaying["NowPlayingArt<br/>cover or turntable"]
    theme --> nowplaying
    colors --> screens["Screens"]
    shapes --> screens
    backdrop --> screens
    surfaces --> screens
    nowplaying --> screens
```

`CasaTheme` wraps the whole app. It loads the artwork in view once per change at 80 px, off the main thread. On Home and Library that is the hero's, the item focus has rested on (see `docs/superpowers/specs/2026-12-15-tv-browse-layout.md`), and on Search the focused result's. The page of an album, artist or playlist uses that item's own. Everywhere else, while nothing is focused, and on the page of an item without artwork, it is the playing track's. That one load gives the palette and the brightness behind now playing's title.

## The fields of a theme

| Field | Allowed values | What it changes on screen |
|---|---|---|
| `fallbackSeed` | an opaque ARGB color | Every color role (see "Color roles") while there is no artwork to take them from. |
| `shapes` | `ThemeShapes(cardDp, artDp, panelDp)`, whole dp | How round things are. |

### Palette

The colors follow the music. The app takes a seed color from the artwork in view and builds the Material 3 dark scheme for it. It uses Google's Material color utilities, through MaterialKolor's port (`com.materialkolor:material-color-utilities`).

- **The seed.** The 80 px artwork is quantized to at most 128 colors. The seed is the color a viewer would name as the cover's: only clearly colored clusters count (tone 10 to 97, and a chroma of at least 16 up to tone 40, falling to 8 from tone 80, so the color cast of printed blacks, paper whites and grays do not count while a pale pastel keeps its tint), clusters within 15° of hue count together as one color, each weighs its share of the cover times its chroma (capped at 40, so a small vivid logo cannot outweigh a large softer area), and the heaviest color wins. A cover where no color covers 2% of it (black, white or gray artwork) gets a gray seed at its most common tone, so a neutral palette; so does an empty or fully transparent one. The pixels are sorted before quantizing, so the same image always gives the same seed.
- **The scheme.** A colorful seed gets the "tonal spot" scheme. A gray seed (chroma below 5) gets the monochrome scheme, so gray artwork gives a neutral palette instead of an invented hue. For a colorful seed the accent and the two surfaces are then taken in the seed's own hue: the accent at tone 80 and chroma 36, `surface` at tone 12 and chroma 12, `surfaceFocused` at tone 17 and chroma 16, and none of them above twice the seed's chroma, so a faint cover gets a quiet accent. Material's neutral surfaces (chroma 6) look gray, or tinted the opposite way, on the tinted backdrop.
- **The roles** come from the scheme: `background` ← surface, `surface` and `surfaceFocused` as above (for a gray seed surfaceContainer and surfaceContainerHigh), `text` ← onSurface, `textSecondary` ← onSurfaceVariant, `textTertiary` ← the neutral-variant palette at tone 70, `accent` and `focus` as above (for a gray seed primary), `outline` ← outlineVariant, `track` ← onSurface at 25%, `error` ← error, `scrim` ← scrim at 55%. Material's own outline (tone 60) is meant for borders; as text on a raised fill it falls below 4.5:1, so tertiary text takes tone 70, and the raised fill is the high container rather than the highest.
- **When it changes.** The scheme is built with the artwork, in the same load, off the main thread. The palette changes once per change of the artwork in view (a new track; on Home, Library and Search, a new item once focus has rested on it; a page opened), in one step, when the new artwork has been read. While the next artwork loads, the previous palette stays. With no artwork, or before the first artwork is read, the palette comes from `fallbackSeed`. The backdrop fades to its new gradient over 600 ms; text, icons and surfaces switch at once.

### OLED black

Its colors are `oledBlackColors` in the theme module; screens draw with the same roles and know nothing of it.

- `background`, `surface` and the whole backdrop are exactly `#000000`, so the hero and the cover fade to black. Panels and menus are told from what is behind them by their `outline` edge.
- `focus` and `text` are exactly white; the other text roles, `outline` and `track` are Material's neutral grays.
- `fill` is `#1A1A1A`, and the focused fill and the top bar's current destination step up from it in gray instead of in the accent's hue. The top bar's other items are `fill` at 85%, as a black backing would vanish on black.
- `accent` alone comes from the artwork: what is playing, what is on or chosen, and the bars of the plays chart. The quality badges keep their own colors.
- The turntable is an object, not a background: its plinth is mixed from `surface` as in Dynamic, so it is black to `#1C1C1C`.

`OledBlackTest` checks the blacks, the white ring, the grays and the contrast.

### Surfaces and the backdrop

These are the same for every theme:

- **Panels** (queue, speakers, audio path) are a solid `surface` fill with a hairline `outline` edge.
- **Buttons, chips, the text field, skeleton placeholders** and the top bar's current destination are filled with `fill` and `fillFocused` (see "Colors the app derives").
- **The backdrop** (black in OLED black) is a vertical gradient from a dark tone in the accent's hue at the top (tone 16, chroma at most 24; tone 11 when the palette has no hue, so a black cover does not look like a hole in a gray screen) to `background` at the bottom, so the music's color reaches the whole screen. It never moves. It fades to the new gradient over 600 ms when the palette changes, or switches at once with "reduce effects".

### Shapes

| Field | Used for |
|---|---|
| `cardDp` | media cards (and, at half its size, the small artwork inside a row or the compact player, so the two curves run parallel), track and queue rows, the compact player, the text field, settings rows, skeleton placeholders |
| `artDp` | the artwork on an album or playlist page, and the placeholder on now playing when nothing plays |
| `panelDp` | the two outer corners of a side panel |

Buttons, chips and the speaker pill are always fully round.

## Color roles

Every role is an ARGB number. "Must contrast with" is the rule a palette has to keep (see "Contrast").

| Role | What it is for | Where the app uses it | Must contrast with |
|---|---|---|---|
| `background` | the darkest tone of the theme | the Connect screen's fill, the bottom of the backdrop, TV Material's background | text roles: 4.5:1; `accent`, `focus`: 3:1 |
| `surface` | panels, one step above the background | side panels, the message chip | text roles: 4.5:1; `accent`, `focus`: 3:1 |
| `surfaceFocused` | a step above `surface` | the resting fill of every button, chip and placeholder (`fill`), and the tone the focused fill steps up from | text roles: 4.5:1 |
| `text` | primary text and icons | titles, row names, button icons, the played part and thumb of the progress bar, focused labels | every fill text can sit on (see "Contrast"): 4.5:1 |
| `textSecondary` | secondary text | subtitles, times, artist lines, unselected chips | every fill text can sit on: 4.5:1 |
| `textTertiary` | the quietest text and icons | track numbers and durations in rows, hints and the empty text field, disabled items, placeholder icons, the dimmed speaker label | every fill text can sit on: 4.5:1 |
| `accent` | "this is the one playing" and "on" | the playing dot on the speaker button, the current queue item, the selected speaker, shuffle and repeat when on | `background`, `surface`, `fill`, the top of the backdrop: 3:1 |
| `focus` | the focus ring | the ring around the focused card, row, button and progress bar | `background`, `surface`, `fill`, the top of the backdrop: 3:1 |
| `outline` | hairline edges | the edge of panels | decorative, no minimum |
| `track` | the unplayed part of a bar | the progress bar's track, the speakers' volume bar, the quality badge's border | decorative, no minimum |
| `error` | errors | the Connect screen's error, error messages in the message chip and panels | `background`, `surface`: 4.5:1 |
| `scrim` | dimming behind an overlay | behind a side panel, the play glyph on a card; made opaque, the backings of the top bar's items and TV Material's scrim | — |

`background`, `surface`, `surfaceFocused`, `text`, `accent`, `focus` and `error` must be opaque. `textSecondary`, `textTertiary`, `outline`, `track` and `scrim` may be translucent.

### Colors the app derives

A theme does not set these. The theme module derives them from the roles, so every theme gets them right. OLED black makes them its own way (see "OLED black").

| Color | How it is made |
|---|---|
| `fill`: resting fill of buttons, chips, the text field, placeholders, the top bar's current destination, the current queue row | `surfaceFocused` |
| `fillFocused`: the same when focused | the accent's hue, its chroma capped at 24, seven tones lighter than `surfaceFocused` |
| `overArt`, `overArtCurrent`, `overArtFocused`: the backings of the top bar's items, which sit over the hero | the shade (`scrim` made opaque) at 70%; `surfaceFocused` mixed 14% toward `accent`, opaque; `fillFocused` |

`BarOverHeroTest` checks, for a range of artwork palettes, that `text` (and `textSecondary` on a resting item) keeps 4.5:1 on these backings over the brightest hero, and that the current item stands apart from the others.

Lyrics are drawn in `text`: the current line opaque, the lines next to it at 55% where that keeps 4.5:1 over the lightest point of the backdrop, its top, and more where it does not, the lines further away at 30%.

By touch the lyrics are the same in both looks: a card at the bottom of now playing shows the current line, three dots during a break, or "Unsynced lyrics" for lyrics without times, and there is no card without lyrics. It opens them over the whole screen: the lines around the current one fall off to 38% (after it) and 24% (before it) and blur with their distance, and all of them are sharp at the opacity of the next line while someone scrolls. With "reduce effects" nothing blurs or moves on the way. In a window wider than it is tall the cover and the controls stand beside the lines.

The top of the backdrop is the accent's hue at tone 16 (11 without a hue), its chroma capped at 24.

## The theme

### Dynamic

```kotlin
val dynamic = ThemeSpec(
    fallbackSeed = 0xFF6750A4.toInt(),
    shapes = ThemeShapes(cardDp = 16, artDp = 28, panelDp = 28),
)
```

Android TV has no wallpaper colors to follow, so the palette follows the music, as a Material 3 tonal scheme built from the artwork: dark surfaces in the artwork's hue, solid tonal panels, filled tonal buttons, the artwork's primary color for focus and "playing", a static gradient behind everything that starts dark in the artwork's hue at the top, and rounder corners. The fallback seed is Material 3's baseline purple. "Material You", a theme that follows the system's own colors, is not built yet.

## Change or add a theme

1. Open `core/src/commonMain/kotlin/com/skullpluggery/casaamp/core/theme/Themes.kt` and change `Themes.dynamic`, or write another `ThemeSpec` with one value for each field and give it to `CasaTheme` in `CasaAmpRoot`. Settings offers the colors and the looks, not whole themes.
2. Any opaque color can be the fallback seed; the contrast of the palettes made from a seed is tested.
3. Run `./gradlew :core:jvmTest :theme:testDebugUnitTest`.
4. Look at it on the emulator: Home, an album page, now playing in both looks with the controls shown, a side panel, the top bar, and Home with an item under focus (the hero), over a very bright, a very dark and a missing artwork.

The test `ThemeMappingTest.anotherThemeNeedsOnlyASpec` maps another theme, and every role comes out set.

## What a theme cannot change

These are app code, not theme choices, so that every theme stays usable from a sofa with a remote:

- **Layouts.** Where things sit on each screen belongs to the screens, to the look chosen for them (see "Looks") and to the window (`docs/tablet.md`).
- **Type sizes and spacing** (`CasaType`, `CasaSpace`). They are sized for reading at TV distance.
- **D-pad behavior**: what is focusable, where focus goes, what each key does, how far a focused item grows (5%, 2% for wide rows) and the focus ring's width (3 dp).
- **The quality badges.** The gold `HI-RES` and silver `LOSSLESS` badges (`theme/.../QualityBadge.kt`) keep fixed colors in every theme, drawn in code in CasaAmp's own shape; `QualityBadgeTest` checks the gold lettering on its fill, the gold fill and edge against every theme's fills and the brightest art, and that the silver lettering reads wherever secondary text does.
- **How surfaces and the backdrop are drawn.** That is code in the theme module (`ThemedSurface`, `ThemedBackdrop`).
- **"Reduce effects".** It belongs to the viewer, not the theme: a person on a slow box turns it on, and it applies on top of any theme. It means no motion: the lyrics and the title do not ease, the record stands still and the tonearm moves without a swing, and the backdrop and the hero switch without a crossfade. Nothing is blurred live in any case.

## Contrast

- **Every text role** (`text`, `textSecondary`, `textTertiary`) needs at least 4.5:1 on every fill text can sit on: `background`, `surface`, `surfaceFocused`, `fill` and `fillFocused`, and the lightest point of the backdrop (its top). The focused row is the one the viewer is reading, so the quietest text must still read there.
- **`error`** needs 4.5:1 on `background` and `surface`.
- **`accent` and `focus`** need at least 3:1 on `background`, `surface`, `fill` and the top of the backdrop, so the ring is unmistakable around a focused button.
- **The focused fill is a visible step up** from the resting fill (at least 1.15:1 between them), on top of the ring and the slight growth of the focused item.
- **Keep `background`, `surface`, `surfaceFocused`, `text`, `accent`, `focus` and `error` opaque.** A translucent one would take its contrast from whatever is behind it.
- **Over artwork the app keeps the contrast itself.** The title on now playing gets as much shade as that artwork needs for `textSecondary` to reach 4.5:1.
- **`ArtworkPaletteTest` checks every rule above** for palettes taken from the artwork, over 24 seeds around the hue wheel plus black, white, mid-gray and the fallback seed.

## Performance

A TV box has little GPU to spare, and a dropped frame is a failure. On the owner's box (Mali-G31, the app drawing at 1920x1080) each blended draw the size of the screen costs a few milliseconds, so the budget is counted in those: **at most two full-screen-sized blended draws on any screen, plus the content.**

- **No live blur.** The TV box's graphics chip showed it as a grainy mosaic and could not afford it. Panels are solid fills.
- **The backdrop is one opaque gradient that never moves.** On the TV box every frame of a drifting backdrop took longer than a frame lasts.
- **No offscreen layer at rest.** The cover's fade is baked into its image once per track, as the hero's is: eased without a corner at either end, dithered so it shows no stripes, and with a cover that is bright all over dimmed to an average of 82%. Covers, the hero and the backdrop change with the app's own `Crossfade`, over the same 600 ms and at once with "reduce effects"; Coil's own crossfade leaves the previous image showing through a faded cover. Lists fade their cut edge by painting what is behind them over it (`fadingIntoBackground`), not through a layer. The window has no background under Compose. The turntable is baked into images: the plinth, platter, record and the arm's base, armrest and cue lever into one, about half the screen; the lettering into an alpha-only ring, off the main thread, once per track; the arm and its shadow, drawn once at rest, into two small ones. A frame draws each as one image, the ring without its empty middle.
- **At rest, keep redraws to the progress bar.** The backdrop does not move, so at rest nothing else redraws. The record turns while music plays, unless "reduce effects" is on: only the label and the lettering move, over a still image of the vinyl. The tonearm turns its images about its pivot only when it swings on or off, or when the track has moved it a visible step.
- **The hero is one image.** On Home and Library the focused item's artwork is loaded at 1024 px, decoded no larger than it takes to fill the hero's box, only after focus has rested on it for 350 ms, so moving along a shelf loads nothing. It fills the box's width (60% of the screen) and is cropped to its height, mostly from below (the drawn image is about 37% of the screen), never enlarged past 1.2 times: a smaller image stays at the right edge. Its crop and its fade at the left edge and the lower part, and a light shade under the top bar, are baked into the image once per item, off the main thread: a frame draws it as one image over the opaque backdrop. It stays where it is while the rows under it scroll, so scrolling never redraws it. When it changes, the new image fades in over the old one for 600 ms with the theme's own crossfade (the backdrop's), at the same time as the backdrop, so for that half-second the screen has the backdrop's two gradients and the hero's two images (about one and three quarters full-screen draws together); with "reduce effects" both switch at once. The next hero's palette is read ahead while its image loads, so its name, colors and image change in the same frame.
- **Home's hero by touch is one image too** (`HomeHeroArt`). Its crop, its soft top and bottom and its 36% dim are baked in once per track; the shades for the text and the status bar and the fade into the backdrop are three gradients over it. Only the wipe from one picture to the next draws through a layer, for its 1.15 s.
- **The artwork in view is read once per change**, at 80 px, off the main thread. The title's shade and the palette share that one load, and the palette's scheme is built there too.
- **A palette from the artwork changes once per change of the artwork in view**, at most once per settled focus. Every color reader then recomposes once; the colors are provided apart from the spec and shapes, so a reader of those alone does not. Animating colors instead would recompose the whole screen on every frame, so only what is drawn without recomposing (the backdrop) fades.
- **Lyrics on a TV redraw only when the line changes:** a line's size changes at once and only its brightness and the list's position ease, over 300 ms (nothing eases with motion off). Nothing is drawn between lines, and no lyric line is blurred or drawn offscreen.
- **What costs frames:** the record's turning, and track-change crossfades (600 ms each). A new theme adds no new cost.
