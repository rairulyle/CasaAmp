package com.skullpluggery.casaamp.signin

import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.fail

private const val TOKEN = "eyJhbGciOiJIUzI1NiJ9.handed-over.signature"

private class Answer(val status: Int, val headers: Map<String, String>, val body: String)

class DeviceSignInServerTest {
    /* Added to the real clock, which the sockets' own timeouts follow. */
    @Volatile private var skipped = 0L

    /* A connection's thread asks for the time before each byte it reads, so its count tells how far the server is with it. */
    private val asked = ConcurrentHashMap<Thread, Int>()
    private val server = DeviceSignInServer(now = {
        Thread.currentThread().takeIf { it.name == "casaamp-sign-in-request" }?.let { asked.merge(it, 1, Int::plus) }
        System.nanoTime() / 1_000_000 + skipped
    })
    private val earlier = mutableSetOf<Thread>()
    private val outcomes = CopyOnWriteArrayList<SignInPortal.Outcome>()

    @AfterTest
    fun tearDown() = server.close()

    /* Of the connections since the last [open], which must not be replaced before the server reads from them: waits until [count] of them were taken in, or have had [bytes] of theirs read. */
    private fun awaitTaken(count: Int, bytes: Int = 0) = await { taken().count { asked.getValue(it) > bytes } >= count }

    private fun awaitOpen(count: Int) = await { taken().count { it.isAlive } == count }

    private fun taken() = asked.keys - earlier

    private fun await(condition: () -> Boolean) {
        repeat(2_000) {
            if (condition()) return
            Thread.sleep(5)
        }
        fail("the server did not get there in 10 s")
    }

    private fun open(): SignInPortal.Opened = runBlocking {
        earlier += asked.keys
        checkNotNull(server.open("127.0.0.1", codePage(testTexts), { code -> deviceSignInPage("Home", "https://music.example.com", "CasaAmp on Test", code, testTexts) }, links) { outcomes += it })
    }

    private var awaited = false
    private val returns = CopyOnWriteArrayList<String>()
    private val links = object : BrowserLinks {
        override val afterReturn = afterReturnPage(testTexts)
        override val awaited get() = this@DeviceSignInServerTest.awaited

        override suspend fun start(method: Int, returnAddress: String) = "https://ha.example.com/authorize?back=$returnAddress".takeIf { method == 0 }

        override fun returned(secret: String, query: String): (() -> Unit)? = if (secret == "secret") ({ returns += query }) else null
    }

    @Test fun aBrowserIsSentElsewhereAndTakenBack() {
        val opened = open()
        val sent = get(opened.port, "/${opened.code}/with/0")
        assertEquals(303, sent.status)
        assertEquals("https://ha.example.com/authorize?back=http://127.0.0.1:${opened.port}/${opened.code}/return", sent.headers["location"])
        assertEquals("no-store", sent.headers["cache-control"])
        val back = get(opened.port, "/${opened.code}/return/secret?code=tok&state=s")
        /* No browser keeps an address in its history that was not found, and this one may hold a token. */
        assertEquals(404, back.status)
        assertTrue(testTexts.back in back.body)
        assertFalse("tok" in back.body)
        await { returns.toList() == listOf("code=tok&state=s") }
        assertEquals(emptyList(), outcomes)
    }

    @Test fun aMethodThatIsNotThereAndAForgedReturnGetNothing() {
        val opened = open()
        listOf("with/1", "with/x", "with/").forEach { assertEmpty404(get(opened.port, "/${opened.code}/$it")) }
        repeat(MAX_WRONG_REQUESTS) { assertEmpty404(get(opened.port, "/${opened.code}/return/made-up?code=stolen")) }
        assertEquals(emptyList(), returns)
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
    }

    /* As when a phone was sent to Home Assistant from the page of a television. */
    @Test fun thePortIsKeptAfterThePageWhileABrowserMayStillComeBack() {
        val ends = listOf<(SignInPortal.Opened) -> Unit>(
            { server.close() },
            { opened -> repeat(MAX_WRONG_REQUESTS) { get(opened.port, "/${otherCode(opened.code)}") } },
        )
        ends.forEach { end ->
            returns.clear()
            awaited = true
            val opened = open()
            end(opened)
            assertPortHeld(opened.port)
            repeat(MAX_WRONG_REQUESTS * 2) { assertEmpty404(get(opened.port, "/${opened.code}")) }
            assertPortHeld(opened.port)
            assertTrue(testTexts.back in get(opened.port, "/${opened.code}/return/secret?code=late").body)
            await { returns.toList() == listOf("code=late") }
            skipped += CODE_LIFETIME.inWholeMilliseconds + 1
            assertClosed(opened.port)
        }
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
        assertEmpty404(get(opened.port, "/${opened.code}/token"))
        assertEmpty404(postToken(opened.port, wrong, """{"token":"$TOKEN"}"""))
        assertEquals("no-store", get(opened.port, "/$wrong").headers["cache-control"])
        assertEquals(emptyList(), outcomes)
    }

