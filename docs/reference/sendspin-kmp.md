# sendspin-kmp reference

Source: https://github.com/music-assistant/mobile-app at commit `21a09006ead556b2f3d912fcafdc563cb08cffc4` (2026-12-13, "Translations update (#1562)"). Paths below are relative to that repository's root. CasaAmp vendors the module as `vendor/sendspin-kmp/` (see `vendor/sendspin-kmp/vendored.md`).
License: repo `LICENSE` is Apache-2.0 (full text). NO per-file license/SPDX headers in any .kt (0 of 124 files). Module POM declares Apache-2.0.

## 0. Blockers for the CasaAmp setup (read first)
1. **No JVM target.** Module targets are `android` (AGP KMP-library plugin) + `iosArm64` + `iosSimulatorArm64` only. CasaAmp `core` (android + jvm) CANNOT depend on it from `commonMain`. CasaAmp consumes it from `android-app` only; `core` does not depend on it.
2. **Connection is always Noise-encrypted** ("there is no plaintext session"). MA needs schema >= 45 (`ENCRYPTED_SENDSPIN_MIN_SCHEMA`, composeApp/src/commonMain/kotlin/io/music_assistant/client/data/model/server/EncryptedSendspinSupport.kt). Older MA => `Endpoint.Unsupported`.
3. **Silent pairing needs an MA API call by the app**: command `sendspin/pair_web_player` with args `{"pairing_token": "<token>"}` over the app's authenticated MA API connection (composeApp/.../data/LocalPlayerAdapter.kt `approvePairing`, `PAIR_WEB_PLAYER_COMMAND`). Without it MA waits for a person to approve a code; module goes `Failed(Unauthorized)` after 5 `pairing_required` rejections.
4. **Wire dialect must be chosen by the app from the MA server version** (`sendspinWireFor`). See section 5.
5. Latest GitHub tag is `sendspin-v0.2.0`. HEAD has `sendspinVersion=0.3.0` but tag `sendspin-v0.3.0` does NOT exist on the remote (git ls-remote), so 0.3.0 is unreleased. 0.3.0 adds `LocalPlayerConfig.volume` + `VolumeControl` (server volume/mute) and wire `SPEC_1_0_RC2`. A published 0.2.0 lacks them.

## 1. The module
Path: `vendor/sendspin-kmp/`. Contents: `build.gradle.kts`, `README.md` (~500 lines, good), `CHANGELOG.md`, `consumer-rules.pro`, `api/sendspin-kmp.klib.api` (iOS ABI dump, commonMain only), `consumer-check/` (standalone Android app proving consumption from mavenLocal on Kotlin 2.3), `src/`.
Android namespace `io.music_assistant.sendspin`; Kotlin package `io.music_assistant.sendspin`.

### build.gradle.kts (upstream's, verbatim except POM metadata lines condensed; CasaAmp's trimmed copy is `vendor/sendspin-kmp/build.gradle.kts`)
```kotlin
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidMultiplatformLibrary)
    `maven-publish`
}

group = "io.github.music-assistant"
version = providers.gradleProperty("sendspinVersion").get()

kotlin {
    explicitApi()

    // checkKotlinAbi compares the public API with the committed dump in api/. The dump comes
    // from the iOS klibs, so it covers commonMain but not the androidMain-only package.
    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()

    // Metadata that a consumer one Kotlin minor behind can read.
    compilerOptions {
        languageVersion.set(KotlinVersion.KOTLIN_2_3)
        apiVersion.set(KotlinVersion.KOTLIN_2_3)
    }

    android {
        namespace = "io.music_assistant.sendspin"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
        optimization {
            // The default already publishes a declared file; the API is incubating, so state it.
            consumerKeepRules.publish = true
            consumerKeepRules.file("consumer-rules.pro")
        }
        withHostTestBuilder {
        }
    }

    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            // Public API types: StateFlow, Flow, CoroutineDispatcher, HttpClient.
            api(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.atomicfu)
            api(libs.ktor.client.core)
            implementation(libs.ktor.client.websockets)
            // Brings kotlinx-serialization-json as an API dependency.
            implementation(libs.ktor.client.json)
            implementation(libs.kermit)
            // Crypto primitives for the Noise (encrypted) protocol.
            implementation(libs.cryptography.core)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.turbine)
            implementation(libs.ktor.client.mock)
        }

        androidMain.dependencies {
            // Noise primitives backend (JCA crypto via the JDK provider).
            implementation(libs.cryptography.provider.jdk)
            // X25519, which the platform JCA registers only from API 33.
            implementation(libs.bouncycastle.provider)
            // Opus decoding for AndroidDecoderFactory.
            implementation(libs.concentus)
        }

        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
            implementation(libs.robolectric)
        }

        iosMain.dependencies {
            // Noise primitives backend (CryptoKit: X25519, ChaCha20-Poly1305).
            implementation(libs.cryptography.provider.cryptokit)
        }
    }
}

// KGP creates one publication per target plus the root `kotlinMultiplatform` one.
publishing {
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("sendspin-kmp")
            description.set("Kotlin Multiplatform Sendspin client for the player@v1 and source@v1 roles")
            url.set("https://github.com/music-assistant/mobile-app")
            licenses { license { name.set("Apache-2.0"); url.set("https://www.apache.org/licenses/LICENSE-2.0.txt") } }
            scm { url.set("https://github.com/music-assistant/mobile-app"); connection.set("scm:git:https://github.com/music-assistant/mobile-app.git") }
        }
    }
    repositories {
        // The package belongs to the repository that runs the publish workflow.
        maven {
            name = "GitHubPackages"
            url = uri(
                "https://maven.pkg.github.com/" +
                    providers.environmentVariable("GITHUB_REPOSITORY").getOrElse("music-assistant/mobile-app"),
            )
            credentials {
                username = providers.environmentVariable("GITHUB_ACTOR").orNull
                password = providers.environmentVariable("GITHUB_TOKEN").orNull
            }
        }
    }
}
```

