# Android Auto

In a car CasaAmp shows Home, Playlists and Library, answers search and "play …", and plays on this device, whose sound the car takes over.

## How it is built

What a car may list, hear and do is decided in `core` (`core/.../car`), without Android:

| File | What it decides |
|---|---|
| `CarNode.kt` | the places of the tree and their ids, the tabs, what is a tile and what a row |
| `CarCatalog.kt` | what each place lists, from the same lists and in the same order as the app's screens; a list of the library, an album, a playlist or a podcast is given 100 at a time and ends with "More", as a car asks for no pages; a shelf of Home has up to 12 items, an artist 10 tracks and 100 releases, and a genre or a search what the server sends, without "More" |
| `CarSpeaker.kt` | which speaker an act from the car touches |
| `CarPlayback.kt` | playing, searching, and what is said when that fails |
| `CarVoice.kt` | what "play …" means |
| `CarButtons.kt`, `CarLyrics.kt` | the player's buttons, and the words of the song |

The app offers that in two ways, and the car picks:

1. **The browse tree** of the media session: `PlaybackService` is a `MediaLibraryService`, and `CarSessionCallback` and `CarTree` give the car its items. Every car has this.
2. **Screens of its own**, in builds with `casaamp.carTemplates` (below), from the Car App Library's media templates (`CasaCarAppService`, `CarTabsScreen`, `CarListScreen`, `CarPlayerScreens`), where Android Auto supports Car API level 8: shelves as tiles, shuffle on a list, and lyrics. Parts of them are adapted from another project (see `NOTICE`).

Covers go through `CarArtProvider`, as a car loads pictures only from an app on the same device.

## Which speaker plays

In a car, only this device, whatever speaker the app has selected, and that selection stays as it is. Nothing done in a car starts, changes or stops the music of another speaker. When this device plays along with others:

- **Starting something** takes this device out of the group first. The others play on: if this device led them, it takes itself out, and the server gives them another leader and the queue. Servers before 2.10.16 are not known to do that, and would stop them all, so there nothing starts while the group plays, and the car says why. The same goes for a group that is just starting, on every server. A silent group is let go.
- **Play with nothing chosen** changes nothing in a group, as Android Auto sends one by itself when it connects: getting into a car is no reason to change the music at home. If the group is silent, the car says "Paused with other speakers. Choose something to play here."
- **Pause** takes this device out of a group that plays, in the same way. On a server before 2.10.16 a leader cannot leave without silencing the others, and Music Assistant has no way to pause one speaker of a group: a pause for one is passed on to them all. So there it is refused, and the car plays on until its volume is turned down or the group is changed in the app.
- **Next, seek, shuffle and repeat** are refused, as the others would hear them.

If this device's player is switched off or does not connect within 10 seconds, nothing plays and the car says so.

**Outside a car**, "Play … on CasaAmp" said to an assistant plays on this device as it stands, together with its group. What goes wrong shows in the app's own message.

## Who may use it

A car has to bind the playback service, so the service is open to every app on the device. These things keep that safe:

- `CarSessionCallback` lets in only apps that may control media, and Android Auto and the assistants where they came with the device.
- `PlaybackService` ignores a start that is not from this app, as Media3 believes what a start says: only this app's own starts carry its mark, and the buttons of the notification name the session, whose id is new each time.
- A foreign `startForegroundService` obliges the service to come to the foreground, or Android ends the app: it does so for a moment. A foreign `stopService` has no effect, as the app keeps its service bound (`ServiceHold`) while it is wanted.
- What is handed out says nothing about the server: a cover goes by a made-up name (`CarArtProvider`), and the id of an item is encrypted (`CarIds`), as the uri of a radio station can hold an address with a sign-in.

## Test without a car

Automated: `CarPlaybackTest` and the others in `core/.../car`, `CarTreeTest` and `CarAccessTest`, and on an emulator or device where nobody is signed in to the debug build:

```sh
./gradlew :android-app:connectedDebugAndroidTest
```

