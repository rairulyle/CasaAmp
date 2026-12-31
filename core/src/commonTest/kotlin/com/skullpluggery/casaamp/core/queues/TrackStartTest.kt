package com.skullpluggery.casaamp.core.queues

import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueExtras
import com.skullpluggery.casaamp.core.model.QueueItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/* The updates as music_assistant/controllers/player_queues sends them, with the times of its clock. */
class TrackStartTest {
    private fun told(item: String, elapsed: Double, at: Double, starting: Boolean = false, state: PlaybackState = PlaybackState.PLAYING) =
        PlayerQueue("q", state = state, currentItem = QueueItem(item, "q", duration = 200), elapsedTime = elapsed, elapsedTimeLastUpdated = at, extras = QueueExtras(starting))

    private fun after(vararg updates: PlayerQueue): PlayerQueue = updates.reduce { before, next -> next.heldUntilStarted(before) }

    private val playing = told("a", elapsed = 50.3, at = 100.0)
    private val named = told("b", elapsed = 0.0, at = 150.0)
    private val beingStarted = arrayOf(named.copy(extras = QueueExtras(starting = true)), told("b", elapsed = 0.0, at = 151.4, starting = true))

    @Test
    fun aTrackThatWasOnlyNamedWaitsAtItsStart() {
        val shown = after(playing, named, named)
        listOf(150.0, 151.0, 152.9).forEach { assertEquals(0.0, shown.positionAt(it)) }
    }

    @Test
    fun itCountsFromWhatTheSpeakerReportsOnceItPlays() {
        val waiting = after(playing, named, *beingStarted)
        assertEquals(0.0, waiting.positionAt(152.0))
        val started = after(playing, named, *beingStarted, told("b", elapsed = 0.2, at = 152.0))
        assertEquals(1.2, started.positionAt(153.0), 1e-9)
    }

    @Test
    fun aTrackThatStartsAtOnceDoesNotWait() {
        assertEquals(0.51, after(playing, told("b", elapsed = 0.01, at = 150.0)).positionAt(150.5), 1e-9)
    }

    @Test
    fun aSpeakerThatFillsItsBufferForSecondsIsWaitedFor() {
        assertEquals(0.0, after(playing, named, *beingStarted).positionAt(159.0))
    }

    @Test
    fun withoutAnyWordOfAStartThePositionCountsAllTheSameWithoutAJump() {
        val onlyNamed = after(playing, named)
        assertEquals(listOf(0.0, 0.0, 1.0), listOf(0.0, UNTOLD_SECONDS, UNTOLD_SECONDS + 1).map { onlyNamed.positionAt(150.0 + it) })
        val neverHeard = after(playing, named, *beingStarted)
        assertEquals(listOf(0.0, 1.0), listOf(151.4, 152.4).map { neverHeard.positionAt(it + UNTOLD_SECONDS) })
    }

    /* The HEOS provider says for up to 15 s that a speaker plays while it stands still for the new stream, without a position. */
    @Test
    fun aSpeakerSaidToPlayWithoutAPositionStaysAtTheStartUntilTheServerSaysThatItStopped() {
        val waiting = after(playing, named, *beingStarted, told("b", elapsed = 0.0, at = 152.6), told("b", elapsed = 0.0, at = 158.0))
        listOf(153.0, 160.0, 167.0).forEach { assertEquals(0.0, waiting.waitedUntil(it).positionAt(it)) }
        assertTrue(waiting.waitedUntil(167.0).isStarting)
        val stopped = told("b", elapsed = 0.0, at = 167.9, state = PlaybackState.IDLE).heldUntilStarted(waiting)
        assertFalse(stopped.isStarting)
        assertEquals(0.0, stopped.positionAt(180.0))
    }

