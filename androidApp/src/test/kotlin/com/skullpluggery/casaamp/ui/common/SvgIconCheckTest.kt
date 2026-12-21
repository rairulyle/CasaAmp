package com.skullpluggery.casaamp.ui.common

import org.junit.Assume.assumeTrue
import org.kxml2.io.KXmlParser
import java.io.File
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val XLINK = "http://www.w3.org/1999/xlink"

private fun png(width: Int, height: Int): ByteArray {
    fun int(value: Int) = byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
    val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    return signature + int(13) + "IHDR".encodeToByteArray() + int(width) + int(height) + byteArrayOf(1, 0, 0, 0, 0)
}

private fun embedded(width: Int, height: Int) = "data:image/png;base64," + Base64.getEncoder().encodeToString(png(width, height))

private fun svg(body: String, head: String = "") =
    """$head<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="$XLINK" viewBox="0 0 24 24">$body</svg>"""

private fun accepted(text: String) = isAcceptableSvgIcon(text.encodeToByteArray(), KXmlParser())

private fun accepted(bytes: ByteArray) = isAcceptableSvgIcon(bytes, KXmlParser())

/* KXmlParser from kxml2 2.3.0, the parser Android's own XmlPull parser is derived from, stands in for the device's
   android.util.Xml.newPullParser() that AndroidSVG 1.4 uses. */
class SvgIconCheckTest {
    @Test fun aPlainVectorIconIsAccepted() {
        assertTrue(accepted(svg("""<defs><linearGradient id="g"/></defs><path fill="url(#g)" d="M3 5h7l2 2h9v12H3z"/>""")))
    }

    @Test fun aBareSvg11DoctypeIsAccepted() {
        val head = """<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd">"""
        assertTrue(accepted(svg("""<path d="M0 0h1v1z"/>""", head)))
    }

    @Test fun aSmallEmbeddedPngIsAccepted() {
        assertTrue(accepted(svg("""<image width="24" height="24" xlink:href="${embedded(512, 512)}"/>""")))
        assertTrue(accepted(svg("""<image width="24" height="24" href="${embedded(MAX_EMBEDDED_PNG_SIDE, 16)}"/>""")))
    }

    @Test fun inkscapeAndRdfMetadataAreAccepted() {
        val body = """<metadata><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description/></rdf:RDF></metadata>""" +
            """<sodipodi:namedview xmlns:sodipodi="http://sodipodi.sourceforge.net/DTD/sodipodi-0.dtd" pagecolor="#ffffff"/><path d="M0 0h1v1z"/>"""
        assertTrue(accepted(svg(body)))
    }

    @Test fun bypassASecondHrefUnderAnotherPrefixBoundToXlinkIsRefused() {
        val body = """<image width="24" height="24" href="${embedded(16, 16)}" q:href="${embedded(12_000, 12_000)}" xmlns:q="$XLINK"/>"""
        assertFalse(accepted(svg(body)))
    }

    @Test fun bypassAGreaterThanInsideAQuotedValueIsRefused() {
        val body = """<image width="24" height="24" href="${embedded(16, 16)}" x=">" xlink:href="${embedded(12_000, 12_000)}"/>"""
        assertFalse(accepted(svg(body)))
    }

    @Test fun bypassCharacterReferencesInsideTheEmbeddedBase64AreMeasuredAsExpanded() {
        val huge = embedded(16_384, 65_536)
        val hidden = huge.substring(0, 40) + huge.substring(40).map { "&#${it.code};" }.joinToString("")
        assertFalse(accepted(svg("""<image width="24" height="24" href="$hidden"/>""")))
        val small = embedded(16, 16)
        val spelled = small.substring(0, 40) + small.substring(40).map { "&#${it.code};" }.joinToString("")
        assertTrue(accepted(svg("""<image width="24" height="24" href="$spelled"/>""")))
    }

    @Test fun bypassADeclaredUtf16EncodingIsRefused() {
        val declared = """<?xml version="1.0" encoding="UTF-16BE"?>"""
        val hidden = svg("""<image width="24" height="24" href="${embedded(12_000, 12_000)}"/>""")
        assertFalse(accepted(declared.encodeToByteArray() + hidden.toByteArray(Charsets.UTF_16BE)))
        assertFalse(accepted(declared + hidden))
        assertFalse(accepted(svg("""<path d="M0 0h1v1z"/>""", """<?xml version="1.0" encoding="ISO-8859-1"?>""")))
        assertFalse(accepted(svg("""<path d="M0 0h1v1z"/>""").toByteArray(Charsets.UTF_16)))
    }