    private fun otherCode(code: String) = if (code == "ABCDEFGH") "HGFEDCBA" else "ABCDEFGH"

    @Test fun stopsAfterTenWrongCodes() {
        val opened = open()
        val code = opened.code
        val shapes = listOf(
            "GET" to "/${otherCode(code)}", "GET" to "/$code/", "GET" to "/$code/token/x", "GET" to "/$code//token",
            "POST" to "/${otherCode(code)}/token", "HEAD" to "/$code", "PUT" to "/$code/token", "DELETE" to "/$code", "PUT" to "/x",
        )
        shapes.forEach { (method, path) -> assertEquals(404, request(opened.port, method, path).status, "$method $path") }
        assertEquals(200, get(opened.port, "/$code").status)
        assertEquals(emptyList(), outcomes)
        assertEmpty404(request(opened.port, "OPTIONS", "/$code/token"))
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
        assertClosed(opened.port)
    }

    @Test fun theAddressAloneAsksForTheCodeAndCostsNothingAndGivesNothingAway() {
        val opened = open()
        repeat(MAX_WRONG_REQUESTS * 2) {
            val front = get(opened.port, "/")
            assertEquals(200, front.status)
            assertTrue(testTexts.code in front.body)
            assertFalse(opened.code in front.body || "music.example.com" in front.body || "Home" in front.body)
        }
        assertEmpty404(request(opened.port, "POST", "/"))
        assertEquals(200, get(opened.port, "/${opened.code}").status)
        assertEquals(emptyList(), outcomes)
        skipped += CODE_LIFETIME.inWholeMilliseconds
        assertEmpty404(get(opened.port, "/"))
        assertClosed(opened.port)
    }

    @Test fun aCompleteRequestForAPathThatIsNotCodeShapedCostsNothing() {
        val opened = open()
        val code = opened.code
        val paths = listOf("/favicon.ico", "/apple-touch-icon.png", "/robots.txt", "//$code", "/${code.lowercase()}", "/token/$code", "/%41BCDEFGH", "/x")
        repeat(2) { paths.forEach { assertEmpty404(get(opened.port, it)) } }
        assertEquals(200, get(opened.port, "/$code").status)
        assertEquals(emptyList(), outcomes)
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
        val big = """{"token":"${"a".repeat(MAX_BODY_BYTES)}"}"""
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
        repeat(MAX_WRONG_REQUESTS - 1) { get(opened.port, "/${otherCode(opened.code)}") }
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
    }

    @Test fun expiresAfterTenMinutes() {
        val opened = open()
        skipped += CODE_LIFETIME.inWholeMilliseconds - 10_000
        assertEquals(200, get(opened.port, "/${opened.code}").status)
        skipped += 10_000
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
        assertTrue((System.nanoTime() - started) / 1_000_000 < 12_000)
        repeat(MAX_WRONG_REQUESTS - 1) { get(opened.port, "/${otherCode(opened.code)}") }
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
    }

    /* Sends [text] as written and returns everything the server answered before closing. */
    private fun raw(port: Int, text: String): String = Socket().use { socket ->
        socket.connect(InetSocketAddress("127.0.0.1", port), 2_000)
        socket.soTimeout = 10_000
        socket.getOutputStream().apply { write(text.toByteArray()); flush() }
        socket.shutdownOutput()
        ByteArrayOutputStream().also { socket.getInputStream().copyTo(it) }.toString(Charsets.UTF_8)
    }

    private fun connectIdle(port: Int) = Socket().apply {
        connect(InetSocketAddress("127.0.0.1", port), 2_000)
        soTimeout = 10_000
    }

    /* A connection that has sent part of a head: it cannot be told from a request on its way. */
    private fun connectSpeaking(port: Int) = connectIdle(port).apply { getOutputStream().apply { write("G".toByteArray()); flush() } }

    @Test fun aNinthConnectionIsClosedWhileEightAreHeldAndTheServerAnswersOnceOneCloses() {
        val opened = open()
        val held = (1..MAX_CONNECTIONS).map { connectSpeaking(opened.port) }
        try {
            awaitTaken(MAX_CONNECTIONS, bytes = 1)
            val ninth = connectIdle(opened.port)
            assertEquals(-1, ninth.getInputStream().read())
            ninth.close()
            held.first().close()
            awaitOpen(MAX_CONNECTIONS - 1)
            assertEquals(200, get(opened.port, "/${opened.code}").status)
        } finally {
            held.forEach { it.close() }
        }
    }

