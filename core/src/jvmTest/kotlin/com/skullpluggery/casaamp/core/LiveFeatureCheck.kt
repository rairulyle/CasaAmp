package com.skullpluggery.casaamp.core

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.INVALID_COMMAND
import com.skullpluggery.casaamp.core.api.INVALID_DATA
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.MaSocket
import com.skullpluggery.casaamp.core.api.MaSocketFactory
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.audio.audioPathOf
import com.skullpluggery.casaamp.core.audio.outputFor
import com.skullpluggery.casaamp.core.library.HomeLayout
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.HomeRows
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.Likes
import com.skullpluggery.casaamp.core.library.RecommendationFolder
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.VERSION_2_11
import com.skullpluggery.casaamp.core.library.foldAccents
import com.skullpluggery.casaamp.core.library.homeLayoutOf
import com.skullpluggery.casaamp.core.library.libraryItemOf
import com.skullpluggery.casaamp.core.library.serverHas
import com.skullpluggery.casaamp.core.library.sortNameOf
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.decodeList
import com.skullpluggery.casaamp.core.model.onUnreadable
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.hasSleepTimer
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInResult
import com.skullpluggery.casaamp.core.session.isServerSupported
import com.skullpluggery.casaamp.core.statistics.StatisticsRepository
import com.skullpluggery.casaamp.core.statistics.StatisticsUnsupportedException
import com.skullpluggery.casaamp.core.statistics.StatsPeriod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assume.assumeTrue
import java.io.File
import java.time.LocalDate
import java.util.TimeZone
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlin.time.measureTimedValue

private const val SORT_LIMIT = 25
private const val GENRE_LIMIT = 500
private const val SAMPLE = 5
private const val MOST_PLAYLISTS = 50
private const val DEFAULT_CUT = 500
private const val PLAYLIST_TRACKS = "music/playlists/playlist_tracks"
private const val RANDOM_TRACKS = "random_tracks"
private const val UNSUPPORTED_FEATURE = 9
private const val UNKNOWN_ERROR = 999

/* The server does not know the command, or does not take what the app sends with it. Any other code is about this
   server at this moment: a service that is down, an item that is gone, an account that may not. */
private val incompatible = setOf(INVALID_DATA, UNSUPPORTED_FEATURE, INVALID_COMMAND, UNKNOWN_ERROR)

/* The playlists the server makes up itself, by their id at its builtin provider. Their length says nothing: "500 Random
   tracks" always has 500, and two reads can differ. */
private val madeUpPlaylists = setOf(
    "all_favorite_tracks", "random_artist", "random_album", RANDOM_TRACKS, "recently_played", "recently_added_tracks",
    "infinite_mix", "infinite_mix_favorites",
)

private fun MediaItem.madeUpId() = providerMappings.firstOrNull { it.providerDomain == "builtin" && it.itemId in madeUpPlaylists }?.itemId

private val letteredKinds = listOf(LibraryKind.ARTISTS, LibraryKind.ALBUMS, LibraryKind.TRACKS)
private val countedKinds = letteredKinds + LibraryKind.PLAYLISTS

private val readCommands = setOf(
    "auth/login", "auth", "auth/me", "auth/logout", "time",
    "statistics/plays_over_time", "statistics/top_items", "statistics/listening_time",
    "music/albums/album_tracks", PLAYLIST_TRACKS,
    "music/artists/similar_artists", "music/artists/artist_appears_on",
    "music/genres/overview", "music/recommendations", "music/get_library_item",
    "players/all", "player_queues/all",
) + countedKinds.map { "music/${it.path}/count" } +
    letteredKinds.map { "music/${it.path}/letter_index" } +
    LibraryKind.entries.map { "music/${it.path}/library_items" }

private val sentCommands = ConcurrentLinkedQueue<String>()

private class ReadOnlySocket(private val socket: MaSocket) : MaSocket by socket {
    override suspend fun send(text: String) {
        val command = maJson.parseToJsonElement(text).jsonObject.getValue("command").jsonPrimitive.content
        check(command in readCommands) { "not a read command" }
        sentCommands += command
        socket.send(text)
    }
}

private fun readOnly(sockets: MaSocketFactory) = MaSocketFactory { url -> ReadOnlySocket(sockets.open(url)) }

