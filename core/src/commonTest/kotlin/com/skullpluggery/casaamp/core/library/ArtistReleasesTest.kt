package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.Metadata
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.providers.ProviderIconRef
import com.skullpluggery.casaamp.core.providers.ProviderIconVariant
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProviderSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun release(
    name: String,
    type: String?,
    year: Int? = 2020,
    provider: String = "library",
    itemId: String = name,
    version: String = "",
    mappings: List<ProviderMapping> = emptyList(),
    popularity: Int? = null,
    released: String? = null,
) = MediaItem(
    itemId = itemId,
    provider = provider,
    name = name,
    version = version,
    uri = "$provider://album/$itemId",
    mediaType = MediaType.ALBUM,
    year = year,
    albumType = type,
    providerMappings = mappings,
    metadata = Metadata(popularity = popularity, releaseDate = released),
)

private fun sections(vararg albums: MediaItem, orderOf: (SortSection) -> SortOrder = SortSection::default) = releaseSections(ArtistReleases(albums.toList()), orderOf = orderOf)

private fun mapping(instance: String, itemId: String) = ProviderMapping(itemId = itemId, providerInstance = instance)

class ArtistReleasesTest {
    @Test fun albumsEpsAndSinglesAreSeparated() {
        val sections = releaseSections(
            ArtistReleases(listOf(release("Long Player", "album"), release("Short Player", "ep"), release("One Song", "single"), release("Second Song", "single", 2021))),
        )
        assertEquals(
            listOf(
                ReleaseKind.ALBUM to listOf("Long Player"),
                ReleaseKind.EP to listOf("Short Player"),
                ReleaseKind.SINGLE to listOf("Second Song", "One Song"),
            ),
            sections.map { section -> section.kind to section.items.map { it.name } },
        )
    }

    @Test fun onlyATypeTheServerNamesIsAnAlbumsKind() {
        assertEquals(AlbumKind.entries.toList(), listOf("album", "ep", "single", "live", "compilation", "soundtrack").map(::knownAlbumKindOf))
        assertEquals(listOf(null, null, null), listOf("unknown", "something_new", null).map(::knownAlbumKindOf))
    }

    @Test fun unknownTypesStayWithAlbums() {
        val types = listOf("album", "compilation", "unknown", "live", "soundtrack", "something_new", null)
        assertEquals(List(types.size) { ReleaseKind.ALBUM }, types.map(::releaseKindOf))
    }

    @Test fun anEmptySectionIsLeftOut() {
        assertEquals(listOf(ReleaseKind.SINGLE), sections(release("One Song", "single")).map { it.kind })
        assertEquals(emptyList(), sections())
    }

    @Test fun everySectionFollowsItsOwnSort() {
        val sections = releaseSections(
            ArtistReleases(listOf(release("Beta Album", "album", 2001), release("Alpha Album", "album", 2002), release("Beta EP", "ep", 2001), release("Alpha EP", "ep", 2002))),
        ) { if (it == SortSection.ARTIST_EPS) SortOrder.OLDEST_FIRST else SortOrder.NAME_A_TO_Z }
        assertEquals(listOf(listOf("Alpha Album", "Beta Album"), listOf("Beta EP", "Alpha EP")), sections.map { s -> s.items.map { it.name } })
        assertEquals(listOf(SortOrder.NAME_A_TO_Z, SortOrder.OLDEST_FIRST), sections.map { it.sort.order })
    }

    private fun tidal(name: String, year: Int?, popularity: Int?, type: String = "album", released: String? = null) =
        release(name, type, year, "tidal--x", "td $name", popularity = popularity, released = released)

    private fun names(section: ReleaseSection) = section.items.map { it.name }

    @Test fun mostPopularOrdersEveryReleaseByWhatTheServiceSays() {
        val releases = listOf(tidal("Third", 2024, 20), tidal("Last", 2023, 3), tidal("First", 1999, 71), tidal("Second", 2010, 44))
        val section = releaseSections(ArtistReleases(emptyList(), mapOf("tidal--x" to releases))) { SortOrder.MOST_POPULAR }.single()
        assertEquals(listOf("First", "Second", "Third", "Last"), names(section))
        assertEquals(SortChoice(SortSection.ARTIST_ALBUMS, SortOrder.MOST_POPULAR), section.sort)
    }

