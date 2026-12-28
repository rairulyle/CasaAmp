package com.skullpluggery.casaamp.core.server

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ServerAddressTest {
    @Test fun onlyAnEncryptedAddressHasATlsEndpoint() {
        val endpoints = listOf("https://music.example.com", "https://music.example.com:443", "music.example.com:8443", "http://music.example.com")
            .map { ServerAddress.parse(it)?.tlsEndpoint }
        assertEquals(listOf("music.example.com:443", "music.example.com:443", "music.example.com:8443", null), endpoints)
    }

    private fun base(input: String) = ServerAddress.parse(input)?.baseUrl

    @Test fun normalisesWhatAPersonTypes() {
        assertEquals("https://music.example.com", base(" https://music.example.com/ "))
        assertEquals("https://music.example.com", base("music.example.com"))
        assertEquals("https://music.example.com", base("HTTPS://Music.Example.com"))
        assertEquals("http://192.168.1.10:8095", base("192.168.1.10:8095"))
        assertEquals("http://192.168.1.10:8095", base("http://192.168.1.10:8095/#/home"))
        assertEquals("http://localhost:8095", base("localhost:8095"))
    }

    @Test fun rejectsWhatIsNotAnAddress() {
        listOf("", "   ", "http://", "ftp://music.example.com", "music example.com")
            .forEach { assertNull(ServerAddress.parse(it), it) }
    }

    @Test fun derivesSocketUrls() {
        val secure = ServerAddress.parse("https://music.example.com")!!
        assertEquals("wss://music.example.com/ws", secure.wsUrl)
        assertEquals("wss://music.example.com/sendspin", secure.sendspinUrl)
        assertEquals("ws://192.168.1.10:8095/ws", ServerAddress.parse("192.168.1.10:8095")!!.wsUrl)
    }

    @Test fun onlyAMoveFromEncryptedToUnencryptedNeedsTheUsersConsent() {
        val secure = ServerAddress.parse("https://music.example.com")!!
        val plain = ServerAddress.parse("http://music.example.com")!!
        val other = ServerAddress.parse("https://other.example.com")!!
        assertEquals(listOf(true, false), listOf(secure, plain).map { it.isSecure })
        assertEquals(listOf(false, true), listOf(other, plain).map(secure::needsConsentToMoveTo))
        assertEquals(listOf(false, false), listOf(other, ServerAddress.parse("nas:8095")!!).map(plain::needsConsentToMoveTo))
    }

    @Test fun rejectsTypos() {
        listOf(
            "http//music.example.com", "http:/music.example.com", "https//music.example.com",
            "192.168.1.10:", "music.example.com:abc", "192.168.1.10;8095",
            "user@music.example.com", "music.example.com:0", "music.example.com:65536",
            "music.example.com:123456", "-music.example.com", "music.example.com.", "[::1]:8095",
        ).forEach { assertNull(ServerAddress.parse(it), it) }
    }

    @Test fun defaultsToHttpOnlyForLocalHosts() {
        assertEquals("http://nas:8095", base("nas:8095"))
        assertEquals("https://music.example.com:8095", base("music.example.com:8095"))
        assertEquals("https://music.example.com:8443", base("https://music.example.com:8443"))
        assertEquals("http://192.168.1.10:8095", base("HTTP://192.168.1.10:8095/path?q=1"))
        assertEquals("http://nas.local", base("nas.local"))
        assertEquals("http://10.0.0.5", base("10.0.0.5"))
        assertEquals("http://172.20.1.1:8095", base("172.20.1.1:8095"))
        assertEquals("https://172.32.0.1", base("172.32.0.1"))
        assertEquals("https://8.8.8.8:8095", base("8.8.8.8:8095"))
        assertEquals("http://127.0.0.1:8095", base("127.0.0.1:8095"))
    }
}