private enum class Label {
    VERSION, SUPPORTED, FEATURE, LETTER_INDEX, APPEARS_ON, OWN_LIKES, SLEEP_AT_TRACK_END, STATISTICS,
    BUCKETS, PLAYS, TOP_TRACKS, TOP_ARTISTS, TOP_ALBUMS, COUNTING_SINCE, LIBRARY_COUNTS, COUNT,
    SORTING, ACCEPTED, ITEMS, COMPARED, IN_ORDER, NOT_CHECKABLE, PASS, FAIL,
    WITHOUT_LIMIT, TRACKS_RETURNED, MADE_UP_BY_SERVER, FIRST_IS_RANDOM_TRACKS, REQUESTS, WHOLE, LETTERS, MIDDLE_LETTER, ARTIST_PAGE, ARTIST, SIMILAR_ARTISTS,
    GENRES, FIRST_GENRE, SHELVES, HOME, DISCOVER_LAYOUT, ROWS_ORDERED, ROWS_HIDDEN, ROWS_ADDED, ROWS, ENABLED_BY_DEFAULT, SHOWN,
    LIKES, CHECKED, LIKED, NOT_LIKED, MATCHES_LIBRARY,
    PLAYERS, TYPE, OTHER_TYPE, NO_TYPE, LISTED, FILTERED_OUT, CAN_GROUP_WITH, SLEEP_TIMER_FIELD, SLEEP_TIMER_SET,
    QUEUES, AUTOPLAY_FIELD, AUTOPLAY_READ,
    AUDIO_PATH, CURRENT_ITEM, STREAM_DETAILS, SOURCE_FORMAT, AUDIO_PROCESSING, INPUT_QUALITY, QUEUE_PROCESSING, PCM_FORMAT,
    NORMALIZATION, OUTPUT, OUTPUT_FORMAT, OUTPUT_QUALITY, BIT_PERFECT, DSP, STAGES, JUDGED,
    ERROR, NO_REPLY, UNREADABLE, UNEXPECTED, TIME, FINDINGS, COMPLETE, NONE, YES, NO, MS;

    val text = name.lowercase().replace('_', ' ')
}

/* A word that comes from the code and not from the server: a serializer's or an exception's class, a known player type. */
private class CodeWord(val text: String)

private data class Version(val text: String)

private fun versionOf(reported: String) = Regex("""^\d+\.\d+\.\d+""").find(reported)?.value?.let(::Version)

private fun wordsOf(text: String): List<String> = text.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }

/* Text from the server has no way in: a line takes only what `render` knows. */
private class Report {
    private val lines = mutableListOf<String>()
    private val findings = linkedSetOf<String>()
    private val codeWords = mutableSetOf<String>()
    val failures: List<String> get() = findings.toList()

    fun line(subject: List<Any>, vararg facts: Pair<Label, Any?>) {
        lines += lineOf(subject, facts)
    }

    fun finding(subject: List<Any>, vararg facts: Pair<Label, Any?>) {
        findings += lineOf(subject, facts)
    }

    fun text(complete: Boolean): String {
        line(listOf(Label.FINDINGS), Label.COUNT to findings.size, Label.COMPLETE to complete)
        return (lines + findings).joinToString("\n", postfix = "\n")
    }

    /* A name made up only of the report's own words, such as an album called "Home", says nothing about the library. */
    fun leaks(text: String, names: Set<String>): Boolean {
        val own = (Label.entries.map { it.text } + SortOrder.entries.map { it.key } + LibraryKind.entries.map { it.path } +
            StatsPeriod.entries.map { it.key } + codeWords).flatMap(::wordsOf).toSet()
        val written = wordsOf(text).joinToString(" ", " ", " ")
        return names.asSequence().map(::wordsOf)
            .filter { words -> words.any { word -> word !in own && !word.all(Char::isDigit) } }
            .any { words -> words.joinToString(" ", " ", " ") in written }
    }

    private fun lineOf(subject: List<Any>, facts: Array<out Pair<Label, Any?>>) =
        subject.joinToString(" ", transform = ::render) + ": " + facts.joinToString(", ") { (label, value) -> "${label.text} ${render(value)}" }

