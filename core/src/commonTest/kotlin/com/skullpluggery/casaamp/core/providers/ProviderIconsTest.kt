package com.skullpluggery.casaamp.core.providers

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun png(width: Int, height: Int): ByteArray {
    fun int(value: Int) = byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
    val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    return signature + int(13) + "IHDR".encodeToByteArray() + int(width) + int(height) + byteArrayOf(8, 6, 0, 0, 0)
}

private fun uri(mime: String, bytes: ByteArray) = "data:$mime;base64,${Base64.encode(bytes)}"

private fun svgUri(body: String) = uri(SVG_MIME, """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">$body</svg>""".encodeToByteArray())

private fun embedded(width: Int, height: Int) = "data:image/png;base64,${Base64.encode(png(width, height))}"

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

    @Test fun aDoctypeWithItsOwnDeclarationsOrAnyEntityIsRefused() {
        assertNull(parseIconDataUri(uri(SVG_MIME, """<!DOCTYPE svg [<!ENTITY a "aaaa">]><svg>&a;</svg>""".encodeToByteArray())))
        assertNull(parseIconDataUri(uri(SVG_MIME, """<!DOCTYPE svg [ ]><svg/>""".encodeToByteArray())))
        assertNull(parseIconDataUri(svgUri("""<!ENTITY b SYSTEM "file:///etc/hosts">""")))
    }

    @Test fun aPlainDoctypeIsDroppedAndTheIconKept() {
        val text = """<?xml version="1.0"?><!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd"><svg/>"""
        val icon = assertNotNull(parseIconDataUri(uri(SVG_MIME, text.encodeToByteArray())))
        assertFalse(icon.bytes.decodeToString().contains("DOCTYPE"))
    }

    @Test fun scriptsForeignContentAndOutsideStylesheetsAreRefused() {
        assertNull(parseIconDataUri(svgUri("""<script>alert(1)</script>""")))
        assertNull(parseIconDataUri(svgUri("""<foreignObject width="1" height="1"><p>x</p></foreignObject>""")))
        assertNull(parseIconDataUri(uri(SVG_MIME, """<?xml-stylesheet href="https://elsewhere.example.com/a.css"?><svg/>""".encodeToByteArray())))
        assertNull(parseIconDataUri(svgUri("""<style>@import url(https://elsewhere.example.com/a.css);</style>""")))
    }

    @Test fun referencesOutsideTheDocumentAreRefused() {
        assertNull(parseIconDataUri(svgUri("""<use href="https://elsewhere.example.com/a.svg#x"/>""")))
        assertNull(parseIconDataUri(svgUri("""<use xlink:href="other.svg#x"/>""")))
        assertNull(parseIconDataUri(svgUri("""<a href="https://elsewhere.example.com/"><path d="M0 0h1v1z"/></a>""")))
        assertNull(parseIconDataUri(svgUri("""<path fill="url(https://elsewhere.example.com/p.svg#g)" d="M0 0h1v1z"/>""")))
    }

    @Test fun referencesWithinTheDocumentAreKept() {
        assertNotNull(parseIconDataUri(svgUri("""<defs><linearGradient id="g"/></defs><path fill="url(#g)" d="M0 0h1v1z"/><use href="#g"/><use xlink:href='#g'/>""")))
    }

    @Test fun anImageIsKeptOnlyWhenItEmbedsAPngOfBoundedSize() {
        assertNotNull(parseIconDataUri(svgUri("""<image width="24" height="24" href="${embedded(512, 512)}"/>""")))
        assertNotNull(parseIconDataUri(svgUri("""<image width="24" height="24" xlink:href="${embedded(MAX_EMBEDDED_PNG_SIDE, 16)}"/>""")))
        assertNull(parseIconDataUri(svgUri("""<image width="24" height="24" href="${embedded(MAX_EMBEDDED_PNG_SIDE + 1, 16)}"/>""")))
        assertNull(parseIconDataUri(svgUri("""<image width="24" height="24" href="${embedded(16, 40_000)}"/>""")))
        assertNull(parseIconDataUri(svgUri("""<image width="24" height="24" href="https://elsewhere.example.com/a.png"/>""")))
        assertNull(parseIconDataUri(svgUri("""<image width="24" height="24" href="data:image/jpeg;base64,/9j/4AAQ"/>""")))
        assertNull(parseIconDataUri(svgUri("""<image width="24" height="24"/>""")))
    }

    @Test fun aPngNeedsItsSignature() {
        assertNull(parseIconDataUri(uri(PNG_MIME, ByteArray(64) { 7 })))
    }
}
