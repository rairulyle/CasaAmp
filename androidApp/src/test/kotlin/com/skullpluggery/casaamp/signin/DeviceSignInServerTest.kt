package com.skullpluggery.casaamp.signin

import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.fail

private const val TOKEN = "eyJhbGciOiJIUzI1NiJ9.handed-over.signature"

private class Answer(val status: Int, val headers: Map<String, String>, val body: String)

class DeviceSignInServerTest {
    private var clock = 0L
    private val server = DeviceSignInServer(now = { clock })
    private val outcomes = CopyOnWriteArrayList<SignInPortal.Outcome>()

    @AfterTest
    fun tearDown() = server.close()

    private fun open(): SignInPortal.Opened = runBlocking {
        checkNotNull(server.open("127.0.0.1", { code -> deviceSignInPage("Home", "https://music.example.com", "CasaAmp on Test", code, testTexts) }) { outcomes += it })
    }

    /* Raw requests, so any method and path shape can be sent as written. */
    private fun request(port: Int, method: String, path: String, headers: List<String> = emptyList(), body: ByteArray = ByteArray(0)): Answer {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), 2_000)
            socket.soTimeout = 5_000
            val head = buildString {
                append("$method $path HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nConnection: close\r\n")
                headers.forEach { append(it).append("\r\n") }
                if (method != "GET" && method != "HEAD") append("Content-Length: ${body.size}\r\n")
                append("\r\n")
            }
            socket.getOutputStream().apply { write(head.toByteArray()); write(body); flush() }
            val bytes = ByteArrayOutputStream().also { socket.getInputStream().copyTo(it) }.toString(Charsets.UTF_8)
            val (top, rest) = bytes.split("\r\n\r\n", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            val lines = top.split("\r\n")
            val status = lines.first().split(" ")[1].toInt()
            val parsed = lines.drop(1).associate { it.substringBefore(":").lowercase() to it.substringAfter(":").trim() }
            return Answer(status, parsed, rest)
        }
    }

    private fun get(port: Int, path: String) = request(port, "GET", path)

    private fun postToken(port: Int, code: String, body: String, type: String = "application/json") =
        request(port, "POST", "/$code/token", listOf("Content-Type: $type"), body.toByteArray())

    private fun assertClosed(port: Int) {
        repeat(40) {
            try {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 500) }
            } catch (_: ConnectException) {
                return
            }
            Thread.sleep(50)
        }
        fail("port $port still accepts connections")
    }

    private fun assertEmpty404(answer: Answer) {
        assertEquals(404, answer.status)
        assertEquals("", answer.body)
    }

    @Test fun servesThePageForTheCode() {
        val opened = open()
        assertTrue(opened.code.length == CODE_LENGTH && opened.code.all { it in CODE_ALPHABET })
        val page = get(opened.port, "/${opened.code}")
        assertEquals(200, page.status)
        assertTrue(page.headers.getValue("content-type").startsWith("text/html"))
        assertTrue("\"tokenPath\":\"/${opened.code}/token\"" in page.body)
        assertTrue(page.headers.getValue("content-security-policy").startsWith("default-src 'none'"))
        assertEquals("no-store", page.headers["cache-control"])
        assertEquals("nosniff", page.headers["x-content-type-options"])
        assertEquals("no-referrer", page.headers["referrer-policy"])
        assertEquals(emptyList(), outcomes)
    }

    @Test fun aWrongCodeIs404WithAnEmptyBody() {
        val opened = open()
        val wrong = if (opened.code == "ABCDEFGH") "HGFEDCBA" else "ABCDEFGH"
        assertEmpty404(get(opened.port, "/$wrong"))
        assertEmpty404(get(opened.port, "/"))
        assertEmpty404(get(opened.port, "/${opened.code}/token"))
        assertEmpty404(postToken(opened.port, wrong, """{"token":"$TOKEN"}"""))
        assertEquals("no-store", get(opened.port, "/$wrong").headers["cache-control"])
        assertEquals(emptyList(), outcomes)
    }

    @Test fun stopsAfterTenWrongCodes() {
        val opened = open()
        val code = opened.code
        val shapes = listOf(
            "GET" to "/x", "GET" to "//$code", "GET" to "/$code/", "GET" to "/$code/token/x", "GET" to "/${code.lowercase()}",
            "HEAD" to "/$code", "PUT" to "/$code/token", "DELETE" to "/$code", "GET" to "/token/$code",
        )
        shapes.forEach { (method, path) -> assertEquals(404, request(opened.port, method, path).status, "$method $path") }
        assertEquals(200, get(opened.port, "/$code").status)
        assertEquals(emptyList(), outcomes)
        assertEmpty404(request(opened.port, "OPTIONS", "/$code/token"))
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
        assertClosed(opened.port)
    }

    @Test fun aFaviconRequestIsNotAGuess() {
        val opened = open()
        repeat(MAX_WRONG_REQUESTS + 2) { assertEmpty404(get(opened.port, "/favicon.ico")) }
        assertEquals(200, get(opened.port, "/${opened.code}").status)
    }

    @Test fun acceptsATokenOnceThenStops() {
        val opened = open()
        val accepted = postToken(opened.port, opened.code, """{"token":"$TOKEN"}""", "application/json; charset=utf-8")
        assertEquals(204, accepted.status)
        val outcome = assertIs<SignInPortal.Outcome.Token>(outcomes.single())
        assertEquals(TOKEN, outcome.token)
        assertTrue(TOKEN !in outcome.toString())
        assertClosed(opened.port)
    }

    @Test fun rejectsABodyOverEightKilobytes() {
        val opened = open()
        val big = """{"token":"${"a".repeat(MAX_TOKEN_BODY_BYTES)}"}"""
        assertEmpty404(postToken(opened.port, opened.code, big))
        assertEquals(emptyList(), outcomes)
        assertEquals(204, postToken(opened.port, opened.code, """{"token":"$TOKEN"}""").status)
    }

    @Test fun rejectsABodyThatIsNotATokenObject() {
        val opened = open()
        listOf(
            "[1]" to "application/json",
            """{"token":1}""" to "application/json",
            """{"token":"$TOKEN","password":"x"}""" to "application/json",
            """{"token":"has space"}""" to "application/json",
            """{"token":""}""" to "application/json",
            "not json" to "application/json",
            """{"token":"$TOKEN"}""" to "text/plain",
            """{"token":"$TOKEN"}""" to "application/x-www-form-urlencoded",
        ).forEach { (body, type) -> assertEmpty404(postToken(opened.port, opened.code, body, type)) }
        assertEquals(emptyList(), outcomes)
        assertEquals(204, postToken(opened.port, opened.code, """{"token":"$TOKEN"}""").status)
    }

    @Test fun anOversizedRequestHeadCountsAsAWrongGuess() {
        val opened = open()
        val padding = (1..3).map { "X-Pad-$it: ${"p".repeat(3_000)}" }
        assertEmpty404(request(opened.port, "GET", "/${opened.code}", padding))
        repeat(MAX_WRONG_REQUESTS - 1) { get(opened.port, "/x") }
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
    }

    @Test fun expiresAfterTenMinutes() {
        val opened = open()
        clock += CODE_LIFETIME.inWholeMilliseconds - 1
        assertEquals(200, get(opened.port, "/${opened.code}").status)
        clock += 1
        assertEmpty404(get(opened.port, "/${opened.code}"))
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
        assertClosed(opened.port)
    }

    @Test fun aNewStartHasANewCodeAndTheOldOneIsDead() {
        val first = open()
        val second = open()
        assertNotEquals(first.code, second.code)
        assertClosed(first.port)
        assertEmpty404(get(second.port, "/${first.code}"))
        assertEquals(200, get(second.port, "/${second.code}").status)
    }

    @Test fun aBodyThatNeverArrivesIsDroppedAndCountsAsAWrongGuess() {
        val opened = open()
        val started = System.nanoTime()
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", opened.port), 2_000)
            socket.soTimeout = 15_000
            val head = "POST /${opened.code}/token HTTP/1.1\r\nHost: x\r\nContent-Type: application/json\r\nContent-Length: 100\r\n\r\n{\"tok"
            socket.getOutputStream().apply { write(head.toByteArray()); flush() }
            val answer = socket.getInputStream().readNBytes(12).toString(Charsets.UTF_8)
            assertEquals("HTTP/1.1 404", answer)
        }
        assertTrue((System.nanoTime() - started) / 1_000_000 < 8_000)
        repeat(MAX_WRONG_REQUESTS - 1) { get(opened.port, "/x") }
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
    }

    /* Sends [text] as written and returns everything the server answered before closing. */
    private fun raw(port: Int, text: String): String = Socket().use { socket ->
        socket.connect(InetSocketAddress("127.0.0.1", port), 2_000)
        socket.soTimeout = 10_000
        socket.getOutputStream().apply { write(text.toByteArray()); flush() }
        ByteArrayOutputStream().also { socket.getInputStream().copyTo(it) }.toString(Charsets.UTF_8)
    }

    private fun connectIdle(port: Int) = Socket().apply {
        connect(InetSocketAddress("127.0.0.1", port), 2_000)
        soTimeout = 10_000
    }

    @Test fun aNinthConnectionIsClosedWhileEightAreHeldAndTheServerAnswersOnceOneCloses() {
        val opened = open()
        val held = (1..MAX_CONNECTIONS).map { connectIdle(opened.port) }
        try {
            Thread.sleep(300)
            val ninth = connectIdle(opened.port)
            assertEquals(-1, ninth.getInputStream().read())
            ninth.close()
            held.first().close()
            Thread.sleep(300)
            assertEquals(200, get(opened.port, "/${opened.code}").status)
        } finally {
            held.forEach { it.close() }
        }
    }

    private fun drip(port: Int, prefix: String, drip: String): Pair<String, Long> {
        val started = System.nanoTime()
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), 2_000)
            socket.soTimeout = 15_000
            val output = socket.getOutputStream()
            output.write(prefix.toByteArray()); output.flush()
            val writer = Thread {
                runCatching { drip.forEach { output.write(it.code); output.flush(); Thread.sleep(1_000) } }
            }.apply { isDaemon = true; start() }
            val answer = socket.getInputStream().readNBytes(12).toString(Charsets.UTF_8)
            writer.interrupt()
            return answer to (System.nanoTime() - started) / 1_000_000
        }
    }

    @Test fun aSlowDrippedHeadTimesOutAsAWrongGuess() {
        val opened = open()
        val (answer, millis) = drip(opened.port, "GET /${opened.code} HTTP/1.1\r\nX-Slow: ", "a".repeat(20))
        assertEquals("HTTP/1.1 404", answer)
        assertTrue(millis in REQUEST_TIMEOUT_MILLIS - 500L..REQUEST_TIMEOUT_MILLIS + 2_000L, "took $millis ms")
        repeat(MAX_WRONG_REQUESTS - 1) { get(opened.port, "/x") }
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
    }

    @Test fun aSlowDrippedBodyTimesOut() {
        val opened = open()
        val head = "POST /${opened.code}/token HTTP/1.1\r\nHost: x\r\nContent-Type: application/json\r\nContent-Length: 40\r\n\r\n"
        val (answer, millis) = drip(opened.port, head, "{\"token\":\"abcdefghijklmnopqrstuvwxyz0\"}")
        assertEquals("HTTP/1.1 404", answer)
        assertTrue(millis < REQUEST_TIMEOUT_MILLIS + 2_000L, "took $millis ms")
        assertEquals(emptyList(), outcomes)
    }

    @Test fun aHeadWithTooManyHeaderLinesIsAWrongGuess() {
        val opened = open()
        val many = (1..MAX_HEADERS + 1).map { "X-$it: 1" }
        assertEmpty404(request(opened.port, "GET", "/${opened.code}", many))
    }

    @Test fun aPostNeedsOneSmallNumericContentLengthAndNoChunkedBody() {
        val opened = open()
        val code = opened.code
        val token = """{"token":"$TOKEN"}"""
        listOf(
            "POST /$code/token HTTP/1.1\r\nContent-Type: application/json\r\n\r\n$token",
            "POST /$code/token HTTP/1.1\r\nContent-Type: application/json\r\nContent-Length: ${MAX_TOKEN_BODY_BYTES + 1}\r\n\r\n$token",
            "POST /$code/token HTTP/1.1\r\nContent-Type: application/json\r\nContent-Length: ten\r\n\r\n$token",
            "POST /$code/token HTTP/1.1\r\nContent-Type: application/json\r\nContent-Length: -1\r\n\r\n$token",
            "POST /$code/token HTTP/1.1\r\nContent-Type: application/json\r\nTransfer-Encoding: chunked\r\n\r\n${token.length.toString(16)}\r\n$token\r\n0\r\n\r\n",
            "POST /$code/token HTTP/1.1\r\nContent-Type: application/json\r\nContent-Length: ${token.length}\r\nContent-Length: ${token.length}\r\n\r\n$token",
        ).forEach { text ->
            val answer = raw(opened.port, text)
            assertTrue(answer.startsWith("HTTP/1.1 404") && answer.endsWith("\r\n\r\n"), answer)
        }
        assertEquals(emptyList(), outcomes)
        assertEquals(204, postToken(opened.port, code, token).status)
    }

    @Test fun aPipelinedSecondRequestIsIgnored() {
        val opened = open()
        val token = """{"token":"$TOKEN"}"""
        val answer = raw(
            opened.port,
            "GET /${opened.code} HTTP/1.1\r\nHost: x\r\n\r\n" +
                "POST /${opened.code}/token HTTP/1.1\r\nContent-Type: application/json\r\nContent-Length: ${token.length}\r\n\r\n$token",
        )
        assertTrue(answer.startsWith("HTTP/1.1 200"))
        assertEquals(1, Regex("HTTP/1.1 ").findAll(answer).count())
        assertTrue("Connection: close" in answer)
        assertEquals(emptyList(), outcomes)
    }

    @Test fun connectionsThatSendNothingCountTowardTheWrongGuessLimit() {
        val opened = open()
        repeat(MAX_WRONG_REQUESTS - 1) { connectIdle(opened.port).close() }
        val idle = connectIdle(opened.port)
        assertEquals("HTTP/1.1 404", idle.getInputStream().readNBytes(12).toString(Charsets.UTF_8))
        idle.close()
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
        assertClosed(opened.port)
    }

    @Test fun everyAnswerClosesTheConnection() {
        val opened = open()
        listOf(get(opened.port, "/${opened.code}"), get(opened.port, "/x")).forEach { assertEquals("close", it.headers["connection"]) }
    }

    @Test fun closeStopsListening() {
        val opened = open()
        server.close()
        assertClosed(opened.port)
        assertEquals(emptyList(), outcomes)
    }

    @Test fun cannotListenOnAnAddressThisMachineDoesNotHave() = runBlocking {
        assertEquals(null, server.open("192.0.2.1", { deviceSignInPage("Home", "https://music.example.com", "x", it, testTexts) }) { outcomes += it })
    }
}
