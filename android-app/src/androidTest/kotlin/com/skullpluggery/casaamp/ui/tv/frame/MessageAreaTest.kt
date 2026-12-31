package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasText
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test

private const val FRAMES = 40
private const val LARGEST_STEP = 0.3f

class MessageAreaTest {
    @get:Rule
    val rule = screenRule()

    private var first by mutableStateOf<String?>(null)
    private var second by mutableStateOf<String?>(null)

    private fun shows(atTop: Boolean, motion: Boolean = true) = rule.show(motion = motion) {
        Box(modifier = Modifier.fillMaxSize()) {
            MessageArea(PillPlace(atTop, away = 40.dp, start = 0.dp, end = 0.dp)) {
                MessagePill(first) { PillWords(it) }
                MessagePill(second) { PillWords(it) }
            }
        }
    }

    private fun seen(text: String): Rect = rule.onNode(hasText(text)).fetchSemanticsNode().boundsInRoot

    private fun eachFrame(text: String) = List(FRAMES) {
        rule.mainClock.advanceTimeByFrame()
        seen(text).top
    }

    @Test
    fun oneThatComesAloneAtTheTopIsInItsPlaceFromTheStart() = comesAlone(atTop = true)

    @Test
    fun oneThatComesAloneAtTheBottomIsInItsPlaceFromTheStart() = comesAlone(atTop = false)

    private fun comesAlone(atTop: Boolean) {
        shows(atTop)
        first = "Reconnecting"
        rule.frames(2)
        assertEquals(1, eachFrame("Reconnecting").toSet().size)
    }

    @Test
    fun atTheBottomTheOneThatWasThereRisesForTheNextAndSinksAfterIt() {
        shows(atTop = false)
        first = "Added to queue"
        rule.settle()
        val alone = seen("Added to queue")
        second = "Reconnecting"
        val rising = eachFrame("Added to queue")
        assertTrue(rising.zipWithNext().all { (before, after) -> after <= before + 0.5f }, "$rising")
        val way = rising.first() - rising.last()
        assertTrue(rising.zipWithNext().all { (before, after) -> before - after <= way * LARGEST_STEP }, "$rising")
        rule.settle()
        assertEquals(alone, seen("Reconnecting").copy(left = alone.left, right = alone.right))
        assertTrue(seen("Added to queue").bottom < seen("Reconnecting").top)
        second = null
        rule.settle()
        assertEquals(alone, seen("Added to queue"))
    }

    @Test
    fun withReducedEffectsTheyAreInPlaceAtOnce() {
        shows(atTop = false, motion = false)
        first = "Added to queue"
        rule.settle()
        second = "Reconnecting"
        rule.frames(2)
        assertEquals(1, eachFrame("Added to queue").toSet().size)
    }
}