    private fun render(value: Any?): String = when (value) {
        null -> Label.NONE.text
        is Label -> value.text
        is SortOrder -> value.key
        is LibraryKind -> value.path
        is StatsPeriod -> value.key
        is CodeWord -> value.text.also { codeWords += it }
        is Version -> value.text
        is Boolean -> (if (value) Label.YES else Label.NO).text
        is Int, is LocalDate -> value.toString()
        is Duration -> "${value.inWholeMilliseconds} ${Label.MS.text}"
        else -> error("not for the report")
    }
}

/* Opt-in check of the newer features against a real server, through the app's own code. The socket refuses every command
   but the reads listed above, and the report holds counts, field names, versions, dates and durations only. */
class LiveFeatureCheck : LiveServerTest("casaamp-feature-check", ::readOnly) {
    private val outFile = File("../.superpowers/recon/live-features.txt")
    private val report = Report()
    private val names = mutableSetOf<String>()
    private val unreadable = ConcurrentLinkedQueue<Pair<String, Int>>()
    private var unanswered = 0
    private var token: String? = null

    private val library = LibraryRepository(client)
    private val statistics = StatisticsRepository(client, library, timeZone = ::zoneName)
    private val has211 get() = client.serverHas(VERSION_2_11)

    @After
    fun stopListening() {
        onUnreadable = null
    }

    @Test
    fun theAppsReadsWorkOnTheRealServer() {
        onUnreadable = { type, count -> unreadable += type to count }
        val complete = runBlocking {
            val signedIn = step("sign-in") { session.signIn(url, username, password) }
            check(signedIn == SignInResult.Success) { "sign-in failed" }
            token = store.load().active?.token
            withTimeoutOrNull(10.minutes) { checkAll() } != null
        } && unanswered == 0
        write(report.text(complete))
        if (report.failures.isNotEmpty()) throw AssertionError("incompatible:\n" + report.failures.joinToString("\n"))
        assumeTrue("the server left something unanswered: see the report", complete)
    }

    private suspend fun checkAll() {
        section(Label.VERSION) { version() }
        section(Label.STATISTICS) { statistics() }
        section(Label.LIBRARY_COUNTS) { libraryCounts() }
        section(Label.SORTING) { LibraryKind.entries.forEach { kind -> kind.sorts.options.forEach { sorting(kind, it) } } }
        section(Label.WITHOUT_LIMIT) { withoutLimit() }
        section(Label.LETTER_INDEX) { letteredKinds.forEach { letters(it) } }
        section(Label.ARTIST_PAGE) { artistPages() }
        section(Label.GENRES) { genres() }
        section(Label.HOME) { home() }
        section(Label.LIKES) { likes() }
        section(Label.PLAYERS) { players() }
        section(Label.QUEUES) { queues() }
    }

    private fun version() {
        val server = (session.state.value as SessionState.Ready).server
        saw(server.name)
        session.accounts.value.forEach { saw(it.username, it.displayName) }
        report.line(listOf(Label.VERSION), Label.VERSION to versionOf(server.serverVersion), Label.SUPPORTED to isServerSupported(server))
        listOf(Label.LETTER_INDEX, Label.APPEARS_ON, Label.OWN_LIKES, Label.SLEEP_AT_TRACK_END, Label.STATISTICS)
            .forEach { report.line(listOf(Label.FEATURE, it), Label.SUPPORTED to has211) }
    }

    private suspend fun statistics() {
        if (!has211) return report.line(listOf(Label.STATISTICS), Label.SUPPORTED to false)
        StatsPeriod.entries.forEach { period ->
            val subject = listOf(Label.STATISTICS, period)
            val (stats, time) = measureTimedValue {
                read(subject) {
                    try {
                        statistics.listening(period)
                    } catch (_: StatisticsUnsupportedException) {
                        throw MaException(INVALID_COMMAND, details = null)
                    }
                }
            }
            if (stats == null) return@forEach
            saw(stats.topTracks.map { it.item } + stats.topAlbums.map { it.item } + stats.topArtists.map { it.artist })
            report.line(
                subject,
                Label.BUCKETS to stats.plays.size,
                Label.PLAYS to stats.totalPlays,
                Label.TOP_TRACKS to stats.topTracks.size,
                Label.TOP_ARTISTS to stats.topArtists.size,
                Label.TOP_ALBUMS to stats.topAlbums.size,
                Label.TIME to time,
            )
        }
        read(listOf(Label.COUNTING_SINCE)) {
            report.line(listOf(Label.STATISTICS), Label.COUNTING_SINCE to statistics.firstDay()?.let(LocalDate::parse))
        }
    }

