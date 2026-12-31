package com.skullpluggery.casaamp.ui.tv.panels

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.debug.FloorActivity
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.Rule

private const val WINDOW = "window"
private const val CONTENT = "content"
private const val FRAMES = 20

class PanelShapeTest {
    @get:Rule
    val rule = createAndroidComposeRule<FloorActivity>()

    private val upright = WindowLayout(400.dp, 800.dp, television = false, insets = Edges(top = 50.dp, bottom = 30.dp))
    private val sideways = WindowLayout(800.dp, 400.dp, television = false, insets = Edges(end = 40.dp))
    private var visible by mutableStateOf(true)
    private val surface = Color.Black
    private val behind = Color.Red

    private fun show(layout: WindowLayout) = rule.activityRule.scenario.onActivity {
        it.setContent {
            CasaTheme(spec = Themes.dynamic, artUrl = null, reduceEffects = false, colorSource = ColorSource.OLED_BLACK) {
                CasaAmpTheme {
                    CompositionLocalProvider(LocalWindowLayout provides layout, LocalDensity provides Density(1f)) {
                        Box(modifier = Modifier.requiredSize(layout.width, layout.height).background(behind).testTag(WINDOW)) {
                            SidePanel(visible = visible, title = "Panel", onClose = { visible = false }) {
                                Box(modifier = Modifier.fillMaxSize().testTag(CONTENT))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun pixels(): PixelMap = rule.onNodeWithTag(WINDOW).captureToImage().toPixelMap()

    private fun PixelMap.edge(): List<Color> =
        (0 until width).flatMap { listOf(this[it, 0], this[it, height - 1]) } + (0 until height).flatMap { listOf(this[0, it], this[width - 1, it]) }

    @Test
    fun aPanelOverTheWholeWindowIsAPageToItsEdges() {
        show(upright)
        assertEquals(setOf(surface), pixels().edge().toSet())
        val window = rule.onNodeWithTag(WINDOW).fetchSemanticsNode().boundsInRoot
        val content = rule.onNodeWithTag(CONTENT).fetchSemanticsNode().boundsInRoot
        assertTrue(content.top - window.top >= upright.edges.top.value)
        assertEquals(upright.edges.bottom.value, window.bottom - content.bottom)
    }

    @Test
    fun aPanelBesideContentIsRoundThereOnly() {
        show(sideways)
        val pixels = pixels()
        val start = (sideways.width - sideways.panelWidth).value.toInt()
        listOf(1, pixels.height - 2).forEach { y ->
            assertNotEquals(surface, pixels[start + 1, y])
            assertEquals(surface, pixels[pixels.width - 2, y])
        }
        assertEquals(surface, pixels[start + 2, pixels.height / 2])
    }

    @Test
    fun aFingerRoundsThePageAndItSquaresOffAgainWithoutAJump() {
        show(upright)
        rule.waitForIdle()
        rule.onNodeWithTag(WINDOW).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(10f, 0f)) }
        }
        val held = pixels()
        val left = (0 until held.width).first { held[it, held.height / 2] == surface }
        assertTrue(left > 28)
        assertNotEquals(surface, held[left + 2, 1])
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag(WINDOW).performTouchInput { up() }
        val insets = List(FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            val row = pixels()
            val panel = (0 until row.width).first { x -> row[x, row.height / 2] == surface }
            panel to (panel until row.width).first { x -> row[x, 0] == surface || row[x, 1] == surface } - panel
        }
        insets.forEach { (gap, corner) -> assertTrue(corner <= gap + 2, "a corner of $corner at $gap: $insets") }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(setOf(surface), pixels().edge().toSet())
    }
}
