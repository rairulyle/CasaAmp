package com.skullpluggery.casaamp.core.image

import com.skullpluggery.casaamp.core.model.MediaImage

enum class ArtSize(val px: Int) { S80(80), S160(160), S256(256), S512(512), S1024(1024) }

private val serverImageproxyUrl = Regex("""^https?://[^/?#]+(/imageproxy/.*)$""", RegexOption.IGNORE_CASE)

fun artworkUrl(baseUrl: String, image: MediaImage?, size: ArtSize): String? = when {
    image == null -> null
    !image.proxyId.isNullOrBlank() -> "$baseUrl/imageproxy/${image.proxyId}?size=${size.px}"
    image.remotelyAccessible && image.path.isNotBlank() -> image.path
    else -> null
}

fun serverImageUrl(baseUrl: String, url: String?): String? {
    if (url.isNullOrBlank()) return null
    val proxyPath = serverImageproxyUrl.matchEntire(url)?.groupValues?.get(1) ?: return url
    return baseUrl + proxyPath
}
