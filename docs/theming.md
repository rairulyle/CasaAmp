# Theming CasaAmp

This guide describes how CasaAmp gets its appearance, for someone who has not read the code. Settings, Appearance, Look holds five choices, each on its own:

| Row | What it decides | Choices today |
|---|---|---|
| **Colors** | where the whole app's colors come from | Dynamic (the artwork in view), OLED black (black, white and grays) |
| **Home** | how Home is laid out | Standard |
| **Now playing** | how now playing is laid out | Cover (the artwork, large), Vinyl (a record on a turntable) |
| **Lyrics** | how synced lyrics look and move | Classic, Cascade, Spotlight, Bounce |
| **Library** | how Library is laid out | Standard |

Under them lies one theme for the whole app: its corner sizes, and the seed color its palette falls back to without artwork. The looks all wear it.

## Choices

A choice is an entry of `ColorSource`, `HomeLook`, `NowPlayingLook`, `LyricsLook` or `LibraryLook` in `core/.../core/theme/Looks.kt`. It is stored on the device, not per account, in the preferences `color_source`, `home_look`, `now_playing_look`, `lyrics_look` and `library_look` as the entry's name in lower case; a stored value the app does not know shows the first one. `NowPlayingScreen` takes the look as a parameter, and `FlowingLines` the style of the lyrics. `CasaTheme` takes the color source. Nothing branches on the other two, as each has one entry.

A single stored `theme` used to cover the whole app. `Preferences` splits it once: `vinyl` becomes the Vinyl look of now playing, anything else leaves every choice at its first entry, and the old key is removed.

The color sources:

- **Dynamic**, the default: the whole palette comes from the artwork (see "Palette").
- **OLED black**: for screens whose black pixels are off (see "OLED black").

The looks of now playing:

- **Cover**: the artwork and the text beside or under it, never on it. `CoverStage` spans the whole window: the artwork from edge to edge, over the full width above the text in an upright window, over the full height at the left (44% of the width) in a wide one, a TV's included, and half of the width on an open foldable held upright (`coverPlace`). It stays there from track to track, with lyrics or without.
  Over its last 40% it melts into a surface made of the artwork itself, blurred, which mirrors it past its end and lies behind everything else. The surface keeps the artwork's hues but is never lighter than tone 26, so every text color reads on it at 4.5:1 whatever the cover, with no shade. On OLED black there is no such surface: the artwork melts into pure black. Without artwork the placeholder stands in the same place over the backdrop. The blur is worked out once per track, at 96 px, off the main thread, and is the same on every Android version; a frame draws two images.
- **Vinyl**: a turntable drawn in code, seen from above, the same on every device: a plinth in the theme's surface tones that fades into the backdrop towards the text, a platter, and a black record on it. The artwork is the record's label, with the title and artist lettered around it in the run-out, between the label and the last groove. The label and lettering turn 26 degrees a second while music is heard, once in about 14 seconds (slower than a real record, which looked too fast on a TV). A tonearm with a counterweight, a headshell and a cartridge comes down from a round base beside the platter, with an armrest and a cue lever beside it; the rest of the plinth is bare. When music plays it swings onto the record, its stylus in the outer grooves, and creeps inward with the track in steps of a quarter of a degree, stopping where the grooves end, so it never comes over the lettering or the label. When the music stops or pauses it returns to the armrest (at once with "reduce effects"). While a track is only starting, as for about a second after each skip, it stays where it is, though the record already stands; it goes to its rest once the wait shows (`armPlace` in `core`). A finger that moves the arm across the record seeks with it: the time under the stylus and the track's length stand at the ends of an arc beside it, and the music goes there once, when the arm is let go (`ArmDrag` in `theme`, `ArmTravel` in `core`). The label is drawn at 90% over the vinyl and has a faint edge, so a white cover does not glare and a black one can be told from the record; with no artwork it has the palette's `fill`. The record, its label's size, the lettering, the arm and the plinth's finish are adapted from another project (GPLv3, credited in the files and in `NOTICE`).
  Only its place and size follow the window. It always fills its section, which reaches to the window's edges and to the text: the record's diameter is 1.35 times the section's width, or, where the section is too low for the arm at that size, 1.2 times the height the arm has. So the record runs off, label and lettering included, at the left and the top, and beside the text also at the bottom, never towards the text. In a section much wider than high it stands in the middle. The arm with all its parts is always whole and clear of the status bar and of the sheet's handle (`TurntableFit` and `placeIn` in `theme`, `VinylPlace` in `ui/tv/nowplaying`, `docs/tablet.md`). On a TV the section is the left half of the screen.

A change of look keeps the screen, the back stack, open panels and the loaded artwork. Focus stays where it was, with one exception: the new look of now playing has its own controls, so focus moves to its play button. With a panel open, focus stays in the panel, and closing it returns focus to the button that opened it, in whichever arrangement is shown.

### Add a look or a color source

