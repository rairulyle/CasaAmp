package com.skullpluggery.casaamp.core.api

import kotlin.time.Duration
import kotlinx.serialization.json.JsonObject

sealed interface CallOutcome {
    data object Answered : CallOutcome
    /** `reason` only as `refusalReasonOf` lets it through. */
    data class Refused(val errorCode: Int, val reason: String? = null) : CallOutcome
    data object NoReply : CallOutcome
    data object NoConnection : CallOutcome
    data object GivenUp : CallOutcome
}

enum class ConnectionTrouble { REFUSED, TIMED_OUT, NAME_NOT_FOUND, NO_ROUTE, TLS, NOT_A_WEBSOCKET, NOT_THE_SERVER, CERTIFICATE_WANTED, CERTIFICATE_UNTRUSTED, LOCAL_NETWORK_DENIED, NO_GREETING, DROPPED, CLOSED, OTHER }

/** `httpStatus` is what answered instead of a WebSocket, as a proxy does; `error` the name of the exception's class. */
data class ConnectionFailure(val trouble: ConnectionTrouble, val httpStatus: Int? = null, val error: String? = null)

/** Hears what a client does, by names, kinds and times alone: never an address or an error's own text, but for a refusal's `reason`. `args` can name what
 *  someone plays: only its kind may be kept. `errand` is for a second client, whose connection is not the session's. */
interface ClientEvents {
    fun calling(command: String, args: JsonObject?)
    fun called(command: String, outcome: CallOutcome, took: Duration)
    fun failed(failure: ConnectionFailure, errand: Boolean)
}

private const val MOST_CAUSES = 5

/* Only what stands here: any other number in an error's text can be a port. */
private val status = Regex("""but was '?([1-5]\d\d)\b""")

/* By the names of the platform's exceptions, which the code shared with other platforms does not know. Of trust first: it
   comes wrapped in the failure of the encrypted connection. */
private val distrust = listOf("Cert", "SSLPeerUnverified").map { it to ConnectionTrouble.CERTIFICATE_UNTRUSTED }
private val troubles = distrust + listOf(
    "UnknownHost" to ConnectionTrouble.NAME_NOT_FOUND,
    "UnresolvedAddress" to ConnectionTrouble.NAME_NOT_FOUND,
    "Timeout" to ConnectionTrouble.TIMED_OUT,
    "NoRouteToHost" to ConnectionTrouble.NO_ROUTE,
    "SSL" to ConnectionTrouble.TLS,
    "WebSocket" to ConnectionTrouble.NOT_A_WEBSOCKET,
    "Protocol" to ConnectionTrouble.NOT_A_WEBSOCKET,
    "ConnectException" to ConnectionTrouble.REFUSED,
)

private fun causesOf(error: Throwable) = generateSequence(error) { it.cause }.take(MOST_CAUSES).toList()

private fun namesOf(causes: List<Throwable>) = causes.map { it::class.simpleName.orEmpty() }

private fun isDistrust(causes: List<Throwable>) = namesOf(causes).any { name -> distrust.any { (part, _) -> part in name } }

/* With several addresses for one host, the attempts after the first are only noted on its failure. */
private fun tellingCausesOf(error: Throwable): List<Throwable> {
    val first = causesOf(error)
    val later = first.flatMap { it.suppressedExceptions }.map(::causesOf)
    return (listOf(first) + later).firstOrNull(::isDistrust) ?: first
}

internal fun connectionFailureOf(error: Throwable, otherwise: ConnectionTrouble = ConnectionTrouble.OTHER): ConnectionFailure {
    val causes = tellingCausesOf(error)
    val names = namesOf(causes)
    val trouble = troubles.firstOrNull { (name, _) -> names.any { name in it } }?.second ?: otherwise
    val answered = causes.takeIf { trouble == ConnectionTrouble.NOT_A_WEBSOCKET }.orEmpty().firstNotNullOfOrNull { status.find(it.message.orEmpty()) }
    return ConnectionFailure(trouble, httpStatus = answered?.groupValues?.get(1)?.toInt(), error = names.last().ifEmpty { null })
}
