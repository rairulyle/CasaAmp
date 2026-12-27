package com.skullpluggery.casaamp.playback

import com.russhwolf.settings.Settings
import io.music_assistant.sendspin.api.VolumeControl
import io.music_assistant.sendspin.api.VolumeLevel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val VOLUME_KEY = "speaker_volume"
private const val MUTED_KEY = "speaker_muted"
private const val MAX_LEVEL = 100

class GainVolumeControl(private val settings: Settings) : VolumeControl {
    private val level = MutableStateFlow(
        VolumeLevel(settings.getInt(VOLUME_KEY, MAX_LEVEL).coerceIn(0, MAX_LEVEL), settings.getBoolean(MUTED_KEY, false)),
    )
    private val _gain = MutableStateFlow(level.value.gain())
    val gain: StateFlow<Float> = _gain.asStateFlow()

    override fun levels(): Flow<VolumeLevel> = level.asStateFlow()

    override fun setVolume(volume: Int) {
        val clamped = volume.coerceIn(0, MAX_LEVEL)
        settings.putInt(VOLUME_KEY, clamped)
        publish { it.copy(volume = clamped) }
    }

    override fun setMuted(muted: Boolean) {
        settings.putBoolean(MUTED_KEY, muted)
        publish { it.copy(muted = muted) }
    }

    private fun publish(change: (VolumeLevel) -> VolumeLevel) = synchronized(this) {
        level.value = change(level.value)
        _gain.value = level.value.gain()
    }

    private fun VolumeLevel.gain() = gainFor(volume, muted)
}
