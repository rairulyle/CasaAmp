# CasaAmp on a phone, tablet or foldable

The same app and the same screens as on a TV, working by touch and fitted to the window. It is a first step: a native phone and tablet interface on the shared `core` comes later. One APK serves everything; on a TV of 960 × 540 dp, which is what Android TV reports at any resolution unless a maker changes it, every size is the one the screens were designed with.

## Install

1. On the phone, turn on Developer options and USB debugging, connect it and accept the question on its screen.
2. `adb devices` lists it with a serial. A TV can be listed too, so name the phone in every command.
3. Build and install:

```sh
./gradlew :android-app:assembleDebug
adb -s <serial> install -r android-app/build/outputs/apk/debug/android-app-debug.apk
```

The Releases page has the same APK to download on the phone itself (see `docs/releasing.md`). If it is signed with another key than this build, Android refuses one over the other until the installed copy is uninstalled, which also forgets its sign-in and its speaker's identity.

CasaAmp then stands in the app drawer. Over a network at home it finds the server by itself, as on a TV.

## What follows from the window

All of it is in `WindowLayout` (`ui/common/WindowLayout.kt`), which `WindowLayoutTest` checks for a TV, a foldable open and closed, turned, and in split screen. Screens ask it; none has a breakpoint of its own.

| Window | What changes |
|---|---|
| 960 × 540 dp (a TV) | every value is the one the screens were designed with |
| under 600 dp wide, or half open as a book | two bars at the bottom, one over the other and 24 dp from the sides (half open under 700 dp high beside each other, one on each side of the fold): the compact player, and Home, Search, Library and Stats. The speaker and the account stay at the top right, and the section's name, or a back button on a page, stands at the top left |
| wider | one bar carries both, the compact player at its left. It stands in the middle at the bottom, with the same row at the top; in a low window (under 480 dp, from 760 dp wide) and on a TV it stands at the top, with the speaker and the account beside it. Without a compact player it is as wide as its destinations |
| under 840 dp, unless low | Library's heart, source and order go under the tabs |
| under 680 dp | Settings shows the categories alone; one opens over them and Back returns |
| under 600 dp (compact) | panels fill the window and have a Close button; an item page's artwork stands above its text; Stats' figures stand two in a row; Search's microphone gives its place to the clear button once something is typed |
| under 600 dp high, with the bar at the top (a TV too) | Home's hero keeps its title to one line, at the left |
| half open, as a book | the compact player, the panels and Settings' two panes each keep to one side, and so do the destinations in a low book, else two of them stand on each side; signing in has the form in one half and the other ways in the other; Library has as many columns on each side, and an item's words begin in the second half |
| Library | as many columns as fit cards of a TV's size, at least two |
| an item's page | the artwork gives way to the buttons: smaller in a compact window under 720 dp high, so Play is in view, and beside the text as large as leaves Play, Shuffle, the heart and the menu one row |

The same in every window and on a TV: Library has no hero; every row and card whose original is hi-res or lossless has its small badge, and lossy ones have nothing; an item's page has Play, Shuffle and the heart, with everything else in a menu; a track, folder or queue row has its actions in a menu with names; a speaker's row has Play and an arrow in it, and its level where the panel is at least 480 dp wide.

A list of Library sorted by name that is longer than a page of 96 items has a bar of letters at its trailing edge (from 2.11, for artists, albums and tracks). It is always there, faint, and bright while used. A finger on it, or dragged along it, moves the list to that letter and shows the letter large beside the finger; with a remote or a keyboard it is one stop, right of the last card and of the order, where Up and Down go from letter to letter and OK or Left goes into the list. It stands in the margin and takes from the list only what does not fit there (`WindowLayout.indexBarInList`). Where the letters do not all fit, dots stand for some. Which letters there are, where each leads and which one is under the finger is decided by `LetterIndex` and `IndexStrip` in `core`.

Home has the same hero on every device: a few pages, turned with a swipe or with Left and Right, each with its artwork from edge to edge behind the top of the page, under the status bar, melting into the backdrop at 60% of the window's height, or higher up where a shelf would not fit under that (on a TV at half). The first page is the playing or paused track, with its title, its artist, how much of it has played and one button. Behind it stand up to five items of Home's own shelves, one of each shelf in turn, under their shelf's name; without the track, the first of them comes first. What plays, its album and what it is played from are not among them, nor is an item without artwork while others have some. Pages are only added at the end while shelves load, and a page that is looked at stays in view when others come or go. No page turns by itself. While one turns, its artwork moves slower than its words and the next one wipes over it; when the page scrolls, the artwork lags a little. With "reduce effects" they only fade.

