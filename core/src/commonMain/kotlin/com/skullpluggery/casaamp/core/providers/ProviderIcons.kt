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

/* What to ask `providers/icon` for: the provider's domain and the variant the server listed for it. */
data class ProviderIconRef(val domain: String, val variant: ProviderIconVariant) {
    val tinted: Boolean get() = variant == ProviderIconVariant.MONOCHROME
}

/* Where an item comes from: the provider's name for people, and its icon when the server has an image for it. */
data class ProviderSource(val name: String, val icon: ProviderIconRef?)

class ProviderIconImage(val mimeType: String, val bytes: ByteArray)

fun preferredIcon(domain: String, variants: Set<ProviderIconVariant>): ProviderIconRef? =
    ProviderIconVariant.entries.firstOrNull { it in variants }?.let { ProviderIconRef(domain, it) }

private val dataUri = Regex("""^data:([^;,]+);base64,(.*)$""", RegexOption.DOT_MATCHES_ALL)

/* `providers/icon` answers a data URI (mass.py, get_provider_icon_data): svg or png, base64. */
fun parseIconDataUri(uri: String): ProviderIconImage? {
    val match = dataUri.matchEntire(uri.trim()) ?: return null
    val bytes = runCatching { Base64.decode(match.groupValues[2].filterNot(Char::isWhitespace)) }.getOrNull() ?: return null
    return if (bytes.isEmpty()) null else ProviderIconImage(match.groupValues[1].lowercase(), bytes)
}
