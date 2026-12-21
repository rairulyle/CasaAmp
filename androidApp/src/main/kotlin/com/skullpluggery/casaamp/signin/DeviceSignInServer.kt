package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.session.isPlausibleToken
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** Hands one sign-in token from another device's browser to this app, through a short-lived page on the local network. */
interface SignInPortal {
    class Opened(val port: Int, val code: String)

    sealed interface Outcome {
        class Token(val token: String) : Outcome {
            override fun toString() = "Token(…)"
        }

        data object Expired : Outcome
    }

    /** Serves on [host]; null if it cannot listen there. [onOutcome] is called at most once, from a server thread. */
    suspend fun open(host: String, page: (code: String) -> DeviceSignInPage, onOutcome: (Outcome) -> Unit): Opened?

    fun close()
}

const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
const val CODE_LENGTH = 8
const val MAX_WRONG_REQUESTS = 10
const val MAX_TOKEN_BODY_BYTES = 8 * 1024
const val MAX_CONNECTIONS = 8
const val MAX_HEAD_BYTES = 8 * 1024
const val MAX_HEADERS = 32
const val REQUEST_TIMEOUT_MILLIS = 5_000
val CODE_LIFETIME: Duration = 10.minutes

private const val FAVICON = "/favicon.ico"
private const val BACKLOG = 8
private const val DRAIN_MILLIS = 200
private const val DRAIN_BYTES = 16 * 1024
private val ipv4Literal = Regex("""\d{1,3}(\.\d{1,3}){3}""")
private val headerName = Regex("""[!#$%&'*+.^_`|~0-9A-Za-z-]+""")
private val digits = Regex("""\d{1,9}""")

private class Run(
    val listener: ServerSocket,
    val code: String,
    val startedAt: Long,
    val page: DeviceSignInPage,
    val onOutcome: (SignInPortal.Outcome) -> Unit,
) {
    val wrong = AtomicInteger()
    val connections = AtomicInteger()
    val ended = AtomicBoolean()
    val sockets: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
}

private fun elapsed() = System.nanoTime() / 1_000_000

private class Request(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray)

private class Refused : Exception()

private enum class Route { PAGE, TOKEN }

/*
 * A deliberately small HTTP/1.1 listener, so every resource one device on the network can make it hold is
 * bounded: at most MAX_CONNECTIONS sockets (more are closed at once), one request per connection with a 5 s
 * deadline for its whole head and body, a head of at most 8 KB and MAX_HEADERS lines, and only GET or POST with
 * a Content-Length. Anything that is not exactly the page or the token post for the current code, including a
 * connection that sends nothing in time or cannot be parsed, counts as a wrong guess (a browser's automatic
 * favicon request excepted). Nothing about a request is ever logged: its path holds the code, its body the token.
 */
