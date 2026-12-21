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
 * Bounds for what a server may send as an icon, before anything parses it. The largest icon Music Assistant 2.10.16
 * ships is 151,616 bytes (radioparadise icon.svg; its own lint budget is 5 KB for svg and 20 KB for png, with older
 * files grandfathered), so 256 KiB leaves room for a custom provider while keeping a hostile reply small. The data
 * URI is capped before decoding at that size in base64 plus its prefix. What an svg may contain is judged by the
 * client that draws it, with the parser its renderer uses.
 */
const val MAX_ICON_BYTES = 256 * 1024
const val MAX_ICON_URI_CHARS = (MAX_ICON_BYTES + 2) / 3 * 4 + 64

private val dataUri = Regex("""^data:([^;,]+);base64,(.*)$""", RegexOption.DOT_MATCHES_ALL)
private val pngSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

/* `providers/icon` answers a data URI (mass.py, get_provider_icon_data): svg or png, base64. Anything else, or too
   large, is no icon. */
fun parseIconDataUri(uri: String): ProviderIconImage? {
    if (uri.length > MAX_ICON_URI_CHARS) return null
    val match = dataUri.matchEntire(uri.trim()) ?: return null
    val mimeType = match.groupValues[1].lowercase()
    if (mimeType != SVG_MIME && mimeType != PNG_MIME) return null
    val bytes = runCatching { Base64.decode(match.groupValues[2].filterNot(Char::isWhitespace)) }.getOrNull() ?: return null
    if (bytes.isEmpty() || bytes.size > MAX_ICON_BYTES) return null
    if (mimeType == PNG_MIME && !(bytes.size >= pngSignature.size && bytes.copyOfRange(0, pngSignature.size).contentEquals(pngSignature))) return null
    return ProviderIconImage(mimeType, bytes)
}
