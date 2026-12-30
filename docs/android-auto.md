# Android Auto

In a car CasaAmp shows Home, Playlists and Library, answers search and "play …", and plays on this device, whose sound the car takes over.

## How it is built

What a car may list, hear and do is decided in `core` (`core/.../car`), without Android:

| File | What it decides |
|---|---|
| `CarNode.kt` | the places of the tree and their ids, the tabs, what is a tile and what a row |
| `CarCatalog.kt` | what each place lists, from the same lists and in the same order as the app's screens; a long list is cut at 100 and ends with "More", as a car asks for no pages |
| `CarSpeaker.kt` | which speaker an act from the car touches |
| `CarPlayback.kt` | playing, searching, and what is said when that fails |
| `CarVoice.kt` | what "play …" means |
| `CarButtons.kt`, `CarLyrics.kt` | the player's buttons, and the words of the song |

The app offers that in two ways, and the car picks:

1. **The browse tree** of the media session: `PlaybackService` is a `MediaLibraryService`, and `CarSessionCallback` and `CarTree` give the car its items. Every car has this.
2. **Screens of its own**, from the Car App Library's media templates (`CasaCarAppService`, `CarTabsScreen`, `CarListScreen`, `CarPlayerScreens`), where Android Auto supports Car API level 8: shelves as tiles, shuffle on a list, and lyrics. They are adapted from Mochy Music (see `NOTICE`).

Covers go through `CarArtProvider`, as a car loads pictures only from an app on the same device.

## Which speaker plays

Only this device, whatever speaker the app has selected, and that selection stays as it is. If this device plays along with other speakers, starting something in the car takes it out of the group first (or lets the others go, if it leads them); pause only leaves; next, seek, shuffle and repeat are refused, as the others would hear them. If this device's player is switched off or does not connect within 10 seconds, nothing plays and the car says so.

## Test without a car

Automated: `CarPlaybackTest` and the others in `core/.../car`, `CarTreeTest`, and on an emulator or device where nobody is signed in to the debug build:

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

## Google Play

An app that declares Android Auto gets a review against the car quality guidelines, and the car's form factor has to be opted in to in the Play Console. The media templates are in beta: as of December 2026 an app with them can only go to the internal and closed testing tracks, so a public release there needs the `template` line in `automotive_app_desc.xml`, the `MEDIA_TEMPLATES` permission, the Car API level and `CasaCarAppService` taken out of the manifest. "Lyrics on the player" is off until it is chosen, as the guidelines forbid text that scrolls by itself.
