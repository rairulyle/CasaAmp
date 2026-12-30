package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.session.isPlausibleToken
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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

/** What a portal does with a browser that signs in elsewhere, such as at Home Assistant, and comes back to it. */
interface BrowserLinks {
    /** Shown to a browser that came back. */
    val afterReturn: DeviceSignInPage

    /** Where the browser goes for the method of this number, to come back to `returnAddress`; null if it cannot go. */
    suspend fun start(method: Int, returnAddress: String): String?

    /** What to do once the browser has its answer; null for a return that is not this sign-in's. */
    fun returned(secret: String, query: String): (() -> Unit)?
}

/** Hands one sign-in from a browser to this app, through a short-lived page: another device's browser on the local network, or this device's own. */
interface SignInPortal {
    class Opened(val port: Int, val code: String)

    sealed interface Outcome {
        class Token(val token: String) : Outcome {
            override fun toString() = "Token(…)"
        }

        data object Expired : Outcome
    }

    /** Serves on [host]; null if it cannot listen there. Without a [page] it only takes a browser back. [onOutcome] is called at
     *  most once, from a server thread. */
    suspend fun open(host: String, page: (code: String) -> DeviceSignInPage?, links: BrowserLinks, onOutcome: (Outcome) -> Unit): Opened?

    fun close()
}

const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
const val CODE_LENGTH = 8
const val MAX_WRONG_REQUESTS = 10
const val MAX_TOKEN_BODY_BYTES = 8 * 1024
const val MAX_CONNECTIONS = 8
const val MAX_HEAD_BYTES = 8 * 1024
const val MAX_HEADERS = 32
const val CONNECTION_LIFETIME_MILLIS = 5_000
private const val START_MILLIS = 4_000L
val CODE_LIFETIME: Duration = 10.minutes

private const val BACKLOG = 8
private const val DRAIN_BYTES = 16 * 1024
const val DRAIN_MILLIS = 500
private const val SWEEP_MILLIS = 250
private val ipv4Literal = Regex("""\d{1,3}(\.\d{1,3}){3}""")
private val headerName = Regex("""[!#$%&'*+.^_`|~0-9A-Za-z-]+""")
private val digits = Regex("""\d{1,9}""")

private class Connection(val socket: Socket, val acceptedAt: Long) {
    val deadline = acceptedAt + CONNECTION_LIFETIME_MILLIS

    @Volatile var spoke = false

    @Volatile var answered = false
}

private class Run(
    val listener: ServerSocket,
    val code: String,
    val startedAt: Long,
    val page: DeviceSignInPage?,
    val links: BrowserLinks,
    val onOutcome: (SignInPortal.Outcome) -> Unit,
) {
    val wrong = AtomicInteger()
    val ended = AtomicBoolean()
    val connections: MutableSet<Connection> = ConcurrentHashMap.newKeySet()
}

private class Request(val method: String, val path: String, val query: String, val headers: Map<String, String>, val body: ByteArray) {
    val isGet get() = method == "GET" && body.isEmpty()
}

private class Refused : Exception()

private enum class Route { PAGE, TOKEN, START, RETURN }

/*
 * A deliberately small HTTP/1.1 listener, so nothing one device on the network does can hold it:
 * - at most MAX_CONNECTIONS sockets; when all are taken, a newcomer replaces the oldest connection that has
 *   already been answered, else the oldest that has not sent a byte (a browser's spare connection, or a silent
 *   hold); a connection still sending its request is never replaced, and the newcomer is closed at once if
 *   every slot holds one. So a slot can be held without cost only while no one else wants it;
 * - every connection lives at most CONNECTION_LIFETIME_MILLIS from accept to close, whatever it sends or
 *   leaves unread: reads time out at the deadline, and the accept loop closes any socket past it, which also
 *   ends a write the client never reads;
 * - after its answer a connection waits at most DRAIN_MILLIS for the client to close;
 * - one request per connection, GET or POST only, a head of at most 8 KB and MAX_HEADERS lines, a POST body
 *   only with a Content-Length of at most 8 KB;
 * - when a run ends for any reason, every socket it accepted is closed.
 * Only what can test a code costs one of its MAX_WRONG_REQUESTS guesses: a request whose path starts with
 * something code-shaped but is not exactly the page, the token post, a method's link or this sign-in's own return
 * for the current code, and anything
 * that sent bytes it could not finish in time or that could not be parsed. A connection that never sends a
 * byte, and a complete request for a path that is not code-shaped (a browser's /favicon.ico), cost nothing.
 * Nothing about a request is ever logged: its path holds the code, its body the token.
 */