    /* The app leaves out a count it cannot read, so one that is missing is asked for again to learn why. */
    private suspend fun libraryCounts() {
        val totals = statistics.libraryTotals()
        countedKinds.zip(listOf(totals.artists, totals.albums, totals.tracks, totals.playlists)).forEach { (kind, count) ->
            val subject = listOf(Label.LIBRARY_COUNTS, kind)
            report.line(subject, Label.COUNT to count)
            if (count != null) return@forEach
            val args = buildJsonObject { if (kind == LibraryKind.ARTISTS) put("album_artists_only", true) }
            val reply = read(subject) { client.call("music/${kind.path}/count", args) } ?: return@forEach
            if ((reply as? JsonPrimitive)?.intOrNull == null) report.finding(subject, Label.UNREADABLE to Label.COUNT)
        }
    }

    private suspend fun sorting(kind: LibraryKind, order: SortOrder) {
        val subject = listOf(kind, order)
        val page = read(subject) { library.library(kind, offset = 0, limit = SORT_LIMIT, order = order) } ?: return
        saw(page.items)
        val byName = order == SortOrder.NAME_A_TO_Z || order == SortOrder.NAME_Z_TO_A
        val compared = if (byName) arrayOf(Label.COMPARED to page.items.count { nameKey(it) != null }) else emptyArray()
        report.line(subject, Label.ACCEPTED to true, Label.ITEMS to page.rawSize, *compared, Label.IN_ORDER to verdict(isInOrder(page.items, order)))
    }

    private fun isInOrder(items: List<MediaItem>, order: SortOrder): Boolean? = when (order) {
        SortOrder.NAME_A_TO_Z -> items.mapNotNull(::nameKey).rises()
        SortOrder.NAME_Z_TO_A -> items.mapNotNull(::nameKey).asReversed().rises()
        SortOrder.NEWEST_FIRST -> items.mapNotNull { it.year }.asReversed().rises()
        SortOrder.ARTIST -> items.mapNotNull { item -> item.artists.singleOrNull()?.let { serverKey(it.name) } }.rises()
        else -> null
    }

    private fun <T : Comparable<T>> List<T>.rises(): Boolean? =
        if (size < 2) null else zipWithNext().all { (before, after) -> before <= after }

    private fun nameKey(item: MediaItem) = serverKey(item.sortName?.takeIf { it.isNotBlank() } ?: sortNameOf(item.name))

    /* The server sorts by plain letters and digits alone. It spells other scripts, symbols and emoji out in Latin (a
       flame sorts under F), which is not done here: such a name is not compared. Dashes and curly quotes just go. */
    private fun serverKey(name: String): String? {
        val folded = foldAccents(name.lowercase()).filterNot { it in '\u2010'..'\u2027' }
        return folded.filter { it in 'a'..'z' || it in '0'..'9' }.takeIf { it.isNotEmpty() && folded.all { char -> char.code < 128 } }
    }

    private suspend fun withoutLimit() {
        val subject = listOf(Label.WITHOUT_LIMIT, LibraryKind.ALBUMS)
        firstOf(LibraryKind.ALBUMS, 1).firstOrNull()?.let { album ->
            val tracks = read(subject) { library.albumTracks(album.itemId, album.provider) } ?: return@let
            saw(tracks)
            report.line(subject, Label.TRACKS_RETURNED to tracks.size)
        }
        wholePlaylists()
    }

    /* Reads playlists until one is longer than the server's default cut, and asks whether anything follows its last track. */
    private suspend fun wholePlaylists() {
        val playlists = firstOf(LibraryKind.PLAYLISTS, MOST_PLAYLISTS)
        val (madeUp, stored) = playlists.partition { it.madeUpId() != null }
        report.line(
            listOf(Label.WITHOUT_LIMIT, LibraryKind.PLAYLISTS),
            Label.ITEMS to playlists.size,
            Label.MADE_UP_BY_SERVER to madeUp.size,
            Label.FIRST_IS_RANDOM_TRACKS to (playlists.firstOrNull()?.madeUpId() == RANDOM_TRACKS),
        )
        stored.withIndex().firstOrNull { (index, playlist) -> tracksOf(playlist, listOf(Label.WITHOUT_LIMIT, LibraryKind.PLAYLISTS, index + 1)) > DEFAULT_CUT }
    }

