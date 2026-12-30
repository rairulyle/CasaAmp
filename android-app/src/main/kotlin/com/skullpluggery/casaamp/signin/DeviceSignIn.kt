package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.server.CheckedServer
import com.skullpluggery.casaamp.core.session.BrowserAttempt
import com.skullpluggery.casaamp.core.session.BrowserReturn
import com.skullpluggery.casaamp.core.session.Handover
import com.skullpluggery.casaamp.core.session.SignInCalls
import com.skullpluggery.casaamp.core.session.SignInOffer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

internal val ADDRESS_CHECK_INTERVAL = 5.seconds

/*
 * Runs the sign-in page for one checked server at a time. Every request is handled in order on one
 * coroutine, so a stop always wins over a start that is still binding, and an outcome from a run that
 * has since been replaced is ignored.
 */
class DeviceSignIn(
    private val portal: SignInPortal,
    private val lanAddress: () -> String?,
    private val texts: (serverBaseUrl: String) -> DeviceSignInTexts,
    private val calls: SignInCalls,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    sealed interface State {
        data object Off : State
        data object Unavailable : State
        data class Waiting(val url: String, val code: String) : State
        data object Received : State
        data object Expired : State
    }

    private data class Request(val server: CheckedServer, val deviceName: String, val offer: SignInOffer)

    private sealed interface Command {
        data class Start(val request: Request) : Command
        data object Stop : Command
        class Ended(val run: Int, val server: CheckedServer, val outcome: SignInPortal.Outcome) : Command
        class Returned(val run: Int, val server: CheckedServer, val answer: BrowserReturn) : Command
        class TimedOut(val run: Int) : Command
        class AddressChanged(val run: Int) : Command
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state.asStateFlow()

    private val handovers = Channel<Handover>(Channel.BUFFERED)
    val tokens: Flow<Handover> = handovers.receiveAsFlow()

    private val commands = Channel<Command>(Channel.UNLIMITED)
    private var request: Request? = null
    private var generation = 0
    private var expiry: Job? = null
    private var addressWatch: Job? = null

    init {
        scope.launch {
            try {
                for (command in commands) handle(command, this)
            } finally {
                portal.close()
            }
        }
    }

    /** Shows the page for this server; the same arguments while a code is waiting change nothing. */
    fun start(server: CheckedServer, deviceName: String, offer: SignInOffer = SignInOffer()) {
        commands.trySend(Command.Start(Request(server, deviceName, offer)))
    }

    fun stop() {
        commands.trySend(Command.Stop)
    }

    private suspend fun handle(command: Command, scope: CoroutineScope) {
        when (command) {
            is Command.Start -> if (command.request != request || _state.value !is State.Waiting) open(command.request, scope)
            Command.Stop -> close(State.Off)
            is Command.Ended -> if (command.run == generation) {
                stopTimers()
                request = null
                when (val outcome = command.outcome) {
                    is SignInPortal.Outcome.Token -> {
                        _state.value = State.Received
                        handovers.send(Handover(command.server, outcome.token))
                    }
                    SignInPortal.Outcome.Expired -> _state.value = State.Expired
                }
            }
            is Command.Returned -> if (command.run == generation) {
                close(State.Received)
                val token = calls.finish(command.server, command.answer) ?: return run { _state.value = State.Expired }
                handovers.send(Handover(command.server, token))
            }
            is Command.TimedOut -> if (command.run == generation) close(State.Expired)
            is Command.AddressChanged -> if (command.run == generation) request?.let { open(it, scope) }
        }
    }

    private suspend fun open(next: Request, scope: CoroutineScope) {
        close(State.Off)
        val current = ++generation
        request = next
        val host = lanAddress()
        addressWatch = scope.launch { watchAddress(host, current) }
        if (host == null) return run { _state.value = State.Unavailable }
        val (server, deviceName, offer) = next
        val words = texts(server.baseUrl)
        val opened = withContext(io) {
            portal.open(host, { code -> deviceSignInPage(server.name, server.baseUrl, deviceName, code, words, offer) }, Links(current, next, words)) { outcome ->
                commands.trySend(Command.Ended(current, server, outcome))
            }
        } ?: return run { _state.value = State.Unavailable }
        _state.value = State.Waiting("http://$host:${opened.port}/${opened.code}", opened.code)
        expiry = scope.launch {
            delay(CODE_LIFETIME)
            commands.send(Command.TimedOut(current))
        }
    }

    /* A sign-in that was refused elsewhere leaves the page as it was, for another try. */
    private inner class Links(private val run: Int, private val request: Request, words: DeviceSignInTexts) : BrowserLinks {
        @Volatile private var attempt: BrowserAttempt? = null
        override val afterReturn = afterReturnPage(words)

        override suspend fun start(method: Int, returnAddress: String): String? =
            request.offer.inBrowser.getOrNull(method)?.let { calls.begin(request.server, it, returnAddress) }?.also { attempt = it }?.authorizationUrl

        override fun returned(secret: String, query: String): (() -> Unit)? {
            val answer = attempt?.read(secret, query) ?: return null
            attempt = null
            return { if (answer != BrowserReturn.Refused) commands.trySend(Command.Returned(run, request.server, answer)) }
        }
    }

    private suspend fun watchAddress(host: String?, run: Int) {
        do delay(ADDRESS_CHECK_INTERVAL) while (lanAddress() == host)
        commands.send(Command.AddressChanged(run))
    }

    private fun stopTimers() {
        listOfNotNull(expiry, addressWatch).forEach { it.cancel() }
        expiry = null
        addressWatch = null
    }

    private suspend fun close(next: State) {
        stopTimers()
        request = null
        generation++
        withContext(io) { portal.close() }
        _state.value = next
    }
}
