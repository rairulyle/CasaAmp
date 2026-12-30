package com.skullpluggery.casaamp.core.update

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readByteArray
import kotlin.time.Duration.Companion.seconds

private const val MAX_TEXT_BYTES = 2 * 1024 * 1024L
private val answerTimeout = 15.seconds

/* Names the app and nothing about this device or its user. */
internal const val RELEASE_USER_AGENT = "CasaAmp"

/** The releases the site lists, or null if it gave no usable answer. */
suspend fun HttpClient.releases(site: ReleaseSite): List<AppRelease>? = try {
    releaseText(site.list)?.let { releasesOf(it, site) }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

internal suspend fun HttpClient.releaseText(url: String): String? = withTimeoutOrNull(answerTimeout) {
    prepareGet(url) { header(HttpHeaders.UserAgent, RELEASE_USER_AGENT) }.execute { reply ->
        if (!reply.status.isSuccess()) return@execute null
        reply.bodyAsChannel().readBuffer(MAX_TEXT_BYTES + 1).readByteArray().takeIf { it.size <= MAX_TEXT_BYTES }?.decodeToString()
    }
}
