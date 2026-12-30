package com.skullpluggery.casaamp.core.server

import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One scan of the network, about five seconds long, that then completes. */
fun interface ServerSource {
    fun scan(): Flow<DiscoveredServer>
}

/* Announcements are untrusted: a device that floods the network is answered with at most this many checks. */
const val MAX_FOUND_SERVERS = 16

class ServerPickerState(
    private val source: ServerSource,
    private val confirm: suspend (DiscoveredServer) -> Boolean,
    private val scope: CoroutineScope,
    private val localNetwork: LocalNetworkPermission,
) {
    /** `searched` once a scan has ended, so "none found" is never said before anyone looked; `localNetworkWanted` when
     *  nobody could look, as the app may not use the local network. */
    data class Ui(
        val scanning: Boolean = false,
        val servers: List<DiscoveredServer> = emptyList(),
        val searched: Boolean = false,
        val localNetworkWanted: Boolean = false,
    ) {
        fun onlyServer(serverId: String?): Ui = copy(servers = servers.filter { it.serverId == serverId })
    }

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    private val lock = Mutex()
    private var scan: Job? = null

    init {
        scope.launch { localNetwork.allowed.collect { if (ui.value.localNetworkWanted) refresh() } }
    }

    fun refresh() {
        scan?.cancel()
        /* From the Android version that guards the local network on, a scan without the permission opens a dialog of the system's. */
        if (localNetwork.missing) {
            _ui.value = Ui(localNetworkWanted = true)
            return
        }
        scan = scope.launch {
            _ui.update { it.copy(scanning = true, localNetworkWanted = false) }
            val found = mutableListOf<DiscoveredServer>()
            try {
                coroutineScope {
                    source.scan().take(MAX_FOUND_SERVERS).collect { candidate ->
                        launch {
                            if (confirm(candidate)) lock.withLock {
                                ensureActive()
                                /* Any host can repeat an id, so the first one to claim it must not hide the real server. */
                                if (found.none { it.baseUrl == candidate.baseUrl }) {
                                    found += candidate
                                    _ui.update { it.copy(servers = found.sortedBy { server -> server.name.lowercase() }) }
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            lock.withLock { _ui.value = Ui(scanning = false, servers = found.sortedBy { it.name.lowercase() }, searched = true) }
        }
    }
}
