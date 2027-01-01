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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

const val MIN_SCHEMA_VERSION = 45
const val MIN_SERVER_VERSION = "2.10.7"

private val versionPrefix = Regex("""^(\d+)\.(\d+)\.(\d+)""")

private fun leadingVersion(version: String): List<Int>? =
    versionPrefix.find(version)?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: return null }

fun isServerSupported(server: ServerInfo): Boolean =
    server.schemaVersion >= MIN_SCHEMA_VERSION && server.isAtLeast(MIN_SERVER_VERSION)

internal fun ServerInfo.isAtLeast(minimum: String): Boolean {
    val version = leadingVersion(serverVersion) ?: return false
    val comparison = version.zip(checkNotNull(leadingVersion(minimum))).map { (have, need) -> have.compareTo(need) }.firstOrNull { it != 0 } ?: 0
    return comparison >= 0
}

@Serializable
data class Prefill(val baseUrl: String, val username: String)

/* An account as the app may see it: whether it has a token, never the token. `active` is the one used last. */
data class Account(
    val id: String,
    val baseUrl: String,
    val username: String,
    val displayName: String?,
    val avatarUrl: String?,
    val signedIn: Boolean,
    val active: Boolean,
    val clientCertificate: String? = null,
    val signInMark: SignInMark? = null,
) {
    val name: String get() = displayName ?: username
}

private fun StoredAccounts.listed(): List<Account> = accounts.map {
    Account(it.id, it.baseUrl, it.username, it.displayName, it.avatarUrl, signedIn = it.token != null, active = it.id == activeId, it.clientCertificate, it.signedIn)
}

sealed interface SessionState {
    data class SignedOut(val prefill: Prefill? = null) : SessionState
    /** `certificateWanted` while the server refuses the connection for want of a client certificate it accepts,
     *  `localNetworkWanted` while the system does because the app may not use the local network, `certificateUntrusted`
     *  while the server's own certificate is not trusted. */
    data class Connecting(
        val baseUrl: String,
        val username: String,
        val server: ServerInfo? = null,
        val certificateWanted: Boolean = false,
        val localNetworkWanted: Boolean = false,
        val certificateUntrusted: Boolean = false,
    ) : SessionState
    data class Ready(val server: ServerInfo, val username: String, val seq: Int, val baseUrl: String) : SessionState
}

/* The seq of every connection made after this call; the one current at the call is not repeated. */
fun StateFlow<SessionState>.newConnections(): Flow<Int> {
    val current = (value as? SessionState.Ready)?.seq
    return mapNotNull { (it as? SessionState.Ready)?.seq }.distinctUntilChanged().filter { it != current }
}

/* When what one account showed must be forgotten. A slow collector can miss the signed out a switch passes
   through, but not that another account is active. */
fun accountEnds(state: Flow<SessionState>, accounts: Flow<List<Account>>): Flow<Unit> = merge(
    state.map { it is SessionState.SignedOut }.distinctUntilChanged().filter { it },
    accounts.map { listed -> listed.firstOrNull { it.active }?.id }.distinctUntilChanged().drop(1),
).map {}

val SessionState.baseUrl: String
    get() = when (this) {
        is SessionState.Ready -> baseUrl
        is SessionState.Connecting -> baseUrl
        is SessionState.SignedOut -> ""
    }

enum class SignInError { INVALID_ADDRESS, UNREACHABLE, CLIENT_CERTIFICATE, LOCAL_NETWORK, CERTIFICATE_UNTRUSTED, SERVER_TOO_OLD, WRONG_CREDENTIALS, TOKEN_REJECTED, FAILED, BUSY }

sealed interface SignInResult {
    data object Success : SignInResult
    data class Failed(val error: SignInError) : SignInResult
}

enum class ChangeAddressError { INVALID_ADDRESS, UNREACHABLE, CLIENT_CERTIFICATE, LOCAL_NETWORK, CERTIFICATE_UNTRUSTED, SERVER_TOO_OLD, NOT_ENCRYPTED, DIFFERENT_SERVER, NOT_ACCEPTED, NOT_SIGNED_IN, BUSY }

