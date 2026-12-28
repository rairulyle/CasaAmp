# Releasing

Builds for download are made by GitHub Actions (`.github/workflows/release.yml`) on the owner's own Windows machine, a self-hosted runner, and appear on the repository's Releases page as one APK each. The same APK runs on a TV and on a phone or tablet.

## Making a build

- **A release:** push a tag that starts with `v` and follows semantic versioning, for example `v0.2.0`. The release is named after the tag, and the app's version name is the tag without the `v`. A tag with a pre-release part, such as `v0.2.0-beta.1`, is published as a pre-release.
- **A test build:** on GitHub, open Actions, choose "Release", then "Run workflow". It is published as a pre-release named `build-<number>`.

The version code is the number of commits, so a newer build always installs over an older one.

Only the release build is published. "CasaAmp Dev" (debug and perf builds, app id ending in `.dev`, signed with the debug key) is for development on the owner's own devices and is never attached to a release.

The release notes write themselves from the commit subjects since the previous tag (`.github/scripts/release-notes.sh`): `feat` commits under New, `fix` under Fixed, `perf` under Faster, each with its scope. Other types are left out, so a subject is worth writing for the person who reads the release.

## The build machine, set up once

The workflow runs on a self-hosted runner labeled `windows-16c-64g` (Windows, 16 cores, 64 GB: the label says what the machine is, so a second machine gets its own). Give the label when registering: `config.cmd --labels windows-16c-64g`. The machine needs Git for Windows (its Bash runs the steps) and the Android SDK that Android Studio installs.

1. In the repository on GitHub: Settings, Actions, Runners, "New self-hosted runner", Windows. Follow the commands it shows; they download the runner and register it with a token that page generates.
2. Run it under your own Windows account, so it finds the Android SDK in `%LOCALAPPDATA%\Android\Sdk` and the debug key in `%USERPROFILE%\.android`: either start `run.cmd` when you want builds, or answer yes to "run as a service" and give your account when `config.cmd` asks. An SDK elsewhere is named by an `ANDROID_HOME` environment variable for the runner.

A build waits in the queue until the machine is on and the runner is running.

## Signing

Every build must be signed with the same key, or Android refuses to install it over the previous one.

- **Without any secrets** the build is signed with the build machine's debug key, the same key as the copies that machine installs by adb, so a release installs over those and keeps their sign-in. That key exists only on that machine: back up `%USERPROFILE%\.android\debug.keystore`.
- **With a key of your own**, add these four repository secrets (Settings, Secrets and variables, Actions, "New repository secret") and the build uses them instead:

| Secret | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | the keystore file, base64-encoded on one line |
| `SIGNING_STORE_PASSWORD` | the keystore's password |
| `SIGNING_KEY_ALIAS` | the key's alias |
| `SIGNING_KEY_PASSWORD` | the key's password |

To encode a keystore in PowerShell and put it on the clipboard:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("<path to the keystore>")) | Set-Clipboard
```

Which key decides what a build can be installed over. A build signed with the key of the copy already on a device installs over it and keeps its sign-in; with any other key the old copy has to be uninstalled first.

## Installing

- **Phone or tablet:** open the Releases page in the browser, signed in to GitHub, download the APK and open it. Android asks once for permission to install from the browser.
- **TV:** `adb install -r <the apk>`, or a downloader app on the TV.
