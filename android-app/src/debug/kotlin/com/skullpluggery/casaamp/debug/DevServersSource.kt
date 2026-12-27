package com.skullpluggery.casaamp.debug

import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerSource
import com.skullpluggery.casaamp.core.server.discoveredServerOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/* The emulator cannot be relied on to see announcements, so this stands in for the network: every other
   scan announces up to three dev server copies (see docs/dev-server.md), the scans between announce nothing. */
class DevServersSource : ServerSource {
    private var scans = 0

    override fun scan(): Flow<DiscoveredServer> {
        val announcing = scans++ % 2 == 0
        return flow {
            if (announcing) devServers.forEach {
                delay(ANNOUNCE_GAP_MILLIS)
                emit(it)
            }
            delay(SCAN_MILLIS - if (announcing) devServers.size * ANNOUNCE_GAP_MILLIS else 0)
        }
    }

    private companion object {
        const val SCAN_MILLIS = 5_000L
        const val ANNOUNCE_GAP_MILLIS = 500L
        val devServers = listOf(
            Triple(8095, "casaamp-dev-0000000000000001", "CasaAmp Dev"),
            Triple(8098, "casaamp-dev-0000000000000002", "CasaAmp Dev with a long announced name that runs on"),
            Triple(8099, "casaamp-dev-0000000000000003", "Home \u2014 http://198.51.100.7:8095 is not this one"),
        ).mapNotNull { (port, id, name) ->
            discoveredServerOf("10.0.2.2", port, mapOf("server_id" to id, "name" to name, "server_version" to "2.10.16"))
        }
    }
}
