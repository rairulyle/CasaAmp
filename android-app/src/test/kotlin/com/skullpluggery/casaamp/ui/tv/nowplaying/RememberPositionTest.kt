package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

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

    @Test
    fun everyFrameShowsATitleWithItsOwnPosition() = runTest {
        val frames = object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                delay(16)
                return onFrame(currentTime * 1_000_000)
            }
        }
        val recomposer = Recomposer(backgroundScope.coroutineContext + frames)
        backgroundScope.launch(frames) { recomposer.runRecomposeAndApplyChanges() }
        var track by mutableStateOf(Track("long", startedAt = 0, from = 101.0))
        val shown = mutableListOf<Pair<String, Int>>()
        Composition(NoNodes, recomposer).setContent {
            val now = track
            val position = rememberPosition(remember(now) { { now.from + (currentTime - now.startedAt) / 1_000.0 } })
            val seconds = position.value.toInt()
            SideEffect { shown += now.title to seconds }
        }
        fun pass(millis: Long) = repeat((millis / 16).toInt()) {
            Snapshot.sendApplyNotifications()
            advanceTimeBy(16)
        }
        pass(1_100)
        track = Track("short", startedAt = currentTime, from = 0.0)
        pass(1_100)
        assertEquals(listOf("long" to 101, "long" to 102, "short" to 0, "short" to 1), shown.distinct())
    }
}
