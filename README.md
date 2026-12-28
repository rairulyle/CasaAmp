# CasaAmp

A Music Assistant client for every screen you listen on. Big artwork, colours taken from the cover, a turntable, and an honest look at how your music reaches the speaker.

<p>
  <a href="#platforms">Platforms</a> ·
  <a href="#download">Download</a> ·
  <a href="#features">Features</a> ·
  <a href="#requirements">Requirements</a> ·
  <a href="#building">Building</a> ·
  <a href="#licence">Licence</a>
</p>

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/readme/home.jpg" alt="Home, coloured by the focused album" />
      <br /><b>Home</b><br /><sub>Shelves from your server, coloured by whatever is in focus.</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/readme/now-playing-vinyl.jpg" alt="Now playing in the Vinyl look, with synced lyrics" />
      <br /><b>Now playing</b><br /><sub>A spinning record with synced lyrics beside it.</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/readme/library.jpg" alt="Library, coloured by the focused album" />
      <br /><b>Library</b><br /><sub>Sort, jump to a letter, filter by source, and see each album's quality.</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/readme/audio-path.jpg" alt="The audio path panel" />
      <br /><b>Audio path</b><br /><sub>Every step between the file and the speaker, and what each one costs.</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/readme/stats.jpg" alt="Listening stats" />
      <br /><b>Stats</b><br /><sub>Plays, busiest days and what you listen to most.</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/readme/speakers.jpg" alt="The speakers panel" />
      <br /><b>Speakers</b><br /><sub>Pick a speaker, set its volume, or play several together.</sub>
    </td>
  </tr>
</table>
<p align="center"><sub>Screenshots from Android TV.</sub></p>

## Platforms

One shared core (Kotlin Multiplatform) and one consistent interface on every device, by remote, touch or keyboard.

| Platform | Status |
| --- | --- |
| Android TV, Google TV | Available |
| Android phone, tablet, foldable | Available |
| iOS, iPadOS | Planned |
| Web | Planned |
| Windows, macOS, Linux | Planned |

## Download

Builds are on the [Releases](../../releases) page. Today that is one APK for Android TV, phones and tablets.

| Device | How |
| --- | --- |
| Android TV, Google TV | `adb install -r casaamp-<version>.apk`, or a downloader app on the TV |
| Phone, tablet | Open the Releases page in the browser, download the APK and open it |

The first sign-in can be done with a code or QR from another device, so you never have to type a password with a remote.

## Features

### 🏠 Browse
- Home follows the rows and order you chose in Music Assistant's Discover page
- Library by artist, album, playlist, track, radio and genre, each with its own sort order and a jump to any letter
- Artist pages with popular tracks, albums, EPs and singles, the albums an artist appears on, and similar artists
- The whole screen takes its colours from the artwork in view
- Hold any card for play next, add to queue, shuffle, endless mix, like and add to playlist

### 🔎 Search
- Search by voice or with the keyboard, with your recent searches one step away
- Results across artists, albums, tracks, playlists and radio

### 🎵 Now playing
- Two looks: a full cover, or a turntable with the cover as the record's label
- Lyrics that follow the song
- Like, add to playlist, sleep timer, and the artist and album one step away
- Shows by itself after a minute of music, if you want it to

### 🎧 Audio quality
- A hi-res or lossless badge on every track, and the format that really reaches the speaker
- The audio path: five stars, what each change costs, and which stage made it
- Turn off normalisation, DSP or crossfade for a speaker straight from the panel
- For the device itself: the output it plays through, the format it runs at and what it supports

### 🔊 Speakers
- Play to any Music Assistant speaker, and move the queue between them
- Group speakers on the fly, with one volume for the group
- The device you hold is a synchronised speaker itself, and steps aside when another app needs the sound

### 📋 Queue
- Play next, add to queue, shuffle and endless mix from any track, album, artist or playlist
- Autoplay when the queue ends, shown where it takes over
- Save the queue as a playlist

### 📊 Stats
- Plays over time, your busiest day, and your top tracks, artists and albums

### 🎨 Accounts and appearance
- Several accounts on one device, with a "Who's listening?" screen and each person's own speaker, sort orders and searches
- A look per area: colours, Home, Now playing and Library

## Requirements

- Music Assistant 2.10.7 or newer. Stats, jump to a letter and a few other features need 2.11.
- On Android: Android 9 or newer.

## Building

Set `JAVA_HOME` to Android Studio's `jbr` folder, then:

```bash
./gradlew :core:jvmTest :android-app:assembleDebug
```

| Folder | What it holds |
| --- | --- |
| `core` | The server connection, session and playback logic, shared by every platform (Kotlin Multiplatform) |
| `theme` | Colours from artwork, shapes, type and the turntable |
| `android-app` | The Android app: TV, phone, tablet and foldable |
| `vendor/sendspin-kmp` | The Sendspin audio client from Music Assistant's mobile app |
| `docs` | Design notes, the fake development server, and the checklist for a real device |

`docs/dev-server.md` describes a fake Music Assistant server for development without a real one. `docs/releasing.md` describes how builds are published. `docs/tablet.md` describes the app on a phone, tablet or foldable.

## Credits

- [Music Assistant](https://music-assistant.io), which CasaAmp is a client for, and whose Sendspin client plays the audio (Apache 2.0, in `vendor/sendspin-kmp`).
- [Mochy Music](https://github.com/realidkroo/Mochy-Music), whose turntable the Vinyl look is adapted from (GPL-3.0).

`NOTICE` lists every part that comes from another project.

## Licence

CasaAmp is free software under the GNU General Public License, version 3 or later: see `LICENSE`. Anyone who distributes it, changed or not, must offer the source under the same licence.
