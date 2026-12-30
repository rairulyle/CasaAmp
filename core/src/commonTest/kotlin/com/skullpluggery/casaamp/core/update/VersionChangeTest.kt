package com.skullpluggery.casaamp.core.update

import kotlin.test.Test
import kotlin.test.assertEquals

class VersionChangeTest {
    @Test
    fun onlyAnotherVersionThanTheLastOneIsAnUpdate() = assertEquals(
        listOf(VersionChange.FIRST_INSTALL, VersionChange.SAME, VersionChange.UPDATED),
        listOf(null, "0.2.0", "0.1.0").map { versionChange(lastSeen = it, installed = "0.2.0") },
    )
}