1. Add an entry to its enum in `Looks.kt`.
2. The compiler then points at each `when` to complete: its words in `LookSetting.kt` (`words`, with a line saying how it differs, for the picker) and, for now playing, what `NowPlayingScreen` draws beside the text (`ColumnLayout`, `NothingPlaying`) and where its buttons stand (`primaryPlace`). Home's or Library's second look is where their screens start to take the look as a parameter, and a color source is mapped to its colors in `themeColors` (`CasaTheme.kt`).
3. The row in Settings needs nothing: with one choice it only shows its name, and with two or more it opens a list. Holding now playing, or a held OK on any of its controls, offers its looks as cards (`LookPicker`); it lists the enum, draws each card with the real screen and writes the same preference, so it needs nothing either.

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
    theme --> surfaces["sheetEdge, SoftOutline<br/>messageSurface"]
    look["NowPlayingLook<br/>(the viewer's choice)"] --> nowplaying["CoverStage<br/>or Turntable"]
    theme --> nowplaying
    colors --> screens["Screens"]
    shapes --> screens
    backdrop --> screens
    surfaces --> screens
    nowplaying --> screens
```

`CasaTheme` wraps the whole app. It loads the artwork in view once per change at 80 px, off the main thread. On Home that is the hero's, of the page it is on, and on Library and Search the focused item's. The page of an album, artist or playlist uses that item's own. Everywhere else, while nothing is focused, and on the page of an item without artwork, it is the playing track's. That one load gives the palette.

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
- **When it changes.** The scheme is built with the artwork, in the same load, off the main thread. The palette changes once per change of the artwork in view (a new track; on Home, Library and Search, a new item once focus has rested on it; a page opened), in one step, when the new artwork has been read. While the next artwork loads, the previous palette stays. With no artwork, or before the first artwork is read, the palette comes from `fallbackSeed`. The backdrop fades to its new gradient over 600 ms, or as far as a cover flies between two pages; text, icons and surfaces switch at once.

### OLED black

Its colors are `oledBlackColors` in the theme module; screens draw with the same roles and know nothing of it. Nothing has a hue but the pictures themselves: covers, photos of artists and the pictures of accounts.

- `background`, `surface` and the whole backdrop are exactly `#000000`, so the hero and the cover fade to black. Menus are told from what is behind them by their `outline` edge, and sheets by the soft outline (see below).
- `focus` and `text` are exactly white; the other text roles, `outline` and `track` are Material's neutral grays.
- `fill` is `#1A1A1A`, and the focused fill steps up from it in gray instead of in the accent's hue. The bars are black.
- `accent` and `error` are white too, so the artwork changes no role. What is on, chosen or wrong is told by its icon, its fill or its words, and what is off right beside it takes `off`, which is quieter here and is `text` in Dynamic.
- What has a color whatever the palette goes through the theme as well: `own` gives the turntable's metal and vinyl a gray of the same lightness, `ownFilter` does so for the logos of providers, and `badges` makes `HI-RES` white and `LOSSLESS` gray.
- The turntable is an object, not a background: its plinth is mixed from `surface` as in Dynamic, so it is black to `#1C1C1C`.

`OledBlackTest` checks the blacks, the white ring, that no role has a hue, and the contrast. `ThemeColorsOnlyTest` keeps components from bringing colors of their own.

### Surfaces and the backdrop

These are the same for every theme:

- **Panels** (queue, speakers, audio path) are a solid `surface` fill with the soft outline around them: `SoftOutline`, 8% of the text's color and 1.15 dp wide, which the sheet of now playing and the lyrics' card have too. Every one of them is an `AppPanel`, which the platform's modal bottom sheet (`SheetPanel`) presents, at most 640 dp wide and with the screen behind it dimmed by `scrim`. Its handle bends into an arrow while it is pulled down (`drawHandle`). It opens halfway up where what is in it is taller than that, and whole in a low window or with a remote or keys.
- **Buttons, chips, the text field, skeleton placeholders** are filled with `fill` and `fillFocused` (see "Colors the app derives").
- **The backdrop** (black in OLED black) is a vertical gradient from a dark tone in the accent's hue at the top (tone 16, chroma at most 24; tone 11 when the palette has no hue, so a black cover does not look like a hole in a gray screen) to `background` at the bottom, so the music's color reaches the whole screen. It never moves. It fades to the new gradient over 600 ms when the palette changes, or switches at once with "reduce effects".

### Messages

Whatever the app says for a moment is one pill, the same on every device and in every look: `overArtCurrent` (tinted from the artwork, opaque so that it reads on any cover, gray in OLED black), fully round, one line of `CasaType.message` high (24 dp) and higher only where its words need a second line, 16 dp at its ends. The words are `textSecondary`, or `error` for what went wrong; a name with a value beside it, and the one link it may have (`PillLink`, reached with Up from the bar), are `text`. A message brings no surface, color or shape of its own: use `MessagePill`, and `ThemeColorsOnlyTest` fails for another one.

