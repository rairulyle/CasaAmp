# CasaAmp

A Music Assistant client for the living room. Built for Android TV and a remote, with big artwork, colours taken from the cover, a turntable, and an honest look at how your music reaches the speaker.

<p>
  <a href="#download">Download</a> ·
  <a href="#features">Features</a> ·
  <a href="#requirements">Requirements</a> ·
  <a href="#building">Building</a> ·
  <a href="#licence">Licence</a>
</p>

<p align="center">
  <img src="docs/readme/home.jpg" alt="Home, coloured by the focused album" width="49%" />
  <img src="docs/readme/now-playing-vinyl.jpg" alt="Now playing in the Vinyl look" width="49%" />
</p>
<p align="center">
  <img src="docs/readme/library.jpg" alt="Library, coloured by the focused album" width="49%" />
  <img src="docs/readme/audio-path.jpg" alt="The audio path panel" width="49%" />
</p>
<p align="center">
  <img src="docs/readme/stats.jpg" alt="Listening stats" width="49%" />
  <img src="docs/readme/speakers.jpg" alt="The speakers panel" width="49%" />
</p>

## Download

Builds are on the [Releases](../../releases) page, one APK for TV and tablet.

| Device | How |
| --- | --- |
| Android TV, Google TV | `adb install -r casaamp-<version>.apk`, or a downloader app on the TV |
| Phone, tablet | Open the Releases page in the browser, download the APK and open it |

The first sign-in can be done with a code or QR from another device, so you never type a password with a remote.

## Features

### Browse
- Home follows the rows and order you chose in Music Assistant's Discover page
- Library by artist, album, playlist, track, radio and genre, each with its own sort order and a jump to any letter
- Artist pages with popular tracks, albums, EPs and singles, the albums an artist appears on, and similar artists
- The whole screen takes its colours from the artwork in view
- Hold OK on any card for play next, add to queue, shuffle, endless mix, like and add to playlist

### Search
- Search by voice or with the keyboard, with your recent searches a press away
- Results across artists, albums, tracks, playlists and radio

### Now playing
- Two looks: a full cover, or a turntable with the cover as the record's label
- Lyrics that follow the song
- Like, add to playlist, sleep timer, and the artist and album one press away
- Shows by itself after a minute of music, if you want it to

### Audio quality
- A hi-res or lossless badge on every track, and the format that really reaches the speaker
- The audio path: five stars, what each change costs, and which stage made it
- Turn off normalisation, DSP or crossfade for a speaker straight from the panel
- For the device itself: the output it plays through, the format it runs at and what it supports

### Speakers
- Play to any Music Assistant speaker, and move the queue between them
- Group speakers on the fly, with one volume for the group
- The TV is a synchronised speaker itself, and steps aside when a video or the Assistant needs the sound

### Queue
- Play next, add to queue, shuffle and endless mix from any track, album, artist or playlist
- Autoplay when the queue ends, shown where it takes over
- Save the queue as a playlist

### Stats
- Plays over time, your busiest day, and your top tracks, artists and albums

### Accounts and appearance
- Several accounts on one device, with a "Who's listening?" screen and each person's own speaker, sort orders and searches
- A look per area: colours, Home, Now playing and Library

## Requirements

- Music Assistant 2.10.7 or newer. Stats, jump to a letter and a few other features need 2.11.
- Android 9 or newer.

## Building

Set `JAVA_HOME` to Android Studio's `jbr` folder, then:

```bash
./gradlew :core:jvmTest :android-app:assembleDebug
```

| Folder | What it holds |
| --- | --- |
| `core` | The server connection, session and playback logic, shared by every platform (Kotlin Multiplatform) |
| `theme` | Colours from artwork, shapes, type and the turntable |
| `android-app` | The Android app |
| `vendor/sendspin-kmp` | The Sendspin audio client from Music Assistant's mobile app |
| `docs` | Design notes, the fake development server, and the checklist for a real TV |

`docs/dev-server.md` describes a fake Music Assistant server for development without a real one. `docs/releasing.md` describes how builds are published. `docs/tablet.md` describes the app on a phone, tablet or foldable.

## Credits

- [Music Assistant](https://music-assistant.io), which CasaAmp is a client for, and whose Sendspin client plays the audio (Apache 2.0, in `vendor/sendspin-kmp`).
- [Mochy Music](https://github.com/realidkroo/Mochy-Music), whose turntable the Vinyl look is adapted from (GPL-3.0).

`NOTICE` lists every part that comes from another project.

## Licence

CasaAmp is free software under the GNU General Public License, version 3 or later: see `LICENSE`. Anyone who distributes it, changed or not, must offer the source under the same licence.
