package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.server.CheckedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private val lastAnswerTimeout = 5.seconds

/** A sign-in that someone signed in elsewhere approves there, one at a time. */
class ApprovalSignIn(
    private val calls: SignInCalls,
    private val scope: CoroutineScope,
    end: (Handover) -> Unit,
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

    private val handovers = Handovers(scope, end)
    val tokens: Flow<Handover> = handovers.tokens

    private var job: Job? = null

    fun start(server: CheckedServer) {
        job?.cancel()
        _state.value = State.Starting
        job = scope.launch {
            val asked = MutableStateFlow(false)
            val job = coroutineContext.job
            val ended = try {
                hearingOut(asked) { calls.asking(server) { approved(server, job, asked) } }
            } catch (_: MaException) {
                State.Stopped(SignInStop.FAILED)
            } catch (_: NotConnectedException) {
                State.Stopped(SignInStop.FAILED)
            }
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

    /* The answer to a question already asked may hold a token, which the server gives once: canceled, `work` still gets that
       answer, if it comes soon. */
    private suspend fun <T> hearingOut(asked: StateFlow<Boolean>, work: suspend CoroutineScope.() -> T): T {
        val running = CoroutineScope(currentCoroutineContext().minusKey(Job)).async(block = work)
        try {
            return running.await()
        } finally {
            if (!running.isCompleted) withContext(NonCancellable) { withTimeoutOrNull(lastAnswerTimeout) { asked.first { !it } } }
            running.cancel()
        }
    }

    private suspend fun SignInCalls.Asking.approved(server: CheckedServer, job: Job, asked: MutableStateFlow<Boolean>): State = with(calls) {
        val request = requestApproval() ?: return State.Stopped(SignInStop.FAILED)
        val until = time.markNow() + request.lifetime
        coroutineScope {
            val countdown = launch {
                while (job.isActive) {
                    val left = -until.elapsedNow()
                    _state.value = State.Waiting(request.userCode, request.link, left.inWholeSeconds.toInt().coerceAtLeast(0))
                    delay(1.seconds)
                }
            }
            val answer = withTimeoutOrNull(request.lifetime) { decision(server, request, job, asked) }
            countdown.cancel()
            when (answer) {
                is ApprovalAnswer.Approved -> State.Off
                ApprovalAnswer.Denied -> State.Stopped(SignInStop.REFUSED)
                ApprovalAnswer.Expired, null -> State.Stopped(SignInStop.EXPIRED)
            }
        }
    }

    /* A connection that fell away says nothing of the sign-in, which the server keeps: it is asked again. */
    private suspend fun SignInCalls.Asking.decision(server: CheckedServer, request: ApprovalRequest, job: Job, asked: MutableStateFlow<Boolean>): ApprovalAnswer {
        while (true) {
            delay(request.interval)
            asked.value = true
            try {
                val answer = with(calls) { pollApproval(request) }
                if (answer is ApprovalAnswer.Approved) handovers.give(Handover(server, answer.token), isWanted = job.isActive)
                answer?.let { return it }
            } catch (_: NotConnectedException) {
            } finally {
                asked.value = false
            }
        }
    }
}
