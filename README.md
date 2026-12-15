# CasaAmp

CasaAmp is a Music Assistant client, built for Android TV first, with a Kotlin Multiplatform `core` module that holds the server connection and session logic so phone and iOS apps can share it later. To build, set `JAVA_HOME` to Android Studio's `jbr` folder and run `./gradlew :core:jvmTest :androidApp:assembleDebug`.

`sendspin-kmp` is a vendored copy of the Sendspin client from Music Assistant's official mobile app (Apache 2.0); the app uses it to play audio on the TV. `sendspin-kmp/VENDORED.md` records the upstream commit, what was left out and how to re-sync it, and `NOTICE` credits it. `docs/reference/sendspin-kmp.md` describes its API and how the official app uses it.

CasaAmp is free software under the GNU General Public License, version 3 or later: see `LICENSE`. Anyone who distributes it, changed or not, must offer the source under the same licence. Parts that come from other projects keep their own licences and are listed in `NOTICE`.
