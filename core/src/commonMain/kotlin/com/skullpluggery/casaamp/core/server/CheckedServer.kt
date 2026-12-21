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
data class CheckedServer(val baseUrl: String, val name: String)

private val settleTime = 600.milliseconds

/* An address the user is still typing is not asked for anything: each one waits until the typing settles,
   and nothing is said about the previous address once the text changes. */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<String>.checkedServers(info: suspend (baseUrl: String) -> ServerInfo?, settle: Duration = settleTime): Flow<CheckedServer?> =
    map { ServerAddress.parse(it)?.baseUrl }
        .distinctUntilChanged()
        .transformLatest { baseUrl ->
            emit(null)
            if (baseUrl == null) return@transformLatest
            delay(settle)
            val server = info(baseUrl)?.takeIf(::isServerSupported) ?: return@transformLatest
            emit(CheckedServer(baseUrl, cleanText(server.name, MAX_SERVER_NAME_LENGTH) ?: Url(baseUrl).host))
        }
        .distinctUntilChanged()