    private suspend fun tracksOf(playlist: MediaItem, subject: List<Any>): Int {
        val before = sentCommands.count { it == PLAYLIST_TRACKS }
        val tracks = read(subject) { library.playlistTracks(playlist.itemId, playlist.provider) } ?: return 0
        val requests = sentCommands.count { it == PLAYLIST_TRACKS } - before
        saw(tracks)
        val whole = if (has211) read(subject) { nothingFollows(playlist, tracks.size) } else null
        report.line(subject, Label.TRACKS_RETURNED to tracks.size, Label.REQUESTS to requests, Label.WHOLE to verdict(whole))
        if (whole == false) report.finding(subject, Label.WHOLE to Label.FAIL)
        return tracks.size
    }

    private suspend fun nothingFollows(playlist: MediaItem, count: Int): Boolean {
        val args = buildJsonObject {
            put("item_id", playlist.itemId)
            put("provider_instance_id_or_domain", playlist.provider)
            put("limit", 1)
            put("offset", count)
        }
        return (client.call(PLAYLIST_TRACKS, args) as? JsonArray).isNullOrEmpty()
    }

    private suspend fun letters(kind: LibraryKind) {
        val subject = listOf(Label.LETTER_INDEX, kind)
        val letters = read(subject) { library.letterIndex(kind, SortOrder.NAME_A_TO_Z) } ?: return
        val middle = letters.getOrNull(letters.size / 2)
        val landed = middle?.let { read(subject) { library.library(kind, it.offset, limit = 1, order = SortOrder.NAME_A_TO_Z) } }?.items.orEmpty()
        saw(landed)
        val startsWithIt = landed.firstOrNull()?.let(::nameKey)?.let { key -> middle?.letter == (key.first().takeIf(Char::isLetter)?.uppercase() ?: "#") }
        report.line(subject, Label.LETTERS to letters.size, Label.MIDDLE_LETTER to verdict(startsWithIt))
    }

    private suspend fun artistPages() = firstOf(LibraryKind.ARTISTS, SAMPLE).forEachIndexed { index, artist ->
        listOf(Label.SIMILAR_ARTISTS to library::similarArtists, Label.APPEARS_ON to library::appearsOn).forEach { (label, itemsOf) ->
            val subject = listOf(Label.ARTIST, index + 1, label)
            val (items, time) = measureTimedValue { read(subject) { itemsOf(artist.itemId, artist.provider) } }
            if (items == null) return@forEach
            saw(items)
            report.line(subject, Label.ITEMS to items.size, Label.TIME to time)
        }
    }

    private suspend fun genres() {
        val genres = firstOf(LibraryKind.GENRES, GENRE_LIMIT)
        report.line(listOf(Label.GENRES), Label.COUNT to genres.size)
        val first = genres.firstOrNull() ?: return
        val shelves = read(listOf(Label.FIRST_GENRE)) { library.genreShelves(first.itemId, first.provider) } ?: return
        saw(shelves.flatMap { it.items })
        report.line(listOf(Label.FIRST_GENRE), Label.SHELVES to shelves.size, Label.ITEMS to shelves.sumOf { it.items.size })
    }

    private suspend fun home() {
        val layout = read(listOf(Label.HOME, Label.DISCOVER_LAYOUT)) { homeLayoutOf(client.call("auth/me")) }
        val rows = read(listOf(Label.HOME, Label.ROWS)) { decodeList<RecommendationFolder>(client.call("music/recommendations")) }
        layout?.let {
            report.line(
                listOf(Label.HOME, Label.DISCOVER_LAYOUT),
                Label.DISCOVER_LAYOUT to (it != HomeLayout()),
                Label.ROWS_ORDERED to it.order.size,
                Label.ROWS_HIDDEN to it.hidden.size,
                Label.ROWS_ADDED to it.shown.size,
            )
        }
        val shown = read(listOf(Label.HOME, Label.SHOWN)) { HomeRows(client).read() }
        rows.orEmpty().forEach { saw(it.name, it.subtitle) }
        shown.orEmpty().forEach { saw(it.name, it.subtitle) }
        report.line(
            listOf(Label.HOME),
            Label.ROWS to rows?.size,
            Label.ENABLED_BY_DEFAULT to rows?.count { it.enabledByDefault },
            Label.SHOWN to shown?.size,
        )
    }