    @Test
    fun aSeekThatIsToldAgainWithoutAPositionStillWaits() {
        val sought = after(playing, told("a", elapsed = 120.0, at = 150.0, starting = true), told("a", elapsed = 120.0, at = 152.0))
        assertTrue(sought.isStarting)
        assertEquals(120.0, sought.positionAt(160.0))
        assertFalse(told("a", elapsed = 120.4, at = 161.0).heldUntilStarted(sought).isStarting)
    }

    @Test
    fun aSpeakerThatNeverTellsItsPositionIsWaitedForLongOnlyOnce() {
        val gaveUp = after(playing, named).waitedUntil(150.0 + UNTOLD_SECONDS)
        assertFalse(gaveUp.isStarting)
        val next = told("c", elapsed = 0.0, at = 200.0).heldUntilStarted(gaveUp)
        assertTrue(next.isStarting)
        assertEquals(1.0, next.positionAt(200.0 + NAMED_SECONDS + 1))
    }

    @Test
    fun aSeekAndAResumeWaitAtTheirPlace() {
        listOf(playing, told("a", elapsed = 50.3, at = 100.0, state = PlaybackState.IDLE)).forEach { before ->
            val sought = told("a", elapsed = 120.0, at = 150.0, starting = true)
            assertEquals(120.0, after(before, sought).positionAt(153.0))
            assertEquals(121.1, after(before, sought, told("a", elapsed = 120.1, at = 153.0)).positionAt(154.0), 1e-9)
        }
    }

    @Test
    fun theTrackThatPlaysGoesOnWhileSomethingElseIsLookedUp() {
        val asked = after(playing, playing.copy(extras = QueueExtras(starting = true)))
        assertEquals(60.3, asked.positionAt(110.0), 1e-9)
        assertEquals(60.3, asked.copy(extras = QueueExtras()).heldUntilStarted(asked).positionAt(110.0), 1e-9)
    }

    @Test
    fun aTrackThatRunsIntoTheNextOrRepeatsNeverPauses() {
        val next = after(told("a", elapsed = 199.9, at = 149.0), told("b", elapsed = 0.52, at = 150.0))
        assertEquals(1.52, next.positionAt(151.0), 1e-9)
        val again = after(told("a", elapsed = 199.9, at = 149.0), told("a", elapsed = 0.52, at = 150.0))
        assertEquals(1.52, again.positionAt(151.0), 1e-9)
    }

    @Test
    fun aNextWhilePausedStaysAtTheStart() {
        assertEquals(0.0, after(playing.copy(state = PlaybackState.PAUSED), named.copy(state = PlaybackState.PAUSED)).positionAt(170.0))
    }

    @Test
    fun whatIsReadOnAConnectionIsTakenAsItIs() = assertEquals(10.0, named.heldUntilStarted(before = null).positionAt(160.0))

    @Test
    fun aBareTimeStartsAWaitingTrackOnlyWhenItCanBeItsOwn() {
        val waiting = after(playing, named)
        assertTrue(waiting.startedBy(0.3))
        assertFalse(waiting.startedBy(101.0), "the track before still sounds")
        assertFalse(after(playing, named, *beingStarted).startedBy(0.0), "the server has yet to say that it plays")
        assertTrue(playing.startedBy(101.0))
    }

    /* The app corrects the position by the bare times, so the server's own numbers in the next update are others. */
    @Test
    fun theTrackThatPlaysGoesOnWhenTheServerTellsItsPlaceAnewWhileSomethingElseIsLookedUp() {
        val asked = after(playing, told("a", elapsed = 70.4, at = 120.0, starting = true))
        assertFalse(asked.isStarting)
        assertEquals(75.4, asked.positionAt(125.0), 1e-9)
        assertTrue(asked.startedBy(75.4))
    }

    @Test
    fun whatIsNamedButNotHeardIsStarting() {
        assertTrue(after(playing, named).isStarting)
        assertTrue(after(playing, named, *beingStarted).isStarting)
        assertFalse(after(playing, named, *beingStarted, told("b", elapsed = 0.2, at = 152.0)).isStarting)
    }

