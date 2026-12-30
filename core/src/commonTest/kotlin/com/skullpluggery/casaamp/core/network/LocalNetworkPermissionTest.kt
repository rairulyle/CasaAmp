package com.skullpluggery.casaamp.core.network

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalNetworkPermissionTest {
    private val settings = MapSettings()
    private var access = LocalNetworkAccess.MISSING
    private fun permission() = LocalNetworkPermission(settings) { access }

    @Test fun whatNeedsItIsExplainedBeforeTheSystemAsks() {
        val permission = permission()
        assertFalse(permission.state.value.explaining)
        permission.needed()
        assertTrue(permission.state.value.explaining)
    }

    @Test fun nothingIsAskedWhereItIsGrantedOrNotNeeded() = listOf(LocalNetworkAccess.GRANTED, LocalNetworkAccess.NOT_NEEDED).forEach {
        access = it
        val permission = permission()
        permission.needed()
        assertFalse(permission.state.value.explaining)
        assertFalse(permission.missing)
        assertEquals(LocalNetworkFix.NOTHING, permission.fix())
    }

    @Test fun allowingItEndsTheExplanationAndTellsWhoeverWaited() = runTest {
        val permission = permission()
        var told = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { permission.allowed.collect { told++ } }
        permission.needed()
        permission.asked()
        assertFalse(permission.state.value.explaining)
        access = LocalNetworkAccess.GRANTED
        permission.answered()
        permission.refresh()
        assertEquals(LocalNetworkAccess.GRANTED, permission.state.value.access)
        assertEquals(1, told)
    }

    @Test fun afterARefusalOnlyTheAppsSettingsAreOfferedAndNothingAsksByItself() {
        val permission = permission()
        permission.needed()
        permission.asked()
        permission.answered()
        permission.needed()
        assertFalse(permission.state.value.explaining)
        assertEquals(LocalNetworkFix.SETTINGS, permission.fix())
        val afterRestart = permission()
        afterRestart.needed()
        assertFalse(afterRestart.state.value.explaining)
        assertEquals(LocalNetworkFix.SETTINGS, afterRestart.fix())
    }

    @Test fun whoPutsTheExplanationAwayIsAskedAgainOnlyOnTheirOwnPress() {
        val permission = permission()
        permission.needed()
        permission.putAway()
        permission.needed()
        assertFalse(permission.state.value.explaining)
        assertEquals(LocalNetworkFix.EXPLANATION, permission.fix())
        assertTrue(permission.state.value.explaining)
    }

    @Test fun aRefusalIsForgottenOnceItWasAllowedInTheSettings() {
        val permission = permission()
        permission.answered()
        access = LocalNetworkAccess.GRANTED
        permission.refresh()
        access = LocalNetworkAccess.MISSING
        val afterRevoked = permission()
        afterRevoked.needed()
        assertTrue(afterRevoked.state.value.explaining)
    }

    @Test fun missingFollowsTheSystemAtOnce() {
        val permission = permission()
        assertTrue(permission.missing)
        access = LocalNetworkAccess.GRANTED
        assertFalse(permission.missing)
    }
}
