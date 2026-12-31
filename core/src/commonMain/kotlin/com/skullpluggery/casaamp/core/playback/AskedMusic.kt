package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.PlayOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/* What the user asked a speaker to play. */
sealed interface AskedMusic {
    data class Media(val uris: List<String>, val option: PlayOption, val startItem: String? = null, val shuffled: Boolean = false) : AskedMusic
    data class QueueItem(val id: String) : AskedMusic
}

private class Ask(val music: AskedMusic) {
    val answered = CompletableDeferred<Unit>()
}

/* The plays sent from here that the server has not answered: it does so once the music has started, up to a minute later.
   It carries out one after the other, so the same one sent twice would start the music and then start it again. */
internal class Asks {
    private val open = MutableStateFlow<Map<String, List<Ask>>>(emptyMap())

    /* The last one of each queue. */
    val latest: Flow<Map<String, AskedMusic>> = open.map { all -> all.mapValues { (_, asks) -> asks.last().music } }

    /** A repeat of the last one is not sent: it waits for the answer to that and ends as it does. */
    suspend fun send(queueId: String, music: AskedMusic, command: suspend () -> Unit) {
        val ask = Ask(music)
        val before = open.getAndUpdate { all -> if (all.repeated(queueId, music) != null) all else all + (queueId to all[queueId].orEmpty() + ask) }
        before.repeated(queueId, music)?.let { return it.answered.await() }
        try {
            command()
            ask.answered.complete(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) ask.answered.complete(Unit) else ask.answered.completeExceptionally(e)
            throw e
        } finally {
            open.update { all -> (all[queueId].orEmpty() - ask).let { left -> if (left.isEmpty()) all - queueId else all + (queueId to left) } }
        }
    }

    /** After a stop the same one is sent again, and nothing is waited for. */
    fun forget(queueId: String) = open.update { it - queueId }

    private fun Map<String, List<Ask>>.repeated(queueId: String, music: AskedMusic) = this[queueId]?.last()?.takeIf { it.music == music }
}
