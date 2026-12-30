package com.skullpluggery.casaamp.core.update

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val HOUR = 60 * 60 * 1000L

class AppReleasesTest {
    private val settings = MapSettings()
    private var now = 1_000 * HOUR
    private var asked = 0
    private var listed: List<AppRelease>? = listOf(release("0.1.0-beta.5"))
    private var enabled = true
    private var online = true

    private fun releases(installed: String = "0.1.0-beta.4", site: ReleaseSite? = ReleaseSite.github) =
        AppReleases(installed, site, settings, { enabled }, { online }, { listed.also { asked++ } }, { now })

    @Test
    fun asksOnceADay() = runTest {
        assertEquals("0.1.0-beta.5", releases().due()?.version)
        now += 23 * HOUR
        assertEquals("0.1.0-beta.5", releases().due()?.version)
        assertEquals(1, asked)
        now += HOUR
        releases().due()
        assertEquals(2, asked)
    }

    @Test
    fun aFailureIsSilentAndTriedAgainTheNextDay() = runTest {
        listed = null
        assertNull(releases().due())
        listed = listOf(release("0.1.0-beta.5"))
        now += 23 * HOUR
        assertNull(releases().due())
        now += HOUR
        assertEquals("0.1.0-beta.5", releases().due()?.version)
    }

    @Test
    fun withoutANetworkTheDayIsNotUsedUp() = runTest {
        online = false
        assertNull(releases().due())
        online = true
        assertEquals("0.1.0-beta.5", releases().due()?.version)
        assertEquals(1, asked)
    }

    @Test
    fun aClockThatWasSetBackHoldsNothingUp() = runTest {
        releases().due()
        now -= 500 * HOUR
        releases().due()
        assertEquals(2, asked)
    }

    @Test
    fun switchedOffItNeitherAsksNorTellsButStillChecksWhenAsked() = runTest {
        releases().due()
        enabled = false
        now += 48 * HOUR
        assertNull(releases().due())
        assertEquals(1, asked)
        assertEquals(ReleaseCheck.Found(release("0.1.0-beta.5")), releases().checkNow())
    }

    @Test
    fun aBuildWithoutASiteNeverAsks() = runTest {
        assertNull(releases(site = null).due())
        assertEquals(ReleaseCheck.Failed, releases(site = null).checkNow())
        assertEquals(0, asked)
    }

    @Test
    fun aDeclinedReleaseIsOfferedAgainEveryNextDay() = runTest {
        repeat(3) {
            val release = checkNotNull(releases().due())
            releases().decline(release)
            now += 23 * HOUR
            assertNull(releases().due())
            now += HOUR
        }
        assertEquals("0.1.0-beta.5", releases().due()?.version)
    }

    @Test
    fun aDeclinedReleaseIsStillFoundOnRequestAndANewerOneIsOfferedAtOnce() = runTest {
        val release = checkNotNull(releases().due())
        releases().decline(release)
        assertEquals(ReleaseCheck.Found(release), releases().checkNow())
        assertNull(releases().due())
        listed = listOf(release("0.1.0-beta.6"), release("0.1.0-beta.5"))
        releases().checkNow()
        assertEquals("0.1.0-beta.6", releases().due()?.version)
    }

    @Test
    fun onceInstalledItIsNotOffered() = runTest {
        releases().due()
        assertNull(releases(installed = "0.1.0-beta.5").due())
        assertEquals(ReleaseCheck.UpToDate, releases(installed = "0.1.0-beta.5").checkNow())
    }

    @Test
    fun aWithdrawnReleaseIsForgotten() = runTest {
        releases().due()
        listed = emptyList()
        assertEquals(ReleaseCheck.UpToDate, releases().checkNow())
        assertNull(releases().due())
    }
}
