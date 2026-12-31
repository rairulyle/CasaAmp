package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.server.CheckedServer
import com.skullpluggery.casaamp.core.server.ServerAddress
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val reachTimeout = 10.seconds
private val webAddress = Regex("""https?://[!-~]+""", RegexOption.IGNORE_CASE)
private const val MAX_USER_CODE_LENGTH = 16

/* The server's own are 2 seconds and 10 minutes. */
private val pollIntervals = 1.seconds..30.seconds
private val approvalLifetimes = 1.seconds..30.minutes

/** A sign-in another device is asked to approve. `deviceCode` is this device's secret; the user code is what it shows. */
class ApprovalRequest internal constructor(
    internal val deviceCode: String,
    val userCode: String,
    val link: String?,
    val lifetime: Duration,
    internal val interval: Duration,
) {
    override fun toString() = "ApprovalRequest(…)"
}

internal sealed interface ApprovalAnswer {
    class Approved(val token: String) : ApprovalAnswer
    data object Denied : ApprovalAnswer
    data object Expired : ApprovalAnswer
}

/**
 * What a server is asked before anyone is signed in to it. Each errand has a connection of its own, and nothing is asked
 * before the server there gave the id it was found with.
 */
class SignInCalls(
    private val client: MaClient,
    private val deviceName: String,
    private val offersApproval: Boolean = APPROVAL_FROM_ANOTHER_DEVICE,
    private val offersHomeAssistant: Boolean = HOME_ASSISTANT_SIGN_IN,
) {
    internal inner class Asking(private val connection: MaClient, private val server: CheckedServer) {
        suspend fun connected(): ConnectionState.Connected = connection.state.filterIsInstance<ConnectionState.Connected>().first()
            .also { if (it.server.serverId != server.serverId) throw NotConnectedException() }

        suspend fun ask(command: String, args: JsonObject? = null): JsonElement? = connection.call(command, args, on = connected())
    }

    internal suspend fun <T> asking(server: CheckedServer, errand: suspend Asking.() -> T): T {
        val address = ServerAddress.parse(server.baseUrl) ?: throw NotConnectedException()
        return client.withSecondClient { second ->
            second.connect(address)
            val asking = Asking(second, server)
            withTimeoutOrNull(reachTimeout) { asking.connected() } ?: throw NotConnectedException()
            asking.errand()
        }
    }

    private suspend fun <T> orNull(server: CheckedServer, errand: suspend Asking.() -> T?): T? = try {
        asking(server, errand)
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }

    /** Null when the server does not say. */
    suspend fun offer(server: CheckedServer): SignInOffer? = orNull(server) {
        val schema = connected().server.schemaVersion
        signInOfferOf(schema, ask(if (schema >= SIGN_IN_METHODS_SCHEMA) "auth/signin_methods" else "auth/providers"), offersApproval, offersHomeAssistant)
    }

    /** Starts a sign-in whose browser comes back to `returnAddress`, followed by a secret of this sign-in. */
    suspend fun begin(server: CheckedServer, method: BrowserMethod, returnAddress: String): BrowserAttempt? = orNull(server) {
        val secret = newSecret()
        val verifier = newSecret().takeIf { connected().server.schemaVersion >= ONE_TIME_CODE_SCHEMA }
        val challenge = verifier?.let { pkceChallenge(it) }
        val reply = ask(
            "auth/authorization_url",
            buildJsonObject {
                put("provider_id", method.id)
                put("return_url", "$returnAddress/$secret")
                challenge?.let {
                    put("code_challenge", it)
                    put("code_challenge_method", "S256")
                }
            },
        ) as? JsonObject
        val url = reply?.string("authorization_url")?.takeIf(webAddress::matches) ?: return@orNull null
        val state = reply.string("state")
        if (verifier != null && state.isNullOrEmpty()) return@orNull null
        BrowserAttempt(server, url, secret, state.takeIf { verifier != null }, verifier)
    }

    /** The token of a sign-in the browser came back from, or null when there is none. */
    suspend fun finish(server: CheckedServer, returned: BrowserReturn): String? = when (returned) {
        is BrowserReturn.Token -> returned.token
        is BrowserReturn.Code -> orNull(server) {
            val reply = ask(
                "auth/exchange",
                buildJsonObject {
                    put("state", returned.state)
                    put("code", returned.code)
                    put("code_verifier", returned.verifier)
                    put("device_name", deviceName)
                },
            ) as? JsonObject
            reply?.takeIf { it.flag("success") == true }?.string("access_token")
        }
        BrowserReturn.Refused -> null
    }

    internal suspend fun Asking.requestApproval(): ApprovalRequest? {
        val reply = ask("auth/device/start", buildJsonObject { put("device_name", deviceName.take(MAX_DEVICE_NAME_LENGTH)) }) as? JsonObject ?: return null
        val userCode = reply.string("user_code")?.takeIf { it.length in 1..MAX_USER_CODE_LENGTH && it.all(Char::isLetterOrDigit) } ?: return null
        return ApprovalRequest(
            deviceCode = reply.string("device_code")?.ifEmpty { null } ?: return null,
            userCode = userCode,
            link = reply.string("verification_url")?.takeIf(webAddress::matches),
            lifetime = reply.seconds("expires_in", 10.minutes).coerceIn(approvalLifetimes),
            interval = reply.seconds("interval", 2.seconds).coerceIn(pollIntervals),
        )
    }

    /* Null while nobody has decided. */
    internal suspend fun Asking.pollApproval(request: ApprovalRequest): ApprovalAnswer? {
        val reply = ask("auth/device/poll", buildJsonObject { put("device_code", request.deviceCode) }) as? JsonObject
        return when (reply?.string("status")) {
            "pending" -> null
            "approved" -> reply.string("access_token")?.let(ApprovalAnswer::Approved) ?: ApprovalAnswer.Denied
            "denied" -> ApprovalAnswer.Denied
            else -> ApprovalAnswer.Expired
        }
    }
}

private const val MAX_DEVICE_NAME_LENGTH = 64

private fun JsonObject.seconds(key: String, default: Duration): Duration = (this[key] as? JsonPrimitive)?.intOrNull?.seconds ?: default
