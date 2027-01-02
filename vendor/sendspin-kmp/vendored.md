# Vendored sendspin-kmp

This module is a copy of the `sendspin-kmp` module of Music Assistant's official mobile app.

- Upstream: https://github.com/music-assistant/mobile-app (directory `sendspin-kmp/`)
- Commit: `21a09006ead556b2f3d912fcafdc563cb08cffc4` (upstream version `0.3.0`, not released as a package)
- Copied: 2026-12-15
- Licence: Apache License 2.0, in `LICENSE` (upstream's root `LICENSE`, unchanged)

## What was copied

- `src/commonMain` and `src/androidMain`: byte-for-byte upstream, apart from the changes below. Do not edit them here; a fix goes upstream, or is re-applied on every re-sync and listed under "Changes".
- `consumer-rules.pro`: unchanged.
- `README.md`: upstream's, apart from the path listed under "Changes". It describes upstream's publishing and test setup, which this copy does not have.
- `build.gradle.kts`: upstream's, trimmed (below).

## Changes

- `AudioTrackSink.resumable`, with `SinkInterruption.resumable` readable: whether the interruption of the output is temporary. Events alone do not say it, and one can be missed while a handle is replaced. `android-app`'s `GroupSink` reads it to keep this device silent in a group while another app has the sound. Nothing else in the module uses it.
  - A refused focus request sets it to false. Upstream only logs the refusal and plays anyway. Here `GroupSink` therefore keeps a grouped device silent after a refusal, until music is asked for on this device; a device that plays alone still plays.
- `SinkInterruption.kt` starts with a line that says CasaAmp modified it, and the comment on `AudioTrackSink.resumable` says the same of that file (Apache License 2.0, section 4(b)). `README.md` and `build.gradle.kts` start with such a line too.
- `SampleRateRange` is a data class over a list of rates where upstream has an enum with `STANDARD` and `HIGH`, so that `android-app` advertises exactly the rates a USB DAC takes, and leaves out 44.1 kHz for one that does not. `README.md` says so too.
- `flacInputSize` in `AndroidDecoders.kt`: the FLAC decoder's input buffer grows with the stream's block size. Upstream's fixed 32 KiB can be too small for a block at 176.4 or 192 kHz. It is public so that `android-app` can test it.
- `SendspinDeps.alone`: while no other player plays along, `Scheduler` leaves the samples as they are until the output is 300 ms off the server's timeline, resamples it back gently, and then leaves them alone again. Upstream always resamples beyond 2 ms, and once it has, every later block of the stream goes through its interpolation. Without the flow, or in a group, nothing differs. `AudioPipeline.alone` carries it.
  - The local buffer keeps a second more than it advertises, as an output may then lag by up to 500 ms.
  - Alone, it is back in time at once after a gap of more than 500 ms and at a format change, and plays out what it lags behind when the server ends the stream after its last chunk. `DriftCorrector.finish` ends a correction without losing a frame.
- `AudioStatus.adjusted`: whether samples are being altered to stay in time.
- `SendspinDeps.onOutputStats`: once a second, and at the end of each stretch of sound, how it got to the output (`OutputStats`): underruns, what was left in the output's buffer, the time decoding took, and what was lost or altered. `OutputMeter` sums it up in `Scheduler`. It changes nothing of what is played. For it, `SinkHandle.bufferFrames` and `AudioDecoder.name` were added.
- `README.md`: the consumer check's command names `vendor/sendspin-kmp/consumer-check` where upstream has `sendspin-kmp/consumer-check`.

## What was left out

- The iOS targets (`iosArm64`, `iosSimulatorArm64`), `src/iosMain` and its CryptoKit dependency.
- The tests: `src/commonTest`, `src/androidHostTest`, the host-test builder (`withHostTestBuilder`) and the test dependencies.
- `api/` and the ABI validation (`abiValidation()`).
- `consumer-check/`.
- Publishing: the `maven-publish` plugin and the `publishing {}` block.
- `CHANGELOG.md`.

The build file keeps `explicitApi()`, the Kotlin 2.3 language and API pin, and the consumer keep rules. The version, which upstream reads from the mandatory Gradle property `sendspinVersion`, is set in the build file. `compileSdk` is a block that reads both parts of the catalog's `android-compileSdk` (API level and minor level, such as `37.2`), where upstream reads a whole number. Because the tests are left out, the root `gradle.properties` suppresses the Kotlin plugin's warning that `commonTest` is unused.

## Re-sync

1. In a clone of upstream, check out the new commit.
2. Replace `src/commonMain` and `src/androidMain` here with upstream's, and refresh `consumer-rules.pro`, `README.md` and `LICENSE`.
3. Check: `diff -r <clone>/sendspin-kmp/src/commonMain src/commonMain` and the same for `src/androidMain` print nothing. Then apply "Changes" again.
4. Compare upstream's `build.gradle.kts` with the old commit's, carry its changes into the trimmed file, and set `version` to upstream's `sendspinVersion`. Add any new catalog entry at upstream's version.
5. Build: `./gradlew :sendspin-kmp:assemble :android-app:assembleDebug`.
6. Update the commit and date above.
