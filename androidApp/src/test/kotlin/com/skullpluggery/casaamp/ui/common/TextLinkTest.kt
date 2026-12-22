package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class TextLinkTest {
    @Test fun namesShareALineTooShortForBoth() {
        assertEquals(40 to 50, sharedWidths(room = 100, first = 40, second = 50))
        assertEquals(30 to 70, sharedWidths(room = 100, first = 30, second = 200))
        assertEquals(80 to 20, sharedWidths(room = 100, first = 200, second = 20))
        assertEquals(50 to 50, sharedWidths(room = 100, first = 200, second = 200))
    }
}
