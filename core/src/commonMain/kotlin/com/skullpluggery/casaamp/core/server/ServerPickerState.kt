package com.skullpluggery.casaamp.core.server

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
) {
    /**
     * `searched` once a scan has ended, so "none found" is never said before anyone looked. `hidesUnencrypted` when
     * addresses were found but left out of `servers` for not being encrypted.
     */
    data class Ui(
        val scanning: Boolean = false,
        val servers: List<DiscoveredServer> = emptyList(),
        val searched: Boolean = false,
        val hidesUnencrypted: Boolean = false,
    ) {
        /** The addresses a session with this server, now at `current`, may move to. */
        fun onlyServer(serverId: String?, current: ServerAddress?): Ui {
            if (current == null) return copy(servers = emptyList())
            val (allowed, unencrypted) = servers
                .filter { it.serverId == serverId }
                .partition { found -> ServerAddress.parse(found.baseUrl)?.let(current::mayMoveTo) == true }
            return copy(servers = allowed, hidesUnencrypted = unencrypted.isNotEmpty())
        }
    }

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    private val lock = Mutex()
    private var scan: Job? = null

    fun refresh() {
        scan?.cancel()
        scan = scope.launch {
            _ui.update { it.copy(scanning = true) }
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
