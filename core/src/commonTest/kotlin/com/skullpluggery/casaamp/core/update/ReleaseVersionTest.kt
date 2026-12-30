package com.skullpluggery.casaamp.core.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseVersionTest {
    private fun version(text: String) = checkNotNull(ReleaseVersion.parse(text)) { text }

    @Test
    fun versionsAreOrderedAsSemanticVersioningSays() {
        val ordered = listOf(
            "0.0.120-1a2b3c4", "0.1.0-alpha", "0.1.0-alpha.1", "0.1.0-alpha.beta", "0.1.0-beta", "0.1.0-beta.2", "0.1.0-beta.4",
            "0.1.0-beta.10", "0.1.0-rc.1", "0.1.0", "0.1.1-beta.1", "0.1.1", "0.2.0", "0.10.0", "1.0.0",
        )
        assertEquals(ordered, ordered.reversed().sortedBy(::version))
    }

    @Test
    fun theTagsVAndBuildMetadataDoNotCount() {
        assertEquals(0, version("v0.1.0-beta.4").compareTo(version("0.1.0-beta.4+77")))
    }

    @Test
    fun onlyAPreReleasePartMakesAPreRelease() {
        assertTrue(version("v0.1.0-beta.4").isPreRelease)
        assertFalse(version("0.1.0+beta").isPreRelease)
    }

    @Test
    fun whatIsNoVersionHasNone() {
        listOf("build-512", "", "v1", "1.2", "1.2.3.4", "latest", "v1.2.x", "1.2.3-").forEach { assertNull(ReleaseVersion.parse(it), it) }
    }
}
