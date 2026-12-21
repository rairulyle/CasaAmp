package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.session.isPlausibleToken
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.withCharset
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.application.serverConfig
import io.ktor.server.request.contentType
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.slf4j.helpers.NOPLogger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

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
val CODE_LIFETIME: Duration = 10.minutes

/* Bounds on what one device on the network can make this port hold. CIO already refuses a header line
   over 8 KB; these cap the whole request head and the calls handled at once. */
private const val MAX_HEAD_BYTES = 8 * 1024
private const val MAX_CALLS_AT_ONCE = 4
private const val IDLE_SECONDS = 5
private val BODY_TIMEOUT = 5.seconds
private val FLUSH_TIME = 300.milliseconds

private const val FAVICON = "/favicon.ico"

private class Run(val code: String, val startedAt: Long, val page: DeviceSignInPage, val onOutcome: (SignInPortal.Outcome) -> Unit) {
    val wrong = AtomicInteger()
    val inFlight = AtomicInteger()
    val ended = AtomicBoolean()
}

private enum class Route { PAGE, TOKEN }

/*
 * Every answer is final and nothing about a request is ever logged: its path holds the code and its
 * body the token. Any request that is not exactly the page or the token post for the current code counts
 * as a wrong guess, whatever its method or shape, except a browser's automatic favicon request.
 */
