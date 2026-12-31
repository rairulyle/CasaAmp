package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.library.ArtistDay
import com.skullpluggery.casaamp.core.library.ArtistDayKind
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class ArtistDayTextTest {
    @Test
    fun aDayThatItsMonthDoesNotHaveIsTheLastOneItHas() {
        assertEquals(LocalDate.of(1951, 2, 28), dateOf(ArtistDay(ArtistDayKind.BORN, 1951, 2, 30)))
        assertEquals(LocalDate.of(1952, 2, 29), dateOf(ArtistDay(ArtistDayKind.BORN, 1952, 2, 29)))
    }
}
