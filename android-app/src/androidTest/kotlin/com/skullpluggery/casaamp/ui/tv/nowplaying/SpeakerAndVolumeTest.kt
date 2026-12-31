package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test

private const val FRAMES = 60
private const val LARGEST_STEP = 0.25f

class SpeakerAndVolumeTest {
    @get:Rule
    val rule = screenRule()

    private val bedroom = VolumeTarget("bedroom", "Bedroom", followers = 0, grouped = false, level = 40, muted = false, canMute = true)
    private var volume by mutableStateOf<VolumeTarget?>(null)
    private var name by mutableStateOf("Bedroom")

    private val slider = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
    private val speaker = hasClickAction() and hasText("Bedroom")

    private fun shows(first: VolumeTarget?, motion: Boolean = true) {
        volume = first
        rule.show(motion = motion) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SpeakerAndVolume(volume, bar = 96.dp, onMove = { _, _ -> }, onMute = {}) { glyph, _ -> SpeakerLine(name, available = true, onClick = {}, glyph = glyph) }
            }
        }
    }

    private fun sliderSeen() = rule.onAllNodes(slider).fetchSemanticsNodes().singleOrNull()?.boundsInRoot?.width ?: 0f
    private fun speakerLeft() = rule.onNode(speaker).fetchSemanticsNode().positionInRoot.x

    private fun eachFrame() = List(FRAMES) {
        rule.mainClock.advanceTimeByFrame()
        sliderSeen() to speakerLeft()
    }

    private fun assertGlides(places: List<Float>) {
        val way = abs(places.last() - places.first())
        assertTrue(way > 1f, "goes nowhere: $places")
        assertTrue(places.zipWithNext().all { (from, to) -> abs(to - from) <= way * LARGEST_STEP + 1f }, "jumps: $places")
    }

    private fun changesTo(next: VolumeTarget?): List<Pair<Float, Float>> {
        val before = sliderSeen() to speakerLeft()
        volume = next
        return listOf(before) + eachFrame()
    }

    @Test
    fun theVolumeOfAnotherSpeakerMakesItsRoomBesideTheNameAndGivesItBack() {
        shows(null)
        listOf(bedroom, null).forEach { next ->
            val frames = changesTo(next)
            assertGlides(frames.map { it.first })
            assertGlides(frames.map { it.second })
        }
        assertEquals(0f, sliderSeen())
    }

    @Test
    fun itTurnsBackMidway() {
        shows(null)
        val rest = speakerLeft()
        volume = bedroom
        rule.frames(8)
        val midway = sliderSeen() to speakerLeft()
        volume = null
        rule.frames(1)
        assertTrue(midway.first > 0f && abs(sliderSeen() - midway.first) < 60f, "jumps from ${midway.first} to ${sliderSeen()}")
        rule.settle()
        assertEquals(rest, speakerLeft(), 1f)
    }

    @Test
    fun itIsThereFromTheFirstFrameWhereTheSpeakerHasOne() {
        shows(bedroom)
        val atOnce = sliderSeen()
        rule.settle()
        assertTrue(atOnce > 0f)
        assertEquals(atOnce, sliderSeen())
    }

    @Test
    fun withReducedEffectsItTakesItsRoomAtOnce() {
        shows(null, motion = false)
        listOf(bedroom, null).forEach { next ->
            val places = changesTo(next).map { it.second }
            assertTrue(places.distinct().size <= 2, "moves: $places")
        }
    }

    @Test
    fun theSpeakersNameKeepsTheFocusAsTheVolumeComesAndGoes() {
        shows(null)
        rule.onNode(speaker).requestFocus()
        listOf(bedroom, null).forEach { next ->
            changesTo(next)
            rule.onNode(speaker).assertIsFocused()
        }
    }

    @Test
    fun theFocusedVolumeKeepsTheFocusAsItsSpeakerChanges() {
        shows(bedroom)
        rule.onNode(slider).requestFocus()
        changesTo(bedroom.copy(playerId = "kitchen", level = 70))
        rule.onNode(slider).assertIsFocused()
    }
}
