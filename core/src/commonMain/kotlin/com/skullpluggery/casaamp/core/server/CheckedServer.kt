package com.skullpluggery.casaamp.core.server

import com.skullpluggery.casaamp.core.api.CertificateUntrustedException
import com.skullpluggery.casaamp.core.api.ClientCertificateRequiredException
import com.skullpluggery.casaamp.core.api.LocalNetworkDeniedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.session.isServerSupported
import io.ktor.http.Url
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** A typed address that answers as a Music Assistant server CasaAmp supports, with the name to show for it. */
data class CheckedServer(val baseUrl: String, val name: String, val serverId: String)

/** `checking` from a change of the address until it is known whether the new one is such a server; `certificateWanted`
 *  when the address refuses to say without a client certificate, `localNetworkWanted` when it is on the local network, which
 *  the app may not use, `certificateUntrusted` when its own certificate is not trusted, `tooOld` when it is a server CasaAmp no longer supports. */
data class ServerCheck(
    val server: CheckedServer? = null,
    val checking: Boolean = false,
    val certificateWanted: Boolean = false,
    val localNetworkWanted: Boolean = false,
    val certificateUntrusted: Boolean = false,
    val tooOld: Boolean = false,
)

private val settleTime = 600.milliseconds

/* An address the user is still typing is not asked for anything: each one waits until the typing settles,
   and nothing is said about the previous address once the text changes. A new value of `again` asks the same address anew. */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<String>.checkedServers(
    info: suspend (baseUrl: String) -> ServerInfo?,
    settle: Duration = settleTime,
    again: Flow<Int> = flowOf(0),
): Flow<ServerCheck> =
    combine(again) { text, round -> ServerAddress.parse(text)?.baseUrl to round }
        .distinctUntilChanged()
        .transformLatest { (baseUrl, _) ->
            emit(ServerCheck(checking = baseUrl != null))
            if (baseUrl == null) return@transformLatest
            delay(settle)
            val answer = try {
                info(baseUrl)
            } catch (_: ClientCertificateRequiredException) {
                return@transformLatest emit(ServerCheck(certificateWanted = true))
            } catch (_: LocalNetworkDeniedException) {
                return@transformLatest emit(ServerCheck(localNetworkWanted = true))
            } catch (_: CertificateUntrustedException) {
                return@transformLatest emit(ServerCheck(certificateUntrusted = true))
            }
            if (answer != null && !isServerSupported(answer)) return@transformLatest emit(ServerCheck(tooOld = true))
            val server = answer?.takeIf { it.serverId.isNotBlank() }
            emit(ServerCheck(server?.let { CheckedServer(baseUrl, cleanText(it.name, MAX_SERVER_NAME_LENGTH) ?: Url(baseUrl).host, it.serverId) }))
        }
        .distinctUntilChanged()
