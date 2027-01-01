package com.skullpluggery.casaamp.core.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals

class ScreenFactsTest {
    private val closed = PlayerLayerFacts(open = false, down = 1f, held = false, moves = false)
    private val stuck = PlayerLayerFacts(open = false, down = 0.97f, held = false, moves = false)
    private val screen = ScreenFacts(
        page = "Settings",
        pagesUnder = 1,
        player = closed,
        panels = emptyList(),
        sheets = emptyList(),
        windows = listOf(WindowFact("page", 752, 834, takesTouch = true)),
        bar = ScreenPlace(72, 729, 679, 793),
        focus = "nothing",
        width = 752,
        insets = ScreenPlace(0, 52, 0, 24),
        fold = "flat, upright",
    )

    private fun rows(screen: ScreenFacts) = screenSection(screen).rows.associate { it.label to it.value }

    @Test
    fun aScreenAtRestIsToldInKindsAndNumbers() {
        assertEquals(
            mapOf(
                "Page" to "Settings, 1 under it",
                "Now playing" to "closed",
                "Panels asked for" to "none",
                "Sheets there" to "none",
                "Windows" to "1: page 752 x 834",
                "Bar" to "at 72, 729 to 679, 793",
                "Focus" to "nothing",
                "Window class" to "medium",
                "Insets" to "start 0, top 52, end 0, bottom 24",
                "Fold" to "flat, upright",
            ),
            rows(screen),
        )
    }

    @Test
    fun aPlayerThatStoppedOverTheBarIsTold() {
        val rows = rows(screen.copy(player = stuck))
        assertEquals("on its way, 97% down, stands still, asked to be closed", rows["Now playing"])
        assertEquals("at 72, 729 to 679, 793, now playing is over it", rows["Bar"])
    }

    @Test
    fun thePlayerSaysWhatMovesIt() {
        assertEquals(
            listOf("open", "on its way, 40% down, a finger has it, asked to be open", "on its way, 100% down, a finger has it, asked to be closed", "on its way, 50% down, moves, asked to be closed"),
            listOf(
                PlayerLayerFacts(open = true, down = 0f, held = false, moves = false),
                PlayerLayerFacts(open = true, down = 0.4f, held = true, moves = false),
                PlayerLayerFacts(open = false, down = 1f, held = true, moves = false),
                PlayerLayerFacts(open = false, down = 0.5f, held = false, moves = true),
            ).map(::textOf),
        )
    }

    @Test
    fun aWindowThatIsLeftOverShowsAmongTheOthers() {
        val rows = rows(screen.copy(sheets = listOf(SheetFacts("hidden", moves = false)), windows = screen.windows.orEmpty() + WindowFact("sheet", 752, 834, takesTouch = true) + WindowFact("popup", 40, 0, takesTouch = false)))
        assertEquals("none", rows["Panels asked for"])
        assertEquals("hidden, at rest", rows["Sheets there"])
        assertEquals("3: page 752 x 834, sheet 752 x 834, popup 40 x 0 that takes no touch", rows["Windows"])
    }

    @Test
    fun whatIsNotKnownIsSaid() {
        val rows = rows(screen.copy(windows = null, bar = null, fold = null, width = 411))
        assertEquals(listOf("not told by this version", "not shown", "none", "compact"), listOf("Windows", "Bar", "Fold", "Window class").map(rows::get))
    }
}
