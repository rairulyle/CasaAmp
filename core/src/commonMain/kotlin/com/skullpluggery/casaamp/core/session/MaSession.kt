package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.api.reconnectDelay
import com.skullpluggery.casaamp.core.server.ServerAddress
import kotlinx.coroutines.CoroutineScope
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

private val connectTimeout = 10.seconds
private val readyTimeout = 10.seconds
private val logoutTimeout = 5.seconds
private val tokenRejectedCodes = setOf(20, 23)

private class SignInFailure(val error: SignInError) : Exception()

private val StoredSession.prefill get() = Prefill(baseUrl, username)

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

    init {
        scope.launch {
            combine(client.state, current, ::Pair).collectLatest { (connection, session) ->
                if (session?.token != null) follow(connection, session)
            }
        }
    }

    fun start() {
        val stored = store.load()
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
            return signInTo(address, username, password)
        } finally {
            busy.unlock()
        }
    }

    suspend fun signOut() {
        try {
            withTimeoutOrNull(logoutTimeout) { client.call("auth/logout") }
        } catch (_: MaException) {
        } catch (_: NotConnectedException) {
        } finally {
            withContext(NonCancellable) { lock.withLock { endSession(current.value ?: store.load()) } }
        }
    }

    private suspend fun isSignedOut() = lock.withLock { current.value == null && _state.value is SessionState.SignedOut }

    private suspend fun signInTo(address: ServerAddress, username: String, password: String): SignInResult {
        val token = try {
            obtainToken(address, username, password)
        } catch (e: SignInFailure) {
            abandon()
            return SignInResult.Failed(e.error)
        } catch (e: Throwable) {
            abandon()
            throw e
        }
        withContext(NonCancellable) {
            lock.withLock {
                val session = StoredSession(address.baseUrl, username, token)
                store.save(session)
                _state.value = SessionState.Connecting(session.baseUrl, session.username)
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

    private suspend fun obtainToken(address: ServerAddress, username: String, password: String): String {
        client.disconnect()
        client.state.first { it == ConnectionState.Disconnected }
        client.connect(address)
        val connected = withTimeoutOrNull(connectTimeout) {
            client.state.filterIsInstance<ConnectionState.Connected>().first()
        } ?: throw SignInFailure(SignInError.UNREACHABLE)
        if (!isServerSupported(connected.server)) throw SignInFailure(SignInError.SERVER_TOO_OLD)
        val reply = try {
            client.call(
                "auth/login",
                buildJsonObject {
                    put("username", username)
                    put("password", password)
                    put("device_name", deviceName)
                },
            ) as? JsonObject
        } catch (_: NotConnectedException) {
            throw SignInFailure(SignInError.UNREACHABLE)
        } catch (_: MaException) {
            throw SignInFailure(SignInError.FAILED)
        }
        val success = (reply?.get("success") as? JsonPrimitive)?.booleanOrNull
        if (success == false) throw SignInFailure(SignInError.WRONG_CREDENTIALS)
        return reply?.takeIf { success == true }
            ?.let { (it["access_token"] as? JsonPrimitive)?.contentOrNull }
            ?: throw SignInFailure(SignInError.FAILED)
    }

    private suspend fun abandon() = withContext(NonCancellable) {
        lock.withLock {
            client.disconnect()
            _state.value = SessionState.SignedOut(store.load()?.prefill)
        }
    }

    private suspend fun follow(connection: ConnectionState, session: StoredSession) {
        if (connection is ConnectionState.Connected) {
            authenticate(connection, session)
        } else {
            publish(session) { SessionState.Connecting(session.baseUrl, session.username, lastServer()) }
        }
    }

    private suspend fun authenticate(connection: ConnectionState.Connected, session: StoredSession) {
        var attempt = 0
        while (true) {
            try {
                client.call(
                    "auth",
                    buildJsonObject {
                        put("token", session.token)
                        put("device_name", deviceName)
                    },
                )
                publish(session) { SessionState.Ready(connection.server, session.username, connection.seq, session.baseUrl) }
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

    private suspend fun publish(session: StoredSession, state: () -> SessionState) = lock.withLock {
        if (current.value === session) _state.value = state()
    }

    private fun lastServer(): ServerInfo? = when (val state = _state.value) {
        is SessionState.Ready -> state.server
        is SessionState.Connecting -> state.server
        is SessionState.SignedOut -> null
    }

    private fun endSession(session: StoredSession?) {
        session?.let { store.save(it.copy(token = null)) }
        current.value = null
        client.disconnect()
        _state.value = SessionState.SignedOut(session?.prefill)
    }
}
