package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.BarInset
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.SystemText
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BarFontTest {
    private val scales = List(23) { 0.85f + it * 0.05f } + 2f
    private val phone = WindowLayout(411.dp, 914.dp, television = false)
    private val television = WindowLayout(960.dp, 540.dp, television = true)

    private fun WindowLayout.at(scale: Float) = copy(fontScale = scale, textScale = SystemText(scale))

    @Test fun whatTheCompactPlayerShowsAlwaysFits() {
        scales.map { phone.at(it) }.forEach { layout ->
            val fit = miniPlayerFit(layout)
            val details = if (fit.details) layout.lineOf(CasaType.caption) else 0.dp
            assertTrue(layout.lineOf(CasaType.body) + details <= fit.height, "$fit at ${layout.fontScale}")
            assertTrue(fit.height in BarHeight..80.dp, "$fit at ${layout.fontScale}")
        }
    }

    @Test fun theLineUnderTheWordsIsClearOfThem() = listOf(phone, television).flatMap { window -> scales.map { window.at(it) } }.forEach { layout ->
        val fit = miniPlayerFit(layout)
        val line = fit.height - BarInset - PlayedLineHeight
        assertTrue((fit.height + wordsHeight(layout, fit.details)) / 2 <= line + 0.01f.dp, "$fit at ${layout.fontScale}")
    }

    @Test fun theSecondLineGoesOnlyAtTheLargestFonts() {
        assertEquals(MiniPlayerFit(BarHeight, details = true), miniPlayerFit(phone.at(1f)))
        assertTrue(miniPlayerFit(phone.at(1.5f)).details)
        assertFalse(miniPlayerFit(phone.at(2f)).details)
        val shown = scales.map { miniPlayerFit(phone.at(it)).details }
        assertEquals(shown.sortedDescending(), shown)
    }

    @Test fun aTelevisionsCompactPlayerIsTheSame() =
        scales.forEach { assertEquals(miniPlayerFit(phone.at(it)), miniPlayerFit(television.at(it))) }

    @Test fun theOneBarFitsItsWindowAtEverySizeOfTheFont() {
        val windows = listOf(WindowLayout(600.dp, 900.dp, television = false), WindowLayout(760.dp, 369.dp, television = false), WindowLayout(1280.dp, 800.dp, television = false), television)
        windows.flatMap { window -> scales.map { window.at(it) } }.forEach { layout ->
            val beside = if (layout.sectionsBelow) 0.dp else BarItemHeight * 2 + CasaSpace.medium * 2
            val bar = (if (holdsPrevious(layout)) MiniPlayerMostWidth else MiniPlayerWidth) + DestinationsWidth
            assertTrue(bar + beside <= layout.width - layout.edges.start - layout.edges.end + 0.01f.dp, "${layout.width} at ${layout.fontScale}")
        }
    }

    /* The bar, its parts and the space between them have the sizes of Mochy Music's. */
    @Test fun theOneBarIsOneRowOfEvenPlaces() {
        assertEquals(268.dp, DestinationsWidth)
        assertEquals(BarHeight, DestinationWidth + DestinationGap)
        listOf(WindowLayout(1280.dp, 800.dp, television = false), WindowLayout(900.dp, 411.dp, television = false)).forEach { assertTrue(holdsPrevious(it), "$it") }
        listOf(phone, television, WindowLayout(600.dp, 900.dp, television = false)).forEach { assertFalse(holdsPrevious(it), "$it") }
    }
}