    @Test fun aReleaseWithoutAPopularityIsLastTheNewestFirst() {
        val unknown = listOf(release("Old Unknown", "album", 2001), release("New Unknown", "album", 2020))
        val listed = listOf(tidal("Least", 1990, 0), tidal("Most", 1980, 9))
        val section = releaseSections(ArtistReleases(unknown, mapOf("tidal--x" to listed))) { SortOrder.MOST_POPULAR }.single()
        assertEquals(listOf("Most", "Least", "New Unknown", "Old Unknown"), names(section))
    }

    @Test fun aLibraryAlbumHasThePopularityAndTheDateOfItsCopyAtTheService() {
        val library = listOf(release("Hit", "album", 2020, mappings = listOf(mapping("tidal--x", "td Hit"))), release("Miss", "album", 2020))
        val copies = listOf(tidal("Hit", 2020, 80, released = "2020-02-01T00:00:00"), tidal("Miss", 2020, 5, released = "2020-11-20T00:00:00"))
        val releases = ArtistReleases(library, mapOf("tidal--x" to copies))
        listOf(null, librarySource).forEach { source ->
            assertEquals(listOf("Hit", "Miss"), names(releaseSections(releases, source) { SortOrder.MOST_POPULAR }.single()))
            assertEquals(listOf("Miss", "Hit"), names(releaseSections(releases, source).single()))
        }
        assertEquals(listOf("library", "library"), releaseSections(releases).single().items.map { it.provider })
    }

    /* Tidal's is out of 100 and Deezer's a count of fans. */
    @Test fun popularitiesOfTwoServicesAreNeverCompared() {
        val deezer = listOf(release("A", "album", 2001, "deezer--x", "dz1", popularity = 90_000))
        val listed = listOf(tidal("A", 2001, 10), tidal("B", 2002, 60), tidal("C", 2003, 30))
        val section = releaseSections(ArtistReleases(emptyList(), mapOf("deezer--x" to deezer, "tidal--x" to listed))) { SortOrder.MOST_POPULAR }.single()
        assertEquals(listOf("B", "C", "A"), names(section))
    }

    @Test fun mostPopularIsNotOfferedWhereTooFewReleasesHaveAPopularityOrAllHaveTheSame() {
        val few = listOf(tidal("Rated", 1999, 50), tidal("Rated Too", 2000, 60), tidal("No", 2001, null), tidal("Nor This", 2002, null), tidal("Nor That", 2003, null))
        val same = listOf(tidal("Old", 1999, 7), tidal("New", 2024, 7))
        listOf(few, same, few.takeLast(3), few.take(1)).forEach { listed ->
            val section = releaseSections(ArtistReleases(emptyList(), mapOf("tidal--x" to listed))) { SortOrder.MOST_POPULAR }.single()
            assertEquals(SortChoice(SortSection.ARTIST_ALBUMS, SortOrder.NEWEST_FIRST, SortSection.ARTIST_ALBUMS.options - SortOrder.MOST_POPULAR), section.sort)
            assertEquals(listed.sortedByDescending { it.year }, section.items)
        }
    }

    @Test fun eachSectionOffersMostPopularByItsOwnReleases() {
        val listed = listOf(tidal("Hit", 1999, 70), tidal("New", 2024, 20), tidal("Song", 2020, null, "single"), tidal("Another", 2021, null, "single"))
        val (albums, singles) = releaseSections(ArtistReleases(emptyList(), mapOf("tidal--x" to listed))) { SortOrder.MOST_POPULAR }
        assertEquals(listOf("Hit", "New"), names(albums))
        assertEquals(SortOrder.NEWEST_FIRST, singles.sort.order)
    }

    @Test fun releasesOfOneYearFollowTheirDates() {
        val listed = listOf(
            tidal("March", 2025, null, released = "2025-03-14T00:00:00"),
            tidal("A Year Only", 2025, null),
            tidal("October", 2025, null, released = "2025-10-02T00:00:00+00:00"),
            tidal("Undated", null, null),
            tidal("Earlier", 2024, null, released = "2024-12-31T00:00:00"),
        )
        fun sorted(order: SortOrder) = names(releaseSections(ArtistReleases(emptyList(), mapOf("tidal--x" to listed))) { order }.single())
        assertEquals(listOf("October", "March", "A Year Only", "Earlier", "Undated"), sorted(SortOrder.NEWEST_FIRST))
        assertEquals(listOf("Earlier", "A Year Only", "March", "October", "Undated"), sorted(SortOrder.OLDEST_FIRST))
    }