    @Test fun bypassNestedUseIsRefused() {
        val levels = (1..10).joinToString("") { level -> """<g id="l$level">${(1..10).joinToString("") { """<use href="#l${level - 1}"/>""" }}</g>""" }
        assertFalse(accepted(svg("""<defs><path id="l0" d="M0 0h1v1z"/>$levels</defs>""")))
        assertFalse(accepted(svg("""<use xlink:href="#a"/>""")))
    }

    @Test fun aNulByteIsRefused() {
        assertFalse(accepted(svg("<path d=\"M0 0h1v1z\"/>\u0000")))
    }

    @Test fun declarationsEntitiesAndInstructionsAreRefused() {
        assertFalse(accepted(svg("<text>&a;</text>", """<!DOCTYPE svg [<!ENTITY a "aaaa">]>""")))
        assertFalse(accepted(svg("<path/>", """<!DOCTYPE svg SYSTEM "https://elsewhere.example.com/a.dtd">""")))
        assertFalse(accepted(svg("<text>&nbsp;</text>")))
        assertFalse(accepted(svg("<path/>", """<?xml-stylesheet href="https://elsewhere.example.com/a.css"?>""")))
        assertTrue(accepted(svg("<text>&amp;&lt;&#65;&#x42;</text>")))
    }

    @Test fun activeAndForeignContentIsRefused() {
        listOf(
            "<script>alert(1)</script>",
            """<foreignObject width="1" height="1"/>""",
            """<set attributeName="fill" to="red"/>""",
            """<animate attributeName="x" to="1"/>""",
            """<animateTransform attributeName="transform" type="rotate"/>""",
            """<path onload="x()" d="M0 0h1v1z"/>""",
            """<svg:script xmlns:svg="http://www.w3.org/2000/svg"/>""",
        ).forEach { body -> assertFalse(accepted(svg(body)), body) }
    }

    @Test fun referencesOutsideTheDocumentAreRefused() {
        listOf(
            """<a href="https://elsewhere.example.com/"><path d="M0 0h1v1z"/></a>""",
            """<path fill="url(https://elsewhere.example.com/p.svg#g)" d="M0 0h1v1z"/>""",
            """<path style="fill:url(other.svg#g)" d="M0 0h1v1z"/>""",
            """<path style="fill:u\rl(other.svg)" d="M0 0h1v1z"/>""",
            """<image width="1" height="1" href="https://elsewhere.example.com/a.png"/>""",
            """<image width="1" height="1" href="data:image/jpeg;base64,/9j/4AAQ"/>""",
            """<image width="1" height="1" href="data:image/png;base64,iVBO*w0K"/>""",
            """<style>@import url(https://elsewhere.example.com/a.css);</style>""",
            """<style><![CDATA[path { fill: url(other.svg#g) }]]></style>""",
        ).forEach { body -> assertFalse(accepted(svg(body)), body) }
        assertTrue(accepted(svg("""<style>.a { fill: #fff }</style><path class="a" d="M0 0h1v1z"/>""")))
    }

    @Test fun tooManyElementsTooDeepOrTooManyPixelsAreRefused() {
        assertFalse(accepted(svg("<path/>".repeat(MAX_SVG_ELEMENTS))))
        assertTrue(accepted(svg("<path/>".repeat(MAX_SVG_ELEMENTS - 1))))
        assertFalse(accepted(svg("<g>".repeat(MAX_SVG_DEPTH) + "</g>".repeat(MAX_SVG_DEPTH))))
        val half = """<image width="1" height="1" href="${embedded(1_000, 600)}"/>"""
        assertTrue(accepted(svg(half)))
        assertFalse(accepted(svg(half + half)))
    }

    @Test fun malformedDocumentsAreRefused() {
        assertFalse(accepted("<svg"))
        assertFalse(accepted(""))
    }

    /* Opt-in, local: runs only where the reference clone exists, and reads the icons in place. */
    @Test fun theServersOwnIconsPass() {
        val providers = File("D:/git/reference/ma-server/music_assistant")
        assumeTrue(providers.isDirectory)
        val icons = providers.walkTopDown().filter { it.isFile && it.name.startsWith("icon") && it.extension == "svg" }.toList()
        val refused = icons.filterNot { accepted(it.readBytes()) }
        println("SvgIconCheck corpus: ${icons.size - refused.size} of ${icons.size} server icons pass")
        refused.forEach { println("  refused: ${it.relativeTo(providers)}") }
        assertEquals(emptyList(), refused.map { it.relativeTo(providers).path })
    }
}
