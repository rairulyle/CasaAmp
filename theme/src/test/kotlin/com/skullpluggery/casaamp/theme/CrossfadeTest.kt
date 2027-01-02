package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CrossfadeTest {
    /* Frames every 16 ms of the test's virtual time, so an animation runs as the clock is advanced. */
    private fun TestScope.frames() = object : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            delay(16)
            return onFrame(currentTime * 1_000_000)
        }
    }

    @Test
    fun theFirstValueShowsAtOnceEvenWhenACrossfadeIsAsked() = runBlocking {
        val fade = Crossfade<String>()
        fade.show("a", crossfade = true)
        assertEquals("a", fade.above)
        assertNull(fade.below)
        assertEquals(1f, fade.fade)
    }

    @Test
    fun withoutACrossfadeTheNextValueReplacesTheShownOne() = runBlocking {
        val fade = Crossfade<String>()
        fade.show("a", crossfade = false)
        fade.show("b", crossfade = false)
        assertEquals("b", fade.above)
        assertNull(fade.below)
        assertEquals(1f, fade.fade)
    }

    @Test
    fun showingTheSameValueAgainChangesNothing() = runBlocking {
        val fade = Crossfade<String>()
        fade.show("a", crossfade = false)
        fade.show("a", crossfade = true)
        assertEquals("a", fade.above)
        assertNull(fade.below)
        assertEquals(1f, fade.fade)
    }

    @Test
    fun aClearedCrossfadeShowsTheNextValueAtOnce() = runBlocking {
        val fade = Crossfade<String>()
        fade.show("old", crossfade = false)
        fade.clear()
        assertNull(fade.above)
        fade.show("new", crossfade = true)
        assertEquals("new", fade.above)
        assertNull(fade.below)
        assertEquals(1f, fade.fade)
    }

    private fun TestScope.cutShortAfter(millis: Long): Crossfade<String> {
        val fade = Crossfade<String>()
        backgroundScope.launch { fade.show("a", crossfade = false) }
        runCurrent()
        val showing = launch(frames()) { fade.show("b", crossfade = true) }
        advanceTimeBy(millis)
        showing.cancel()
        runCurrent()
        return fade
    }

    @Test
    fun aCrossfadeCutShortLeavesOneValueAtFullStrength() = runTest {
        val late = cutShortAfter(450)
        assertEquals("b", late.above)
        assertNull(late.below)
        assertEquals(1f, late.fade)
        val early = cutShortAfter(100)
        assertEquals("a", early.above)
        assertNull(early.below)
        assertEquals(1f, early.fade)
    }

    /* The caller's effect is started anew whenever the value on top changes, so a cancelled one is not the end of the fade. */
    @Test
    fun aRunCutShortNeverBringsThePreviousValueBack() = runTest {
        listOf(false, true).forEach { fadeOut ->
            val fade = Crossfade<String>(fadeOut)
            fade.begin("old", crossfade = false)
            fade.begin("new", crossfade = true)
            val first = launch(frames()) { fade.run("new") }
            advanceTimeBy(100)
            first.cancel()
            runCurrent()
            val reached = fade.fade
            assertEquals("new", fade.above)
            assertEquals("old", fade.below)
            assertTrue(reached in 0.01f..0.49f, "$reached")
            launch(frames()) { fade.run("new") }
            advanceTimeBy(32)
            assertTrue(fade.fade >= reached, "the fade started over: ${fade.fade} after $reached")
            advanceTimeBy(1_000)
            assertEquals(listOf("new" to 1f), fade.shown())
        }
    }

    @Test
    fun theCrossfadeThatTookOverIsNotCutByTheOneItReplaced() = runTest {
        val fade = Crossfade<String>()
        fade.show("a", crossfade = false)
        val first = launch(frames()) { fade.show("b", crossfade = true) }
        advanceTimeBy(400)
        val second = launch(frames()) { fade.show("c", crossfade = true) }
        runCurrent()
        first.cancel()
        runCurrent()
        assertEquals("c", fade.above)
        assertTrue(fade.fade < 1f, "still fading: ${fade.fade}")
        advanceTimeBy(1_000)
        assertEquals("c", fade.above)
        assertNull(fade.below)
        assertEquals(1f, fade.fade)
        second.join()
    }

    @Test
    fun beginPutsTheNextValueOnTopAtOnceStillInvisible() {
        val fade = Crossfade<String>()
        fade.begin("a", crossfade = false)
        assertTrue(fade.begin("b", crossfade = true))
        assertEquals("b", fade.above)
        assertEquals("a", fade.below)
        assertEquals(0f, fade.fade)
    }

    private fun Crossfade<String>.shown() = mutableListOf<Pair<String, Float>>().also { list -> forEachShown { value, alpha -> list += value to alpha } }

    /* Steps the fade frame by frame until it has reached `at`. */
    private fun TestScope.fadeTo(fade: Crossfade<String>, at: Float) {
        while (fade.fade < at) advanceTimeBy(16)
    }

    @Test
    fun valuesThatDoNotCoverEachOtherFadeOutAsTheNextFadesIn() = runTest {
        val fade = Crossfade<String>(fadeOut = true)
        fade.begin("a", crossfade = false)
        fade.begin("b", crossfade = true)
        assertEquals(listOf("a" to 1f, "b" to 0f), fade.shown())
        launch(frames()) { fade.run("b") }
        fadeTo(fade, 0.5f)
        val (outgoing, incoming) = fade.shown()
        assertEquals(0.5f, incoming.second, 0.1f)
        assertEquals(1f, outgoing.second + incoming.second, 1e-6f)
        advanceTimeBy(1_000)
        assertEquals(listOf("b" to 1f), fade.shown())
    }

    @Test
    fun aChangeMidFadeKeepsTheFadingOutValueAtTheStrengthItHad() = runTest {
        val fade = Crossfade<String>(fadeOut = true)
        fade.begin("a", crossfade = false)
        fade.begin("b", crossfade = true)
        launch(frames()) { fade.run("b") }
        fadeTo(fade, 0.7f)
        val (outgoing, kept) = fade.shown()
        fade.begin("c", crossfade = true)
        val strength = kept.second
        assertEquals(listOf(outgoing, "b" to strength, "c" to 0f), fade.shown())
        launch(frames()) { fade.run("c") }
        fadeTo(fade, 0.5f)
        val (_, held, incoming) = fade.shown()
        assertEquals(strength * (1 - incoming.second), held.second, 1e-6f)
        advanceTimeBy(1_000)
        assertEquals(listOf("c" to 1f), fade.shown())
    }

    /* From a fade "a" to "b", changes again each time the fade in flight reaches the next of `at`, and returns the
       largest change of any value's strength from one frame to the next (a value not shown is at 0), from just
       before the first change to the end. */
    private fun TestScope.largestStepWhenChangedAt(vararg at: Float): Float {
        val fade = Crossfade<String>(fadeOut = true)
        fade.begin("a", crossfade = false)
        fade.begin("b", crossfade = true)
        launch(frames()) { fade.run("b") }
        var largest = 0f
        var previous = emptyMap<String, Float>()
        fun step() {
            val now = fade.shown().toMap()
            (previous.keys + now.keys).forEach { value -> largest = maxOf(largest, kotlin.math.abs((now[value] ?: 0f) - (previous[value] ?: 0f))) }
            previous = now
        }
        at.forEachIndexed { index, point ->
            while (fade.fade < point) {
                advanceTimeBy(16)
                if (index > 0) step()
            }
            if (index == 0) previous = fade.shown().toMap()
            val next = "v$index"
            fade.begin(next, crossfade = true)
            step()
            launch(frames()) { fade.run(next) }
        }
        repeat(50) {
            advanceTimeBy(16)
            step()
        }
        assertEquals(listOf("v${at.lastIndex}" to 1f), fade.shown())
        return largest
    }

    @Test
    fun aChangeMidFadeMovesNoValueByMoreThanAFramesStep() = runTest {
        listOf(0.3f, 0.7f).forEach { at ->
            val step = largestStepWhenChangedAt(at)
            assertTrue(step < 0.1f, "a change at $at moved a value by $step in one frame")
        }
    }

    @Test
    fun aThirdChangeMidFadeMovesNoValueByMoreThanAFramesStep() = runTest {
        listOf(floatArrayOf(0.3f, 0.3f), floatArrayOf(0.7f, 0.3f), floatArrayOf(0.3f, 0.7f), floatArrayOf(0.2f, 0.2f), floatArrayOf(0.5f, 0.5f)).forEach { at ->
            val step = largestStepWhenChangedAt(*at)
            assertTrue(step < 0.1f, "changes at ${at.toList()} moved a value by $step in one frame")
        }
    }

    @Test
    fun anOpaqueValueStaysWholeUnderTheOneFadingIn() = runTest {
        val fade = Crossfade<String>()
        fade.begin("a", crossfade = false)
        fade.begin("b", crossfade = true)
        launch(frames()) { fade.run("b") }
        fadeTo(fade, 0.5f)
        assertEquals("a" to 1f, fade.shown().first())
        advanceTimeBy(1_000)
    }

    /* What shows through opaque values drawn over one another, "light" being the strength of those that are not the dark behind. */
    private fun Crossfade<String>.light() = shown().fold(0f) { light, (_, strength) -> light * (1 - strength) + strength }

    @Test
    fun opaqueValuesChangedMidFadeNeverLetTheDarkBehindThemThrough() = runTest {
        listOf(true, false).forEach { fromNothing ->
            val fade = Crossfade<String>()
            fade.begin("v0", crossfade = true, fromNothing = fromNothing)
            var light = fade.light()
            var running = launch(frames()) { fade.run("v0") }
            listOf("v1", "v2", "v3", "v4", "v5", "v6").forEach { next ->
                repeat(12) {
                    advanceTimeBy(16)
                    assertTrue(fade.light() >= light - 1e-4f, "darker before $next: ${fade.light()} after $light")
                    light = fade.light()
                }
                fade.begin(next, crossfade = true)
                assertEquals(light, fade.light(), 1e-4f)
                running.cancel()
                running = launch(frames()) { fade.run(next) }
            }
            advanceTimeBy(1_000)
            assertEquals(listOf("v6" to 1f), fade.shown())
        }
    }

    @Test
    fun withNothingToFadeRunEndsAtOnce() = runTest {
        val fade = Crossfade<String>()
        fade.begin("a", crossfade = false)
        val running = launch(frames()) { fade.run("a") }
        runCurrent()
        assertTrue(running.isCompleted)
        assertEquals(0L, currentTime)
    }

    @Test
    fun theFirstValueCanFadeInFromNothing() = runTest {
        val fade = Crossfade<String>()
        assertTrue(fade.begin("a", crossfade = true, fromNothing = true))
        assertEquals(0f, fade.fade)
        val shown = mutableListOf<Pair<String, Float>>()
        fade.forEachShown { value, alpha -> shown += value to alpha }
        assertEquals(listOf("a" to 0f), shown)
        launch(frames()) { fade.run("a") }
        advanceTimeBy(1_000)
        assertEquals(1f, fade.fade)
    }

    @Test
    fun onARideAChangeIsAsFarAsTheRide() = runTest {
        val fade = Crossfade<String>()
        fade.show("page", crossfade = false)
        val ride = mutableStateOf<Float?>(0f)
        val change = launch(frames()) { fade.show("behind", crossfade = true) { ride.value } }
        runCurrent()
        listOf(0.2f, 0.7f, 0.4f).forEach { far ->
            ride.value = far
            Snapshot.sendApplyNotifications()
            runCurrent()
            assertEquals(far, fade.fade, 0.001f)
        }
        ride.value = null
        Snapshot.sendApplyNotifications()
        change.join()
        assertEquals(1f, fade.fade)
    }

    @Test
    fun aRideThatGoesBackLeavesWhatWasThere() = runTest {
        val fade = Crossfade<String>()
        fade.show("page", crossfade = false)
        val ride = mutableStateOf<Float?>(0f)
        val change = launch(frames()) { fade.show("behind", crossfade = true) { ride.value } }
        runCurrent()
        listOf(0.6f, 0f, null).forEach { far ->
            ride.value = far
            Snapshot.sendApplyNotifications()
            runCurrent()
        }
        change.join()
        assertEquals("page", fade.above)
        assertNull(fade.below)
    }

    @Test
    fun aChangeThatJoinsARideOnTheWayBeginsFromNothing() = runTest {
        val fade = Crossfade<String>()
        fade.show("library", crossfade = false)
        val ride = mutableStateOf<Float?>(0.5f)
        val change = launch(frames()) { fade.show("page", crossfade = true) { ride.value } }
        runCurrent()
        assertEquals(0f, fade.fade)
        ride.value = 0.75f
        Snapshot.sendApplyNotifications()
        runCurrent()
        assertEquals(0.5f, fade.fade, 0.001f)
        change.cancel()
    }
}
