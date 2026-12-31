package com.skullpluggery.casaamp.core.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

private const val REPEAT_MILLIS = 150L
private val shownFor = 1.5.seconds
private val askedFor = 1.seconds

/** What the volume keys do while the app is in front. For one thread. */
class VolumeKeys(private val speaker: SelectedSpeaker, private val scope: CoroutineScope) {
    private data class Press(val playerId: String, val count: Int)

    /* Shown until a while after the reply, by when the server has told of the change. */
    private data class AskedMute(val playerId: String, val muted: Boolean, val count: Int)

    private val held = mutableMapOf<VolumeKey, String>()
    private var count = 0
    private var inFlight = 0
    private var steppedAt = 0L
    private var heardAt = Long.MIN_VALUE / 2
    private val pressed = MutableStateFlow<Press?>(null)
    private val askedMute = MutableStateFlow<AskedMute?>(null)

    /** What the keys change, as it was last asked to be. */
    val target: StateFlow<VolumeTarget?> = combine(speaker.volumeTarget, askedMute) { target, asked -> target?.with(asked) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** `lineShowsVolume`, as the screen last said. */
    val inLine = MutableStateFlow(false)

    /** While the keys change it and shortly after. */
    val shown: StateFlow<VolumeTarget?> = combine(pressed, target) { press, target ->
        target?.takeIf { it.playerId == press?.playerId }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch {
            combine(pressed, shown, ::Pair).collectLatest { (press, _) ->
                if (press == null) return@collectLatest
                delay(shownFor)
                pressed.compareAndSet(press, null)
            }
        }
    }

    /** False where the key is the system's. A hold belongs to the speaker it began on and never gets ahead of it. */
    fun down(key: VolumeKey, repeat: Int, at: Long, inCall: Boolean, run: (suspend () -> Unit) -> Unit): Boolean = take(key, repeat, at, inCall, shows = true, run)

    /** From the system, which shows its own bar and tells of a held key as of one press after another. */
    fun fromSystem(key: VolumeKey, at: Long, run: (suspend () -> Unit) -> Unit): Boolean {
        val isHeld = at - heardAt < REPEAT_MILLIS
        heardAt = at
        return take(key, if (isHeld) 1 else 0, at, inCall = false, shows = false, run)
    }

    private fun take(key: VolumeKey, repeat: Int, at: Long, inCall: Boolean, shows: Boolean, run: (suspend () -> Unit) -> Unit): Boolean {
        val target = speaker.volumeTarget.value?.with(askedMute.value)
        val change = volumeChangeOf(key, target)
        if (repeat == 0) if (change != null && target != null && !inCall) held[key] = target.playerId else held.remove(key)
        val began = held[key] ?: return false
        if (change == null || target == null || target.playerId != began) return true
        if (repeat > 0 && (key == VolumeKey.MUTE || inFlight > 0 || at - steppedAt < REPEAT_MILLIS)) return true
        steppedAt = at
        count++
        if (shows) pressed.value = Press(target.playerId, count)
        when (change) {
            is VolumeChange.Step -> run { counted { speaker.stepVolume(target, change.up) } }
            is VolumeChange.Mute -> mute(target, change.muted, run)
        }
        return true
    }

    /** Whether the key was taken when it went down. */
    fun up(key: VolumeKey): Boolean = held.remove(key) != null

    private fun mute(target: VolumeTarget, muted: Boolean, run: (suspend () -> Unit) -> Unit) {
        val asked = AskedMute(target.playerId, muted, count)
        askedMute.value = asked
        run {
            try {
                counted { speaker.setMuted(target, muted) }
            } catch (e: Exception) {
                askedMute.compareAndSet(asked, null)
                throw e
            }
            scope.launch {
                delay(askedFor)
                askedMute.compareAndSet(asked, null)
            }
        }
    }

    private suspend fun counted(work: suspend () -> Unit) {
        inFlight++
        try {
            work()
        } finally {
            inFlight--
        }
    }

    private fun VolumeTarget.with(asked: AskedMute?) = if (asked?.playerId == playerId) copy(muted = asked.muted) else this
}