The button and the dots stay in place while the pages turn. The hero is as tall before its first picture is there, and without one, so the shelves under it never move; only with nothing to show at all it is not there. In a window wider than a phone's the shade behind the text thins out over all the width the text leaves, so it has no edge and the artwork is bright at the other side. What it shows is decided by `homeHeroOf` in `core`. It scrolls with the page.

The compact player is away while the hero shows the same track: `compactPlayerShown` in `core`. It is there as soon as the hero is on another page or out of view. Its place over the destinations stays empty meanwhile; the one bar closes around the destinations and opens again.

Which bars a window has is decided by `barArrangement` in `core`. The parts are the same in both: the compact player with play and next, and the destinations, an icon each with a mark that slides to the current one. All stand on one surface (`Modifier.barSurface`), dark, in the music's colors and without an outline: each of two bars on its own, the one bar's parts together on the bar's. The one bar at the bottom or in a low window adds the previous song where it has its full 340 dp for the compact player.

Now playing is one design on every device, a TV included. What follows from the window's shape:

| Window | Cover | Vinyl |
|---|---|---|
| wide, or upright from 600 dp wide and up to 4:3, such as an open foldable | the cover at the left from edge to edge, the text beside it on the blurred artwork; in an upright window it has half of the width where the text keeps its room | the turntable at the left, in the left half, or in 44% of the width where the window is too low for one as wide as its half |
| any other upright one: a phone, a tablet | the cover above the text, over the whole width | the turntable behind the whole window and as wide as it, the buttons and the words over its lower part |
| half open | the cover in one half, the text and controls in the other: beside each other as a book, above and below as a laptop | the same, with the turntable in its half |

The turntable is the TV's own, with its plinth, and fills its section up to the window's edges. The record passes under the status bar and runs off the window; the arm with its base, rest and lever starts below the bar and is always whole. Where the section meets the text the plinth fades into the backdrop, and above the text the bottom of the record with it, so no edge parts the two (`placeIn` in the `theme` module; the section is `VinylPlace` in `ui/tv/nowplaying`). Above the text of a wide window, such as a tablet's, it takes the height that the column does not need.

The turntable is one object: its record, platter, plinth and arm always have one scale. On an upright phone the record is up to 1.35 times as wide as the window, and wider than it even on the smallest, and the rest gives way to it in this order (`VinylPlace`): the column of pills becomes a row, then the title's second line goes, the line with the speaker and the volume, the quality's file info (its badge goes after the names), the album's own row and the gaps. Then the turntable gets smaller, as a whole. The lyrics' card goes last, in either look only in a window under 335 dp high at the normal size of the text, which no phone, tablet or foldable has unless two apps share it. In a wide window held upright, such as a tablet's, the record may not fill the width: there it takes what the words and the card leave.

The artwork gives way to the text and the controls, and goes when less than 120 dp is left for it. Where the text and the controls still lack height, the title and the names keep one line each; lower still they scroll. No control is squeezed below 48 dp of room.

The lyrics are never among these: a card stands at the bottom, under the column with the text and at most 600 dp wide, and opens them over the whole window. It has one line. Where the column beside the artwork has the room (`ColumnStand`) the lines flow there instead as on their page, without a card, and are pressed and pulled as it is. There the cover and the controls stand beside the lines wherever the player has columns (on their own half in a book), and else above and below them. Now playing opens on the player, on a TV too. Whether someone has the lyrics open or in the card holds from track to track, also past a track without lyrics.

On the surface stand only the like, previous, play and next (with the 30 s skips for an audiobook or a podcast episode), one arrow for everything else, and between the times the speaker's name, which opens the speakers, with a slider for the volume beside it (what the volume keys change, so none for a speaker they do not change; Settings, Playback switches it off). Where the name would lose its room to the slider, the slider goes. In Cover the buttons stand large in a row under the bar. In Vinyl they are pills over the turntable, always clear of the arm wherever it is: a column above the title or beside it, or, where a whole arm leaves that no height and for spoken items, a row above the title. They stand right over the title, and another title moves them only once no finger is about to press them. Beside the turntable in a low window they stand large in the row, as in Cover. The arrow opens a list over the player: speaker, queue, shuffle, repeat, sleep timer, add to playlist, lyrics, audio path and party, each only where it does something, with its current state, and with a remote or a keyboard also the looks. The artwork above gets all the height these leave, up to 60% of the window.

