# CasaAmp

Music Assistant client. Android TV first. Design and plans are kept locally in `docs/superpowers/` (not in the repository).

- **DRY and KISS.** No module, setting, interface or abstraction without a present use.
- **One fact, one function.** A fact shown in more than one place (a track's source, its quality, a speaker's name, a duration) is worked out by one shared function in `core`, and every screen calls it. Before fixing how something is shown, find every place that shows the same fact (rows, cards, hero, Now playing, mini player, queue, audio path) and fix them through that function, never one screen at a time. If two places can disagree, that is the bug.
- **One design, every device.** A screen or component has one design, used on the television, tablet, phone and foldable alike, with no exception. Per device only the fitting changes: position, size, what is cropped, cutouts and insets, and whether it is driven by a remote or by touch. A change of design is made for every layout in the same piece of work.
- **The server decides what exists.** CasaAmp is a client: it offers only what the Music Assistant server offers, through the server's own commands. Sound settings (crossfade, normalization, speed, DSP, the sleep timer) and library changes are made on the server and stored there; the app does no audio processing of its own and invents no feature the server lacks. Only how CasaAmp itself looks and behaves is stored on the device.
- **Use what the platform gives.** Where Android or Compose already has a mechanism for something (shared element and container transitions, seekable transitions, predictive back, pagers, sheets, menus, focus), use it instead of building a hand-timed version. Write our own only where the platform has none or cannot do what the design needs, and say why in the commit.
- **Where code goes:** if a phone or iOS app would need the same logic, it belongs in `core`. `core` has no Compose and no Android UI dependency. ViewModels stay thin.
- **Code from other GPLv3 projects only where the owner says so, and always with credit.** CasaAmp is GPL-3.0-or-later, so GPLv3 code can legally be included. What the owner has allowed so far is listed in `docs/superpowers/outside-code.md` (kept locally, like the rest of that folder): read it before taking anything. Anything taken keeps a header naming its origin file, repository and commit, and is listed in `NOTICE` and on the Licenses page. Everything else from the reference clones is read for ideas only and written from scratch.
- **Reference clones** live in `D:\git\reference` (see its README): the Music Assistant server, models and mobile app (Apache 2.0, the authority for the API) and the other projects studied.
- **Never hardcode a server address.** Tests use `music.example.com`.
- **Never commit `local.properties`.** It holds the dev server credentials.
- **Build:** set `JAVA_HOME` to Android Studio's `jbr` folder, then `./gradlew :core:jvmTest :android-app:assembleDebug`.
- **Theming:** one artwork-derived palette for the whole app, and a look chosen per area (Colors, Home, Now playing, Library) in Settings → Appearance; how to add a look is in `docs/theming.md`.
- **Live server check:** `CASAAMP_LIVE=1 ./gradlew :core:jvmTest --tests "*LiveServerSmokeTest*"`.
