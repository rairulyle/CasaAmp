package com.skullpluggery.casaamp.core.providers

import kotlin.io.encoding.Base64

/* The image files a provider can supply (music_assistant_models enums.py, ProviderIconVariant), in the order a
   dark screen prefers them: one shape to tint with the text's colour, then colours made for a dark background,
   then the plain one. */
enum class ProviderIconVariant(val wire: String) {
    MONOCHROME("monochrome"),
    DARK("dark"),
    DEFAULT("default"),
    ;

    companion object {
        fun fromWire(value: String): ProviderIconVariant? = entries.firstOrNull { it.wire == value }
    }
}

/* What to ask `providers/icon` for, and on which server: two servers can ship different files for one domain. */
data class ProviderIconRef(val serverId: String, val domain: String, val variant: ProviderIconVariant) {
    val tinted: Boolean get() = variant == ProviderIconVariant.MONOCHROME
}

/* Where an item comes from: the provider's name for people, and its icon when the server has an image for it. */
data class ProviderSource(val name: String, val icon: ProviderIconRef?)

class ProviderIconImage(val mimeType: String, val bytes: ByteArray)

fun preferredIcon(serverId: String, domain: String, variants: Set<ProviderIconVariant>): ProviderIconRef? =
    ProviderIconVariant.entries.firstOrNull { it in variants }?.let { ProviderIconRef(serverId, domain, it) }

const val SVG_MIME = "image/svg+xml"
const val PNG_MIME = "image/png"

/*
 * Bounds for what a server may send as an icon. The largest icon Music Assistant 2.10.16 ships is 151,616 bytes
 * (radioparadise icon.svg; its own lint budget is 5 KB for svg and 20 KB for png, with older files grandfathered),
 * so 256 KiB leaves room for a custom provider while keeping a hostile reply small. The data URI is capped before
 * decoding at that size in base64 plus its prefix. An svg may embed a png (34 of the server's 245 svg icons do,
 * local files and RadioBrowser among them, at most 512 px a side), which the svg library decodes at full size, so
 * an embedded png is held to 1024 px a side: at most 4 MB once decoded.
 */
const val MAX_ICON_BYTES = 256 * 1024
const val MAX_ICON_URI_CHARS = (MAX_ICON_BYTES + 2) / 3 * 4 + 64
const val MAX_EMBEDDED_PNG_SIDE = 1024

private val dataUri = Regex("""^data:([^;,]+);base64,(.*)$""", RegexOption.DOT_MATCHES_ALL)
private val pngSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

/* `providers/icon` answers a data URI (mass.py, get_provider_icon_data): svg or png, base64. Anything else, too
   large, or an svg that could reach outside itself or expand without bound, is no icon. */
fun parseIconDataUri(uri: String): ProviderIconImage? {
    if (uri.length > MAX_ICON_URI_CHARS) return null
    val match = dataUri.matchEntire(uri.trim()) ?: return null
    val mimeType = match.groupValues[1].lowercase()
    if (mimeType != SVG_MIME && mimeType != PNG_MIME) return null
    val bytes = decodeBase64(match.groupValues[2]) ?: return null
    if (bytes.isEmpty() || bytes.size > MAX_ICON_BYTES) return null
    return when (mimeType) {
        PNG_MIME -> if (pngSize(bytes) != null) ProviderIconImage(mimeType, bytes) else null
        else -> safeSvg(bytes.decodeToString())?.let { ProviderIconImage(mimeType, it.encodeToByteArray()) }
    }
}

private fun decodeBase64(text: String): ByteArray? = runCatching { Base64.decode(text.filterNot(Char::isWhitespace)) }.getOrNull()

private fun pngSize(bytes: ByteArray): Pair<Int, Int>? {
    if (bytes.size < 24 || !bytes.copyOfRange(0, 8).contentEquals(pngSignature)) return null
    fun int(at: Int) = (0 until 4).fold(0) { value, i -> (value shl 8) or (bytes[at + i].toInt() and 0xFF) }
    return int(16) to int(20)
}

private val doctype = Regex("""<!DOCTYPE[^>\[]*>""", RegexOption.IGNORE_CASE)
private val forbidden = listOf("<!DOCTYPE", "<!ENTITY", "<script", "<foreignObject", "<?xml-stylesheet", "@import")
private val startTag = Regex("""<([A-Za-z][\w:.-]*)([^>]*)>""")
private val hrefAttribute = Regex("""(?:^|\s)(?:xlink:)?href\s*=\s*(["'])(.*?)\1""", RegexOption.DOT_MATCHES_ALL)
private val externalUrl = Regex("""url\(\s*['"]?\s*[^#'"\s)]""", RegexOption.IGNORE_CASE)
private val charReference = Regex("""&#(?:x[0-9a-fA-F]+|[0-9]+);""")
private const val EMBEDDED_PNG = "data:image/png;base64,"

/*
 * An svg the icon may be drawn from, or null. A plain DOCTYPE naming the svg 1.1 DTD (five of the server's icons
 * carry one) is dropped, as no DTD is ever read; one with an internal subset, any entity declaration, scripts,
 * foreign content, stylesheets from elsewhere and references to anything but this document refuse the icon. An
 * <image> is kept only when it embeds a png of bounded size.
 */
internal fun safeSvg(text: String): String? {
    val svg = doctype.replace(text, "")
    if (forbidden.any { svg.contains(it, ignoreCase = true) }) return null
    if (externalUrl.containsMatchIn(svg)) return null
    val tagsSafe = startTag.findAll(svg).all { tag ->
        val isImage = tag.groupValues[1].substringAfter(':').equals("image", ignoreCase = true)
        val hrefs = hrefAttribute.findAll(tag.groupValues[2]).map { it.groupValues[2].trim() }.toList()
        if (isImage) hrefs.isNotEmpty() && hrefs.all(::isBoundedEmbeddedPng) else hrefs.all { it.startsWith("#") }
    }
    return svg.takeIf { tagsSafe }
}

private fun isBoundedEmbeddedPng(href: String): Boolean {
    if (!href.startsWith(EMBEDDED_PNG, ignoreCase = true)) return false
    val base64 = charReference.replace(href.substring(EMBEDDED_PNG.length), "").filterNot(Char::isWhitespace)
    val header = decodeBase64(base64.take(32)) ?: return false
    val (width, height) = pngSize(header) ?: return false
    return width in 1..MAX_EMBEDDED_PNG_SIDE && height in 1..MAX_EMBEDDED_PNG_SIDE
}
