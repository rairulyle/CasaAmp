package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.session.isPlausibleToken
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** What a portal does with a browser that signs in elsewhere, such as at Home Assistant, and comes back to it. */
interface BrowserLinks {
    /** Shown to a browser that came back. */
    val afterReturn: DeviceSignInPage

    /** Whether a browser that was sent elsewhere may still come back. */
    val awaited: Boolean

    /** Where the browser goes for the method of this number, to come back to `returnAddress`; null if it cannot go. */
    suspend fun start(method: Int, returnAddress: String): String?

    /** What to do once the browser has its answer; null for a return that is not one of this page's. */
    fun returned(secret: String, query: String): (() -> Unit)?
}

/** Hands one sign-in from another device's browser to this app, through a short-lived page on the local network. */
interface SignInPortal {
    class Opened(val port: Int, val code: String)

    sealed interface Outcome {
        class Token(val token: String) : Outcome {
            override fun toString() = "Token(…)"
        }

        data object Expired : Outcome
    }

    /** Serves on [host]; null if it cannot listen there. [front] is what the address without the code shows. [onOutcome] is called at most once, from a server thread. */
    suspend fun open(host: String, front: DeviceSignInPage, page: (code: String) -> DeviceSignInPage, links: BrowserLinks, onOutcome: (Outcome) -> Unit): Opened?

    fun close()
}

const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
const val CODE_LENGTH = 8
const val MAX_WRONG_REQUESTS = 10
const val MAX_CONNECTIONS = 8
const val CONNECTION_LIFETIME_MILLIS = 5_000
private const val START_MILLIS = 4_000L
val CODE_LIFETIME: Duration = 10.minutes

private const val BACKLOG = 8
private val ipv4Literal = Regex("""\d{1,3}(\.\d{1,3}){3}""")

private enum class Route { PAGE, TOKEN, START, RETURN }

/*
 * The page's own rules, on top of those of SmallServer. Only what can test a code costs one of its MAX_WRONG_REQUESTS
 * guesses: a request whose path starts with something code-shaped but is not exactly the page, the token post, a method's
 * link or a return of this page's own for the current code, and anything that sent bytes it could not finish in time or
 * that could not be parsed. A connection that never sends a byte, and a complete request for a path that is not
 * code-shaped (a browser's /favicon.ico, or the front page, which only asks for the code), cost nothing.
 * When the page ends, its port is let go only if no browser was sent elsewhere from it: another app could take the port,
 * and with it the token a browser still brings there. It is then kept for as long as a sign-in elsewhere may take.
 */