    @Test fun popularityDecidesHoweverTheNamesReadAndTiesHaveOneOrder() {
        val singles = listOf(
            tidal("Tram One", 2019, 40, "single"),
            tidal("Unrated New", 2024, null, "single"),
            tidal("Tram Two", 2021, 12, "single"),
            tidal("Tram Three", 2018, 55, "single"),
            tidal("Tram Four", 2020, 12, "single"),
            tidal("Tram Five", 2020, 12, "single"),
            tidal("Unrated Old", 2001, null, "single"),
        )
        listOf(singles, singles.reversed(), singles.sortedBy { it.name }).forEach { listed ->
            val section = releaseSections(ArtistReleases(emptyList(), mapOf("tidal--x" to listed))) { SortOrder.MOST_POPULAR }.single()
            assertEquals(listOf("Tram Three", "Tram One", "Tram Two", "Tram Five", "Tram Four", "Unrated New", "Unrated Old"), names(section))
        }
    }

    @Test fun releasesWithoutAnyDateFollowTheirYearsInOneOrder() {
        val listed = listOf(release("Beta", "album", 2010), release("Undated", "album", null), release("Late", "album", 2021), release("Alpha", "album", 2010), release("Early", "album", 1987))
        listOf(listed, listed.reversed()).forEach { albums ->
            fun sorted(order: SortOrder) = names(sections(*albums.toTypedArray()) { order }.single())
            assertEquals(listOf("Late", "Alpha", "Beta", "Early", "Undated"), sorted(SortOrder.NEWEST_FIRST))
            assertEquals(listOf("Early", "Alpha", "Beta", "Late", "Undated"), sorted(SortOrder.OLDEST_FIRST))
        }
    }

    @Test fun releasesThatTieInEverythingStayAsTheyAreListed() {
        val twins = (1..4).map { release("Twin", "single", 2020, itemId = "twin $it") }
        SortSection.ARTIST_SINGLES.options.forEach { order -> assertEquals(twins, sections(*twins.toTypedArray()) { order }.single().items) }
    }

    @Test fun mostPopularStaysWhileTheLibraryChanges() {
        val library = listOf(release("Hit", "album", 2001, mappings = listOf(mapping("tidal--x", "td Hit"))))
        val releases = ArtistReleases(library, mapOf("tidal--x" to listOf(tidal("Hit", 2001, 80), tidal("Miss", 2020, 5), tidal("Middle", 2010, 30))))
        fun shown(after: ArtistReleases) = releaseSections(after) { SortOrder.MOST_POPULAR }.single().items
        val liked = shown(releases.after(LibraryChange.Updated(library.single().copy(favorite = true))))
        assertEquals(listOf("Hit", "Middle", "Miss"), liked.map { it.name })
        assertEquals(true, liked.first().favorite)
        val removed = shown(releases.after(LibraryChange.Removed(library.single())))
        assertEquals(listOf("tidal--x" to "Hit", "tidal--x" to "Middle", "tidal--x" to "Miss"), removed.map { it.provider to it.name })
    }

    @Test fun aProviderAlbumAlreadyInTheLibraryIsShownOnceAsTheLibraryItem() {
        val owned = release("Weather for Two", "album", mappings = listOf(mapping("filesystem--x", "7"), mapping("spotify--x", "sp7")))
        val providerCopy = release("Weather for Two", "album", provider = "spotify--x", itemId = "sp7")
        val notOwned = release("Lantern Weather", "album", 2025, provider = "spotify--x", itemId = "sp9")
        assertEquals(listOf(owned, notOwned), mergeArtistAlbums(listOf(owned), listOf(listOf(providerCopy, notOwned))))
    }

    @Test fun theSameAlbumFromTwoProvidersIsShownOnce() {
        val fromSpotify = release("Lantern Weather", "album", 2025, provider = "spotify--x", itemId = "sp9")
        val fromTidal = release("lantern weather", "album", 2025, provider = "tidal--x", itemId = "td9")
        assertEquals(listOf(fromSpotify), mergeArtistAlbums(emptyList(), listOf(listOf(fromSpotify), listOf(fromTidal))))
    }

