package com.skullpluggery.casaamp.theme

import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ArtworkReadTest {
    @Test
    fun aReadThatThrowsIsNoArtwork() {
        assertNull(orNoArtwork<String> { throw IllegalArgumentException("bad pixels") })
        assertNull(orNoArtwork<String> { throw IllegalStateException("recycled bitmap") })
    }

    @Test
    fun aReadThatWorksIsKept() = assertEquals("look", orNoArtwork { "look" })

    @Test
    fun cancellingIsNotSwallowed() {
        assertFailsWith<CancellationException> { orNoArtwork<String> { throw CancellationException("track changed") } }
    }
}
