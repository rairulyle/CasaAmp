package com.skullpluggery.casaamp.core

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.model.onUnreadable
import com.skullpluggery.casaamp.core.session.SignInResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes

private const val MOST_PODCASTS = 500
private const val NAMED = 3

/* Opt-in and read-only: why the Library has a Podcasts tab, or has none, on a real server. */
class LivePodcastsCheck : LiveServerTest("casaamp-podcasts-check") {
    private val outFile = File("../.superpowers/recon/live-podcasts.txt")
    private val unreadable = ConcurrentLinkedQueue<String>()

    @After
    fun forgetUnreadable() {
        onUnreadable = null
    }

    @Test
    fun tellsWhetherPodcastsAreOffered() = runBlocking {
        withTimeout(2.minutes) {
            onUnreadable = { type, count -> unreadable += "$type x$count" }
            check(step("sign-in") { session.signIn(url, username, password) } == SignInResult.Success)
            val library = LibraryRepository(client)
            val kinds = LibraryKind.entries.map { kind ->
                val listed = told { library.library(kind, 0, 1).let { "listed ${it.rawSize}, read ${it.items.size}" } }
                "${kind.path}: count ${told { (client.call("music/${kind.path}/count") as? JsonPrimitive)?.content }}, first page of one: $listed"
            }
            val podcasts = told {
                library.library(LibraryKind.PODCASTS, 0, MOST_PODCASTS).let { page ->
                    "listed ${page.rawSize}, read ${page.items.size}, first: ${page.items.take(NAMED).map { withoutIdentity(it.name) }}"
                }
            }
            val offered = told { library.offeredKinds().map { it.path } }
            val report = kinds + "podcasts: $podcasts" + "tabs the app offers: $offered" + "unreadable: ${unreadable.toList().ifEmpty { "none" }}"
            val text = report.joinToString("\n", postfix = "\n")
            requirePrivate(text)
            outFile.parentFile.mkdirs()
            outFile.writeText(text)
        }
    }

    private suspend fun told(read: suspend () -> Any?): String = try {
        read().toString()
    } catch (e: CancellationException) {
        throw e
    } catch (e: MaException) {
        "error ${e.errorCode}"
    } catch (e: Exception) {
        "failed: ${e::class.simpleName}"
    }

    private fun withoutIdentity(text: String) = listOf(host, username).fold(text) { kept, secret -> kept.replace(secret, "…", ignoreCase = true) }
}
