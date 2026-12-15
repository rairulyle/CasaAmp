package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioDecoder
import io.music_assistant.sendspin.api.AudioFormatSpec
import io.music_assistant.sendspin.api.DecoderFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class StreamQuality(val codec: String, val sampleRate: Int, val bitDepth: Int)

class QualityProbe(private val delegate: DecoderFactory) : DecoderFactory {
    private val _quality = MutableStateFlow<StreamQuality?>(null)
    val quality: StateFlow<StreamQuality?> = _quality.asStateFlow()

    override fun supports(codec: AudioCodec): Boolean = delegate.supports(codec)

    override fun create(codec: AudioCodec): AudioDecoder = Probed(delegate.create(codec))

    fun clear() {
        _quality.value = null
    }

    private inner class Probed(private val decoder: AudioDecoder) : AudioDecoder by decoder {
        override fun configure(format: AudioFormatSpec, codecHeader: ByteArray?) {
            decoder.configure(format, codecHeader)
            _quality.value = StreamQuality(format.codec.name, format.sampleRate, decoder.outputBitDepth)
        }
    }
}
