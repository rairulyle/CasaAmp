package com.skullpluggery.casaamp.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/* Android's own broadcasts, whose names are not in the public API; media3 listens to the first one too. */
private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
private const val MUTE_CHANGED = "android.media.STREAM_MUTE_CHANGED_ACTION"
private const val STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE"
private const val LEVEL = "android.media.EXTRA_VOLUME_STREAM_VALUE"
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
