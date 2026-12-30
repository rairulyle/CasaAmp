package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.AudioFixtures
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.OutputDevice
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.PlayingPath
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.audio.audioPathOf
import com.skullpluggery.casaamp.core.audio.listedQualityOf
import com.skullpluggery.casaamp.core.model.AudioFidelity
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioProcessing
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.OutputDetails
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
    private val names = MutableStateFlow(ProviderNames(mapOf("files--x" to "My Music", "spotify--s" to "Spotify"), emptyMap()))
    private val hiRes = tracks(AudioFixtures.format("flac", 96000, 24))
    private var reply: Reply = hiRes
    private val playing = MutableStateFlow<PlayingPath?>(null)
    private val queue = MutableStateFlow<List<QueueItem>>(emptyList())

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
        return ItemQualities(LibraryRepository(signedIn.client, StandardTestDispatcher(testScheduler)), signedIn.session, names, playing, queue, backgroundScope)
    }

    @Test fun aRestedFocusAsksOnceAndComingBackAsksNothing() = runTest {
        val qualities = qualities()
        val found = async { qualities.predict(album("1")) }
        advanceTimeBy(LOOKUP_REST)
        assertEquals(emptyList(), asked.toList())
        assertEquals(QualityTier.HI_RES, found.await()?.tier)
        assertEquals("My Music", found.await()?.source?.name)
        val before = testScheduler.currentTime
        assertEquals(found.await(), qualities.predict(album("1")))
        assertEquals(before, testScheduler.currentTime)
        assertEquals(listOf("1"), asked.toList())
    }

    @Test fun movingOnBeforeTheRestAsksNothing() = runTest {
        val qualities = qualities()
        (1..5).forEach { id ->
            val focus = launch { qualities.predict(album("$id")) }
            advanceTimeBy(LOOKUP_REST / 2)
            focus.cancel()
        }
        advanceTimeBy(LOOKUP_REST * 2)
        assertEquals(emptyList(), asked.toList())
    }

    @Test fun aFailedOrEmptyLookupIsNotRepeated() = runTest {
        val qualities = qualities()
        reply = Reply.Fail(999, "boom")
        repeat(3) { assertNull(qualities.predict(album("1"))) }
        reply = tracks(AudioFixtures.format("?", 44100, 16))
        repeat(3) { assertNull(qualities.predict(album("2"))) }
        assertEquals(listOf("1", "2"), asked.toList())
    }

    @Test fun nothingIsAskedForAnAlbumWithAFormatOrForAnythingElse() = runTest {
        val qualities = qualities()
        assertEquals(QualityTier.LOSSLESS, qualities.predict(album("1", AudioFormat("flac", 44100, 16)))?.tier)
        assertNull(qualities.predict(album("2").copy(mediaType = MediaType.ARTIST)))
        assertEquals(0, asked.size)
    }

    private fun twoSourceAlbum(id: String, localFormat: AudioFormat) = album(id, localFormat).let {
        it.copy(providerMappings = it.providerMappings + ProviderMapping("s$id", "spotify", "spotify--s", true, true, AudioFormat("flac", 44100, 16)))
    }

    @Test fun anAlbumThatDoesNotListEverySourceIsLookedUp() = runTest {
        val qualities = qualities()
        val album = twoSourceAlbum("1", AudioFormat("?", 44100, 16))
        assertEquals(QualityTier.LOSSLESS, listedQualityOf(album, names.value)?.tier)
        val found = qualities.predict(album)
        assertEquals(QualityTier.HI_RES to "My Music", found?.tier to found?.source?.name)
        reply = Reply.Fail(999, "boom")
        val failed = twoSourceAlbum("2", AudioFormat("?", 44100, 16))
        assertEquals(listedQualityOf(failed, names.value), qualities.predict(failed))
        assertEquals(listOf("1", "2"), asked.toList())
    }

    @Test fun nothingIsAskedForAnAlbumThatListsEverySource() = runTest {
        assertEquals(QualityTier.HI_RES, qualities().predict(twoSourceAlbum("1", AudioFormat("flac", 96000, 24)))?.tier)
        assertEquals(0, asked.size)
    }

    private val hiResListing = album("3", AudioFormat("flac", 96000, 24))
    private val shortForm = hiResListing.copy(providerMappings = emptyList())
    private val hiResFromFiles = QualityTier.HI_RES to "My Music"

    private fun QualityLine?.told() = this?.let { it.tier to it.source?.name }

    private fun mixedTracks() = Reply.Ok(
        maJson.parseToJsonElement(
            listOf("files" to AudioFixtures.format("flac", 96000, 24), "spotify" to AudioFixtures.format("mp3", 44100, 16)).withIndex().joinToString(",", "[", "]") { (i, source) ->
                val (domain, format) = source
                """{"item_id":"$i","provider":"library","name":"$i","uri":"library://track/$i","media_type":"track","provider_mappings":[""" +
                    """{"item_id":"$i","provider_domain":"$domain","provider_instance":"$domain--${domain.first().let { if (it == 'f') 'x' else 's' }}","available":true,"audio_format":$format}]}"""
            },
        ),
    )

    private fun fullItem(item: MediaItem): Reply = Reply.Ok(maJson.encodeToJsonElement(MediaItem.serializer(), item))

    private fun itemsAre(kind: String, reply: Reply) = server.on("music/$kind/get") { args ->
        asked += "$kind/${args!!.getValue("provider_instance_id_or_domain").jsonPrimitive.content}/${args.getValue("item_id").jsonPrimitive.content}"
        reply
    }

    @Test fun aMixedAlbumsShortFormTellsWhatItsFullListingTellsWhicheverComesFirst() = runTest {
        reply = mixedTracks()
        itemsAre("albums", fullItem(hiResListing))
        listOf(listOf(shortForm, hiResListing), listOf(hiResListing, shortForm)).forEach { order ->
            val qualities = qualities()
            order.forEach { assertEquals(hiResFromFiles, qualities.predict(it).told()) }
            order.forEach { assertEquals(hiResFromFiles, qualities.now(it).told()) }
        }
    }

    @Test fun aFullListingWinsOverAWeakerGuessAndReplacesIt() = runTest {
        reply = Reply.Fail(999, "boom")
        val qualities = qualities()
        val partial = twoSourceAlbum("3", AudioFormat("?", 44100, 16))
        assertEquals(QualityTier.LOSSLESS to "Spotify", qualities.predict(partial).told())
        assertEquals(hiResFromFiles, qualities.now(hiResListing).told())
        qualities.predict(hiResListing)
        assertEquals(listOf(hiResFromFiles, hiResFromFiles), listOf(partial, shortForm).map { qualities.now(it).told() })
    }

    @Test fun aLookupThatEndsAfterAFullListingCameDoesNotReplaceIt() = runTest {
        val qualities = qualities()
        val partial = twoSourceAlbum("3", AudioFormat("?", 44100, 16))
        server.on("music/albums/album_tracks") {
            launch(Dispatchers.Unconfined) { qualities.predict(hiResListing) }
            Reply.Fail(999, "boom")
        }
        assertEquals(hiResFromFiles, qualities.predict(partial).told())
        assertEquals(hiResFromFiles, qualities.now(partial).told())
    }

    @Test fun aShortFormThatGivesNothingIsNotRemembered() = runTest {
        val qualities = qualities()
        itemsAre("albums", Reply.Fail(999, "boom"))
        assertNull(qualities.predict(shortForm))
        assertEquals(listOf("albums/library/3"), asked.toList())
        itemsAre("albums", fullItem(hiResListing))
        assertEquals(hiResFromFiles, qualities.predict(shortForm).told())
    }

    private val atSpotify = MediaItem(
        itemId = "s3",
        provider = "spotify--s",
        uri = "spotify--s://album/s3",
        mediaType = MediaType.ALBUM,
        providerMappings = listOf(ProviderMapping("s3", "spotify", "spotify--s", true, true, AudioFormat("flac", 44100, 16))),
    )

    private fun albumInLibraryIs(found: Reply) = server.on("music/get_library_item") { args ->
        assertEquals("album" to "s3", args!!.getValue("media_type").jsonPrimitive.content to args.getValue("item_id").jsonPrimitive.content)
        asked += "library item"
        found
    }

    @Test fun aServicesAlbumTellsWhatItsLibraryItemTellsInAnyFormAndOrder() = runTest {
        itemsAre("albums", fullItem(hiResListing))
        albumInLibraryIs(fullItem(hiResListing))
        val short = atSpotify.copy(providerMappings = emptyList())
        listOf(listOf(short, atSpotify), listOf(atSpotify, short)).forEach { order ->
            val qualities = qualities()
            order.forEach { assertEquals(hiResFromFiles, qualities.predict(it).told()) }
            order.forEach { assertEquals(hiResFromFiles, qualities.now(it).told()) }
        }
    }

    @Test fun aServicesAlbumKeepsItsListedQualityWhenTheLibraryDoesNotHaveIt() = runTest {
        listOf(Reply.Ok(null), Reply.Fail(999, "boom")).forEach { found ->
            asked.clear()
            val qualities = qualities()
            albumInLibraryIs(found)
            repeat(2) { assertEquals(QualityTier.LOSSLESS to "Spotify", qualities.predict(atSpotify).told()) }
            assertEquals(listOf("library item"), asked.toList())
        }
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
            val found = qualities.predict(spotifyTrack("s1"))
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
            repeat(2) { assertEquals(listed, qualities.predict(spotifyTrack("s$i"))) }
        }
        assertEquals(listOf("s0", "s1", "s2"), asked.toList())
    }

    @Test fun nothingIsAskedForALibraryTrack() = runTest {
        val qualities = qualities()
        libraryItemIs(Reply.Ok(null))
        val track = spotifyTrack("1").copy(provider = "library", uri = "library://track/1")
        assertEquals(listedQualityOf(track, names.value), qualities.predict(track))
        assertEquals(0, asked.size)
    }

    @Test fun aTracksShortFormTellsWhatItsFullListingTellsWhicheverComesFirst() = runTest {
        itemsAre("tracks", fullItem(inLibrary))
        libraryItemIs(fullItem(inLibrary))
        listOf(inLibrary, spotifyTrack("s1")).forEach { full ->
            val short = full.copy(providerMappings = emptyList())
            listOf(listOf(short, full), listOf(full, short)).forEach { order ->
                val qualities = qualities()
                order.forEach { assertEquals(hiResFromFiles, qualities.predict(it).told()) }
                order.forEach { assertEquals(hiResFromFiles, qualities.now(it).told()) }
            }
        }
    }

    @Test fun aPlayedTracksArtistComesWithItsQualityAndWithNoCallMore() = runTest {
        val full = inLibrary.copy(artists = listOf(MediaItem(itemId = "7", name = "The Example Band")))
        itemsAre("tracks", fullItem(full))
        libraryItemIs(fullItem(full))
        val qualities = qualities()
        val played = MediaItem(itemId = full.itemId, provider = full.provider, name = full.name, uri = full.uri, mediaType = MediaType.TRACK)
        assertEquals("", qualities.credited(played).byline)
        qualities.predict(played)
        val calls = asked.size
        assertEquals("The Example Band", qualities.credited(played).byline)
        assertEquals("The Example Band", qualities.credits(played).first().byline)
        assertEquals(calls, asked.size)
        assertEquals("Another", qualities.credited(played.copy(artists = listOf(MediaItem(itemId = "8", name = "Another")))).byline)
    }

    @Test fun aServicesTrackThatIsNotInTheLibraryTellsItsOwnQualityFromItsShortForm() = runTest {
        val qualities = qualities()
        val track = spotifyTrack("s1")
        itemsAre("tracks", fullItem(track))
        libraryItemIs(Reply.Ok(null))
        assertEquals(QualityTier.LOSSLESS to "Spotify", qualities.predict(track.copy(providerMappings = emptyList())).told())
        assertEquals(QualityTier.LOSSLESS to "Spotify", qualities.predict(track).told())
    }

    @Test fun aTrackNoServiceHasIsAskedAboutOnce() = runTest {
        val qualities = qualities()
        server.on("music/get_library_item") { args ->
            asked += args!!.getValue("item_id").jsonPrimitive.content
            Reply.Ok(null)
        }
        val external = spotifyTrack("m1").copy(provider = EXTERNAL, uri = "external://track/m1", providerMappings = emptyList())
        repeat(3) { assertNull(qualities.predict(external)) }
        assertEquals(listOf("m1"), asked.toList())
    }

    @Test fun holdingADirectionThroughALongListAsksOnlyWhereFocusRests() = runTest {
        val qualities = qualities()
        libraryItemIs(Reply.Ok(null))
        (1..200).forEach { id ->
            val focus = launch { qualities.predict(spotifyTrack("$id")) }
            advanceTimeBy(LOOKUP_REST / 4)
            focus.cancel()
        }
        assertEquals(0, asked.size)
        qualities.predict(spotifyTrack("201"))
        assertEquals(listOf("201"), asked.toList())
    }

    private fun many(count: Int) = List(count) { spotifyTrack("$it") }

    private fun TestScope.follow(qualities: ItemQualities, items: List<MediaItem?>, inView: Flow<IntRange>) =
        backgroundScope.launch { qualities.follow(items, inView) }

    @Test fun tracksInViewAreLookedUpBeforeFocusAndThenAnswerAtOnce() = runTest {
        val qualities = qualities()
        libraryItemIs(libraryTrack(AudioFixtures.format("flac", 88200, 24)))
        follow(qualities, many(50), flowOf(0..3))
        advanceTimeBy(VIEW_REST * 2)
        assertEquals((0..3).map { "$it" }, asked.toList())
        assertEquals(QualityTier.HI_RES, qualities.known(spotifyTrack("2"))?.tier)
        val before = testScheduler.currentTime
        assertEquals("My Music", qualities.predict(spotifyTrack("2"))?.source?.name)
        assertEquals(before, testScheduler.currentTime)
        assertNull(qualities.known(spotifyTrack("40")))
        assertEquals(4, asked.size)
    }

    @Test fun whatTheListingTellsAndWhatIsKnownIsNotAskedFor() = runTest {
        val qualities = qualities()
        libraryItemIs(Reply.Ok(null))
        qualities.predict(spotifyTrack("known"))
        val inLibrary = spotifyTrack("1").copy(provider = "library", uri = "library://track/1")
        val listed = album("2", AudioFormat("flac", 96000, 24))
        follow(qualities, listOf(inLibrary, listed, null, spotifyTrack("known"), spotifyTrack("3"), spotifyTrack("3")), flowOf(0..5))
        assertEquals(QualityTier.HI_RES, qualities.badge(listed))
        advanceTimeBy(VIEW_REST * 2)
        assertEquals(listOf("known", "3"), asked.toList())
    }

    @Test fun anAlbumInViewThatListsNoFormatIsAskedForItsTracksOnce() = runTest {
        val qualities = qualities()
        val albums = List(50) { album("$it") }
        val inView = MutableStateFlow(0..5)
        follow(qualities, albums, inView)
        val badges = mutableListOf<QualityTier?>()
        backgroundScope.launch { qualities.badges(albums[2]).collect { badges += it } }
        advanceTimeBy(VIEW_REST * 2)
        assertEquals((0..5).map { "$it" }, asked.toList())
        assertEquals(listOf(null, QualityTier.HI_RES), badges.toList())
        inView.value = 6..11
        advanceTimeBy(VIEW_REST * 2)
        inView.value = 0..5
        advanceTimeBy(VIEW_REST * 2)
        assertEquals((0..11).map { "$it" }, asked.toList())
    }

    @Test fun aRowThatOnlyShowsItsBadgeAsksNothingItself() = runTest {
        val qualities = qualities()
        libraryItemIs(Reply.Ok(null))
        many(100).forEach { row -> backgroundScope.launch { qualities.badges(row).collect {} } }
        advanceTimeBy(LOOKUP_REST * 10)
        assertEquals(0, asked.size)
    }

    @Test fun aLossyItemHasNoBadge() = runTest {
        val qualities = qualities()
        val lossy = album("1", AudioFormat("mp3", 44100, 16, bitRate = 64))
        assertEquals("MP3", qualities.now(lossy)?.format?.codec)
        assertNull(qualities.badge(lossy))
        val lossless = album("2", AudioFormat("flac", 44100, 16))
        assertEquals(QualityTier.LOSSLESS, qualities.badge(lossless))
        assertNull(qualities.badge(lossless.copy(mediaType = MediaType.RADIO)), "its page shows none")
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
        val focused = async { qualities.predict(spotifyTrack("0")) }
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
        assertEquals(QualityTier.HI_RES, qualities.predict(spotifyTrack("0"))?.tier)
    }

    @Test fun withoutAConnectionNothingIsAskedOrRemembered() = runTest {
        val qualities = qualities()
        server.refuse = true
        server.drop()
        runCurrent()
        assertNull(qualities.predict(album("1")))
        assertEquals(0, asked.size)
        server.refuse = false
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(QualityTier.HI_RES, qualities.predict(album("1"))?.tier)
    }

    @Test fun waitsForTheNamesOfTheSources() = runTest {
        val loaded = names.value
        names.value = ProviderNames.NONE
        val qualities = qualities()
        val found = async { qualities.predict(album("1")) }
        advanceTimeBy(LOOKUP_REST * 2)
        assertEquals(0, asked.size)
        names.value = loaded
        assertEquals("My Music", found.await()?.source?.name)
    }

    @Test fun onlyTheMostRecentAlbumsAreKept() = runTest {
        val qualities = qualities()
        (1..KEPT_ITEMS).forEach { qualities.predict(album("$it")) }
        qualities.predict(album("1"))
        qualities.predict(album("${KEPT_ITEMS + 1}"))
        qualities.predict(album("1"))
        assertEquals(KEPT_ITEMS + 1, asked.size)
        qualities.predict(album("2"))
        assertEquals(KEPT_ITEMS + 2, asked.size)
    }

    private val inLibrary = spotifyTrack("s1").copy(
        itemId = "1",
        provider = "library",
        uri = "library://track/1",
        providerMappings = listOf(onSpotify, ProviderMapping("f1", "files", "files--x", true, true, AudioFormat("flac", 96000, 24))),
    )
    private val fromSpotify = StreamDetails("spotify--s", AudioFormat("flac", 44100, 24))

    private fun play(item: MediaItem?, details: StreamDetails = fromSpotify, local: LocalStage? = null) {
        playing.value = item?.let {
            PlayingPath(PlayingStream(details, "tv", "tv", "tv", it), local, audioPathOf(details, "tv", "tv", local, names.value)!!)
        }
    }

    private fun QualityLine?.shown() = this?.let { Triple(it.source?.name, it.format.bitDepth, it.format.sampleRate) }

    private val predicted = Triple("My Music", 24, 96000)
    private val streamed = Triple("Spotify", 24, 44100)

    @Test fun thePlayingTracksRowsShowWhatStreamsUnderAnyOfItsIds() = runTest {
        val qualities = qualities()
        libraryItemIs(libraryTrack(AudioFixtures.format("flac", 96000, 24)))
        qualities.predict(spotifyTrack("s1"))
        assertEquals(listOf(predicted, predicted), listOf(spotifyTrack("s1"), inLibrary).map { qualities.now(it).shown() })
        play(inLibrary)
        assertEquals(playing.value?.path?.line, qualities.now(spotifyTrack("s1")))
        assertEquals(listOf(streamed, streamed), listOf(spotifyTrack("s1"), inLibrary).map { qualities.now(it).shown() })
        assertEquals("Spotify", qualities.now(spotifyTrack("other"))?.source?.name)
        assertEquals(16, qualities.now(spotifyTrack("other"))?.format?.bitDepth)
        play(spotifyTrack("s1"))
        assertEquals(streamed, qualities.now(inLibrary).shown())
    }

    @Test fun aRowKeepsTheOriginalWhateverComesOutAndOnlyTheQueuesPlayingRowShowsThat() = runTest {
        val qualities = qualities()
        val original = Triple(QualityTier.HI_RES, "FLAC", 96000)
        fun QualityLine?.badge() = this?.let { Triple(it.tier, it.format.codec, it.format.sampleRate) }
        fun delivered(format: AudioFormat, quality: AudioQuality) = StreamDetails(
            "files--x",
            AudioFormat("flac", 96000, 24),
            audioProcessing = AudioProcessing(AudioFidelity(AudioQuality.HI_RES, null), null, listOf(OutputDetails(listOf("tv"), null, format, AudioFidelity(quality, false)))),
        )
        val bluetooth = LocalStage(null, OutputFormat(48000, 16, true, OutputDevice("Headphones", OutputRoute.BLUETOOTH, null, null)), 100, false)
        val lossyEnds = listOf(
            delivered(AudioFormat("flac", 48000, 24), AudioQuality.HI_RES) to bluetooth,
            delivered(AudioFormat("mp3", 44100, 16, bitRate = 320), AudioQuality.STANDARD) to null,
        )
        lossyEnds.forEach { (details, local) ->
            play(inLibrary, details, local)
            runCurrent()
            assertEquals(original, qualities.now(inLibrary).badge())
            assertEquals(playing.value?.path?.line, qualities.now(inLibrary, plays = true))
            play(null)
            assertEquals(original, qualities.now(inLibrary).badge(), "what is remembered of it")
        }
        assertEquals(qualities.now(spotifyTrack("s9")), qualities.now(spotifyTrack("s9"), plays = true))
    }

    @Test fun whatATrackStreamedAsIsRememberedUntilItStreamsAsSomethingElse() = runTest {
        val qualities = qualities()
        play(inLibrary)
        runCurrent()
        play(album("9"))
        runCurrent()
        assertEquals(listOf(streamed, streamed), listOf(spotifyTrack("s1"), inLibrary).map { qualities.now(it).shown() })
        play(spotifyTrack("s1"), StreamDetails("files--x", AudioFormat("flac", 96000, 24)))
        runCurrent()
        play(null)
        assertEquals(listOf(predicted, predicted), listOf(spotifyTrack("s1"), inLibrary).map { qualities.now(it).shown() })
    }

    @Test fun aQueuedTrackThatHasAStreamShowsItEverywhere() = runTest {
        val qualities = qualities()
        queue.value = listOf(QueueItem("q1", "tv", mediaItem = inLibrary, streamDetails = fromSpotify), QueueItem("q2", "tv", mediaItem = spotifyTrack("s2")))
        runCurrent()
        assertEquals(streamed, qualities.now(spotifyTrack("s1")).shown())
        assertEquals(16, qualities.now(spotifyTrack("s2"))?.format?.bitDepth)
    }

    @Test fun aRowInViewFollowsTheLookupAndThenTheStream() = runTest {
        val qualities = qualities()
        libraryItemIs(libraryTrack(AudioFixtures.format("flac", 96000, 24)))
        val seen = mutableListOf<Triple<String?, Int?, Int?>?>()
        val row = backgroundScope.launch { qualities.of(spotifyTrack("s1")).collect { seen += it.shown() } }
        advanceTimeBy(LOOKUP_REST * 2)
        play(inLibrary)
        runCurrent()
        assertEquals(listOf(Triple("Spotify", 16, 44100), predicted, streamed), seen.toList())
        row.cancel()
        backgroundScope.launch { qualities.of(spotifyTrack("s1")).collect {} }
        advanceTimeBy(LOOKUP_REST * 2)
        assertEquals(listOf("s1"), asked.toList())
    }

    @Test fun aPredictionIsMadeAgainWhenTheProvidersChange() = runTest {
        val qualities = qualities()
        libraryItemIs(libraryTrack(AudioFixtures.format("flac", 96000, 24)))
        backgroundScope.launch { qualities.of(spotifyTrack("s1")).collect {} }
        advanceTimeBy(LOOKUP_REST * 2)
        assertEquals("My Music", qualities.now(spotifyTrack("s1"))?.source?.name)
        names.value = names.value.copy(playable = setOf("spotify--s"))
        advanceTimeBy(LOOKUP_REST * 2)
        assertEquals("Spotify", qualities.now(spotifyTrack("s1"))?.source?.name)
        assertEquals(listOf("s1", "s1"), asked.toList())
    }
}