    @Test fun aNewcomerReplacesAConnectionThatHasNotSentAByte() {
        val opened = open()
        val silent = (1..MAX_CONNECTIONS).map { connectIdle(opened.port) }
        try {
            awaitTaken(MAX_CONNECTIONS)
            assertEquals(200, get(opened.port, "/${opened.code}").status)
            assertEquals(-1, silent.first().getInputStream().read())
            assertEquals(emptyList(), outcomes)
        } finally {
            silent.forEach { it.close() }
        }
    }

    /* Well before the server's own read of it would time out. */
    private fun assertClosedSoon(socket: Socket) {
        socket.soTimeout = CONNECTION_LIFETIME_MILLIS - 1_000
        try {
            while (socket.getInputStream().read() >= 0) Unit
        } catch (_: java.net.SocketException) {
        }
    }

    @Test fun aDripAfterTheAnswerIsCutSoonAndCostsAGuess() {
        val opened = open()
        val started = System.nanoTime()
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", opened.port), 2_000)
            val output = socket.getOutputStream()
            output.write("GET /favicon.ico HTTP/1.1\r\nHost: x\r\n\r\n".toByteArray()); output.flush()
            assertTrue(socket.getInputStream().readNBytes(12).toString(Charsets.UTF_8) == "HTTP/1.1 404")
            /* The answer is followed by end-of-stream at once; only writing shows when the server really closes. */
            try {
                repeat(200) { output.write('a'.code); output.flush(); Thread.sleep(190) }
                fail("the server never closed the connection")
            } catch (_: java.io.IOException) {
            }
        }
        val millis = (System.nanoTime() - started) / 1_000_000
        assertTrue(millis < CONNECTION_LIFETIME_MILLIS - 500, "took $millis ms")
        repeat(MAX_WRONG_REQUESTS - 1) { get(opened.port, "/${otherCode(opened.code)}") }
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
    }

    /* Asks for a path that cannot be a code, reads the answer, then stays open and silent. */
    private fun answeredHolder(port: Int) = connectIdle(port).apply {
        getOutputStream().apply { write("GET /favicon.ico HTTP/1.1\r\nHost: x\r\n\r\n".toByteArray()); flush() }
        check(getInputStream().readNBytes(12).toString(Charsets.UTF_8) == "HTTP/1.1 404")
    }

    private fun timedGet(port: Int, path: String): Pair<Int, Long> {
        val started = System.nanoTime()
        val status = get(port, path).status
        return status to (System.nanoTime() - started) / 1_000_000
    }

    @Test fun eightSilentFaviconHoldersDoNotKeepTheNextConnectionFromThePage() {
        val opened = open()
        val holders = (1..MAX_CONNECTIONS).map { answeredHolder(opened.port) }
        try {
            val (status, millis) = timedGet(opened.port, "/${opened.code}")
            assertEquals(200, status)
            assertTrue(millis < CONNECTION_LIFETIME_MILLIS / 2, "took $millis ms")
            assertEquals(emptyList(), outcomes)
        } finally {
            holders.forEach { it.close() }
        }
    }

    @Test fun answeredHoldersRefilledForTwelveSecondsNeverDelayThePage() {
        val opened = open()
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val holders = java.util.concurrent.ConcurrentLinkedQueue<Socket>()
        val refill = Thread {
            /* A new answered-and-silent holder about every 60 ms, the newest eight kept open: far more than the 1.6
               a second needed to keep eight slots filled as each one is freed. */
            while (!stop.get()) {
                runCatching { holders += answeredHolder(opened.port) }
                while (holders.size > MAX_CONNECTIONS) holders.poll()?.close()
                Thread.sleep(60)
            }
        }.apply { isDaemon = true; start() }
        try {
            repeat(24) {
                Thread.sleep(500)
                val (status, millis) = timedGet(opened.port, "/${opened.code}")
                assertEquals(200, status)
                assertTrue(millis < CONNECTION_LIFETIME_MILLIS / 2, "a real request waited $millis ms")
            }
            assertEquals(emptyList(), outcomes)
        } finally {
            stop.set(true)
            refill.join(2_000)
            holders.forEach { it.close() }
        }
    }

    @Test fun aConnectionStillSendingItsRequestIsNotReplacedByAFloodOfSilentOnes() {
        val opened = open()
        connectIdle(opened.port).use { sending ->
            val head = "GET /${opened.code} HTTP/1.1\r\nHost: x\r\n".toByteArray()
            sending.getOutputStream().apply { write(head); flush() }
            awaitTaken(1, bytes = head.size)
            val flood = (1..MAX_CONNECTIONS * 4).map { sent -> connectIdle(opened.port).also { awaitTaken(1 + sent) } }
            try {
                sending.getOutputStream().apply { write("\r\n".toByteArray()); flush() }
                assertEquals("HTTP/1.1 200", sending.getInputStream().readNBytes(12).toString(Charsets.UTF_8))
            } finally {
                flood.forEach { it.close() }
            }
        }
        assertEquals(emptyList(), outcomes)
    }

    @Test fun anIdleConnectionIsCutAtTheDeadlineAndCostsNothing() {
        val opened = open()
        connectIdle(opened.port).use { idle ->
            awaitTaken(1)
            skipped += CONNECTION_LIFETIME_MILLIS
            assertClosedSoon(idle)
        }
        assertEquals(200, get(opened.port, "/${opened.code}").status)
        assertEquals(emptyList(), outcomes)
    }

    private fun assertEndClosesItsSocketsAndTheNextRunStartsFromZero(end: (SignInPortal.Opened, List<Socket>) -> Unit) {
        val first = open()
        val held = (1..3).map { connectIdle(first.port) }
        try {
            awaitTaken(held.size)
            end(first, held)
            held.forEach(::assertClosedSoon)
        } finally {
            held.forEach { it.close() }
        }
        val next = open()
        val speaking = (1..MAX_CONNECTIONS).map { connectSpeaking(next.port) }
        try {
            awaitTaken(MAX_CONNECTIONS, bytes = 1)
            val ninth = connectIdle(next.port)
            assertEquals(-1, ninth.getInputStream().read())
            ninth.close()
        } finally {
            speaking.forEach { it.close() }
        }
    }

    @Test fun anExpiredRunClosesItsSockets() = assertEndClosesItsSocketsAndTheNextRunStartsFromZero { opened, _ ->
        skipped += CODE_LIFETIME.inWholeMilliseconds
        assertEmpty404(get(opened.port, "/${opened.code}"))
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
    }

    @Test fun aRunSpentByWrongGuessesClosesItsSockets() = assertEndClosesItsSocketsAndTheNextRunStartsFromZero { opened, _ ->
        repeat(MAX_WRONG_REQUESTS) { get(opened.port, "/${otherCode(opened.code)}") }
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
    }

    @Test fun aRunEndedByAHandOverClosesItsSockets() = assertEndClosesItsSocketsAndTheNextRunStartsFromZero { opened, _ ->
        assertEquals(204, postToken(opened.port, opened.code, """{"token":"$TOKEN"}""").status)
        assertIs<SignInPortal.Outcome.Token>(outcomes.single())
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
        assertTrue(millis in CONNECTION_LIFETIME_MILLIS - 500L..CONNECTION_LIFETIME_MILLIS + 7_000L, "took $millis ms")
        repeat(MAX_WRONG_REQUESTS - 1) { get(opened.port, "/${otherCode(opened.code)}") }
        assertEquals(listOf<SignInPortal.Outcome>(SignInPortal.Outcome.Expired), outcomes)
    }

    @Test fun aSlowDrippedBodyTimesOut() {
        val opened = open()
        val head = "POST /${opened.code}/token HTTP/1.1\r\nHost: x\r\nContent-Type: application/json\r\nContent-Length: 40\r\n\r\n"
        val (answer, millis) = drip(opened.port, head, "{\"token\":\"abcdefghijklmnopqrstuvwxyz0\"}")
        assertEquals("HTTP/1.1 404", answer)
        assertTrue(millis < CONNECTION_LIFETIME_MILLIS + 7_000L, "took $millis ms")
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
            "POST /$code/token HTTP/1.1\r\nContent-Type: application/json\r\nContent-Length: ${MAX_BODY_BYTES + 1}\r\n\r\n$token",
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

    @Test fun connectionsClosedWithoutAByteCostNothing() {
        val opened = open()
        repeat(MAX_WRONG_REQUESTS * 2) { sent ->
            connectIdle(opened.port).close()
            awaitTaken(sent + 1)
        }
        awaitOpen(0)
        assertEquals(200, get(opened.port, "/${opened.code}").status)
        assertEquals(emptyList(), outcomes)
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
        assertEquals(null, server.open("192.0.2.1" , codePage(testTexts), { deviceSignInPage("Home", "https://music.example.com", "x", it, testTexts) }, links) { outcomes += it })
    }
}
