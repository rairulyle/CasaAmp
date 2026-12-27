package com.skullpluggery.casaamp.core.server

import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.session.isServerSupported
import io.ktor.http.Url
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** A typed address that answers as a Music Assistant server CasaAmp supports, with the name to show for it. */
data class CheckedServer(val baseUrl: String, val name: String, val serverId: String)

/** `checking` from a change of the address until it is known whether the new one is such a server. */
data class ServerCheck(val server: CheckedServer? = null, val checking: Boolean = false)

private val settleTime = 600.milliseconds

/* An address the user is still typing is not asked for anything: each one waits until the typing settles,
   and nothing is said about the previous address once the text changes. */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<String>.checkedServers(info: suspend (baseUrl: String) -> ServerInfo?, settle: Duration = settleTime): Flow<ServerCheck> =
    map { ServerAddress.parse(it)?.baseUrl }
        .distinctUntilChanged()
        .transformLatest { baseUrl ->
            emit(ServerCheck(checking = baseUrl != null))
            if (baseUrl == null) return@transformLatest
            delay(settle)
            val server = info(baseUrl)?.takeIf { isServerSupported(it) && it.serverId.isNotBlank() }
            emit(ServerCheck(server?.let { CheckedServer(baseUrl, cleanText(it.name, MAX_SERVER_NAME_LENGTH) ?: Url(baseUrl).host, it.serverId) }))
        }
        .distinctUntilChanged()
