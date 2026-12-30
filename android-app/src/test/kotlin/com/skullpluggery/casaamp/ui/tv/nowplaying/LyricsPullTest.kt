package com.skullpluggery.casaamp.ui.tv.nowplaying

import com.skullpluggery.casaamp.ui.common.withFrames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsPullTest {
    private fun TestScope.stage(open: Boolean = false, motion: Boolean = true) = LyricsStage(withFrames(), open).also { it.motion = motion }

    private fun TestScope.settle() = advanceTimeBy(5_000)

    @Test fun theyStandWhereTheyStart() = runTest {
        assertEquals(0f, stage().progress)
        assertFalse(stage().shown)
        assertEquals(1f, stage(open = true).progress)
        assertTrue(stage(open = true).playerGone)
    }

    @Test fun everyPullWithinOneFrameCountsAndTheCardFollowsAtOnce() = runTest {
        val stage = stage()
        stage.take()
        repeat(5) { stage.move(0.1f) }
        assertEquals(0.5f, stage.progress, 0.0001f)
        assertFalse(stage.playerGone, "the player stays under a finger")
        stage.letGo(0f)
        settle()
        assertEquals(1f, stage.progress)
        assertTrue(stage.open)
    }

    @Test fun aSmallPullGoesBackAllTheWay() = runTest {
        val stage = stage()
        stage.take()
        stage.move(0.2f)
        stage.letGo(0f)
        settle()
        assertEquals(0f, stage.progress)
        assertFalse(stage.shown)
    }

    @Test fun aFingerTakesThemOnTheirWay() = runTest {
        val stage = stage()
        stage.show()
        advanceTimeBy(300)
        val at = stage.progress
        assertTrue(at in 0.05f..0.95f)
        stage.take()
        assertEquals(at, stage.progress)
        advanceTimeBy(500)
        assertEquals(at, stage.progress, "held still, they stay")
        stage.move(-1f)
        stage.letGo(-2f)
        settle()
        assertEquals(0f, stage.progress)
        assertFalse(stage.open)
    }

    @Test fun turnedRoundOnTheWayTheyGoToTheLastOneAskedFor() = runTest {
        val stage = stage()
        stage.show()
        advanceTimeBy(200)
        stage.hide()
        advanceTimeBy(50)
        stage.show()
        settle()
        assertEquals(1f, stage.progress)
    }

    @Test fun theOtherEndIsReadyBeforeTheySetOut() = runTest {
        val stage = stage()
        stage.show()
        advanceTimeBy(40)
        assertTrue(stage.setsOut && stage.shown)
        assertEquals(0f, stage.progress)
        settle()
        assertFalse(stage.setsOut)
    }

    @Test fun withoutMotionTheyAreThereAtOnce() = runTest {
        val stage = stage(motion = false)
        stage.show()
        advanceTimeBy(1)
        assertEquals(1f, stage.progress)
        stage.hide()
        advanceTimeBy(1)
        assertEquals(0f, stage.progress)
    }
}
