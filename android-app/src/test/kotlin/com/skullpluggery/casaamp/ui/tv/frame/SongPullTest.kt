package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.runtime.snapshots.Snapshot
import com.skullpluggery.casaamp.ui.common.withFrames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SongPullTest {
    private fun step(moved: Float, speed: Float = 0f, canSkip: Boolean = true) = songStep(moved, speed, fling = 1.5f, canSkip)

    @Test fun aSongPulledPastTheMiddleGivesWayToTheOneOnThatSide() {
        assertEquals(SongStep.Next, step(-0.6f))
        assertEquals(SongStep.Previous, step(0.6f))
        listOf(-0.4f, 0f, 0.4f).forEach { assertEquals(SongStep.None, step(it)) }
    }

    @Test fun aFlickNeedsNotGoFar() {
        assertEquals(SongStep.Next, step(-0.1f, speed = -2f))
        assertEquals(SongStep.Previous, step(0.1f, speed = 2f))
    }

    @Test fun aFlickBackTakesTheSongBack() {
        assertEquals(SongStep.None, step(-0.6f, speed = 2f))
        assertEquals(SongStep.None, step(0.6f, speed = -2f))
    }

    private var next = 0
    private var previous = 0

    private fun TestScope.songs(canSkip: Boolean = true, motion: Boolean = true) = SongPull(withFrames()).also {
        it.width = 400f
        it.canSkip = canSkip
        it.motion = motion
        it.song = "one"
        it.onNext = { next++ }
        it.onPrevious = { previous++ }
    }

    private fun SongPull.swiped(vararg by: Float, speed: Float = 0f) {
        start()
        by.forEach(::pull)
        letGo(speed, fling = 600f)
    }

    @Test fun withoutAnotherSongItOnlyGivesALittle() = runTest {
        assertEquals(SongStep.None, step(-0.9f, speed = -9f, canSkip = false))
        val songs = songs(canSkip = false)
        songs.start()
        songs.pull(-200f)
        assertEquals(-0.15f, songs.moved, 0.0001f)
        songs.letGo(speed = -5_000f, fling = 600f)
        advanceTimeBy(3_000)
        assertEquals(0f, songs.moved)
        assertEquals(0, next)
    }

    @Test fun itGoesNoFurtherThanItsOwnWidth() = runTest {
        val songs = songs()
        songs.start()
        songs.pull(560f)
        assertEquals(1f, songs.moved)
        assertEquals(0f, songs.alpha)
    }

    @Test fun aFlickWithinOneFrameIsNotLostAndNeverLeavesTheSongPartway() = runTest {
        val songs = songs()
        songs.swiped(20f, 20f, 20f)
        assertEquals(0.15f, songs.moved, 0.0001f)
        advanceTimeBy(3_000)
        assertEquals(0f, songs.moved)
    }

    @Test fun theOtherSongComesInFromTheOtherSideOnceItIsKnown() = runTest {
        val songs = songs()
        songs.swiped(-240f)
        advanceTimeBy(1_000)
        assertEquals(1, next)
        assertEquals(-1f, songs.moved, "gone until the server says what plays")
        Snapshot.withMutableSnapshot { songs.song = "two" }
        advanceTimeBy(100)
        assertTrue(songs.moved > 0f)
        advanceTimeBy(3_000)
        assertEquals(0f, songs.moved)
    }

    @Test fun aSongThatNeverChangesComesBack() = runTest {
        val songs = songs()
        songs.swiped(240f)
        advanceTimeBy(5_000)
        assertEquals(1, previous)
        assertEquals(0f, songs.moved)
    }

    @Test fun aFingerThatComesWhileTheOtherSongIsAwaitedEndsTheWait() = runTest {
        val songs = songs()
        songs.swiped(240f)
        advanceTimeBy(800)
        assertEquals(1f, songs.moved)
        songs.swiped(-400f)
        advanceTimeBy(400)
        assertEquals(0f, songs.moved, 0.0001f)
        repeat(200) {
            advanceTimeBy(16)
            assertEquals(0f, songs.moved, 0.0001f)
        }
    }

    @Test fun aFingerTakesTheSongOnItsWayBack() = runTest {
        val songs = songs()
        songs.swiped(160f)
        advanceTimeBy(60)
        val at = songs.moved
        assertTrue(at in 0.01f..0.39f)
        songs.start()
        advanceTimeBy(500)
        assertEquals(at, songs.moved)
        songs.letGo(speed = 0f, fling = 600f)
        advanceTimeBy(3_000)
        assertEquals(0f, songs.moved)
    }

    @Test fun withoutMotionItIsInItsPlaceAtOnce() = runTest {
        val songs = songs(motion = false)
        songs.swiped(-240f)
        advanceTimeBy(1)
        Snapshot.withMutableSnapshot { songs.song = "two" }
        advanceTimeBy(1)
        assertEquals(1, next)
        assertEquals(0f, songs.moved)
    }
}