The controls rest: while music plays and nothing has been touched or pressed for 3 seconds, or the time chosen in Settings, they fade, and the artwork, the words and the lyrics stay and take their room (`ControlsRest` in `core`; what grows is in `docs/theming.md`). Any touch or key brings them back, a touch as it ends, and a finger that does so presses nothing. They never go while the music is paused or starting, while the actions, the looks, a panel or the lyrics' timing are in use, or with touch exploration on.

The system's bars and a camera cutout are kept clear everywhere, and the keyboard takes its room from the screen instead of covering the field. Turning, folding and resizing keep the page, an open panel and the list's place.

## Foldables it is fitted to

`WindowLayoutTest`, `ColumnPlanTest` and `VinylPlaceTest` have their windows by name (`Folds`).

| | Pixels | dp at 480 dpi | Fold |
|---|---|---|---|
| Galaxy Z Fold8, cover display | 1248 × 1972 | 416 × 657 | |
| Galaxy Z Fold8, inner display | 2448 × 1848 | 816 × 616, wider than high; turned, 616 × 816 | in the middle of the long side |
| Galaxy Z Fold8 Ultra, cover display | 1080 × 2520 | 360 × 840 | |
| Galaxy Z Fold8 Ultra, inner display | 2256 × 2504 | 752 × 835, higher than wide; at 420 dpi 859 × 954 | in the middle of the short side |

The pixels are Samsung's. The densities are not published: the Ultra's come from a developer's device, the Fold8's 480 dpi is what others estimate. Its display size setting changes them. The Fold8's inner display is so low that its half-open book has the bars beside each other. Both have one bending display: the fold hides nothing, and Android tells of it as separating only while it is half open.

## What a finger does

One rule covers focus: **by touch only text fields take focus** (`byTouch()` in `ui/common/Touch.kt`). No ring stays behind, and nothing opens, closes or is chosen by focus. The first key of a keyboard or remote brings focus back. A TV never counts as touched. A mouse or trackpad (DeX, a Chromebook) works as with keys, and shows the buttons a finger has: the three dots of a row, Play in the compact player.

| On | A finger |
|---|---|
| a card, or the words under it | opens it or plays it; held: the menu a held OK opens |
| the open section in the bar | goes to the top of its list; in Search, to the field |
| a row | plays it; its three dots, or holding the row: its actions with their names |
| a speaker's row | chooses it; Play in it plays and pauses there; the arrow at its end, or holding the row: its volume |
| the volume bar | drags the level up or down from where it is; touching the bar changes nothing. It goes up by at most 5 at a time, about 7 times a second, and by 15 in one drag; down it follows the finger. A quick swipe to the right closes the panel and leaves the level alone. The group's bar only shows: its level has the two buttons |
| the progress bar | drags the place, or goes to the place touched |
| the turntable's arm | moved across the record it seeks, once, when it is let go; pulled along, held or tapped it is as the rest of the artwork |
| the volume beside the speaker's name | drags the level as in the speakers' panel, at most 15 up in one drag; its glyph mutes |
| Home's hero | swiped, turns its pages; opens now playing, or the item it shows; its button plays and pauses |
| the compact player | opens now playing, which grows out of it; pulled up from the bottom of the window, that follows the finger; pulled to a side, it goes to the next or the previous song; its buttons play, pause and go to the next song |
| the lyrics' card | opens the lyrics; pulled up, it follows the finger |
| the open lyrics | a line of synced lyrics goes to that line in the song; touching the lines also shows the control for their timing under them for 5 seconds. Pulled down, or with a press on the handle, they close |
| now playing | brings back the controls once they rest. Held where there is no control, it offers its looks. It is a sheet over the page it was opened from: pulled down, it shows that page, darker, behind its rounded edge, and closes, into the compact player where the page shows one at the bottom, else down the window; a tap on the handle at its top closes it too. With its actions, the lyrics or the looks open over it, Back, a pull and a handle close those first, one at a time (`PlayerLayers`) |
| a panel | closes it by a touch beside it, a swipe to the right, Back or Close |
| Remove account, Sign out, Clear | asks first, and a double tap only asks; the question goes by itself after a few seconds |

