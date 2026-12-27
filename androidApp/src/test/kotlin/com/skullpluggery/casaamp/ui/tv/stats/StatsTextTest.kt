package com.skullpluggery.casaamp.ui.tv.stats

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class StatsTextTest {
    private val dates = StatsDates(Locale.UK) { skeleton -> mapOf("dMMM" to "d MMM", "dMMMyyyy" to "d MMM yyyy", "MMMyyyy" to "MMM yyyy").getValue(skeleton) }

    @Test fun bucketsReadAsDates() {
        assertEquals("7 Dec", dates.day("2026-12-07"))
        assertEquals("7 Dec 2026", dates.fullDay("2026-12-07"))
        assertEquals("Dec 2026", dates.month("2026-12"))
    }

    @Test fun aNameThatIsNoDateIsShownAsItCame() = assertEquals("2026-W50", dates.day("2026-W50"))

    @Test fun minutesSplitIntoHours() {
        assertEquals(0 to 1, hoursAndMinutes(0.2))
        assertEquals(0 to 42, hoursAndMinutes(41.6))
        assertEquals(1 to 0, hoursAndMinutes(59.7))
        assertEquals(5 to 12, hoursAndMinutes(312.4))
    }
}