    private suspend fun likes() {
        val likes = Likes(client, session, scope)
        val checked = firstOf(LibraryKind.TRACKS, SAMPLE).mapNotNull { track ->
            val stored = read(listOf(Label.LIKES)) { listOf(client.libraryItemOf(track)) }?.single() ?: return@mapNotNull null
            saw(listOf(stored))
            likes.refresh(track)
            likes.known.value.isLiked(track) to (stored.favorite == true)
        }
        report.line(
            listOf(Label.LIKES),
            Label.CHECKED to checked.size,
            Label.LIKED to checked.count { (liked) -> liked },
            Label.NOT_LIKED to checked.count { (liked) -> !liked },
            Label.MATCHES_LIBRARY to verdict(checked.takeIf { it.isNotEmpty() }?.all { (liked, stored) -> liked == stored }),
        )
    }

    private suspend fun players() {
        val reply = read(listOf(Label.PLAYERS)) { client.call("players/all").also { decodeList<Player>(it) } } ?: return
        val clock = ServerClock(client, session, scope) { System.currentTimeMillis() / 1000.0 }
        val repository = PlayersRepository(client, session, scope)
        val queues = QueuesRepository(client, session, clock, scope)
        val speaker = SelectedSpeaker(repository, queues, clock, session, MapSettings(), Preferences(MapSettings()), scope)
        withTimeoutOrNull(30.seconds) { repository.loaded.first { it } } ?: return noReply(listOf(Label.PLAYERS))
        val all = repository.players.value
        val listed = withTimeoutOrNull(5.seconds) { speaker.speakers.first { it.isNotEmpty() } }.orEmpty().map { it.playerId }.toSet()
        all.forEach { saw(it.name, it.currentMedia?.title, it.currentMedia?.artist, it.currentMedia?.album) }
        all.groupBy { it.type }.forEach { (type, ofType) ->
            val shown = if (type.isEmpty()) Label.NO_TYPE else if (type in playerTypes) CodeWord(type) else Label.OTHER_TYPE
            val (speakers, others) = ofType.partition { it.playerId in listed }
            report.line(listOf(Label.PLAYERS, Label.TYPE, shown), Label.LISTED to speakers.size, Label.FILTERED_OUT to others.size)
        }
        report.line(
            listOf(Label.PLAYERS),
            Label.COUNT to all.size,
            Label.LISTED to listed.size,
            Label.CAN_GROUP_WITH to all.count { it.canGroupWith.isNotEmpty() },
            Label.SLEEP_TIMER_FIELD to objectsOf(reply).count { "sleep_timer_expires_at" in it || "sleep_timer_mode" in it },
            Label.SLEEP_TIMER_SET to all.count { it.hasSleepTimer },
        )
    }

    private suspend fun queues() {
        val reply = read(listOf(Label.QUEUES)) { client.call("player_queues/all") } ?: return
        val queues = read(listOf(Label.QUEUES)) { decodeList<PlayerQueue>(reply) }.orEmpty()
        queues.forEach { saw(it.displayName) }
        val next = objectsOf(reply).mapNotNull { it.child("next_item") }
        (queues.mapNotNull { it.currentItem } + decodeList<QueueItem>(JsonArray(next))).forEach {
            saw(it.name)
            saw(listOfNotNull(it.mediaItem))
        }
        report.line(
            listOf(Label.QUEUES),
            Label.COUNT to queues.size,
            Label.AUTOPLAY_FIELD to objectsOf(reply).count { "autoplay_enabled" in it },
            Label.AUTOPLAY_READ to queues.count { it.autoplayEnabled != null },
        )
        audioPath(queues, objectsOf(reply))
    }

