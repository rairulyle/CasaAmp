package com.skullpluggery.casaamp.playback

import android.content.Context
import android.os.Build
import android.provider.Settings.Global
import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.api.MaClient
import io.ktor.client.HttpClient
import io.music_assistant.sendspin.SendspinPlayer
import io.music_assistant.sendspin.android.AudioTrackSink
import io.music_assistant.sendspin.android.ElapsedRealtimeClock
import io.music_assistant.sendspin.android.SharedPreferencesSendspinKeyStore
import io.music_assistant.sendspin.android.sendspinAudioDispatcher
import io.music_assistant.sendspin.api.DeviceInfo
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.SendspinDeps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import io.music_assistant.sendspin.api.SendspinPlayer as SendspinPlayerApi

private const val NAME_KEY = "speaker_name"
private const val PAIR_COMMAND = "sendspin/pair_web_player"

/* The server gives a Sendspin client its own player and queue only when the product name is one of
   its known app names; any other name becomes a hidden protocol player. */
private const val PRODUCT_NAME = "Mobile Application"
private const val MANUFACTURER = "CasaAmp"

fun speakerName(context: Context, settings: Settings): String {
    settings.getStringOrNull(NAME_KEY)?.let { return it }
    val name = Global.getString(context.contentResolver, Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: Build.MODEL
    settings.putString(NAME_KEY, name)
    return name
}

fun saveSpeakerName(settings: Settings, name: String) = settings.putString(NAME_KEY, name)

fun sendspinPlayerFactory(
    context: Context,
    client: MaClient,
    httpClient: HttpClient,
    online: StateFlow<Boolean>,
    volume: GainVolumeControl,
    probe: QualityProbe,
    mixer: TrackMixer,
    grouped: StateFlow<Boolean>,
    playsAskedHere: StateFlow<Int>,
    silent: MutableStateFlow<Boolean>,
    reduceTo16Bit: () -> Boolean,
): (StateFlow<LocalPlayerConfig?>, CoroutineScope) -> SendspinPlayerApi = { config, scope ->
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    val output = AudioTrackSink(context, ElapsedRealtimeClock)
    SendspinPlayer(
        config = config,
        deps = SendspinDeps(
            sink = GroupSink(
                delegate = GainSink(MixerSink(output, mixer), volume.gain, reduceTo16Bit),
                resumable = output::resumable,
                grouped = grouped,
                playsAskedHere = playsAskedHere,
                wanted = { config.value != null },
                silent = silent,
            ),
            decoders = probe,
            keyStore = SharedPreferencesSendspinKeyStore(context),
            httpClient = httpClient,
            online = online,
            approvePairing = { token -> client.call(PAIR_COMMAND, buildJsonObject { put("pairing_token", token) }) },
            audioDispatcher = sendspinAudioDispatcher(),
            deviceInfo = DeviceInfo(productName = PRODUCT_NAME, manufacturer = MANUFACTURER, softwareVersion = version),
            clock = ElapsedRealtimeClock,
            alone = grouped.map { !it }.stateIn(scope, SharingStarted.Eagerly, !grouped.value),
        ),
        scope = scope,
    )
}
