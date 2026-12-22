package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.api.reconnectDelay
import com.skullpluggery.casaamp.core.server.ServerAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlin.time.Duration.Companion.seconds

const val MIN_SCHEMA_VERSION = 45
const val MIN_SERVER_VERSION = "2.10.7"

private val versionPrefix = Regex("""^(\d+)\.(\d+)\.(\d+)""")

private fun leadingVersion(version: String): List<Int>? =
    versionPrefix.find(version)?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: return null }

fun isServerSupported(server: ServerInfo): Boolean {
    val version = leadingVersion(server.serverVersion) ?: return false
    val minimum = checkNotNull(leadingVersion(MIN_SERVER_VERSION))
    val comparison = version.zip(minimum).map { (have, need) -> have.compareTo(need) }.firstOrNull { it != 0 } ?: 0
    return server.schemaVersion >= MIN_SCHEMA_VERSION && comparison >= 0
}

@Serializable
data class Prefill(val baseUrl: String, val username: String)

sealed interface SessionState {
    data class SignedOut(val prefill: Prefill? = null) : SessionState
    data class Connecting(val baseUrl: String, val username: String, val server: ServerInfo? = null) : SessionState
    data class Ready(val server: ServerInfo, val username: String, val seq: Int, val baseUrl: String) : SessionState
}

/* The seq of every connection made after this call; the one current at the call is not repeated. */
fun StateFlow<SessionState>.newConnections(): Flow<Int> {
    val current = (value as? SessionState.Ready)?.seq
    return mapNotNull { (it as? SessionState.Ready)?.seq }.distinctUntilChanged().filter { it != current }
}

val SessionState.baseUrl: String
    get() = when (this) {
        is SessionState.Ready -> baseUrl
        is SessionState.Connecting -> baseUrl
        is SessionState.SignedOut -> ""
    }

enum class SignInError { INVALID_ADDRESS, UNREACHABLE, SERVER_TOO_OLD, WRONG_CREDENTIALS, FAILED, BUSY }

sealed interface SignInResult {
    data object Success : SignInResult
    data class Failed(val error: SignInError) : SignInResult
}

enum class ChangeAddressError { INVALID_ADDRESS, UNREACHABLE, SERVER_TOO_OLD, DIFFERENT_SERVER, NOT_ACCEPTED, NOT_SIGNED_IN, BUSY }

sealed interface ChangeAddressResult {
    data object Success : ChangeAddressResult
    data class Failed(val error: ChangeAddressError) : ChangeAddressResult
}

private val connectTimeout = 10.seconds
private val readyTimeout = 10.seconds
private val logoutTimeout = 5.seconds
private val tokenRejectedCodes = setOf(20, 23)

private class SignInFailure(val error: SignInError) : Exception()

/* A token handed over by another device is untrusted until the server accepts it. Music Assistant's
   tokens are JWTs, a few hundred visible ASCII characters; anything else is refused unsent. */
const val MAX_TOKEN_LENGTH = 4096

fun isPlausibleToken(token: String): Boolean = token.length in 1..MAX_TOKEN_LENGTH && token.all { it in '!'..'~' }

private class Grant(val token: String, val username: String, val connection: ConnectionState.Connected, val authenticated: Boolean)

private class ChangeAddressFailure(val error: ChangeAddressError) : Exception()

private fun failed(error: ChangeAddressError) = ChangeAddressResult.Failed(error)

internal val StoredSession.prefill get() = Prefill(baseUrl, username)

/* A token can only be accepted by the server that issued it, which reports the same id at any address. */
private fun isServer(serverId: String?, server: ServerInfo) = !serverId.isNullOrBlank() && server.serverId == serverId

