package com.skullpluggery.casaamp.discovery

import android.net.nsd.NsdManager
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ResolvedServersTest {
    private val home = DiscoveredServer("srv", "Home", "http://192.0.2.20:8095", "2.10.16")
    private val tried = mutableListOf<String>()

    /* The scan's own time limit ends it on a device; here the queue ends once the server was found. */
    private suspend fun found(vararg services: String, resolve: suspend (String) -> Resolution): List<DiscoveredServer> {
        val seen = Channel<String>(16)
        services.forEach(seen::trySend)
        return resolvedServers(seen) { service ->
            tried += service
            resolve(service).also { if (it.server != null) seen.close() }
        }.toList()
    }

    @Test fun aServerAfterOneThatNeverResolvesIsFound() = runTest {
        assertEquals(listOf(home), found("stale", "home") { if (it == "stale") awaitCancellation() else Resolution(home) })
        assertEquals(1_500, currentTime)
    }

    /* As before Android 14: giving up on the stale one leaves it running for 3 s. */
    @Test fun aServerRefusedWhileAStaleOneHoldsTheResolverIsFoundLater() = runTest {
        val servers = found("stale", "home") {
            when {
                it == "stale" -> awaitCancellation()
                currentTime < 3_000 -> Resolution(null, NsdManager.FAILURE_ALREADY_ACTIVE)
                else -> Resolution(home)
            }
        }
        assertEquals(listOf(home), servers)
        assertEquals(1, tried.count { it == "stale" })
    }

    @Test fun anotherFailureIsNotTriedAgain() = runTest {
        found("broken", "home") { if (it == "broken") Resolution(null, NsdManager.FAILURE_INTERNAL_ERROR) else Resolution(home) }
        assertEquals(listOf("broken", "home"), tried)
    }
}
