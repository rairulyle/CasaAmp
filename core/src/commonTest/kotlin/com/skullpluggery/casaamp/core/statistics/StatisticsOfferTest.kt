package com.skullpluggery.casaamp.core.statistics

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.prefs.AccountPreferences
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.core.session.SessionState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val ADDRESS = "https://music.example.com"

private fun server(version: String) = ServerInfo("srv", version, 65)

private fun ready(version: String, username: String = "demo") = SessionState.Ready(server(version), username, 1, ADDRESS)

private fun connecting(server: ServerInfo? = null) = SessionState.Connecting(ADDRESS, "demo", server)

private fun account(username: String, active: Boolean) =
    Account("srv/$username", ADDRESS, username, displayName = null, avatarUrl = null, signedIn = true, active = active)

class StatisticsOfferTest {
    private val settings = MapSettings()
    private val preferences = AccountPreferences(settings)
    private val demo = account("demo", active = true)
    private val guest = account("guest", active = false)

    private fun startedAgain() = AccountPreferences(settings)

    @Test fun statisticsAreOfferedFromTheFirstServerThatHasThem() {
        assertEquals(listOf(true, true, false), listOf("2.11.0", "2.11.1", "2.10.16").map { ready(it).offersStatistics })
        assertEquals(true, connecting(server("2.11.1")).offersStatistics)
        assertNull(connecting().offersStatistics)
        assertNull(SessionState.SignedOut().offersStatistics)
    }

    @Test fun aFirstSignInStartsWithoutThem() = assertFalse(preferences.offersStatistics(connecting(), demo.id))

    @Test fun theNextStartHasWhatTheServerOfferedLast() {
        preferences.rememberStatistics(ready("2.11.1"), listOf(demo, guest))
        assertTrue(startedAgain().offersStatistics(connecting(), demo.id))
        assertFalse(startedAgain().offersStatistics(connecting(), guest.id))
    }

    @Test fun theServerCorrectsWhatWasRemembered() {
        preferences.rememberStatistics(ready("2.11.1"), listOf(demo))
        assertFalse(preferences.offersStatistics(ready("2.10.16"), demo.id))
        preferences.rememberStatistics(ready("2.10.16"), listOf(demo))
        assertFalse(startedAgain().offersStatistics(connecting(), demo.id))
        assertTrue(startedAgain().offersStatistics(ready("2.11.1"), demo.id))
    }

    @Test fun whileConnectingNothingIsForgotten() {
        preferences.rememberStatistics(ready("2.11.1"), listOf(demo))
        listOf(connecting(), SessionState.SignedOut()).forEach { preferences.rememberStatistics(it, listOf(demo)) }
        assertTrue(preferences.offersStatistics(connecting(), demo.id))
    }

    @Test fun aConnectionOfTheAccountThatWasLeftSaysNothingOfTheNext() {
        preferences.rememberStatistics(ready("2.11.1"), listOf(demo.copy(active = false), guest.copy(active = true)))
        assertFalse(preferences.offersStatistics(connecting(), guest.id))
    }
}