    @Test fun anotherVersionOrAnotherYearIsAnotherAlbum() {
        val original = release("Lantern Weather", "album", 2025, provider = "spotify--x", itemId = "sp9")
        val live = release("Lantern Weather", "album", 2025, provider = "spotify--x", itemId = "sp10", version = "Live")
        val reissue = release("Lantern Weather", "album", 2030, provider = "tidal--x", itemId = "td11")
        val undated = release("Lantern Weather", "album", null, provider = "tidal--x", itemId = "td12")
        assertEquals(listOf(original, live, reissue), mergeArtistAlbums(emptyList(), listOf(listOf(original, live), listOf(reissue, undated))))
    }

    @Test fun aSingleSharingItsAlbumsTitleAndYearIsShownBesideIt() {
        val album = release("Weather for Two", "album", 2021)
        val single = release("Weather for Two", "single", 2021, provider = "spotify--x", itemId = "sp1")
        val merged = mergeArtistAlbums(listOf(album), listOf(listOf(single)))
        assertEquals(listOf(album, single), merged)
        assertEquals(
            listOf(ReleaseKind.ALBUM to listOf("library"), ReleaseKind.SINGLE to listOf("spotify--x")),
            sections(*merged.toTypedArray()).map { s -> s.kind to s.items.map { it.provider } },
        )
    }

    @Test fun namesMatchIgnoringCasePunctuationAndAccentsAsTheServerDoes() {
        val plain = release("Album", "album", 2021, provider = "spotify--x", itemId = "sp1")
        val excited = release("album!", "album", 2021, provider = "tidal--x", itemId = "td1")
        val cafe = release("Café Nights", "album", 2021, provider = "spotify--x", itemId = "sp2")
        val plainCafe = release("Cafe Nights", "album", 2021, provider = "tidal--x", itemId = "td2")
        val suffixed = release("Cafe Nights - EP", "ep", 2021, provider = "tidal--x", itemId = "td3")
        assertEquals(listOf(plain, cafe, suffixed), mergeArtistAlbums(emptyList(), listOf(listOf(plain, cafe), listOf(excited, plainCafe, suffixed))))
    }

    @Test fun aRetailSuffixDoesNotSeparateTheSameRelease() {
        val ep = release("Folded Maps", "ep", 2020, provider = "spotify--x", itemId = "sp1")
        val suffixed = release("Folded Maps - EP", "ep", 2020, provider = "apple--x", itemId = "ap1")
        assertEquals(listOf(ep), mergeArtistAlbums(emptyList(), listOf(listOf(ep), listOf(suffixed))))
    }

    @Test fun namesMadeOnlyOfSymbolsMatchOnTheirRawSpelling() {
        val bang = release("!!!", "album", 2020, provider = "spotify--x", itemId = "sp1")
        val spacedBang = release("! ! !", "album", 2020, provider = "tidal--x", itemId = "td1")
        val question = release("???", "album", 2020, provider = "tidal--x", itemId = "td2")
        assertEquals(listOf(bang, question), mergeArtistAlbums(emptyList(), listOf(listOf(bang), listOf(spacedBang, question))))
    }

    @Test fun aMathsSymbolAtATitlesEdgeIsPartOfTheName() {
        val plain = release("Title", "album", 2021, provider = "spotify--x", itemId = "sp1")
        val plus = release("Title +", "album", 2021, provider = "spotify--x", itemId = "sp2")
        val tightPlus = release("title+", "album", 2021, provider = "tidal--x", itemId = "td1")
        val divide = release("÷ Title", "album", 2021, provider = "tidal--x", itemId = "td2")
        assertEquals(listOf(plain, plus, divide), mergeArtistAlbums(emptyList(), listOf(listOf(plain, plus), listOf(tightPlus, divide))))
    }

    private fun track(name: String, albumYear: Int?) = MediaItem(
        itemId = name,
        name = name,
        mediaType = MediaType.TRACK,
        album = MediaItem(itemId = "a-$name", name = "Album of $name", mediaType = MediaType.ALBUM, year = albumYear),
    )

    private fun ArtistTracks.namesIn(order: SortOrder) = shown { order }.map { it.name }

