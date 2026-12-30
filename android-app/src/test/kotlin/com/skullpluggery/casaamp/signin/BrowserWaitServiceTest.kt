package com.skullpluggery.casaamp.signin

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BrowserWaitServiceTest {
    @Test fun aRefusedStartIsNoCrash() {
        assertTrue(startsForeground {})
        assertFalse(startsForeground { throw IllegalStateException("not allowed from the background") })
        assertFalse(startsForeground { throw SecurityException("missing type") })
        assertFailsWith<IllegalArgumentException> { startsForeground { throw IllegalArgumentException("a mistake of ours") } }
    }
}
