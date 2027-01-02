package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.android.flacInputSize
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioFormatSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FlacInputSizeTest {
    private fun header(block: Int) = "fLaC".encodeToByteArray() + ByteArray(6) + byteArrayOf((block shr 8).toByte(), block.toByte()) + ByteArray(30)

    private fun size(rate: Int, header: ByteArray?) = flacInputSize(AudioFormatSpec(AudioCodec.FLAC, 2, rate, 24), header)

    @Test
    fun theUsualBlocksKeepTheUsualSize() {
        listOf(null, ByteArray(0), ByteArray(42), header(4_096), header(4_608)).forEach { assertEquals(32_768, size(48_000, it)) }
    }

    @Test
    fun aHighRatesBlockFitsUncompressed() {
        assertTrue(size(192_000, header(18_432)) > 18_432 * 6)
    }
}
