package com.skullpluggery.casaamp.core.queues

import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.PlayerQueue
import kotlin.math.abs

/* The server starts a track a second after it named it. For a speaker that tells no position it counts all the same after this. */
internal const val NAMED_SECONDS = 3.0

/* The server says that a speaker plays before it does: one played to over HEOS for up to 15 s while it changes to a new
   stream, and even if it never starts on that. It tells a position once there is one. */
internal const val UNTOLD_SECONDS = 20.0

/* How long a start may take before words, icons and buttons tell of it. The server starts a skipped-to track a second after
   it named it, and the speaker needs a moment more: an ordinary skip ends before this. What moves with the music stops at
   once instead. */
const val START_GRACE_SECONDS = 2.0

/* A press on Play is answered at once, but a paused speaker mostly goes on within this, and would only flash the wait. */
internal const val RESUME_GRACE_SECONDS = 0.3

/* A time further than this from where a track waits to start is of the one that still sounds. */
private const val START_NEAR_SECONDS = 5.0

/* How near its end a track counts as over. */
internal const val TRACK_END_SECONDS = 3.0

/* The server hides that a HEOS speaker stands still for up to 15 s after a start. */
private const val EARLY_SECONDS = 30.0

/* A track that plays is told of again within this of where it was expected. */
private const val SAME_PLACE_SECONDS = 2.0

/* The server gives a track a position before it plays: 0 on next and previous, the place asked for on a seek or a resume.
   It takes the position from the speaker, never at exactly 0, once the track is heard, and also where a track runs into
   the next one by itself. So a position that is new waits when it is 0 or was given while something is being started, and
   goes on waiting until there is another one. `before` is what was known of the queue. */
internal fun PlayerQueue.heldUntilStarted(before: PlayerQueue?): PlayerQueue {
    if (before == null) return this
    if (state != PlaybackState.PLAYING) return copy(tellsNoPosition = before.tellsNoPosition)
    val goesOn = before.state == PlaybackState.PLAYING && !before.isStarting && elapsedTime > 0.0 &&
        before.currentItem?.queueItemId == currentItem?.queueItemId &&
        abs(before.positionAt(elapsedTimeLastUpdated) - elapsedTime) < SAME_PLACE_SECONDS
    val samePosition = before.currentItem?.queueItemId == currentItem?.queueItemId &&
        before.elapsedTime == elapsedTime && before.elapsedTimeLastUpdated == elapsedTimeLastUpdated
    val sameWait = before.isStarting && before.currentItem?.queueItemId == currentItem?.queueItemId && before.elapsedTime == elapsedTime
    val wait = if (before.tellsNoPosition) NAMED_SECONDS else UNTOLD_SECONDS
    val waitsUntil = when {
        goesOn || samePosition && before.startsBy == null && before.state == PlaybackState.PLAYING -> null
        extras.starting -> elapsedTimeLastUpdated + wait
        samePosition || sameWait && before.startsBy != null -> before.startsBy
        elapsedTime == 0.0 -> elapsedTimeLastUpdated + wait
        else -> null
    }
    return copy(startsBy = waitsUntil, gaveUpWaiting = before.gaveUpWaiting && waitsUntil == before.startsBy, tellsNoPosition = before.tellsNoPosition)
}

/* The queue while a command that starts the music is on its way. `toPlay` is for a press on Play, not a skip or a seek. */
internal fun PlayerQueue.askedFor(toPlay: Boolean): PlayerQueue = copy(asked = asked + 1, askedToPlay = if (toPlay) askedToPlay + 1 else askedToPlay)

/* The queue once that was answered. Where the server agreed to play, its reply may overtake its word of the start, and it may tell
   of the queue once more as it stood before: until the start the music is still on its way. */
internal fun PlayerQueue.answered(toPlay: Boolean, agreed: Boolean, now: Double): PlayerQueue = copy(
    asked = (asked - 1).coerceAtLeast(0),
    askedToPlay = if (toPlay) (askedToPlay - 1).coerceAtLeast(0) else askedToPlay,
    startedAt = if (agreed) now else startedAt,
    agreedUntil = if (toPlay && agreed && askedToPlay > 0 && state != PlaybackState.PLAYING) now + NAMED_SECONDS else agreedUntil,
)

