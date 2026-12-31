package com.skullpluggery.casaamp.core

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.library.ArtistTracksKind
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.orderBy
import com.skullpluggery.casaamp.core.library.releaseSections
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.SignInResult
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

private const val PAGE = 50
private const val ARTISTS = 8
private const val NAMES = 5

private val addressPattern = Regex("""\w+://\S+|\b\d{1,3}(\.\d{1,3}){3}(:\d+)?\b""")

/* Opt-in and read-only: what the server and the app make of each popularity order. */
class LivePopularOrderCheck : LiveServerTest("casaamp-popular-order-check") {
    @Test
    fun popularityOrders() = runBlocking {
        withTimeout(2.minutes) {
            assertEquals(SignInResult.Success, step("sign-in") { session.signIn(url, username, password) })
            val lines = step("read") { popularOrderReport(LibraryRepository(client)) }
            println(lines.joinToString("\n", transform = ::withoutIdentity))
            step("sign-out") { session.signOut() }
        }
    }

    private fun withoutIdentity(line: String) = listOf(url, host, username).filter { it.isNotBlank() }
        .fold(line.replace(addressPattern, "[address]")) { text, secret -> text.replace(secret, "[removed]", ignoreCase = true) }
}

internal suspend fun popularOrderReport(library: LibraryRepository): List<String> =
    listOf(LibraryKind.TRACKS, LibraryKind.ALBUMS, LibraryKind.ARTISTS).flatMap { kind ->
        val usual = kind.sorts.default
        compared(kind.name, kind.orderBy(usual) to { library.library(kind, 0, PAGE, usual).items }, kind.orderBy(SortOrder.MOST_PLAYED) to { library.library(kind, 0, PAGE, SortOrder.MOST_PLAYED).items })
    } + artistPages(library)

/* "Most popular" itself is offered only for the releases of an artist, and never sent: the app works it out. */
private suspend fun artistPages(library: LibraryRepository): List<String> =
    accepted { library.library(LibraryKind.ARTISTS, 0, ARTISTS, SortOrder.MOST_PLAYED).items }.getOrDefault(emptyList()).flatMapIndexed { index, artist ->
        val page = accepted {
            library.artistReleases(artist.itemId, artist.provider, { library.item(MediaType.ARTIST, artist.itemId, artist.provider) }) to
                library.artistTopTracks(artist.itemId, artist.provider).takeIf { it.kind == ArtistTracksKind.POPULAR }?.tracks.orEmpty()
        }
        page.fold(
            { (releases, top) ->
                val usual = releaseSections(releases.all, top)
                releaseSections(releases.all, top) { SortOrder.MOST_POPULAR }.flatMapIndexed { at, section ->
                    compared("ARTIST ${index + 1} ${section.kind} (${section.items.size})", "app: ${usual[at].sort.order}" to { usual[at].items }, "app: ${section.sort.order}" to { section.items })
                }
            },
            { listOf("ARTIST ${index + 1}: ${it.message}") },
        )
    }

private suspend fun compared(list: String, vararg orders: Pair<String, suspend () -> List<MediaItem>>): List<String> {
    val replies = orders.map { (order, read) -> order to accepted(read) }
    val differ = replies.map { (_, reply) -> reply.getOrNull()?.map { it.uri } }.distinct().size > 1
    return replies.map { (order, reply) ->
        "$list | order: $order | " + reply.fold({ items -> "accepted | ${items.take(NAMES).map { it.name }}" }, { "error: ${it.message}" })
    } + "$list | the orders differ: ${if (replies.all { it.second.isSuccess }) differ else "unknown"}"
}

private suspend fun <T> accepted(read: suspend () -> T): Result<T> = try {
    Result.success(read())
} catch (e: MaException) {
    Result.failure(IllegalStateException("${e.errorCode} ${e.details}"))
}
