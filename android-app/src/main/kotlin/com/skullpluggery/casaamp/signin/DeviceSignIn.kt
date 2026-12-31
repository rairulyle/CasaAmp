package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.server.CheckedServer
import com.skullpluggery.casaamp.core.session.BrowserAttempt
import com.skullpluggery.casaamp.core.session.BrowserReturn
import com.skullpluggery.casaamp.core.session.Handover
import com.skullpluggery.casaamp.core.session.Handovers
import com.skullpluggery.casaamp.core.session.SignInCalls
import com.skullpluggery.casaamp.core.session.SignInOffer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArrayList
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
    private val end: (Handover) -> Unit,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    sealed interface State {
        data object Off : State
        data object Unavailable : State
        /** `url` holds the code; `address` is the page that asks for it. */
        data class Waiting(val url: String, val code: String) : State {
            val address: String get() = url.removeSuffix("/$code")
        }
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

    /* Where the page could not be opened, for whatever reason: it is not offered there again. */
    private var refusedAt: String? = null

    /** Whether there is a home network to show the page on. Asking opens nothing. */
    fun canOpen(): Boolean = lanAddress().let { it != null && it != refusedAt }

    private val handovers = Handovers(scope, end)
    val tokens: Flow<Handover> = handovers.tokens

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
                commands.close()
                generateSequence { commands.tryReceive().getOrNull() }.forEach(::unused)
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

    private fun tell(command: Command) {
        if (commands.trySend(command).isFailure) unused(command)
    }

    /* A token that came for a page that has since ended. */
    private fun unused(command: Command) {
        when (command) {
            is Command.Ended -> (command.outcome as? SignInPortal.Outcome.Token)?.let { end(Handover(command.server, it.token)) }
            is Command.Returned -> (command.answer as? BrowserReturn.Token)?.let { end(Handover(command.server, it.token)) }
            is Command.Start, Command.Stop, is Command.TimedOut, is Command.AddressChanged -> Unit
        }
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
                        handovers.give(Handover(command.server, outcome.token))
                    }
                    SignInPortal.Outcome.Expired -> _state.value = State.Expired
                }
            } else {
                unused(command)
            }
            is Command.Returned -> if (command.run == generation) {
                close(State.Received)
                val token = withContext(NonCancellable) {
                    calls.finish(command.server, command.answer)?.also { handovers.give(Handover(command.server, it)) }
                }
                if (token == null) _state.value = State.Expired
            } else {
                unused(command)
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
            portal.open(host, codePage(words), { code -> deviceSignInPage(server.name, server.baseUrl, deviceName, code, words, offer) }, Links(current, next, words)) { outcome ->
                tell(Command.Ended(current, server, outcome))
            }
        }
        refusedAt = host.takeIf { opened == null }
        if (opened == null) return run { _state.value = State.Unavailable }
        _state.value = State.Waiting("http://$host:${opened.port}/${opened.code}", opened.code)
        expiry = scope.launch {
            delay(CODE_LIFETIME)
            commands.send(Command.TimedOut(current))
        }
    }

    /* Several devices may have the page open: each one's way out is kept until it comes back, and the first token signs in. A
       sign-in that was refused elsewhere leaves the page as it was, for another try. */
    private inner class Links(private val run: Int, private val request: Request, words: DeviceSignInTexts) : BrowserLinks {
        private val attempts = CopyOnWriteArrayList<BrowserAttempt>()
        override val afterReturn = afterReturnPage(words)
        override val awaited get() = attempts.isNotEmpty()

        override suspend fun start(method: Int, returnAddress: String): String? =
            request.offer.inBrowser.getOrNull(method)?.let { calls.begin(request.server, it, returnAddress) }?.also(attempts::add)?.authorizationUrl

        override fun returned(secret: String, query: String): (() -> Unit)? {
            val (attempt, answer) = attempts.firstNotNullOfOrNull { attempt -> attempt.read(secret, query)?.let { attempt to it } } ?: return null
            if (!attempts.remove(attempt)) return null
            return { if (answer != BrowserReturn.Refused) tell(Command.Returned(run, request.server, answer)) }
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
