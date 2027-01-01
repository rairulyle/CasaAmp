<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/readme/logo-light.svg" />
    <img src="docs/readme/logo-dark.svg" alt="CasaAmp" width="480" />
  </picture>
</h1>

A Music Assistant client for every screen you listen on. Big artwork, colors taken from the cover, a turntable, and an honest look at how your music reaches the speaker.

<p>
  <a href="#platforms">Platforms</a> ·
  <a href="#download">Download</a> ·
  <a href="#features">Features</a> ·
  <a href="#feedback">Feedback</a> ·
  <a href="#requirements">Requirements</a> ·
  <a href="#building">Building</a> ·
  <a href="#license">License</a>
</p>

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/readme/home.jpg" alt="Home, colored by the focused album" />
      <br /><b>Home</b><br /><sub>Shelves colored by what is in focus.</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/readme/now-playing-vinyl.jpg" alt="Now playing in the Vinyl look, with synced lyrics" />
      <br /><b>Now playing</b><br /><sub>A spinning record with synced lyrics.</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/readme/library.jpg" alt="Library, colored by the focused album" />
      <br /><b>Library</b><br /><sub>Sort, filter by source, see the quality.</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/readme/audio-path.jpg" alt="The audio path panel" />
      <br /><b>Audio path</b><br /><sub>Every step from file to speaker.</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/readme/stats.jpg" alt="Listening stats" />
      <br /><b>Stats</b><br /><sub>Plays, busiest days, top music.</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/readme/speakers.jpg" alt="The speakers panel" />
      <br /><b>Speakers</b><br /><sub>Pick, group and set the volume.</sub>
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
| Android TV, Google TV | `adb install -r CasaAmp-<version>.apk`, or a downloader app on the TV |
| Phone, tablet | Open the Releases page in the browser, download the APK and open it |
| Any of them, with updates | Add `https://github.com/rairulyle/CasaAmp` to [Obtainium](https://github.com/ImranR98/Obtainium) and turn on "Include prereleases" while CasaAmp is in beta |

The first sign-in can be done with a code or QR from another device, so you never have to type a password with a remote.

## Features

### 🏠 Browse
- Choose which rows Home has, their order and their names; Music Assistant's Discover page and CasaAmp share the choice
- Library by artist, album, playlist, track, radio and genre, each with its own sort order and a jump to any letter
- Audiobooks with chapters and podcasts with episodes, each picking up where you stopped
- Browse a music service's own folders, when it has them
- Artist pages with popular tracks, albums, EPs and singles, the albums an artist appears on, and similar artists
- The whole screen takes its colors from the artwork in view
- Hold any card for play next, add to queue, shuffle, endless mix, like and add to playlist

### 🔎 Search
- Search by voice or with the keyboard, with your recent searches one step away
- Results across artists, albums, tracks, playlists, radio, audiobooks and podcasts

### 🎵 Now playing
- Two looks: a full cover, or a turntable with the cover as the record's label
- Lyrics that follow the song: pick a line to jump there, and shift their timing when they run early or late
- Skip 30 seconds and move by chapter in audiobooks and podcasts
- Like, add to playlist, sleep timer, and the artist and album one step away
- Shows by itself after a minute of music, if you want it to

### 🎧 Audio quality
- A hi-res or lossless badge on every track, and the format that really reaches the speaker
- The audio path: what you really hear in plain words, five stars, what each change costs, and a card for every step
- Turn off normalization, DSP or crossfade for a speaker straight from the panel
- For the device itself: the output it plays through, the format it runs at and what it supports

### 🔊 Speakers
- Play to any Music Assistant speaker, and move the queue between them
- Group speakers on the fly, with one volume for the group
- Play or pause any speaker from the list, rename it, and set it to left or right to make a stereo pair
- The device you hold is a synchronized speaker itself, steps aside when another app needs the sound, and can be switched off to be only a remote
- Choose the stream this device receives: lossless, or smaller on mobile data

### 📋 Queue
- Play next, add to queue, shuffle and endless mix from any track, album, artist or playlist
- Autoplay when the queue ends, shown where it takes over
- Save the queue as a playlist
- With Music Assistant's Party plugin: the code guests scan to add songs, and which songs they added or boosted

### 📊 Stats
- Plays over time, your busiest day, and your top tracks, artists and albums

### 📱 On the device
- A home screen widget with what plays and its controls
- NFC tags: write an album, a playlist or a speaker to a tag, and tap it to play there
- Client certificates for servers behind a proxy that asks for one
- A diagnostics page to share with a bug report, with addresses and names left out

### 🎨 Accounts and appearance
- Several accounts on one device, with a "Who's listening?" screen and each person's own speaker, sort orders and searches
- A look per area: colors (from the artwork, or pure black for OLED screens), Home, Now playing and Library

## Feedback

Found a bug or want something added? Open an [issue](../../issues). Questions, ideas and setups to show off go in [Discussions](../../discussions).

## Privacy

The release build asks GitHub once a day whether there is a new release, sending nothing about you or your server; turn it off in Settings, About, Check for new releases.

Diagnostics (Settings, About) is a report about the app, the device, the connection, what is on the screen and what was playing, with a recent log. If something does not react to touch, turn on "Record touches for the report" in About first: it notes where you touch and whether anything answers. It has no address, account or speaker name, and no titles unless you include them. Nothing is sent automatically: "Report a problem" copies it and opens a form on GitHub that you fill in and submit yourself.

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
| `theme` | Colors from artwork, shapes, type and the turntable |
| `android-app` | The Android app: TV, phone, tablet and foldable |
| `vendor/sendspin-kmp` | The Sendspin audio client from Music Assistant's mobile app |
| `docs` | Design notes, the fake development server, and the checklist for a real device |

`docs/dev-server.md` describes a fake Music Assistant server for development without a real one. `docs/releasing.md` describes how builds are published. `docs/tablet.md` describes the app on a phone, tablet or foldable.

## Credits

- [Music Assistant](https://music-assistant.io), which CasaAmp is a client for, and whose Sendspin client plays the audio (Apache 2.0, in `vendor/sendspin-kmp`).
- [Mochy Music](https://github.com/realidkroo/Mochy-Music), for its awesome UI work, which heavily inspired CasaAmp's player, lyrics, look picker and Home, and whose turntable the Vinyl look is adapted from (GPL-3.0).
- [Solar](https://www.figma.com/community/file/1166831539721848736) by 480 Design and R4IN80W, whose icons CasaAmp uses (CC BY 4.0), with some from its [extension](https://github.com/saoudi-h/solar-icons) by Hakim Saoudi (MIT).

`NOTICE` lists every project CasaAmp takes parts from.

## License

CasaAmp is free software under the GNU General Public License, version 3 or later: see `LICENSE`. Anyone who distributes it, changed or not, must offer the source under the same license.
