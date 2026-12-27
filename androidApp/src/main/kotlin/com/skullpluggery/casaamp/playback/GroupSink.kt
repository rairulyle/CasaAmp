package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.SinkEvent
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.SinkPosition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge

private val log = playbackLog("Group")

private enum class Sound { AUDIBLE, SILENT, RETURNING }

/* While this device plays along with other speakers, a lost focus must not reach the module: it would end the stream, and
   the pause that follows stops every room. The stream goes on unheard instead, so it is still in time when the focus comes
   back. When the others leave meanwhile, the loss is passed on after all. `wanted` is false once the player is turned off.
   Everything here runs on the module's audio thread. */
class GroupSink(
    private val delegate: AudioSink,
    private val grouped: StateFlow<Boolean>,
    private val wanted: () -> Boolean,
) : AudioSink {
    private var parked: SinkHandle? = null

    override fun open(format: SinkFormat): SinkHandle {
        val waiting = parked.also { parked = null }
        return Handle(format, waiting ?: delegate.open(format), if (waiting == null) Sound.AUDIBLE else Sound.SILENT)
    }

    private inner class Handle(private val format: SinkFormat, first: SinkHandle, private var sound: Sound) : SinkHandle {
        private val current = MutableStateFlow(first)
        private var bytesTaken = 0L
        private var framesBefore = 0L
        private var ended = false

        override val latencyMicros: Long? get() = current.value.latencyMicros

        @OptIn(ExperimentalCoroutinesApi::class)
        override val events: Flow<SinkEvent> = merge(
            current.flatMapLatest { it.events }.mapNotNull(::passedOn),
            grouped.filter { !it && sound == Sound.SILENT }.map {
                sound = Sound.RETURNING
                SinkEvent.FocusLost
            },
        )

        private fun passedOn(event: SinkEvent): SinkEvent? {
            when {
                event == SinkEvent.FocusLost && grouped.value -> {
                    silence()
                    return null
                }
                event == SinkEvent.FocusRegained && sound == Sound.SILENT -> {
                    log.i { "heard again in the group: focus regained" }
                    sound = Sound.RETURNING
                }
            }
            return event
        }

        private fun silence() {
            if (sound == Sound.AUDIBLE) {
                current.value.pause()
                current.value.flush()
            }
            log.i { "silent in the group: focus loss" }
            sound = Sound.SILENT
        }

        override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
            if (sound == Sound.RETURNING && !reopen()) return -1
            val taken = if (sound == Sound.SILENT) length else current.value.write(pcm, offset, length)
            if (taken > 0) bytesTaken += taken
            return taken
        }

        /* The interrupted output stays muted when only a call ended, and the format can have changed since: a new one is
           right in every case. */
        private fun reopen(): Boolean = try {
            current.value.close()
            current.value = delegate.open(format)
            framesBefore = bytesTaken / format.bytesPerFrame
            sound = Sound.AUDIBLE
            true
        } catch (e: Exception) {
            log.w { "reopen failed: ${e::class.simpleName}" }
            false
        }

        /* Null has the module write each chunk when it is due, so silence takes as long as the music would. */
        override fun position(): SinkPosition? =
            if (sound == Sound.AUDIBLE) current.value.position()?.let { it.copy(framesPlayed = framesBefore + it.framesPlayed) } else null

        override fun underrunCount(): Int = current.value.underrunCount()

        override fun pause() {
            ended = true
            if (sound == Sound.AUDIBLE) current.value.pause()
        }

        override fun resume() {
            ended = false
            if (sound == Sound.AUDIBLE) current.value.resume()
        }

        override fun flush() {
            bytesTaken = 0
            framesBefore = 0
            if (sound == Sound.AUDIBLE) current.value.flush()
        }

        /* A format change closes this handle in the middle of a stream. The next one must not ask for the focus another app
           has, and only the interrupted output hears it come back. A stream that ended first starts afresh, focus and all. */
        override fun close() {
            if (sound == Sound.SILENT && !ended && wanted()) parked = current.value else current.value.close()
        }
    }
}
