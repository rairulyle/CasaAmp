package com.skullpluggery.casaamp.ui.common

import org.junit.Assume.assumeTrue
import org.kxml2.io.KXmlParser
import java.io.File
import java.util.Base64
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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

private const val MA_SERVER_CLONE = "CASAAMP_MA_SERVER_CLONE"

private fun serverSources(variable: (String) -> String? = System::getenv): File? =
    variable(MA_SERVER_CLONE)?.let { clone -> File(clone, "music_assistant").takeIf { it.isDirectory } }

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

    @Test(timeout = 2_000)
    fun attackATinyPatternTileIsRefused() {
        val body = """<defs><pattern id="p" patternUnits="userSpaceOnUse" width="1e-7" height="1e-7"><rect width="1" height="1"/></pattern></defs>""" +
            """<rect x="10" y="10" width="4" height="4" fill="url(#p)"/>"""
        assertFalse(accepted(svg(body)))
    }

    @Test(timeout = 2_000)
    fun attackMarkerChainsAreRefused() {
        val markers = (1..40).joinToString("") { """<marker id="m$it"><path d="M0 0h1v1z" marker-start="url(#m${it + 1})"/></marker>""" }
        assertFalse(accepted(svg("""<defs>$markers</defs><path d="M0 0h1" marker-start="url(#m1)"/>""")))
    }

    @Test(timeout = 2_000)
    fun attackMaskChainsAreRefused() {
        val chain = (1..40).joinToString("") { """<mask id="k$it"><rect width="1" height="1" mask="url(#k${it + 1})"/><rect width="1" height="1" mask="url(#k${it + 1})"/></mask>""" }
        assertFalse(accepted(svg("""<defs>$chain</defs><rect width="24" height="24" mask="url(#k1)"/>""")))
        assertFalse(accepted(svg("""<mask id="a"><mask id="b"/></mask>""")))
        assertFalse(accepted(svg("""<mask id="a" mask="url(#b)"/><mask id="b"/>""")))
        assertFalse(accepted(svg("""<mask id="a"><rect style="mask:url(#b)"/></mask>""")))
        assertFalse(accepted(svg("""<clipPath id="a"><rect clip-path="url(#b)"/></clipPath>""")))
        assertFalse(accepted(svg("""<style>.c { mask: url(#b) }</style><mask id="a"><rect class="c"/></mask>""")))
        assertTrue(accepted(svg("""<mask id="a"><rect width="24" height="24" fill="#fff"/></mask><rect width="24" height="24" mask="url(#a)"/>""")))
    }

    @Test(timeout = 2_000)
    fun attackDescendantSelectorsInAStyleSheetAreRefused() {
        assertFalse(accepted(svg("""<style>.no ${"g ".repeat(15)}{ fill: #fff }</style>""")))
        listOf(".a > .b", ".a + .b", ".a ~ .b", "g g", ".a:not(.b)", "[fill]").forEach { selector ->
            assertFalse(accepted(svg("""<style>$selector { fill: #fff }</style>""")), selector)
        }
        assertTrue(accepted(svg("""<style>.a, path.b, #c { fill: #fff } .d { stroke: #000 }</style>""")))
    }

    @Test(timeout = 2_000)
    fun attackAStyleSheetSplitByACommentOrAnEntityIsRefused() {
        assertFalse(accepted(svg("""<style>@imp<!---->ort url(https://elsewhere.example.com/a.css);</style>""")))
        assertFalse(accepted(svg("""<style>.a { fill: ur&#108;(https://elsewhere.example.com/p.svg#g) }</style>""")))
        assertFalse(accepted(svg("""<style>.a { fill: #fff }<![CDATA[ @import url(https://elsewhere.example.com/a.css); ]]></style>""")))
        assertFalse(accepted(svg("""<style>.a { fill: #fff } /* note */</style>""")))
        assertFalse(accepted(svg("""<style>@media screen { .a { fill: #fff } }</style>""")))
    }

    @Test(timeout = 2_000)
    fun aStyleSheetIsBoundedInLengthAndRules() {
        assertFalse(accepted(svg("<style>${".a { fill: #fff } ".repeat(MAX_STYLE_RULES + 1)}</style>")))
        assertTrue(accepted(svg("<style>${".a{fill:#fff}".repeat(MAX_STYLE_RULES)}</style>")))
        assertFalse(accepted(svg("<style>.a { fill: #fff;${" ".repeat(MAX_STYLE_CHARS)}}</style>")))
    }

    @Test fun styleRulesAndTextAreCappedAcrossTheWholeDocument() {
        val rule = ".a{fill:#fff}"
        val half = "<style>${rule.repeat(MAX_STYLE_RULES / 2)}</style>"
        assertTrue(accepted(svg(half + half)))
        assertFalse(accepted(svg(half + half + "<style>$rule</style>")))
        val text = "<style>.a { fill: #fff;${" ".repeat(MAX_STYLE_CHARS / 2 - 20)}}</style>"
        assertTrue(accepted(svg(text + text)))
        assertFalse(accepted(svg(text + text + "<style>$rule</style>")))
    }

    @Test fun aDashPatternOtherThanNoneIsRefusedWhereverItIsSet() {
        assertTrue(accepted(svg("""<path d="M0 0h9" stroke-dasharray="none" style="stroke-dasharray: none"/><style>.a { stroke-dasharray: none }</style>""")))
        assertFalse(accepted(svg("""<path d="M0 0h9" stroke-dasharray="0.0001"/>""")))
        assertFalse(accepted(svg("""<path d="M0 0h9" style="stroke:#000;stroke-dasharray:1 1"/>""")))
        assertFalse(accepted(svg("""<style>.a { stroke-dasharray: 0.001 }</style>""")))
    }

    @Test fun aMaskOrClipPathHoldsAtMostSixteenElements() {
        fun mask(children: Int) = """<mask id="m">${"""<path d="M0 0h1v1z"/>""".repeat(children)}</mask>"""
        fun clip(children: Int) = """<clipPath id="c"><g>${"""<path d="M0 0h1v1z"/>""".repeat(children - 1)}</g></clipPath>"""
        assertTrue(accepted(svg(mask(MAX_CONTAINER_DESCENDANTS))))
        assertFalse(accepted(svg(mask(MAX_CONTAINER_DESCENDANTS + 1))))
        assertTrue(accepted(svg(clip(MAX_CONTAINER_DESCENDANTS))))
        assertFalse(accepted(svg(clip(MAX_CONTAINER_DESCENDANTS + 1))))
    }

    @Test fun masksAndClipPathsAreReferredToAtMostSixteenTimes() {
        fun users(count: Int) = (1..count).joinToString("") { i ->
            when (i % 3) {
                0 -> """<rect width="1" height="1" mask="url(#m)"/>"""
                1 -> """<rect width="1" height="1" clip-path="url(#c)"/>"""
                else -> """<rect width="1" height="1" style="fill:#fff;mask:url(#m)"/>"""
            }
        }
        val defs = """<mask id="m"><rect width="1" height="1"/></mask><clipPath id="c"><rect width="1" height="1"/></clipPath>"""
        assertTrue(accepted(svg(defs + users(MAX_MASK_AND_CLIP_REFERENCES) + """<rect mask="none" clip-path="none"/>""")))
        assertFalse(accepted(svg(defs + users(MAX_MASK_AND_CLIP_REFERENCES + 1))))
        assertFalse(accepted(svg("""<style>.u { clip-path: url(#c) }</style>""")))
    }

    @Test fun aCommentHidingADashPatternInAStyleAttributeIsRefused() {
        assertFalse(accepted(svg("""<path d="M0 0h9" style="stroke:#000;stroke-/**/dasharray:0.01"/>""")))
    }

    @Test fun aCommentHidingAClipPathReferenceInAStyleAttributeIsRefused() {
        val users = (1..MAX_MASK_AND_CLIP_REFERENCES + 1).joinToString("") { """<rect width="1" height="1" style="clip-/**/path:url(#c)"/>""" }
        assertFalse(accepted(svg("""<clipPath id="c"><rect width="1" height="1"/></clipPath>$users""")))
        assertFalse(accepted(svg("""<clipPath id="c"><rect width="1" height="1" style="clip-/**/path:url(#d)"/></clipPath>""")))
    }

    @Test fun eachSelectorInAListCountsAsOneRule() {
        assertTrue(accepted(svg("<style>${List(MAX_STYLE_RULES) { ".a" }.joinToString(",")}{fill:#fff}</style>")))
        assertFalse(accepted(svg("<style>${List(MAX_STYLE_RULES + 1) { ".a" }.joinToString(",")}{fill:#fff}</style>")))
    }

    @Test fun theServersSourcesAreFoundThroughTheEnvironmentVariable() {
        val clone = createTempDirectory("ma-server").toFile()
        try {
            val sources = clone.resolve("music_assistant").apply { mkdir() }
            assertEquals(sources, serverSources { name -> clone.path.takeIf { name == MA_SERVER_CLONE } })
            assertNull(serverSources { null })
            assertNull(serverSources { sources.path })
        } finally {
            clone.deleteRecursively()
        }
    }

    /* Opt-in, local: runs only where the variable names a clone, and reads the icons in place. */
    @Test fun theServersOwnIconsPass() {
        val providers = serverSources()
        assumeTrue("Set $MA_SERVER_CLONE to a clone of github.com/music-assistant/server to check its icons", providers != null)
        requireNotNull(providers)
        val icons = providers.walkTopDown().filter { it.isFile && it.name.startsWith("icon") && it.extension == "svg" }.toList()
        val refused = icons.filterNot { accepted(it.readBytes()) }
        println("SvgIconCheck corpus: ${icons.size - refused.size} of ${icons.size} server icons pass")
        refused.forEach { println("  refused: ${it.relativeTo(providers)}") }
        assertEquals(emptyList(), refused.map { it.relativeTo(providers).path })
    }
}
