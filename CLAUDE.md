# CasaAmp

Music Assistant client. Android TV first. Design and plans are kept locally in `docs/superpowers/` (not in the repository).

- **DRY and KISS.** No module, setting, interface or abstraction without a present use.
- **One fact, one function.** A fact shown in more than one place (a track's source, its quality, a speaker's name, a duration) is worked out by one shared function in `core`, and every screen calls it. Before fixing how something is shown, find every place that shows the same fact (rows, cards, hero, Now playing, mini player, queue, audio path) and fix them through that function, never one screen at a time. If two places can disagree, that is the bug.
- **Where code goes:** if a phone or iOS app would need the same logic, it belongs in `core`. `core` has no Compose and no Android UI dependency. ViewModels stay thin.
- **Code from other GPLv3 projects only where the owner says so, and always with credit.** CasaAmp is GPL-3.0-or-later, so GPLv3 code can legally be included. The owner allowed it for one thing so far (2026-12-15): Mochy Music's turntable drawing, for vinyl mode. Anything taken keeps a header naming its origin file, repository and commit, is listed in `NOTICE` and on the Licenses page, and Mochy stays credited. Everything else from BitChord, Mochy Music, Plezy and ReChord (all in `D:\git\reference`) is still read for ideas only and written from scratch.
- **Reference clones** live in `D:\git\reference` (see its README): the Music Assistant server, models and mobile app (Apache 2.0, the authority for the API) and Mochy Music.
- **Never hardcode a server address.** Tests use `music.example.com`.
- **Never commit `local.properties`.** It holds the dev server credentials.
- **Build:** set `JAVA_HOME` to Android Studio's `jbr` folder, then `./gradlew :core:jvmTest :android-app:assembleDebug`.
- **Theming:** one artwork-derived palette for the whole app, and a look chosen per area (Colors, Home, Now playing, Library) in Settings → Appearance; how to add a look is in `docs/theming.md`.
- **Live server check:** `CASAAMP_LIVE=1 ./gradlew :core:jvmTest --tests "*LiveServerSmokeTest*"`.
