package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.session.OpenDoor
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class LoopbackDoorTest {
    private val listeners = mutableListOf<ServerSocket>()
    private val waits = CopyOnWriteArrayList<Boolean>()
    private val seen = CopyOnWriteArrayList<String>()
    private val lost = AtomicInteger()
    private val door = LoopbackDoor(
        pageAfter = { afterReturnPage(testTexts, "com.example.app://sign-in/word") },
        pageForOthers = { afterReturnPage(testTexts) },
        waitForBrowser = waits::add,
        listen = { ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).also { listeners += it } },
    )

    @AfterTest
    fun tearDown() = listeners.forEach { it.close() }

    private fun open(secret: String = "secret"): OpenDoor = runBlocking {
        door.open({ given, query -> ({ seen += "$given?$query"; Unit }).takeIf { given == secret } }, { lost.incrementAndGet() })
    }!!

    private val OpenDoor.port get() = address.substringAfter("127.0.0.1:").substringBefore('/').toInt()

    private fun send(port: Int, text: String): String = Socket("127.0.0.1", port).use { socket ->
        socket.soTimeout = 10_000
        socket.getOutputStream().apply { write(text.toByteArray()); flush() }
        runCatching { socket.getInputStream().readBytes().toString(Charsets.UTF_8) }.getOrDefault("")
    }

    private fun get(port: Int, target: String) = send(port, "GET $target HTTP/1.1\r\nHost: 127.0.0.1:$port\r\n\r\n")

    private fun await(condition: () -> Boolean) {
        repeat(1_000) {
            if (condition()) return
            Thread.sleep(5)
        }
        fail("it did not happen in 5 s")
    }

    @Test fun takesTheBrowserBackAndShowsTheWayToTheApp() {
        val open = open()
        assertEquals("http://127.0.0.1:${open.port}/return", open.address)
        val answer = get(open.port, "/return/secret?code=tok")
        assertTrue(answer.startsWith("HTTP/1.1 404") && "com.example.app://sign-in/word" in answer)
        assertFalse("tok" in answer)
        await { seen.toList() == listOf("secret?code=tok") }
        open.close()
        assertEquals(listOf(true, false), waits.toList())
    }

    @Test fun nobodyElseIsToldTheWordOfTheApp() {
        val port = open().port
        listOf("/", "/return/", "/return/made-up?code=forged", "/favicon.ico").forEach {
            val answer = get(port, it)
            assertTrue(answer.startsWith("HTTP/1.1 404") && testTexts.back in answer, it)
            assertFalse("com.example.app" in answer, it)
        }
        assertEquals(emptyList(), seen.toList())
    }

    @Test fun junkDoesNotFreeThePortForAnotherApp() {
        val open = open()
        repeat(MAX_WRONG_REQUESTS * 3) { send(open.port, "junk\r\n\r\n") }
        repeat(MAX_WRONG_REQUESTS * 3) { get(open.port, "/ABCDEFGH") }
        assertPortHeld(open.port)
        assertEquals(0, lost.get())
        get(open.port, "/return/secret?code=tok")
        await { seen.toList() == listOf("secret?code=tok") }
    }

    @Test fun thePortIsKeptAfterTheSignInAndServesTheNext() {
        val first = open("first")
        first.close()
        assertPortHeld(first.port)
        get(first.port, "/return/first?code=late")
        await { seen.toList() == listOf("first?code=late") }
        val second = open("second")
        assertEquals(first.port, second.port)
        get(second.port, "/return/first?code=later")
        get(second.port, "/return/second?code=tok")
        await { seen.toList() == listOf("first?code=late", "second?code=tok") }
        first.close()
        assertEquals(listOf(true, false, true), waits.toList())
    }

    @Test fun aListenerThatDiesIsToldOfAndReplaced() {
        val first = open()
        listeners.single().close()
        await { lost.get() == 1 }
        val next = open()
        assertPortHeld(next.port)
        assertNotEquals(listeners[0], listeners[1])
        get(next.port, "/return/secret?code=tok")
        await { seen.size == 1 }
        first.close()
    }

    @Test fun everySlotHeldDoesNotKeepTheBrowserOut() {
        val port = open().port
        val held = (1..MAX_LOOPBACK_CONNECTIONS * 2).map { Socket("127.0.0.1", port).apply { getOutputStream().write("G".toByteArray()) } }
        try {
            val started = System.nanoTime()
            assertTrue(get(port, "/return/secret?code=tok").startsWith("HTTP/1.1 404"))
            assertTrue((System.nanoTime() - started) / 1_000_000 < LOOPBACK_CONNECTION_MILLIS)
            await { seen.toList() == listOf("secret?code=tok") }
        } finally {
            held.forEach { it.close() }
        }
    }

    @Test fun withoutAPortThereIsNoDoor() {
        val none = LoopbackDoor({ afterReturnPage(testTexts) }, { afterReturnPage(testTexts) }, waits::add, listen = { throw java.io.IOException("none free") })
        assertNull(runBlocking { none.open({ _, _ -> null }, {}) })
        assertEquals(emptyList(), waits.toList())
    }
}
