# Releasing

Builds for download are made by GitHub Actions (`.github/workflows/release.yml`) on the owner's own Windows machine, a self-hosted runner, and appear on the repository's Releases page as one APK each, with its SHA-256 checksum. The same APK runs on a TV and on a phone or tablet. What Google Play needs instead is in [play-store.md](play-store.md).

The workflow has two jobs. "build" runs the tests and builds an unsigned APK and an unsigned bundle for Google Play, without any secrets. It builds them in two runs, as only the APK has the car screens that Google Play does not take yet (see [android-auto.md](android-auto.md)). "publish" signs that APK and creates the release; it is the only job that can read the signing key or write to the repository, and it runs no project code and no Gradle.

The two jobs still share one machine that is not reset between them, so code in a build could leave a process running, or change the SDK's `apksigner` or a cached action, before the signing starts. Normally only code on `main` gets that far. Starting the runner only for releases and giving it a Windows account of its own without administrator rights (see below) reduce this risk; signing on a GitHub-hosted runner would remove the shared machine and is an option for later.

Every push to `main` and every pull request is tested and linted by `.github/workflows/ci.yml` on GitHub's own machines, never on the owner's. The release workflow runs the tests but not lint, so check that CI passed on the commit before tagging it.

## Making a build

- **A release:** push a tag that starts with `v` and follows semantic versioning, for example `v0.2.0`. The release is named after the tag, and the app's version name is the tag without the `v`. A tag with a pre-release part, such as `v0.2.0-beta.1`, is published as a pre-release.
- **A test build:** on GitHub, open Actions, choose "Release", then "Run workflow" on `main`. It is signed with the same key as a release and published as a pre-release named `build-<number>`.

Only commits on `main` are built: push `main` before the tag, or the build stops with "not on origin/main".

The version code is the number of commits, so a newer build always installs over an older one.

The release build asks GitHub once a day whether there is a new release, sending nothing about you or your server; turn it off in Settings, About, Check for new releases. It takes the newest version in the list of releases; a pre-release is offered only to people who run one. Builds with `-Pcasaamp.playStore=true` leave all of this out.

Each release also has `CasaAmp-<version>-mapping.txt`, which is not for installing: R8 writes it while it shrinks the app, and with it a crash of that version can be read in full, with `retrace CasaAmp-<version>-mapping.txt <file with the stack trace>` from the Android SDK's command-line tools. It belongs to the APK; the bundle for Google Play carries its own.

Only the release build is published. "CasaAmp Dev" (debug and perf builds, app id ending in `.dev`, signed with the debug key) is for development on the owner's own devices and is never attached to a release.

The release notes write themselves from the commit subjects since the previous tag (`.github/scripts/release-notes.sh`): `feat` commits under New, `fix` under Fixed, `perf` under Faster, each with its scope. Other types are left out, so a subject is worth writing for the person who reads the release.

## The build machine, set up once

The workflow runs on a self-hosted runner labeled `windows-16c-64g` (Windows, 16 cores, 64 GB: the label says what the machine is, so a second machine gets its own). Give the label when registering: `config.cmd --labels windows-16c-64g`. The machine needs Git for Windows (its Bash runs the steps) and the Android SDK that Android Studio installs.

1. In the repository on GitHub: Settings, Actions, Runners, "New self-hosted runner", Windows. Follow the commands it shows; they download the runner and register it with a token that page generates.
2. Give it the Android SDK. Under your own Windows account it finds the one in `%LOCALAPPDATA%\Android\Sdk`. A separate Windows account without administrator rights is safer, because a build then reaches only what that account can read; name the SDK for it with an `ANDROID_HOME` environment variable.
3. **Start `run.cmd` only when releasing, and close it afterwards.** Do not install it as a service.

The repository is public, and a pull request from a fork can contain a workflow that asks for this machine. Two things keep such code off it: the runner being closed, and this setting on GitHub, which has to be made once: Settings, Actions, General, "Approval for running fork pull request workflows from contributors", choose "Require approval for all external contributors". Before approving a run, look at what the pull request changes under `.github` and in the Gradle files.

A build waits in the queue until the machine is on and the runner is running.

## Signing

Every build must be signed with the same key, or Android refuses to install it over the previous one.

The key is stored in a GitHub Environment named `release`, which only the "publish" job uses. Set it up once:

1. In the repository on GitHub: Settings, Environments, "New environment", name it `release`.
2. **Required:** turn on "Required reviewers" and add yourself. A `v*` tag on a commit outside `main` brings its own copy of the workflow, without the check for `main`, and only this approval stops such a build from being signed. Every build waits for you: before approving, check that its commit is on `main`. Leave "Prevent self-review" off if you are the only reviewer.
3. Optional, recommended: under "Deployment branches and tags", choose "Selected branches and tags" and add the branch `main` and the tag pattern `v*`. This keeps workflows on other branches away from the key, but not a `v*` tag outside `main`, so it does not replace step 2.
4. Under "Environment secrets", add the four secrets below.
5. **Required:** delete the secrets with these names from the repository's own list (Settings, Secrets and variables, Actions), if they are there. Any workflow job on any branch can read a repository secret without your approval, and the release job falls back to them when the environment has none.

| Secret | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | the keystore file, base64-encoded on one line |
| `SIGNING_STORE_PASSWORD` | the keystore's password |
| `SIGNING_KEY_ALIAS` | the key's alias |
| `SIGNING_KEY_PASSWORD` | the key's password |

If a secret is missing, the build stops before anything is published. There is no fallback to a debug key, for tags or for test builds.

To encode a keystore in PowerShell and put it on the clipboard:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("<path to the keystore>")) | Set-Clipboard
```

Keep a backup of the keystore and its passwords outside GitHub: secrets cannot be read back, and without the key no build can update an installed copy. Never put the keystore in the repository folder.

Which key decides what a build can be installed over. A build signed with the key of the copy already on a device installs over it and keeps its sign-in; with any other key the old copy has to be uninstalled first.

## Installing

- **Phone or tablet:** open the Releases page in the browser, signed in to GitHub, download the APK and open it. Android asks once for permission to install from the browser.
- **TV:** `adb install -r <the apk>`, or a downloader app on the TV.

## Checking a download

- The checksum: `sha256sum -c CasaAmp-<version>.apk.sha256`, with both files in one folder.
- That this repository's workflow built it: `gh attestation verify CasaAmp-<version>.apk --repo rairulyle/CasaAmp`.
- The signing certificate: `apksigner verify --print-certs CasaAmp-<version>.apk`. The SHA-256 digest is the same for every release.
