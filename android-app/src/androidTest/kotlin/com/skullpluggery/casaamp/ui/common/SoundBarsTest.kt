package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.show
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val BARS = "bars"
private const val VOICE = "voice"
private const val ROUND_MILLIS = 2_400L

class SoundBarsTest {
    @get:Rule val rule = screenRule()

    private fun pixels(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap().buffer.toList()

    private fun framesOfARound(tag: String) = List(6) {
        rule.mainClock.advanceTimeBy(ROUND_MILLIS / 7)
        pixels(tag)
    }

    /* A test's clock drops a repeating animation that starts before it is held. */
    private fun bars(sounds: Boolean, motion: Boolean) {
        var on by mutableStateOf(false)
        rule.show(motion = motion) {
            SoundBars(sounds = on, contentDescription = null, modifier = Modifier.size(40.dp).testTag(BARS), tint = Color.White)
        }
        on = sounds
    }

    @Test
    fun theyMoveWhileThereIsSound() {
        bars(sounds = true, motion = true)
        assertTrue(framesOfARound(BARS).distinct().size > 4)
    }

    @Test
    fun theyStandStillWithoutSound() {
        bars(sounds = false, motion = true)
        assertEquals(1, framesOfARound(BARS).distinct().size)
    }

    @Test
    fun theyStandStillWithEffectsReduced() {
        bars(sounds = true, motion = false)
        assertEquals(1, framesOfARound(BARS).distinct().size)
    }

    @Test
    fun aVoiceChangesThemAndTheButtonKeepsFocus() {
        val voice = VoiceInput(available = true)
        val field = FocusRequester()
        rule.show { VoiceButton(voice, contentDescription = "Search by voice", fieldFocus = field, modifier = Modifier.testTag(VOICE)) }
        rule.onNode(hasTestTag(VOICE)).requestFocus()
        rule.mainClock.advanceTimeBy(ROUND_MILLIS)
        voice.listens()
        rule.mainClock.advanceTimeBy(ROUND_MILLIS)
        rule.onNode(hasTestTag(VOICE)).assertIsFocused()
        val quiet = pixels(VOICE)
        voice.hears(1f)
        rule.mainClock.advanceTimeBy(ROUND_MILLIS)
        assertNotEquals(quiet, pixels(VOICE))
        rule.onNode(hasTestTag(VOICE)).assertIsFocused()
    }
}
