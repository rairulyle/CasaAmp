package com.skullpluggery.casaamp.core.image

import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType

enum class ArtSize(val px: Int) { S80(80), S160(160), S256(256), S512(512), S1024(1024) }

private val serverImageproxyUrl = Regex("""^https?://[^/?#]+(/imageproxy/.*)$""", RegexOption.IGNORE_CASE)

fun artworkUrl(baseUrl: String, image: MediaImage?, size: ArtSize): String? = when {
    image == null -> null
    !image.proxyId.isNullOrBlank() -> "$baseUrl/imageproxy/${image.proxyId}?size=${size.px}"
    image.remotelyAccessible && image.path.isNotBlank() -> image.path
    else -> null
}

private val wideTypes = listOf("fanart", "landscape")

private val MediaImage.canBeAskedFor get() = !proxyId.isNullOrBlank() || remotelyAccessible && path.isNotBlank()

/* What fills a hero of this `aspect`, its width to its height, on an item's page: for an artist the picture of the server's that
   loses least to that shape, a wide one in a hero wider than tall and else the artist's own. */
fun MediaItem.heroArt(aspect: Float): MediaImage? {
    if (mediaType != MediaType.ARTIST) return art
    val images = metadata?.images.orEmpty().filter { it.canBeAskedFor }
    val own = image?.takeIf { it.canBeAskedFor } ?: images.firstOrNull { it.type == "thumb" }
    val wide = wideTypes.firstNotNullOfOrNull { type -> images.firstOrNull { it.type == type } }
    return (if (aspect > 1f) wide ?: own else own ?: wide) ?: art
}

fun serverImageUrl(baseUrl: String, url: String?): String? {
    if (url.isNullOrBlank()) return null
    val proxyPath = serverImageproxyUrl.matchEntire(url)?.groupValues?.get(1) ?: return url
    return baseUrl + proxyPath
}
