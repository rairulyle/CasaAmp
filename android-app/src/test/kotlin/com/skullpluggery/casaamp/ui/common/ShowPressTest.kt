package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class ShowPressTest {
    private val interactions = MutableInteractionSource()
    private val press = PressInteraction.Press(Offset.Zero)
    private val seen = mutableListOf<Interaction>()
    private val finger = CompletableDeferred<Boolean>()

    private fun TestScope.pressing() = run {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { interactions.interactions.collect(seen::add) }
        launch { showPress(interactions, press) { finger.await() } }.also { runCurrent() }
    }

    private fun kinds() = seen.map { it::class }

    @Test
    fun aQuickTapLightsUpAndGoesOut() = runTest {
        pressing()
        finger.complete(true)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(PressInteraction.Press::class, PressInteraction.Release::class), kinds())
    }

    @Test
    fun aQuickTapCutShortStillGoesOut() = runTest {
        val job = pressing()
        finger.complete(true)
        advanceTimeBy(20.milliseconds)
        job.cancel()
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(PressInteraction.Press::class, PressInteraction.Release::class), kinds())
    }

    @Test
    fun aHeldPressCutShortStillGoesOut() = runTest {
        val job = pressing()
        advanceTimeBy(200.milliseconds)
        job.cancel()
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(PressInteraction.Press::class, PressInteraction.Cancel::class), kinds())
    }

    @Test
    fun aScrollThatStartsAtOnceLightsNothing() = runTest {
        pressing()
        finger.complete(false)
        testScheduler.advanceUntilIdle()
        assertEquals(emptyList(), kinds())
    }
}
