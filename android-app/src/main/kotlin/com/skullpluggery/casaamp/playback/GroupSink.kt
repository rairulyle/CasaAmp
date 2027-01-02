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

private const val REOPEN_AGAIN_SECONDS = 1

/* SILENT: the stream goes on unheard. RETURNING: to be heard again from the next chunk. LOST: the module is told that the
   focus is gone and ends the stream; until then nothing may be heard, and nothing here brings the sound back. */
private enum class Sound { AUDIBLE, SILENT, RETURNING, LOST }

private class Parked(val output: SinkHandle, val ended: Boolean)

/* While this device plays along with other speakers, a lost focus must not reach the module: it would end the stream, and
   the pause that follows stops every room. The stream goes on unheard instead, so it is still in time when the sound comes
   back: when a temporary interruption is over, or, after a lasting one, when the user of this device asks for music.
   Whatever other rooms do meanwhile, it asks for no focus, as that would stop the app that has it. When the others leave,
   the loss is passed on after all.

   `resumable` is `AudioTrackSink.resumable`; `wanted` is false once the player is turned off. Everything here runs on the
   module's audio thread. */
class GroupSink(
    private val delegate: AudioSink,
    private val resumable: () -> Boolean?,
    private val grouped: StateFlow<Boolean>,
    private val playsAskedHere: StateFlow<Int>,
    private val wanted: () -> Boolean,
    private val silent: MutableStateFlow<Boolean>,
) : AudioSink {
    private var parked: Parked? = null
    private var playsBefore = 0

    /* Alone, a stream that starts afresh takes the focus, as every player does. */
    override fun open(format: SinkFormat): SinkHandle {
        val waiting = parked.also { parked = null }
        if (waiting != null && (grouped.value || !waiting.ended)) return Handle(format, waiting.output, Sound.SILENT)
        waiting?.output?.close()
        silent.value = false
        return Handle(format, delegate.open(format), Sound.AUDIBLE)
    }

    private inner class Handle(private val format: SinkFormat, first: SinkHandle, initial: Sound) : SinkHandle {
        private val current = MutableStateFlow(first)
        private var bytesTaken = 0L
        private var framesBefore = 0L
        private var underrunsBefore = 0
        private var reopenAt = 0L
        private var ended = false
        private var sound = initial
            set(value) {
                field = value
                silent.value = value == Sound.SILENT || value == Sound.RETURNING
            }

        init {
            sound = initial
        }

        override val latencyMicros: Long? get() = current.value.latencyMicros

        @OptIn(ExperimentalCoroutinesApi::class)
        override val events: Flow<SinkEvent> = merge(
            current.flatMapLatest { it.events }.mapNotNull(::passedOn),
            grouped.filter { !it && isSilent() }.map {
                quiet(Sound.LOST)
                SinkEvent.FocusLost
            },
        )

        private fun passedOn(event: SinkEvent): SinkEvent? {
            if (event != SinkEvent.FocusLost) return event
            playsBefore = playsAskedHere.value
            if (sound == Sound.LOST) return null
            quiet(if (grouped.value) Sound.SILENT else Sound.LOST)
            return event.takeIf { sound == Sound.LOST }
        }

        private fun quiet(next: Sound) {
            if (sound == Sound.AUDIBLE) {
                current.value.pause()
                current.value.flush()
                underrunsBefore += current.value.underrunCount()
            }
            if (sound != next) log.i { if (next == Sound.SILENT) "silent in the group: focus loss" else "focus loss passed on" }
            sound = next
        }

        /* Asked for every chunk rather than taken from events, which can be missed while a handle is replaced. */
        private fun isSilent(): Boolean {
            when (sound) {
                Sound.LOST -> return false
                Sound.AUDIBLE -> if (grouped.value && resumable() != null) {
                    playsBefore = playsAskedHere.value
                    quiet(Sound.SILENT)
                }
                Sound.SILENT -> when (resumable()) {
                    null -> returning("the interruption is over")
                    true -> playsBefore = playsAskedHere.value
                    false -> if (playsAskedHere.value != playsBefore) returning("music was asked for here")
                }
                Sound.RETURNING -> Unit
            }
            return sound == Sound.SILENT
        }

        private fun returning(why: String) {
            log.i { "heard again in the group: $why" }
            reopenAt = 0
            sound = Sound.RETURNING
        }

        override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
            val discarded = isSilent() || sound == Sound.LOST || (sound == Sound.RETURNING && !reopen())
            if (sound == Sound.RETURNING && !grouped.value) {
                sound = Sound.LOST
                return -1
            }
            val taken = if (discarded) length else current.value.write(pcm, offset, length)
            if (taken > 0) bytesTaken += taken
            return taken
        }

        /* A fresh output, since the interrupted one stays muted after a call and the format can have changed. An output that
           is still busy is tried again later: a failure would pause the other rooms. */
        private fun reopen(): Boolean {
            if (bytesTaken < reopenAt) return false
            return try {
                current.value.close()
                current.value = delegate.open(format)
                framesBefore = bytesTaken / format.bytesPerFrame
                sound = Sound.AUDIBLE
                true
            } catch (e: Exception) {
                log.w { "reopen failed: ${e::class.simpleName}" }
                reopenAt = bytesTaken + REOPEN_AGAIN_SECONDS.toLong() * format.sampleRate * format.bytesPerFrame
                false
            }
        }

        /* Null has the module write each chunk when it is due, so silence takes as long as the music would. */
        override fun position(): SinkPosition? =
            if (sound == Sound.AUDIBLE) current.value.position()?.let { it.copy(framesPlayed = framesBefore + it.framesPlayed) } else null

        override fun underrunCount(): Int = underrunsBefore + if (sound == Sound.AUDIBLE) current.value.underrunCount() else 0

        override val bufferFrames: Int? get() = current.value.bufferFrames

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
            reopenAt = 0
            if (sound == Sound.AUDIBLE) current.value.flush()
        }

        /* The interrupted output is kept for the stream that comes next: only it hears the focus come back. */
        override fun close() {
            val ending = ended || sound == Sound.LOST
            if (wanted() && (isSilent() || sound == Sound.LOST)) {
                parked = Parked(current.value, ending)
            } else {
                current.value.close()
            }
            silent.value = parked != null && sound == Sound.SILENT
        }
    }
}