Versions (root `gradle/libs.versions.toml`): agp 9.5.3, kotlin 2.4.10, ktor 3.5.2, kotlinx-coroutines 1.11.0, kermit 2.1.0, kotlinx-atomicfu 0.33.0 (runtime lib only, NO atomicfu plugin applied), cryptographyKotlin 0.6.0 (`dev.whyoleg.cryptography:cryptography-core` + `-provider-jdk`), bouncycastle `org.bouncycastle:bcprov-jdk18on:1.85.2`, concentus `io.github.jaredmdobson:concentus:1.0.2`, turbine 1.2.1, robolectric 4.16.1, android-compileSdk 37, android-minSdk 28, targetSdk 36. Gradle wrapper 9.7.1. Same toolchain as CasaAmp.
Language/API version pinned to 2.3 (consumer needs Kotlin >= 2.3). JVM target 17. `explicitApi()` on.
Manifest (`src/androidMain/AndroidManifest.xml`): INTERNET + ACCESS_NETWORK_STATE only (merged into app). `consumer-rules.pro`: `-dontwarn org.bouncycastle.**`.

expect/actual: exactly one, `platformCrypto` (commonMain `noise/crypto/PlatformCrypto.kt`; actuals `PlatformCrypto.android.kt` [BouncyCastle X25519 + ChaCha20-Poly1305 on every API level] and iOS). Everything else is interfaces the app implements.

Depends on Compose / Koin / app module: NONE. Self-contained leaf ("depends on no other Gradle project... no Compose code and no Koin code").

LOC (src/): commonMain 59 files / 7479; androidMain 11 / 1197; iosMain 1 / 7; commonTest 41 / 7457; androidHostTest 12 / 905. Total 124 .kt files / 17045 LOC incl. tests; production = 8683.
Largest: commonMain player/SendspinPlayerImpl.kt 568, wire/Messages.kt 568, audio/Scheduler.kt 564, session/NoiseSession.kt 538, noise/NoiseProtocol.kt 495, identity/TrustStore.kt 319; androidMain AndroidDecoders.kt 286, AudioTrackSink.kt 280.
androidMain files: AndroidDecoders, AndroidEncoders, AudioManagerVolumeControl, AudioThread, AudioTrackSink, CodecTimeline, ConnectivityOnline, ElapsedRealtimeClock, SharedPreferencesSendspinKeyStore, SinkInterruption, noise/crypto/PlatformCrypto.android.kt.
commonMain packages: api (public), audio, clock, connection, identity, management, noise, pairing, player, session, source, transport, wire. Only `api` + `SendspinPlayerFactory.kt` are public; all else `internal`.
TODO/FIXME in src: none.

## 2. Publication
- README ("Consume the library"): **GitHub Packages Maven registry** of `music-assistant/mobile-app`, coordinate `io.github.music-assistant:sendspin-kmp`. NOT on Maven Central (`repo1.maven.org/maven2/io/github/music-assistant/sendspin-kmp/maven-metadata.xml` => 404). JitPack: UNCONFIRMED (not verified, not recommended).
- Versions: tags `sendspin-v0.1.0`, `sendspin-v0.2.0` exist. README dependency line = `0.2.0`. HEAD 0.3.0 unreleased. I could not query GitHub Packages (no `gh`, needs auth), so presence of 0.2.0 in the registry is UNCONFIRMED; workflow `sendspin-release.yml` (not read) publishes it.
- Consumer credentials: GitHub PAT (classic) with `read:packages`, required even for a public repo. `~/.gradle/gradle.properties`: `gpr.user`, `gpr.key`:
```kotlin
dependencyResolutionManagement { repositories {
  maven("https://maven.pkg.github.com/music-assistant/mobile-app") {
    credentials { username = providers.gradleProperty("gpr.user").orNull; password = providers.gradleProperty("gpr.key").orNull }
    content { includeGroup("io.github.music-assistant") } } } }
// implementation("io.github.music-assistant:sendspin-kmp:0.2.0")
```
- Brings ktor 3.5.2 / coroutines 1.11.0 / kermit 2.1.0 transitively; NO Ktor engine (add `ktor-client-okhttp`).

