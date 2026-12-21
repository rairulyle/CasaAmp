package com.skullpluggery.casaamp.core.providers

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun png(width: Int, height: Int): ByteArray {
    fun int(value: Int) = byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
    val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    return signature + int(13) + "IHDR".encodeToByteArray() + int(width) + int(height) + byteArrayOf(8, 6, 0, 0, 0)
}

private fun uri(mime: String, bytes: ByteArray) = "data:$mime;base64,${Base64.encode(bytes)}"


class ProviderIconsTest {
    @Test fun prefersTheMonochromeShapeThenColoursForADarkScreen() {
        val all = ProviderIconVariant.entries.toSet()
        assertEquals(ProviderIconRef("srv", "tidal", ProviderIconVariant.MONOCHROME), preferredIcon("srv", "tidal", all))
        assertEquals(ProviderIconVariant.DARK, preferredIcon("", "tidal", setOf(ProviderIconVariant.DEFAULT, ProviderIconVariant.DARK))?.variant)
        assertEquals(ProviderIconVariant.DEFAULT, preferredIcon("", "tidal", setOf(ProviderIconVariant.DEFAULT))?.variant)
        assertNull(preferredIcon("", "tidal", emptySet()))
    }

    @Test fun onlyTheMonochromeShapeIsTinted() {
        assertEquals(listOf(true, false, false), ProviderIconVariant.entries.map { ProviderIconRef("", "x", it).tinted })
    }

    @Test fun readsTheVariantsByTheirWireNames() {
        assertEquals(ProviderIconVariant.MONOCHROME, ProviderIconVariant.fromWire("monochrome"))
        assertEquals(ProviderIconVariant.DARK, ProviderIconVariant.fromWire("dark"))
        assertEquals(ProviderIconVariant.DEFAULT, ProviderIconVariant.fromWire("default"))
        assertNull(ProviderIconVariant.fromWire("sepia"))
    }

    @Test fun decodesTheDataUriTheServerAnswers() {
        val svg = assertNotNull(parseIconDataUri("data:image/svg+xml;base64,PHN2Zy8+"))
        assertEquals(SVG_MIME, svg.mimeType)
        assertEquals("<svg/>", svg.bytes.decodeToString())
        val png = assertNotNull(parseIconDataUri(uri(PNG_MIME, png(48, 48))))
        assertEquals(PNG_MIME, png.mimeType)
    }

    @Test fun anythingElseIsNoImage() {
        assertNull(parseIconDataUri(""))
        assertNull(parseIconDataUri("<svg/>"))
        assertNull(parseIconDataUri("data:image/png;base64,"))
        assertNull(parseIconDataUri("data:image/png;base64,***"))
        assertNull(parseIconDataUri("data:image/png,abc"))
    }

    @Test fun onlySvgAndPngAreAccepted() {
        listOf("image/jpeg", "image/gif", "image/webp", "text/html", "application/xml").forEach { mime ->
            assertNull(parseIconDataUri(uri(mime, png(48, 48))), mime)
        }
        assertNull(parseIconDataUri(uri(PNG_MIME, "<svg/>".encodeToByteArray())))
    }

    @Test fun aReplyLongerThanTheBoundIsRefusedBeforeDecoding() {
        val prefix = "data:image/svg+xml;base64,"
        assertNull(parseIconDataUri(prefix + "A".repeat(MAX_ICON_URI_CHARS)))
        assertTrue(MAX_ICON_URI_CHARS >= prefix.length + Base64.encode(ByteArray(MAX_ICON_BYTES)).length)
    }

    @Test fun decodedBytesOverTheBoundAreRefused() {
        val padding = " ".repeat(MAX_ICON_BYTES)
        assertNull(parseIconDataUri(uri(SVG_MIME, "<svg>$padding</svg>".encodeToByteArray())))
        assertNotNull(parseIconDataUri(uri(SVG_MIME, "<svg>${padding.drop(16)}</svg>".encodeToByteArray())))
    }

    @Test fun anSvgIsPassedOnAsSentForTheClientToJudge() {
        val text = """<svg xmlns="http://www.w3.org/2000/svg"><use href="#a"/></svg>"""
        assertEquals(text, parseIconDataUri(uri(SVG_MIME, text.encodeToByteArray()))?.bytes?.decodeToString())
    }

    @Test fun aPngNeedsItsSignature() {
        assertNull(parseIconDataUri(uri(PNG_MIME, ByteArray(64) { 7 })))
    }
}