| What it is about | Where it sits |
|---|---|
| the app, the music, the speaker, the server, and the volume where now playing's own line does not show it | the one place for messages (`MessageArea`, `pillPlace`): over a page at its bottom, on the bars or clear of what a television cuts off; over now playing on the artwork under the handle; over the lyrics' page under the names |
| any of these while a sheet is open, and what was asked in it | over the sheet, at the bottom of the window (`LocalSheetPills`, `AppPanel`'s `message`) |
| a row, a field or a button | in that row, as its second line or its changed words, without a pill |
| a gesture | nowhere by itself: in the line under the setting it changes ("Touch and hold now playing to change its look.") |

It fades in and out in 0.31 s and stays 4 s, or 8 s with a link and as long as the link has focus; what tells of a state, as "Reconnecting…", stays while that lasts. Two at once stand one over the other: the one at the edge keeps its place and the other makes room for it in 0.36 s, at once with "reduce effects". Messages show whether the player's buttons are hidden or not. Only what has to be said while the system's own settings are in front is a toast of the system.

### Shapes

| Field | Used for |
|---|---|
| `cardDp` | media cards (and, at half its size, the small artwork inside a row or the compact player, so the two curves run parallel), track and queue rows, the compact player, the text field, settings rows, skeleton placeholders |
| `artDp` | the artwork on an album or playlist page, and the placeholder on now playing when nothing plays |
| `panelDp` | the two upper corners of a sheet |

Buttons, chips and the speaker pill are always fully round.

## Color roles

Every role is an ARGB number. "Must contrast with" is the rule a palette has to keep (see "Contrast").

| Role | What it is for | Where the app uses it | Must contrast with |
|---|---|---|---|
| `background` | the darkest tone of the theme | the bottom of the backdrop, the dark part of a QR code, TV Material's background | text roles: 4.5:1; `accent`, `focus`: 3:1 |
| `surface` | panels, one step above the background | panels | text roles: 4.5:1; `accent`, `focus`: 3:1 |
| `surfaceFocused` | a step above `surface` | the resting fill of every button, chip and placeholder (`fill`), and the tone the focused fill steps up from | text roles: 4.5:1 |
| `text` | primary text and icons | titles, row names, button icons, the played part and thumb of the progress bar, focused labels | every fill text can sit on (see "Contrast"): 4.5:1 |
| `textSecondary` | secondary text | subtitles, times, artist lines, unselected chips | every fill text can sit on: 4.5:1 |
| `textTertiary` | the quietest text and icons | track numbers and durations in rows, hints and the empty text field, disabled items, placeholder icons, the dimmed speaker label | every fill text can sit on: 4.5:1 |
| `accent` | "this is the one playing" and "on" | the playing dot on the speaker button, the current queue item, the selected speaker, shuffle and repeat when on | `background`, `surface`, `fill`, the top of the backdrop: 3:1 |
| `focus` | the focus ring | the ring around the focused card, row, button and progress bar | `background`, `surface`, `fill`, the top of the backdrop: 3:1 |
| `outline` | hairline edges | the edge of menus, the lines between settings | decorative, no minimum |
| `track` | the unplayed part of a bar | the progress bar's track, the speakers' volume bar, the quality badge's border | decorative, no minimum |
| `error` | errors | what went wrong with signing in, error messages, in a pill and in panels | `background`, `surface`: 4.5:1 |
| `scrim` | dimming behind an overlay | behind a panel, the play glyph on a card; made opaque, the backings of the top bar's items and TV Material's scrim | — |

`background`, `surface`, `surfaceFocused`, `text`, `accent`, `focus` and `error` must be opaque. `textSecondary`, `textTertiary`, `outline`, `track` and `scrim` may be translucent.

### Colors the app derives

A theme does not set these. The theme module derives them from the roles, so every theme gets them right. OLED black makes them its own way (see "OLED black").

| Color | How it is made |
|---|---|
| `fill`: resting fill of buttons, chips, the text field, placeholders, the current queue row | `surfaceFocused` |
| `fillFocused`: the same when focused | the accent's hue, its chroma capped at 24, seven tones lighter than `surfaceFocused` |
| `barSurface`, `barOutline`, `barMark`: what the bars and the round buttons beside them stand on, the hairline around them, and the mark behind the current destination | the hue of `accent` at tone 18 and chroma 14 at most, 98% opaque, so that the page can go on under them without being read there, or black with pure black; `text` at 26% with pure black, else none; `text` at 10% |
| `overArt`, `overArtCurrent`, `overArtFocused`: the backing of what lies over artwork, of a pill or a menu there, and of an item with focus | the shade (`scrim` made opaque) at 70%; `surfaceFocused` mixed 14% toward `accent`, opaque; `fillFocused` |

`BarOverHeroTest` checks, for a range of artwork palettes, that `text` (and `textSecondary` on a resting item) keeps 4.5:1 on these backings over the brightest hero, and that the current item stands apart from the others.

The bars are the one part that does not take the screen's palette: `BarColors` gives them that of the music, whatever page is in front, and the app's own without music. Where the destinations are at the bottom, the speaker and the account stand in a row with a page's Back button, and there they take the page's palette and the button's `fill` as it does.

The lyrics are the same in every look of now playing and on every device: a card at the bottom of now playing shows the current line, three dots during a break, or "Unsynced lyrics" for lyrics without times, and there is no card without lyrics. Beside the artwork, where the column has the room under the text and the controls, there is no card: the lines flow there as on their page, drawn by the same code (`FlowingLines.kt`) in letters as large as the column takes, up to the page's. Everywhere else, a phone on its side included, the card keeps to its one line, and everything else gives way before it goes (`docs/tablet.md`). It opens them over the whole screen, in `text`: the current line opaque, the next one at 55% where that keeps 4.5:1 over the lightest point of what lies behind and more where it does not, the lines around them at 38% (after) and 24% (before), blurred with their distance except on a TV, each fading as a whole at the ends of the page, and all of them sharp at the opacity of the next line while someone scrolls. With "reduce effects" nothing blurs or moves on the way. In a window wider than it is tall the cover and the controls stand beside the lines.

Where synced lyrics are out of step with the song, a quiet button between the times of their page, where the player has the speaker, opens in its place into the steps that move them, half a second at a time (`LyricsTiming.kt`). The times give way to it meanwhile. A dot on the button says that the lyrics of this track are moved. It closes after 5 s without use, on Back or on a press elsewhere, and rests with the other buttons.

How the lines look and move is the Lyrics choice. Each is one `LyricsStyle` in `core/.../core/lyrics/LyricsStyle.kt`: the brightness, size and blur of a line that has passed, is sung, comes next or comes later, and what is special about its motion. The numbers above are Classic's.

- **Classic**, the default: the lines glide up together.
- **Cascade**: Classic, but each row under the current one sets out 50 ms after the one above it (`RowTrail`).
- **Spotlight**: only the current line, 25% larger, and faintly the next. Where a line would hold fewer than 12 of the letters' sizes or a low page would not show two lines of two rows, it grows less: on a phone it is the size of Classic's current line. While someone scrolls or moves through the lines all of them show.
- **Bounce**: Classic, and the line that becomes the current one hops 8 dp and settles.

A style knows when a line starts and nothing about its words, as that is all the server sends. Cascade and Bounce move in their own way only from one line to the next and when that is over before the line after it; a seek just moves the lines. "Reduce effects" leaves of each style only how its lines look (`LyricsStyle.still`). Lyrics without times and the card of one line are the same in all of them. Another style is an entry of `LyricsLook`, its `LyricsStyle` and its words in `LookSetting.kt`.

Where the parts of the player's column stand is worked out in one place, `ColumnStand`, for every look and window:

- **With room for lyrics** (beside the artwork) the text starts at the top, right under it the bar and the buttons, and the lyrics have the rest. Without lyrics the block stands in the middle.
- **In any other window** the block stands at the bottom, on the lyrics' card or the window's margin. The buttons over the turntable stand right over the title, and what is over goes around the record.
- **Once the buttons have gone** (`PlayerControls.rests`) something else has their room. Beside the text the turntable and the column keep their places, and lyrics that fill the column take what the bar had. Above the text the turntable grows as one object, up to 1.12 times past the edge where it already fills the width, and the words stand in the middle of what is left. The Cover look keeps its picture. It all comes back with the buttons, which for a finger come once it lifts, so that nothing moves away under it.
- **Buttons do not move under a finger.** Another title, or a song without lyrics, moves them only after no finger has been there for 3 s (`onceLeftAlone`, `WordsRoom`); a longer title does with the room of the one before until then.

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
4. Look at it on the emulator: Home, an album page, now playing in both looks, the card and the page of the lyrics, a panel, the bars, and Home on several pages of its hero, over a very bright, a very dark and a missing artwork.

The test `ThemeMappingTest.anotherThemeNeedsOnlyASpec` maps another theme, and every role comes out set.

## What a theme cannot change

These are app code, not theme choices, so that every theme stays usable from a sofa with a remote:

- **Layouts.** Where things sit on each screen belongs to the screens, to the look chosen for them (see "Looks") and to the window (`docs/tablet.md`).
- **Type sizes and spacing** (`CasaType`, `CasaSpace`). They are sized for reading at TV distance.
- **D-pad behavior**: what is focusable, where focus goes, what each key does, how far a focused item grows (5%, 2% for wide rows) and the focus ring's width (3 dp).
- **The quality badges.** The gold `HI-RES` and silver `LOSSLESS` badges (`theme/.../QualityBadge.kt`) keep fixed colors over any artwork (white and gray in OLED black), drawn in code in CasaAmp's own shape; `QualityBadgeTest` checks the gold lettering on its fill, the gold fill and edge against every theme's fills and the brightest art, and that the silver lettering reads wherever secondary text does.
- **How surfaces and the backdrop are drawn.** That is code in the theme module (`sheetEdge`, `SoftOutline`, `messageSurface`, `ThemedBackdrop`).
- **"Reduce effects".** It belongs to the viewer, not the theme: a person on a slow box turns it on, and it applies on top of any theme. It means no motion: the lyrics and the title do not ease, the record stands still and the tonearm moves without a swing, and the backdrop and the hero switch without a crossfade. Nothing is blurred live in any case.

## Contrast

- **Every text role** (`text`, `textSecondary`, `textTertiary`) needs at least 4.5:1 on every fill text can sit on: `background`, `surface`, `surfaceFocused`, `fill` and `fillFocused`, and the lightest point of the backdrop (its top). The focused row is the one the viewer is reading, so the quietest text must still read there.
- **`error`** needs 4.5:1 on `background` and `surface`.
- **`accent` and `focus`** need at least 3:1 on `background`, `surface`, `fill` and the top of the backdrop, so the ring is unmistakable around a focused button.
- **The focused fill is a visible step up** from the resting fill (at least 1.15:1 between them), on top of the ring and the slight growth of the focused item.
- **Keep `background`, `surface`, `surfaceFocused`, `text`, `accent`, `focus` and `error` opaque.** A translucent one would take its contrast from whatever is behind it.
- **No text of now playing stands on the artwork itself.** The blurred copy under it is never lighter than tone 26, on which every text role reads at 4.5:1.
- **`ArtworkPaletteTest` checks every rule above** for palettes taken from the artwork, over 24 seeds around the hue wheel plus black, white, mid-gray and the fallback seed.

## Performance

A TV box has little GPU to spare, and a dropped frame is a failure. On the owner's box (Mali-G31, the app drawing at 1920x1080) each blended draw the size of the screen costs a few milliseconds, so the budget is counted in those: **at most two full-screen-sized blended draws on any screen, plus the content.**

- **No live blur on a TV.** Its graphics chip showed it as a grainy mosaic and could not afford it; elsewhere only the lyrics' far lines have it. The blurred copy under Cover is baked once per track. Panels are solid fills.
- **The backdrop is one opaque gradient that never moves.** On the TV box every frame of a drifting backdrop took longer than a frame lasts.
- **No offscreen layer at rest.** The cover's fade is baked into its image once per track, as the hero's is: eased without a corner at either end, dithered so it shows no stripes, and with a cover that is bright all over dimmed to an average of 82%. Covers, the hero and the backdrop change with the app's own `Crossfade`, over the same 600 ms and at once with "reduce effects"; Coil's own crossfade leaves the previous image showing through a faded cover. Lists fade their cut edge by painting what is behind them over it (`fadingIntoBackground`), not through a layer. The window has no background under Compose. The turntable is baked into images: the plinth, platter, record and the arm's base, armrest and cue lever into one, about half the screen; the lettering into an alpha-only ring, off the main thread, once per track; all of it for its largest size in the window, from which a layer makes it smaller while the buttons show, so nothing is drawn anew as it grows; the arm and its shadow, drawn once at rest, into two small ones. A frame draws each as one image, the ring without its empty middle.
- **At rest, keep redraws to the progress bar.** The backdrop does not move, so at rest nothing else redraws, and once the controls have gone the bar is not drawn either. The record turns while music plays, unless "reduce effects" is on: only the label and the lettering move, over a still image of the vinyl. The tonearm turns its images about its pivot only when it swings on or off, or when the track has moved it a visible step.
- **Home's hero and an artist's are one image** (`HomeHeroArt`), and two while a page of Home's turns. Its crop, its soft top and bottom and its 36% dim are baked in once per picture (an artist's has neither the soft top nor the shade there, and is whole at its upper end), for the page in view and those beside it; the shades for the text and the status bar and the fade into the backdrop are three gradients over it. Only the wipe from one picture to the next draws through a layer: while a page turns, and for 1.15 s when the track changes. With "reduce effects" the two pictures fade without one. With no shade up there the status bar's icons turn dark over a bright picture, by what of it is under them (`StatusBarGround.kt`).
- **How the hero, the compact player, the bars and the player's sheet move** is in one place, `CasaMotion`. The sheet grows out of the compact player (`PlayerGrowth.kt`), and the lyrics' page takes its cover from the player (`CoverTravel.kt`), with Compose's shared elements in a seekable transition (`Scrubbed.kt`): a finger or a spring says how far it is, and everything follows that. There is one container and one cover, whose places at rest are empty meanwhile (`TravelingCover`, which also draws the cover of the compact player and of the lyrics' page at rest). It keeps the previous track's picture until the next one is there and fades to it as now playing does, or to the placeholder of its kind (`CoverPictures`); the words of one end are gone before those of the other come.
- **How pages change** is there too, and the same on every device. A page comes in an eighth of the width from one side while the one before it leaves by the other: 0.40 s with 5% bounce, the fades in 0.36 s without any. Deeper pages come from the right and Back takes them back there; between the destinations the side follows their order in the bar (`PageMotion.kt`). The cover of a card grows into the cover of the page it opens and goes back into it (`CoverFlight.kt`), as long as that card is on screen; without it the page only slides. An artist's page has a hero instead of a cover: the card's round picture is the shared element there too, and takes on all of the hero's look on its way, its soft ends, its dim and its shades, as far as it has grown, and loses it the same way (`HeroLook.kt`). Where the hero shows a wide picture instead, that comes and goes with the flight too, if it is at hand; the server's lists do not tell of it, so on a first visit it comes in after the landing as a picture of Home's hero does, and its colors with it. While a cover flies it is all that moves: one page is gone, in 140 ms, before the other comes, so that their words are never read over each other, and the backdrop goes to the next page's colors as far as the flight is (`BackdropRide.kt`). Each page keeps its own text and surface colors meanwhile. A finger that swipes back holds that flight anywhere. A page that no cover flew into is carried instead: it shrinks toward 42% under the fingertip, over the page behind, which is already there, and goes home if the finger thinks better of it (`PageCarry.kt`). With "reduce effects" pages only fade, 220 ms in and 90 ms out, and covers stay where they are.
- **The artwork in view is read once per change**, at 80 px, off the main thread. The palette's scheme is built there too.
- **A palette from the artwork changes once per change of the artwork in view**, at most once per settled focus. Every color reader then recomposes once; the colors are provided apart from the spec and shapes, so a reader of those alone does not. Animating colors instead would recompose the whole screen on every frame, so only what is drawn without recomposing (the backdrop) fades.
- **Lyrics on a TV redraw only when the line changes:** a line's size changes at once, so its letters are drawn once, and only its brightness and the list's position ease. No line is blurred there, and none is drawn offscreen: at the page's ends each fades as a whole. Only lyrics without times, which stand still, have their faded ends in one layer.
- **The look picker shows two live players at once** while it is open. The previews stand still; not measured on a real TV.
- **What costs frames:** the record's turning, and track-change crossfades (600 ms each). A new theme adds no new cost.

