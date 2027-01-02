package com.skullpluggery.casaamp.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.SystemVolume
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlin.math.roundToInt

/* Android's own broadcasts, whose names are not in the public API; media3 listens to the first one too. */
private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
private const val MUTE_CHANGED = "android.media.STREAM_MUTE_CHANGED_ACTION"
private const val STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE"
private const val LEVEL = "android.media.EXTRA_VOLUME_STREAM_VALUE"
private const val FULL = 100
private const val LEVEL_BEFORE = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"

/* The first is also sent for a change of the output, with the level as it was. */
internal fun isChangeOfMusic(action: String?, stream: Int, level: Int, before: Int): Boolean =
    stream == AudioManager.STREAM_MUSIC && (action == MUTE_CHANGED || level != before)

/* Each change of this device's own volume for music. None comes where the device leaves its volume to what is behind HDMI. */
fun ownVolumeChanges(context: Context): Flow<Unit> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (isChangeOfMusic(intent.action, intent.getIntExtra(STREAM, -1), intent.getIntExtra(LEVEL, -1), intent.getIntExtra(LEVEL_BEFORE, -1))) trySend(Unit)
        }
    }
    val filter = IntentFilter(VOLUME_CHANGED).apply { addAction(MUTE_CHANGED) }
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    awaitClose { context.unregisterReceiver(receiver) }
}

internal fun systemVolumeOf(index: Int, max: Int, muted: Boolean, fixed: Boolean): SystemVolume = when {
    fixed || max <= 0 -> SystemVolume.FULL
    index <= 0 -> SystemVolume(0, muted = true)
    index >= max -> SystemVolume(FULL, muted)
    else -> SystemVolume((index * FULL.toDouble() / max).roundToInt().coerceIn(1, FULL - 1), muted)
}

/* Over HDMI and Bluetooth the level can be one that what is connected applies itself, while the samples go out as they are.
   Android tells no app which. Below API 33 it does not say where media goes either, so all that is connected counts. */
internal fun turnsDownItself(routes: Collection<OutputRoute?>): Boolean =
    routes.none { it == OutputRoute.HDMI || it == OutputRoute.HDMI_ARC || it == OutputRoute.HDMI_EARC || it == OutputRoute.BLUETOOTH }

/* Android keeps a level for each output, and tells of no change when music goes to another one. */
fun systemVolume(context: Context, output: Flow<OutputFormat?>): Flow<SystemVolume> {
    val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    val routes = output.map { now -> now?.device?.let { listOf(it.route) } ?: audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { routeOf(it.type) } }
    return combine(routes, ownVolumeChanges(context).onStart { emit(Unit) }) { to, _ ->
        if (turnsDownItself(to)) {
            systemVolumeOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC), audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), audio.isStreamMute(AudioManager.STREAM_MUSIC), audio.isVolumeFixed)
        } else {
            SystemVolume.FULL
        }
    }.distinctUntilChanged()
}
