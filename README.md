# CasaAmp

CasaAmp is a Music Assistant client, built for Android TV first, with a Kotlin Multiplatform `core` module that holds the server connection and session logic so phone and iOS apps can share it later. To build, set `JAVA_HOME` to Android Studio's `jbr` folder and run `./gradlew :core:jvmTest :androidApp:assembleDebug`.
