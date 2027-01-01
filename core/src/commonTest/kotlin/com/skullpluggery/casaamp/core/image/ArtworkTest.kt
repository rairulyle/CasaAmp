package com.skullpluggery.casaamp.core.image

import com.skullpluggery.casaamp.core.Fixtures.PROXY_ID
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.Metadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val BASE = "https://music.example.com"
private const val WIDE = 1.6f
private const val TALL = 0.8f

private fun image(proxyId: String? = null, path: String = "/music/a.jpg", remote: Boolean = false) =
    MediaImage(type = "thumb", path = path, provider = "filesystem--x", remotelyAccessible = remote, proxyId = proxyId)

class ArtworkTest {
    @Test fun buildsProxyUrl() {
        assertEquals("$BASE/imageproxy/$PROXY_ID?size=256", artworkUrl(BASE, image(proxyId = PROXY_ID), ArtSize.S256))
        assertEquals("$BASE/imageproxy/$PROXY_ID?size=1024", artworkUrl(BASE, image(proxyId = PROXY_ID, remote = true), ArtSize.S1024))
    }

    @Test fun nullImageOrNoProxyIdAndNotRemote() {
        assertNull(artworkUrl(BASE, null, ArtSize.S80))
        assertNull(artworkUrl(BASE, image(), ArtSize.S80))
    }

    @Test fun remoteImageWithoutProxyIdUsesPath() {
        val remote = image(path = "https://cdn.example.org/cover.jpg", remote = true)
        assertEquals("https://cdn.example.org/cover.jpg", artworkUrl(BASE, remote, ArtSize.S512))
    }

    private val pictures = listOf("thumb", "landscape", "fanart", "logo").associateWith { image(proxyId = it).copy(type = it) }

    private fun artist(vararg types: String) = MediaItem(itemId = "1", mediaType = MediaType.ARTIST, metadata = Metadata(images = types.map(pictures::getValue)))

    private fun MediaItem.heroTypes() = listOf(heroArt(WIDE)?.type, heroArt(TALL)?.type)

    @Test fun aWideHeroTakesAWidePictureAndATallOneTheArtistsOwn() {
        assertEquals(listOf("fanart", "thumb"), artist("logo", "thumb", "landscape", "fanart").heroTypes())
        assertEquals(listOf("landscape", "thumb"), artist("thumb", "landscape").heroTypes())
        assertEquals("thumb", artist("thumb", "fanart").heroArt(aspect = 1f)?.type)
        assertEquals(listOf("fanart", "thumb"), artist("fanart").copy(image = pictures["thumb"]).heroTypes())
    }

    @Test fun aHeroWithoutThePictureOfItsShapeTakesTheOther() {
        assertEquals(listOf("thumb", "thumb"), artist("logo", "thumb").heroTypes())
        assertEquals(listOf("fanart", "fanart"), artist("logo", "landscape", "fanart").heroTypes())
        assertEquals(listOf("logo", "logo"), artist("logo").heroTypes())
        assertEquals(listOf(null, null), artist().heroTypes())
        val unreachable = Metadata(images = listOf(pictures.getValue("fanart").copy(proxyId = null), pictures.getValue("thumb")))
        assertEquals(listOf("thumb", "thumb"), artist().copy(metadata = unreachable).heroTypes())
    }

    @Test fun onlyAnArtistHasAPictureByShape() =
        assertEquals(listOf("thumb", "thumb"), artist("thumb", "fanart").copy(mediaType = MediaType.ALBUM).heroTypes())

    @Test fun rewritesServerImageproxyUrl() {
        assertEquals(
            "$BASE/imageproxy/$PROXY_ID?size=512&fmt=jpeg",
            serverImageUrl(BASE, "http://192.0.2.50:8097/imageproxy/$PROXY_ID?size=512&fmt=jpeg"),
        )
    }

    @Test fun leavesThirdPartyUrlAlone() {
        val logo = "https://assets.example.org/logo.png"
        assertEquals(logo, serverImageUrl(BASE, logo))
        val notProxy = "http://192.0.2.50:8097/other/imageproxy/x"
        assertEquals(notProxy, serverImageUrl(BASE, notProxy))
    }

    @Test fun nullAndBlankGiveNull() {
        assertNull(serverImageUrl(BASE, null))
        assertNull(serverImageUrl(BASE, " "))
    }
}
