package com.skullpluggery.casaamp.playback

import com.skullpluggery.casaamp.core.audio.MixerFormat
import com.skullpluggery.casaamp.core.audio.RunningMixer
import com.skullpluggery.casaamp.core.audio.mixerFormatFor
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private const val STEREO = 2
private val IDLE_AFTER = 2_000.milliseconds

private val log = playbackLog("Mixer")

/** A connected DAC and the formats the system can run its mixer at for it. [listing] is all the system lists, and [itself] what is known of the DAC apart from its mixer, for a report. */
class UsbDac(val id: Int, val formats: List<MixerFormat>, val listing: String, val itself: String? = null)

/* The system's side; any call may throw. */
interface MixerControl {
    /** The USB DAC that media goes to, if it does. */
    fun dac(): UsbDac?

    /** Where media goes, for a report. */
    fun mediaRoute(): String

    /** Whether no music plays, here or in another app. */
    fun isQuiet(): Boolean

    /** Whether this or another app has set a format. */
    fun isSet(dacId: Int): Boolean

    /** False when the system does not take the format. */
    fun set(dacId: Int, format: MixerFormat): Boolean

    /** Takes back what this app has set, also before it was last started; another app's stays. */
    fun clear(dacId: Int)
}

/*
 * Has the mixer of a USB DAC follow each track's format, so that Android does not resample. Volume, mute and the sounds of
 * other apps stay with that mixer. Without `system`, or a DAC that offers formats, nothing is done.
 *
 * A system can refuse. Then the DAC's formats are no longer offered until it is plugged in again, and the server is asked
 * for what it was asked for before. No public call tells the rate of the mixer a track goes through, and what
 * AudioTrack.getNativeOutputSampleRate gives can be another mixer's, so a format that is taken counts as in use.
 */
class TrackMixer(private val system: MixerControl?, private val scope: CoroutineScope) {
    private val lock = Any()
    private var tried: Int? = null
    private var setFor: Int? = null
    private var listed: List<Any?>? = null
    private var sounding = false
    private var idle: Job? = null

    private val _refusedBy = MutableStateFlow<Int?>(null)
    val refusedBy: StateFlow<Int?> = _refusedBy.asStateFlow()

    private val _running = MutableStateFlow<RunningMixer?>(null)

    /** Of the last track, also while it is paused; null while the mixer does not follow the track. */
    val running: StateFlow<RunningMixer?> = _running.asStateFlow()

    /* A DAC is tried once, so that a system that refuses outright is known before the server is asked for anything. */
    fun offered(): List<MixerFormat> = synchronized(lock) {
        val dac = followedDac() ?: return emptyList()
        if (tried != dac.id && setFor == null) {
            if (attempt { isQuiet() } == true) {
                tried = dac.id
                release(dac.id)
                if (attempt { isSet(dac.id) } == false) {
                    log.i { "trying the DAC" }
                    if (!set(dac.id, dac.formats.maxBy { it.sampleRate })) return emptyList()
                    release()
                    connectedDac()
                } else {
                    log.i { "the DAC is not tried: another app has set its format" }
                }
            } else {
                log.i { "the DAC is not tried yet: music plays" }
            }
        }
        dac.formats
    }

    /** Called before a track opens. False when the mixer stays as it is, as for every track without such a DAC. */
    fun prepare(format: SinkFormat): Boolean = synchronized(lock) {
        idle?.cancel()
        val connected = connectedDac()
        val dac = connected?.takeIf(::follows)
        val wanted = dac?.takeIf { format.channels == STEREO }?.let { mixerFormatFor(format.sampleRate, format.bitDepth, it.formats) }
        log.i { "a track opens: ${format.sampleRate} Hz ${format.bitDepth} bit ${format.channels} ch" }
        if (wanted == null) log.i { "nothing set: ${reasonFor(format, connected)}" }
        sounding = wanted != null && set(dac.id, wanted)
        if (wanted == null || !sounding) {
            release(dac?.id)
            _running.value = null
            return false
        }
        _running.value = RunningMixer(wanted.sampleRate, wanted.bitDepth)
        true
    }