sealed interface ChangeAddressResult {
    data object Success : ChangeAddressResult
    data class Failed(val error: ChangeAddressError) : ChangeAddressResult
}

/** Hears of every sign-in, and of every switch to an account kept here, for which `method` is null. */
interface SignInEvents {
    fun begun(method: SignInMethod?, addressInput: String)

    /** Null when it was cancelled. */
    fun ended(result: SignInResult?)
}

private val connectTimeout = 10.seconds
private val readyTimeout = 10.seconds
private val revokeTimeout = 5.seconds
private const val INVALID_TOKEN = 23
private val tokenRejectedCodes = setOf(20, INVALID_TOKEN)

private class SignInFailure(val error: SignInError) : Exception()

/* A token handed over by another device is untrusted until the server accepts it. Music Assistant's
   tokens are JWTs, a few hundred visible ASCII characters; anything else is refused unsent. */
const val MAX_TOKEN_LENGTH = 4096

fun isPlausibleToken(token: String): Boolean = token.length in 1..MAX_TOKEN_LENGTH && token.all { it in '!'..'~' }

/* `resumed` is the stored account a switch started from; null for a new sign-in. */
private class Grant(
    val session: StoredSession,
    val connection: ConnectionState.Connected,
    val authenticated: Boolean,
    val resumed: StoredSession? = null,
)

private class User(val username: String?, val displayName: String?, val avatarUrl: String?)

private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun userOf(json: JsonObject) = User(json.text("username"), json.text("display_name"), json.text("avatar_url"))

private fun JsonElement?.user(): User? = ((this as? JsonObject)?.get("user") as? JsonObject)?.let(::userOf)

private class Accepted(val server: ServerInfo, val user: User?)

/* Ends as soon as a certificate or the local network is wanted, or the server's certificate is not trusted: trying again
   would only fail again. */
private suspend fun MaClient.settled(): ConnectionState =
    state.first { it is ConnectionState.Connected || it.certificateWanted || it.localNetworkWanted || it.certificateUntrusted }

private val ConnectionState.certificateWanted get() = this is ConnectionState.Connecting && certificateWanted
private val ConnectionState.localNetworkWanted get() = this is ConnectionState.Connecting && localNetworkWanted
private val ConnectionState.certificateUntrusted get() = this is ConnectionState.Connecting && certificateUntrusted

private class ChangeAddressFailure(val error: ChangeAddressError) : Exception()

private fun failed(error: ChangeAddressError) = ChangeAddressResult.Failed(error)

private val StoredSession.endsWithItsAccount get() = signedIn?.method != SignInMethod.ACCESS_TOKEN

/* The server says the same of a token that was never one, has run out or was taken back. */
private val SignInMethod.refusal get() = if (this == SignInMethod.ACCESS_TOKEN) SignInError.TOKEN_REJECTED else SignInError.FAILED

internal val StoredSession.prefill get() = Prefill(baseUrl, username)

/* A token can only be accepted by the server that issued it, which reports the same id at any address. */
private fun isServer(serverId: String?, server: ServerInfo) = !serverId.isNullOrBlank() && server.serverId == serverId

/* For a connection opened for the session's own address. A session stored before server ids were kept learns its
   server's id from the first server that accepts its token there. */
private fun StoredSession.mayGoTo(server: ServerInfo) =
    if (serverId == null) server.serverId.isNotBlank() else isServer(serverId, server)

private fun StoredSession.learned(user: User?, server: ServerInfo) = copy(
    serverId = serverId ?: server.serverId,
    displayName = if (user == null) displayName else user.displayName,
    avatarUrl = if (user == null) avatarUrl else user.avatarUrl,
)

