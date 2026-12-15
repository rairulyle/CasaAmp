# CasaAmp

Music Assistant client. Android TV first. Design: `docs/superpowers/specs/`. Plans: `docs/superpowers/plans/`.

- **DRY and KISS.** No module, setting, interface or abstraction without a present use.
- **Where code goes:** if a phone or iOS app would need the same logic, it belongs in `core`. `core` has no Compose and no Android UI dependency. ViewModels stay thin.
- **Never copy code or assets from BitChord or Mochy Music.** They are GPLv3. Mochy's source (in `D:\git\reference\mochy-music`) may be read to understand how something is done; then write CasaAmp's version from scratch. No copied or reworded code, no assets, no strings.
- **Reference clones** live in `D:\git\reference` (see its README): the Music Assistant server, models and mobile app (Apache 2.0, the authority for the API) and Mochy Music.
- **Never hardcode a server address.** Tests use `music.example.com`.
- **Never commit `local.properties`.** It holds the dev server credentials.
- **Build:** set `JAVA_HOME` to Android Studio's `jbr` folder, then `./gradlew :core:jvmTest :androidApp:assembleDebug`.
- **Theming:** a theme is one `ThemeSpec` in `Themes.all`; how to add one is in `docs/theming.md`.
- **Live server check:** `CASAAMP_LIVE=1 ./gradlew :core:jvmTest --tests "*LiveServerSmokeTest*"`.
