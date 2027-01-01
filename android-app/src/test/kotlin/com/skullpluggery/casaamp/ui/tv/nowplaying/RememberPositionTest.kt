package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private object NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
class RememberPositionTest {
    private class Track(val title: String, val startedAt: Long, val from: Double)

    private val screen = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }

    @AfterTest
    fun after() = Dispatchers.resetMain()

    private fun TestScope.show(content: @Composable () -> Unit) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val frames = object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                delay(16)
                return onFrame(currentTime * 1_000_000)
            }
        }
        val recomposer = Recomposer(backgroundScope.coroutineContext + frames)
        backgroundScope.launch(frames) { recomposer.runRecomposeAndApplyChanges() }
        Composition(NoNodes, recomposer).setContent { CompositionLocalProvider(LocalLifecycleOwner provides screen, content) }
    }

    private fun TestScope.pass(millis: Long) = repeat((millis / 16).toInt()) {
        Snapshot.sendApplyNotifications()
        advanceTimeBy(16)
    }

    @Test
    fun everyFrameShowsATitleWithItsOwnPosition() = runTest {
        var track by mutableStateOf(Track("long", startedAt = 0, from = 101.0))
        val shown = mutableListOf<Pair<String, Int>>()
        show {
            val now = track
            val position = rememberPosition(remember(now) { { now.from + (currentTime - now.startedAt) / 1_000.0 } })
            val seconds = position.value.toInt()
            SideEffect { shown += now.title to seconds }
        }
        pass(1_100)
        track = Track("short", startedAt = currentTime, from = 0.0)
        pass(1_100)
        assertEquals(listOf("long" to 101, "long" to 102, "short" to 0, "short" to 1), shown.distinct())
    }

    @Test
    fun thePositionRestsWhileTheScreenIsNotShown() = runTest {
        var reads = 0
        show { rememberPosition(remember { { (++reads).toDouble() } }) }
        pass(1_000)
        screen.lifecycle.currentState = Lifecycle.State.CREATED
        val before = reads
        pass(5_000)
        assertEquals(before, reads)
        screen.lifecycle.currentState = Lifecycle.State.STARTED
        pass(1_000)
        assertTrue(reads >= before + 4)
    }
}