    fun openFailed(): Unit = synchronized(lock) {
        sounding = false
        _refusedBy.value = setFor ?: _refusedBy.value
        release()
        _running.value = null
    }

    fun resumed(format: SinkFormat): Unit = synchronized(lock) {
        idle?.cancel()
        sounding = setFor != null || prepare(format)
    }

    /* A seek pauses and resumes at once, and the next track opens right after the last one closes. */
    fun paused(): Unit = synchronized(lock) {
        sounding = false
        idle?.cancel()
        idle = scope.launch {
            delay(IDLE_AFTER)
            synchronized(lock) { if (isActive && !sounding) release() }
        }
    }

    fun unplugged(ids: Collection<Int>): Unit = synchronized(lock) {
        if (listOf(tried, setFor, refusedBy.value).none { it in ids }) return
        tried = null
        setFor = null
        _refusedBy.value = null
        _running.value = null
    }

    private fun follows(dac: UsbDac): Boolean = dac.formats.isNotEmpty() && dac.id != refusedBy.value

    private fun followedDac(): UsbDac? = connectedDac()?.takeIf(::follows)

    /* What the system lists is not taken to stay the same, so each change of it leaves a line. */
    private fun connectedDac(): UsbDac? = attempt { dac() }?.also { dac ->
        val now = listOf(dac.id, dac.listing, dac.itself)
        if (now != listed) {
            log.i { "the DAC's mixer can be: ${dac.listing}" }
            dac.itself?.let { log.i { "the DAC itself: $it" } }
        }
        listed = now
    }

    private fun reasonFor(format: SinkFormat, dac: UsbDac?): String = when {
        system == null -> "it takes Android 14"
        dac == null -> "media goes to ${attempt { mediaRoute() }?.ifEmpty { null } ?: "an unknown output"}"
        dac.formats.isEmpty() -> "none of what is listed can be used"
        dac.id == refusedBy.value -> "the DAC's mixer took or kept no format before"
        format.channels != STEREO -> "only stereo is followed"
        else -> "no mixer at ${format.sampleRate} Hz, only at ${dac.formats.map { it.sampleRate }.distinct().sorted().joinToString(" ")}"
    }

    private fun set(dacId: Int, format: MixerFormat): Boolean {
        val taken = attempt { set(dacId, format) } == true
        if (taken) setFor = dacId else _refusedBy.value = dacId
        log.i { "${format.sampleRate} Hz ${format.bitDepth} bit ${if (taken) "taken" else "refused"}" }
        return taken
    }

    private fun release(dacId: Int? = setFor) {
        (setFor ?: dacId)?.let { id -> attempt { clear(id) } }
        setFor = null
    }

    private fun <T> attempt(call: MixerControl.() -> T): T? = try {
        system?.call()
    } catch (e: Exception) {
        log.w { "call failed: ${e::class.simpleName}" }
        null
    }
}

/* Opens every track exactly as `delegate` does; only the mixer behind it is set first. */
class MixerSink(private val delegate: AudioSink, private val mixer: TrackMixer) : AudioSink {
    override fun open(format: SinkFormat): SinkHandle {
        if (!mixer.prepare(format)) return delegate.open(format)
        val handle = try {
            delegate.open(format)
        } catch (e: Exception) {
            log.w { "open failed: ${e::class.simpleName}" }
            mixer.openFailed()
            return delegate.open(format)
        }
        return Followed(handle, format)
    }

    private inner class Followed(private val handle: SinkHandle, private val format: SinkFormat) : SinkHandle by handle {
        override fun pause() {
            handle.pause()
            mixer.paused()
        }

        override fun resume() {
            mixer.resumed(format)
            handle.resume()
        }

        override fun close() {
            handle.close()
            mixer.paused()
        }
    }
}
