package com.skullpluggery.casaamp.core.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal fun release(version: String) = AppRelease(version, notes = "## New", page = ReleaseSite.github.page("v$version"))

class AppReleaseTest {
    private val site = ReleaseSite.github

    private fun newest(installed: String, vararg versions: String) = newestFor(installed, versions.map(::release))?.version

    @Test
    fun readsWhatGitHubAnswers() {
        val releases = releasesOf(recordedReleases, site)
        assertEquals("0.1.0-beta.4", releases.first().version)
        assertEquals("https://github.com/rairulyle/CasaAmp/releases/tag/v0.1.0-beta.4", releases.first().page)
        assertEquals(NoteBlock.Heading("New"), noteBlocks(releases.first().notes).first())
        assertEquals("0.1.0-beta.4", newestFor("0.1.0-beta.2", releases)?.version)
    }

    @Test
    fun leavesOutDraftsAndTestBuilds() {
        fun left(from: String, to: String) = releasesOf(recordedReleases.replaceFirst(from, to), site).map { it.version }
        assertEquals("0.1.0-beta.3", left("\"draft\": false", "\"draft\": true").first())
        assertEquals("0.1.0-beta.3", left("\"tag_name\": \"v0.1.0-beta.4\"", "\"tag_name\": \"build-512\"").first())
    }

    @Test
    fun theInstalledReleaseHasItsOwnPageAndOtherBuildsTheList() {
        assertEquals("https://github.com/rairulyle/CasaAmp/releases/tag/v0.2.0", site.pageOfInstalled(AppBuild("0.2.0", 1, "release", "f39db582", dirty = false, versionGiven = true)))
        assertEquals("https://github.com/rairulyle/CasaAmp/releases/tag/v0.2.0-beta.1", site.pageOfInstalled(AppBuild("0.2.0-beta.1", 1, "release", "f39db582", dirty = false, versionGiven = true)))
        assertEquals("https://github.com/rairulyle/CasaAmp/releases", site.pageOfInstalled(AppBuild("0.2.0", 1, "debug", "f39db582", dirty = false, versionGiven = true)))
        assertEquals("https://github.com/rairulyle/CasaAmp/releases", site.pageOfInstalled(AppBuild("0.0.812-2a1bb8ca8", 1, "release", "f39db582", dirty = false, versionGiven = true)))
    }

    @Test
    fun offersTheNewestReleaseThatIsNewer() {
        assertEquals("0.1.0-beta.10", newest("0.1.0-beta.4", "0.1.0-beta.5", "0.1.0-beta.10", "0.1.0-beta.9"))
        assertEquals("0.1.0", newest("0.1.0-beta.4", "0.1.0-beta.10", "0.1.0"))
        assertNull(newest("0.1.0-beta.4", "0.1.0-beta.4", "0.1.0-beta.3"))
        assertNull(newest("0.1.0-beta.4"))
        assertNull(newest("not a version", "9.0.0"))
    }

    @Test
    fun offersAPreReleaseOnlyToWhoRunsOne() {
        assertEquals("0.2.0", newest("0.1.0", "0.2.0", "0.3.0-beta.1"))
        assertNull(newest("0.1.0", "0.2.0-beta.1"))
        assertEquals("0.2.0-beta.1", newest("0.1.0-beta.4", "0.1.0", "0.2.0-beta.1"))
    }
}
