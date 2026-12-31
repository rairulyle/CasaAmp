package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals

private fun album(name: String, year: Int?, sortName: String? = null) =
    MediaItem(itemId = name, name = name, sortName = sortName, year = year, mediaType = MediaType.ALBUM, uri = "library://album/$name")

private fun List<MediaItem>.names() = map { it.name }

class SortOrderTest {
    private val albums = listOf(album("Middle", 2010), album("Old", 1990), album("New", 2024))

    @Test fun releasesAreNewestFirstAndUndatedOnesLast() {
        assertEquals(listOf("New", "Middle", "Old", "Undated"), (listOf(album("Undated", null)) + albums).newestFirst().names())
    }

    @Test fun releasesOfOneYearAreByNameIgnoringCaseAndLeadingArticlesAsTheServerDoes() {
        val named = listOf(
            album("The Zebra Sessions", 2001, sortName = "zebra sessions, the"),
            album("apple orchard", 2001),
            album("An Owl", 2001),
            album("Undated B", null),
            album("\"Quoted\"", 2001),
            album("Undated A", null),
        )
        assertEquals(listOf("apple orchard", "An Owl", "\"Quoted\"", "The Zebra Sessions", "Undated A", "Undated B"), named.newestFirst().names())
    }

    @Test fun aStoredKeyReadsBackAndOneTheSectionLacksIsItsDefault() {
        SortSection.entries.forEach { section ->
            section.options.forEach { assertEquals(it, section.orderOf(it.key)) }
            assertEquals(section.default, section.orderOf("by_mood"))
            assertEquals(section.default, section.orderOf(null))
        }
        assertEquals(SortOrder.NAME_A_TO_Z, SortSection.LIBRARY_RADIO.orderOf(SortOrder.MOST_PLAYED.key))
    }

    @Test fun everyLibraryListStartsByName() =
        assertEquals(List(LibraryKind.entries.size) { SortOrder.NAME_A_TO_Z }, LibraryKind.entries.map { it.sorts.default })

    @Test fun everyLibraryOrderIsAKeyMusicAssistantTakesForThatList() {
        val expected = mapOf(
            LibraryKind.ARTISTS to listOf("sort_name", "sort_name_desc", "timestamp_added_desc", "play_count_desc", "last_played_desc", "random"),
            LibraryKind.ALBUMS to listOf("sort_name", "year_desc", "timestamp_added_desc", "play_count_desc", "last_played_desc", "album_artist_name", "random"),
            LibraryKind.PLAYLISTS to listOf("sort_name", "timestamp_added_desc", "play_count_desc", "last_played_desc", "random"),
            LibraryKind.TRACKS to listOf("sort_name", "timestamp_added_desc", "play_count_desc", "last_played_desc", "track_artist_name", "random"),
            LibraryKind.RADIO to listOf("sort_name", "timestamp_added_desc", "last_played_desc", "random"),
            LibraryKind.GENRES to listOf("sort_name", "sort_name_desc", "random"),
            LibraryKind.AUDIOBOOKS to listOf("sort_name", "timestamp_added_desc", "play_count_desc", "last_played_desc", "random"),
            LibraryKind.PODCASTS to listOf("sort_name", "timestamp_added_desc", "play_count_desc", "last_played_desc", "random"),
        )
        assertEquals(expected, LibraryKind.entries.associateWith { kind -> kind.sorts.options.map(kind::orderBy) })
    }

    /* SORT_KEYS of the server's controllers/music/media/base.py. 2.10 leaves a list unsorted for any other key and says nothing. */
    private val serverKeys = listOf("name", "sort_name", "timestamp_added", "timestamp_modified", "last_played", "play_count", "year", "duration", "position", "album_artist_name", "track_artist_name")
        .flatMap { listOf(it, "${it}_desc") } + listOf("random", "random_play_count")

    @Test fun everySortTheAppOffersIsMadeByTheServer() {
        val sent = LibraryKind.entries.associate { kind -> kind.sorts to kind.sorts.options.map(kind::orderBy) }
        assertEquals(SortSection.entries.toSet(), sent.keys, "a list the server is not asked to sort has no sorts")
        assertEquals(SortOrder.entries.toSet(), SortSection.entries.flatMap { it.options }.toSet())
        assertEquals(emptyList(), sent.values.flatten() - serverKeys.toSet())
        sent.forEach { (section, keys) -> assertEquals(keys.distinct(), keys, section.key) }
    }

    @Test fun randomIsOfferedOnlyWhereTheServerKeepsItAcrossPages() {
        fun options(version: String) = SortSection.LIBRARY_ALBUMS.optionsOn(ServerInfo("srv", version, 65, "Home"))
        assertEquals(SortSection.LIBRARY_ALBUMS.options, options("2.11.0"))
        assertEquals(SortSection.LIBRARY_ALBUMS.options - SortOrder.RANDOM, options("2.10.16"))
        assertEquals(options("2.10.16"), SortSection.LIBRARY_ALBUMS.optionsOn(null))
    }

    @Test fun onlyRandomNeedsASeed() = assertEquals(listOf(SortOrder.RANDOM), SortOrder.entries.filter { it.newSeed() != null })
}
