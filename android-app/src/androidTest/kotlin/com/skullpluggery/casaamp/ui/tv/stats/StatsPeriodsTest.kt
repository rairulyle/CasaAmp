package com.skullpluggery.casaamp.ui.tv.stats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.statistics.ListeningStats
import com.skullpluggery.casaamp.core.statistics.PlayBucket
import com.skullpluggery.casaamp.core.statistics.StatsPeriod
import com.skullpluggery.casaamp.ui.common.LocalUnderBars
import com.skullpluggery.casaamp.ui.common.PointerUse
import com.skullpluggery.casaamp.ui.common.StatsContent
import com.skullpluggery.casaamp.ui.common.StatsUi
import com.skullpluggery.casaamp.ui.common.UnderBars
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule

private const val WINDOW = "window"
private const val FONT_SCALE = 0.9f
private const val IDLE_FRAMES = 60
private val cover = WindowLayout(360.dp, 840.dp, television = false, fontScale = FONT_SCALE)

/* The sections and the mini player over the end of the page. */
private val bars = UnderBars(bottom = 176.dp)
private val labels = mapOf(
    StatsPeriod.LAST_7_DAYS to "Last 7 days",
    StatsPeriod.LAST_30_DAYS to "Last 30 days",
    StatsPeriod.LAST_12_MONTHS to "Last 12 months",
    StatsPeriod.ALL_TIME to "All time",
)

class StatsPeriodsTest {
    @get:Rule val rule = screenRule()

    private var period by mutableStateOf(StatsPeriod.LAST_30_DAYS)
    private var plays by mutableStateOf(12)

    /* A tap, so that the screen is one that a finger uses. */
    private fun showsByTouch(layout: WindowLayout = cover) {
        rule.show(layout) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, layout.fontScale), LocalUnderBars provides bars) {
                PointerUse {
                    Box(Modifier.fillMaxSize().wrapContentSize(Alignment.TopStart, unbounded = true).size(layout.width, layout.height).testTag(WINDOW)) {
                        val stats = ListeningStats(period, (10..30).map { PlayBucket("2026-12-$it", plays) }, emptyList(), emptyList(), emptyList())
                        StatsScreen(StatsUi(period, StatsContent.Ready(stats), since = "2026-09-18"), baseUrl = "", onSelect = { period = it }, onItem = {}, onRetry = {})
                    }
                }
            }
        }
        rule.onNodeWithText(labels.getValue(StatsPeriod.LAST_7_DAYS)).performTouchInput { click() }
        rule.settle()
        assertEquals(StatsPeriod.LAST_7_DAYS, period)
    }

    private fun choose(chosen: StatsPeriod) {
        period = chosen
        rule.settle()
    }

    private fun left(of: StatsPeriod): Dp = rule.onNodeWithText(labels.getValue(of)).getUnclippedBoundsInRoot().left

    private fun assertWhole(chip: StatsPeriod) {
        val window = rule.onNodeWithTag(WINDOW).getUnclippedBoundsInRoot()
        val bounds = rule.onNodeWithText(labels.getValue(chip)).getUnclippedBoundsInRoot()
        assertTrue(bounds.left >= window.left && bounds.right <= window.right, "$chip at $bounds in $window")
    }

    private fun assertStill() {
        val places = List(IDLE_FRAMES) {
            rule.frames(1)
            left(StatsPeriod.LAST_30_DAYS)
        }
        assertEquals(1, places.distinct().size, "$period: $places")
    }

    @Test fun theRowIsStillWhicheverPeriodIsChosen() {
        showsByTouch()
        StatsPeriod.entries.plus(StatsPeriod.entries.reversed()).forEach {
            choose(it)
            assertStill()
            assertWhole(it)
        }
    }

    @Test fun theRowStartsAtItsBeginningForThePeriodsNearIt() {
        showsByTouch()
        choose(StatsPeriod.LAST_30_DAYS)
        assertWhole(StatsPeriod.LAST_7_DAYS)
        choose(StatsPeriod.LAST_7_DAYS)
        assertWhole(StatsPeriod.LAST_7_DAYS)
    }

    @Test fun theRowStaysWhereAFingerPutIt() {
        showsByTouch()
        val start = left(StatsPeriod.LAST_30_DAYS)
        rule.onNodeWithText(labels.getValue(StatsPeriod.LAST_30_DAYS)).performTouchInput { swipeLeft() }
        rule.settle()
        val moved = left(StatsPeriod.LAST_30_DAYS)
        assertTrue(moved < start, "$moved, from $start")
        plays++
        assertStill()
        assertEquals(moved, left(StatsPeriod.LAST_30_DAYS))
    }

    @Test fun whereAllFitTheRowDoesNotMove() {
        showsByTouch(WindowLayout(752.dp, 834.dp, television = false, fontScale = FONT_SCALE))
        val start = left(StatsPeriod.LAST_30_DAYS)
        StatsPeriod.entries.forEach {
            choose(it)
            assertStill()
            assertEquals(start, left(StatsPeriod.LAST_30_DAYS))
        }
    }
}
