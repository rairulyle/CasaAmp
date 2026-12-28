package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.server.ServerAddress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal val StoredSession.tlsEndpoint: String? get() = ServerAddress.parse(baseUrl)?.tlsEndpoint

/* A server has one certificate on this device, whichever account uses it. */
internal fun StoredAccounts.presenting(endpoint: String?, alias: String?): StoredAccounts = if (endpoint == null) this else copy(
    accounts = accounts.map { if (it.tlsEndpoint == endpoint) it.copy(clientCertificate = alias) else it },
)

/* The alias of the certificate for each server: the one just chosen for it, else the one its accounts hold, else one
   lent for an errand. Read from the network threads while a connection is made. */
internal class AddressCertificates {
    private val held = MutableStateFlow(emptyMap<String, String>())
    private val chosen = MutableStateFlow(emptyMap<String, String>())
    private val lent = MutableStateFlow(emptyList<Pair<String, String>>())

    fun aliasFor(endpoint: String?): String? =
        chosen.value[endpoint] ?: held.value[endpoint] ?: lent.value.firstOrNull { it.first == endpoint }?.second

    fun choose(endpoint: String, alias: String) = chosen.update { it + (endpoint to alias) }

    fun forgetChoice(endpoint: String) = chosen.update { it - endpoint }

    fun hold(accounts: StoredAccounts) {
        held.value = accounts.accounts.mapNotNull { account ->
            account.tlsEndpoint?.let { endpoint -> account.clientCertificate?.let { endpoint to it } }
        }.toMap()
        chosen.update { choices -> choices.filterNot { (endpoint, alias) -> held.value[endpoint] == alias } }
    }

    suspend fun <T> lending(endpoint: String?, alias: String?, errand: suspend () -> T): T {
        if (endpoint == null || alias == null) return errand()
        val loan = endpoint to alias
        lent.update { it + loan }
        try {
            return errand()
        } finally {
            lent.update { it - loan }
        }
    }
}