## Motion

Every motion of the app, for whoever builds the same thing on another platform. The values are in `CasaMotion` (`theme/Motion.kt`), named by what they are. Springs are given here as their response and bounce, which Apple's `spring(duration:bounce:)` takes as they are; Compose's stiffness is (2π / response)² and its damping ratio 1 − bounce. "Way" is the whole distance a change goes. A time without an easing has (0.4, 0, 0.2, 1). Where a finger drives a change, it can take it at any moment, and a spring goes on from there at the finger's speed.

With "reduce effects" whatever travels, grows or springs is in its place at once; pages, menus and pictures only fade.

| What | When | Built with | Values | On Apple platforms | On the web |
|---|---|---|---|---|---|
| Now playing grows out of the compact player, and goes back | opened, Back; a finger on the compact player or the player | shared bounds and a shared cover in a seekable transition, driven by an anchored drag of two places | 0.46 s, no bounce; as fast as the finger down to 0.15 s; goes past 36 dp or 300 dp/s; compact words out by 30%, the player's in from 40%, the bar gone by 60% | `matchedGeometryEffect`, or the zoom navigation transition, with an interactive `DragGesture` | one shared `view-transition-name`; under a finger, pointer events that seek a Web Animation |
| Lyrics: their card grows into the page, and the page goes back | the card pressed or pulled, Back, the page pulled | the same: one shared cover, a growing outline, an anchored drag | opens 0.41 s, bounce 0.08; closes 0.39 s, bounce 0.02; changes past 38% of the way or 1.4 ways a second; the player gone by 30%, the page in from 30% to 75%, the names from 80% | the same as above | the same as above |
| The player makes room for the lyrics' card | a track with or without lyrics | an animated value between the column's two places, and the scale of a turntable above it | 0.45 s; the card shows over the second half | `.offset` and `.scaleEffect`, animated | CSS transitions on `transform` |
| The volume comes beside the speaker's name in now playing, or goes, and the name changes | another speaker, or a group | an animated entry that takes its room in the line; an animated change of content | as a row: 0.36 s, no bounce; the name as the hero's words. As the player opens and closes, all of the line is in its container, and so wherever that is held | `.transition` in an `HStack`, in a `withAnimation` | View Transitions |
| The pill of the volume keys becomes the volume beside the speaker's name as now playing opens, and goes back | the player opened or closed while the keys are in use | shared elements for the pill, the name, the glyph and the bar, in a seekable transition that follows the sheet | where the sheet is; on the line by 90% of the way, and the pill around it fades over the rest. In now playing the line alone shows what the keys change (`lineShowsVolume`) | `matchedGeometryEffect` | a `view-transition-name` on each |
| A line of the lyrics moves on | the song | an animated scroll, and an animated value for each line's light | 0.95 s, easing (0.42, 0, 0.16, 1); the light 0.42 s | `ScrollViewReader`, animated | `scrollTo` driven by a Web Animation |
| The rows follow one another (Cascade) | the song | each row stands where the list was its own delay ago | 50 ms a row, eight rows at most | `.offset` with a delayed animation | `transform` with `transition-delay` |
| The new line hops (Bounce) | the song | a spring at its place with a speed upwards | up 8 dp in 0.11 s, damping 0.45, stiffness 120 | `.interpolatingSpring(initialVelocity:)` | a Web Animation with `linear()` easing |
| The lyrics' timing opens in its place, and closes | pressed; left alone, Back, a press elsewhere | an animated change of content, with its size | its size 0.36 s, no bounce; in 0.36 s, out 0.14 s; the times beside it fade in the same time; the number as the hero's words | `matchedGeometryEffect`, or `.transition(.opacity)` in a `withAnimation` | View Transitions |
| The line in the lyrics' card | the song | an animated change of content, sliding | rolls 0.44 s, bounce 0.14, fades 0.31 s; one too long slides, 0.89 s | `.transition(.push)` | a Web Animation on `transform` |
| The next or previous song in the compact player | a finger to the side | an anchored drag of three places; no pager, for the server says what the next song is only once it plays | past 50% of the width or 500 dp/s; 0.35 s, no bounce; gives 30% where there is no other song; waits up to 1.5 s for the song | `DragGesture` with `onEnded` | pointer events |
| The looks as cards | the player held | a pager for turning; the player itself shrinks into its card by its scale | 0.43 s, bounce 0.12; the chosen card fades off in 0.28 s | a paging `ScrollView` (`scrollTargetBehavior(.viewAligned)`) and `scaleEffect` | CSS scroll snapping and `transform` |
| Home's hero turns | by itself, the remote, a finger | a pager | by itself 1.15 s, asked for 0.6 s, easing (0.32, 0, 0.15, 1); the words travel 60% of the width and are gone at 53%, the picture 18% | a paging `ScrollView` with `scrollTransition` | CSS scroll snapping with a scroll timeline |
| The hero's words change in their place | the track | an animated change of content | in 0.31 s, bounce 0.2, by a third of the height, fading 0.22 s; out 0.16 s, fading 0.14 s | `.transition` | View Transitions |
| A page opens and closes | navigation | the platform's page transition: slide and fade | an eighth of the width, 0.40 s, bounce 0.05; fades 0.36 s | a custom `Transition` on the navigation | View Transitions |
| A card's cover flies into the page it opens | navigation from a card, Back, the back swipe | a shared element in a seekable transition | there 0.51 s, bounce 0.12; back 0.6 s, easing (0.26, 0.04, 0, 1), or (0.33, 0.33, 0.3, 1) under a finger; one page out in 0.14 s, then the other in over 0.26 s | the zoom navigation transition | `view-transition-name` on the cover |
| A page that no cover flew into is carried back | the back swipe | the platform's predictive back | shrinks toward 42%, most of it within 70% of the short side; home in 0.35 s | the interactive dismissal of the zoom transition | none: the browser's own |
| A panel | opened, closed; pulled up and down | the platform's modal bottom sheet | the platform's own | a `.sheet` with `.presentationDetents([.medium, .large])` | a `dialog` with `@starting-style`, and pointer events |
| A panel's page: a speaker's settings, the party's code, and back to the speakers | its control pressed, Back, the back swipe | the page transition above, seekable, in one transition for the title and the rows; the panel's buttons fade in their place | as a page: an eighth of the panel's width, 0.40 s, bounce 0.05; fades 0.36 s; the title's height goes as a row does; a finger that swipes back holds it anywhere | a `NavigationStack` in the panel | View Transitions within the panel |
| The settings of a category, beside the categories on a wide window | another category chosen or under focus | the page transition above, for that part of the page alone | travels only the 16 dp the rows have beside them, from the side the category is on in the list; 0.40 s, bounce 0.05; fades 0.36 s | `.transition` with an `.id` on the detail column | View Transitions within the part |
| The screens before home: who is listening, choosing a server, and the two ways to sign in | its control pressed, the server's answer, Back, the back swipe | the page transition above, seekable, with the logo and the server's address as shared elements that stay; a password and an access token fade in one place, which takes the height of the new one | as a page: an eighth of the width, 0.40 s, bounce 0.05; fades 0.36 s; what stays goes to its new place in 0.36 s, no bounce; a finger that swipes back holds it anywhere | a `NavigationStack`, with `matchedGeometryEffect` for the logo | View Transitions, with a `view-transition-name` on the logo |
| A row opens in its place, or comes into a list or leaves it: a speaker and its controls, a field under its setting, a setting that depends on another and the group it is alone in, the choices of a setting, what a row says under its name, a client certificate and what can be done with it, a server that was found | its control pressed, the server | an animated entry that takes its room and gives it back | 0.36 s, no bounce, for its height and its fade; beside something, as the button that saves a field, a speaker's play button and tick or the queue's Save, the same for its width; among buttons that wrap, as those of an open speaker, the others go to their next place by their bounds; what is lit behind an open row 0.2 s | `withAnimation` around the change, with `.transition(.opacity)` | an animated grid row (`0fr` to `1fr`), or `interpolate-size` |
| The servers that were found, and the question for the local network that stands for them | the system's answer | an animated change of content, fading, with its height | in 0.22 s, out 0.09 s; its height 0.36 s, no bounce | `.transition(.opacity)` in a `withAnimation` | View Transitions, and `interpolate-size` for the height |
| A row goes to another place among the others: a speaker by its new name, a song in the queue | the server, a row's menu | animated bounds in a column, only while the order changes; the list's own animated placement in a list | 0.36 s, no bounce | `withAnimation` around the change of a `ForEach` | View Transitions, or `transform` from the old place |
| A row of Home that is picked up with OK, or dragged, in the editor of Home's rows | Up and Down, a finger | the list's own animated placement for all but the one under the finger, which follows it and then settles; the list scrolls at its edges | 0.36 s, no bounce; a held key moves it a place each 0.12 s | `onMove` of a `List` | the Drag and Drop API with View Transitions |
| A message comes and goes, and those over or under it make room | what it tells of | an animated entry that takes its room and gives it back | fades 0.31 s, no bounce; the room 0.36 s, no bounce | `.transition(.opacity)` in a `withAnimation` | CSS transitions, `interpolate-size` for the room |
| A panel's loading, empty and failed states, and what they stand for | the server | an animated change of content, fading | in 0.22 s, out 0.09 s | `.transition(.opacity)` | View Transitions |
| The stars of the audio path, and its verdict | another song | an animated value; an animated change of content | the stars 0.36 s; the verdict as the hero's words | `.animation`; `.transition` | CSS transitions |
| A choice is ticked; the arrow of a row that opens turns; the chosen category lights; a number between its two buttons, a text in a row, or the words of the button that copied the report, changes | pressed, the server | an animated value; an animated change of content | the tick, the arrow and a ground 0.2 s; a number or a text as the hero's words | `.animation`; `.contentTransition(.numericText())` | CSS transitions |
| A text or a report that takes a moment to load | it is there | an animated value; an animated change of the list | fades in 0.36 s; a part that comes into the report later moves the rest as a page moves | `.opacity`; `.transition` in a `List` | CSS transitions |
| A small menu | its control pressed | an animated entry from where the control is | from 30% of its size, solid at 40% of the way; opens 0.42 s, bounce 0.05; closes 0.38 s; each row 4% of the way behind the one before | `Menu` | the Popover API with `@starting-style` |
| The list behind the chevron | the chevron | an animated entry | from 70% of its size, rows 40 ms apart, 0.39 s, bounce 0.24; leaves in 0.32 s; dims in 0.26 s | `.transition(.scale)`, with a delay for each row | Web Animations with a delay |
| The compact player comes, and joins the bar on a wide window | something plays | animated values | rises 0.36 s, bounce 0.1; joins 0.32 s, bounce 0.14, seen from 40% of the way | `.transition(.move(edge:))`; `matchedGeometryEffect` for the bar's mark | CSS transitions |
| A switch, and the bar of a volume | pressed, the server | an animated value | 0.16 s, no bounce | `Toggle`; `.animation` | CSS transitions |
| The mark of the current destination | navigation | two animated edges, the front one ahead | front 0.27 s, bounce 0.07; back 0.38 s, bounce 0.05 | `matchedGeometryEffect` | CSS transitions on both edges |
| The player's buttons hide, and come back; the turntable, the words and the lyrics take their room and give it back | nobody used them for the time chosen in Settings; any use, for a finger once it lifts | one animated value for all of it, which turns back halfway | go in 0.6 s, come in 0.35 s without bounce; the buttons are gone by 40% of the way | `.opacity`, `.offset` and `.scaleEffect` in one `withAnimation` | CSS transitions |
| A button is pressed | touch, OK | an animated scale | glyph to 84%, 0.23 s, bounce 0.23; in the compact player to 86%, bounce 0.46 | a `ButtonStyle` with a spring | a CSS transition |