class DeviceSignInServer(
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val random: SecureRandom = SecureRandom(),
) : SignInPortal {
    @Volatile private var run: Run? = null

    private fun newCode() = String(CharArray(CODE_LENGTH) { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] })

    override suspend fun open(host: String, page: (code: String) -> DeviceSignInPage, onOutcome: (SignInPortal.Outcome) -> Unit): SignInPortal.Opened? {
        close()
        if (!ipv4Literal.matches(host)) return null
        val listener = try {
            ServerSocket(0, BACKLOG, InetAddress.getByName(host))
        } catch (_: IOException) {
            return null
        }
        val code = newCode()
        val started = Run(listener, code, now(), page(code), onOutcome)
        synchronized(this) { run = started }
        thread(isDaemon = true, name = "casaamp-sign-in") { accept(started) }
        return SignInPortal.Opened(listener.localPort, code)
    }

    override fun close() {
        val stopping = synchronized(this) { run.also { run = null } } ?: return
        shut(stopping)
    }

    private fun shut(stopping: Run) {
        runCatching { stopping.listener.close() }
        stopping.sockets.forEach { runCatching { it.close() } }
    }

    private fun end(ending: Run, outcome: SignInPortal.Outcome) {
        if (ending.ended.compareAndSet(false, true)) finish(ending, outcome)
    }

    private fun finish(ending: Run, outcome: SignInPortal.Outcome) {
        val current = synchronized(this) { (run === ending).also { if (it) run = null } }
        runCatching { ending.listener.close() }
        if (current) ending.onOutcome(outcome)
    }

    private fun accept(current: Run) {
        while (true) {
            val socket = try {
                current.listener.accept()
            } catch (_: IOException) {
                return
            }
            if (current.connections.incrementAndGet() > MAX_CONNECTIONS || run !== current) {
                current.connections.decrementAndGet()
                runCatching { socket.close() }
                continue
            }
            current.sockets += socket
            thread(isDaemon = true, name = "casaamp-sign-in-request") {
                try {
                    serve(socket, current)
                } catch (_: Exception) {
                } finally {
                    current.sockets -= socket
                    current.connections.decrementAndGet()
                    runCatching { socket.close() }
                }
            }
        }
    }

    private fun serve(socket: Socket, current: Run) {
        val deadline = elapsed() + REQUEST_TIMEOUT_MILLIS
        val request = try {
            read(socket, deadline)
        } catch (_: Refused) {
            return wrong(socket, current)
        } catch (_: SocketTimeoutException) {
            return wrong(socket, current)
        } catch (_: IOException) {
            return wrong(socket, current, answer = false)
        }
        if (run !== current) return respond(socket, 404)
        if (now() - current.startedAt >= CODE_LIFETIME.inWholeMilliseconds) {
            return respond(socket, 404) { end(current, SignInPortal.Outcome.Expired) }
        }
        if (request.method == "GET" && request.path == FAVICON && request.body.isEmpty()) return respond(socket, 404)
        when (routeOf(request.path, current.code)) {
            Route.PAGE -> if (request.method == "GET" && request.body.isEmpty()) page(socket, current.page) else wrong(socket, current)
            Route.TOKEN -> if (request.method == "POST") receiveToken(socket, current, request) else wrong(socket, current)
            null -> wrong(socket, current)
        }
    }

    private fun read(socket: Socket, deadline: Long): Request {
        val input = BufferedInputStream(socket.getInputStream(), 1024)
        val head = ByteArrayOutputStream()
        var tail = 0
        while (tail != 0x0d0a0d0a) {
            val byte = readByte(socket, input, deadline)
            head.write(byte)
            tail = (tail shl 8) or byte
            if (head.size() > MAX_HEAD_BYTES) throw Refused()
        }
        val lines = head.toByteArray().decodeToString(throwOnInvalidSequence = false).removeSuffix("\r\n\r\n").split("\r\n")
        val parts = lines.first().split(' ')
        if (parts.size != 3 || parts[2] != "HTTP/1.1" && parts[2] != "HTTP/1.0") throw Refused()
        val (method, target) = parts
        if (method != "GET" && method != "POST" || !target.startsWith("/")) throw Refused()
        val fields = lines.drop(1)
        if (fields.size > MAX_HEADERS) throw Refused()
        val headers = mutableMapOf<String, String>()
        fields.forEach { line ->
            val name = line.substringBefore(':', "")
            if (!headerName.matches(name)) throw Refused()
            val key = name.lowercase()
            if (key in headers && (key == "content-length" || key == "content-type" || key == "host")) throw Refused()
            headers[key] = line.substringAfter(':').trim()
        }
        if ("transfer-encoding" in headers) throw Refused()
        val length = headers["content-length"]?.let { if (digits.matches(it)) it.toInt() else throw Refused() }
        if (method == "POST" && length == null) throw Refused()
        if ((length ?: 0) > MAX_TOKEN_BODY_BYTES) throw Refused()
        val body = ByteArray(length ?: 0)
        body.indices.forEach { body[it] = readByte(socket, input, deadline).toByte() }
        return Request(method, target.substringBefore('?'), headers, body)
    }

    private fun readByte(socket: Socket, input: InputStream, deadline: Long): Int {
        val left = deadline - elapsed()
        if (left <= 0) throw SocketTimeoutException()
        socket.soTimeout = left.toInt()
        val byte = input.read()
        if (byte < 0) throw IOException("closed")
        return byte
    }

    private fun wrong(socket: Socket, current: Run, answer: Boolean = true) {
        val spent = current.wrong.incrementAndGet() >= MAX_WRONG_REQUESTS
        val ending = { if (spent) end(current, SignInPortal.Outcome.Expired) }
        if (answer) respond(socket, 404, afterAnswer = ending) else ending()
    }

    private fun receiveToken(socket: Socket, current: Run, request: Request) {
        val type = request.headers["content-type"]?.substringBefore(';')?.trim()?.lowercase()
        val token = if (type == "application/json") tokenOf(request.body) else null
        if (token == null) return wrong(socket, current)
        if (!current.ended.compareAndSet(false, true)) return respond(socket, 404)
        respond(socket, 204) { finish(current, SignInPortal.Outcome.Token(token)) }
    }

    private fun tokenOf(body: ByteArray): String? {
        val json = runCatching { Json.parseToJsonElement(body.decodeToString(throwOnInvalidSequence = true)) as? JsonObject }.getOrNull()
        val token = (json?.takeIf { it.keys == setOf("token") }?.get("token") as? JsonPrimitive)?.takeIf { it.isString }?.content
        return token?.takeIf(::isPlausibleToken)
    }

    private fun routeOf(path: String, code: String): Route? {
        val parts = path.split('/')
        return when {
            parts.size == 2 && sameCode(parts[1], code) -> Route.PAGE
            parts.size == 3 && parts[2] == "token" && sameCode(parts[1], code) -> Route.TOKEN
            else -> null
        }
    }

    private fun sameCode(candidate: String, code: String) = MessageDigest.isEqual(candidate.toByteArray(), code.toByteArray())

    private fun page(socket: Socket, page: DeviceSignInPage) = respond(
        socket,
        200,
        page.html.toByteArray(),
        listOf(
            "Content-Type: text/html; charset=utf-8",
            "Content-Security-Policy: ${page.contentSecurityPolicy}",
            "Referrer-Policy: no-referrer",
            "X-Frame-Options: DENY",
        ),
    )

    /* Answers and closes; anything the client sent after its request is drained briefly first, so the close
       does not reset the connection before the browser has read the answer. */
    private fun respond(
        socket: Socket,
        status: Int,
        body: ByteArray = ByteArray(0),
        headers: List<String> = emptyList(),
        afterAnswer: () -> Unit = {},
    ) {
        val reason = when (status) {
            200 -> "OK"
            204 -> "No Content"
            else -> "Not Found"
        }
        val head = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            (headers + listOf("Cache-Control: no-store", "X-Content-Type-Options: nosniff", "Content-Length: ${body.size}", "Connection: close"))
                .forEach { append(it).append("\r\n") }
            append("\r\n")
        }
        /* What the answer settles (a spent code, a token) is done before the client sees the end of the answer. */
        try {
            socket.getOutputStream().apply {
                write(head.toByteArray())
                write(body)
                flush()
            }
        } catch (_: IOException) {
        } finally {
            afterAnswer()
        }
        runCatching { socket.shutdownOutput() }
        try {
            socket.soTimeout = DRAIN_MILLIS
            val input = socket.getInputStream()
            val buffer = ByteArray(1024)
            var drained = 0
            while (drained < DRAIN_BYTES) {
                val read = input.read(buffer)
                if (read < 0) break
                drained += read
            }
        } catch (_: IOException) {
        }
    }
}
