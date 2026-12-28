package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.AudioFixtures
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.audio.listedQualityOf
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ItemQualitiesTest {
    private val server = FakeMaServer(FakeMaServer.HELLO_2_11_1)
    private val asked = mutableListOf<String>()
    private val names = MutableStateFlow(ProviderNames(mapOf("files--x" to "My Music"), emptyMap()))
    private val hiRes = tracks(AudioFixtures.format("flac", 96000, 24))
    private var reply: Reply = hiRes

    private fun tracks(format: String): Reply = Reply.Ok(
        maJson.parseToJsonElement(
            """[{"item_id":"1","provider":"library","name":"One","uri":"library://track/1","media_type":"track","provider_mappings":[""" +
                """{"item_id":"1","provider_domain":"files","provider_instance":"files--x","available":true,"audio_format":$format}]}]""",
        ),
    )

    private fun album(id: String, format: AudioFormat = AudioFormat("?", 44100, 16)) = MediaItem(
        itemId = id,
        provider = "library",
        uri = "library://album/$id",
        mediaType = MediaType.ALBUM,
        providerMappings = listOf(ProviderMapping(id, "files", "files--x", true, true, format)),
    )

    private suspend fun TestScope.qualities(): ItemQualities {
        server.on("music/albums/album_tracks") { args ->
            asked += args!!.getValue("item_id").jsonPrimitive.content
            assertEquals(JsonPrimitive(0), args["limit"])
            reply
        }
        val signedIn = signedIn(server)
        runCurrent()
        return ItemQualities(LibraryRepository(signedIn.client, StandardTestDispatcher(testScheduler)), signedIn.session, names)
    }

    @Test fun aRestedFocusAsksOnceAndComingBackAsksNothing() = runTest {
        val qualities = qualities()
        val found = async { qualities.of(album("1")) }
        advanceTimeBy(LOOKUP_REST)
        assertEquals(emptyList(), asked.toList())
        assertEquals(QualityTier.HI_RES, found.await()?.tier)
        assertEquals("My Music", found.await()?.source?.name)
        val before = testScheduler.currentTime
        assertEquals(found.await(), qualities.of(album("1")))
        assertEquals(before, testScheduler.currentTime)
        assertEquals(listOf("1"), asked.toList())
    }

    @Test fun movingOnBeforeTheRestAsksNothing() = runTest {
        val qualities = qualities()
        (1..5).forEach { id ->
            val focus = launch { qualities.of(album("$id")) }
            advanceTimeBy(LOOKUP_REST / 2)
            focus.cancel()
        }
        advanceTimeBy(LOOKUP_REST * 2)
        assertEquals(emptyList(), asked.toList())
    }

    @Test fun aFailedOrEmptyLookupIsNotRepeated() = runTest {
        val qualities = qualities()
        reply = Reply.Fail(999, "boom")
        repeat(3) { assertNull(qualities.of(album("1"))) }
        reply = tracks(AudioFixtures.format("?", 44100, 16))
        repeat(3) { assertNull(qualities.of(album("2"))) }
        assertEquals(listOf("1", "2"), asked.toList())
    }

    @Test fun nothingIsAskedForAnAlbumWithAFormatOrForAnythingElse() = runTest {
        val qualities = qualities()
        assertEquals(QualityTier.LOSSLESS, qualities.of(album("1", AudioFormat("flac", 44100, 16)))?.tier)
        assertNull(qualities.of(album("2").copy(mediaType = MediaType.ARTIST)))
        assertEquals(0, asked.size)
    }

    private fun twoSourceAlbum(id: String, localFormat: AudioFormat) = album(id, localFormat).let {
        it.copy(providerMappings = it.providerMappings + ProviderMapping("s$id", "spotify", "spotify--s", true, true, AudioFormat("flac", 44100, 16)))
    }

    @Test fun anAlbumThatDoesNotListEverySourceIsLookedUp() = runTest {
        val qualities = qualities()
        val album = twoSourceAlbum("1", AudioFormat("?", 44100, 16))
        assertEquals(QualityTier.LOSSLESS, listedQualityOf(album, names.value)?.tier)
        val found = qualities.of(album)
        assertEquals(QualityTier.HI_RES to "My Music", found?.tier to found?.source?.name)
        reply = Reply.Fail(999, "boom")
        val failed = twoSourceAlbum("2", AudioFormat("?", 44100, 16))
        assertEquals(listedQualityOf(failed, names.value), qualities.of(failed))
        assertEquals(listOf("1", "2"), asked.toList())
    }

    @Test fun nothingIsAskedForAnAlbumThatListsEverySource() = runTest {
        assertEquals(QualityTier.HI_RES, qualities().of(twoSourceAlbum("1", AudioFormat("flac", 96000, 24)))?.tier)
        assertEquals(0, asked.size)
    }

    private val onSpotify = ProviderMapping("s1", "spotify", "spotify--s", true, false, AudioFormat("flac", 44100, 16))

    private fun spotifyTrack(id: String) = MediaItem(
        itemId = id,
        provider = "spotify--s",
        uri = "spotify--s://track/$id",
        mediaType = MediaType.TRACK,
        providerMappings = listOf(onSpotify),
    )

    private fun libraryItemIs(found: Reply) = server.on("music/get_library_item") { args ->
        asked += args!!.getValue("item_id").jsonPrimitive.content
        assertEquals("track" to "spotify--s", args.getValue("media_type").jsonPrimitive.content to args.getValue("provider_instance_id_or_domain").jsonPrimitive.content)
        found
    }

    private fun libraryTrack(localFormat: String): Reply = Reply.Ok(
        maJson.parseToJsonElement(
            """{"item_id":"1","provider":"library","name":"One","uri":"library://track/1","media_type":"track","provider_mappings":[""" +
                """{"item_id":"s1","provider_domain":"spotify","provider_instance":"spotify--s","available":true,"in_library":true,"audio_format":${AudioFixtures.format("flac", 44100, 16)}},""" +
                """{"item_id":"1","provider_domain":"files","provider_instance":"files--x","available":true,"in_library":true,"audio_format":$localFormat}]}""",
        ),
    )

    @Test fun aServicesTrackShowsTheBetterSourceOfItsLibraryItem() = runTest {
        val qualities = qualities()
        libraryItemIs(libraryTrack(AudioFixtures.format("flac", 88200, 24)))
        assertEquals(QualityTier.LOSSLESS, listedQualityOf(spotifyTrack("s1"), names.value)?.tier)
        repeat(2) {
            val found = qualities.of(spotifyTrack("s1"))
            assertEquals(QualityTier.HI_RES to "My Music", found?.tier to found?.source?.name)
            assertEquals(88200, found?.format?.sampleRate)
        }
        assertEquals(listOf("s1"), asked.toList())
    }

    @Test fun aServicesTrackKeepsItsListedQualityWhenTheLibraryHasNoBetter() = runTest {
        val qualities = qualities()
        val listed = listedQualityOf(spotifyTrack("s1"), names.value)
        val replies = listOf(libraryTrack(AudioFixtures.format("mp3", 44100, 16)), Reply.Ok(null), Reply.Fail(999, "boom"))
        replies.forEachIndexed { i, found ->
            libraryItemIs(found)
            repeat(2) { assertEquals(listed, qualities.of(spotifyTrack("s$i"))) }
        }
        assertEquals(listOf("s0", "s1", "s2"), asked.toList())
    }

    @Test fun nothingIsAskedForALibraryTrack() = runTest {
        val qualities = qualities()
        libraryItemIs(Reply.Ok(null))
        val track = spotifyTrack("1").copy(provider = "library", uri = "library://track/1")
        assertEquals(listedQualityOf(track, names.value), qualities.of(track))
        assertEquals(0, asked.size)
    }

    @Test fun holdingADirectionThroughALongListAsksOnlyWhereFocusRests() = runTest {
        val qualities = qualities()
        libraryItemIs(Reply.Ok(null))
        (1..200).forEach { id ->
            val focus = launch { qualities.of(spotifyTrack("$id")) }
            advanceTimeBy(LOOKUP_REST / 4)
            focus.cancel()
        }
        assertEquals(0, asked.size)
        qualities.of(spotifyTrack("201"))
        assertEquals(listOf("201"), asked.toList())
    }

    private fun many(count: Int) = List(count) { spotifyTrack("$it") }

    private fun TestScope.follow(qualities: ItemQualities, items: List<MediaItem?>, inView: Flow<IntRange>) =
        backgroundScope.launch { qualities.follow(items, inView) }

    @Test fun placesNearTheViewLeadTheWayTheListMoves() {
        assertEquals((0..4).toList(), placesNear(IntRange.EMPTY, IntRange.EMPTY))
        assertEquals((3..12).toList(), placesNear(3..7, IntRange.EMPTY))
        assertEquals((4..13).toList(), placesNear(4..8, before = 3..7))
        assertEquals(listOf(3, 4, 5, 6, 7, 2, 1, 0, -1, -2), placesNear(3..7, before = 4..8))
        assertEquals(emptyList(), placesNear(IntRange.EMPTY, before = 3..7))
    }

    @Test fun tracksInViewAreLookedUpBeforeFocusAndThenAnswerAtOnce() = runTest {
        val qualities = qualities()
        libraryItemIs(libraryTrack(AudioFixtures.format("flac", 88200, 24)))
        follow(qualities, many(50), flowOf(0..3))
        advanceTimeBy(VIEW_REST * 2)
        assertEquals((0..3 + LOOK_AHEAD).map { "$it" }, asked.toList())
        assertEquals(QualityTier.HI_RES, qualities.known(spotifyTrack("2"))?.tier)
        val before = testScheduler.currentTime
        assertEquals("My Music", qualities.of(spotifyTrack("2"))?.source?.name)
        assertEquals(before, testScheduler.currentTime)
        assertNull(qualities.known(spotifyTrack("40")))
        assertEquals(4 + LOOK_AHEAD, asked.size)
    }

    @Test fun libraryTracksAlbumsAndKnownTracksInViewAreNotAskedFor() = runTest {
        val qualities = qualities()
        libraryItemIs(Reply.Ok(null))
        qualities.of(spotifyTrack("known"))
        val inLibrary = spotifyTrack("1").copy(provider = "library", uri = "library://track/1")
        follow(qualities, listOf(inLibrary, album("2"), null, spotifyTrack("known"), spotifyTrack("3"), spotifyTrack("3")), flowOf(0..5))
        advanceTimeBy(VIEW_REST * 2)
        assertEquals(listOf("known", "3"), asked.toList())
    }

    @Test fun onlyAFewLookupsRunAtOnceAndLeavingTheViewGivesThemUp() = runTest {
        val qualities = qualities()
        libraryItemIs(Reply.Silent)
        val inView = MutableStateFlow(0..9)
        follow(qualities, many(100), inView)
        advanceTimeBy(VIEW_REST * 2)
        assertEquals(listOf("0", "1"), asked.toList())
        inView.value = 1..10
        advanceTimeBy(VIEW_REST * 2)
        assertEquals(listOf("0", "1", "2"), asked.toList())
        inView.value = 50..59
        advanceTimeBy(VIEW_REST * 2)
        assertEquals(listOf("0", "1", "2", "50", "51"), asked.toList())
        inView.value = IntRange.EMPTY
        advanceTimeBy(VIEW_REST * 2)
        assertEquals(5, asked.size)
    }

    @Test fun focusWaitsForALookupAlreadyRunningAndAsksItselfWhenThatIsGivenUp() = runTest {
        val qualities = qualities()
        libraryItemIs(Reply.Silent)
        val following = follow(qualities, many(1), flowOf(0..0))
        advanceTimeBy(VIEW_REST * 2)
        val focused = async { qualities.of(spotifyTrack("0")) }
        advanceTimeBy(LOOKUP_REST * 2)
        assertEquals(listOf("0"), asked.toList())
        libraryItemIs(libraryTrack(AudioFixtures.format("flac", 88200, 24)))
        following.cancel()
        assertEquals(QualityTier.HI_RES, focused.await()?.tier)
        assertEquals(listOf("0", "0"), asked.toList())
    }

    @Test fun aFlingOverALongListAsksOnlyWhereItStops() = runTest {
        val qualities = qualities()
        libraryItemIs(Reply.Ok(null))
        val inView = MutableStateFlow(0..7)
        follow(qualities, many(500), inView)
        (1..492).forEach { first ->
            inView.value = first..first + 7
            advanceTimeBy(VIEW_REST / 4)
        }
        assertEquals(0, asked.size)
        advanceTimeBy(VIEW_REST * 2)
        assertEquals((492..499).map { "$it" }, asked.toList())
    }

    @Test fun aLookupCutOffByALostConnectionIsNotRemembered() = runTest {
        val qualities = qualities()
        libraryItemIs(Reply.Silent)
        follow(qualities, many(1), flowOf(0..0))
        advanceTimeBy(VIEW_REST * 2)
        server.drop()
        libraryItemIs(libraryTrack(AudioFixtures.format("flac", 88200, 24)))
        advanceTimeBy(60_000)
        runCurrent()
        assertNull(qualities.known(spotifyTrack("0")))
        assertEquals(QualityTier.HI_RES, qualities.of(spotifyTrack("0"))?.tier)
    }

    @Test fun withoutAConnectionNothingIsAskedOrRemembered() = runTest {
        val qualities = qualities()
        server.refuse = true
        server.drop()
        runCurrent()
        assertNull(qualities.of(album("1")))
        assertEquals(0, asked.size)
        server.refuse = false
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(QualityTier.HI_RES, qualities.of(album("1"))?.tier)
    }

    @Test fun waitsForTheNamesOfTheSources() = runTest {
        val loaded = names.value
        names.value = ProviderNames.NONE
        val qualities = qualities()
        val found = async { qualities.of(album("1")) }
        advanceTimeBy(LOOKUP_REST * 2)
        assertEquals(0, asked.size)
        names.value = loaded
        assertEquals("My Music", found.await()?.source?.name)
    }

    @Test fun onlyTheMostRecentAlbumsAreKept() = runTest {
        val qualities = qualities()
        (1..KEPT_ITEMS).forEach { qualities.of(album("$it")) }
        qualities.of(album("1"))
        qualities.of(album("${KEPT_ITEMS + 1}"))
        qualities.of(album("1"))
        assertEquals(KEPT_ITEMS + 1, asked.size)
        qualities.of(album("2"))
        assertEquals(KEPT_ITEMS + 2, asked.size)
    }
}
