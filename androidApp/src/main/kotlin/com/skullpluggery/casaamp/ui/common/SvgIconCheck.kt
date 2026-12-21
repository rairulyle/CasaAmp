package com.skullpluggery.casaamp.ui.common

import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.util.Base64

private const val SVG_NAMESPACE = "http://www.w3.org/2000/svg"
private const val EMBEDDED_PNG = "data:image/png;base64,"
private const val FEATURE_DOCDECL = "http://xmlpull.org/v1/doc/features.html#process-docdecl"
private const val FEATURE_NAMESPACES = "http://xmlpull.org/v1/doc/features.html#process-namespaces"

/*
 * Bounds for a provider's svg icon. The server's 245 svg icons have at most 190 elements, are at most 7 elements
 * deep, and embed at most 262,144 png pixels (one 512 x 512 image); these leave room for a custom provider while
 * keeping the work and memory of one icon small. AndroidSVG decodes an embedded png at full size, so 1024 a side and
 * a million pixels in all keep that at about 4 MB.
 */
internal const val MAX_SVG_ELEMENTS = 2_000
internal const val MAX_SVG_DEPTH = 32
internal const val MAX_EMBEDDED_PNG_SIDE = 1_024
internal const val MAX_EMBEDDED_PIXELS = 1_024 * 1_024

private val predefinedEntities = setOf("amp", "lt", "gt", "quot", "apos")
private val refusedElements = setOf("script", "foreignobject", "use", "set")
private val bareSvg11Doctype =
    Regex("""\s*svg\s+PUBLIC\s+"-//W3C//DTD SVG 1\.1//EN"\s+"http://www\.w3\.org/Graphics/SVG/1\.1/DTD/svg11\.dtd"\s*""")
private val outsideUrl = Regex("""url\(\s*['"]?\s*[^#'"\s)]""", RegexOption.IGNORE_CASE)
private val base64Text = Regex("""[A-Za-z0-9+/=\s]*""")
private val pngSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
private val utf16Marks = listOf(byteArrayOf(0xFE.toByte(), 0xFF.toByte()), byteArrayOf(0xFF.toByte(), 0xFE.toByte()))

private class Refused : Exception()

/*
 * Whether AndroidSVG may be given this svg. It is read with the same kind of parser AndroidSVG uses (an XmlPull
 * parser, DOCTYPE processing off, namespaces on, the encoding found from the document) and judged on what that
 * parser reports, attribute values as it expands them, so nothing is read one way here and another way there.
 * Elements outside the svg namespace are allowed (Inkscape's and RDF metadata in a third of the server's icons):
 * AndroidSVG skips them, and their attributes and children are checked like any other.
 */
fun isAcceptableSvgIcon(bytes: ByteArray, parser: XmlPullParser): Boolean {
    if (bytes.any { it == 0.toByte() } || utf16Marks.any { bytes.startsWith(it) }) return false
    return try {
        if (parser.getFeature(FEATURE_DOCDECL)) parser.setFeature(FEATURE_DOCDECL, false)
        parser.setFeature(FEATURE_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(bytes), null)
        SvgWalk(parser).run()
        true
    } catch (_: Refused) {
        false
    } catch (_: Exception) {
        false
    }
}

private class SvgWalk(private val parser: XmlPullParser) {
    private var elements = 0
    private var pixels = 0L
    private var styleDepth = -1

    fun run() {
        var token = parser.nextToken()
        while (token != XmlPullParser.END_DOCUMENT) {
            parser.inputEncoding?.let { if (!it.equals("UTF-8", ignoreCase = true)) refuse() }
            when (token) {
                XmlPullParser.DOCDECL -> if (!bareSvg11Doctype.matches(parser.text.orEmpty())) refuse()
                XmlPullParser.ENTITY_REF -> parser.name.let { if (it !in predefinedEntities && !it.startsWith("#")) refuse() }
                XmlPullParser.PROCESSING_INSTRUCTION -> if (!isXmlDeclaration(parser.text.orEmpty())) refuse()
                XmlPullParser.START_TAG -> startTag()
                XmlPullParser.END_TAG -> if (parser.depth == styleDepth) styleDepth = -1
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (styleDepth >= 0) checkStyleSheet(parser.text.orEmpty())
            }
            token = parser.nextToken()
        }
        if (elements == 0) refuse()
    }

    private fun isXmlDeclaration(text: String) = text.startsWith("xml ") && elements == 0

    private fun startTag() {
        if (++elements > MAX_SVG_ELEMENTS || parser.depth > MAX_SVG_DEPTH) refuse()
        val inSvg = parser.namespace.isNullOrEmpty() || parser.namespace == SVG_NAMESPACE
        val name = parser.name.lowercase()
        if (inSvg && (name in refusedElements || name.startsWith("animate"))) refuse()
        if (inSvg && name == "style") styleDepth = parser.depth
        val isImage = inSvg && name == "image"
        (0 until parser.attributeCount).forEach { index ->
            val local = parser.getAttributeName(index)
            val value = parser.getAttributeValue(index).orEmpty()
            if (local.startsWith("on", ignoreCase = true)) refuse()
            if (outsideUrl.containsMatchIn(value)) refuse()
            if (local == "style" && value.contains('\\')) refuse()
            if (local == "href") {
                if (isImage) pixels += embeddedPngPixels(value) else if (!value.trim().startsWith("#")) refuse()
                if (pixels > MAX_EMBEDDED_PIXELS) refuse()
            }
        }
    }

    private fun checkStyleSheet(css: String) {
        if (css.contains("@import", ignoreCase = true) || css.contains('\\') || outsideUrl.containsMatchIn(css)) refuse()
    }

    private fun embeddedPngPixels(href: String): Long {
        if (!href.startsWith(EMBEDDED_PNG)) refuse()
        val text = href.substring(EMBEDDED_PNG.length)
        if (!base64Text.matches(text)) refuse()
        val bytes = runCatching { Base64.getMimeDecoder().decode(text) }.getOrNull() ?: refuse()
        if (bytes.size < 24 || !bytes.startsWith(pngSignature)) refuse()
        val width = bytes.int(16)
        val height = bytes.int(20)
        if (width !in 1..MAX_EMBEDDED_PNG_SIDE || height !in 1..MAX_EMBEDDED_PNG_SIDE) refuse()
        return width.toLong() * height
    }

    private fun refuse(): Nothing = throw Refused()
}

private fun ByteArray.startsWith(prefix: ByteArray) = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

private fun ByteArray.int(at: Int) = (0 until 4).fold(0) { value, i -> (value shl 8) or (this[at + i].toInt() and 0xFF) }
