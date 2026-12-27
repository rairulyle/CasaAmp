package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArtworkRetryTest {
    @Test
    fun aFailedImageIsAskedForAgainOnlyOnANewConnection() {
        assertFalse(asksAgain(failed = true, askedOn = 1, connection = 1))
        assertFalse(asksAgain(failed = true, askedOn = 1, connection = null))
        assertTrue(asksAgain(failed = true, askedOn = 1, connection = 2))
        assertTrue(asksAgain(failed = true, askedOn = null, connection = 1))
    }

    @Test
    fun aLoadedImageIsNotAskedForAgain() {
        assertFalse(asksAgain(failed = false, askedOn = 1, connection = 2))
    }
}
