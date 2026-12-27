# Releasing

Builds for download are made by GitHub Actions (`.github/workflows/release.yml`) and appear on the repository's Releases page as one APK each. The same APK runs on a TV and on a phone or tablet.

## Making a build

- **A release:** push a tag that starts with `v`, for example `v0.2.0`. The release is named after the tag, and the app's version name is the tag without the `v`.
- **A test build:** on GitHub, open Actions, choose "Release", then "Run workflow". It is published as a pre-release named `build-<number>`.

The version code is the number of commits, so a newer build always installs over an older one.

## Signing, set up once

Every build must be signed with the same key, or Android refuses to install it over the previous one. The key and its passwords are stored as repository secrets, never in the repository.

In the repository on GitHub: Settings, Secrets and variables, Actions, "New repository secret". Add these four:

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
