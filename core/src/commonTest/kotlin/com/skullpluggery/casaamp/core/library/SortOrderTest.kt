package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.Metadata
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

    @Test fun namesAreInTheServersOrderHoweverTheirSortNameIsWritten() {
        val named = listOf(
            album("From a file's tags", 2006, sortName = "Black Parade, The"),
            album("Is Dead", 2008, sortName = "black parade is dead!, the"),
            album("With Ghosts", 2016, sortName = "black parade / living with ghosts, the"),
            album("From a service", 2006, sortName = "black parade, the"),
            album("!!!", 2004, sortName = "!!!"),
        )
        assertEquals(listOf("!!!", "Is Dead", "With Ghosts", "From a file's tags", "From a service"), named.releasesInOrder(SortOrder.NAME_A_TO_Z).names())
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
        assertEquals(null, ArtistTracksKind.POPULAR.sorts)
        assertEquals(List(4) { SortOrder.NEWEST_FIRST }, (ReleaseKind.entries.map { it.sorts } + ArtistTracksKind.ARTIST.sorts).map { it?.default })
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

    /* SORT_KEYS of the server's controllers/music/media/base.py. 2.10 leaves a list unsorted for any other key and says nothing. */
    private val serverKeys = listOf("name", "sort_name", "timestamp_added", "timestamp_modified", "last_played", "play_count", "year", "duration", "position", "album_artist_name", "track_artist_name")
        .flatMap { listOf(it, "${it}_desc") } + listOf("random", "random_play_count")

    /* The first and the last item of a shuffled list whose items differ in everything there is to sort by. */
    private fun ends(sorted: List<MediaItem>) = sorted.first().name to sorted.last().name

    @Test fun everySortTheAppOffersOrdersByWhatItSays() {
        val library = LibraryKind.entries.associate { it.sorts to it.sorts.options.map(it::orderBy) }
        library.forEach { (section, keys) -> assertEquals(emptyList(), keys - serverKeys.toSet() + (keys.groupBy { it }.filterValues { it.size > 1 }.keys), section.key) }

        val releases = listOf("Bee" to 2010, "Ant" to 2005, "Eel" to 2001, "Cat" to 2024, "Dog" to 1999)
            .mapIndexed { i, (name, year) -> album(name, year).copy(provider = "tidal--x", metadata = Metadata(popularity = listOf(1, 40, 90, 60, 5)[i])) }
        val listed = ArtistReleases(emptyList(), mapOf("tidal--x" to releases))
        val released = mapOf(
            SortOrder.NEWEST_FIRST to ("Cat" to "Dog"),
            SortOrder.OLDEST_FIRST to ("Dog" to "Cat"),
            SortOrder.NAME_A_TO_Z to ("Ant" to "Eel"),
            SortOrder.NAME_Z_TO_A to ("Eel" to "Ant"),
            SortOrder.MOST_POPULAR to ("Eel" to "Bee"),
        )
        ReleaseKind.entries.forEach { kind ->
            assertEquals(released, kind.sorts.options.associateWith { order -> ends(listed.inOrder(releases, order)) })
        }

        val tracks = releases.map { MediaItem(itemId = it.name, name = it.name, mediaType = MediaType.TRACK, album = it) }
        val tracksSort = ArtistTracksKind.entries.mapNotNull { it.sorts }.single()
        assertEquals(
            released.filterKeys { it in tracksSort.options },
            tracksSort.options.associateWith { order -> ends(ArtistTracks(ArtistTracksKind.ARTIST, tracks).shown { order }) },
        )
        assertEquals(SortSection.entries.toSet(), library.keys + ReleaseKind.entries.map { it.sorts } + tracksSort)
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
        assertEquals(listOf("First", "Also first", "Second", "Undated"), ranked.artistTracksInOrder(SortOrder.NEWEST_FIRST).names())
        assertEquals(listOf("Also first", "First", "Second", "Undated"), ranked.artistTracksInOrder(SortOrder.NAME_A_TO_Z).names())
    }
}
