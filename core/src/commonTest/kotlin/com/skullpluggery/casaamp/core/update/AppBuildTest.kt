package com.skullpluggery.casaamp.core.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppBuildTest {
    private val tagged = AppBuild("0.1.0-beta.5", 512, "release", "f39db582", dirty = false, versionGiven = true)
    private val dev = AppBuild("0.1.0", 1, "debug", "f39db582", dirty = false, versionGiven = false)

    @Test fun aTaggedReleaseIsItsVersion() = assertEquals("0.1.0-beta.5", tagged.identity)

    @Test fun anotherBuildAlsoTellsItsTypeAndCommit() =
        assertEquals(listOf("0.1.0 · dev · f39db582", "0.1.0 · perf · f39db582"), listOf(dev, dev.copy(type = "perf")).map { it.identity })

    @Test fun aReleaseWithoutATagTellsItsCommit() = assertEquals("0.1.0 · f39db582", dev.copy(type = "release").identity)

    @Test fun aCommitInTheNameIsNotSaidTwice() = assertEquals("0.0.812-f39db58", tagged.copy(version = "0.0.812-f39db58").identity)

    @Test fun changesThatWereNotCommittedShow() =
        assertEquals(listOf("0.1.0 · dev · f39db582-dirty", "0.1.0-beta.5 · f39db582-dirty"), listOf(dev, tagged).map { it.copy(dirty = true).identity })

    @Test fun withoutGitThereIsNoCommit() = assertEquals("0.1.0 · dev", dev.copy(commit = "").identity)

    /* The identity is only shown: releases are compared by the version. */
    @Test fun theIdentityIsNoVersionToCompare() = assertNull(ReleaseVersion.parse(dev.identity))
}
