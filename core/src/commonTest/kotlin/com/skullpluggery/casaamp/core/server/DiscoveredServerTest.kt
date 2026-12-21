package com.skullpluggery.casaamp.core.server

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscoveredServerTest {
    private val announced = mapOf(
        "server_id" to "abc123",
        "server_version" to "2.10.16",
        "schema_version" to "65",
        "name" to "Living Room Server",
        "base_url" to "http://mass.internal:8095",
    )

    @Test fun buildsAnAddressFromHostAndPort() {
        assertEquals(
            DiscoveredServer(serverId = "abc123", name = "Living Room Server", baseUrl = "http://192.168.1.20:8095", version = "2.10.16"),
            discoveredServerOf("192.168.1.20", 8095, announced),
        )
    }

    @Test fun nameFallsBackToTheHost() {
        assertEquals("192.168.1.20", discoveredServerOf("192.168.1.20", 8095, announced - "name")?.name)
        assertEquals("192.168.1.20", discoveredServerOf("192.168.1.20", 8095, announced + ("name" to " \u0007 "))?.name)
    }

    @Test fun ignoresTheAnnouncedBaseUrl() {
        val server = discoveredServerOf("192.168.1.20", 8095, announced + ("base_url" to "https://music.example.com"))
        assertEquals("http://192.168.1.20:8095", server?.baseUrl)
    }

    @Test fun rejectsABlankHostABadPortAndIpv6() {
        assertNull(discoveredServerOf("", 8095, announced))
        assertNull(discoveredServerOf("  ", 8095, announced))
        assertNull(discoveredServerOf("192.168.1.20", 0, announced))
        assertNull(discoveredServerOf("192.168.1.20", 65536, announced))
        assertNull(discoveredServerOf("fe80::1", 8095, announced))
        assertNull(discoveredServerOf("[fe80::1]", 8095, announced))
        assertNull(discoveredServerOf("192.168.1.20/evil", 8095, announced))
    }

    @Test fun rejectsAnAnnouncementWithoutAServerId() {
        assertNull(discoveredServerOf("192.168.1.20", 8095, announced - "server_id"))
        assertNull(discoveredServerOf("192.168.1.20", 8095, announced + ("server_id" to " ")))
    }

    @Test fun rejectsAnOverlongServerIdRatherThanCuttingIt() {
        assertNull(discoveredServerOf("192.168.1.20", 8095, announced + ("server_id" to "a".repeat(65))))
        assertEquals("a".repeat(64), discoveredServerOf("192.168.1.20", 8095, announced + ("server_id" to "a".repeat(64)))?.serverId)
    }

    @Test fun announcedTextIsCleanedAndShortened() {
        val server = discoveredServerOf(
            "192.168.1.20",
            8095,
            announced + ("name" to "  Den\n\u202Eevil\u0000  " + "x".repeat(200)) + ("server_version" to "2.10.16\t" + "9".repeat(100)),
        )!!
        assertTrue(server.name.startsWith("Den evil"))
        assertTrue(server.name.length <= MAX_SERVER_NAME_LENGTH)
        assertTrue(server.name.none { it.isISOControl() || it == '\u202E' })
        assertTrue(server.version!!.length <= MAX_SERVER_VERSION_LENGTH)
        assertTrue(server.version!!.none { it.isISOControl() })
    }

    @Test fun lineAndParagraphSeparatorsBecomeSpaces() {
        val server = discoveredServerOf("192.168.1.20", 8095, announced + ("name" to "Den\u2028Attic\u2029Hall"))!!
        assertEquals("Den Attic Hall", server.name)
    }

    @Test fun stackedCombiningMarksAreCapped() {
        val server = discoveredServerOf("192.168.1.20", 8095, announced + ("name" to "Cafe\u0301 Z" + "\u0336".repeat(30) + "oe"))!!
        assertEquals("Cafe\u0301 Z\u0336\u0336oe", server.name)
    }

    @Test fun aBlankVersionIsNoVersion() {
        assertNull(discoveredServerOf("192.168.1.20", 8095, announced - "server_version")?.version)
        assertNull(discoveredServerOf("192.168.1.20", 8095, announced + ("server_version" to ""))?.version)
    }

    @Test fun infoConfirmsOnlyTheAnnouncedServer() {
        val server = discoveredServerOf("192.168.1.20", 8095, announced)!!
        val info = """{"server_id":"abc123","server_version":"2.10.16","schema_version":65,"name":"Living Room Server"}"""
        assertTrue(infoConfirms(info, server))
        assertFalse(infoConfirms(info.replace("abc123", "other"), server))
        assertFalse(infoConfirms("""{"server_id":"abc123"}""", server))
        assertFalse(infoConfirms("<html>not a server</html>", server))
        assertFalse(infoConfirms("", server))
    }
}
