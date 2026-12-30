package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.server.CheckedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlin.concurrent.Volatile

/** A token for [server], got by a sign-in that is not this app's own password form. */
class Handover(val server: CheckedServer, val token: String) {
    /** False once the user canceled the sign-in it is from. */
    @Volatile var isWanted = true
        internal set

    override fun toString() = "Handover(…)"
}

/**
 * Tokens on their way from a sign-in to the session, for as long as `scope` lives. One that nobody takes in time goes to `end`,
 * which ends it at its server: nobody else could.
 */
class Handovers(scope: CoroutineScope, private val end: (Handover) -> Unit) {
    private val channel = Channel(Channel.BUFFERED, onUndeliveredElement = end)
    val tokens: Flow<Handover> = channel.receiveAsFlow()

    @Volatile private var last: Handover? = null

    init {
        scope.coroutineContext[Job]?.invokeOnCompletion { channel.cancel() }
    }

    fun give(handover: Handover, isWanted: Boolean = true) {
        last = handover
        if (!isWanted || channel.trySend(handover).isFailure) end(handover)
    }

    /** Whoever takes the last one sees that it is not wanted any more. */
    fun cancel() {
        last?.isWanted = false
    }
}
