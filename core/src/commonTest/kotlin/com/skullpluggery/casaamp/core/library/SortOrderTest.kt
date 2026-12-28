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

    @Test fun newestFirstIsTheDefault() {
        assertEquals(SortOrder.NEWEST_FIRST, SortSection.ARTIST_ALBUMS.default)
        assertEquals(listOf("New", "Middle", "Old"), albums.releasesInOrder(SortSection.ARTIST_ALBUMS.default).names())
    }

    @Test fun oldestFirstReversesTheYears() {
        assertEquals(listOf("Old", "Middle", "New"), albums.releasesInOrder(SortOrder.OLDEST_FIRST).names())
    }

    @Test fun itemsWithoutAYearSortLast() {
        val withUndated = listOf(album("Undated", null)) + albums
        assertEquals("Undated", withUndated.releasesInOrder(SortOrder.NEWEST_FIRST).last().name)
        assertEquals("Undated", withUndated.releasesInOrder(SortOrder.OLDEST_FIRST).last().name)
    }

    @Test fun tiesFallBackToName() {
        val sameYear = listOf(album("Weather for Two", 2021), album("Attic Light", 2021), album("Undated B", null), album("Undated A", null))
        assertEquals(listOf("Attic Light", "Weather for Two", "Undated A", "Undated B"), sameYear.releasesInOrder(SortOrder.NEWEST_FIRST).names())
        assertEquals(listOf("Attic Light", "Weather for Two", "Undated A", "Undated B"), sameYear.releasesInOrder(SortOrder.OLDEST_FIRST).names())
    }

    @Test fun nameOrdersIgnoreCaseAndLeadingArticlesAsTheServerDoes() {
        val named = listOf(
            album("The Zebra Sessions", 2001, sortName = "zebra sessions, the"),
            album("apple orchard", 2002),
            album("Borrowed Time", 2003),
            album("An Owl", 2004),
            album("\"Quoted\"", 2005),
        )
        assertEquals(
            listOf("apple orchard", "Borrowed Time", "An Owl", "\"Quoted\"", "The Zebra Sessions"),
            named.releasesInOrder(SortOrder.NAME_A_TO_Z).names(),
        )
        assertEquals(
            listOf("The Zebra Sessions", "\"Quoted\"", "An Owl", "Borrowed Time", "apple orchard"),
            named.releasesInOrder(SortOrder.NAME_Z_TO_A).names(),
        )
    }

    @Test fun aStoredKeyReadsBackAndOneTheSectionLacksIsItsDefault() {
        SortSection.entries.forEach { section ->
            section.options.forEach { assertEquals(it, section.orderOf(it.key)) }
            assertEquals(section.default, section.orderOf("by_mood"))
            assertEquals(section.default, section.orderOf(null))
        }
        assertEquals(SortOrder.NAME_A_TO_Z, SortSection.LIBRARY_RADIO.orderOf(SortOrder.MOST_PLAYED.key))
    }

    @Test fun everySectionStartsAsItWasBeforeItHadASort() {
        val library = LibraryKind.entries.map { it.sorts.default }
        assertEquals(List(library.size) { SortOrder.NAME_A_TO_Z }, library)
        assertEquals(SortOrder.MOST_POPULAR, ArtistTracksKind.POPULAR.sorts.default)
        assertEquals(List(4) { SortOrder.NEWEST_FIRST }, (ReleaseKind.entries.map { it.sorts } + ArtistTracksKind.ARTIST.sorts).map { it.default })
    }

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

    @Test fun randomIsOfferedOnlyWhereTheServerKeepsItAcrossPages() {
        fun options(version: String) = SortSection.LIBRARY_ALBUMS.optionsOn(ServerInfo("srv", version, 65, "Home"))
        assertEquals(SortSection.LIBRARY_ALBUMS.options, options("2.11.0"))
        assertEquals(SortSection.LIBRARY_ALBUMS.options - SortOrder.RANDOM, options("2.10.16"))
        assertEquals(options("2.10.16"), SortSection.LIBRARY_ALBUMS.optionsOn(null))
    }

    @Test fun onlyRandomNeedsASeed() = assertEquals(listOf(SortOrder.RANDOM), SortOrder.entries.filter { it.newSeed() != null })

    @Test fun artistTracksKeepTheServersRankingWithinAYear() {
        fun track(name: String, year: Int?) = MediaItem(itemId = name, name = name, mediaType = MediaType.TRACK, album = album("On $name", year))
        val ranked = listOf(track("Second", 2010), track("First", 2020), track("Undated", null), track("Also first", 2020))
        assertEquals(ranked, ranked.artistTracksInOrder(SortOrder.MOST_POPULAR))
        assertEquals(listOf("First", "Also first", "Second", "Undated"), ranked.artistTracksInOrder(SortOrder.NEWEST_FIRST).names())
        assertEquals(listOf("Also first", "First", "Second", "Undated"), ranked.artistTracksInOrder(SortOrder.NAME_A_TO_Z).names())
    }
}
