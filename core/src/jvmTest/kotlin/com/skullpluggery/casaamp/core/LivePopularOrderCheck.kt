package com.skullpluggery.casaamp.core

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.library.ArtistReleases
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

/* What the app makes of the values each release comes with, and how many have them. */
private suspend fun artistPages(library: LibraryRepository): List<String> =
    accepted { library.library(LibraryKind.ARTISTS, 0, ARTISTS, SortOrder.MOST_PLAYED).items }.getOrDefault(emptyList()).flatMapIndexed { index, artist ->
        accepted { library.artistReleases(artist.itemId, artist.provider, { library.item(MediaType.ARTIST, artist.itemId, artist.provider) }) }.fold(
            { releases -> releaseSections(releases).flatMapIndexed { at, section -> pageSection("ARTIST ${index + 1} ${section.kind}", releases, at) } },
            { listOf("ARTIST ${index + 1}: ${it.message}") },
        )
    }

private suspend fun pageSection(list: String, releases: ArtistReleases, at: Int): List<String> {
    val usual = releaseSections(releases)[at]
    val withPopularity = usual.items.count { releases.popularityOf(it) != null }
    val withDate = usual.items.count { it.metadata?.releaseDate != null }
    return listOf("$list | releases: ${usual.items.size}, with a popularity: $withPopularity, with a date: $withDate, offered: ${usual.sort.options}") +
        releaseSections(releases) { SortOrder.MOST_POPULAR }[at].takeIf { it.sort.order == SortOrder.MOST_POPULAR }?.let { "$list | every popularity as sorted: ${it.items.map(releases::popularityOf)}" }.let(::listOfNotNull) +
        compared(list, *usual.sort.options.map { order -> "app: $order" to suspend { releaseSections(releases) { order }[at].items } }.toTypedArray())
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
