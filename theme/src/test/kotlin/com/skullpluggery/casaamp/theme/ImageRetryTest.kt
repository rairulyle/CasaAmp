package com.skullpluggery.casaamp.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImageRetryTest {
    private fun failedOn(connection: Int?) = ImageRetry(connection).apply { failed = true }

    @Test
    fun aFailedImageIsAskedForAgainOnlyOnANewConnection() {
        val retry = failedOn(1)
        retry.connected(1)
        retry.connected(null)
        assertEquals(1, retry.askedOn)
        assertTrue(retry.failed)
        retry.connected(2)
        assertEquals(2, retry.askedOn)
        assertFalse(retry.failed)
    }

    @Test
    fun anImageThatFailedWithoutAConnectionIsAskedForOnTheFirst() {
        val retry = failedOn(null)
        retry.connected(1)
        assertEquals(1, retry.askedOn)
    }

    @Test
    fun anImageThatFailsAgainWaitsForTheNextConnection() {
        val retry = failedOn(1)
        retry.connected(2)
        retry.failed = true
        retry.connected(2)
        assertTrue(retry.failed)
        retry.connected(3)
        assertEquals(3, retry.askedOn)
    }

    @Test
    fun aLoadedImageIsNotAskedForAgain() {
        val retry = ImageRetry(1)
        retry.connected(2)
        assertEquals(1, retry.askedOn)
    }
}
