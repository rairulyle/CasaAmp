package com.skullpluggery.casaamp.ui.tv.nowplaying

import android.view.KeyEvent
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test

private const val DURATION = 240
private const val SKIP = 10

class SeekBarSemanticsTest {
    @get:Rule
    val rule = screenRule()

    private val position = mutableDoubleStateOf(72.4)
    private val sought = mutableListOf<Int>()
    private val skipped = mutableListOf<Int>()
    private val bar get() = rule.onNode(hasContentDescription("Playback position"))

    private fun shows(seekable: Boolean) = rule.show {
        ProgressBar(position, DURATION, seekable, SKIP, onSkip = { skipped += it }, onSeek = { sought += it }, down = FocusRequester.Default)
    }

    private fun assertTells(seconds: Float, words: String) {
        bar.assertRangeInfoEquals(ProgressBarRangeInfo(seconds, 0f..DURATION.toFloat(), steps = DURATION / SKIP - 1))
        bar.assert(hasStateDescription(words))
    }

    @Test
    fun itTellsThePositionInWordsButNotEverySecond() {
        shows(seekable = true)
        assertTells(72f, "1 minute 12 seconds of 4 minutes")
        position.doubleValue = 79.0
        rule.settle()
        assertTells(72f, "1 minute 12 seconds of 4 minutes")
        position.doubleValue = 121.0
        rule.settle()
        assertTells(121f, "2 minutes 1 second of 4 minutes")
    }

    @Test
    fun aStepGoesOnFromWhereTheMusicIs() {
        shows(seekable = true)
        position.doubleValue = 79.0
        rule.settle()
        bar.performSemanticsAction(SemanticsActions.SetProgress) { it(72f + SKIP) }
        position.doubleValue = 89.0
        rule.settle()
        assertEquals(listOf(79 + SKIP), sought)
        assertTells(89f, "1 minute 29 seconds of 4 minutes")
    }

    @Test
    fun aScreenReaderSeeksAndHearsTheNewPlaceBeforeTheServerAnswers() {
        shows(seekable = true)
        bar.performSemanticsAction(SemanticsActions.SetProgress) { it(180f) }
        rule.mainClock.advanceTimeByFrame()
        assertTells(180f, "3 minutes of 4 minutes")
        bar.performSemanticsAction(SemanticsActions.SetProgress) { it(DURATION.toFloat()) }
        assertEquals(listOf(180, DURATION - 1), sought)
    }

    @Test
    fun whatCannotBeSoughtOnlyTellsItsPosition() {
        shows(seekable = false)
        assertTells(72f, "1 minute 12 seconds of 4 minutes")
        bar.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetProgress))
    }

    @Test
    fun theRemoteStillSkips() {
        shows(seekable = true)
        bar.requestFocus()
        rule.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        rule.settle()
        rule.press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(listOf(SKIP, -SKIP), skipped)
        assertEquals(emptyList(), sought)
    }
}