    private fun audioPath(queues: List<PlayerQueue>, raw: List<JsonObject>) {
        val subject = listOf(Label.AUDIO_PATH)
        val queue = queues.filter { it.currentItem != null }
            .maxByOrNull { (if (it.state == PlaybackState.PLAYING) 2 else 0) + (if (it.active) 1 else 0) }
            ?: return report.line(subject, Label.CURRENT_ITEM to false)
        val stream = queue.currentItem?.streamDetails
        val chain = stream?.audioProcessing
        val processing = chain?.queueProcessing
        val output = outputFor(chain, queue.queueId, queue.queueId, local = null)
        val path = audioPathOf(stream, queue.queueId, queue.queueId, local = null, ProviderNames.NONE)
        report.line(
            subject,
            Label.CURRENT_ITEM to true,
            Label.STREAM_DETAILS to (stream != null),
            Label.SOURCE_FORMAT to (stream?.audioFormat != null),
            Label.AUDIO_PROCESSING to (chain != null),
            Label.INPUT_QUALITY to (chain != null && chain.inputFidelity.quality != AudioQuality.UNKNOWN),
            Label.QUEUE_PROCESSING to (processing != null),
            Label.PCM_FORMAT to (processing?.pcmFormat != null),
            Label.NORMALIZATION to (processing?.normalization != null),
            Label.OUTPUT to (output != null),
            Label.OUTPUT_FORMAT to (output?.outputFormat != null),
            Label.OUTPUT_QUALITY to (output != null && output.fidelity.quality != AudioQuality.UNKNOWN),
            Label.BIT_PERFECT to (output?.fidelity?.bitPerfect != null),
            Label.DSP to (output?.dsp != null),
            Label.STAGES to (path?.stages?.size ?: 0),
            Label.JUDGED to (path?.judged == true),
        )
        /* The app drops a chain it cannot read without a word. */
        val sent = raw.firstOrNull { it["queue_id"]?.jsonPrimitive?.content == queue.queueId }
            .child("current_item").child("streamdetails").child("audio_processing")
        if (sent != null && chain == null) report.finding(subject, Label.UNREADABLE to Label.AUDIO_PROCESSING)
    }

    private fun JsonObject?.child(key: String) = this?.get(key) as? JsonObject

    private fun objectsOf(reply: JsonElement) = (reply as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

    private suspend fun firstOf(kind: LibraryKind, limit: Int): List<MediaItem> =
        read(listOf(kind)) { library.library(kind, offset = 0, limit = limit) }?.items.orEmpty().also(::saw)

    private fun verdict(passed: Boolean?) = when (passed) {
        null -> Label.NOT_CHECKABLE
        true -> Label.PASS
        false -> Label.FAIL
    }

    private suspend fun section(label: Label, block: suspend () -> Unit) {
        val time = measureTime {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                report.finding(listOf(label), Label.UNEXPECTED to CodeWord(e::class.simpleName.orEmpty()))
            }
        }
        report.line(listOf(label), Label.TIME to time)
    }

    private suspend fun <T : Any> read(subject: List<Any>, block: suspend () -> T?): T? {
        unreadable.clear()
        val result = try {
            block()
        } catch (e: MaException) {
            report.line(subject, Label.ERROR to e.errorCode)
            if (e.errorCode in incompatible) report.finding(subject, Label.ERROR to e.errorCode)
            null
        } catch (_: NotConnectedException) {
            noReply(subject)
            null
        }
        generateSequence(unreadable::poll).forEach { (type, count) ->
            report.finding(subject, Label.TYPE to CodeWord(type), Label.UNREADABLE to count)
        }
        return result
    }

    private fun noReply(subject: List<Any>) {
        unanswered++
        report.line(subject, Label.NO_REPLY to true)
    }

    private fun saw(vararg texts: String?) {
        names += texts.filterNotNull()
    }

    private fun saw(items: List<MediaItem>): Unit = items.forEach { item ->
        saw(item.name, item.sortName)
        saw(item.artists + listOfNotNull(item.album))
    }

    private fun write(text: String) {
        requirePrivate(text)
        check(!report.leaks(text, names) && "://" !in text && token?.let { it in text } != true) { "privacy check failed" }
        outFile.parentFile.mkdirs()
        outFile.writeText(text)
    }
}

private fun zoneName(): String = TimeZone.getDefault().id.takeIf { it in TimeZone.getAvailableIDs() } ?: "UTC"