class DeviceSignInServer(
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val random: SecureRandom = SecureRandom(),
) : SignInPortal {
    private val stopper = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    @Volatile private var run: Run? = null

    private fun newCode() = String(CharArray(CODE_LENGTH) { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] })

    override suspend fun open(host: String, page: (code: String) -> DeviceSignInPage, onOutcome: (SignInPortal.Outcome) -> Unit): SignInPortal.Opened? {
        close()
        val code = newCode()
        val started = Run(code, now(), page(code), onOutcome)
        /* A failed bind surfaces in the engine's own coroutines; uncaught there, it would crash the app. */
        val config = serverConfig(applicationEnvironment { log = NOPLogger.NOP_LOGGER }) {
            parentCoroutineContext = CoroutineExceptionHandler { _, _ -> }
            module { module() }
        }
        val server = embeddedServer(
            CIO,
            config,
            configure = {
                connector {
                    this.host = host
                    port = 0
                }
                connectionIdleTimeoutSeconds = IDLE_SECONDS
                shutdownGracePeriod = 0
                shutdownTimeout = 500
            },
        )
        return try {
            server.startSuspend(wait = false)
            val port = server.engine.resolvedConnectors().first().port
            synchronized(this) {
                engine = server
                run = started
            }
            SignInPortal.Opened(port, code)
        } catch (e: Exception) {
            server.stop(0, 0)
            /* A failed bind arrives as the engine's own cancellation, not as this coroutine's. */
            currentCoroutineContext().ensureActive()
            null
        }
    }

    override fun close() {
        val stopping = synchronized(this) {
            run = null
            engine.also { engine = null }
        }
        stopping?.stop(gracePeriodMillis = 0, timeoutMillis = 500)
    }

    private fun end(ending: Run, outcome: SignInPortal.Outcome) {
        if (ending.ended.compareAndSet(false, true)) finish(ending, outcome)
    }

    private fun finish(ending: Run, outcome: SignInPortal.Outcome) {
        val stopping = synchronized(this) {
            if (run !== ending) return@synchronized null
            run = null
            engine.also { engine = null }
        }
        ending.onOutcome(outcome)
        /* Stopping at once would cut off the answer that ended the run before it reaches the browser. */
        stopper.launch {
            delay(FLUSH_TIME)
            stopping?.stop(gracePeriodMillis = 0, timeoutMillis = 500)
        }
    }

    private fun Application.module() {
        intercept(ApplicationCallPipeline.Call) {
            try {
                answer(call)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                runCatching { call.empty(HttpStatusCode.BadRequest) }
            }
            finish()
        }
    }

    private suspend fun answer(call: ApplicationCall) {
        val current = run ?: return call.empty(HttpStatusCode.NotFound)
        if (current.inFlight.incrementAndGet() > MAX_CALLS_AT_ONCE) {
            current.inFlight.decrementAndGet()
            return call.empty(HttpStatusCode.ServiceUnavailable)
        }
        try {
            answer(call, current)
        } finally {
            current.inFlight.decrementAndGet()
        }
    }

    private suspend fun answer(call: ApplicationCall, current: Run) {
        if (now() - current.startedAt >= CODE_LIFETIME.inWholeMilliseconds) {
            try {
                return call.empty(HttpStatusCode.NotFound)
            } finally {
                end(current, SignInPortal.Outcome.Expired)
            }
        }
        val method = call.request.httpMethod
        val path = call.request.path()
        if (method == HttpMethod.Get && path == FAVICON) return call.empty(HttpStatusCode.NotFound)
        val route = routeOf(path, current.code)
        val allowed = when (route) {
            Route.PAGE -> method == HttpMethod.Get
            Route.TOKEN -> method == HttpMethod.Post
            null -> false
        }
        /* The body is read, within its bounds, before any answer: closing on unread data resets the
           connection, and the browser would lose the answer. */
        val body = bodyOf(call)
        if (!allowed || body == null || headBytes(call) > MAX_HEAD_BYTES) return wrong(call, current)
        when (route) {
            Route.PAGE -> call.page(current.page)
            Route.TOKEN -> receiveToken(call, current, body)
            null -> Unit
        }
    }

    private suspend fun bodyOf(call: ApplicationCall): ByteArray? {
        val declared = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        if (declared != null && declared > MAX_TOKEN_BODY_BYTES) return null
        val body = withTimeoutOrNull(BODY_TIMEOUT) { call.receiveChannel().readRemaining(MAX_TOKEN_BODY_BYTES + 1L).readByteArray() }
        return body?.takeIf { it.size <= MAX_TOKEN_BODY_BYTES }
    }

    private suspend fun wrong(call: ApplicationCall, current: Run) {
        val spent = current.wrong.incrementAndGet() >= MAX_WRONG_REQUESTS
        try {
            call.empty(HttpStatusCode.NotFound)
        } finally {
            if (spent) end(current, SignInPortal.Outcome.Expired)
        }
    }

    private suspend fun receiveToken(call: ApplicationCall, current: Run, body: ByteArray) {
        if (!call.request.contentType().match(ContentType.Application.Json)) return wrong(call, current)
        val token = tokenOf(body) ?: return wrong(call, current)
        if (!current.ended.compareAndSet(false, true)) return call.empty(HttpStatusCode.NotFound)
        try {
            call.empty(HttpStatusCode.NoContent)
        } finally {
            finish(current, SignInPortal.Outcome.Token(token))
        }
    }

    private fun tokenOf(body: ByteArray): String? {
        val json = runCatching { Json.parseToJsonElement(body.decodeToString(throwOnInvalidSequence = true)) as? JsonObject }.getOrNull()
        val token = (json?.takeIf { it.keys == setOf("token") }?.get("token") as? JsonPrimitive)?.takeIf { it.isString }?.content
        return token?.takeIf(::isPlausibleToken)
    }

    private fun routeOf(path: String, code: String): Route? {
        val parts = path.split('/')
        if (parts.firstOrNull() != "") return null
        return when {
            parts.size == 2 && sameCode(parts[1], code) -> Route.PAGE
            parts.size == 3 && parts[2] == "token" && sameCode(parts[1], code) -> Route.TOKEN
            else -> null
        }
    }

    private fun sameCode(candidate: String, code: String) = MessageDigest.isEqual(candidate.toByteArray(), code.toByteArray())

    private fun headBytes(call: ApplicationCall) =
        call.request.local.uri.length + call.request.headers.entries().sumOf { (name, values) -> values.sumOf { name.length + it.length + 4 } }

    private suspend fun ApplicationCall.page(page: DeviceSignInPage) {
        guard()
        response.header("Content-Security-Policy", page.contentSecurityPolicy)
        response.header("Referrer-Policy", "no-referrer")
        response.header("X-Frame-Options", "DENY")
        respond(TextContent(page.html, ContentType.Text.Html.withCharset(Charsets.UTF_8)))
    }

    private suspend fun ApplicationCall.empty(status: HttpStatusCode) {
        guard()
        respondBytes(ByteArray(0), status = status)
    }

    private fun ApplicationCall.guard() {
        response.header(HttpHeaders.CacheControl, "no-store")
        response.header("X-Content-Type-Options", "nosniff")
    }
}
