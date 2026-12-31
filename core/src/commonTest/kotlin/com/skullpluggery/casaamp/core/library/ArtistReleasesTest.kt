package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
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
)

private fun mapping(instance: String, itemId: String) = ProviderMapping(itemId = itemId, providerInstance = instance)

class ArtistReleasesTest {
    @Test fun albumsEpsAndSinglesAreSeparated() {
        val sections = releaseSections(
            listOf(release("Long Player", "album"), release("Short Player", "ep"), release("One Song", "single"), release("Second Song", "single", 2021)),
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
        assertEquals(listOf(ReleaseKind.SINGLE), releaseSections(listOf(release("One Song", "single"))).map { it.kind })
        assertEquals(emptyList(), releaseSections(emptyList()))
    }

    @Test fun everySectionFollowsItsOwnSort() {
        val sections = releaseSections(
            listOf(release("Beta Album", "album", 2001), release("Alpha Album", "album", 2002), release("Beta EP", "ep", 2001), release("Alpha EP", "ep", 2002)),
        ) { if (it == SortSection.ARTIST_EPS) SortOrder.OLDEST_FIRST else SortOrder.NAME_A_TO_Z }
        assertEquals(listOf(listOf("Alpha Album", "Beta Album"), listOf("Beta EP", "Alpha EP")), sections.map { s -> s.items.map { it.name } })
        assertEquals(listOf(SortOrder.NAME_A_TO_Z, SortOrder.OLDEST_FIRST), sections.map { it.sort.order })
    }

    private fun trackOn(album: MediaItem) = MediaItem(itemId = "on ${album.name}", name = "Song", mediaType = MediaType.TRACK, album = album)

    @Test fun mostPopularPutsReleasesWithMoreTopTracksFirstThenTheNewest() {
        val releases = listOf(release("Newest", "album", 2024), release("Newer", "album", 2020), release("One Hit", "album", 2010), release("Two Hits", "album", 1999))
        val popular = listOf(releases[3], releases[2], releases[3]).map { trackOn(it.copy(albumType = null)) }
        val section = releaseSections(releases, popular) { SortOrder.MOST_POPULAR }.single()
        assertEquals(listOf("Two Hits", "One Hit", "Newest", "Newer"), section.items.map { it.name })
        assertEquals(SortSection.ARTIST_ALBUMS.options, section.sort.options)
    }

    @Test fun mostPopularIsNotOfferedWithoutATopTrackOnAnyRelease() {
        val releases = listOf(release("Old", "album", 1999), release("New", "album", 2024))
        val elsewhere = trackOn(release("Somebody Else's Compilation", null, 2001))
        listOf(emptyList(), listOf(elsewhere)).forEach { popular ->
            val section = releaseSections(releases, popular) { SortOrder.MOST_POPULAR }.single()
            assertEquals(SortChoice(SortSection.ARTIST_ALBUMS, SortOrder.NEWEST_FIRST, SortSection.ARTIST_ALBUMS.options - SortOrder.MOST_POPULAR), section.sort)
            assertEquals(listOf("New", "Old"), section.items.map { it.name })
        }
    }

    @Test fun aTopTrackCountsForTheReleaseItNamesNotForItsNamesake() {
        val album = release("Weather for Two", "album", 2021, mappings = listOf(mapping("spotify--x", "sp7")))
        val single = release("Weather for Two", "single", 2021, provider = "spotify--x", itemId = "sp1")
        val other = release("Later Single", "single", 2024)
        val fromAlbum = trackOn(release("Weather for Two", null, 2021, provider = "spotify--x", itemId = "sp7"))
        val sections = releaseSections(listOf(album, single, other), listOf(fromAlbum)) { SortOrder.MOST_POPULAR }
        assertEquals(listOf(other, single), sections.last().items)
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
            releaseSections(merged).map { s -> s.kind to s.items.map { it.provider } },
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

    @Test fun topTracksAreShownAsPopularUpToTen() {
        val top = (1..12).map { track("Top $it", 2000) }
        val tracks = artistTracksOf(top, listOf(track("Own", 2020)))
        assertEquals(ArtistTracksKind.POPULAR, tracks.kind)
        assertEquals(top.take(10), tracks.tracks)
    }

    @Test fun withoutTopTracksTheArtistsOwnTracksShowNewestFirstUpToTen() {
        val own = listOf(track("Old", 1990), track("Undated", null)) + (1..10).map { track("New $it", 2010 + it) }
        val tracks = artistTracksOf(emptyList(), own)
        assertEquals(ArtistTracksKind.ARTIST, tracks.kind)
        assertEquals((10 downTo 1).map { "New $it" }, tracks.tracks.map { it.name })
        assertEquals(listOf("Old", "Undated"), artistTracksOf(emptyList(), own.take(2)).tracks.map { it.name })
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