By hand, against the [dev server](dev-server.md), with the debug build. `CarProbeReceiver` browses and plays with the platform's media browser, as Android Auto does, and logs what comes back:

```sh
P=com.skullpluggery.casaamp.dev/com.skullpluggery.casaamp.debug
adb shell am broadcast -n $P.DebugPreferencesReceiver --es own_player dev-kitchen --ez in_car true
adb shell "am broadcast -n $P.CarProbeReceiver --es open 'Library/Albums'"
adb shell "am broadcast -n $P.CarProbeReceiver --es play 'Playlists/Night Ferry to Ostrel/The Orchard'"
adb shell "am broadcast -n $P.CarProbeReceiver --es speak 'hollow gardens'"
adb shell am broadcast -n $P.CarProbeReceiver --es press next
adb shell am broadcast -n $P.CarProbeReceiver --es custom SHUFFLE
adb shell am broadcast -n $P.CarProbeReceiver --ei key 87   # a media key, as the system hands it to the session
adb shell am broadcast -n $P.CarProbeReceiver --ez player true
adb logcat -s CasaAmp.CarProbe CasaAmp.Car
```

`own_player` has a speaker of the dev server stand in for this device, and `in_car` has the app believe that it is connected to a car. Start with the app in front: the probe is part of the app, so Android does not let it start playback from the background, as it lets a car.

## Test with the Desktop Head Unit

Android Auto on the device has to be the full app, updated from Google Play. The emulator's images have only a stub, whose update needs a Google account.

1. Install the head unit: `sdkmanager "extras;google;auto"`, or `sdkmanager "extras/google/auto"` where that is not found.
2. In Android Auto's settings, tap the version ten times for the developer mode. In the developer settings, turn on **Unknown sources**: without it Android Auto lists no app that is not from Google Play.
3. Choose **Start head unit server** in the menu.
4. `adb forward tcp:5277 tcp:5277`, then run `desktop-head-unit` from `extras/google/auto` in the SDK.
5. Under **Customize launcher**, check that CasaAmp (or CasaAmp Dev) is listed.

Things only a head unit or a car shows: the look of both kinds of screens, the keyboard and voice search, how quickly sound starts, and that Android lets playback begin while the app is not open.

## Builds with and without the media templates

Google Play takes an app with the media templates only in its internal and closed tests (they are in beta, as of December 2026). So everything that declares them is in `android-app/src/carTemplates`, and `casaamp.carTemplates` decides whether a build has it:

| Build | Without the property |
|---|---|
| debug, perf | has them |
| release APK | has them, unless the same run also names the bundle: both share one manifest |
| release bundle | does not, or fails to build |

`-Pcasaamp.carTemplates=true` or `false` decides for every build of the run, and only `true` gets them into a release bundle. The release workflow builds the APK and the bundle in two runs and says which is which:

```sh
./gradlew :android-app:assembleRelease -Pcasaamp.carTemplates=true
./gradlew :android-app:bundleRelease -Pcasaamp.carTemplates=false
```

`check<Variant>ApkCarTemplates` and `check<Variant>BundleCarTemplates` run with every `assemble` and `bundle`, and fail if the merged manifest does not match. A build without the templates still works in every car, through the browse tree.

## Google Play

An app that declares Android Auto gets a review against the [car quality guidelines](https://developer.android.com/docs/quality-guidelines/car-app-quality), and the car's form factor has to be added in Play Console. "Lyrics on the player" is off until it is chosen, as the guidelines forbid text that scrolls by itself.

## When moving to Car App Library 1.9

`Action.MEDIA_PLAYBACK`, the round button for the player in `CarListScreen.kt`, is not supported from Car API level 9 on: there the car shows a miniplayer by itself, which opens the player with `ACTION_SHOW_MEDIA_PLAYBACK`. `CasaCarAppService` takes that already. So leave the button out where `carContext.carAppApiLevel` is 9 or more, and check on a head unit that the miniplayer is there.