These the app draws itself, as no platform has them. What says where they are is plain functions without drawing, to be ported as they are:

| What | Why | Values | Where |
|---|---|---|---|
| The record turns | it is one object with its own speed, which it reaches and loses | a turn in 13.8 s; 0.6 s to its speed and from it | `VinylRecord.kt` |
| The arm follows the song, and seeks under a finger | its place is the song's position on the groove, turned about a pivot | swings on and off in 0.9 s; lifted 0.18 s, stays 0.45 s, sinks 0.32 s | `Tonearm.kt`, `ArmDrag.kt` |
| Artwork, backdrop and hero picture change with the track | the platform's crossfade makes both see-through, so that the dark behind them shows halfway, and it fades whole layouts, while these are painted in one pass, also into the soft edges of lists. A change in the middle of a fade goes on from what shows | 0.6 s | `Crossfade` in `ThemedBackdrop.kt` |
| The hero's picture wipes to the next | a soft edge that travels through both | 1.15 s, the edge 55% of the width | `HomeHeroArt.kt` |

## Icons

Every icon is an entry of `AppIcons` (`theme` module), named by what it is for, and is drawn by `CasaIcon`. The drawings are from the [Solar](https://github.com/480-Design/Solar-Icon-Set) set, in two of its styles:

- **Bold**: play, pause, previous, next, starting, the three dots, the star, what stands in for a missing picture, and whatever is selected or on: the destination in view, liked, disliked, a checked speaker, the active speaker.
- **Linear**: everything else. Shuffle and repeat stay Linear when they are on, in the accent color.

The lines of a Linear icon are 2 thick on a TV and 1.5 elsewhere, on the grid of 24 (`iconStroke`). `ProvideWindowLayout` sets it once for the window.

A picture that an item does not have, or that cannot be loaded, is replaced by the icon of the item's kind, on every screen and device: `placeholderOf` (`core`, `image/Placeholder.kt`) alone decides which, `Placeholder.icon` has its drawing, and `Placeholder.drawable` the same one for the car and the widget. While a picture is still on its way only the fill shows.

| Kind | Icon |
|---|---|
| Artist | `MissingArtist`, a person |
| Album | `MissingAlbum`, a record |
| Track, genre, folder, and what is of no known kind | `MissingMusic`, a note |
| Playlist | `MissingPlaylist`, a list with a note |
| Radio station | `MissingRadio`, a radio |
| Audiobook | `MissingAudiobook`, a book |
| Podcast and episode | `MissingPodcast`, a microphone with headphones |

Only the icons in use are in the repository. `theme/icons/solar/manifest.txt` lists them, and the SVGs lie beside it, outside what the app is packaged from. To add an icon:

1. Add a line to the manifest: the name, `solar` (the set), `extension` ([solar-icons](https://github.com/saoudi-h/solar-icons), for what the set lacks) or `drawn` (our own SVG in `theme/icons/solar/drawn`), and the path of the drawing there.
2. Run `python scripts/icons.py`. It fetches the SVG from the pinned commit where it is missing, and writes `AppIcons.kt` and the drawables of the widget and the car. Commit all of it. It names SVGs that no line uses: delete those.

A drawing of our own is on the grid of 24, with lines of 1.5, round ends and Solar's smooth corners.
