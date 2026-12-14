package com.skullpluggery.casaamp.core.image

import com.skullpluggery.casaamp.core.Fixtures.PROXY_ID
import com.skullpluggery.casaamp.core.model.MediaImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val BASE = "https://music.example.com"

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

    @Test fun rewritesServerImageproxyUrl() {
        assertEquals(
            "$BASE/imageproxy/$PROXY_ID?size=512&fmt=jpeg",
            serverImageUrl(BASE, "http://192.168.1.50:8097/imageproxy/$PROXY_ID?size=512&fmt=jpeg"),
        )
    }

    @Test fun leavesThirdPartyUrlAlone() {
        val logo = "https://assets.example.org/logo.png"
        assertEquals(logo, serverImageUrl(BASE, logo))
        val notProxy = "http://192.168.1.50:8097/other/imageproxy/x"
        assertEquals(notProxy, serverImageUrl(BASE, notProxy))
    }

    @Test fun nullAndBlankGiveNull() {
        assertNull(serverImageUrl(BASE, null))
        assertNull(serverImageUrl(BASE, " "))
    }
}
