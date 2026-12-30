package com.skullpluggery.casaamp.core.server

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.network.LocalNetworkAccess
import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ServerPickerStateTest {
    private fun server(id: String, name: String = id, host: String = "$id.example.com") =
        DiscoveredServer(serverId = id, name = name, baseUrl = "http://$host:8095", version = "2.10.16")

    /* Each scan announces its servers one second apart, then ends after five seconds, as NsdManager's does. */
    private class FakeSource(vararg scans: List<DiscoveredServer>) : ServerSource {
        private val queued = ArrayDeque(scans.toList())
        var started = 0
        override fun scan(): Flow<DiscoveredServer> {
            val servers = queued.removeFirstOrNull().orEmpty()
            started++
            return flow {
                servers.forEach {
                    delay(1_000)
                    emit(it)
                }
                delay(5_000L - servers.size * 1_000L)
            }
        }
    }

    /* The picker runs in backgroundScope, which advanceUntilIdle does not wait for. */
    private fun TestScope.finishScans() {
        advanceTimeBy(10_000)
        runCurrent()
    }

    private fun TestScope.picker(source: ServerSource, confirm: suspend (DiscoveredServer) -> Boolean = { true }) =
        ServerPickerState(source, confirm, backgroundScope, localNetwork)

    private var access = LocalNetworkAccess.NOT_NEEDED
    private val localNetwork = LocalNetworkPermission(MapSettings()) { access }

    @Test
    fun withoutTheLocalNetworkNothingIsScannedUntilItIsAllowed() = runTest {
        access = LocalNetworkAccess.MISSING
        localNetwork.refresh()
        val source = FakeSource(listOf(server("a")))
        val picker = picker(source)
        picker.refresh()
        finishScans()
        assertEquals(0, source.started)
        assertEquals(ServerPickerState.Ui(localNetworkWanted = true), picker.ui.value)
        access = LocalNetworkAccess.GRANTED
        localNetwork.refresh()
        finishScans()
        assertEquals(listOf("a"), picker.ui.value.servers.map { it.serverId })
        assertFalse(picker.ui.value.localNetworkWanted)
    }

    @Test
    fun allowingTheLocalNetworkScansNothingNobodyAskedFor() = runTest {
        access = LocalNetworkAccess.MISSING
        localNetwork.refresh()
        val source = FakeSource(listOf(server("a")))
        picker(source)
        runCurrent()
        access = LocalNetworkAccess.GRANTED
        localNetwork.refresh()
        finishScans()
        assertEquals(0, source.started)
    }

    @Test
    fun scansOnRefreshAndListsConfirmedServers() = runTest {
        val source = FakeSource(listOf(server("b", "Den"), server("a", "Attic")))
        val picker = picker(source)
        runCurrent()
        assertEquals(0, source.started)
        picker.refresh()
        finishScans()
        assertEquals(1, source.started)
        assertEquals(listOf("Attic", "Den"), picker.ui.value.servers.map { it.name })
    }

    @Test
    fun unconfirmedCandidatesAreLeftOut() = runTest {
        val picker = picker(FakeSource(listOf(server("a"), server("b"))), confirm = { it.serverId == "b" })
        picker.refresh()
        finishScans()
        assertEquals(listOf("b"), picker.ui.value.servers.map { it.serverId })
    }

    @Test
    fun everyAddressClaimingAnIdIsListedOnce() = runTest {
        val picker = picker(FakeSource(listOf(server("a", host = "192.0.2.20"), server("a", host = "192.0.2.21"), server("a", host = "192.0.2.20"))))
        picker.refresh()
        finishScans()
        assertEquals(listOf("http://192.0.2.20:8095", "http://192.0.2.21:8095"), picker.ui.value.servers.map { it.baseUrl })
    }

    @Test
    fun refreshCancelsAScanInFlight() = runTest {
        val picker = picker(FakeSource(listOf(server("a"), server("b"), server("c")), listOf(server("d"))))
        picker.refresh()
        advanceTimeBy(1_500)
        assertEquals(listOf("a"), picker.ui.value.servers.map { it.serverId })
        picker.refresh()
        advanceTimeBy(1_700)
        assertEquals(listOf("d"), picker.ui.value.servers.map { it.serverId })
        finishScans()
        assertEquals(listOf("d"), picker.ui.value.servers.map { it.serverId })
    }

    @Test
    fun theListIsKeptUntilTheNewScanFindsSomething() = runTest {
        val picker = picker(FakeSource(listOf(server("a")), listOf(server("b"))))
        picker.refresh()
        finishScans()
        picker.refresh()
        advanceTimeBy(500)
        assertEquals(listOf("a"), picker.ui.value.servers.map { it.serverId })
        advanceTimeBy(1_000)
        assertEquals(listOf("b"), picker.ui.value.servers.map { it.serverId })
    }

    @Test
    fun aScanThatFindsNothingEndsWithAnEmptyList() = runTest {
        val picker = picker(FakeSource(listOf(server("a")), emptyList()))
        picker.refresh()
        finishScans()
        picker.refresh()
        advanceTimeBy(4_000)
        assertEquals(listOf("a"), picker.ui.value.servers.map { it.serverId })
        finishScans()
        assertEquals(emptyList(), picker.ui.value.servers)
    }

    @Test
    fun scanningFlagFollowsTheScan() = runTest {
        val picker = picker(FakeSource(listOf(server("a")), listOf(server("b"))))
        assertFalse(picker.ui.value.scanning)
        picker.refresh()
        runCurrent()
        assertTrue(picker.ui.value.scanning)
        advanceTimeBy(4_000)
        picker.refresh()
        runCurrent()
        assertTrue(picker.ui.value.scanning)
        advanceTimeBy(2_000)
        assertTrue(picker.ui.value.scanning)
        advanceTimeBy(3_001)
        assertFalse(picker.ui.value.scanning)
    }

    @Test
    fun searchedIsSetOnceAScanEnds() = runTest {
        val picker = picker(FakeSource(emptyList()))
        picker.refresh()
        advanceTimeBy(4_000)
        assertFalse(picker.ui.value.searched)
        finishScans()
        assertTrue(picker.ui.value.searched)
    }

    @Test
    fun aFailingSourceEndsTheScan() = runTest {
        val picker = picker(ServerSource { flow { delay(1_000); error("discovery failed") } })
        picker.refresh()
        finishScans()
        assertFalse(picker.ui.value.scanning)
        assertEquals(emptyList(), picker.ui.value.servers)
    }

    @Test
    fun aFloodOfAnnouncementsIsCapped() = runTest {
        val picker = picker(ServerSource { flow { repeat(500) { emit(server("s$it")) } } })
        picker.refresh()
        finishScans()
        assertEquals(MAX_FOUND_SERVERS, picker.ui.value.servers.size)
    }

    @Test
    fun onlyTheSignedInServerCanBeKept() {
        val ui = ServerPickerState.Ui(scanning = false, servers = listOf(server("a"), server("b")))
        assertEquals(listOf("b"), ui.onlyServer("b").servers.map { it.serverId })
        assertEquals(emptyList(), ui.onlyServer(null).servers)
    }
}
