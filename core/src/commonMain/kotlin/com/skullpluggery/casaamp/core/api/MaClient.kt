package com.skullpluggery.casaamp.core.api

import com.skullpluggery.casaamp.core.server.ServerAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    /** `certificateWanted` once the server refused the last attempt for want of a client certificate, `localNetworkWanted`
     *  once the system did because the app may not use the local network, `certificateUntrusted` once the server's own
     *  certificate was not trusted. */
    data class Connecting(
        val attempt: Int,
        val certificateWanted: Boolean = false,
        val localNetworkWanted: Boolean = false,
        val certificateUntrusted: Boolean = false,
    ) : ConnectionState
    data class Connected(val server: ServerInfo, val seq: Int, val baseUrl: String) : ConnectionState
}

/* Music Assistant's InsufficientPermissions. */
private const val INSUFFICIENT_PERMISSIONS = 22

class MaException(val errorCode: Int, val details: String?) : Exception(details) {
    val isPermissionDenied: Boolean get() = errorCode == INSUFFICIENT_PERMISSIONS
}

open class NotConnectedException : Exception()

/* The server did not reply in time, though the connection still stands: it may yet do what was asked. */
class NoReplyException : NotConnectedException()

fun reconnectDelay(attempt: Int): Duration = if (attempt >= 4) 15.seconds else (1 shl attempt).seconds

/* However often a retry is asked for, attempts stay this far apart: as far as after a drop, the soonest the client
   retries on its own, so asking without end costs no more than a connection that keeps dropping. */
private val retryFloor = reconnectDelay(0)

private val helloTimeout = 10.seconds

/* However steadily its chunks arrive, a reply is given up after this. */
private val longestReply = 5.minutes

/* In characters, the chunks of a reply together: room for a playlist of about ten thousand tracks. */
private const val LARGEST_REPLY = 32_000_000

/* A Ktor socket throws CancellationException from its channels on ping timeout or engine
   shutdown; only the caller's own cancellation may escape, anything else counts as a socket failure. */
private suspend fun rethrowIfOwnCancellation(e: Exception) {
    if (e is CancellationException) currentCoroutineContext().ensureActive()
}

