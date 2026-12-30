package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope

internal const val FRAME_MILLIS = 16L

@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.frameClock() = object : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        delay(FRAME_MILLIS)
        return onFrame(testScheduler.currentTime * 1_000_000)
    }
}

internal fun TestScope.withFrames() = CoroutineScope(backgroundScope.coroutineContext + frameClock())
