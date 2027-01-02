<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/readme/logo-light.svg" />
    <img src="docs/readme/logo-dark.svg" alt="CasaAmp" width="480" />
  </picture>
</h1>

CasaAmp plays your [Music Assistant](https://music-assistant.io) library on every screen you listen on. Big artwork, colors taken from the cover, a turntable, and an honest look at how your music reaches the speaker.

**Television · Tablet · Phone · Auto**

One app with one design, fitted to each screen, foldables included. It runs on Android today; iOS, web and desktop are planned.

### Home

<p align="center">
  <img src="docs/readme/home-tv.webp" alt="Home on a television" width="45.1%" />
  <img src="docs/readme/home-tablet.webp" alt="Home on a tablet" width="40.6%" />
  <img src="docs/readme/home-phone.webp" alt="Home on a phone" width="11.3%" />
</p>

### Now playing

<p align="center">
  <img src="docs/readme/vinyl-tablet.webp" alt="Now playing in the Vinyl look on a tablet" width="75.9%" />
  <img src="docs/readme/vinyl-phone.webp" alt="Now playing in the Vinyl look on a phone" width="21.1%" />
</p>

### Full lyrics

<p align="center">
  <img src="docs/readme/lyrics-tablet.webp" alt="Full-screen lyrics on a tablet" width="75.9%" />
  <img src="docs/readme/lyrics-phone.webp" alt="Full-screen lyrics on a phone" width="21.1%" />
</p>

### Android Auto

<p align="center">
  <img src="docs/readme/auto-albums.webp" alt="Albums in Android Auto" width="48.5%" />
  <img src="docs/readme/auto-now-playing.webp" alt="Now playing in Android Auto" width="48.5%" />
</p>

**Testers with a car are welcome.** It has run from a phone on Android Auto's desktop head unit, but not in a real car yet. Turn on "Unknown sources" in Android Auto's developer settings, sign in to CasaAmp on your phone, then connect to the car. Report how it went in an [issue](../../issues).

## Features

- **Home:** choose the rows, their order and their names with "Customize Home" at the end of the page, or touch and hold a row's title. With a remote, hold OK in a row. Your rows are kept on the server.
- **Library:** artists, albums, playlists, tracks, radio, podcasts, audiobooks and genres, kept up to date with the server. Sort them, or jump to a letter. An artist's page opens with a large picture, as Home does.
- **Search:** by voice or keyboard, across everything.
- **Now playing:** a large cover or a turntable, whose arm you drag to seek, with buttons that hide while you listen. Sleep timer, playback speed and chapters too. It opens by itself after a minute of music with nothing pressed, and on a television that keeps the screensaver from taking over; "Show now playing when idle" in Settings, Playback, turns this off.
- **Lyrics:** lines that follow the song, in four styles. Pick a line to jump to it.
- **Sound:** lossless or smaller streams, up to 24-bit. On Android 14 or newer, a USB DAC can run at a track's own 44.1 or 48 kHz, if the device allows it, and at up to 192 kHz with a switch in Settings. The audio path has a card for every step from the file to the speaker, and shows what each change costs.
- **Speakers:** play to any Music Assistant speaker, group them and move the music between them. Your device can be one too. While another speaker plays, its controls are in notifications and on the lock screen; "Controls for other speakers" in Settings, Playback, turns them off. A television does not have these.
- **Queue:** play next, shuffle, endless mix, or save it as a playlist.
- **Stats:** your plays over time and your top tracks, artists and albums.
- **Accounts:** sign in with a password or an access token, or by scanning a code with another device. Several people can share one device.
- **Looks:** colors from the artwork, or pure black for OLED screens. Sound bars move on what is playing, and while voice search listens; "Reduce effects" keeps them still.
- **Android Auto:** browse Home, Playlists and Library, search, or say "play" and what you want to hear. Music plays on your phone, through the car.
- **Extras:** a home screen widget, and NFC tags that start an album or a playlist.

## Install

CasaAmp is not on Google Play yet.

1. Download the APK from [Releases](https://github.com/rairulyle/CasaAmp/releases). The same file works on every device.
2. Open it on your tablet or phone. On a television, use a downloader app or `adb install -r CasaAmp-<version>.apk`.
3. Open CasaAmp, choose your server and sign in.

For updates, add `https://github.com/rairulyle/CasaAmp` to [Obtainium](https://github.com/ImranR98/Obtainium). Beta versions show there only with "Include prereleases" on.

## Requirements

- Music Assistant 2.10.7 or newer. Stats, jump to a letter and a few other features need 2.11.
- Android 9 or newer. 24-bit sound needs Android 12.

## Feedback and privacy

Bugs and wishes go in [Issues](../../issues), questions and ideas in [Discussions](../../discussions).

CasaAmp asks GitHub once a day for a new release and sends nothing about you or your server. You can turn that off in Settings, About.

Diagnostics (Settings, About) is a report about the app, the device, the connection, what is on the screen and what was playing, with a recent log. Its "Screen" section tells which page, panels and windows are open, never what they say. When the server refused a command, the log gives the reason if it is one of the server's standard messages. If something does not react to touch, turn on "Record touches for the report" in About first: it notes where you touch and whether anything answers, never what is there, and stops after 10 minutes or when you open the report. The report has no address, account or speaker name, and no titles unless you include them. Nothing is sent automatically: "Report a problem" copies it and opens a form on GitHub that you fill in and submit yourself.

## Building from source

With the Android SDK installed and `JAVA_HOME` set to Android Studio's `jbr` folder:

```bash
git clone https://github.com/rairulyle/CasaAmp.git
cd CasaAmp
./gradlew :android-app:assembleDebug
```

The [docs](docs) folder has the design notes and a [fake server](docs/dev-server.md) to develop against.

## Credits

- [Music Assistant](https://music-assistant.io), which CasaAmp is a client for, and whose Sendspin client plays the audio (Apache 2.0, in `vendor/sendspin-kmp`).
- [Mochy Music](https://github.com/realidkroo/Mochy-Music), for its awesome UI work, which heavily inspired CasaAmp's player, lyrics, look picker and Home, and whose turntable the Vinyl look is adapted from (GPL-3.0).
- [Solar](https://www.figma.com/community/file/1166831539721848736) by 480 Design and R4IN80W, whose icons CasaAmp uses (CC BY 4.0), with some from its [extension](https://github.com/saoudi-h/solar-icons) by Hakim Saoudi (MIT).

`NOTICE` lists every project CasaAmp takes parts from.

## License

GNU General Public License, version 3 or later. See [LICENSE](LICENSE).
