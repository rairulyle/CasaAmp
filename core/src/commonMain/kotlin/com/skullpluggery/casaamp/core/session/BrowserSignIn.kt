package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.server.CheckedServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.minutes

/* As long as the server keeps one that was started. */
internal val browserSignInLifetime = 10.minutes

/** Why a sign-in ended without one. */
enum class SignInStop { REFUSED, EXPIRED, FAILED }

/** Where a browser on this device comes back to: an address at which nobody but this app answers. */
interface ReturnDoor {
    /** Null if there can be no such address. `onReturn` gets what follows it, and gives back what to do once the browser has its
     *  answer: null for a return that is not the sign-in's own. `onLost` is called if the address stops being this app's. */
    suspend fun open(onReturn: (secret: String, query: String) -> (() -> Unit)?, onLost: () -> Unit): OpenDoor?
}

interface OpenDoor {
    val address: String

    /** Nobody waits any more. The address stays this app's all the same, or another app could take it and with it what a late
     *  browser brings; `onReturn` goes on being asked until the next sign-in opens the door. */
    fun close()
}

/** A sign-in in this device's own browser, one at a time. */
class BrowserSignIn(
    private val calls: SignInCalls,
    private val door: ReturnDoor,
    private val scope: CoroutineScope,
    private val end: (Handover) -> Unit,
) {
    sealed interface State {
        data object Off : State
        data class Starting(val method: BrowserMethod) : State

        /** [url] is for the browser. `bringsToken` when the browser is to come back with the token itself in its address, as with
         *  every server before one-time codes: what it keeps of the visit should then not be kept. */
        class Waiting(val method: BrowserMethod, val url: String, val bringsToken: Boolean) : State {
            override fun toString() = "Waiting(${method.id})"
        }

        data class Stopped(val why: SignInStop) : State
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state.asStateFlow()

    private val handovers = Handovers(scope, end)
    val tokens: Flow<Handover> = handovers.tokens

    private var job: Job? = null

    fun start(server: CheckedServer, method: BrowserMethod) {
        job?.cancel()
        _state.value = State.Starting(method)
        job = scope.launch {
            val ended = run(server, method, coroutineContext.job)
            ensureActive()
            _state.value = ended
        }
    }

    /** Ends a sign-in under way, or takes back what was said of the last one. */
    fun cancel() {
        job?.cancel()
        handovers.cancel()
        _state.value = State.Off
    }

    private suspend fun run(server: CheckedServer, method: BrowserMethod, job: Job): State {
        val visit = Visit(server)
        val open = door.open(visit::returned, visit::lost) ?: return State.Stopped(SignInStop.FAILED)
        val returned = try {
            val started = calls.begin(server, method, open.address) ?: return State.Stopped(SignInStop.FAILED)
            visit.attempt = started
            _state.value = State.Waiting(method, started.authorizationUrl, started.bringsToken)
            withTimeoutOrNull(browserSignInLifetime) { visit.answer.await() }.also { visit.taken = it != null } ?: return State.Stopped(SignInStop.EXPIRED)
        } finally {
            visit.leave()
            open.close()
        }
        val answer = returned.value ?: return State.Stopped(SignInStop.FAILED)
        if (answer == BrowserReturn.Refused) return State.Stopped(SignInStop.REFUSED)
        /* The server may make the token whether or not anyone still waits for its reply. */
        return withContext(NonCancellable) {
            val token = calls.finish(server, answer) ?: return@withContext State.Stopped(SignInStop.FAILED)
            handovers.give(Handover(server, token), isWanted = job.isActive)
            State.Off
        }
    }

    /* `value` is null when the address was lost. */
    private class Returned(val value: BrowserReturn?)

    /* What a browser brings after the sign-in was canceled or took too long is ended: a server before one-time codes has already
       made the token. */
    private inner class Visit(private val server: CheckedServer) {
        val answer = CompletableDeferred<Returned>()

        @Volatile var attempt: BrowserAttempt? = null

        @Volatile var taken = false

        @Volatile private var answered = false

        fun returned(secret: String, query: String): (() -> Unit)? {
            val read = attempt?.takeUnless { answered }?.read(secret, query) ?: return null
            answered = true
            return { if (!answer.complete(Returned(read))) unused(read) }
        }

        fun lost() {
            answer.complete(Returned(null))
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        fun leave() {
            answer.cancel()
            if (!taken && !answer.isCancelled) answer.getCompleted().value?.let(::unused)
        }

        private fun unused(read: BrowserReturn) {
            if (read is BrowserReturn.Token) end(Handover(server, read.token))
        }
    }
}
