package com.skullpluggery.casaamp.core.providers

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProviderIconsTest {
    @Test fun prefersTheMonochromeShapeThenColoursForADarkScreen() {
        val all = ProviderIconVariant.entries.toSet()
        assertEquals(ProviderIconRef("tidal", ProviderIconVariant.MONOCHROME), preferredIcon("tidal", all))
        assertEquals(ProviderIconVariant.DARK, preferredIcon("tidal", setOf(ProviderIconVariant.DEFAULT, ProviderIconVariant.DARK))?.variant)
        assertEquals(ProviderIconVariant.DEFAULT, preferredIcon("tidal", setOf(ProviderIconVariant.DEFAULT))?.variant)
        assertNull(preferredIcon("tidal", emptySet()))
    }

    @Test fun onlyTheMonochromeShapeIsTinted() {
        assertEquals(listOf(true, false, false), ProviderIconVariant.entries.map { ProviderIconRef("x", it).tinted })
    }

    @Test fun readsTheVariantsByTheirWireNames() {
        assertEquals(ProviderIconVariant.MONOCHROME, ProviderIconVariant.fromWire("monochrome"))
        assertEquals(ProviderIconVariant.DARK, ProviderIconVariant.fromWire("dark"))
        assertEquals(ProviderIconVariant.DEFAULT, ProviderIconVariant.fromWire("default"))
        assertNull(ProviderIconVariant.fromWire("sepia"))
    }

    @Test fun decodesTheDataUriTheServerAnswers() {
        val svg = parseIconDataUri("data:image/svg+xml;base64,PHN2Zy8+")!!
        assertEquals("image/svg+xml", svg.mimeType)
        assertEquals("<svg/>", svg.bytes.decodeToString())
        val png = parseIconDataUri("data:image/png;base64,iVBORw0K")!!
        assertEquals("image/png", png.mimeType)
        assertContentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A), png.bytes)
    }

    @Test fun anythingElseIsNoImage() {
        assertNull(parseIconDataUri(""))
        assertNull(parseIconDataUri("<svg/>"))
        assertNull(parseIconDataUri("data:image/png;base64,"))
        assertNull(parseIconDataUri("data:image/png;base64,***"))
        assertNull(parseIconDataUri("data:image/png,abc"))
    }
}