### Vendoring: what the root build must supply
- Plugins: `org.jetbrains.kotlin.multiplatform`, `org.jetbrains.kotlin.plugin.serialization`, `com.android.kotlin.multiplatform.library` (AGP 9.5.3, same as CasaAmp), `maven-publish` (droppable).
- Catalog keys used: `libs.plugins.{kotlinMultiplatform,kotlinSerialization,androidMultiplatformLibrary}`, `libs.versions.android.{compileSdk,minSdk}`, `libs.kotlinx.coroutines.core`, `libs.kotlinx.atomicfu`, `libs.ktor.client.core`, `libs.ktor.client.websockets`, `libs.ktor.client.json` (= `io.ktor:ktor-serialization-kotlinx-json`), `libs.kermit`, `libs.cryptography.core`, `libs.cryptography.provider.jdk`, `libs.bouncycastle.provider`, `libs.concentus`; tests: kotlin-test, coroutines-test, turbine, ktor-client-mock, junit, robolectric.
- Gradle property `sendspinVersion` is mandatory (`providers.gradleProperty("sendspinVersion").get()`) unless that line is edited. CasaAmp sets `version = "0.3.0"` in the build file instead.
- NO build-logic / convention plugins in the repo. Root build only applies detekt to subprojects (config/detekt/detekt.yml); not needed. `kotlin.native.ignoreDisabledTargets=true` in root gradle.properties lets iOS targets be skipped on non-Mac.
- Edits when vendoring: remove iOS targets/`iosMain`, `abiValidation()` + `api/`, `publishing {}`, `withHostTestBuilder` + androidHostTest deps.
- Without a test compilation, KGP warns that the default `commonTest` source set is unused; CasaAmp's root `gradle.properties` sets `kotlin.suppressGradlePluginWarnings=UnusedSourceSetsWarning`.
- Compiler warning inside the module (upstream's, left as is): `AndroidDecoders.kt` uses the deprecated `MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED`.
- A jvm target would need a JVM `platformCrypto` actual plus your own AudioSink/DecoderFactory; not provided.

## 3. Public API (commonMain/.../sendspin/api + SendspinPlayerFactory.kt)
Entry point (a factory function, no constructor/class):
```kotlin
public fun SendspinPlayer(config: StateFlow<LocalPlayerConfig?>, deps: SendspinDeps, scope: CoroutineScope): SendspinPlayer
public interface SendspinPlayer {
    public val state: StateFlow<PlayerState>
    public val events: Flow<PlayerEvent>          // buffered; slow collector loses oldest
    public fun hold(held: Boolean)                 // local pause, no server round trip; outlives reconnects
    public fun checkConnection()                   // nudge reconnect/probe (e.g. on foreground)
}
public class SendspinDeps(
    public val sink: AudioSink, public val decoders: DecoderFactory, public val keyStore: SendspinKeyStore,
    public val httpClient: HttpClient, public val online: StateFlow<Boolean>,
    public val approvePairing: suspend (pairingToken: String) -> Unit,
    public val audioDispatcher: CoroutineDispatcher, public val deviceInfo: DeviceInfo,
    public val clock: MonotonicClock = SystemMonotonicClock, public val encoders: EncoderFactory? = null)
public data class DeviceInfo(val productName: String, val manufacturer: String, val softwareVersion: String) // each cut to 64 UTF-8 bytes
```
**Lifecycle: no connect/start/stop/close.** The player lives as long as `scope`; `config.value = null` disables it ("the only stop"); non-null starts/restarts; cancel the scope to tear down. You own and must close `sendspinAudioDispatcher()`.
```kotlin
public data class LocalPlayerConfig(
    val endpoint: Endpoint, val deviceName: String, val codecPreference: List<AudioCodec>,
    val bitDepth: Int = 16,                       // 16 or 24
    val bufferSeconds: Int, val userDelayMs: Int, // userDelayMs applies live; every other field restarts the connection
    val source: SourceConfig? = null, val sampleRates: SampleRateRange = SampleRateRange.STANDARD,
    val volume: VolumeControl? = null)            // 0.3.0+ only
public sealed interface Endpoint {
    data class Unsupported(val reason: String)
    data class WebSocket(val url: String, val wire: WireVersion, val authToken: String? = null)
    class WebRtc(val wire: WireVersion, val openChannel: suspend () -> SendspinTransport)
}
public enum class WireVersion { LEGACY_9, SPEC_1_0, SPEC_1_0_RC2 }
public enum class AudioCodec { OPUS, FLAC, PCM }
```
Keep the SAME `Endpoint` instance across config updates unless it really changed (new instance restarts the connection).

State:
```kotlin
sealed interface PlayerState { data object Disabled; data class Connecting(val attempt: Int)
  data class Connected(val playerId: String, val serverName: String, val clock: ClockQuality, val audio: AudioStatus,
                       val source: SourceStatus = Off, val sourceSignal: SourceSignal = Present)
  data class Reconnecting(val attempt: Int, val nextRetryAtMs: Long?, val audio: AudioStatus)  // null = waiting for network
  data class Failed(val cause: FailureCause) }       // leaves only on a config change
data class AudioStatus(val phase: AudioPhase /*Idle|Buffering|Playing*/, val bufferedMs: Int, val starved: Boolean)
enum class ClockQuality { Good, Degraded, Lost }
enum class FailureCause { Unauthorized, Unpaired, ServerRejected, IncompatibleProtocol, SetupFailed }
sealed interface PlayerEvent { PlaybackStarted(playerId); PlaybackStopped(cause: StopCause); ServerRefreshNeeded; FocusRegained
  StreamStartedWhileHeld(playerId); Warning(code: WarningCode) }
enum class StopCause { Starved, ServerEnded, Cleared, FocusLost, SinkFailed, Disabled }
sealed interface WarningCode { ClockUnstable; DecoderFailed(codec); UnsupportedFormat(codec: String) }
```
There is NO StateFlow on the player for volume, mute, track metadata, or stream format. Metadata/queue/play state come from MA's own API ("No control plane: play, pause, seek, queue go over the control API of the server, in the application").

Server commands (volume/mute): only when `LocalPlayerConfig.volume != null`. The app is not told via a callback; the module calls the `VolumeControl` port directly:
```kotlin
public interface VolumeControl { fun levels(): Flow<VolumeLevel>   // cold: current level first, then each change
   fun setVolume(volume: Int) /* 0..100, must not block, must not clear mute */; fun setMuted(muted: Boolean) }
public data class VolumeLevel(val volume: Int, val muted: Boolean)
```
Module clamps 0..100 and reports every `levels()` emission to the server in `client/state` (so hardware key changes reach MA). Advertised commands `[volume, mute]` (in `client/state` on spec wires, in hello on LEGACY_9). To observe commands (OSD), wrap your own VolumeControl.
Android impl `AudioManagerVolumeControl(context)` = STREAM_MUSIC volume, no system panel. **No software gain in the module**: volume = system stream volume. Only module gain: ducking `track.setVolume(0.2f)` on AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK (`DUCK_GAIN`) and `setVolume(0f)` when silencing.

Ports:
```kotlin
interface AudioSink { fun open(format: SinkFormat): SinkHandle }
data class SinkFormat(val sampleRate: Int, val channels: Int, val bitDepth: Int /*16,24,32*/, val codec: AudioCodec = PCM, val codecHeaderBase64: String? = null)
interface SinkHandle : AutoCloseable { fun write(pcm: ByteArray, offset: Int, length: Int): Int /* -1 = dead */; fun pause(); fun resume(); fun flush()
   fun position(): SinkPosition?; fun underrunCount(): Int; val latencyMicros: Long?; val events: Flow<SinkEvent> }
enum class SinkEvent { FocusLost, FocusRegained, RouteChanged, Died }
interface DecoderFactory { fun supports(codec: AudioCodec): Boolean; fun create(codec: AudioCodec): AudioDecoder }
interface AudioDecoder { fun configure(format: AudioFormatSpec, codecHeader: ByteArray?); fun decode(input: ByteArray, offset: Int, length: Int): ByteArray
   val outputBitDepth: Int; val outputCodec: AudioCodec; fun reset(); fun release() }
data class AudioFormatSpec(val codec: AudioCodec, val channels: Int, val sampleRate: Int, val bitDepth: Int)   // bitDepth must be 16 or 24
fun interface MonotonicClock { fun nowMicros(): Long }   // must tick through sleep
interface SendspinKeyStore { fun read(key: String): ByteArray?; fun write(key: String, value: ByteArray); fun delete(key: String) }
```
Android implementations (public, package `io.music_assistant.sendspin.android`):
- `AudioTrackSink(context: Context, clock: MonotonicClock)`: AudioTrack MODE_STREAM, USAGE_MEDIA/CONTENT_TYPE_MUSIC, PERFORMANCE_MODE_NONE (deliberate, aptX issue #1141), buffer = 4x min, fresh track per `open`. Owns ONE audio focus request (AUDIOFOCUS_GAIN, 1 s release grace), `ACTION_AUDIO_BECOMING_NOISY` receiver, call-mode listener (API 31+), routing listener. `latencyMicros = null`. Position = playback head only.
- `AndroidDecoderFactory()`: `supports()` always true. FLAC = MediaCodec (`MIMETYPE_AUDIO_FLAC`, csd-0 = STREAMINFO from the codec header); Opus = Concentus (pure Java); PCM = passthrough.
- `SharedPreferencesSendspinKeyStore(context)` (file `io.music_assistant.sendspin.keys`), `connectivityOnline(context, scope): StateFlow<Boolean>` (registerDefaultNetworkCallback; covers Ethernet), `ElapsedRealtimeClock` (object), `sendspinAudioDispatcher(): ExecutorCoroutineDispatcher` (single THREAD_PRIORITY_AUDIO thread), `AndroidEncoderFactory()` (source role only), `AudioManagerVolumeControl(context)`.
- Give the SAME clock to `AudioTrackSink` and `SendspinDeps.clock`.

Output sample format: FLAC decoder on API>=31 requests MediaCodec `KEY_PCM_ENCODING` FLOAT for 24-bit streams, then `floatToPcm24()` repacks to **24-bit packed LE**; 16-bit streams use ENCODING_PCM_16BIT; API<31 forces `outputBitDepth = 16`. Sink supports ONLY 16-bit and 24-bit PACKED (`ENCODING_PCM_24BIT_PACKED`, needs API 31, else `IllegalArgumentException("unsupported bit depth ...")`). `SinkFormat` KDoc mentions 32 but the Android sink rejects it. No float output. Mono or stereo only.
Clock sync: `clock/ClockFilter.kt` + `ClockProbe` + `ClockSync`: bursts of 8 `server/time` probes, best sample by lowest `max_error` feeds the filter; `audio/DriftCorrector` nudges PCM speed slightly to stay in sync ("not bit-perfect"); `audio/Scheduler` places chunks at server-time + `userDelayMs`. Quality = `PlayerState.Connected.clock`.
Errors: `PlayerState.Failed(FailureCause)`, `PlayerEvent.Warning(WarningCode)`, `PlaybackStopped(StopCause)`. Logging via the GLOBAL Kermit `Logger` (tags `Sendspin.*`), not injectable.

## 4. Advertising formats
Built in `vendor/sendspin-kmp/src/commonMain/kotlin/io/music_assistant/sendspin/api/AudioFormatSpec.kt`, `internal fun advertisedFormats(codecs, bitDepth, rates, supports)`; called from `player/SendspinPlayerImpl.kt` (`supportedFormats = key.formats(deps.decoders::supports).map(WireAudioFormat::from)`, ~line 302). Data class `AudioFormatSpec(codec, channels, sampleRate, bitDepth)`; wire form `WireAudioFormat` in `wire/Messages.kt`.
Order = `codecPreference` order. For each codec that `DecoderFactory.supports`: for each rate (FLAC/PCM: `SampleRateRange.rates`; Opus: 48000 only), for each depth (lossless && bitDepth==24 -> [24,16]; else [16]). Then ALWAYS appended (if decoder supports PCM): `PCM 48000 16-bit stereo` (spec fallback). `.distinct()`.
- **FLAC first, no Opus**: `codecPreference = listOf(AudioCodec.FLAC)`. Opus is absent unless listed. With `bitDepth=24, STANDARD`: FLAC 48k/24, FLAC 48k/16, FLAC 44.1k/24, FLAC 44.1k/16, PCM 48k/16. Note ordering is rate-major, depth-minor.
- Channels fixed at 2. `SampleRateRange.STANDARD` = [48000, 44100] (48k first on purpose: a server that doesn't match the source rate sends the first format). CasaAmp adds the rates a USB DAC takes: `STANDARD + listOf(96000, …)`.
- The module does NOT check API level when advertising 24-bit; the app does (`supportsHiResAudio = SDK_INT >= S`, composeApp/src/androidMain/.../utils/HiResAudio.kt). On API<31 pass `bitDepth = 16` or a 24-bit stream makes `AudioTrackSink.open` throw.
- `buffer_capacity` = `bufferSeconds` x bytes/sec of the heaviest advertised format (FLAC counted as raw PCM). App default 10 s (`BUFFER_SECONDS_DEFAULT`); 24-bit STANDARD x 10 s ~ 2.6 MB; HIGH much more.
- The server picks the format; the module does not report which one (see 8).

## 5. Auth and URL
Endpoint selection (composeApp/.../data/LocalPlayerEndpoints.kt `connected()`, `webSocketUrl()`):
- MA proxied: `Endpoint.WebSocket(url = "${connectionInfo.wsUrl}/sendspin", wire, authToken = <MA access token>)`: same base as MA's control socket + path `/sendspin` (default MA webserver port 8095; `DEFAULT_SENDSPIN_PORT = 8095`, `DEFAULT_SENDSPIN_PATH = "/sendspin"` in SettingsRepository). README quick start uses `ws://192.168.1.10:8927/sendspin` (8927 = direct Sendspin server port), no token.
- With `authToken` non-null, `transport/TransportConnector.connect` calls `ProxyAuth.authenticate(ws, token, clientId)` FIRST: sends text frame `{"type":"auth","token":"<MA token>","client_id":"<43-char clientId>"}` (`ClientAuthMessage`, wire/Messages.kt) and waits up to 10 s for `auth_ok` before Noise `client/init`. Then Noise KKpsk2 handshake, `client/hello`, pairing.
- Direct Sendspin port: `authToken = null`; Sendspin protocol starts immediately (still Noise-encrypted).
- HttpClient: **takes the app's `HttpClient`** (`SendspinDeps.httpClient`), derives `httpClient.config { install(WebSockets) }` internally (`TransportConnector.ktor`), closes only the derived client. No engine bundled: add `io.ktor:ktor-client-okhttp` (app: `HttpClient(OkHttp)` in composeApp/src/androidMain/.../utils/AndroidHttpClientFactory.kt). Module sends no WS ping; do NOT enable `pingInterval` on this client (OkHttp drops the link when the pong is delayed by the stream-start burst). App passes `WebSocketPing.OFF`.
- Wire dialect (`sendspinWireFor(schemaVersion, serverVersion)`, EncryptedSendspinSupport.kt): MA <= 2.10.6 -> `LEGACY_9`; 2.10.7..2.10.13 and 2.11.0b4..b11 -> `SPEC_1_0`; 2.10.14+ and 2.11.0b12+ -> `SPEC_1_0_RC2`; unknown or source build "0.0.0" -> `LEGACY_9`. Constant `SERVER_2_11_SCHEMA = 96` (composeApp/.../data/model/server/ServerInfo.kt). Handshake doesn't reveal the server version; the app reads `server/info` (schema_version, server_version) before building the endpoint, and builds none until known.
- Pairing: module mints a token when a session comes up unpaired and calls `approvePairing(token)`; app sends MA command `sendspin/pair_web_player` {pairing_token}; check the reply for `error_code` and throw. Needs an already-authenticated MA API connection. Re-invoked after a server-side unpair.

## 6. Official app usage on Android
- `composeApp/src/androidMain/kotlin/io/music_assistant/client/di/AndroidModule.kt`: Koin singles `AudioSink = AudioTrackSink(androidContext(), sendspinClock)`, `DecoderFactory = AndroidDecoderFactory()`, `EncoderFactory`, `VolumeControl = AudioManagerVolumeControl(androidContext())`, `HttpClientFactory`.
- `composeApp/src/commonMain/.../data/LocalPlayerFactory.kt` (71 lines, nearly self-contained): `SendspinDeps(sink, decoders, keyStore, httpClient = httpClientFactory.create(WebSocketPing.OFF), online = networkMonitor.isAvailable, approvePairing, audioDispatcher = audioDispatcher /* sendspinAudioDispatcher() */, deviceInfo = DeviceInfo("Mobile Application","Music Assistant", appVersion.name), clock = sendspinClock, encoders)`.
- `data/LocalPlayerEndpoints.kt` (214): MA session -> `Endpoint` flow. Tangled with `ServiceClient`, `SessionState`, `SettingsRepository`, WebRTC.
- `data/LocalPlayerAdapter.kt` (799): owns config flow, `player.hold()`, event mapping, optimistic UI, offline command queue, `approvePairing`. Event semantics: `ServerRefreshNeeded` -> refetch players; `StreamStartedWhileHeld` -> send MA `pause` for that id; `StopCause.FocusLost` -> pause MA + remember to resume on `FocusRegained`; `Starved`/`SinkFailed` -> pause MA; `player.checkConnection()` on each app foreground; `Failed` -> show error once. Very tangled (Koin, MainDataSource, PlayerData, compose-resources); use as reference only.
- `settings/SettingsSendspinKeyStore.kt` (key store over multiplatform-settings, Base64), `utils/SendspinClock.kt` (`MonotonicClock { monotonicMicros() }` = ElapsedRealtimeClock on Android), `utils/HiResAudio.kt`.
- Service/session (android-app/src/main/kotlin/io/music_assistant/client/services/): `MainMediaPlaybackService.kt` (295; `MediaBrowserServiceCompat`; `startForeground(..., FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)` on API>=Q; START_STICKY; WifiLock `WIFI_MODE_FULL_HIGH_PERF` tag "MusicAssistant:Playback" held only while playing; AudioDeviceCallback pauses MA on BT/USB/wired sink removal, debounced 300 ms; stops itself when nothing is playable), `SharedMediaSessionManager.kt` (887; `MediaSessionCompat("MusicAssistantSession")`, `FLAG_HANDLES_QUEUE_COMMANDS`), `MediaNotificationManager.kt` (122), `MediaNotificationData.kt`, `MediaNotificationBitmap.kt`, `MediaSessionActions.kt`, `MediaSessionStrings.kt`, `AndroidAutoPlaybackService.kt` (349), `AndroidCarConnectionMonitor.kt`, `DeviceAudioShareService.kt` (mediaProjection, source role; skip).
- **The service does NOT own the Sendspin client.** The player is process-scoped (Koin singletons; adapter `CoroutineScope = SupervisorJob()+Dispatchers.IO`); `MainMediaPlaybackService.onDestroy` comment: transport is not torn down, "connection lives as long as the process does". The service only provides foreground status, notification and the WifiLock while `dataSource.isAnythingPlaying`. Service is started from `MainActivity` (android-app/.../MainActivity.kt ~60-80) via `startForegroundService` when `isAnyQueueItemPlaying`, catching `ForegroundServiceStartNotAllowedException` on S+.
- **Media session: legacy `androidx.media:media:1.8.0` (`MediaSessionCompat`, `MediaBrowserServiceCompat`). NO media3.** Also `androidx.car.app` for Android Auto.
- Media keys -> MA: `SharedMediaSessionManager.createCallback()`: `onPlay->PlayerAction.Play`, `onPause->Pause`, `onSkipToNext->Next`, `onSkipToPrevious->Previous`, `onFastForward/onRewind->SeekBy(+/-)`, `onSeekTo->SeekTo(abs s)`, shuffle/repeat modes, `onSkipToQueueItem`; `onMediaButtonEvent` special-cases only wheel seek for long-form audio in the car. `act()` -> `dataSource.playerAction(player, action)` -> MA command (e.g. `Request.Player.simpleCommand(playerId, "pause")`). Exact MA command strings live in composeApp/.../api/Request.kt (not read: UNCONFIRMED).
- Manifest (android-app/src/main/AndroidManifest.xml): INTERNET, WAKE_LOCK, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, FOREGROUND_SERVICE_MEDIA_PROJECTION, CAMERA, RECORD_AUDIO. **POST_NOTIFICATIONS not declared there** (not found; UNCONFIRMED if requested elsewhere). `<service android:name=".services.MainMediaPlaybackService" android:exported="false" android:foregroundServiceType="mediaPlayback" />`; `AndroidAutoPlaybackService` exported with `android.media.browse.MediaBrowserService` filter. Module AAR adds INTERNET + ACCESS_NETWORK_STATE.
- Audio focus: inside the module's `AudioTrackSink`, not the service. Wake lock: only the WifiLock in the service (WAKE_LOCK permission declared; no PARTIAL_WAKE_LOCK found).
- Player id/name: id = Sendspin identity (section 7). Name = user setting `sendspin_device_name`, default `"My Phone"` (`SettingsRepository.DEVICE_NAME`) -> `LocalPlayerConfig.deviceName`. Identity keypair persisted via `SendspinKeyStore`; effective id mirrored in settings key `sendspin_effective_player_id`.
- Lifecycle: player runs when `settings.sendspinEnabled && endpoint != null` (config non-null). Endpoint is null on logout/no server (-> disabled); transient MA session drops keep the last endpoint so the audio link survives. `checkConnection()` on foreground. Disabled only by user setting or logout.
- Self-contained enough to adapt: all of `vendor/sendspin-kmp/src/androidMain/**`, `LocalPlayerFactory.kt`, `SendspinClock.kt`, `HiResAudio.kt`, the 10-line `approvePairing`, wifi-lock + `startForeground` bits of `MainMediaPlaybackService`, `MediaNotificationManager` boilerplate.
- Tangled: `LocalPlayerAdapter` (Koin, `MainDataSource`, `PlayerData`, `LocalCommandQueue`, `PlayerPositionTracker`, Compose resources), `LocalPlayerEndpoints` (`ServiceClient`, `SessionState`, WebRTC), `MainMediaPlaybackService` (Koin `inject()`, `MainDataSource`), `SharedMediaSessionManager` (Koin, AutoLibrary, `PlayerAction`, Auto host state), `SettingsRepository`.

## 7. Player identity on the server
- `clientId` = base64url (no padding, 43 chars) of the device's static X25519 PUBLIC key (`identity/SendspinIdentity.kt`). Generated once, stored in `SendspinKeyStore`; losing storage => new player. Sent in `auth`, `client/init`, and used as the Noise identity.
- `PlayerState.Connected.playerId == trustStore.clientId` (SendspinPlayerImpl.kt ~280). The official app treats it as THE MA player id with NO prefix: `LocalPlayerAdapter` copies `state.playerId` into `PlayerData.player.id`, persists it as `sendspin_effective_player_id`, and sends MA commands with `Request.Player.simpleCommand(playerId = event.playerId, ...)`. Comment in SettingsRepository: "The player id the app addresses the local player by: the Sendspin identity (the device's X25519 public key)". So match `players/all` entries on `player_id == playerId`. A server-side prefix is not visible from client code; if no match, fall back to display name (UNCONFIRMED server-side behavior).
- `PlayerEvent.ServerRefreshNeeded` fires when the server assigns/changes the id: refetch `players/all`.
- The id is only known after the first `Connected`; the app persists the last one to address the player at process start.
- Hello carries `name` = `deviceName`, `device_info`, `supported_roles` [`player@v1`, plus `source@v1` if `source != null`].

## 8. Stream quality info (FLAC 24/48 badge)
- **Not in the module's public API.** `AudioStatus` = phase/bufferedMs/starved only; format is internal (`AudioPipeline.stream.value.format`).
- Options:
  1. Wrap `DecoderFactory`: `AudioDecoder.configure(format: AudioFormatSpec, codecHeader)` is called per stream with `codec`, `sampleRate`, `bitDepth` (declared stream format). Publish to your own `MutableStateFlow`.
  2. Wrap `AudioSink.open(format: SinkFormat)`: actual decoded `sampleRate/channels/bitDepth` reaching AudioTrack (codec = PCM). Combine with (1) for codec + real output depth.
  3. Official app reads MA's audio chain: `ServerQueueItem.streamdetails` / `output_format` -> `AudioFormat(content_type, codec_type, sample_rate, bit_depth, channels, output_format_str, bit_rate)` (composeApp/.../data/model/server/ServerMediaItem.kt:203, ServerQueueItem.kt:37/78/103; UI `ui/compose/home/players/AudioChainDialog.kt`). `LocalPlayerAdapter.restartStreamOnFormatChange` KDoc: "The server builds the audio chain, and with it the quality badge, when a stream starts."
- Server may send a different format than the first advertised (picks by source rate, see 10); (1)/(2) show what the device really decodes.

## 9. Android-TV specific / problematic
- No phone-hardware assumptions in androidMain (no telephony/camera/sensors). Noisy-receiver, call-mode listener (API 31+), routing listener are harmless on TV.
- `AudioManagerVolumeControl` = STREAM_MUSIC; on TVs with fixed/CEC/HDMI-controlled volume (`AudioManager.isVolumeFixed`) server volume/mute is silently ignored; Android "mutes" at the lowest step and that reports volume 0, not muted. Leave `LocalPlayerConfig.volume = null` if the amp controls volume (then no commands are advertised).
- 24-bit needs API 31 (`ENCODING_PCM_24BIT_PACKED` + MediaCodec `KEY_PCM_ENCODING`). Gate `bitDepth` on `SDK_INT >= 31` (as `HiResAudio.kt`). The HAL/HDMI route may still resample; `AudioTrack.getMinBufferSize <= 0` throws `IllegalStateException("audio configuration not supported by the device")`. Mixer runs at 44.1/48k, so hi-res rates are resampled unless USB DAC.
- Higher rates multiply bandwidth and buffer; they are advertised only for a USB DAC whose mixer Android lets follow the track.
- The drift corrector alters samples, except while `SendspinDeps.alone` (CasaAmp's addition) and within 300 ms of the server's timeline. Stereo only.
- App service blanket-pauses MA on BT/USB/wired sink removal; likely unwanted on a TV.
- No wake lock in module: keep process alive with a `mediaPlayback` foreground service (+ WifiLock if Wi-Fi). Ethernet fine (`connectivityOnline` uses default network).
- `Failed` is terminal until config set to null and back. After 5 consecutive `pairing_required` => `Failed(Unauthorized)`.
- Module does not pause the server on focus loss: sink silences itself, emits `PlaybackStopped(FocusLost)`; app must send MA pause, and resume on `FocusRegained`.
- Source role (device audio capture) optional: omit `source` and `encoders`.
- R8: AAR ships `consumer-rules.pro` (`-dontwarn org.bouncycastle.**`); `consumer-check` verifies R8 on Kotlin 2.3.
- UNCONFIRMED: Dolby/passthrough/TV-specific routing, nothing tested here.
- Known TODOs: none in source. README limitations: source stream does not survive reconnect; no server discovery; WebRTC channel supplied by app; Kotlin API only.

## 10. Learned in plan 5, Task 11 (sound as good as the device allows)
- **What Music Assistant 2.10.16 sends.** The rate follows the first track, not the order of `supported_formats`. `controllers/streams/audio.py` `StreamsAudio.select_flow_pcm_format`, under the player's default `flow_mode_sample_rate` (`smart`), takes the track's own rate and passes it to `_snap_supported_rate_up`. If the player advertises that rate, the server keeps it. `providers/sendspin/player.py` `follow_session_sample_rate` / `_session_format` then steer the Sendspin format to that rate in the client's top codec, at the deepest advertised depth. The server's own test `tests/providers/sendspin/test_session_sample_rate.py::test_session_follows_first_track_rate` advertises `[FLAC_48K, FLAC_44K]` and plays a 44.1 kHz track at 44.1 kHz. So putting 48 kHz first in `SampleRateRange.STANDARD` changes nothing for a 44.1 kHz track.
- **No "48 kHz only" FLAC.** `SampleRateRange` starts from `STANDARD`, so the module does not advertise FLAC at 48 kHz alone. What it can do is advertise PCM alone: with `codecPreference = emptyList()`, `advertisedFormats` keeps only the guaranteed `PCM 48000/16/2` (when the decoder factory supports PCM, as `AndroidDecoderFactory` does). The `supported_formats` field is the same on every wire (`PlayerSupport` in `wire/Messages.kt`), and aiosendspin 9.1.1 already has `AudioCodec.PCM`.
- **The PCM-only path on the server.** `providers/sendspin/playback.py` `_get_member_output_format` maps a PCM preferred codec to `ContentType.from_bit_depth(16)`. `_select_session_pcm_formats` runs the session as F32 at the player's rate (48 kHz), so MA's FFmpeg resamples once with `aresample=resampler=soxr:precision=30` (`helpers/ffmpeg.py` `get_ffmpeg_resample_filter`). aiosendspin 11.0.0 `server/push_stream.py` `_quantizer_state` then reduces F32 to 16 bits with `dither_method=triangular_hp`. CasaAmp uses this route when the output is 48 kHz / 16-bit (`core/.../audio/OutputFormat.kt` `requestFor`).
- **PCM decoding cannot fail like FLAC.** `PcmDecoder.decode` copies its input and has no codec state, so the `DecoderFailed` seen on the first real-TV run (MediaCodec `work failed to complete: 14`) has no source on the PCM path. `QualityProbe` reports it as `StreamQualityInfo("PCM", 48000, 16)`.
- **After `DecoderFailed` the stream is dead until a `stream/start`.** `Scheduler.decode` ends the stream (`onSinkFailure`, phase `Ended`) after `DECODER_FAILURE_LIMIT` (5) empty decodes. A `stream/clear` (a seek, or `player_queues/resume` while the queue plays, which the server turns into `cancel(keep_stream=True)` + `start`) leaves an ended stream ended. Only a new `stream/start` builds a new decoder, for example a pause (the server ends its stream) followed by a resume. CasaAmp restarts that way once (`DecoderRecovery.kt`).
- **First audio can wait 3 s for the clock.** Until the clock filter has an estimate, `Scheduler.play` holds the head chunk for up to `CLOCK_WAIT_MICROS` (3 s), then writes open loop. Chunks that turn out late once the clock arrives are dropped (`Correction late` lines, `lateDrops` in `First audio`).
- **Allocations per audio chunk (for an upstream report; measured by reading, not edited).** At 48 kHz stereo a chunk is about 25 ms.
  - Reader side, on every wire: `WebSocketTransport` `frame.readBytes()` (a copy of the frame), `NoiseProtocol` decrypt (a new plaintext), and `NoiseFraming.decode` `plaintext.copyOfRange(1, ...)` (another copy of the payload). That is three arrays the size of the chunk.
  - Audio thread, PCM: `PcmDecoder.decode` returns `input.copyOfRange(offset, ...)`, because the chunk body always starts after its header, so `offset != 0`.
  - Audio thread, FLAC: `FlacDecoder.decode` makes a new `ByteArrayOutputStream` (it grows from 32 bytes, copying as it goes), a `ByteArray(bufferInfo.size)` per output buffer, a new array per buffer from `floatToPcm24` for 24-bit streams, and `out.toByteArray()`.
  - Audio thread, both codecs: `DriftCorrector.correct` makes `ByteArray(capacity * frameBytes)`, `carry = pcm.copyOfRange(...)` and `out.copyOf(...)` for every block of a continuous run once a correction has started (the carry keeps it on), plus `ByteArray(microsToBytes(lead))` of silence for an early chunk.
  - Roughly 1.3 MB/s of large arrays for PCM 48 kHz / 16-bit and about 2 MB/s for FLAC 44.1 kHz / 24-bit. That is the order of the 12 to 20 MB collected every few seconds on the first real-TV run. A pooled output buffer in the decoders and the corrector, and decrypting into a reused buffer, would remove most of it. CasaAmp's own `GainSink` allocates nothing per buffer: `GainSinkTest.writingAllocatesNothingPerBuffer` measured 1,160 bytes over 6,000 writes of 25 ms chunks.

## Recommended integration recipe
Decision: **vendor** `sendspin-kmp` as a Gradle module (android-only consumption), pinned to commit `21a0900`. Deciding reason: the only published coordinate is GitHub Packages (PAT with `read:packages` on every build, CI included) and the newest tag (0.2.0) lacks volume/mute and `SPEC_1_0_RC2` that current MA servers need.
1. Copy `vendor/sendspin-kmp/` (src, `consumer-rules.pro`) to CasaAmp's `vendor/sendspin-kmp/`; drop `api/`, `consumer-check/`, tests; keep Apache-2.0 LICENSE and a NOTICE with source URL and SHA.
2. `settings.gradle.kts`: `include(":sendspin-kmp")`; `version` set in the module's build file.
3. Catalog: add kotlinx-atomicfu 0.33.0, ktor-serialization-kotlinx-json (as `ktor-client-json`), kermit 2.1.0, cryptography-core + provider-jdk 0.6.0, bcprov-jdk18on 1.85.2, concentus 1.0.2. CasaAmp already had the plugins, ktor-client-core/-websockets, coroutines and android compileSdk/minSdk(28). All resolve from Maven Central.
4. Module build: delete `abiValidation()`, `maven-publish`/`publishing`, iOS targets + `iosMain`, `withHostTestBuilder` + test deps.
5. `android-app`: `implementation(project(":sendspin-kmp"))` + `io.ktor:ktor-client-okhttp:3.5.2` (already there). Not `core`.
6. Once MA is authenticated and `server/info` known: `wire = sendspinWireFor(schema, version)` (port the function); `Endpoint.WebSocket("ws(s)://host:8095/sendspin", wire, authToken = maToken)`; schema < 45 -> `Endpoint.Unsupported`.
7. Deps: `AudioTrackSink(ctx, ElapsedRealtimeClock)`, `AndroidDecoderFactory()`, `SharedPreferencesSendspinKeyStore(ctx)`, `connectivityOnline(ctx, scope)`, `sendspinAudioDispatcher()`, `HttpClient(OkHttp)` without pingInterval, `DeviceInfo(productName = "Mobile Application", manufacturer = "CasaAmp", softwareVersion = <app version>)` (the server gives a Sendspin client its own player and queue only when the product name is one of its known app names: ma-server `providers/sendspin/player.py`), `clock = ElapsedRealtimeClock`, `approvePairing = { t -> maApi.call("sendspin/pair_web_player", mapOf("pairing_token" to t)) /* throw on error_code */ }`.
8. `val cfg = MutableStateFlow<LocalPlayerConfig?>(LocalPlayerConfig(endpoint, <device name>, listOf(AudioCodec.FLAC), bitDepth = if (SDK_INT >= 31) 24 else 16, bufferSeconds = 10, userDelayMs = 0, volume = <app's VolumeControl>))`; `val player = SendspinPlayer(cfg, deps, appScope)` in a process-scoped holder. Keep the same Endpoint instance; `cfg.value = null` stops.
9. Observe `player.state` and `player.events`: FocusLost/Starved/SinkFailed -> MA pause; FocusRegained -> resume; ServerRefreshNeeded -> refetch `players/all`; StreamStartedWhileHeld -> MA pause. "This device" = `players/all` entry with `player_id == (state as Connected).playerId`. Call `checkConnection()` on foreground/network change.
10. Badge: wrap `AndroidDecoderFactory` (configure => codec/rate/depth) and `AudioTrackSink.open` into a `StateFlow<StreamQuality?>`, or read MA queue item streamdetails/output_format.
11. Manifest: INTERNET, ACCESS_NETWORK_STATE (merged), FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, WAKE_LOCK (if WifiLock), `<service foregroundServiceType="mediaPlayback">`, leanback launcher + `uses-feature android.software.leanback required=false` and touchscreen not required. Write your own MediaSession (media3 or compat) mapping media keys to MA commands; the official service is too Koin/Auto-tangled to lift.
