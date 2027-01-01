# Google Play

What it takes to put CasaAmp on Google Play. The rules were read on 2026-12-30 and change often: open the linked page before relying on a date.

## The build

Google Play takes an Android App Bundle (`.aab`), not an APK, and makes a smaller APK from it for each device. This has been so [for new apps](https://developer.android.com/guide/app-bundle/faq) since August 2021 and holds for [all TV apps](https://developer.android.com/docs/quality-guidelines/tv-app-quality). One bundle serves TVs, phones, tablets and foldables. Outside Google Play one universal APK stays allowed, so the GitHub releases do not change.

```sh
./gradlew :android-app:bundleRelease -Pcasaamp.playStore=true "-Pcasaamp.versionCode=$(git rev-list --count HEAD)" "-Pcasaamp.versionName=<version>"
```

The unsigned bundle is `android-app/build/outputs/bundle/release/android-app-release.aab`. It is the same release build as the APK on GitHub. Google Play refuses a version code it has already seen, so each upload needs a newer commit.

**No updates from elsewhere.** An app from Google Play ["may not modify, replace, or update itself using any method other than Google Play's update mechanism"](https://support.google.com/googleplay/android-developer/answer/9888379), and [`REQUEST_INSTALL_PACKAGES`](https://support.google.com/googleplay/android-developer/answer/12085295) is for stores, browsers, file managers and the like. CasaAmp does neither, but the GitHub build tells of new releases and links to their pages, which offer an APK. Google Play [counts a link to an app download](https://support.google.com/googleplay/android-developer/answer/16470497) as something to enroll and register for, so build the bundle with `-Pcasaamp.playStore=true`: it leaves out the check, the notice and every link to the releases. A run that names `bundleRelease` does so by itself.

| Requirement | Rule | CasaAmp |
|---|---|---|
| [Target API level](https://support.google.com/googleplay/android-developer/answer/11926878), phones and tablets | 36 for new apps and updates since August 31, 2026 | 36 |
| Target API level, Android TV | 34 for new apps and updates | 36 |
| [16 KB memory pages](https://developer.android.com/guide/practices/page-sizes) | TV apps since August 1, 2026; no other update without it from February 1, 2027 | the one native library, `libandroidx.graphics.path.so`, is aligned to 16 KB, and so is the bundle |
| [32 and 64 bit](https://developer.android.com/docs/quality-guidelines/tv-app-quality), Android TV | both, since August 1, 2026 | both |
| Minimum Android version, Android TV | API level 31 or lower | 28 |
| Android TV manifest | leanback launcher, banner, touchscreen not required | all three |
| [Code size](https://support.google.com/googleplay/android-developer/answer/18852573) | over 10 MB of DEX code needs R8, from February 15, 2027 | about 6 MB, with R8 |

### Raising the target to API level 37

An app that targets 37 is kept off the local network until the user allows it ([`ACCESS_LOCAL_NETWORK`](https://developer.android.com/privacy-and-security/local-network-permission), shown as "Nearby devices"). CasaAmp is ready for that: `android-targetSdk` in `gradle/libs.versions.toml` is the one line to change, and the permission is then in the manifest by itself. With a lower target it stays out, as Google asks, because Android 17 grants it to such an app unasked. Try the higher target without raising it with `-Pcasaamp.targetSdk=37` on an Android 17 emulator.

People who update to that build lose the access they had, so the app explains and asks at their next start. A server reached through a VPN such as Tailscale, or over the internet, needs no permission, and nobody is asked for one there.

To do on the day the target is raised:

- [ ] **Declaration.** From [August 25, 2027](https://developer.android.com/distribute/play-policies) Play Console wants to know [why the permission is needed and why a device picker is not enough](https://support.google.com/googleplay/android-developer/answer/16909972#local_network). Answer: "CasaAmp plays from the Music Assistant server the user runs at home, which is its only function. Android's picker shows only servers that announce themselves at that moment. Many do not, for example in a container or on another subnet, and their address is typed. The app also has to reach the same server again later, in the background and from a car, where no picker can be shown." Say in the listing and in the privacy policy what it is for.
- [ ] **The other changes that come with the target**, on [Google's list](https://developer.android.com/about/versions/17/behavior-changes-17). They have not been checked. Those that touch CasaAmp: [sound from the background](https://developer.android.com/about/versions/17/changes/bg-audio) needs a foreground service with "while in use" rights, the pictures in a widget have a size limit that now throws, and certificate transparency is on for encrypted servers.
- [ ] The steps about the local network in [the real TV checklist](real-tv-checklist.md), on a television with Android 17 or newer.

## Signing

Google Play signs what it delivers. Two keys are involved ([Play App Signing](https://support.google.com/googleplay/android-developer/answer/9842756)):

- the **app signing key** signs the APKs people install. Google keeps it and never gives it back.
- the **upload key** signs the bundle you upload, so Google knows it is yours. It can be replaced if it is lost.

Which app signing key to use is asked with the first release, and can be changed only until the app is in open testing or production:

| | Same key as the GitHub releases | A key made by Google (the default) |
|---|---|---|
| Moving between GitHub and Google Play | installs over the other and keeps the sign-in, if its version code is not lower | uninstall first, which deletes the sign-in and settings |
| Who holds the key | you and Google | Google only |
| Keys to register as a developer (below) | one | two |

For CasaAmp the first is the better choice, because people already have the GitHub version. In Play Console choose "Change app signing key" and follow the export steps there; they encrypt the key on your own computer. Then make a separate upload key, so the key that signs the GitHub releases is not used for uploads as well. The certificate has to be valid beyond October 22, 2033.

With the same key, Google Play can also update a copy that came from GitHub, once its user has installed CasaAmp from Google Play with that account.

## To do in Play Console

- [ ] **Account.** [US$25 once](https://support.google.com/googleplay/android-developer/answer/6112435), a government ID, and a real Android device to confirm with the Play Console app. Look at what Google Play [shows publicly](https://support.google.com/googleplay/android-developer/answer/10841920) about a personal account, such as your legal name, before choosing the account type.
- [ ] **Closed test.** A personal account made after November 13, 2023 needs [at least 12 testers who stay opted in for 14 days in a row](https://support.google.com/googleplay/android-developer/answer/14151465) before it can ask for production. The answer usually takes up to 7 days.
- [ ] **A server for the reviewers.** CasaAmp shows nothing without a Music Assistant server, and Google has to be given [a working sign-in](https://support.google.com/googleplay/android-developer/answer/9859455). Set up a separate demo server that is reachable over HTTPS from the internet, with music you may share and an account that is not an administrator. Keep it running, for updates are reviewed too.
- [ ] **Privacy policy.** [Required even if nothing is collected](https://support.google.com/googleplay/android-developer/answer/10144311): a public web page, not a PDF, with a contact, linked in Play Console **and inside the app**.
- [ ] **Data safety form.** See below.
- [ ] **Foreground service.** See below.
- [ ] **Content rating, target audience, ads.** Fill in the [questionnaire](https://support.google.com/googleplay/android-developer/answer/9859655). There are no ads and no purchases. The app plays whatever the user's own server has.
- [ ] **Android TV.** [Add the form factor](https://developer.android.com/training/tv/publishing/distribute) under Advanced settings and mention Android TV in the description. Google then reviews the app against its [TV quality list](https://developer.android.com/docs/quality-guidelines/tv-app-quality).
- [ ] **Android Auto.** The app supports it, so [add the form factor](https://developer.android.com/training/cars/distribute) and put the build in a testing track first. The review stops an open test or a production release, not a closed test. The bundle must not have the media templates, which Google Play takes only in internal and closed tests: the release workflow builds it without them, and a bundle that has them fails to build unless asked for (see [android-auto.md](android-auto.md)).
- [ ] **Listing.** See below.

### Data safety

[Collecting](https://support.google.com/googleplay/android-developer/answer/10787469) means sending data off the device. What CasaAmp sends:

| Data | To whom |
|---|---|
| User name and password, or a sign-in code; later a token | the user's own Music Assistant server |
| Searches, plays, likes, playlists, the name of this device as a speaker | the user's own Music Assistant server |
| Requests for artwork, which show the device's IP address | that server, or the web address the server names for a picture |
| The voice, while the microphone button is on | the device's own speech recognition, which may use the internet; CasaAmp gets only the words |
| The diagnostics report: the build, the device, the kind of connection, which parts of the app are on the screen, what was playing and a recent log (with the places the user touched, only while they turn that on), without addresses, accounts or speaker names, and with titles only if the user includes them | only where the user copies, shares or pastes it; nothing is sent automatically |

There is no analytics, crash reporting, advertising or advertising ID, and the developer receives nothing. Backups to the cloud are off.

- **Collected?** Google's page has no answer for an app that talks only to a server its user runs. The careful answer is yes: user IDs, app interactions and in-app search history, for app functionality only.
- **Shared?** No.
- **Encrypted in transit?** No. A server on the local network may be used over plain HTTP, and "yes" must hold for all data.
- **Can users ask for deletion?** The data is on their own server, and the developer has none to delete. CasaAmp makes no accounts, so the rule about deleting accounts does not apply.

### Foreground service

The [declaration](https://support.google.com/googleplay/android-developer/answer/13392821) asks, for the type `mediaPlayback`, for a description, what happens if the service is interrupted, and a link to a video.

- Use: Media playback. "CasaAmp plays music from the user's Music Assistant server on this device. The user starts it, and it goes on in the background with controls in a media notification. When the music plays on another speaker that the user chose in the app, the same notification controls that speaker; it begins only with the app open and ends a minute after the music does."
- If interrupted: "The music the user is listening to stops, or, on another speaker, the controls for it disappear."
- The video: start music in the app, go to the home screen, show that it goes on, pause it from the notification.

### Permissions

None of the others needs a form today (for the local network, later, see above): internet and network state; wake lock; notifications (asked for once); the microphone (asked for on the first press of the microphone button); NFC. Say in the listing or the privacy policy what the microphone is for.

### Listing

From Google's [list of sizes](https://support.google.com/googleplay/android-developer/answer/9866151):

| What | Size |
|---|---|
| Icon | 512 × 512 PNG |
| Feature graphic | 1024 × 500, no transparency |
| Phone screenshots | 2 to 8; at least 4 of 1080 × 1920 or larger to be featured |
| Tablet screenshots, 7 and 10 inch | at least 4 each, sides 1080 to 7680 |
| TV banner | 1280 × 720, no transparency |
| TV screenshots | at least 1, unaltered, 1920 × 1080 |

Use artwork you may show, and do not suggest that CasaAmp comes from the Music Assistant project.

## Registering as a developer, for the GitHub releases too

From 2027 Android will install apps without extra steps only if a [verified developer](https://developer.android.com/developer-verification) has registered them, wherever they come from. It began on September 30, 2026 in four countries, for certain stores only. Google has given no date in 2027 for the rest. Until an app is registered, people can still install it with `adb` or after a one-time setting with a day's wait.

- **With a Play Console account** the check of your identity counts for both. Creating the app there registers `com.skullpluggery.casaamp` with its Google Play key. If the GitHub releases use another key, [add that one](https://support.google.com/googleplay/android-developer/answer/16762301): enter its SHA-256 fingerprint, and if asked, prove it is yours by signing an APK that contains a text Google gives you.
- **Without Google Play** the same is done in the [Android Developer Console](https://developer.android.com/developer-verification/guides/android-developer-console), also for US$25. The free account is not enough for a public release: it covers 50 devices.

The fingerprint is the one that `apksigner verify --print-certs` shows for a release. Only the package name and the certificate's fingerprint are registered; the key itself is not handed over.