class MaClient(
    private val sockets: MaSocketFactory,
    private val scope: CoroutineScope,
    private val callTimeout: Duration = 30.seconds,
    private val watcher: ClientEvents? = null,
    private val errand: Boolean = false,
) {
    private class PendingCall(val firstChunkOnly: Boolean) {
        val reply = CompletableDeferred<JsonElement?>()
        val partials = mutableListOf<JsonArray>()
        var size = 0
        val chunks = Channel<Unit>(Channel.CONFLATED)

        /* False once the reply is complete. */
        suspend fun nextIsChunk(): Boolean = select {
            reply.onAwait { false }
            chunks.onReceive { true }
        }
    }

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<Incoming.Event>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<Incoming.Event> = _events.asSharedFlow()

    private data class Target(val address: ServerAddress, val round: Int = 0)

    private enum class Ending { NEVER_CONNECTED, CERTIFICATE_WANTED, LOCAL_NETWORK_WANTED, CERTIFICATE_UNTRUSTED, DROPPED }

    private val desired = MutableStateFlow<Target?>(null)
    private val retries = Channel<Unit>(Channel.CONFLATED)
    private var seq = 0

    /* Guards `open` and `pending` together: a pending call exists only while `open` is set, so a
       call registered before a drop is always failed by it and a call made after sees no socket. */
    private val lock = Mutex()
    private var open: MaSocket? = null
    private var openBaseUrl: String? = null
    private var openSeq: Int? = null
    @Volatile private var guarded = false
    @Volatile private var clearedSeq: Int? = null
    private val pending = mutableMapOf<String, PendingCall>()

    init {
        scope.launch {
            desired.collectLatest { target ->
                if (target == null) _state.value = ConnectionState.Disconnected else runLoop(target.address)
            }
        }
    }

    fun connect(address: ServerAddress) {
        desired.update { if (it?.address == address) it else Target(address) }
    }

    /** Drops the connection, if any, and connects to the same address afresh. */
    fun reconnect() = desired.update { it?.copy(round = it.round + 1) }

    /** Something changed that may bring the server within reach, such as a network that appeared: a wait for the next
     *  attempt ends now. Never touches a connection or an attempt under way; if that attempt fails, the next follows soon. */
    fun retryNow() {
        retries.trySend(Unit)
    }

    fun disconnect() {
        desired.value = null
    }

    /* For a short errand to another server, or as another user, that leaves this client's connection alone: the
       second client's connection is closed when `errand` ends. */
    suspend fun <T> withSecondClient(errand: suspend (MaClient) -> T): T = coroutineScope {
        val job = Job(coroutineContext.job)
        try {
            errand(MaClient(sockets, this + job, callTimeout, watcher, errand = true))
        } finally {
            job.cancel()
        }
    }

    /** From now on a call that names no connection is sent only on one that was cleared; until then it fails as if there were none. */
    fun guard() {
        guarded = true
    }

    /** `connection` leads to the right server and is signed in there. */
    fun clear(connection: ConnectionState.Connected) {
        clearedSeq = connection.seq
    }

    /* With `baseUrl`, the call is sent only on a connection opened for that address; with `on`, only on that very
       connection. This keeps a token from reaching a server the user did not ask for, or one whose identity was
       checked on an earlier connection to the same address. */
    suspend fun call(
        command: String,
        args: JsonObject? = null,
        baseUrl: String? = null,
        on: ConnectionState.Connected? = null,
        timeout: Duration? = null,
    ): JsonElement? = (exchange(command, args, timeout ?: callTimeout, baseUrl, on = on) {} ?: throw NoReplyException()).result

    /* For a reply the server sends in chunks: the first chunk, or the whole reply when it fits in one. The
       server has no way to stop a reply, so the chunks after the first are dropped as they arrive. */
    suspend fun callFirstChunk(command: String, args: JsonObject? = null): JsonElement? =
        (exchange(command, args, callTimeout, baseUrl = null, firstChunkOnly = true) {} ?: throw NoReplyException()).result

    suspend fun verify(timeout: Duration = 3.seconds): Boolean = try {
        exchange("time", null, timeout, baseUrl = null, on = state.value as? ConnectionState.Connected) { socket -> runCatching { socket.close() } } != null
    } catch (_: MaException) {
        true
    } catch (_: NotConnectedException) {
        false
    }

    private class Answer(val result: JsonElement?)

    private suspend fun exchange(
        command: String,
        args: JsonObject?,
        timeout: Duration,
        baseUrl: String?,
        firstChunkOnly: Boolean = false,
        on: ConnectionState.Connected? = null,
        onSilence: suspend (MaSocket) -> Unit,
    ): Answer? {
        watcher ?: return send(command, args, timeout, baseUrl, firstChunkOnly, on, onSilence)
        val start = TimeSource.Monotonic.markNow()
        var outcome: CallOutcome = CallOutcome.GivenUp
        watcher.calling(command, args)
        try {
            return send(command, args, timeout, baseUrl, firstChunkOnly, on, onSilence)
                .also { outcome = if (it == null) CallOutcome.NoReply else CallOutcome.Answered }
        } catch (e: MaException) {
            outcome = CallOutcome.Refused(e.errorCode, refusalReasonOf(e.details))
            throw e
        } catch (e: NotConnectedException) {
            outcome = CallOutcome.NoConnection
            throw e
        } finally {
            watcher.called(command, outcome, start.elapsedNow())
        }
    }

    // withTimeoutOrNull, not withTimeout: a caller's own timeout must reach the caller, not become NotConnectedException.
    private suspend fun send(
        command: String,
        args: JsonObject?,
        timeout: Duration,
        baseUrl: String?,
        firstChunkOnly: Boolean,
        on: ConnectionState.Connected?,
        onSilence: suspend (MaSocket) -> Unit,
    ): Answer? {
        val messageId = Uuid.random().toString()
        val call = PendingCall(firstChunkOnly)
        val socket = lock.withLock {
            open?.takeIf { isFor(baseUrl, on) }?.also { pending[messageId] = call }
        } ?: throw NotConnectedException()
        try {
            val answer = withTimeoutOrNull(maxOf(timeout, longestReply)) {
                var chunkCame = withTimeoutOrNull(timeout) {
                    sendOrFail(socket, encodeCommand(messageId, command, args))
                    call.nextIsChunk()
                }
                while (chunkCame == true) chunkCame = withTimeoutOrNull(timeout) { call.nextIsChunk() }
                if (chunkCame == null) null else Answer(call.reply.await())
            }
            if (answer == null) onSilence(socket)
            return answer
        } finally {
            withContext(NonCancellable) { lock.withLock { pending.remove(messageId) } }
        }
    }

    private fun isFor(baseUrl: String?, on: ConnectionState.Connected?) =
        (baseUrl == null || baseUrl == openBaseUrl) &&
            if (on == null) !guarded || clearedSeq == openSeq else on.seq == openSeq && on.baseUrl == openBaseUrl

    private suspend fun sendOrFail(socket: MaSocket, text: String) {
        try {
            socket.send(text)
        } catch (e: Exception) {
            rethrowIfOwnCancellation(e)
            throw NotConnectedException()
        }
    }

    private suspend fun runLoop(address: ServerAddress) {
        var attempt = 0
        var last: Ending? = null
        while (true) {
            _state.value = ConnectionState.Connecting(attempt, last == Ending.CERTIFICATE_WANTED, last == Ending.LOCAL_NETWORK_WANTED, last == Ending.CERTIFICATE_UNTRUSTED)
            if (attempt > 0) awaitRetry(reconnectDelay(attempt - 1))
            retries.tryReceive()
            val ending = runSession(address)
            attempt = if (ending == Ending.DROPPED) 1 else attempt + 1
            last = ending
        }
    }

    private suspend fun awaitRetry(wait: Duration) {
        delay(retryFloor)
        withTimeoutOrNull(wait - retryFloor) { retries.receive() }
    }

    private suspend fun runSession(address: ServerAddress): Ending {
        val socket = try {
            sockets.open(address.wsUrl)
        } catch (_: ClientCertificateRequiredException) {
            failed(ConnectionFailure(ConnectionTrouble.CERTIFICATE_WANTED))
            return Ending.CERTIFICATE_WANTED
        } catch (_: LocalNetworkDeniedException) {
            failed(ConnectionFailure(ConnectionTrouble.LOCAL_NETWORK_DENIED))
            return Ending.LOCAL_NETWORK_WANTED
        } catch (e: Exception) {
            rethrowIfOwnCancellation(e)
            val failure = connectionFailureOf(e)
            failed(failure)
            return if (failure.trouble == ConnectionTrouble.CERTIFICATE_UNTRUSTED) Ending.CERTIFICATE_UNTRUSTED else Ending.NEVER_CONNECTED
        }
        var connected = false
        try {
            coroutineScope {
                val frames = socket.incoming.mapNotNull { text -> parseIncoming(text)?.let { Received(it, text.length) } }.produceIn(this)
                val hello = withTimeoutOrNull(helloTimeout) {
                    frames.receiveAsFlow().map { it.frame }.filterIsInstance<Incoming.Hello>().firstOrNull()
                }
                if (hello == null) {
                    frames.cancel()
                    failed(ConnectionFailure(ConnectionTrouble.NO_GREETING))
                    return@coroutineScope
                }
                val opened = lock.withLock {
                    open = socket
                    openBaseUrl = address.baseUrl
                    (++seq).also { openSeq = it }
                }
                connected = true
                _state.value = ConnectionState.Connected(hello.server, opened, address.baseUrl)
                frames.receiveAsFlow().collect { dispatch(it.frame, it.size) }
                failed(ConnectionFailure(ConnectionTrouble.CLOSED))
            }
        } catch (e: Exception) {
            rethrowIfOwnCancellation(e)
            failed(connectionFailureOf(e, otherwise = ConnectionTrouble.DROPPED))
        } finally {
            withContext(NonCancellable) {
                lock.withLock {
                    open = null
                    openBaseUrl = null
                    openSeq = null
                    pending.values.forEach { it.reply.completeExceptionally(NotConnectedException()) }
                    pending.clear()
                }
                runCatching { socket.close() }
            }
        }
        return if (connected) Ending.DROPPED else Ending.NEVER_CONNECTED
    }

    private fun failed(failure: ConnectionFailure) {
        watcher?.failed(failure, errand)
    }

    private class Received(val frame: Incoming, val size: Int)

    private suspend fun dispatch(frame: Incoming, size: Int) {
        when (frame) {
            is Incoming.Event -> _events.tryEmit(frame)
            is Incoming.Result -> lock.withLock {
                val call = pending[frame.messageId] ?: return@withLock
                when {
                    frame.partial && call.firstChunkOnly -> call.reply.complete(frame.result)
                    frame.partial && call.size + size > LARGEST_REPLY -> {
                        call.partials.clear()
                        call.reply.completeExceptionally(MaException(INVALID_DATA, details = null))
                    }
                    frame.partial -> {
                        call.size += size
                        (frame.result as? JsonArray)?.let(call.partials::add)
                        call.chunks.trySend(Unit)
                    }
                    call.partials.isEmpty() -> call.reply.complete(frame.result)
                    else -> call.reply.complete(JsonArray(call.partials.flatten() + (frame.result as? JsonArray).orEmpty()))
                }
            }
            is Incoming.Failure -> lock.withLock {
                pending[frame.messageId]?.reply?.completeExceptionally(MaException(frame.errorCode, frame.details))
            }
            is Incoming.Hello -> Unit
        }
    }
}
