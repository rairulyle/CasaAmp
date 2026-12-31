package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.LifeSpan
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.Metadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ArtistDaysTest {
    private fun dayOf(begin: String?, end: String? = null, ended: Boolean = end != null, type: String? = "person", month: Int = 1, day: Int = 2) =
        artistDayOf(MediaItem(itemId = "1", metadata = Metadata(lifeSpan = LifeSpan(begin, end, ended), artistEntityType = type)), month, day)

    @Test fun aPersonIsBornAndDies() {
        assertEquals(ArtistDay(ArtistDayKind.BORN, 1950, 1, 3), dayOf("1950-01-03", "2001-07-09"))
        assertEquals(ArtistDay(ArtistDayKind.DIED, 2001, 7, 9), dayOf("1950-01-03", "2001-07-09", month = 7, day = 8))
    }

    @Test fun aGroupIsFoundedAndDisbands() {
        assertEquals(ArtistDayKind.FOUNDED, dayOf("1950-01-03", type = "choir")?.kind)
        assertEquals(ArtistDayKind.DISBANDED, dayOf("1950", "1980-01-01", type = "group")?.kind)
    }

    @Test fun theTurnOfTheYearIsNoDistance() = assertEquals(ArtistDayKind.DIED, dayOf("1950-02-20", "2001-12-31")?.kind)

    @Test fun aDateThatIsNotWholeIsNoDay() {
        listOf(null, "", "1950", "1950-04", "1950-13-01", "soon").forEach { assertNull(dayOf(it), it) }
        assertNull(dayOf(null, "2001-01-01", ended = false))
        assertNull(artistDayOf(MediaItem(itemId = "1"), 1, 1))
    }
}
