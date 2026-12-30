package com.skullpluggery.casaamp.signin

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

const val MAX_BODY_BYTES = 8 * 1024
const val MAX_HEAD_BYTES = 8 * 1024
const val MAX_HEADERS = 32
const val DRAIN_MILLIS = 500
private const val DRAIN_BYTES = 16 * 1024
private const val SWEEP_MILLIS = 250
private val headerName = Regex("""[!#$%&'*+.^_`|~0-9A-Za-z-]+""")
private val digits = Regex("""\d{1,9}""")

internal class Connection(val socket: Socket, val acceptedAt: Long, lifetime: Int) {
    val deadline = acceptedAt + lifetime

    @Volatile var spoke = false

    @Volatile var answered = false
}

internal class Request(val method: String, val path: String, val query: String, val headers: Map<String, String>, val body: ByteArray) {
    val isGet get() = method == "GET" && body.isEmpty()
}

private class Refused : Exception()

/** Who answers at a [SmallServer]. */
internal interface Host {
    val maxConnections: Int
    val connectionMillis: Int

    /** Whether, with every slot taken, a newcomer may take that of a connection still sending its request. */
    val replacesUnfinished: Boolean

    /** When the server closes by itself. */
    val closesAt: Long? get() = null

    /** `request` is null for bytes that made none in time. Runs on the connection's own thread; the connection is closed afterwards. */
    fun answer(connection: Connection, request: Request?)

    /** The server cannot take connections, though it was not closed. */
    fun lost() {}
}

/*
 * A deliberately small HTTP/1.1 listener, so nothing one device or app does can hold it:
 * - at most `maxConnections` sockets; when all are taken, a newcomer replaces the oldest connection that has
 *   already been answered, else the oldest that has not sent a byte (a browser's spare connection, or a silent
 *   hold), else, where the host says so, the oldest of all; otherwise the newcomer is closed at once;
 * - every connection lives at most `connectionMillis` from accept to close, whatever it sends or
 *   leaves unread: reads time out at the deadline, and the accept loop closes any socket past it, which also
 *   ends a write the client never reads;
 * - after its answer a connection waits at most DRAIN_MILLIS for the client to close;
 * - one request per connection, GET or POST only, a head of at most 8 KB and MAX_HEADERS lines, a POST body
 *   only with a Content-Length of at most 8 KB.
 * The port outlives the host: another one can take over without a moment in which the port is free.
 * Nothing about a request is ever logged: it may hold a code or a token.
 */
internal class SmallServer(private val listener: ServerSocket, first: Host, private val now: () -> Long) {
    @Volatile var host: Host = first
    private val connections: MutableSet<Connection> = ConcurrentHashMap.newKeySet()

    val port: Int = listener.localPort
    val address: String? = listener.inetAddress.hostAddress
    val isClosed get() = listener.isClosed

    init {
        thread(isDaemon = true, name = "casaamp-sign-in") { accept() }
    }

    /** `keep` is a socket that is still being answered: it closes itself once that answer is out. */
    fun close(keep: Socket? = null) {
        runCatching { listener.close() }
        connections.filter { it.socket !== keep }.forEach { runCatching { it.socket.close() } }
    }

    private fun accept() {
        while (true) {
            val socket = try {
                /* With nothing to watch it sleeps until someone comes: this may go on for as long as the app runs. */
                listener.soTimeout = if (connections.isEmpty() && host.closesAt == null) 0 else SWEEP_MILLIS
                listener.accept()
            } catch (_: SocketTimeoutException) {
                sweep()
                continue
            } catch (_: IOException) {
                if (listener.isClosed) return host.lost()
                host.lost()
                /* Out of file descriptors, for one, which passes. The port must not be let go for that. */
                Thread.sleep(SWEEP_MILLIS.toLong())
                continue
            }
            try {
                sweep()
                admit(socket)
            } catch (_: Throwable) {
                runCatching { socket.close() }
            }
        }
    }

    private fun sweep() {
        val time = now()
        connections.filter { time > it.deadline }.forEach { runCatching { it.socket.close() } }
        if (host.closesAt?.let { time >= it } == true) close()
    }

    private fun admit(socket: Socket) {
        val rules = host
        if (connections.size >= rules.maxConnections) {
            val held = connections.toList()
            val replaced = held.filter { it.answered }.minByOrNull { it.acceptedAt }
                ?: held.filterNot { it.spoke }.minByOrNull { it.acceptedAt }
                ?: held.takeIf { rules.replacesUnfinished }?.minByOrNull { it.acceptedAt }
                ?: return socket.close()
            connections -= replaced
            runCatching { replaced.socket.close() }
        }
        val connection = Connection(socket, now(), rules.connectionMillis)
        connections += connection
        thread(isDaemon = true, name = "casaamp-sign-in-request") {
            try {
                val request = try {
                    read(connection)
                } catch (_: Refused) {
                    null
                } catch (_: IOException) {
                    if (connection.spoke) null else return@thread
                }
                host.answer(connection, request)
            } catch (_: Exception) {
            } finally {
                connections -= connection
                runCatching { socket.close() }
            }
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
        if ((length ?: 0) > MAX_BODY_BYTES) throw Refused()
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

    fun respond(connection: Connection, status: Int, page: DeviceSignInPage, settle: () -> Unit = {}): Boolean = respond(
        connection,
        status,
        page.html.toByteArray(),
        listOf(
            "Content-Type: text/html; charset=utf-8",
            "Content-Security-Policy: ${page.contentSecurityPolicy}",
            "Referrer-Policy: no-referrer",
            "X-Frame-Options: DENY",
        ),
        settle,
    )

    /*
     * Settles what the answer decides (a spent code, a delivered token) before writing it, then waits, at most
     * DRAIN_MILLIS and never past the deadline, for the client to close: closing on bytes the client sent after its
     * request would reset the connection and could lose the answer. False for a client that is still sending when
     * that wait ends: it has held its slot for nothing.
     */
    fun respond(connection: Connection, status: Int, body: ByteArray = ByteArray(0), headers: List<String> = emptyList(), settle: () -> Unit = {}): Boolean {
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
            return true
        }
        return drain(connection) == 0
    }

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
}
