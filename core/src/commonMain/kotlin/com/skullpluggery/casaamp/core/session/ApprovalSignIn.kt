package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.server.CheckedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** A sign-in that someone signed in elsewhere approves there, one at a time. */
class ApprovalSignIn(
    private val calls: SignInCalls,
    private val scope: CoroutineScope,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    sealed interface State {
        data object Off : State
        data object Starting : State
        data class Waiting(val userCode: String, val link: String?, val secondsLeft: Int) : State
        data class Stopped(val why: SignInStop) : State
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state.asStateFlow()

    private val handovers = Channel<Handover>(Channel.BUFFERED)
    val tokens: Flow<Handover> = handovers.receiveAsFlow()

    private var job: Job? = null

    fun start(server: CheckedServer) {
        job?.cancel()
        _state.value = State.Starting
        job = scope.launch {
            val end = try {
                calls.asking(server) { approved(server) }
            } catch (_: MaException) {
                State.Stopped(SignInStop.FAILED)
            } catch (_: NotConnectedException) {
                State.Stopped(SignInStop.FAILED)
            }
            _state.value = end
        }
    }

    /** Ends a sign-in under way, or takes back what was said of the last one. */
    fun cancel() {
        job?.cancel()
        _state.value = State.Off
    }

    private suspend fun SignInCalls.Asking.approved(server: CheckedServer): State = with(calls) {
        val request = requestApproval() ?: return State.Stopped(SignInStop.FAILED)
        val until = time.markNow() + request.lifetime
        coroutineScope {
            val countdown = launch {
                while (true) {
                    val left = -until.elapsedNow()
                    _state.value = State.Waiting(request.userCode, request.link, left.inWholeSeconds.toInt().coerceAtLeast(0))
                    delay(1.seconds)
                }
            }
            val answer = withTimeoutOrNull(request.lifetime) { decision(request) }
            countdown.cancel()
            when (answer) {
                is ApprovalAnswer.Approved -> {
                    handovers.send(Handover(server, answer.token))
                    State.Off
                }
                ApprovalAnswer.Denied -> State.Stopped(SignInStop.REFUSED)
                ApprovalAnswer.Expired, null -> State.Stopped(SignInStop.EXPIRED)
            }
        }
    }

    /* A connection that fell away says nothing of the sign-in, which the server keeps: it is asked again. */
    private suspend fun SignInCalls.Asking.decision(request: ApprovalRequest): ApprovalAnswer {
        while (true) {
            delay(request.interval)
            try {
                with(calls) { pollApproval(request) }?.let { return it }
            } catch (_: NotConnectedException) {
            }
        }
    }
}
