package com.skullpluggery.casaamp.core.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class VolumeHintTest {
    private val bedroom = VolumeTarget("bedroom", "Bedroom", followers = 0, grouped = false, level = 30, muted = false, canMute = true)
    private val living = VolumeTarget("living", "Living Room", followers = 1, grouped = true, level = 40, muted = false, canMute = true)
    private val target = MutableStateFlow<VolumeTarget?>(bedroom)

    private fun TestScope.after(hint: VolumeHint, change: () -> Unit): VolumeTarget? {
        change()
        runCurrent()
        return hint.shown.value
    }

    @Test fun itTellsOfTheSelectedSpeakerOnce() = runTest {
        val hint = VolumeHint(target, backgroundScope)
        assertNull(after(hint) {})
        assertEquals(bedroom, after(hint, hint::ownVolumeChanged))
        assertNull(after(hint, hint::done))
        assertNull(after(hint, hint::ownVolumeChanged), "told already")
    }

    @Test fun anotherSpeakerOrGroupIsToldOfToo() = runTest {
        val hint = VolumeHint(target, backgroundScope)
        after(hint, hint::ownVolumeChanged)
        assertNull(after(hint) { target.value = living }, "what it told of is not selected any more")
        assertEquals(living, after(hint, hint::ownVolumeChanged))
    }

    @Test fun itSaysNothingWhileThisDeviceIsTheSpeaker() = runTest {
        target.value = null
        val hint = VolumeHint(target, backgroundScope)
        assertNull(after(hint, hint::ownVolumeChanged))
        assertNull(after(hint) { target.value = bedroom }, "nor later for a change from before")
        assertEquals(bedroom, after(hint, hint::ownVolumeChanged))
    }
}
