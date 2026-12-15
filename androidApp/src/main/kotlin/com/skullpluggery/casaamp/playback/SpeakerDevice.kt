package com.skullpluggery.casaamp.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.provider.Settings.Global
import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.api.MaClient
import io.ktor.client.HttpClient
import io.music_assistant.sendspin.SendspinPlayer
import io.music_assistant.sendspin.android.AudioTrackSink
import io.music_assistant.sendspin.android.ElapsedRealtimeClock
import io.music_assistant.sendspin.android.SharedPreferencesSendspinKeyStore
import io.music_assistant.sendspin.android.connectivityOnline
import io.music_assistant.sendspin.android.sendspinAudioDispatcher
import io.music_assistant.sendspin.api.DeviceInfo
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.SendspinDeps
import io.music_assistant.sendspin.api.SendspinPlayer as SendspinPlayerApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val NAME_KEY = "speaker_name"
private const val DEFAULT_OUTPUT_RATE = 48000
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

fun outputMaxSampleRate(context: Context): Int {
    val audio = context.getSystemService(AudioManager::class.java)
    val routed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        audio.getAudioDevicesForAttributes(media).flatMap { it.sampleRates.toList() }.maxOrNull()
    } else {
        null
    }
    return routed ?: audio.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: DEFAULT_OUTPUT_RATE
}

fun sendspinPlayerFactory(
    context: Context,
    client: MaClient,
    httpClient: HttpClient,
    volume: GainVolumeControl,
    probe: QualityProbe,
): (StateFlow<LocalPlayerConfig?>, CoroutineScope) -> SendspinPlayerApi = { config, scope ->
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    SendspinPlayer(
        config = config,
        deps = SendspinDeps(
            sink = GainSink(AudioTrackSink(context, ElapsedRealtimeClock), volume.gain),
            decoders = probe,
            keyStore = SharedPreferencesSendspinKeyStore(context),
            httpClient = httpClient,
            online = connectivityOnline(context, scope),
            approvePairing = { token -> client.call(PAIR_COMMAND, buildJsonObject { put("pairing_token", token) }) },
            audioDispatcher = sendspinAudioDispatcher(),
            deviceInfo = DeviceInfo(productName = PRODUCT_NAME, manufacturer = MANUFACTURER, softwareVersion = version),
            clock = ElapsedRealtimeClock,
        ),
        scope = scope,
    )
}