    @Test fun topTracksAreShownAsPopularUpToTenInTheServersOrder() {
        val top = (12 downTo 1).map { track("Top $it", 1990 + it) }
        val tracks = artistTracksOf(top, listOf(track("Own", 2020)))
        assertEquals(ArtistTracksKind.POPULAR, tracks.kind)
        SortOrder.entries.forEach { assertEquals(top.take(10).map { track -> track.name }, tracks.namesIn(it)) }
    }

    @Test fun withoutTopTracksTheArtistsOwnTracksShowTheFirstTenOfThemAll() {
        val own = listOf(track("Ancient", 1990), track("Undated", null)) + (10..20).map { track("New $it", 2000 + it) }
        val tracks = artistTracksOf(emptyList(), own)
        assertEquals(ArtistTracksKind.ARTIST, tracks.kind)
        assertEquals((20 downTo 11).map { "New $it" }, tracks.namesIn(SortOrder.NEWEST_FIRST))
        assertEquals(listOf("Ancient") + (10..18).map { "New $it" }, tracks.namesIn(SortOrder.NAME_A_TO_Z))
        assertEquals(listOf("Ancient", "Undated"), artistTracksOf(emptyList(), own.take(2)).namesIn(SortOrder.NEWEST_FIRST))
    }

    @Test fun onlyAReleaseFromAProviderNamesItsSource() {
        val providers = ProviderNames(
            mapOf("spotify--x" to "Spotify"),
            emptyMap(),
            domains = mapOf("spotify--x" to "spotify"),
            iconVariants = mapOf("spotify" to setOf(ProviderIconVariant.DEFAULT)),
        )
        assertEquals(
            ProviderSource("Spotify", ProviderIconRef("", "spotify", ProviderIconVariant.DEFAULT)),
            releaseSourceOf(MediaItem(itemId = "r", provider = "spotify--x", mediaType = MediaType.ALBUM), providers),
        )
        assertNull(releaseSourceOf(MediaItem(itemId = "r", provider = "library", mediaType = MediaType.ALBUM), providers))
    }

    private val twoAccounts = ProviderNames(
        byInstance = mapOf("files--x" to "Files", "tidal--1" to "Tidal", "tidal--2" to "Tidal [Guest]", "qobuz--x" to "Qobuz"),
        byDomain = emptyMap(),
        nonStreaming = setOf("files--x"),
        domains = mapOf("files--x" to "filesystem_local", "tidal--1" to "tidal", "tidal--2" to "tidal", "qobuz--x" to "qobuz"),
    )

    private fun albumOf(provider: String, name: String) =
        MediaItem(itemId = name, provider = provider, name = name, uri = "$provider://album/$name", mediaType = MediaType.ALBUM, albumType = "album")

    @Test fun releasesCanBeNarrowedToEachSourceThatHasAny() {
        val releases = ArtistReleases(
            library = listOf(albumOf("library", "One"), albumOf("library", "Two")),
            byProvider = mapOf(
                "tidal--2" to listOf(albumOf("tidal--2", "Two"), albumOf("tidal--2", "Four")),
                "tidal--1" to listOf(albumOf("tidal--1", "Two")),
                "files--x" to listOf(albumOf("files--x", "One")),
                "qobuz--x" to emptyList(),
            ),
        )
        val sources = releases.sources(twoAccounts)
        assertEquals(listOf("library", "files--x", "tidal"), sources.map { it.key })
        assertEquals("Tidal", sources.last().provider?.name)
        assertEquals(listOf("One", "Two", "Four"), releases.from(null).map { it.name })
        assertEquals(releases.library, releases.from(sources.first()))
        assertEquals(setOf("Two", "Four"), releases.from(sources.last()).map { it.name }.toSet())
        assertEquals(2, releases.from(sources.last()).size)
    }

    @Test fun aSourceThatIsNotOfferedShowsAll() {
        val sources = ArtistReleases(listOf(albumOf("library", "One")), mapOf("qobuz--x" to listOf(albumOf("qobuz--x", "One")))).sources(twoAccounts)
        assertEquals("qobuz", sourceChoiceOf(sources, "qobuz").current?.key)
        assertEquals(SourceChoice(sources, null), sourceChoiceOf(sources, "tidal"))
        assertEquals(SourceChoice(), sourceChoiceOf(sources.take(1), "library"))
    }
}