class DeviceSignInServer(
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val random: SecureRandom = SecureRandom(),
) : SignInPortal {
    @Volatile private var run: Run? = null

    private fun newCode() = String(CharArray(CODE_LENGTH) { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] })

    override suspend fun open(
        host: String,
        front: DeviceSignInPage,
        page: (code: String) -> DeviceSignInPage,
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
        val started = Run(listener, code, now(), front, page(code), links, onOutcome)
        synchronized(this) { run = started }
        return SignInPortal.Opened(listener.localPort, code)
    }

    override fun close() {
        synchronized(this) { run.also { run = null } }?.shut(keep = null)
    }

    private inner class Run(
        listener: ServerSocket,
        private val code: String,
        private val startedAt: Long,
        private val front: DeviceSignInPage,
        private val page: DeviceSignInPage,
        private val links: BrowserLinks,
        private val onOutcome: (SignInPortal.Outcome) -> Unit,
    ) : Host {
        override val maxConnections = MAX_CONNECTIONS
        override val connectionMillis = CONNECTION_LIFETIME_MILLIS
        override val replacesUnfinished = false
        private val wrong = AtomicInteger()
        private val ended = AtomicBoolean()
        private val server = SmallServer(listener, this, now)

        fun shut(keep: Socket?) {
            if (links.awaited) server.host = Late(server, code, links, now() + CODE_LIFETIME.inWholeMilliseconds) else server.close(keep)
        }

        private fun end(outcome: SignInPortal.Outcome, keep: Socket?) {
            if (ended.compareAndSet(false, true)) finish(outcome, keep)
        }

        /* [keep] is the socket whose answer ended the run. A token is told of even when the run was closed meanwhile: it has
           to be ended. */
        private fun finish(outcome: SignInPortal.Outcome, keep: Socket?) {
            val current = synchronized(this@DeviceSignInServer) { (run === this).also { if (it) run = null } }
            if (current) shut(keep)
            if (current || outcome is SignInPortal.Outcome.Token) onOutcome(outcome)
        }

        override fun lost() {
            if (run === this) end(SignInPortal.Outcome.Expired, keep = null)
        }

        override fun answer(connection: Connection, request: Request?) {
            if (request == null) return wrong(connection)
            if (run !== this) return reply(connection, 404)
            if (now() - startedAt >= CODE_LIFETIME.inWholeMilliseconds) {
                server.respond(connection, 404) { end(SignInPortal.Outcome.Expired, connection.socket) }
                return
            }
            val route = routeOf(request.path, code)
            when {
                request.path == "/" && request.isGet -> cost(connection, server.respond(connection, 200, front))
                route == Route.PAGE && request.isGet -> cost(connection, server.respond(connection, 200, page))
                route == Route.START && request.isGet -> startElsewhere(connection, request)
                route == Route.RETURN && request.isGet -> if (!comeBack(server, links, connection, request)) wrong(connection)
                route == Route.TOKEN && request.method == "POST" -> receiveToken(connection, request)
                !codeShaped(request.path) -> reply(connection, 404)
                else -> wrong(connection)
            }
        }

        private fun reply(connection: Connection, status: Int, headers: List<String> = emptyList()) =
            cost(connection, server.respond(connection, status, headers = headers))

        /* A client that kept sending after its answer pays one guess for the slot it held. */
        private fun cost(connection: Connection, closedInTime: Boolean) {
            if (!closedInTime && wrong.incrementAndGet() >= MAX_WRONG_REQUESTS) end(SignInPortal.Outcome.Expired, connection.socket)
        }

        private fun wrong(connection: Connection) {
            val spent = wrong.incrementAndGet() >= MAX_WRONG_REQUESTS
            server.respond(connection, 404) { if (spent) end(SignInPortal.Outcome.Expired, connection.socket) }
        }

        private fun receiveToken(connection: Connection, request: Request) {
            val type = request.headers["content-type"]?.substringBefore(';')?.trim()?.lowercase()
            val token = if (type == "application/json") tokenOf(request.body) else null
            if (token == null) return wrong(connection)
            if (!ended.compareAndSet(false, true)) {
                server.respond(connection, 404)
                return
            }
            server.respond(connection, 204) { finish(SignInPortal.Outcome.Token(token), connection.socket) }
        }

        private fun startElsewhere(connection: Connection, request: Request) {
            val address = "http://${server.address}:${server.port}/$code/return"
            val target = request.path.substringAfterLast('/').toIntOrNull()?.let { method ->
                runBlocking { withTimeoutOrNull(START_MILLIS) { links.start(method, address) } }
            }
            if (target == null) reply(connection, 404) else reply(connection, 303, listOf("Location: $target"))
        }
    }

    /* After the page: nothing here can be guessed at any more, and a browser that comes back is told so. */
    private class Late(private val server: SmallServer, private val code: String, private val links: BrowserLinks, override val closesAt: Long) : Host {
        override val maxConnections = MAX_CONNECTIONS
        override val connectionMillis = CONNECTION_LIFETIME_MILLIS
        override val replacesUnfinished = true

        override fun answer(connection: Connection, request: Request?) {
            val isReturn = request != null && request.isGet && routeOf(request.path, code) == Route.RETURN
            if (!isReturn || !comeBack(server, links, connection, request)) server.respond(connection, 404)
        }
    }
}

/* Answered as not found, though with a page: some browsers keep no such address in their history, and a server before one-time
   codes puts the token itself in this one. False if it is not a return of this page's. */
private fun comeBack(server: SmallServer, links: BrowserLinks, connection: Connection, request: Request): Boolean {
    val act = links.returned(request.path.substringAfterLast('/'), request.query) ?: return false
    try {
        server.respond(connection, 404, links.afterReturn)
    } finally {
        act()
    }
    return true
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
