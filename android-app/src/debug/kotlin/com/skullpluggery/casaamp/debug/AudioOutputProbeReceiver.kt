package com.skullpluggery.casaamp.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

// adb shell am broadcast -n com.skullpluggery.casaamp.dev/com.skullpluggery.casaamp.debug.AudioOutputProbeReceiver --es mode report (docs/dev-server.md)
class AudioOutputProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
        when (val mode = intent.getStringExtra("mode")) {
            "report" -> {
                val pending = goAsync()
                thread(name = "AudioProbeReport") {
                    try {
                        reportAudioOutputs(audioManager)
                    } catch (e: Exception) {
                        probeLog("REPORT failed ${e.javaClass.name}: ${e.message}")
                    } finally {
                        pending.finish()
                    }
                }
            }
            "play" -> {
                if (!playing.compareAndSet(false, true)) {
                    probeLog("PLAY already running")
                    return
                }
                val only = intent.getIntExtra("only", 0)
                thread(name = "AudioProbePlay") {
                    try {
                        runPlayProbe(audioManager, only)
                    } finally {
                        playing.set(false)
                    }
                }
            }
            else -> probeLog("unknown mode $mode: use report or play")
        }
    }

    private companion object {
        val playing = AtomicBoolean(false)
    }
}