internal fun PlayerQueue.withNothingAsked(): PlayerQueue = copy(asked = 0, askedToPlay = 0, agreedUntil = null, startedAt = null)

/* What was asked for here, carried over to what the server says next. A start answers every press on Play before it. */
internal fun PlayerQueue.askedAs(before: PlayerQueue?): PlayerQueue {
    val started = state == PlaybackState.PLAYING
    return copy(
        asked = before?.asked ?: 0,
        askedToPlay = if (started && before?.state != PlaybackState.PLAYING) 0 else before?.askedToPlay ?: 0,
        agreedUntil = before?.agreedUntil.takeUnless { started },
        startedAt = before?.startedAt,
    )
}

/* Whether music that was started from here ended soon after, without a stop from here and not at the end of its track. */
internal fun PlayerQueue.stoppedEarly(before: PlayerQueue?, now: Double): Boolean {
    val startedAt = before?.startedAt ?: return false
    val duration = currentItem?.duration?.takeIf { it > 0 }
    return before.state == PlaybackState.PLAYING && state == PlaybackState.IDLE && !isStarting && now - startedAt < EARLY_SECONDS &&
        currentItem != null && currentItem.queueItemId == before.currentItem?.queueItemId &&
        (duration == null || before.positionAt(now) < duration - TRACK_END_SECONDS)
}

/* At `now` the waits that are over end, though nothing was heard from the server. */
internal fun PlayerQueue.waitedUntil(now: Double): PlayerQueue = when {
    !isStarting -> this
    state == PlaybackState.PLAYING -> if (startsBy!! <= now) copy(gaveUpWaiting = true, tellsNoPosition = true) else this
    else -> copy(agreedUntil = agreedUntil?.takeIf { it > now })
}

/* Whether nothing is heard yet of music that is on its way. While another track still plays, that one is heard and this
   is false. The server flags a stop as it does a start, and stops what has been paused for a while by itself: in a pause
   only a start that was asked for here counts. */
internal val PlayerQueue.isStarting: Boolean
    get() = when (state) {
        PlaybackState.PLAYING -> startsBy != null && !gaveUpWaiting
        PlaybackState.PAUSED -> asked > 0 || agreedUntil != null
        else -> asked > 0 || agreedUntil != null || extras.starting
    }

/* The same queue with from when on its start shows. Going on from track to track begins anew with each, unless the wait
   already shows. */
internal fun PlayerQueue.timedStart(before: PlayerQueue?, now: Double): PlayerQueue {
    if (!isStarting) return copy(showsStartingAt = null, showsStarting = false)
    val goesOn = before != null && before.isStarting
    val skippedOn = goesOn && !before.showsStarting && before.state == PlaybackState.PLAYING && before.currentItem?.queueItemId != currentItem?.queueItemId
    val known = before?.showsStartingAt?.takeIf { goesOn && !skippedOn }
    val at = minOf(known ?: (now + START_GRACE_SECONDS), graceOfPress?.let { now + it } ?: Double.MAX_VALUE)
    return copy(showsStartingAt = at, showsStarting = goesOn && before.showsStarting || now >= at)
}

/* Null where no press on Play is being answered. While a track is still heard, or was skipped to, it is not. */
private val PlayerQueue.graceOfPress: Double?
    get() = when {
        askedToPlay == 0 || state == PlaybackState.PLAYING -> null
        state == PlaybackState.PAUSED -> RESUME_GRACE_SECONDS
        else -> 0.0
    }

/* When `timedStart` or the wait itself next comes out differently though nothing is heard from the server. */
internal val PlayerQueue.startChangesAt: Double?
    get() = if (!isStarting) null else listOfNotNull(
        if (state == PlaybackState.PLAYING) startsBy else agreedUntil,
        showsStartingAt?.takeUnless { showsStarting },
    ).minOrNull()

/* Whether a bare time tells that the track which waits has started. While the server still works on that it does not: the
   speaker may be emptying what it held, and the server speaks up once it plays. */
internal fun PlayerQueue.startedBy(elapsed: Double): Boolean =
    startsBy == null || !extras.starting && elapsed in elapsedTime - START_NEAR_SECONDS..elapsedTime + START_NEAR_SECONDS