class MaSession(
    private val client: MaClient,
    private val store: SessionStore,
    private val deviceName: String,
    private val scope: CoroutineScope,
    private val now: (() -> Long)? = null,
    private val watcher: SignInEvents? = null,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.SignedOut())
    val state: StateFlow<SessionState> = _state.asStateFlow()
    val connectionNotice: StateFlow<ConnectionNotice?> = state.connectionNotices().stateIn(scope, SharingStarted.Eagerly, null)

    private val certificates = AddressCertificates()

    private val _accounts = MutableStateFlow(emptyList<Account>())
    val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    /* Empty when no account is active. */
    val accountId: String get() = accounts.value.firstOrNull { it.active }?.id.orEmpty()

    /* The signed-in session whose token is authenticated on every new connection. After `start`,
       state is published under `lock` and only while the publisher's session is still this one,
       so a sign-out or rejection is never overwritten by an `auth` reply already in flight. */
    private val current = MutableStateFlow<StoredSession?>(null)
    private val lock = Mutex()
    private val busy = Mutex()

    /* The running address change; set under `lock` together with taking `busy`, so a sign-out always finds it. */
    private var addressChange: Job? = null

    init {
        client.guard()
        scope.launch {
            combine(client.state, current, ::Pair).collectLatest { (connection, session) ->
                if (session?.token != null) follow(connection, session)
            }
        }
    }

    fun start(autoSignIn: Boolean = true) {
        val stored = store.load()
        publishAccounts(stored)
        val session = stored.active?.takeIf { autoSignIn && it.token != null }
        val address = session?.let { ServerAddress.parse(it.baseUrl) }
        if (session == null || address == null) {
            _state.value = SessionState.SignedOut(stored.prefill)
            return
        }
        current.value = session
        _state.value = SessionState.Connecting(session.baseUrl, session.username)
        client.connect(address)
    }

    /* For a connection to `baseUrl`: null once the session in use is at another address, so a caller still working
       from an earlier state never takes one account's token to another's server. */
    fun accessToken(baseUrl: String): String? = current.value?.takeIf { it.baseUrl == baseUrl }?.token

    /** The client certificate to present at `endpoint` (see [ServerAddress.tlsEndpoint]), by its name in the device's store. */
    fun certificateFor(endpoint: String): String? = certificates.aliasFor(endpoint)

    /** For a server not signed in to yet: its accounts take the certificate over once a sign-in there succeeds. */
    fun chooseCertificate(addressInput: String, alias: String) {
        ServerAddress.parse(addressInput)?.tlsEndpoint?.let { certificates.choose(it, alias) }
    }

    /** Changes the certificate of the server in use, or removes it with null, and connects anew. */
    suspend fun changeCertificate(alias: String?) = lock.withLock {
        val session = current.value ?: return@withLock
        val endpoint = session.tlsEndpoint ?: return@withLock
        certificates.forgetChoice(endpoint)
        save(store.load().presenting(endpoint, alias))
        current.value = session.copy(clientCertificate = alias)
        client.reconnect()
    }

    /** The app may use the local network from now on: what waited for that is tried again at once. */
    fun localNetworkAllowed() {
        if ((state.value as? SessionState.Connecting)?.localNetworkWanted == true) client.reconnect()
    }

    suspend fun signIn(addressInput: String, username: String, password: String): SignInResult =
        told(SignInMethod.PASSWORD, addressInput) { signInAs(addressInput, username, password) }

    /* A session that is gone back to afterwards is no part of the sign-in that is told of. */
    private suspend fun told(method: SignInMethod?, addressInput: String, signIn: suspend () -> SignInResult): SignInResult {
        var result: SignInResult? = null
        watcher?.begun(method, addressInput)
        try {
            return signIn().also { result = it }
        } finally {
            watcher?.ended(result)
        }
    }

    private suspend fun signInAs(addressInput: String, username: String, password: String): SignInResult {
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
       opened for that address, to the server `serverId` that was found there before, and the username is the
       server's, never the caller's. */
    suspend fun signInWithToken(addressInput: String, serverId: String, token: String, method: SignInMethod = SignInMethod.ANOTHER_DEVICE): SignInResult = try {
        told(method, addressInput) { acceptedToken(addressInput, serverId, token, method) }
    } finally {
        if (method != SignInMethod.ACCESS_TOKEN && store.load().accounts.none { it.token == token }) discardToken(addressInput, serverId, token)
    }

    /* Ends a sign-in another device made for this one and that is not used here: nobody else could end it. */
    fun discardToken(addressInput: String, serverId: String, token: String) {
        val address = ServerAddress.parse(addressInput) ?: return
        if (isPlausibleToken(token)) scope.launch { revoke(StoredSession(address.baseUrl, username = "", token, serverId)) }
    }

    private suspend fun acceptedToken(addressInput: String, serverId: String, token: String, method: SignInMethod): SignInResult {
        if (!busy.tryLock()) return SignInResult.Failed(SignInError.BUSY)
        try {
            if (!isSignedOut()) return SignInResult.Failed(SignInError.BUSY)
            val address = ServerAddress.parse(addressInput) ?: return SignInResult.Failed(SignInError.INVALID_ADDRESS)
            if (!isPlausibleToken(token)) return SignInResult.Failed(method.refusal)
            return signInTo(address) { connected -> acceptToken(connected, serverId, token, method) }
        } finally {
            busy.unlock()
        }
    }

    /* Switches to a stored account. The session before it ends without revoking its token, and state passes through
       signed out, so everything that forgets on a sign-out forgets on a switch. When the switch fails or is cancelled
       before the new account is the one in use, the account it left is signed in to again before this returns, and
       `onReturning` hears why and to which account; if that fails too, nobody is signed in. An account that was only
       reconnecting goes on doing so. */
    suspend fun use(accountId: String, onReturning: (SignInError, returningTo: String) -> Unit = { _, _ -> }): SignInResult {
        if (!busy.tryLock()) return SignInResult.Failed(SignInError.BUSY)
        var left: StoredSession? = null
        var wasReady = false
        try {
            val session = lock.withLock {
                if (current.value?.id == accountId) return SignInResult.Success
                store.load().find(accountId)?.takeIf { it.token != null }
            }
            val address = session?.let { ServerAddress.parse(it.baseUrl) } ?: return SignInResult.Failed(SignInError.FAILED)
            lock.withLock {
                left = current.value
                wasReady = _state.value is SessionState.Ready
                endSession(session.prefill)
            }
            val result = told(method = null, address.baseUrl) { resumeAt(address, session, onAdopted = { left = null }) }
            left?.let { account -> if (result is SignInResult.Failed) onReturning(result.error, account.id) }
            return result
        } finally {
            when (val account = left) {
                null -> busy.unlock()
                // On the session's own scope, so a caller that is gone does not leave it signed out.
                else -> scope.launch { returnTo(account, wasReady) }.join()
            }
        }
    }

    /* Called with `busy` held, which it frees. */
    private suspend fun returnTo(left: StoredSession, wasReady: Boolean) {
        try {
            val session = lock.withLock { if (current.value == null) store.load().find(left.id) else null }?.takeIf { it.token != null } ?: return
            val address = ServerAddress.parse(session.baseUrl) ?: return
            if (wasReady) {
                resumeAt(address, session)
                return
            }
            client.state.first { it == ConnectionState.Disconnected }
            lock.withLock {
                if (current.value != null) return
                current.value = session
                _state.value = SessionState.Connecting(session.baseUrl, session.username)
                client.connect(address)
            }
        } finally {
            busy.unlock()
        }
    }

    /* `acceptUnencrypted` is the user's own answer to NOT_ENCRYPTED, which only asks: nothing was connected to yet. */
    suspend fun changeAddress(input: String, acceptUnencrypted: Boolean = false): ChangeAddressResult = coroutineScope {
        val change = async(start = CoroutineStart.LAZY) { changeAddressTo(input, acceptUnencrypted) }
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

    /* Removes the account in use. A sign-out never waits for a sign-in, but it ends a running address change first,
       so the logout revokes the token at the address the session is left with. With the change ended another account
       can be switched to before the logout is sent: that session is then left alone, and the token is revoked on a
       connection of its own. */
    suspend fun signOut() {
        val account = current.value ?: return lock.withLock { endSession(store.load().prefill) }
        interrupting { change ->
            try {
                withTimeoutOrNull(revokeTimeout) {
                    change?.cancelAndJoin()
                    /* The account is checked after the connection is read, so the connection is never the next account's.
                       It names the address: a change that has just been made moved the account to a new one. */
                    val connection = if (change == null) {
                        (client.state.value as? ConnectionState.Connected)?.takeIf { isInUse(account) }
                    } else {
                        connectionOf(account)
                    }
                    if (connection != null && account.endsWithItsAccount) client.call("auth/logout", on = connection)
                }
            } catch (_: MaException) {
            } catch (_: NotConnectedException) {
            } finally {
                withContext(NonCancellable) {
                    lock.withLock {
                        val running = current.value?.takeIf { isInUse(account) }
                        val left = store.load().without(running ?: account)
                        save(left)
                        // On the session's own scope: the switch ends the screen that asked for the sign-out, and its scope.
                        if (running != null) endSession(left.prefill) else scope.launch { revoke(account) }
                    }
                }
            }
        }
    }

    private fun isInUse(account: StoredSession) = current.value?.isSameAccount(account) == true

    /* The connection `account` is signed in on, once it is; null when another account took its place. */
    private suspend fun connectionOf(account: StoredSession): ConnectionState.Connected? =
        combine(state, client.state, current, ::Triple)
            .first { (state, connection, session) ->
                !isInUse(account) || (isReadyOn(state, connection) && state.baseUrl == session?.baseUrl)
            }
            .let { (_, connection) -> (connection as? ConnectionState.Connected)?.takeIf { isInUse(account) } }

    private fun isReadyOn(session: SessionState, connection: ConnectionState) =
        connection is ConnectionState.Connected && session is SessionState.Ready &&
            session.seq == connection.seq && session.baseUrl == connection.baseUrl

    /* Ends the running session without revoking its token, for signing in to another account: to the signed-out
       account `accountId`, or to a new one, which is offered the address last used. */
    suspend fun leave(accountId: String? = null) = interrupting { change ->
        try {
            change?.cancelAndJoin()
        } finally {
            withContext(NonCancellable) {
                lock.withLock {
                    val stored = store.load()
                    endSession(stored.find(accountId)?.prefill ?: stored.prefill?.copy(username = ""))
                }
            }
        }
    }

    /* The account is gone from this device before its server is asked to revoke the token, so a server that cannot
       be reached never keeps it here. */
    suspend fun remove(accountId: String) {
        if (current.value?.id == accountId) return signOut()
        val removed = lock.withLock {
            val stored = store.load()
            stored.find(accountId)?.also { account ->
                val left = stored.without(account)
                save(left)
                if (left.accounts.isEmpty()) _state.value = SessionState.SignedOut(left.prefill)
            }
        }
        removed?.let { revoke(it) }
    }

    /* Another account may be signed in, so this uses a connection of its own, opened for the removed account's address. */
    private suspend fun revoke(session: StoredSession) {
        val address = ServerAddress.parse(session.baseUrl)
        if (session.token == null || address == null || !session.endsWithItsAccount) return
        certificates.lending(address.tlsEndpoint, session.clientCertificate) {
            withTimeoutOrNull(revokeTimeout) {
                client.withSecondClient { second ->
                    second.connect(address)
                    val connected = second.settled() as? ConnectionState.Connected ?: return@withSecondClient
                    if (!session.mayGoTo(connected.server)) return@withSecondClient
                    try {
                        second.auth(session.token, connected)
                        second.call("auth/logout", on = connected)
                    } catch (_: MaException) {
                    } catch (_: NotConnectedException) {
                    }
                }
            }
        }
    }

    /* Runs `action` whatever else is under way, with the running address change, if any, for it to end. */
    private suspend fun interrupting(action: suspend (addressChange: Job?) -> Unit) {
        val (holdsBusy, change) = lock.withLock { if (busy.tryLock()) true to null else false to addressChange }
        try {
            action(change)
        } finally {
            if (holdsBusy) busy.unlock()
        }
    }

    private suspend fun changeAddressTo(input: String, acceptUnencrypted: Boolean): ChangeAddressResult {
        val session = lock.withLock { current.value } ?: return failed(ChangeAddressError.NOT_SIGNED_IN)
        val address = ServerAddress.parse(input) ?: return failed(ChangeAddressError.INVALID_ADDRESS)
        if (address.baseUrl == session.baseUrl) return ChangeAddressResult.Success
        if (!acceptUnencrypted && ServerAddress.parse(session.baseUrl)?.needsConsentToMoveTo(address) != false) return failed(ChangeAddressError.NOT_ENCRYPTED)
        return switchTo(address, session)
    }

    private suspend fun isSignedOut() = lock.withLock { current.value == null && _state.value is SessionState.SignedOut }

    private suspend fun resumeAt(address: ServerAddress, session: StoredSession, onAdopted: () -> Unit = {}): SignInResult =
        signInTo(address, limit = connectTimeout, onAdopted) { connected -> resume(connected, session) }

    /* `onAdopted` is called once the new session is the one in use, whatever becomes of its connection. */
    private suspend fun signInTo(
        address: ServerAddress,
        limit: Duration = Duration.INFINITE,
        onAdopted: () -> Unit = {},
        grant: suspend (ConnectionState.Connected) -> Grant,
    ): SignInResult {
        val granted = try {
            withTimeoutOrNull(limit) { grant(open(address)) } ?: throw SignInFailure(SignInError.UNREACHABLE)
        } catch (e: SignInFailure) {
            abandon()
            return SignInResult.Failed(e.error)
        } catch (e: Throwable) {
            abandon()
            throw e
        }
        val kept = withContext(NonCancellable) {
            lock.withLock {
                val connection = granted.connection
                val session = granted.session.copy(clientCertificate = certificates.aliasFor(address.tlsEndpoint))
                val stored = store.load()
                /* A stored account that was removed while it was being switched to stays removed. */
                if (granted.resumed != null && stored.find(granted.resumed.id) == null) return@withLock false
                save(stored.activating(session).presenting(address.tlsEndpoint, session.clientCertificate))
                /* It is the same server, at an address that works now; the replaced sign-in's own may be why it was replaced. */
                stored.sameAs(session)?.takeIf { it.token != session.token }?.let { replaced ->
                    scope.launch { revoke(session.copy(token = replaced.token, signedIn = replaced.signedIn)) }
                }
                // Before the state: whoever sees Ready may ask for the token at once.
                current.value = session
                onAdopted()
                _state.value = if (granted.authenticated && client.state.value == connection) {
                    client.clear(connection)
                    SessionState.Ready(connection.server, session.username, connection.seq, session.baseUrl)
                } else {
                    SessionState.Connecting(session.baseUrl, session.username)
                }
                true
            }
        }
        if (!kept) {
            abandon()
            return SignInResult.Failed(SignInError.FAILED)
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
            client.settled().let { state ->
                state as? ConnectionState.Connected ?: throw SignInFailure(
                    when {
                        state.certificateWanted -> SignInError.CLIENT_CERTIFICATE
                        state.certificateUntrusted -> SignInError.CERTIFICATE_UNTRUSTED
                        else -> SignInError.LOCAL_NETWORK
                    },
                )
            }
        } ?: throw SignInFailure(SignInError.UNREACHABLE)
        if (!isServerSupported(connected.server)) throw SignInFailure(SignInError.SERVER_TOO_OLD)
        // Without an id nothing could tell later whether the token still goes to the server that issued it.
        if (connected.server.serverId.isBlank()) throw SignInFailure(SignInError.FAILED)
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
                on = connected,
            ) as? JsonObject
        }
        val success = (reply?.get("success") as? JsonPrimitive)?.booleanOrNull
        if (success == false) throw SignInFailure(SignInError.WRONG_CREDENTIALS)
        val token = reply?.takeIf { success == true }
            ?.let { (it["access_token"] as? JsonPrimitive)?.contentOrNull }
            ?: throw SignInFailure(SignInError.FAILED)
        val user = reply.user()
        return Grant(newSession(connected, user?.username ?: username, token, user, SignInMethod.PASSWORD), connected, authenticated = false)
    }

    private suspend fun acceptToken(connected: ConnectionState.Connected, serverId: String, token: String, method: SignInMethod): Grant {
        if (connected.server.serverId != serverId) throw SignInFailure(SignInError.FAILED)
        val user = signInCall(refused = method.refusal) { client.auth(token, connected) }?.takeIf { it.username != null }
            ?: signInCall { (client.call("auth/me", on = connected) as? JsonObject)?.let(::userOf) }
        val username = user?.username ?: throw SignInFailure(SignInError.FAILED)
        return Grant(newSession(connected, username, token, user, method), connected, authenticated = true)
    }

    private fun newSession(connected: ConnectionState.Connected, username: String, token: String, user: User?, method: SignInMethod) =
        StoredSession(connected.baseUrl, username, token, connected.server.serverId, user?.displayName, user?.avatarUrl, signedIn = now?.let { SignInMark(method, it()) })

    private suspend fun resume(connected: ConnectionState.Connected, session: StoredSession): Grant {
        if (!session.mayGoTo(connected.server)) throw SignInFailure(SignInError.FAILED)
        val user = signInCall {
            try {
                client.auth(session.token, connected)
            } catch (e: MaException) {
                if (e.errorCode in tokenRejectedCodes) lock.withLock { forgetToken(session) }
                throw e
            }
        }
        return Grant(session.learned(user, connected.server), connected, authenticated = true, resumed = session)
    }

    private suspend fun <T> signInCall(refused: SignInError = SignInError.FAILED, call: suspend () -> T): T = try {
        call()
    } catch (_: NotConnectedException) {
        throw SignInFailure(SignInError.UNREACHABLE)
    } catch (e: MaException) {
        throw SignInFailure(if (e.errorCode in tokenRejectedCodes) refused else SignInError.FAILED)
    }

    private suspend fun abandon() = withContext(NonCancellable) { lock.withLock { client.disconnect() } }

    /* The new address is tried on a connection of its own, so the session keeps the old one meanwhile. Only an address
       whose server accepted the token becomes the session's, and only if the session's own connection gets there too. */
    private suspend fun switchTo(address: ServerAddress, session: StoredSession): ChangeAddressResult {
        var certificate: String? = null
        val accepted = try {
            certificates.lending(address.tlsEndpoint, session.clientCertificate) {
                withTimeoutOrNull(connectTimeout) {
                    client.withSecondClient { second -> tryAddress(second, address, checkNotNull(session.token), session.serverId) }
                }.also { certificate = certificates.aliasFor(address.tlsEndpoint) }
            } ?: return failed(ChangeAddressError.UNREACHABLE)
        } catch (e: ChangeAddressFailure) {
            return failed(e.error)
        }
        val moved = lock.withLock {
            val running = current.value?.takeIf { isInUse(session) } ?: return failed(ChangeAddressError.NOT_SIGNED_IN)
            running.copy(baseUrl = address.baseUrl, clientCertificate = certificate).learned(accepted.user, accepted.server).also {
                save(store.load().updating(running, it).presenting(address.tlsEndpoint, certificate))
                current.value = it
                client.connect(address)
            }
        }
        val outcome = withTimeoutOrNull(readyTimeout) { state.first { it is SessionState.SignedOut || isReadyAt(it, moved.baseUrl) } }
        return when (outcome) {
            null -> goBack(moved, session)
            is SessionState.SignedOut -> failed(ChangeAddressError.NOT_ACCEPTED)
            else -> ChangeAddressResult.Success
        }
    }

    private fun isReadyAt(state: SessionState, baseUrl: String) = state is SessionState.Ready && state.baseUrl == baseUrl

    private suspend fun goBack(moved: StoredSession, before: StoredSession): ChangeAddressResult = lock.withLock {
        val running = current.value?.takeIf { isInUse(moved) } ?: return failed(ChangeAddressError.NOT_SIGNED_IN)
        if (isReadyAt(_state.value, moved.baseUrl)) return ChangeAddressResult.Success
        val back = running.copy(baseUrl = before.baseUrl, clientCertificate = before.clientCertificate)
        save(store.load().updating(running, back))
        current.value = back
        client.connect(checkNotNull(ServerAddress.parse(before.baseUrl)))
        failed(ChangeAddressError.UNREACHABLE)
    }

    private suspend fun tryAddress(client: MaClient, address: ServerAddress, token: String, serverId: String?): Accepted {
        client.connect(address)
        val connected = client.settled().let { state ->
            state as? ConnectionState.Connected ?: throw ChangeAddressFailure(
                when {
                    state.certificateWanted -> ChangeAddressError.CLIENT_CERTIFICATE
                    state.certificateUntrusted -> ChangeAddressError.CERTIFICATE_UNTRUSTED
                    else -> ChangeAddressError.LOCAL_NETWORK
                },
            )
        }
        if (!isServerSupported(connected.server)) throw ChangeAddressFailure(ChangeAddressError.SERVER_TOO_OLD)
        if (!isServer(serverId, connected.server)) throw ChangeAddressFailure(ChangeAddressError.DIFFERENT_SERVER)
        val user = try {
            client.auth(token, connected)
        } catch (_: MaException) {
            throw ChangeAddressFailure(ChangeAddressError.NOT_ACCEPTED)
        } catch (_: NotConnectedException) {
            throw ChangeAddressFailure(ChangeAddressError.UNREACHABLE)
        }
        return Accepted(connected.server, user)
    }

    private suspend fun MaClient.auth(token: String?, on: ConnectionState.Connected): User? {
        val args = buildJsonObject {
            put("token", token)
            put("device_name", deviceName)
        }
        val reply = call("auth", args, on = on) as? JsonObject
        if ((reply?.get("authenticated") as? JsonPrimitive)?.booleanOrNull == false) throw MaException(INVALID_TOKEN, "not authenticated")
        return reply.user()
    }

    private suspend fun follow(connection: ConnectionState, session: StoredSession) {
        when {
            connection !is ConnectionState.Connected ->
                publish(session) { SessionState.Connecting(session.baseUrl, session.username, lastServer(), connection.certificateWanted, connection.localNetworkWanted, connection.certificateUntrusted) }
            connection.baseUrl != session.baseUrl -> Unit
            lock.withLock { isReadyOn(_state.value, connection) } -> Unit
            else -> authenticate(connection, session)
        }
    }

    private suspend fun authenticate(connection: ConnectionState.Connected, session: StoredSession) {
        if (!session.mayGoTo(connection.server)) {
            reject(session)
            return
        }
        var attempt = 0
        while (current.value === session) {
            try {
                val user = client.auth(session.token, connection)
                accept(session, session.learned(user, connection.server), connection)
                return
            } catch (e: MaException) {
                if (e.errorCode in tokenRejectedCodes) {
                    reject(session)
                    return
                }
            } catch (_: NotConnectedException) {
            }
            delay(reconnectDelay(attempt++))
        }
    }

    private suspend fun accept(session: StoredSession, learned: StoredSession, connection: ConnectionState.Connected) = lock.withLock {
        if (current.value === session) {
            if (learned != session) save(store.load().updating(session, learned))
            client.clear(connection)
            _state.value = SessionState.Ready(connection.server, learned.username, connection.seq, learned.baseUrl)
            current.value = learned
        }
    }

    private suspend fun reject(session: StoredSession) = lock.withLock {
        if (current.value === session) {
            forgetToken(session)
            endSession(session.prefill)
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

    private fun forgetToken(session: StoredSession) = save(store.load().updating(session, session.copy(token = null)))

    private fun save(accounts: StoredAccounts) {
        store.save(accounts)
        publishAccounts(accounts)
    }

    private fun publishAccounts(accounts: StoredAccounts) {
        certificates.hold(accounts)
        _accounts.value = accounts.listed()
    }

    private fun endSession(prefill: Prefill?) {
        current.value = null
        client.disconnect()
        _state.value = SessionState.SignedOut(prefill)
    }
}
