@file:UseSerializers(WholeNumber::class)

package com.skullpluggery.casaamp.core.statistics

import com.skullpluggery.casaamp.core.api.INVALID_COMMAND
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.VERSION_2_11
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.WholeNumber
import com.skullpluggery.casaamp.core.model.decodeList
import com.skullpluggery.casaamp.core.session.GUEST_ROLE
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.isAtLeast
import com.skullpluggery.casaamp.core.session.userRole
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

private const val TOP_LIMIT = 10

/* Server 2.11 is the first with the statistics commands. While the app reconnects, the server it was on counts. */
val SessionState.offersStatistics: Boolean
    get() = when (this) {
        is SessionState.Ready -> server
        is SessionState.Connecting -> server
        is SessionState.SignedOut -> null
    }?.isAtLeast(VERSION_2_11) == true

/* The server has no statistics commands: it was replaced by an older one after the page was opened. */
class StatisticsUnsupportedException : Exception()

@Serializable
private data class TimeSeriesPoint(val timestamp: String, val value: Int = 0)

@Serializable
private data class TopItem(val item: MediaItem, @SerialName("play_count") val playCount: Int = 0)

@Serializable
private data class ListeningTimeItem(val minutes: Double = 0.0, val item: MediaItem? = null)

/* What the signed-in account has listened to: the server answers for it unless asked about other users.
   `timeZone` gives the device's IANA zone name, in which the server cuts days and months. */
class StatisticsRepository(
    private val client: MaClient,
    private val library: LibraryRepository,
    private val timeZone: () -> String,
    private val decoding: CoroutineDispatcher = Dispatchers.Default,
) {
    /* The top tracks come without artists: see `withArtists`. */
    suspend fun listening(period: StatsPeriod): ListeningStats = try {
        coroutineScope {
            val plays = async { playsOverTime(period, daily = period.daily) }
            val tracks = async { topItems(period, "track") }
            val albums = async { topItems(period, "album") }
            val artists = async { topArtists(period) }
            ListeningStats(period, plays.await(), tracks.await(), artists.await(), albums.await())
        }
    } catch (e: MaException) {
        throw if (e.errorCode == INVALID_COMMAND) StatisticsUnsupportedException() else e
    }

    /* The artists of the last 30 days for a shelf of Home, the most listened to first. A guest gets none. */
    suspend fun homeArtists(): List<MediaItem> =
        if (client.userRole() == GUEST_ROLE) emptyList() else topArtists(StatsPeriod.LAST_30_DAYS).map { it.artist }.filter { it.available }

    /* The day of the first play the server knows, null when there is none. Its history starts with its upgrade to 2.11. */
    suspend fun firstDay(): String? = playsOverTime(StatsPeriod.ALL_TIME, daily = true).firstOrNull()?.date

    /* One request per track; a track whose request fails stays as it was. */
    suspend fun withArtists(tracks: List<PlayedItem>): List<PlayedItem> = coroutineScope {
        tracks.map { played -> async { played.copy(item = withDetails(played.item)) } }.awaitAll()
    }

    /* Each on its own: one that fails costs no other. */
    suspend fun libraryTotals(): LibraryTotals = coroutineScope {
        val artists = async { count(LibraryKind.ARTISTS) { put("album_artists_only", true) } }
        val albums = async { count(LibraryKind.ALBUMS) }
        val tracks = async { count(LibraryKind.TRACKS) }
        val playlists = async { count(LibraryKind.PLAYLISTS) }
        LibraryTotals(artists.await(), albums.await(), tracks.await(), playlists.await())
    }

    private suspend fun withDetails(track: MediaItem): MediaItem {
        if (!track.available) return track
        val full = attempt { library.item(track.mediaType, track.itemId, track.provider) } ?: return track
        return track.copy(artists = full.artists, album = full.album, duration = full.duration, providerMappings = full.providerMappings)
    }

    private suspend fun playsOverTime(period: StatsPeriod, daily: Boolean): List<PlayBucket> =
        rows<TimeSeriesPoint>("plays_over_time", period) { put("granularity", if (daily) "day" else "month") }
            .map { PlayBucket(it.timestamp, it.value) }

    private suspend fun topItems(period: StatsPeriod, mediaType: String): List<PlayedItem> =
        rows<TopItem>("top_items", period) {
            put("media_type", mediaType)
            put("limit", TOP_LIMIT)
        }.map { PlayedItem(it.item, it.playCount) }.distinctBy { it.item.uri }

    private suspend fun topArtists(period: StatsPeriod): List<ArtistTime> =
        rows<ListeningTimeItem>("listening_time", period) {
            put("group_by", "artist")
            put("limit", TOP_LIMIT)
        }.mapNotNull { row -> row.item?.let { ArtistTime(it, row.minutes) } }.distinctBy { it.artist.uri }

    private suspend inline fun <reified T> rows(command: String, period: StatsPeriod, args: JsonObjectBuilder.() -> Unit): List<T> {
        val reply = client.call(
            "statistics/$command",
            buildJsonObject {
                put("period", period.key)
                put("timezone", timeZone())
                args()
            },
        )
        return withContext(decoding) { decodeList<T>(reply) }
    }

    private suspend fun count(kind: LibraryKind, args: JsonObjectBuilder.() -> Unit = {}): Int? =
        (attempt { client.call("music/${kind.path}/count", buildJsonObject(args)) } as? JsonPrimitive)?.intOrNull
}