Back goes back a page, from Search, Library or Stats to Home, and from Home out of the app.

## What a remote does in now playing

The same parts, each with the focus ring. Something always has the focus: play when the player opens, or when a look or a track takes away what had it. What has it when the controls go has it still when they come back.

| On | Keys |
|---|---|
| the player or the open lyrics, controls resting | nothing shows the focus. OK pauses and resumes and brings the controls back, an arrow only brings them back. Media keys always do what they say, and bring them back too |
| the row or the pills | Left and Right, or Up and Down, along them; from the row Up goes to the speaker, then the bar, the quality, the names, the like and "more", and the handle |
| the bar | Left and Right seek |
| the volume beside the speaker's name | Right from the name goes to it; Left and Right change it by 5, OK mutes, Up and Down leave it |
| any control, OK held | the looks as cards: Left and Right move, OK chooses, Back leaves |
| "more" | its list keeps the focus; Back closes it and returns to the arrow |
| the lyrics' card | OK opens the lyrics |
| the open lyrics | play has the focus; Right from the buttons goes to the lines, one of which has the ring: Up and Down move it, OK goes to that line in the song and Right reaches their timing. Lyrics without times scroll. Back, or OK on the handle above the bar, returns to the card |
| Back | the looks, the lyrics, the actions and the player, one at a time |

## Provisional

- Moving a queue item is a menu entry per step; there is no dragging.
- Half open, shelves and track rows still run across the fold, and as a laptop Library's grid does: a card or a row can lie on it. The bars, panels, Settings, sign-in, Library as a book and now playing do not.
- Text sizes are a TV's.
- "Show now playing after a minute" still says "no button is pressed".
- The code's package is still `ui/tv`, and logs say "this TV".

## First run on the foldable

Start with the volume low. Write down what differs from "Expected".

1. **Closed.** Open CasaAmp from the app drawer. Expected: its own icon there, then Connect with nothing under the status bar, the camera or the gesture bar. Touch the address: the keyboard opens and the field stays in view. Sign in.
2. Home, Library, an album, Search with the keyboard open, Stats and Settings. Expected: nothing cut off, overlapping or out of reach; four destinations at the bottom, each easy to hit.
3. Open now playing in Cover and in Vinyl (Settings, Appearance, Now playing). Expected: every button in reach of a thumb. Drag the progress bar; the music goes there once, when you let go.
4. Speakers: open a speaker's volume. **First touch the bar at its far end without moving.** Expected: nothing changes. Then drag a little: the level moves by as much. Drag far and fast: it goes up by 15 at most.
5. **Open the phone on an album's page, on an open queue and on a Settings page.** Expected: the same page, now wide, in place. Close it again: the phone may lock, by its own setting; the page is still there after unlocking.
6. **Open, held wide.** The steps of 2 and 3. Expected: the bar at the top on one line, two panes in Settings, the panels at the right with the screen still visible beside them. Swipe one away; close one by touching beside it.
7. **Open, held upright.** Expected: the destinations at the bottom; in now playing the artwork at the left, and beside it the text, the controls and the flowing lyrics.
8. **Split screen**, CasaAmp in half and then a third of the open screen, and in a floating window. Expected: it fits each time, and goes on playing.
9. Half open on now playing: as a laptop the artwork stands up and the controls lie flat; as a book they are on either side. Expected: it changes as you bend it and nothing jumps back and forth at one angle. Then Home, Settings and a panel as a book. Write down whether a card on the crease bothers you.
10. **Back** by the gesture from every kind of page. From the right edge it must not also swipe a panel. Double tap Sign out: it only asks.
11. Turn on this phone's speaker in Speakers and play to it. Expected: the question about notifications the first time; allow it. Then:
    - lock the screen and leave it for ten minutes: the music goes on; the lock screen shows the track and its buttons work;
    - go to another app, then swipe CasaAmp away from the recent apps while music plays: it goes on;
    - take a call, or play a video: the music pauses, and comes back when a call ends;
    - connect and disconnect Bluetooth headphones: write down what happens;
    - leave it paused overnight, then look for it in Music Assistant: write down whether the phone is still listed.
12. If the music stops with the screen off, set the app's battery use to Unrestricted in Android's settings (Samsung also has a list of apps that never sleep) and try again. Write down which was needed.
13. Refuse the notification question on another run. Expected: music plays all the same, without the notification.
