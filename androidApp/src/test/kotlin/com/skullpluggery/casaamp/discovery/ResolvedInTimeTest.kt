package com.skullpluggery.casaamp.discovery

import android.net.nsd.NsdManager
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ResolvedInTimeTest {
    private val found = Resolution(DiscoveredServer("srv", "Home", "http://192.0.2.20:8095", "2.10.16"))

    @Test fun aServiceThatNeverResolvesIsGivenUp() = runTest {
        assertNull(resolvedInTime { awaitCancellation() })
        assertEquals(1_500, currentTime)
    }

    @Test fun aBusyResolverIsTriedOnceMore() = runTest {
        val answers = mutableListOf(Resolution(null, NsdManager.FAILURE_ALREADY_ACTIVE), found)
        assertEquals(found, resolvedInTime { answers.removeAt(0) })
        assertEquals(200, currentTime)
    }

    @Test fun anotherFailureIsNotTriedAgain() = runTest {
        var tries = 0
        assertEquals(NsdManager.FAILURE_INTERNAL_ERROR, resolvedInTime { tries++; Resolution(null, NsdManager.FAILURE_INTERNAL_ERROR) }?.errorCode)
        assertEquals(1, tries)
    }
}
