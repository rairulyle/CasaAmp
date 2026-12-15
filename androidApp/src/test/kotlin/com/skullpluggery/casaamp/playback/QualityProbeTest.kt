package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioDecoder
import io.music_assistant.sendspin.api.AudioFormatSpec
import io.music_assistant.sendspin.api.DecoderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class FakeDecoder(override val outputCodec: AudioCodec) : AudioDecoder {
    var configured: AudioFormatSpec? = null
    override val outputBitDepth: Int = 16
    override fun configure(format: AudioFormatSpec, codecHeader: ByteArray?) {
        configured = format
    }
    override fun decode(input: ByteArray, offset: Int, length: Int): ByteArray = input.copyOfRange(offset, offset + length)
    override fun reset() = Unit
    override fun release() = Unit
}

internal class FakeDecoders(private val supported: Set<AudioCodec> = setOf(AudioCodec.FLAC, AudioCodec.PCM)) : DecoderFactory {
    val created = mutableListOf<FakeDecoder>()
    override fun supports(codec: AudioCodec): Boolean = codec in supported
    override fun create(codec: AudioCodec): AudioDecoder = FakeDecoder(codec).also { created += it }
}

class QualityProbeTest {
    private val decoders = FakeDecoders()
    private val probe = QualityProbe(decoders)

    @Test
    fun publishesConfiguredFormat() {
        assertNull(probe.quality.value)
        probe.create(AudioCodec.FLAC).configure(AudioFormatSpec(AudioCodec.FLAC, 2, 48000, 24), null)
        assertEquals(StreamQuality("FLAC", 48000, 24), probe.quality.value)
        probe.create(AudioCodec.PCM).configure(AudioFormatSpec(AudioCodec.PCM, 2, 44100, 16), null)
        assertEquals(StreamQuality("PCM", 44100, 16), probe.quality.value)
    }

    @Test
    fun clearResets() {
        probe.create(AudioCodec.FLAC).configure(AudioFormatSpec(AudioCodec.FLAC, 2, 48000, 24), null)
        probe.clear()
        assertNull(probe.quality.value)
    }

    @Test
    fun delegatesSupportsAndCreate() {
        assertTrue(probe.supports(AudioCodec.FLAC))
        assertFalse(probe.supports(AudioCodec.OPUS))
        val decoder = probe.create(AudioCodec.FLAC)
        val format = AudioFormatSpec(AudioCodec.FLAC, 2, 96000, 24)
        decoder.configure(format, null)
        assertEquals(format, decoders.created.single().configured)
        assertEquals(AudioCodec.FLAC, decoder.outputCodec)
        assertEquals(listOf<Byte>(2, 3), decoder.decode(byteArrayOf(1, 2, 3), 1, 2).toList())
    }
}