    @Test
    fun givingUpTheWaitIsKeptUntilSomethingElseIsStarted() {
        val gaveUp = after(playing, named).copy(gaveUpWaiting = true)
        assertFalse(gaveUp.isStarting)
        assertFalse(named.heldUntilStarted(gaveUp).isStarting)
        assertTrue(told("c", elapsed = 0.0, at = 170.0).heldUntilStarted(gaveUp).isStarting)
    }

    @Test
    fun aTrackThatRunsIntoTheNextOrRepeatsIsNeverStarting() {
        listOf("b", "a").forEach { assertFalse(after(told("a", elapsed = 199.9, at = 149.0), told(it, elapsed = 0.52, at = 150.0)).isStarting) }
    }

    @Test
    fun aSeekAndAResumeAreStartingUntilTheyAreHeard() {
        listOf(playing, playing.copy(state = PlaybackState.IDLE)).forEach { before ->
            val sought = after(before, told("a", elapsed = 120.0, at = 150.0, starting = true))
            assertTrue(sought.isStarting)
            assertFalse(told("a", elapsed = 120.1, at = 153.0).heldUntilStarted(sought).isStarting)
        }
    }

    @Test
    fun aQueueThatDoesNotPlayIsStartingOnceItIsAskedTo() {
        val idle = playing.copy(state = PlaybackState.IDLE)
        assertFalse(idle.isStarting)
        assertTrue(idle.copy(asked = 1).isStarting)
        assertTrue(idle.copy(extras = QueueExtras(starting = true)).isStarting)
        assertTrue(idle.copy(state = PlaybackState.PAUSED, asked = 1).isStarting)
    }

    /* `_handle_stop` runs as a play action too, and ends a pause of half a minute. */
    @Test
    fun aPauseThatTheServerEndsIsNotStarting() =
        assertFalse(playing.copy(state = PlaybackState.PAUSED, extras = QueueExtras(starting = true)).isStarting)

    @Test
    fun whileAnotherTrackIsStillHeardNothingIsStarting() = assertFalse(playing.copy(asked = 1, extras = QueueExtras(starting = true)).isStarting)

    private fun timed(vararg updates: Pair<Double, PlayerQueue>) =
        updates.map { it.second }.zip(updates.map { it.first }).drop(1).fold(updates.first().second) { before, (next, at) -> next.heldUntilStarted(before).timedStart(before, at) }

    private fun PlayerQueue.later(at: Double) = timedStart(this, at)

    @Test
    fun anOrdinarySkipStopsWhatMovesButSaysNothing() {
        val skipped = timed(100.0 to playing, 150.0 to named, 151.4 to beingStarted[1])
        assertTrue(skipped.isStarting)
        assertFalse(skipped.later(151.9).showsStarting)
        assertFalse(timed(100.0 to playing, 150.0 to named, 151.4 to beingStarted[1], 151.9 to told("b", elapsed = 0.2, at = 151.9)).later(160.0).showsStarting)
    }

    @Test
    fun aSlowStartIsSaidAfterTheGraceUntilItIsHeard() {
        val slow = timed(100.0 to playing, 150.0 to named, 151.4 to beingStarted[1])
        assertEquals(150.0 + START_GRACE_SECONDS, slow.startChangesAt)
        val said = slow.later(152.0)
        assertTrue(said.showsStarting)
        assertTrue(beingStarted[1].heldUntilStarted(said).timedStart(said, 152.1).showsStarting)
        val heard = told("b", elapsed = 0.2, at = 154.0)
        assertFalse(heard.heldUntilStarted(said).timedStart(said, 154.0).showsStarting)
    }

    @Test
    fun skippingOnBeginsTheGraceAnewWithEachTrack() {
        val on = timed(100.0 to playing, 150.0 to named, 151.5 to told("c", elapsed = 0.0, at = 151.5))
        assertFalse(on.later(153.4).showsStarting)
        assertTrue(on.later(153.5).showsStarting)
    }

