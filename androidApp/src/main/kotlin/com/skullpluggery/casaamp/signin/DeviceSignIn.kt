package com.skullpluggery.casaamp.signin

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

/** A token another device obtained by signing in to [serverBaseUrl]. */
class Handover(val serverBaseUrl: String, val token: String) {
    override fun toString() = "Handover($serverBaseUrl, …)"
}

/*
 * Runs the sign-in page for one checked server at a time. Every request is handled in order on one
 * coroutine, so a stop always wins over a start that is still binding, and an outcome from a run that
 * has since been replaced is ignored.
 */
class DeviceSignIn(
    private val portal: SignInPortal,
    private val lanAddress: () -> String?,
    private val texts: (serverBaseUrl: String) -> DeviceSignInTexts,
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

    private data class Request(val serverBaseUrl: String, val serverName: String, val deviceName: String)

    private sealed interface Command {
        data class Start(val request: Request) : Command
        data object Stop : Command
        class Ended(val run: Int, val serverBaseUrl: String, val outcome: SignInPortal.Outcome) : Command
        class TimedOut(val run: Int) : Command
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state.asStateFlow()

    private val handovers = Channel<Handover>(Channel.BUFFERED)
    val tokens: Flow<Handover> = handovers.receiveAsFlow()

    private val commands = Channel<Command>(Channel.UNLIMITED)
    private var request: Request? = null
    private var generation = 0
    private var timer: Job? = null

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
    fun start(serverBaseUrl: String, serverName: String, deviceName: String) {
        commands.trySend(Command.Start(Request(serverBaseUrl, serverName, deviceName)))
    }

    fun stop() {
        commands.trySend(Command.Stop)
    }

    private suspend fun handle(command: Command, scope: CoroutineScope) {
        when (command) {
            is Command.Start -> if (command.request != request || _state.value !is State.Waiting) open(command.request, scope)
            Command.Stop -> close(State.Off)
            is Command.Ended -> if (command.run == generation) {
                timer?.cancel()
                request = null
                when (val outcome = command.outcome) {
                    is SignInPortal.Outcome.Token -> {
                        _state.value = State.Received
                        handovers.send(Handover(command.serverBaseUrl, outcome.token))
                    }
                    SignInPortal.Outcome.Expired -> _state.value = State.Expired
                }
            }
            is Command.TimedOut -> if (command.run == generation) close(State.Expired)
        }
    }

    private suspend fun open(next: Request, scope: CoroutineScope) {
        close(State.Off)
        val host = lanAddress() ?: return run { _state.value = State.Unavailable }
        val current = ++generation
        val opened = withContext(io) {
            portal.open(host, { code -> deviceSignInPage(next.serverName, next.serverBaseUrl, next.deviceName, code, texts(next.serverBaseUrl)) }) { outcome ->
                commands.trySend(Command.Ended(current, next.serverBaseUrl, outcome))
            }
        } ?: return run { _state.value = State.Unavailable }
        request = next
        _state.value = State.Waiting("http://$host:${opened.port}/${opened.code}", opened.code)
        timer = scope.launch {
            delay(CODE_LIFETIME)
            commands.send(Command.TimedOut(current))
        }
    }

    private suspend fun close(next: State) {
        timer?.cancel()
        timer = null
        request = null
        generation++
        withContext(io) { portal.close() }
        _state.value = next
    }
}
