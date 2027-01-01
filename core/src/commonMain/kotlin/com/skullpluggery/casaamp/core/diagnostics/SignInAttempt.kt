package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.api.CallOutcome
import com.skullpluggery.casaamp.core.api.ConnectionFailure
import com.skullpluggery.casaamp.core.api.ConnectionTrouble
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.session.SignInMethod
import com.skullpluggery.casaamp.core.session.SignInResult

/** What an address answered when it was asked whether a Music Assistant server is there. `baseUrl` never leaves the app. */
data class AddressCheck(val baseUrl: String, val atMillis: Long, val info: ServerInfo?, val failure: ConnectionFailure?)

/** In the order they are taken. */
enum class SignInStep(internal val words: String) {
    RESOLVE("finding the server's name"),
    CONNECT("connecting"),
    TLS("the encrypted connection"),
    GREETING("the server's greeting"),
    LOGIN("the login"),
    TOKEN("the token"),
    FIRST_DATA("the first data"),
}

private fun stepOf(trouble: ConnectionTrouble): SignInStep = when (trouble) {
    ConnectionTrouble.NAME_NOT_FOUND -> SignInStep.RESOLVE
    ConnectionTrouble.TLS, ConnectionTrouble.CERTIFICATE_WANTED, ConnectionTrouble.CERTIFICATE_UNTRUSTED -> SignInStep.TLS
    ConnectionTrouble.NOT_A_WEBSOCKET, ConnectionTrouble.NO_GREETING, ConnectionTrouble.NOT_THE_SERVER -> SignInStep.GREETING
    ConnectionTrouble.REFUSED, ConnectionTrouble.TIMED_OUT, ConnectionTrouble.NO_ROUTE, ConnectionTrouble.LOCAL_NETWORK_DENIED,
    ConnectionTrouble.DROPPED, ConnectionTrouble.CLOSED, ConnectionTrouble.OTHER,
    -> SignInStep.CONNECT
}

private val loginCommands = setOf("auth/login", "auth/authorization_url", "auth/exchange", "auth/device/start", "auth/device/poll")
private val firstData = setOf("players/all", "player_queues/all")

private fun stepOf(command: String): SignInStep? = when (command) {
    in loginCommands -> SignInStep.LOGIN
    "auth", "auth/me" -> SignInStep.TOKEN
    in firstData -> SignInStep.FIRST_DATA
    else -> null
}

/**
 * How far a sign-in came. `method` is null for an account kept here, `why` what went wrong at `step`, and `error` how the app
 * put it. `baseUrl` never leaves the app.
 */
data class SignInAttempt(
    val method: SignInMethod?,
    val baseUrl: String?,
    val atMillis: Long,
    val step: SignInStep? = null,
    val why: String? = null,
    val ended: Boolean = false,
    val error: String? = null,
) {
    internal fun failed(failure: ConnectionFailure) = if (ended) this else copy(step = stepOf(failure.trouble), why = textOf(failure))

    /* Once signed in only the first data still tells anything: a refusal later is of another matter. */
    internal fun called(command: String, outcome: CallOutcome): SignInAttempt {
        val at = stepOf(command) ?: return this
        val waits = if (ended) error == null && step != SignInStep.FIRST_DATA && at == SignInStep.FIRST_DATA else at != SignInStep.FIRST_DATA
        return if (waits) copy(step = at, why = textOf(outcome).takeIf { outcome != CallOutcome.Answered }) else this
    }

    /* Null for one that was cancelled. */
    internal fun ended(result: SignInResult?) = when (result) {
        SignInResult.Success -> copy(ended = true, why = null)
        is SignInResult.Failed -> stopped(result.error.name)
        null -> stopped("cancelled")
    }

    internal fun stopped(error: String) = copy(ended = true, error = error)

    internal val words: String
        get() = when {
            !ended -> listOfNotNull("still at it", step?.let { "at ${it.words}" }, why).joinToString(", ")
            error != null -> listOfNotNull("failed", step?.let { "at ${it.words}" }, error, why).joinToString(", ")
            why != null -> "accepted, then ${step?.words} failed, $why"
            else -> "accepted"
        }
}