    @Test
    fun aStoppedQueueCountsFromThePressThroughTheNewTracksName() {
        val stopped = playing.copy(state = PlaybackState.IDLE)
        val named = timed(140.0 to stopped, 150.0 to stopped.copy(asked = 1), 151.5 to told("b", elapsed = 0.0, at = 151.5, starting = true))
        assertFalse(named.later(151.9).showsStarting)
        assertTrue(named.later(152.0).showsStarting)
    }

    @Test
    fun givingUpAndARefusalEndWhatIsSaid() {
        val said = timed(100.0 to playing, 150.0 to named).later(152.5)
        assertEquals(150.0 + UNTOLD_SECONDS, said.startChangesAt)
        assertFalse(said.copy(gaveUpWaiting = true).timedStart(said, 153.0).showsStarting)
        val asked = pressed(PlaybackState.IDLE).later(153.0)
        assertTrue(asked.showsStarting)
        assertFalse(asked.copy(asked = 0, askedToPlay = 0).timedStart(asked, 153.1).showsStarting)
    }

    @Test
    fun aSpeakerThatStopsSoonAfterAStartFromHereStoppedEarly() {
        val started = after(playing, named).copy(startedAt = 151.0)
        val stopped = named.copy(state = PlaybackState.IDLE).askedAs(started)
        assertTrue(stopped.stoppedEarly(started, 166.0))
        assertFalse(stopped.stoppedEarly(started, 182.0), "long after the start")
        assertFalse(stopped.stoppedEarly(started.copy(startedAt = null), 166.0), "not started, or stopped, from here")
        assertFalse(stopped.copy(extras = QueueExtras(starting = true)).stoppedEarly(started, 166.0), "the server starts it again")
        assertFalse(stopped.copy(asked = 1).stoppedEarly(started, 166.0), "something else was asked for")
        assertFalse(stopped.copy(state = PlaybackState.PAUSED).stoppedEarly(started, 166.0))
        val atItsEnd = told("b", elapsed = 190.0, at = 160.0).copy(startedAt = 151.0)
        assertFalse(stopped.stoppedEarly(atItsEnd, 169.5))
    }

    private fun pressed(state: PlaybackState) = playing.copy(state = state).let { it.copy(asked = 1, askedToPlay = 1).timedStart(it, 150.0) }

    @Test
    fun aPressOnPlayOnAStoppedSpeakerIsAnsweredAtOnceAndUntilTheMusicIsHeard() {
        val pressed = pressed(PlaybackState.IDLE)
        assertTrue(pressed.showsStarting)
        val named = told("b", elapsed = 0.0, at = 151.5, starting = true).heldUntilStarted(pressed).timedStart(pressed, 151.5)
        assertTrue(named.showsStarting)
        assertFalse(told("b", elapsed = 0.2, at = 152.0).heldUntilStarted(named).timedStart(named, 152.0).showsStarting)
    }

    @Test
    fun aPausedSpeakerThatGoesOnQuicklyNeverShowsTheWait() {
        val pressed = pressed(PlaybackState.PAUSED)
        assertFalse(pressed.later(150.29).showsStarting)
        val heard = told("a", elapsed = 50.4, at = 150.2).copy(asked = 1, askedToPlay = 1).heldUntilStarted(pressed).timedStart(pressed, 150.2)
        assertFalse(heard.isStarting || heard.later(151.0).showsStarting)
        assertTrue(pressed.later(150.3).showsStarting)
    }

    @Test
    fun musicThatReplacesWhatIsHeardGetsTheGraceOnceItIsNamed() {
        val asked = playing.copy(asked = 1, askedToPlay = 1)
        val named = named.copy(asked = 1, askedToPlay = 1).heldUntilStarted(asked).timedStart(asked, 150.0)
        assertFalse(named.later(151.9).showsStarting)
        assertTrue(named.later(152.0).showsStarting)
    }
}
