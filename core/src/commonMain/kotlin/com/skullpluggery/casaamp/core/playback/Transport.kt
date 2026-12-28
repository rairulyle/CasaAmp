package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet

/* The server reports a seek only with its next event, so a skip made before then builds on the last target sent. */
private data class SkipTarget(
    val queueId: String,
    val itemId: String?,
    val stamp: Double,
    val position: Int,
    val sentAt: Double,
)

private const val SKIP_BUILD_WINDOW = 2.0

private fun nextRepeat(mode: RepeatMode) = when (mode) {
    RepeatMode.OFF, RepeatMode.UNKNOWN -> RepeatMode.ALL
    RepeatMode.ALL -> RepeatMode.ONE
    RepeatMode.ONE -> RepeatMode.OFF
}

internal class Transport(
    private val players: PlayersRepository,
    private val queues: QueuesRepository,
    private val clock: ServerClock,
) {
    private val lastSkip = MutableStateFlow<SkipTarget?>(null)
    private val shuffles = InFlight<Boolean>()
    private val repeats = InFlight<RepeatMode>()
    private val autoplays = InFlight<Boolean>()

    fun position(source: PlaybackSource): Double = source.transportQueue?.positionAt(clock.now()) ?: 0.0

    suspend fun playPause(source: PlaybackSource) {
        val queue = source.transportQueue
        if (queue != null) queues.playPause(queue.queueId) else players.playPause(source.player.playerId)
    }

    suspend fun pause(source: PlaybackSource) {
        val queue = source.transportQueue
        if (queue != null) queues.pause(queue.queueId) else players.pause(source.player.playerId)
    }

    suspend fun resume(source: PlaybackSource) {
        val queue = source.transportQueue
        if (queue != null) queues.resume(queue.queueId) else players.play(source.player.playerId)
    }

    suspend fun next(source: PlaybackSource) {
        if (source.isSpoken && jump(source, source.chapters::nextStart)) return
        source.transportQueue?.let { queues.next(it.queueId) }
    }

    /* The server would go on from the bookmark of an audiobook or episode it starts again, so its start is a seek. */
    suspend fun previous(source: PlaybackSource) {
        val isFirst = (source.transportQueue?.currentIndex ?: 0) == 0
        if (source.isSpoken && jump(source) { from -> source.chapters.previousStart(from) ?: 0.takeIf { isFirst } }) return
        source.transportQueue?.let { queues.previous(it.queueId) }
    }

    suspend fun skip(source: PlaybackSource, seconds: Int) {
        if (jump(source) { from -> (from + seconds).toInt() }) return
        source.transportQueue?.let { queues.skip(it.queueId, seconds) }
    }

    /* False when `to` leads nowhere or the length is not known, without which the server cannot seek. */
    private suspend fun jump(source: PlaybackSource, to: (from: Double) -> Int?): Boolean {
        val queue = source.transportQueue ?: return false
        val duration = source.duration?.takeIf { it > 0 } ?: return false
        val itemId = queue.currentItem?.queueItemId
        val now = clock.now()
        val target = lastSkip.updateAndGet { last ->
            val from = last
                ?.takeIf {
                    it.queueId == queue.queueId && it.itemId == itemId &&
                        it.stamp == queue.elapsedTimeLastUpdated && now - it.sentAt in 0.0..SKIP_BUILD_WINDOW
                }
                ?.position?.toDouble()
                ?: queue.positionAt(now)
            to(from)?.let { SkipTarget(queue.queueId, itemId, queue.elapsedTimeLastUpdated, it.coerceIn(0, duration - 1), now) }
        } ?: return false
        try {
            queues.seek(queue.queueId, target.position)
        } catch (e: Exception) {
            lastSkip.compareAndSet(target, null)
            throw e
        }
        return true
    }

    suspend fun seek(source: PlaybackSource, position: Int) {
        source.transportQueue?.let { queues.seek(it.queueId, position) }
    }

    suspend fun toggleShuffle(source: PlaybackSource) {
        val queue = source.transportQueue ?: return
        shuffles.send(queue.queueId, queue.shuffleEnabled, Boolean::not) { queues.setShuffle(queue.queueId, it) }
    }

    suspend fun toggleAutoplay(source: PlaybackSource) {
        val queue = source.activeQueue ?: return
        val enabled = queue.autoplayEnabled ?: return
        autoplays.send(queue.queueId, enabled, Boolean::not) { queues.setAutoplay(queue.queueId, it) }
    }

    suspend fun cycleRepeat(source: PlaybackSource) {
        val queue = source.transportQueue ?: return
        repeats.send(queue.queueId, queue.repeatMode, ::nextRepeat) { queues.setRepeat(queue.queueId, it) }
    }
}
