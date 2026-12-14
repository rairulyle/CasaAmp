package com.skullpluggery.casaamp.core.server

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ServerAddressTest {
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
}