class MaSession(
    private val client: MaClient,
    private val store: SessionStore,
    private val deviceName: String,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.SignedOut())
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /* The signed-in session whose token is authenticated on every new connection. After `start`,
       state is published under `lock` and only while the publisher's session is still this one,
       so a sign-out or rejection is never overwritten by an `auth` reply already in flight. */
    private val current = MutableStateFlow<StoredSession?>(null)
    private val lock = Mutex()
    private val busy = Mutex()

    /* While a new address is checked, the session keeps showing the old server and nothing but
       the check talks to the new one: its token goes out only once, in the check's own `auth`. */
    private val checkingAddress = MutableStateFlow(false)

    /* The running address change; set under `lock` together with taking `busy`, so a sign-out always finds it. */
    private var addressChange: Job? = null

    init {
        scope.launch {
            combine(client.state, current, checkingAddress, ::Triple).collectLatest { (connection, session, checking) ->
                if (!checking && session?.token != null) follow(connection, session)
            }
        }
    }

    fun start() {
        val stored = store.load().active
        val address = stored?.takeIf { it.token != null }?.let { ServerAddress.parse(it.baseUrl) }
        if (stored == null || address == null) {
            _state.value = SessionState.SignedOut(stored?.prefill)
            return
        }
        current.value = stored
        _state.value = SessionState.Connecting(stored.baseUrl, stored.username)
        client.connect(address)
    }

    fun accessToken(): String? = current.value?.token

    suspend fun signIn(addressInput: String, username: String, password: String): SignInResult {
        if (!busy.tryLock()) return SignInResult.Failed(SignInError.BUSY)
        try {
            if (!isSignedOut()) return SignInResult.Failed(SignInError.BUSY)
            val address = ServerAddress.parse(addressInput) ?: return SignInResult.Failed(SignInError.INVALID_ADDRESS)
            return signInTo(address) { connected -> login(connected, username, password) }
        } finally {
            busy.unlock()
        }
    }

    /* For a token another device obtained by signing in to this address: it is sent only on a connection
       opened for that address, and the username is the server's, never the caller's. */
    suspend fun signInWithToken(addressInput: String, token: String): SignInResult {
        if (!busy.tryLock()) return SignInResult.Failed(SignInError.BUSY)
        try {
            if (!isSignedOut()) return SignInResult.Failed(SignInError.BUSY)
            val address = ServerAddress.parse(addressInput) ?: return SignInResult.Failed(SignInError.INVALID_ADDRESS)
            if (!isPlausibleToken(token)) return SignInResult.Failed(SignInError.FAILED)
            return signInTo(address) { connected -> acceptToken(connected, token) }
        } finally {
            busy.unlock()
        }
    }

    suspend fun changeAddress(input: String): ChangeAddressResult = coroutineScope {
        val change = async(start = CoroutineStart.LAZY) { changeAddressTo(input) }
        val claimed = lock.withLock { busy.tryLock().also { if (it) addressChange = change } }
        if (!claimed) {
            change.cancel()
            return@coroutineScope failed(ChangeAddressError.BUSY)
        }
        try {
            change.await()
        } catch (_: CancellationException) {
            ensureActive()
            failed(ChangeAddressError.NOT_SIGNED_IN)
        } finally {
            withContext(NonCancellable) {
                lock.withLock {
                    addressChange = null
                    busy.unlock()
                }
            }
        }
    }

    /* A sign-out never waits for a sign-in, but it ends a running address change first, so the
       change reverts to the old server and the logout revokes the token where it is valid. */
    suspend fun signOut() {
        val (holdsBusy, change) = lock.withLock { if (busy.tryLock()) true to null else false to addressChange }
        try {
            withTimeoutOrNull(logoutTimeout) {
                if (change != null) {
                    change.cancelAndJoin()
                    authenticatedConnection().first()
                }
                client.call("auth/logout", baseUrl = current.value?.baseUrl)
            }
        } catch (_: MaException) {
        } catch (_: NotConnectedException) {
        } finally {
            withContext(NonCancellable) { lock.withLock { endSession(current.value ?: store.load().active) } }
            if (holdsBusy) busy.unlock()
        }
    }

    private fun authenticatedConnection() = combine(state, client.state) { session, connection ->
        connection is ConnectionState.Connected && session is SessionState.Ready &&
            session.seq == connection.seq && session.baseUrl == connection.baseUrl
    }.filter { it }

    private suspend fun changeAddressTo(input: String): ChangeAddressResult {
        val session = lock.withLock { current.value } ?: return failed(ChangeAddressError.NOT_SIGNED_IN)
        val address = ServerAddress.parse(input) ?: return failed(ChangeAddressError.INVALID_ADDRESS)
        if (address.baseUrl == session.baseUrl) return ChangeAddressResult.Success
        return switchTo(address, session)
    }

    private suspend fun isSignedOut() = lock.withLock { current.value == null && _state.value is SessionState.SignedOut }

    private suspend fun signInTo(address: ServerAddress, grant: suspend (ConnectionState.Connected) -> Grant): SignInResult {
        val granted = try {
            grant(open(address))
        } catch (e: SignInFailure) {
            abandon()
            return SignInResult.Failed(e.error)
        } catch (e: Throwable) {
            abandon()
            throw e
        }
        withContext(NonCancellable) {
            lock.withLock {
                val connection = granted.connection
                val session = StoredSession(address.baseUrl, granted.username, granted.token, connection.server.serverId)
                store.save(store.load().activating(session))
                _state.value = if (granted.authenticated && client.state.value == connection) {
                    SessionState.Ready(connection.server, session.username, connection.seq, session.baseUrl)
                } else {
                    SessionState.Connecting(session.baseUrl, session.username)
                }
                current.value = session
            }
        }
        val outcome = withTimeoutOrNull(readyTimeout) {
            state.first { it is SessionState.Ready || it is SessionState.SignedOut }
        }
        return if (outcome is SessionState.SignedOut) {
            SignInResult.Failed(SignInError.FAILED)
        } else {
            SignInResult.Success
        }
    }

    private suspend fun open(address: ServerAddress): ConnectionState.Connected {
        client.disconnect()
        client.state.first { it == ConnectionState.Disconnected }
        client.connect(address)
        val connected = withTimeoutOrNull(connectTimeout) {
            client.state.filterIsInstance<ConnectionState.Connected>().first()
        } ?: throw SignInFailure(SignInError.UNREACHABLE)
        if (!isServerSupported(connected.server)) throw SignInFailure(SignInError.SERVER_TOO_OLD)
        return connected
    }

    private suspend fun login(connected: ConnectionState.Connected, username: String, password: String): Grant {
        val reply = signInCall {
            client.call(
                "auth/login",
                buildJsonObject {
                    put("username", username)
                    put("password", password)
                    put("device_name", deviceName)
                },
            ) as? JsonObject
        }
        val success = (reply?.get("success") as? JsonPrimitive)?.booleanOrNull
        if (success == false) throw SignInFailure(SignInError.WRONG_CREDENTIALS)
        val token = reply?.takeIf { success == true }
            ?.let { (it["access_token"] as? JsonPrimitive)?.contentOrNull }
            ?: throw SignInFailure(SignInError.FAILED)
        return Grant(token, username, connected, authenticated = false)
    }

    private suspend fun acceptToken(connected: ConnectionState.Connected, token: String): Grant {
        val reply = signInCall { client.call("auth", authArgs(token), on = connected) as? JsonObject }
        val username = (reply?.get("user") as? JsonObject)?.username()
            ?: signInCall { (client.call("auth/me", on = connected) as? JsonObject)?.username() }
            ?: throw SignInFailure(SignInError.FAILED)
        return Grant(token, username, connected, authenticated = true)
    }

    private fun JsonObject.username() = (this["username"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private suspend fun <T> signInCall(call: suspend () -> T): T = try {
        call()
    } catch (_: NotConnectedException) {
        throw SignInFailure(SignInError.UNREACHABLE)
    } catch (_: MaException) {
        throw SignInFailure(SignInError.FAILED)
    }

    private suspend fun abandon() = withContext(NonCancellable) {
        lock.withLock {
            client.disconnect()
            _state.value = SessionState.SignedOut(store.load().prefill)
        }
    }

    private suspend fun switchTo(address: ServerAddress, session: StoredSession): ChangeAddressResult {
        val previous = checkNotNull(ServerAddress.parse(session.baseUrl))
        val started = lock.withLock {
            (current.value === session).also { signedIn ->
                if (signedIn) {
                    checkingAddress.value = true
                    client.connect(address)
                }
            }
        }
        if (!started) return failed(ChangeAddressError.NOT_SIGNED_IN)
        val connected = try {
            withTimeoutOrNull(connectTimeout) { tryAddress(address, checkNotNull(session.token), session.serverId) }
                ?: throw ChangeAddressFailure(ChangeAddressError.UNREACHABLE)
        } catch (e: ChangeAddressFailure) {
            return revert(session, previous, e.error)
        } catch (e: Throwable) {
            revert(session, previous, ChangeAddressError.UNREACHABLE)
            throw e
        }
        return withContext(NonCancellable) {
            lock.withLock {
                val signedIn = current.value === session
                if (signedIn) {
                    val moved = session.copy(baseUrl = address.baseUrl)
                    store.save(store.load().updating(session, moved))
                    current.value = moved
                    _state.value = SessionState.Ready(connected.server, moved.username, connected.seq, moved.baseUrl)
                }
                checkingAddress.value = false
                if (signedIn) ChangeAddressResult.Success else failed(ChangeAddressError.NOT_SIGNED_IN)
            }
        }
    }

    private suspend fun tryAddress(address: ServerAddress, token: String, serverId: String?): ConnectionState.Connected {
        val connected = client.state.filterIsInstance<ConnectionState.Connected>().first { it.baseUrl == address.baseUrl }
        if (!isServerSupported(connected.server)) throw ChangeAddressFailure(ChangeAddressError.SERVER_TOO_OLD)
        if (!isServer(serverId, connected.server)) throw ChangeAddressFailure(ChangeAddressError.DIFFERENT_SERVER)
        try {
            client.call("auth", authArgs(token), on = connected)
        } catch (_: MaException) {
            throw ChangeAddressFailure(ChangeAddressError.NOT_ACCEPTED)
        } catch (_: NotConnectedException) {
            throw ChangeAddressFailure(ChangeAddressError.UNREACHABLE)
        }
        return connected
    }

    private suspend fun revert(session: StoredSession, previous: ServerAddress, error: ChangeAddressError) =
        withContext(NonCancellable) {
            lock.withLock {
                val signedIn = current.value === session
                if (signedIn) client.connect(previous)
                checkingAddress.value = false
                failed(if (signedIn) error else ChangeAddressError.NOT_SIGNED_IN)
            }
        }

    private fun authArgs(token: String?) = buildJsonObject {
        put("token", token)
        put("device_name", deviceName)
    }

    private suspend fun follow(connection: ConnectionState, session: StoredSession) {
        when {
            connection !is ConnectionState.Connected ->
                publish(session) { SessionState.Connecting(session.baseUrl, session.username, lastServer()) }
            connection.baseUrl != session.baseUrl -> Unit
            isReadyOn(connection) -> Unit
            else -> authenticate(connection, session)
        }
    }

    private fun isReadyOn(connection: ConnectionState.Connected) =
        (_state.value as? SessionState.Ready)?.let { it.seq == connection.seq && it.baseUrl == connection.baseUrl } == true

    private suspend fun authenticate(connection: ConnectionState.Connected, session: StoredSession) {
        if (session.serverId != null && !isServer(session.serverId, connection.server)) {
            lock.withLock { if (current.value === session) endSession(session) }
            return
        }
        var attempt = 0
        while (true) {
            try {
                client.call("auth", authArgs(session.token), on = connection)
                publish(session) { SessionState.Ready(connection.server, session.username, connection.seq, session.baseUrl) }
                if (session.serverId == null) learnServer(session, connection.server.serverId)
                return
            } catch (e: MaException) {
                if (e.errorCode in tokenRejectedCodes) {
                    lock.withLock { if (current.value === session) endSession(session) }
                    return
                }
            } catch (_: NotConnectedException) {
            }
            delay(reconnectDelay(attempt++))
        }
    }

    /* A session stored before server ids were kept learns its server's id from the first server that accepts its token. */
    private suspend fun learnServer(session: StoredSession, serverId: String) = lock.withLock {
        if (current.value === session && serverId.isNotBlank()) {
            val learned = session.copy(serverId = serverId)
            store.save(store.load().updating(session, learned))
            current.value = learned
        }
    }

    private suspend fun publish(session: StoredSession, state: () -> SessionState) = lock.withLock {
        if (current.value === session) _state.value = state()
    }

    private fun lastServer(): ServerInfo? = when (val state = _state.value) {
        is SessionState.Ready -> state.server
        is SessionState.Connecting -> state.server
        is SessionState.SignedOut -> null
    }

    private fun endSession(session: StoredSession?) {
        session?.let { store.save(store.load().updating(it, it.copy(token = null))) }
        current.value = null
        client.disconnect()
        _state.value = SessionState.SignedOut(session?.prefill)
    }
}
