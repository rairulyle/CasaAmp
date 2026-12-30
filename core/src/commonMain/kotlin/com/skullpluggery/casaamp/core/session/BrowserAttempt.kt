package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.server.CheckedServer
import io.ktor.http.parseQueryString
import io.ktor.util.Digest
import kotlin.io.encoding.Base64
import kotlin.uuid.Uuid

/* 244 random bits from the platform's secure source, as 64 characters that are safe in a URL and valid as a PKCE verifier. */
internal fun newSecret(): String = Uuid.random().toHexString() + Uuid.random().toHexString()

internal suspend fun pkceChallenge(verifier: String): String {
    val digest = Digest("SHA-256").also { it += verifier.encodeToByteArray() }.build()
    return Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(digest)
}

/* Compares every character whatever the first difference is, so the time it takes tells nothing about the secret. */
internal fun sameSecret(given: String, expected: String): Boolean =
    given.length == expected.length && given.indices.fold(0) { difference, at -> difference or (given[at].code xor expected[at].code) } == 0

/** What a browser came back with. */
sealed interface BrowserReturn {
    class Token(val token: String) : BrowserReturn {
        override fun toString() = "Token(…)"
    }

    class Code(internal val state: String, internal val code: String, internal val verifier: String) : BrowserReturn {
        override fun toString() = "Code(…)"
    }

    data object Refused : BrowserReturn
}

/**
 * One sign-in in a browser. The browser comes back to an address that ends in [secret], which only the server and that
 * browser were given, so a return without it is somebody else's. `verifier` and `state` are there when the server hands out
 * a one-time code (schema 142): that code is worth nothing without the verifier, which never leaves this app.
 */
class BrowserAttempt internal constructor(
    val server: CheckedServer,
    val authorizationUrl: String,
    private val secret: String,
    private val state: String?,
    private val verifier: String?,
) {
    val bringsToken: Boolean get() = verifier == null

    /** Null for a return that is not this sign-in's, which leaves it waiting for its own. */
    fun read(secret: String, query: String): BrowserReturn? {
        if (!sameSecret(secret, this.secret)) return null
        val parameters = parseQueryString(query)
        if (parameters.entries().any { it.value.size != 1 }) return null
        if (state != null && !sameSecret(parameters["state"].orEmpty(), state)) return null
        if ("error" in parameters) return BrowserReturn.Refused
        val code = parameters["code"]?.takeIf(::isPlausibleToken) ?: return null
        return if (state != null && verifier != null) BrowserReturn.Code(state, code, verifier) else BrowserReturn.Token(code)
    }

    override fun toString() = "BrowserAttempt(…)"
}
