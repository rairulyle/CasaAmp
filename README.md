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

What plays now and what to play next. You choose the rows, their order and their names: press "Customize Home" at the end of the page, or touch and hold a row's title to hide it, rename it or edit all rows. With a remote, hold OK in a row. Your rows are kept on your Music Assistant server.

<table>
  <tr>
    <td width="62%" align="center"><img src="docs/readme/home-tv.webp" alt="Home on a television" /><br /><sub>Television</sub></td>
    <td width="38%" align="center" rowspan="2"><img src="docs/readme/home-phone.webp" alt="Home on a phone" /><br /><sub>Phone</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/readme/home-tablet.webp" alt="Home on a tablet" /><br /><sub>Tablet</sub></td>
  </tr>
</table>

### Vinyl

A turntable with the cover as the record's label. Drag the arm to seek.

<table>
  <tr>
    <td width="62%" align="center"><img src="docs/readme/vinyl-tv.webp" alt="Now playing in the Vinyl look on a television" /><br /><sub>Television</sub></td>
    <td width="38%" align="center" rowspan="2"><img src="docs/readme/vinyl-phone.webp" alt="Now playing in the Vinyl look on a phone" /><br /><sub>Phone</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/readme/vinyl-tablet.webp" alt="Now playing in the Vinyl look on a tablet" /><br /><sub>Tablet</sub></td>
  </tr>
</table>

### Full-screen lyrics

Lines that follow the song, in four styles. Pick a line to jump to it.

<table>
  <tr>
    <td width="62%" align="center"><img src="docs/readme/lyrics-tv.webp" alt="Full-screen lyrics on a television" /><br /><sub>Television</sub></td>
    <td width="38%" align="center" rowspan="2"><img src="docs/readme/lyrics-phone.webp" alt="Full-screen lyrics on a phone" /><br /><sub>Phone</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/readme/lyrics-tablet.webp" alt="Full-screen lyrics on a tablet" /><br /><sub>Tablet</sub></td>
  </tr>
</table>

## Features

- **Library:** artists, albums, playlists, tracks, radio, podcasts, audiobooks and genres, kept up to date with the server. Sort them, or jump to a letter.
- **Search:** by voice or keyboard, across everything.
- **Now playing:** a large cover or a turntable, with buttons that hide while you listen. Sleep timer, playback speed and chapters too. It opens by itself after a minute of music with nothing pressed, and on a television that keeps the screensaver from taking over; "Show now playing when idle" in Settings, Playback, turns this off.
- **Sound:** lossless or smaller streams, up to 24-bit. The audio path has a card for every step from the file to the speaker, and shows what each change costs.
- **Speakers:** play to any Music Assistant speaker, group them and move the music between them. Your device can be one too. While another speaker plays, its controls are in notifications and on the lock screen; "Controls for other speakers" in Settings, Playback, turns them off. A television does not have these.
- **Queue:** play next, shuffle, endless mix, or save it as a playlist.
- **Stats:** your plays over time and your top tracks, artists and albums.
- **Accounts:** sign in with a password or an access token, or by scanning a code with another device. Several people can share one device.
- **Looks:** colors from the artwork, or pure black for OLED screens. Sound bars move on what is playing, and while voice search listens; "Reduce effects" keeps them still.
- **Extras:** a home screen widget, and NFC tags that start an album or a playlist.

## Install

CasaAmp is not on Google Play yet.

1. Download the APK from [Releases](https://github.com/rairulyle/CasaAmp/releases). The same file works on every device.
2. Open it on your tablet or phone. On a television, use a downloader app or `adb install -r CasaAmp-<version>.apk`.
3. Open CasaAmp, choose your server and sign in.

For updates, add `https://github.com/rairulyle/CasaAmp` to [Obtainium](https://github.com/ImranR98/Obtainium). Beta versions show there only with "Include prereleases" on.

**Auto needs testers.** It has only run on an emulator so far. Turn on "Unknown sources" in Android Auto's developer settings, sign in to CasaAmp on your phone, then connect to the car. Report how it went in an [issue](../../issues).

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