class DeviceSignInServer(
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val random: SecureRandom = SecureRandom(),
) : SignInPortal {
    @Volatile private var run: Run? = null

    private fun newCode() = String(CharArray(CODE_LENGTH) { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] })

    override suspend fun open(
        host: String,
        page: (code: String) -> DeviceSignInPage?,
        links: BrowserLinks,
        onOutcome: (SignInPortal.Outcome) -> Unit,
    ): SignInPortal.Opened? {
        close()
        if (!ipv4Literal.matches(host)) return null
        val listener = try {
            ServerSocket(0, BACKLOG, InetAddress.getByName(host))
        } catch (_: IOException) {
            return null
        }
        val code = newCode()
        val started = Run(listener, code, now(), page(code), links, onOutcome)
        synchronized(this) { run = started }
        thread(isDaemon = true, name = "casaamp-sign-in") { accept(started) }
        return SignInPortal.Opened(listener.localPort, code)
    }

    override fun close() {
        val stopping = synchronized(this) { run.also { run = null } } ?: return
        shut(stopping, keep = null)
    }

    private fun shut(stopping: Run, keep: Socket?) {
        runCatching { stopping.listener.close() }
        stopping.connections.filter { it.socket !== keep }.forEach { runCatching { it.socket.close() } }
    }

    private fun end(ending: Run, outcome: SignInPortal.Outcome, keep: Socket?) {
        if (ending.ended.compareAndSet(false, true)) finish(ending, outcome, keep)
    }

    /* [keep] is the socket whose answer ended the run: it closes itself once that answer is out. */
    private fun finish(ending: Run, outcome: SignInPortal.Outcome, keep: Socket?) {
        val current = synchronized(this) { (run === ending).also { if (it) run = null } }
        shut(ending, keep)
        if (current) ending.onOutcome(outcome)
    }

    private fun accept(current: Run) {
        runCatching { current.listener.soTimeout = SWEEP_MILLIS }
        while (true) {
            val socket = try {
                current.listener.accept()
            } catch (_: SocketTimeoutException) {
                sweep(current)
                continue
            } catch (_: IOException) {
                if (run === current) end(current, SignInPortal.Outcome.Expired, keep = null)
                return
            }
            try {
                sweep(current)
                admit(current, socket)
            } catch (_: Throwable) {
                runCatching { socket.close() }
            }
        }
    }

    private fun sweep(current: Run) {
        val time = now()
        current.connections.filter { time > it.deadline }.forEach { runCatching { it.socket.close() } }
    }

    private fun admit(current: Run, socket: Socket) {
        if (run !== current) return socket.close()
        if (current.connections.size >= MAX_CONNECTIONS) {
            val held = current.connections.toList()
            val replaced = held.filter { it.answered }.minByOrNull { it.acceptedAt }
                ?: held.filterNot { it.spoke }.minByOrNull { it.acceptedAt }
                ?: return socket.close()
            current.connections -= replaced
            runCatching { replaced.socket.close() }
        }
        val connection = Connection(socket, now())
        current.connections += connection
        thread(isDaemon = true, name = "casaamp-sign-in-request") {
            try {
                serve(connection, current)
            } catch (_: Exception) {
            } finally {
                current.connections -= connection
                runCatching { socket.close() }
            }
        }
    }

    private fun serve(connection: Connection, current: Run) {
        val socket = connection.socket
        val request = try {
            read(connection)
        } catch (_: Refused) {
            return wrong(connection, current)
        } catch (_: IOException) {
            return if (connection.spoke) wrong(connection, current) else Unit
        }
        if (run !== current) return respond(connection, 404)
        if (now() - current.startedAt >= CODE_LIFETIME.inWholeMilliseconds) {
            return respond(connection, 404) { end(current, SignInPortal.Outcome.Expired, socket) }
        }
        val route = routeOf(request.path, current.code)
        when {
            route == Route.PAGE && request.isGet && current.page != null -> respond(connection, 200, current.page, current)
            route == Route.START && request.isGet && current.page != null -> startElsewhere(connection, current, request)
            route == Route.RETURN && request.isGet -> comeBack(connection, current, request)
            route == Route.TOKEN && request.method == "POST" -> receiveToken(connection, current, request)
            !codeShaped(request.path) -> respond(connection, 404, current = current)
            else -> wrong(connection, current)
        }
    }

    private fun read(connection: Connection): Request {
        val input = BufferedInputStream(connection.socket.getInputStream(), 1024)
        val head = ByteArrayOutputStream()
        var tail = 0
        while (tail != 0x0d0a0d0a) {
            val byte = readByte(connection, input)
            connection.spoke = true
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
        body.indices.forEach { body[it] = readByte(connection, input).toByte() }
        return Request(method, target.substringBefore('?'), target.substringAfter('?', ""), headers, body)
    }

    private fun readByte(connection: Connection, input: InputStream): Int {
        val left = connection.deadline - now()
        if (left <= 0) throw SocketTimeoutException()
        connection.socket.soTimeout = left.toInt()
        val byte = input.read()
        if (byte < 0) throw IOException("closed")
        return byte
    }

    private fun wrong(connection: Connection, current: Run) {
        val spent = current.wrong.incrementAndGet() >= MAX_WRONG_REQUESTS
        respond(connection, 404) { if (spent) end(current, SignInPortal.Outcome.Expired, connection.socket) }
    }

    private fun receiveToken(connection: Connection, current: Run, request: Request) {
        val type = request.headers["content-type"]?.substringBefore(';')?.trim()?.lowercase()
        val token = if (type == "application/json") tokenOf(request.body) else null
        if (token == null) return wrong(connection, current)
        if (!current.ended.compareAndSet(false, true)) return respond(connection, 404)
        respond(connection, 204) { finish(current, SignInPortal.Outcome.Token(token), connection.socket) }
    }

    private fun startElsewhere(connection: Connection, current: Run, request: Request) {
        val address = "http://${current.listener.inetAddress.hostAddress}:${current.listener.localPort}/${current.code}/return"
        val target = request.path.substringAfterLast('/').toIntOrNull()?.let { method ->
            runBlocking { withTimeoutOrNull(START_MILLIS) { current.links.start(method, address) } }
        }
        if (target == null) respond(connection, 404, current = current) else respond(connection, 303, headers = listOf("Location: $target"), current = current)
    }

    /* Answered as not found, though with a page: browsers keep no such address in their history, and a server before one-time
       codes puts the token itself in this one. */
    private fun comeBack(connection: Connection, current: Run, request: Request) {
        val act = current.links.returned(request.path.substringAfterLast('/'), request.query) ?: return wrong(connection, current)
        respond(connection, 404, current.links.afterReturn, current)
        act()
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
            parts.size == 4 && parts[2] == "with" && sameCode(parts[1], code) -> Route.START
            parts.size == 4 && parts[2] == "return" && sameCode(parts[1], code) -> Route.RETURN
            else -> null
        }
    }

    /* Whether the path could be a try at a code at all: its first segment is CODE_LENGTH characters of the alphabet. */
    private fun codeShaped(path: String): Boolean {
        val first = path.removePrefix("/").substringBefore('/')
        return first.length == CODE_LENGTH && first.all { it in CODE_ALPHABET }
    }

    private fun sameCode(candidate: String, code: String) = MessageDigest.isEqual(candidate.toByteArray(), code.toByteArray())

    private fun respond(connection: Connection, status: Int, page: DeviceSignInPage, current: Run) = respond(
        connection,
        status,
        page.html.toByteArray(),
        listOf(
            "Content-Type: text/html; charset=utf-8",
            "Content-Security-Policy: ${page.contentSecurityPolicy}",
            "Referrer-Policy: no-referrer",
            "X-Frame-Options: DENY",
        ),
        current = current,
    )

    private fun head(status: Int, length: Int, headers: List<String>): ByteArray {
        val reason = when (status) {
            200 -> "OK"
            204 -> "No Content"
            303 -> "See Other"
            else -> "Not Found"
        }
        return buildString {
            append("HTTP/1.1 $status $reason\r\n")
            (headers + listOf("Cache-Control: no-store", "X-Content-Type-Options: nosniff", "Content-Length: $length", "Connection: close"))
                .forEach { append(it).append("\r\n") }
            append("\r\n")
        }.toByteArray()
    }

    /*
     * Settles what the answer decides (a spent code, a delivered token) before writing it, then waits, at most
     * DRAIN_MILLIS and never past the deadline, for the client to close: closing on bytes the client sent after its
     * request would reset the connection and could lose the answer. A client that is still sending when that
     * wait ends has held its slot for nothing and pays one guess for it, when [current] is given.
     */
    private fun respond(
        connection: Connection,
        status: Int,
        body: ByteArray = ByteArray(0),
        headers: List<String> = emptyList(),
        current: Run? = null,
        settle: () -> Unit = {},
    ) {
        val socket = connection.socket
        settle()
        try {
            socket.getOutputStream().apply {
                write(head(status, body.size, headers))
                write(body)
                flush()
            }
            connection.answered = true
            socket.shutdownOutput()
        } catch (_: IOException) {
            return
        }
        val drained = drain(connection)
        if (current != null && drained != 0) heldTooLong(current, connection.socket)
    }

    /* Reads what the client still sends until it closes; returns 0 if it closed in time, else what it sent. */
    private fun drain(connection: Connection): Int {
        val socket = connection.socket
        var drained = 0
        return try {
            val input = socket.getInputStream()
            val buffer = ByteArray(1024)
            val until = minOf(connection.deadline, now() + DRAIN_MILLIS)
            while (drained <= DRAIN_BYTES) {
                val left = until - now()
                if (left <= 0) return drained
                socket.soTimeout = left.toInt()
                val read = input.read(buffer)
                if (read < 0) return 0
                drained += read
            }
            drained
        } catch (_: SocketTimeoutException) {
            drained
        } catch (_: IOException) {
            0
        }
    }

    private fun heldTooLong(current: Run, socket: Socket) {
        if (current.wrong.incrementAndGet() >= MAX_WRONG_REQUESTS) end(current, SignInPortal.Outcome.Expired, socket)
    }
}
