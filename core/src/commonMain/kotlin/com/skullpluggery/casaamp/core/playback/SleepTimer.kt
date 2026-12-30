package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.model.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlin.math.ceil
import kotlin.time.Duration.Companion.seconds

private const val SECONDS_PER_MINUTE = 60

/* The clocks agree to well under this, so a timer just set never shows a minute more than was asked for. */
private const val CLOCK_TOLERANCE = 1.0

private val offered = listOf(15, 30, 45, 60)

private const val STEP = 5
private val lengths = STEP..12 * SECONDS_PER_MINUTE

/* The server stops the music, whatever this app does meanwhile. `Minutes` are what is left, or what is asked for. */
sealed interface SleepTimer {
    data object Off : SleepTimer
    data class Minutes(val count: Int) : SleepTimer
    data object EndOfTrack : SleepTimer
}

/* Off is a choice only while a timer runs. */
fun sleepTimerChoices(current: SleepTimer, endOfTrack: Boolean): List<SleepTimer> =
    listOfNotNull(SleepTimer.Off.takeIf { current != SleepTimer.Off }) + offered.map(SleepTimer::Minutes) +
        listOfNotNull(SleepTimer.EndOfTrack.takeIf { endOfTrack })

/* Where a length of one's own starts from: what is left, or else the longest one offered. */
fun ownSleepLength(current: SleepTimer): SleepTimer.Minutes =
    if (current is SleepTimer.Minutes) SleepTimer.Minutes(((current.count + STEP - 1) / STEP * STEP).coerceIn(lengths)) else SleepTimer.Minutes(offered.last())

fun SleepTimer.Minutes.stepped(longer: Boolean) = SleepTimer.Minutes((count + if (longer) STEP else -STEP).coerceIn(lengths))

/* What a player reports: 2.10 only when its timer ends, 2.11 also at which point. A timer for the end of a track has
   no time while paused, and one set elsewhere for the end of a chapter counts as that too. */
internal data class ReportedSleepTimer(val expiresAt: Double?, val mode: String?) {
    private val endsWithItem = mode != null && mode != "duration"

    fun at(now: Double): SleepTimer = when {
        endsWithItem -> SleepTimer.EndOfTrack
        expiresAt == null -> SleepTimer.Off
        else -> SleepTimer.Minutes(minutesLeft(expiresAt - now))
    }

    fun shown(clock: ServerClock): Flow<SleepTimer> = flow {
        while (!endsWithItem && expiresAt != null && !clock.measured) delay(1.seconds)
        while (true) {
            val now = clock.now()
            val timer = at(now)
            emit(timer)
            if (expiresAt == null || timer !is SleepTimer.Minutes || timer.count == 1) break
            delay((expiresAt - now - CLOCK_TOLERANCE - (timer.count - 1) * SECONDS_PER_MINUTE).coerceAtLeast(0.0).seconds + 1.seconds / 10)
        }
    }.distinctUntilChanged()
}

/* The server keeps a timer on the speaker it was set on, also once that speaker plays along with others, and its end
   then stops them all: what counts for a group is the first timer to end, whoever holds it. */
internal fun sleepTimerHolder(leader: Player, all: List<Player>): Player =
    (listOf(leader) + all.filter { it.playerId != leader.playerId && groupLeaderOf(it, all).playerId == leader.playerId })
        .filter { it.hasSleepTimer }
        .minByOrNull { it.sleepTimerExpiresAt ?: Double.MAX_VALUE }
        ?: leader

internal val Player.hasSleepTimer: Boolean get() = sleepTimerExpiresAt != null || sleepTimerMode != null

internal fun Player.reportedSleepTimer() = ReportedSleepTimer(sleepTimerExpiresAt, sleepTimerMode)

private fun minutesLeft(seconds: Double): Int = ceil((seconds - CLOCK_TOLERANCE) / SECONDS_PER_MINUTE).toInt().coerceAtLeast(1)
