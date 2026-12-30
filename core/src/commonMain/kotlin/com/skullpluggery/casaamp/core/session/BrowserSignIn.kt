package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.server.CheckedServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes

/* As long as the server keeps one that was started. */
internal val browserSignInLifetime = 10.minutes

/** A token for [server], got by a sign-in that is not this app's own password form. */
class Handover(val server: CheckedServer, val token: String) {
    override fun toString() = "Handover(…)"
}

/** Why a sign-in ended without one. */
enum class SignInStop { REFUSED, EXPIRED, FAILED }

/** Where a browser on this device comes back to: an address at which nobody but this app answers. */
interface ReturnDoor {
    /** The address, or null if there can be none. `onReturn` gets what follows it, and gives back what to do once the browser
     *  has its answer: null for a return that is not the sign-in's own. */
    suspend fun open(onReturn: (secret: String, query: String) -> (() -> Unit)?): String?

    fun close()
}

/** A sign-in in this device's own browser, one at a time. */
class BrowserSignIn(private val calls: SignInCalls, private val door: ReturnDoor, private val scope: CoroutineScope) {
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

    private val handovers = Channel<Handover>(Channel.BUFFERED)
    val tokens: Flow<Handover> = handovers.receiveAsFlow()

    private var job: Job? = null

    fun start(server: CheckedServer, method: BrowserMethod) {
        val before = job
        before?.cancel()
        _state.value = State.Starting(method)
        job = scope.launch {
            before?.join()
            _state.value = try {
                run(server, method)
            } finally {
                door.close()
            }
        }
    }

    /** Ends a sign-in under way, or takes back what was said of the last one. */
    fun cancel() {
        job?.cancel()
        _state.value = State.Off
    }

    private suspend fun run(server: CheckedServer, method: BrowserMethod): State {
        val returned = CompletableDeferred<BrowserReturn>()
        val attempt = MutableStateFlow<BrowserAttempt?>(null)
        val address = door.open { secret, query ->
            attempt.value?.takeUnless { returned.isCompleted }?.read(secret, query)?.let { answer -> { returned.complete(answer) } }
        }
            ?: return State.Stopped(SignInStop.FAILED)
        val started = calls.begin(server, method, address) ?: return State.Stopped(SignInStop.FAILED)
        attempt.value = started
        _state.value = State.Waiting(method, started.authorizationUrl, started.bringsToken)
        val answer = withTimeoutOrNull(browserSignInLifetime) { returned.await() } ?: return State.Stopped(SignInStop.EXPIRED)
        if (answer == BrowserReturn.Refused) return State.Stopped(SignInStop.REFUSED)
        val token = calls.finish(server, answer) ?: return State.Stopped(SignInStop.FAILED)
        handovers.send(Handover(server, token))
        return State.Off
    }
}
