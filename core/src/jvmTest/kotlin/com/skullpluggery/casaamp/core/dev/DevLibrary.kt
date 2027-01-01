package com.skullpluggery.casaamp.core.dev

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random

internal data class Format(
    val contentType: String,
    val sampleRate: Int,
    val bitDepth: Int,
    val bitRate: Int = 0,
    val codecType: String = contentType,
)

private val formats = listOf(Format("flac", 44_100, 16), Format("flac", 48_000, 24), Format("flac", 96_000, 24))
internal val UNKNOWN_FORMAT = Format("?", 44_100, 16)
private val radioFormat = Format("mp3", 44_100, 16)

private fun sha256(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

private val articles = listOf("the ", "a ", "an ")

/* Made up from the id: most things were played a few times, some never. */
private fun playCount(item: LibraryItem): Int = (sha256(item.uri).take(4).toInt(16) % 60 - 20).coerceAtLeast(0)

private fun lastPlayed(item: LibraryItem): Int = if (playCount(item) == 0) 0 else sha256(item.uri).substring(4, 10).toInt(16)

internal class Art(val path: String) {
    val proxyId = sha256("$IMAGE_PROVIDER/$path")
}

internal sealed class LibraryItem(
    val itemId: String,
    val name: String,
    val mediaType: String,
    val art: Art?,
    val provider: String = LIBRARY,
) {
    val uri: String get() = "$provider://$mediaType/$itemId"
    val inLibrary: Boolean get() = provider == LIBRARY
    val sortName: String get() = articles.fold(name.lowercase()) { key, article -> key.removePrefix(article) }
}

internal class Artist(itemId: String, name: String, art: Art?, val spotifyId: String? = null, provider: String = LIBRARY, val soundcloudId: String? = null, val tidalId: String? = null) :
    LibraryItem(itemId, name, "artist", art, provider) {
    val wideArt = if (uri == ARTIST_WITH_WIDE_ART) Art("artists/$itemId-wide.png") else null
}

internal class Album(
    itemId: String,
    name: String,
    val artist: Artist,
    val year: Int?,
    val albumType: String,
    val format: Format,
    art: Art?,
    provider: String = LIBRARY,
    val spotifyId: String? = null,
    val version: String = "",
    val popularity: Int? = null,
    val released: String? = null,
) : LibraryItem(itemId, name, "album", art, provider) {
    val tracks = mutableListOf<Track>()
    val listsNoFormat: Boolean get() = itemId in setOf(ALBUM_AT_TWO_SOURCES, ALBUM_WITH_FORMATS_ON_TRACKS, ALBUM_WITHOUT_FORMATS)
    val spotifyFormat: Format get() = if (spotifyId == ALBUM_AT_TWO_SOURCES_ON_SPOTIFY) formats.first() else SPOTIFY_LISTED
    val tracksListNoFormat: Boolean get() = itemId == ALBUM_WITHOUT_FORMATS
}

internal sealed class Playable(itemId: String, name: String, mediaType: String, art: Art?, provider: String = LIBRARY) :
    LibraryItem(itemId, name, mediaType, art, provider) {
    abstract val duration: Int?
    abstract val format: Format
}

internal class Track(
    itemId: String,
    name: String,
    val artist: Artist,
    val album: Album,
    val discNumber: Int,
    val trackNumber: Int,
    override val duration: Int,
    art: Art?,
    val spotifyId: String? = null,
) : Playable(itemId, name, "track", art, album.provider) {
    val version: String get() = album.version
    override val format: Format get() = album.format
}

internal class Genre(itemId: String, name: String, val items: List<LibraryItem>) : LibraryItem(itemId, name, "genre", null)

/* What a station plays; `track` is null for a song that nobody has. */
internal class RadioSong(val artist: String, val title: String, val track: Track?)

internal class Radio(itemId: String, name: String, art: Art?, val song: RadioSong?) : Playable(itemId, name, "radio", art) {
    override val duration: Int? = null
    override val format: Format = radioFormat
}

internal class Playlist(itemId: String, name: String, art: Art?, tracks: List<Track>, val editable: Boolean = true, provider: String = LIBRARY, val madeAt: String = PLAYLISTS, val owner: String? = null) :
    LibraryItem(itemId, name, "playlist", art, provider) {
    val tracks: MutableList<Track> = CopyOnWriteArrayList(tracks)
}

internal class Row(
    val itemId: String,
    val name: String,
    val icon: String,
    val items: List<LibraryItem>,
    val enabledByDefault: Boolean = true,
    val all: List<LibraryItem> = items,
    val provider: String = RECOMMENDATIONS,
    val type: String = "default",
    val folders: List<JsonObject> = emptyList(),
    val wire: (LibraryItem) -> JsonElement = ::mappingJson,
)

/* Every name below is invented for the dev server; none is a real artist, album, song or station. */
private val artistNames = listOf(
    "The Brindlewick Orchestra", "Hollin Vey", "Corvin Ashgrove Trio", "Saffa Quillon", "Oskar Vellmond",
    "Junebug Paraffin", "The Extraordinarily Patient Lighthouse Keepers of Wenmouth", "Ilsa Thornequist",
    "Marrow & Moss", "Teodor Blanchflower", "Velvet Kettle Society", "Pim Oddenhaver",
    "Ottoline Spurge and the Sunday Morning Ensemble", "Grey Meridian", "Nadja Fennimore", "The Copper Thimbles",
    "Lumen Hargreave", "Wrenfield Static", "Quentin Applebarrow", "Small Harbour Radio Club", "Eliza Moonquarry",
    "Fen & Farthing", "Ruben Castellane-Holt", "The Paper Comets",
)
private const val JOINED_ID = 9_000
private const val GUEST_ARTIST = "Tamsin Gale-Ferrow"
private const val SLEEVELESS_PLAYLIST = "Mixtape Without a Sleeve"
private const val BARE_PLAYLIST = "Unlabelled Field Recordings"
private const val SPOTIFY_PLAYLIST = "Songs Spotify Also Has"
private const val SLEEVELESS_SIZE = 12
private const val BIG_PLAYLIST = "6"
private const val READ_ONLY_PLAYLIST = "3"
private const val OWNED_PLAYLIST = "5"
private const val GUEST_TRACK_NUMBER = 3

private class FixedAlbum(val title: String, val artistIndex: Int)

private val fixedAlbums = mapOf(
    1 to FixedAlbum("Lanterns Over Quill Bay", 3),
    6 to FixedAlbum("Everything We Carried Across the Frozen Estuary That Winter (Deluxe Anniversary Edition)", 6),
    19 to FixedAlbum("A Brief and Entirely Incomplete History of Kettles, Volume Two", 12),
    33 to FixedAlbum("Twelve Hundred Small Studies", 4),
    47 to FixedAlbum("Songs the Lighthouse Keepers Hum When Nobody Is Listening at All", 6),
)

private val adjectives = listOf(
    "Copper", "Slow", "Hollow", "Velvet", "Northern", "Folded", "Quiet", "Amber",
    "Glass", "Distant", "Paper", "Silver", "Borrowed", "Crooked", "Sleepless", "Tidal",
)
private val nouns = listOf(
    "Orchard", "Harbour", "Window", "Comet", "Staircase", "Meridian", "Kettle", "Ferry", "Thimble", "Weather",
    "Lantern", "Estuary", "Chapel", "Signal", "Compass", "Garden", "Tram", "Lighthouse", "Postcard", "Attic",
)
private val places = listOf(
    "Ostrel", "Velmora", "Wenmouth", "Harrowgate Fen", "Port Ellery", "Saltgrave", "Thistlecombe", "Marrowby",
    "Lindqvist Hollow", "Quill Bay",
)
private val longTrackTitles = listOf(
    "If the Ferry Leaves Without Us We Will Simply Walk Along the Shore",
    "Everything I Meant to Say at the Station but Said to the Pigeons Instead",
    "A Long Letter to the Lighthouse Keeper's Cat, Unsent",
)
private val playlistSpecs = listOf(
    "Sunday Kettle Mornings" to 24,
    "Night Ferry to Ostrel" to 40,
    "Quill & Ink: Songs for Writing" to 18,
    "Loud Enough for the Neighbours" to 33,
    "Seven Small Studies" to 7,
    "The Very Long Drive North" to 1_300,
)
private val radioNames = listOf(
    "Quillfield FM", "Radio Saltgrave 97.4", "The Lighthouse Hour", "Velmora Jazz Wireless",
    "Static Orchard Community Radio",
)

/* The artist whose page shows every rule of the artist page: albums, EPs and singles across years (two in one
   year, one without a year), releases only Spotify has, and more than ten top tracks. */
private const val RELEASES_ARTIST = "2"
private const val RELEASES_ARTIST_SPOTIFY_ID = "sp-artist-2"
private const val RELEASES_ARTIST_SOUNDCLOUD_ID = "sc-artist-2"

/* Each release of this name starts with a track of the same name, so that track has other versions. */
private const val TITLE_TRACK_RELEASE = "Weather for Two"

private class ExtraRelease(val title: String, val albumType: String, val year: Int?, val onSpotify: Boolean = false, val version: String = "")

private val libraryReleases = listOf(
    ExtraRelease(TITLE_TRACK_RELEASE, "album", 2021, onSpotify = true),
    ExtraRelease("Attic Light", "album", 2021, onSpotify = true),
    ExtraRelease("Compass Without a Needle", "album", null),
    ExtraRelease("Borrowed Staircase", "ep", 2023, onSpotify = true),
    ExtraRelease("Tram Lines", "ep", 2019),
    ExtraRelease("Signal Fires", "single", 2024),
    ExtraRelease("Postcard from Saltgrave", "single", 2022),
    ExtraRelease("Window Seasons", "album", 2015),
    ExtraRelease("Paper Harbour", "album", 2012),
    ExtraRelease("The Long Tram", "album", 2010),
    ExtraRelease("Glass Orchard", "album", 2008),
    ExtraRelease("Northern Attic", "album", 2005),
    ExtraRelease("Live at the Copper Harbour", "live", 2020),
    ExtraRelease("Small Studies, Collected", "compilation", 2019),
)
private val spotifyOnlyReleases = listOf(
    ExtraRelease("Lantern Weather", "album", 2025),
    ExtraRelease("Quiet Harbour", "single", 2025),
    ExtraRelease("Folded Maps", "ep", 2020),
    ExtraRelease(TITLE_TRACK_RELEASE, "single", 2021),
    ExtraRelease(TITLE_TRACK_RELEASE, "album", 2022, version = "Deluxe Edition"),
    ExtraRelease(TITLE_TRACK_RELEASE, "live", 2023, version = "Live in Ostrel"),
)

/* No album among them, so the first section of her page is another one with SoundCloud alone. */
private val soundcloudReleases = listOf(
    ExtraRelease("Kitchen Demos", "ep", 2018),
    ExtraRelease("Harbour Lights, Rough Mix", "single", 2017),
    ExtraRelease("Borrowed Staircase", "ep", 2023),
)
private const val TIDAL_LACKS = 2
private const val MANY_ALBUMS = 500
private const val MANY_ALBUMS_ID = 1_000
private const val MANY_SPOTIFY_RELEASES = 450
private val genreNames = listOf("Harbour jazz", "Folk", "Shanties", "Music for lighthouses and other tall buildings", "Pop", "Unheard of")
private const val TOP_TRACK_COUNT = 11
private const val SIMILAR_ARTISTS = 12
private const val SIMILAR_TRACKS = 12

/* The artist whose top tracks are ListenBrainz's, as Music Assistant 2.11 lists them when no provider of the artist
   has any: library tracks, and one known only by its MusicBrainz id, on an album known only by its own. */
private const val EXTERNAL_TOP_TRACK_ARTIST = "3"
internal const val EXTERNAL = "external"
private const val SPOTIFY_TOP_TRACK_AT = 2

private const val SEED = 2026
internal const val RECOMMENDATIONS = "recommendations"
internal const val MUSICBRAINZ = "musicbrainz"
internal const val DISCOVER = "discover://"
private const val ALBUM_COUNT = 60
private val albumsWithoutArt = setOf("8", "27", "52")

/* As the real server lists an album of local files: a placeholder for its format. The tracks of the
   first two have one, and the first is on Spotify too, which lists its own. */
private const val ALBUM_AT_TWO_SOURCES = "58"
private const val ALBUM_AT_TWO_SOURCES_ON_SPOTIFY = "sp-album-$ALBUM_AT_TWO_SOURCES"
private const val ALBUM_WITH_FORMATS_ON_TRACKS = "59"
private const val ALBUM_WITHOUT_FORMATS = "60"
private const val ARTIST_WITHOUT_ART = "18"
private const val ARTIST_WITH_WIDE_ART = "library://artist/6"
private const val STATION_WITHOUT_ART = "5"
private val trackCovers = mapOf("5" to Cover.WHITE, "6" to Cover.BLACK, "7" to Cover.RINGS, "8" to Cover.GRID, SHOWCASE_TRACK_ID to Cover.HARBOUR)
private const val TWO_DISC_ALBUM = "33"
internal const val ENDLESS_MIX = "radio_playlist://playlist/"
private const val ENDLESS_MIX_OWN = 5
private const val ENDLESS_MIX_SIMILAR = 20
private val sourceTypes = setOf("artist", "album", "playlist", "podcast", "audiobook")
private val uriPattern = Regex("([a-z0-9_-]+)://([a-z_]+)/(.+)")

class DevLibrary(big: Boolean = false, is210: Boolean = true, noSpoken: Boolean = false, tidal: Boolean = false) {
    private val random = Random(SEED)

    /* The uris of what was taken out of the library since the start, and what services have that was put in, by its id there. */
    private val removed = ConcurrentHashMap.newKeySet<String>()
    private val joined = ConcurrentHashMap<String, LibraryItem>()

    internal val artists: List<Artist> = (artistNames + GUEST_ARTIST).mapIndexed { i, name ->
        val id = "${i + 1}"
        val art = if (id == ARTIST_WITHOUT_ART) null else Art("artists/$id.png")
        if (id == RELEASES_ARTIST) Artist(id, name, art, RELEASES_ARTIST_SPOTIFY_ID, soundcloudId = RELEASES_ARTIST_SOUNDCLOUD_ID, tidalId = "td-artist-2".takeIf { tidal }) else Artist(id, name, art)
    }

    /* The generated library first, so the extra releases change none of its names, playlists or rows. */
    private val generatedAlbums: List<Album> = generateAlbums()
    private val generatedTracks: List<Track> = generateTracks(generatedAlbums, random)
    private val extraAlbums: List<Album> = libraryReleases.mapIndexed { i, release ->
        val id = "${ALBUM_COUNT + i + 1}"
        extraAlbum(id, release, LIBRARY, spotifyId = if (release.onSpotify) "sp-album-$id" else null)
    }

    private val manyAlbums: List<Album> = if (big) (1..MANY_ALBUMS).map(::manyAlbum) else emptyList()

    internal val albums: List<Album> = generatedAlbums + extraAlbums + manyAlbums
    internal val tracks: List<Track> =
        generatedTracks + generateTracks(extraAlbums + manyAlbums, Random(SEED + 100), firstId = generatedTracks.size + 1)

    /* Spotify's own item for the releases artist, as a provider row or search would show it. */
    private val spotifyArtist = Artist(RELEASES_ARTIST_SPOTIFY_ID, artist(RELEASES_ARTIST).name, Art("spotify/artists/$RELEASES_ARTIST_SPOTIFY_ID.png"), provider = SPOTIFY)

    private val manySpotifyReleases: List<ExtraRelease> =
        if (big) (1..MANY_SPOTIFY_RELEASES).map { ExtraRelease("Harbour Session $it", "single", 1971 + it % 30) } else emptyList()

    internal val spotifyAlbums: List<Album> = (spotifyOnlyReleases + manySpotifyReleases).mapIndexed { i, release ->
        val id = "sp-album-${901 + i}"
        extraAlbum(id, release, SPOTIFY, spotifyId = id)
    }
    internal val spotifyTracks: List<Track> = generateTracks(spotifyAlbums, Random(SEED + 200), idOf = { "sp-track-$it" })

    /* As Tidal, the one service here that gives each album a popularity and its day: most of her releases, as no service
       has them all. */
    private val tidalAlbums: List<Album> = if (tidal) (extraAlbums + spotifyAlbums).drop(TIDAL_LACKS).mapIndexed { i, album ->
        val day = "${album.year}-${(i * 5 % 12 + 1).toString().padStart(2, '0')}-${(i * 7 % 28 + 1).toString().padStart(2, '0')}T00:00:00"
        Album("td-${album.itemId}", album.name, album.artist, album.year, album.albumType, album.format, album.art, TIDAL, version = album.version, popularity = i * 37 % 89, released = day.takeIf { album.year != null })
            .also { copy -> copy.tracks += album.tracks }
    } else emptyList()

    private val soundcloudAlbums: List<Album> = soundcloudReleases.mapIndexed { i, release -> extraAlbum("sc-album-${901 + i}", release, SOUNDCLOUD, spotifyId = null) }
    private val soundcloudTracks: List<Track> = generateTracks(soundcloudAlbums, Random(SEED + 300), idOf = { "sc-track-$it" })

    private val externalTrack: Track = artist(EXTERNAL_TOP_TRACK_ARTIST).let { artist ->
        val album = Album("musicbrainz_albumid:7c1e5a52-0000-4000-8000-000000000001", "Rooms Above the Ferry Office", artist, null, "album", formats.first(), null, EXTERNAL)
        Track("musicbrainz_recordingid:7c1e5a52-0000-4000-8000-000000000002", "Last Boat to Velmora", artist, album, 1, 1, 31, null)
    }

    /* Spotify's own items for the library tracks it has too, as its playlists list them. */
    private val spotifyCopies: List<Track> = tracks.filter { it.spotifyId != null }.map { track ->
        Track(track.spotifyId!!, track.name, track.artist, spotifyCopy(track.album), track.discNumber, track.trackNumber, track.duration, track.art, track.spotifyId)
    }

    internal val playlists: MutableList<Playlist> = CopyOnWriteArrayList(playlistSpecs.mapIndexed { i, (name, size) ->
        val id = "${i + 1}"
        val order = Random(SEED + i)
        val picked = generateSequence { generatedTracks.shuffled(order) }.flatten().take(size).toList()
        Playlist(id, name, Art("playlists/$id.png"), picked, editable = id != READ_ONLY_PLAYLIST, owner = "casaamp-dev-$DEV_USERNAME".takeIf { id == OWNED_PLAYLIST && !is210 })
    } + listOf(
        Playlist("7", SLEEVELESS_PLAYLIST, null, generatedTracks.filter { it.art != null }.shuffled(Random(SEED + 7)).take(SLEEVELESS_SIZE)),
        Playlist("8", BARE_PLAYLIST, null, generatedTracks.filter { it.art == null }),
        Playlist("9", SPOTIFY_PLAYLIST, Art("playlists/9.png"), spotifyCopies + spotifyTracks.take(2)),
    ))

    /* As the real server: a track the playlist already has is left out without a word. */
    fun addToPlaylist(playlistId: String, uris: List<String>) {
        val playlist = playlist(playlistId)
        if (!playlist.editable) throw DevError(3, "Playlist ${playlist.name} is not editable")
        uris.flatMap(::resolve).filterIsInstance<Track>().forEach { track -> if (playlist.tracks.none { it.uri == track.uri }) playlist.tracks += track }
    }

    fun createPlaylist(name: String, madeAt: String = PLAYLISTS): String =
        "${playlists.size + 1}".also { playlists += Playlist(it, name, null, emptyList(), madeAt = madeAt) }

    /* Puts back what was taken out, or gives what a service has an id of the library's. Null when it is there already. */
    internal fun join(uri: String): JsonObject? {
        val (provider, mediaType, itemId) = partsOf(uri)
        val back = allOf("${mediaType}s").firstOrNull { it.uri in removed && provider != LIBRARY && it.isAt(provider, itemId) }
        if (back != null) {
            removed -= back.uri
            return fullJson(back)
        }
        if (joinedJson(mediaType, itemId, provider) != null || libraryItemOf(mediaType, itemId, provider) != null) return null
        if (provider == LIBRARY) throw DevError(2, "Item $uri not found")
        val id = "${JOINED_ID + joined.size}"
        joined[id] = find("${mediaType}s", itemId, provider)
        return joinedJson(mediaType, id)
    }

    /* As the real server, an artist goes with all albums and tracks, and an album with its tracks. Gives what went along. */
    internal fun leave(mediaType: String, itemId: String): List<JsonObject> {
        if (joined.remove(itemId) != null) return emptyList()
        val item = find("${mediaType}s", itemId)
        val dependents = when (item) {
            is Artist -> albums.filter { it.artist === item } + tracks.filter { it.artist === item }
            is Album -> item.tracks
            else -> emptyList()
        }
        return dependents.filter { it.uri !in removed }.map(::fullJson).also { removed += (dependents + item).map { it.uri } }
    }

    private fun LibraryItem.isAt(provider: String, itemId: String) = mappingsOf(this).any { it.instance == provider && (it.itemId ?: this.itemId) == itemId }

    /* The library's own item for something that a service has, by either id. */
    internal fun joinedJson(mediaType: String, itemId: String, provider: String = LIBRARY): JsonObject? = joined.entries
        .firstOrNull { (id, item) -> item.mediaType == mediaType && if (provider == LIBRARY) id == itemId else item.provider == provider && item.itemId == itemId }
        ?.let { (id, item) -> asJoined(item, fullJson(item), id) }

    private fun asJoined(item: LibraryItem, json: JsonObject, id: String) = JsonObject(
        json + mapOf(
            "item_id" to JsonPrimitive(id),
            "provider" to JsonPrimitive(LIBRARY),
            "uri" to JsonPrimitive("$LIBRARY://${item.mediaType}/$id"),
            "provider_mappings" to JsonArray((json["provider_mappings"] as JsonArray).map { JsonObject((it as JsonObject) + ("in_library" to JsonPrimitive(true))) }),
        ),
    )

    private fun keptJson(item: LibraryItem): JsonElement {
        val json = summaryJson(item)
        return joined.entries.firstOrNull { it.value === item }?.let { asJoined(item, json as JsonObject, it.key) } ?: json
    }

    /* The first plays a track of the library, the second one that only Spotify has, the third one that nobody has; the
       others do not say. */
    private val radioSongs = listOf(tracks[24], spotifyTracks.first()).map { RadioSong(it.artist.name, it.name, it) } +
        RadioSong("The Unrecorded", "Known to Nobody", track = null)

    internal val radios: List<Radio> = radioNames.mapIndexed { i, name ->
        val id = "${i + 1}"
        Radio(id, name, if (id == STATION_WITHOUT_ART) null else Art("radios/$id.png"), radioSongs.getOrNull(i))
    }

    internal val audiobooks: List<Audiobook> = devAudiobooks()
    internal val podcasts: List<Podcast> = devPodcasts()
    private val servicePodcasts: List<Podcast> = podcasts.map { it.atItsService() }
    private val episodes: List<Episode> = podcasts.flatMap { it.episodes }

    init {
        if (noSpoken) removed += (audiobooks + podcasts).map { it.uri }
    }

    /* The last one has nothing, and shows only to who asks for empty ones too. */
    internal val genres: List<Genre> = genreNames.mapIndexed { i, name ->
        fun <T : LibraryItem> some(items: List<T>, every: Int) = items.filterIndexed { at, _ -> at % every == i }
        val items = if (i == genreNames.lastIndex) emptyList() else some(artists, 6) + some(generatedAlbums, 7) + some(generatedTracks, 40) + some(playlists, 9) + some(radios, 8)
        Genre("${i + 1}", name, items)
    }

    /* Rows as the real server's, with their items in them. */
    fun genreOverview(itemId: String, limit: Int): JsonArray = JsonArray(
        (find("genres", itemId) as Genre).items.groupBy { it.mediaType }.map { (type, items) ->
            buildJsonObject {
                put("item_id", "genre_$type")
                put("provider", LIBRARY)
                put("name", "${type.replaceFirstChar(Char::uppercase)}s")
                put("media_type", "folder")
                put("items", JsonArray(items.take(limit).map { fullJson(it) }))
            }
        },
    )

    internal val bigPlaylist: Playlist get() = playlist(BIG_PLAYLIST)

    private val rows = listOf(
        Row(
            "recently_played", "Recently played", "mdi-motion-play",
            listOf(album("3"), artist("5"), playlist("2"), track("40"), podcasts.first(), album("12"), radio("1"), artist("7"),
                track("100"), album("33"), playlist("6"), playlist("7")),
        ),
        Row(
            "recently_added_albums", "Recently added albums", "mdi-album", generatedAlbums.takeLast(12).reversed(),
            all = generatedAlbums.reversed(), wire = ::summaryJson,
        ),
        Row(
            "random_artists", "Random artists", "mdi-account-music",
            listOf("7", "18", "2", "13", "21", "4", "10", "24", "15", "9").map(::artist) + spotifyArtist,
        ),
        Row("favorite_playlists", "Favorite playlists", "mdi-playlist-music", playlists),
        Row("favorite_radio", "Favorite radio stations", "mdi-radio", radios),
        Row("in_progress_items", "In progress", "mdi-motion-play", (audiobooks + episodes).filter { it.playedBefore }),
        Row(
            "most_played_tracks", "Most played tracks", "mdi-repeat",
            generatedTracks.filterIndexed { i, _ -> i % 37 == 0 }.take(10), enabledByDefault = false,
        ),
        Row("recent_favorite_tracks", "Recently favorited tracks", "mdi-heart", emptyList()),
        Row("random_albums", "Random albums", "mdi-album", generatedAlbums.filterIndexed { i, _ -> i % 6 == 1 }, enabledByDefault = false),
        Row("genres_and_moods", "Genres & moods", "mdi-shape", genres.take(4), enabledByDefault = false, provider = SPOTIFY, folders = listOf(folderJson(SPOTIFY, "new-releases", "New Releases", playable = true))),
        Row("artist_events", "Artist Events", "mdi-cake", artists.take(4), enabledByDefault = false, provider = MUSICBRAINZ, type = "timeline") { timelineJson(it as Artist) },
        Row("new_on_spotify", "New albums", "mdi-new-box", spotifyAlbums, enabledByDefault = false, provider = SPOTIFY),
    ) + if (is210) emptyList() else listOf(Row("latest_episodes", "Latest podcast episodes", "mdi-podcast", podcasts.mapNotNull { it.episodes.lastOrNull() }, wire = ::fullJson))

    internal val folders = DevBrowse(this)

    val flakyRowId: String = rows.filter { it.enabledByDefault }[1].itemId

    private val proxyIds: Set<String> =
        (artists + spotifyArtist + albums + tracks + spotifyAlbums + spotifyTracks + soundcloudAlbums + soundcloudTracks + playlists + radios + audiobooks + podcasts).mapNotNull { it.art?.proxyId }.toSet() +
            artists.mapNotNull { it.wideArt?.proxyId }

    fun hasImage(proxyId: String): Boolean = proxyId in proxyIds

    private val covers: Map<String, Cover> =
        tracks.mapNotNull { track -> trackCovers[track.itemId]?.let { cover -> track.art?.let { it.proxyId to cover } } }.toMap() +
            listOfNotNull(
                album("3").art?.let { it.proxyId to Cover.POSTER },
                artist("6").wideArt?.let { it.proxyId to Cover.GROUP },
                artist("5").art?.let { it.proxyId to Cover.PORTRAIT },
                artist("3").art?.let { it.proxyId to Cover.GROUP },
                playlist("2").art?.let { it.proxyId to Cover.NIGHT },
                album("12").art?.let { it.proxyId to Cover.LETTERING },
                artist("7").art?.let { it.proxyId to Cover.WHITE },
            )

    internal fun cover(proxyId: String): Cover = covers[proxyId] ?: Cover.GRADIENT

    fun recommendations(): JsonArray = JsonArray(rows.map(::rowJson))

    /* What was heard since the start, the last of it first. */
    private val heard = CopyOnWriteArrayList<LibraryItem>()

    internal fun heard(item: LibraryItem) {
        heard.removeIf { it.uri == item.uri }
        heard.add(0, item)
    }

    /* The newest episodes stay as they were found, as on the real server, also when their podcast is gone. */
    fun recommendationItems(provider: String, itemId: String): JsonArray =
        JsonArray(row(provider, itemId)?.let { row ->
            val items = if (itemId == "recently_played") (heard + row.items).distinctBy { it.uri } else row.items
            items.filter { it.uri !in removed }.map(row.wire) + row.folders
        }.orEmpty())

    /* As 2.11 lists `discover://<provider>/<row>`: the way back up, then the whole row. */
    fun browseRow(path: String): JsonArray {
        val (provider, itemId) = path.removePrefix(DISCOVER).split("/", limit = 2).takeIf { path.startsWith(DISCOVER) && it.size == 2 }
            ?: throw DevError(3, "The dev server has no list of all rows")
        return JsonArray(listOf(backJson("$DISCOVER$provider")) + row(provider, itemId)?.let { row -> row.all.filter { it.uri !in removed }.map(row.wire) }.orEmpty())
    }

    private fun row(provider: String, itemId: String) = rows.firstOrNull { it.itemId == itemId && it.provider == provider }

    /* `providers` leaves only those that come from one of these. */
    internal fun libraryItems(
        kind: String,
        limit: Int,
        offset: Int,
        orderBy: String,
        albumArtistsOnly: Boolean,
        shown: (LibraryItem) -> Boolean = { true },
        providers: List<String> = emptyList(),
        seed: Int? = null,
        refusesUnknownOrder: Boolean = true,
    ): JsonArray =
        JsonArray(ordered(kind, orderBy, albumArtistsOnly, shown, providers, seed, refusesUnknownOrder).drop(offset.coerceAtLeast(0)).take(limit.coerceAtLeast(0)).map(::keptJson))

    /* As 2.11: where each letter begins in the same list, "#" for anything but a letter, and nothing for another order. */
    internal fun letterIndex(kind: String, sortField: String?, descending: Boolean, albumArtistsOnly: Boolean, shown: (LibraryItem) -> Boolean = { true }, providers: List<String> = emptyList()): JsonArray {
        if (sortField != null && sortField !in setOf("name", "sort_name")) return JsonArray(emptyList())
        val letters = ordered(kind, "sort_name" + if (descending) "_desc" else "", albumArtistsOnly, shown, providers)
            .map { item -> item.sortName.first().takeIf { it in 'a'..'z' }?.uppercase() ?: "#" }
        return JsonArray(
            letters.distinct().map { letter ->
                buildJsonObject {
                    put("letter", letter)
                    put("offset", letters.indexOf(letter))
                }
            },
        )
    }

    private fun ordered(
        kind: String,
        orderBy: String,
        albumArtistsOnly: Boolean,
        shown: (LibraryItem) -> Boolean,
        providers: List<String>,
        seed: Int? = null,
        refusesUnknown: Boolean = true,
    ): List<LibraryItem> {
        val items = listed(kind, albumArtistsOnly).filter(shown)
            .filter { item -> providers.isEmpty() || mappingsOf(item).any { it.instance in providers } }
        return when (orderBy) {
            "random" -> items.shuffled(seed?.let(::Random) ?: Random)
            "sort_name" -> items.sortedBy { it.sortName }
            "sort_name_desc" -> items.sortedByDescending { it.sortName }
            "name" -> items.sortedBy { it.name }
            "name_desc" -> items.sortedByDescending { it.name }
            "timestamp_added_desc" -> items.sortedByDescending(::dateAdded)
            "play_count_desc" -> items.sortedByDescending(::playCount)
            "last_played_desc" -> items.sortedByDescending(::lastPlayed)
            "year_desc" -> items.map { it as? Album ?: throw unsupportedOrder(orderBy, kind) }.sortedByDescending { it.year ?: 0 }
            "album_artist_name" -> items.map { it as? Album ?: throw unsupportedOrder(orderBy, kind) }
                .sortedWith(compareBy<Album> { it.artist.name.lowercase() }.thenByDescending { it.year ?: 0 })
            "track_artist_name" -> items.map { it as? Track ?: throw unsupportedOrder(orderBy, kind) }
                .sortedWith(compareBy({ it.artist.name.lowercase() }, { it.name.lowercase() }))
            else -> if (refusesUnknown) throw unsupportedOrder(orderBy, kind) else items
        }
    }

    /* 2.11 refuses an order the list does not have; 2.10 left the list unsorted. */
    private fun unsupportedOrder(orderBy: String, kind: String) = DevError(3, "Sort key $orderBy is not supported for $kind")

    fun count(kind: String, albumArtistsOnly: Boolean): JsonPrimitive = JsonPrimitive(listed(kind, albumArtistsOnly).size)

    private fun listed(kind: String, albumArtistsOnly: Boolean): List<LibraryItem> = itemsOf(kind).filter { item ->
        !albumArtistsOnly || item !is Artist || albums.any { it.artist === item }
    }

    /* As the real server, a provider's id of an item in the library gets the library item. */
    fun get(kind: String, itemId: String, provider: String = LIBRARY): JsonObject =
        joinedJson(kind.removeSuffix("s"), itemId, provider) ?: fullJson(libraryItemOf(kind.removeSuffix("s"), itemId, provider) ?: find(kind, itemId, provider), deep = true)

    internal fun partsOf(uri: String) = uriPattern.matchEntire(uri)?.destructured ?: throw DevError(14, "Invalid uri: $uri")

    internal fun fullItem(uri: String): JsonObject = partsOf(uri).let { (provider, mediaType, itemId) -> fullJson(find("${mediaType}s", itemId, provider)) }

    /* The library's own item for one of its ids or for a service's. */
    internal fun libraryItemOf(mediaType: String, itemId: String, provider: String): LibraryItem? = when {
        provider == LIBRARY -> itemsOf("${mediaType}s").firstOrNull { it.itemId == itemId }
        provider == FILES && mediaType == "track" -> folders.trackAt(itemId)
        mediaType == "artist" -> artists.firstOrNull { it.spotifyId == itemId && it.uri !in removed }
        mediaType == "album" -> albums.firstOrNull { it.spotifyId == itemId && it.uri !in removed }
        mediaType == "track" -> tracks.firstOrNull { it.spotifyId == itemId && it.uri !in removed }
        provider == FILES && mediaType in setOf("audiobook", "podcast") -> itemsOf("${mediaType}s").firstOrNull { it.itemId == itemId }
        else -> null
    }

    /* As the real server, which plays the library's own item of a track where there is one. */
    internal fun asPlayed(media: Playable): Playable = libraryItemOf(media.mediaType, media.itemId, media.provider) as? Playable ?: media

    internal val likedAtStart: Set<String> =
        (listOf(artist("2"), artist("5"), album("3"), album("12"), playlist("2"), radio("1")) + generatedTracks.filterIndexed { i, _ -> i % 40 == 3 })
            .map { it.uri }.toSet()

    fun albumTracks(itemId: String, provider: String = LIBRARY): JsonArray =
        JsonArray((find("albums", itemId, provider) as Album).tracks.map { fullJson(it) })

    /* As the real server: the library's albums for the library item; a service's own listing for its artist id, Spotify's with
       its own copies of the albums that are also in the library; nothing from the files provider, which has no
       artist albums listing. */
    fun artistAlbums(itemId: String, provider: String = LIBRARY): JsonArray = JsonArray(
        when (provider) {
            LIBRARY -> artist(itemId).let { artist -> albums.filter { it.artist === artist && it.uri !in removed } }
            SPOTIFY -> artists.firstOrNull { it.spotifyId == itemId }?.let { artist ->
                (albums.filter { it.artist === artist && it.spotifyId != null }.map(::spotifyCopy) + spotifyAlbums.filter { it.artist === artist })
                    .sortedByDescending { it.year }
            }.orEmpty()
            SOUNDCLOUD -> soundcloudAlbums.filter { it.artist.soundcloudId == itemId }
            TIDAL -> tidalAlbums.filter { it.artist.tidalId == itemId }
            else -> emptyList()
        }.map { fullJson(it) },
    )

    /* As the real server: what each service has under the same name by the same artist, less the album's own copies. */
    fun albumVersions(itemId: String, provider: String = LIBRARY): JsonArray {
        val album = find("albums", itemId, provider) as Album
        val own = mappingsOf(album).map { it.instance to (it.itemId ?: album.itemId) }
        val listed = albums.filter { it.spotifyId != null }.map(::spotifyCopy) + spotifyAlbums + soundcloudAlbums
        return JsonArray(listed.filter { it.name == album.name && it.artist === album.artist && it.provider to it.itemId !in own }.map { fullJson(it) })
    }

    /* As the real server: what each service has under the same name by the same artist. */
    private fun atServices(track: Track): List<Track> = (spotifyTracks + soundcloudTracks).filter { it.name == track.name && it.artist === track.artist }

    fun trackVersions(itemId: String, provider: String = LIBRARY): JsonArray =
        track(itemId, provider).let { track -> JsonArray((atServices(track) - track).map { fullJson(it) }) }

    /* As the real server: one album of each name and version, the library's first. */
    fun trackAlbums(itemId: String, provider: String = LIBRARY): JsonArray {
        val track = track(itemId, provider)
        val named = tracks.filter { it.name == track.name && it.artist === track.artist } + atServices(track)
        return JsonArray(named.map { it.album }.distinctBy { it.name to it.version }.map { fullJson(it) })
    }

    /* Only a service knows any, so only the tracks of an artist on Spotify have them. */
    fun similarTracks(itemId: String, provider: String = LIBRARY): JsonArray {
        val track = track(itemId, provider)
        val similar = if (track.artist.spotifyId != null) (tracks - track).shuffled(Random(itemId.hashCode())).take(SIMILAR_TRACKS) else emptyList()
        return JsonArray(similar.map { fullJson(it) })
    }

    /* What the server's top tracks of a library artist give: Spotify's ranking, each resolved to its library track
       where there is one, so one track here is only on Spotify. Artists Spotify does not know have none, except the
       one with ListenBrainz's ranking. */
    fun topTracks(itemId: String, provider: String = LIBRARY, withExternal: Boolean = true): JsonArray {
        if (withExternal && provider == LIBRARY && itemId == EXTERNAL_TOP_TRACK_ARTIST) {
            return JsonArray((tracksBy(externalTrack.artist).take(3) + externalTrack).map { fullJson(it) })
        }
        val artist = if (provider == LIBRARY) artist(itemId) else artists.firstOrNull { it.spotifyId == itemId }
        if (artist?.spotifyId == null) return JsonArray(emptyList())
        val ranked = tracksBy(artist).sortedBy { (it.itemId.toInt() * 7_919) % 1_009 }.take(TOP_TRACK_COUNT).toMutableList<Playable>()
        spotifyTracks.firstOrNull { it.artist === artist }?.let { ranked.add(SPOTIFY_TOP_TRACK_AT, it) }
        return JsonArray(ranked.map { fullJson(it) })
    }

    fun appearsOn(itemId: String, provider: String): JsonArray = JsonArray(
        if (provider != LIBRARY) {
            emptyList()
        } else {
            tracksBy(artist(itemId)).map { it.album }.distinct().filter { it.artist !== artist(itemId) }.sortedByDescending { it.year ?: 0 }.map(::summaryJson)
        },
    )

    /* Half of the artists have some, as if only theirs were known to a music service. */
    fun similarArtists(itemId: String, provider: String): JsonArray {
        val known = provider == LIBRARY && itemId.toInt() % 2 == 0
        val similar = if (known) (artists - artist(itemId) + spotifyArtist).shuffled(Random(itemId.toInt())).take(SIMILAR_ARTISTS) else emptyList()
        return JsonArray(similar.map { fullJson(it) })
    }

    fun artistTracks(itemId: String): JsonArray = JsonArray(tracksBy(artist(itemId)).map { fullJson(it) })

    fun playlistTracks(itemId: String): JsonArray =
        JsonArray(playlist(itemId).tracks.mapIndexed { i, track -> fullJson(track, position = i + 1) })

    /* `providers` are named by instance id or domain; null is all of them and the library. Each takes its turn, then what
       the library has comes first. A provider's items here are the ones the library does not have. */
    fun search(query: String, mediaTypes: List<String>?, limit: Int, providers: List<String>? = null): JsonObject {
        fun asked(provider: String) = providers == null || provider in providers || provider.removeSuffix("--dev") in providers
        val needle = query.trim().lowercase()
        fun group(mediaType: String, items: List<LibraryItem>): JsonArray {
            if (needle.isEmpty() || (mediaTypes != null && mediaType !in mediaTypes)) return JsonArray(emptyList())
            val found = items.filter { needle in it.name.lowercase() && asked(it.provider) && it.uri !in removed }.groupBy { it.provider }.values
            val inTurns = (0 until limit).flatMap { turn -> found.mapNotNull { it.getOrNull(turn) } }.take(limit)
            return JsonArray(inTurns.sortedByDescending { it.inLibrary }.map { fullJson(it) })
        }
        val none = JsonArray(emptyList())
        return buildJsonObject {
            put("artists", group("artist", artists))
            put("albums", group("album", albums + spotifyAlbums + soundcloudAlbums))
            put("genres", none)
            put("tracks", group("track", tracks + spotifyTracks + soundcloudTracks))
            put("playlists", group("playlist", playlists))
            put("radio", group("radio", radios))
            put("audiobooks", group("audiobook", audiobooks))
            put("podcasts", group("podcast", podcasts + servicePodcasts.filter { libraryItemOf("podcast", it.itemId, FILES) == null }))
            put("sound_effects", none)
        }
    }

    fun trackLyrics(track: JsonObject): JsonArray {
        val itemId = (track["item_id"] as? JsonPrimitive)?.content ?: throw DevError(3, "Missing argument: track")
        val found = storedLyrics[itemId] ?: lookedUpLyrics[itemId]
        return JsonArray(listOf(found?.plain, found?.lrc).map(::JsonPrimitive))
    }

    /* The real server's endless mix goes on for as long as it plays; this one is a single batch. */
    private fun endlessMix(seed: String): List<Playable> {
        val order = Random(seed.hashCode())
        val own = resolve(seed).shuffled(order).take(ENDLESS_MIX_OWN)
        return own + tracks.filter { it !in own }.shuffled(order).take(ENDLESS_MIX_SIMILAR)
    }

    /* As the real server's `sources`: only what holds other items, and a mix under the name and id its provider makes up. */
    internal fun sourceOf(uri: String): LibraryItem? {
        val seed = uri.removePrefix(ENDLESS_MIX)
        val (provider, mediaType, itemId) = partsOf(seed)
        if (seed == uri && mediaType !in sourceTypes) return null
        val item = find("${mediaType}s", itemId, provider)
        return if (seed == uri) item else Playlist(seed, "${item.name} Endless Mix", item.art, emptyList(), editable = false, provider = ENDLESS_MIX.substringBefore("://"))
    }

    internal fun resolve(uri: String): List<Playable> {
        if (uri.startsWith(ENDLESS_MIX)) return endlessMix(uri.removePrefix(ENDLESS_MIX))
        folders.playable(uri)?.let { return it.flatMap(::resolve) }
        val (provider, mediaType, itemId) = uriPattern.matchEntire(uri)?.destructured
            ?: throw DevError(14, "Invalid uri: $uri")
        if (provider == SPOTIFY || provider == SOUNDCLOUD) {
            return when (mediaType) {
                "album" -> (find("albums", itemId, provider) as Album).tracks
                "track" -> listOf(find("tracks", itemId, provider) as Track)
                else -> throw DevError(2, "Item $uri not found")
            }
        }
        if (uri == externalTrack.uri) return listOf(externalTrack)
        if (provider == FILES && mediaType == "podcast_episode") return listOf(episode(itemId))
        if (provider == FILES && mediaType == "podcast") return podcast(itemId, FILES).episodes
        if (provider == FILES && mediaType == "track") return listOf(folders.trackAt(itemId) ?: throw DevError(2, "Item $uri not found"))
        if (provider != LIBRARY) throw DevError(2, "Item $uri not found")
        return when (mediaType) {
            "artist" -> tracksBy(artist(itemId))
            "album" -> album(itemId).tracks
            "playlist" -> playlist(itemId).tracks
            "genre" -> (find("genres", itemId) as Genre).items.filterIsInstance<Track>()
            "track" -> listOf(track(itemId))
            "radio" -> listOf(radio(itemId))
            "audiobook" -> listOf(find("audiobooks", itemId) as Audiobook)
            "podcast" -> podcast(itemId, LIBRARY).episodes
            else -> throw DevError(13, "Can not play $uri")
        }
    }

    private fun tracksBy(artist: Artist) = tracks.filter { it.artist === artist }

    private fun itemsOf(kind: String): List<LibraryItem> = allOf(kind).filter { it.uri !in removed } + joined.values.filter { "${it.mediaType}s" == kind }

    private fun allOf(kind: String): List<LibraryItem> = when (kind) {
        "artists" -> artists
        "albums" -> albums
        "tracks" -> tracks
        "playlists" -> playlists
        "radios" -> radios
        "audiobooks" -> audiobooks
        "podcasts" -> podcasts
        "genres" -> genres.filter { it.items.isNotEmpty() }
        else -> throw DevError(12, "Invalid command: music/$kind")
    }

    private fun find(kind: String, itemId: String, provider: String = LIBRARY): LibraryItem {
        if (provider == LIBRARY) joined[itemId]?.takeIf { "${it.mediaType}s" == kind }?.let { return it }
        val items = when (provider) {
            LIBRARY -> itemsOf(kind)
            SPOTIFY -> when (kind) {
                "albums" -> spotifyAlbums
                "tracks" -> spotifyTracks + spotifyCopies
                else -> emptyList()
            }
            TIDAL -> if (kind == "albums") tidalAlbums else emptyList()
            SOUNDCLOUD -> when (kind) {
                "albums" -> soundcloudAlbums
                "tracks" -> soundcloudTracks
                else -> emptyList()
            }
            FILES -> servicePodcasts.takeIf { kind == "podcasts" }.orEmpty()
            else -> emptyList()
        }
        return items.firstOrNull { it.itemId == itemId } ?: throw DevError(2, "Item $itemId not found in $kind of $provider")
    }

    private fun spotifyCopy(album: Album) =
        Album(album.spotifyId!!, album.name, album.artist, album.year, album.albumType, album.format, album.art, SPOTIFY, album.spotifyId)

    private fun extraAlbum(id: String, release: ExtraRelease, provider: String, spotifyId: String?) = Album(
        itemId = id,
        name = release.title,
        artist = artist(RELEASES_ARTIST),
        year = release.year,
        albumType = release.albumType,
        format = formats[id.hashCode().mod(formats.size)],
        art = Art(if (provider == LIBRARY) "albums/$id.png" else "${provider.removeSuffix("--dev")}/albums/$id.png"),
        provider = provider,
        spotifyId = spotifyId,
        version = release.version,
    )

    /* Across the letters, with a few that start with a digit. */
    private fun manyAlbum(n: Int): Album {
        val name = "${places[n % places.size]} ${nouns[n % nouns.size]}"
        return Album(
            itemId = "${MANY_ALBUMS_ID + n}",
            name = if (n % 25 == 0) "$n Nights in $name" else "${('A'..'Z').elementAt(n % 26)}${adjectives[n % adjectives.size].lowercase()} $name $n",
            artist = artists[n % artistNames.size],
            year = 1971 + n % 56,
            albumType = "single",
            format = formats[n % formats.size],
            art = Art("albums/${MANY_ALBUMS_ID + n}.png"),
        )
    }

    private fun artist(itemId: String) = find("artists", itemId) as Artist

    private fun album(itemId: String) = find("albums", itemId) as Album

    private fun track(itemId: String, provider: String = LIBRARY) = find("tracks", itemId, provider) as Track

    private fun playlist(itemId: String) = find("playlists", itemId) as Playlist

    private fun podcast(itemId: String, provider: String) = (libraryItemOf("podcast", itemId, provider) ?: find("podcasts", itemId, provider)) as Podcast

    internal fun spoken(itemId: String, mediaType: String): Spoken? = when (mediaType) {
        "audiobook" -> audiobooks.firstOrNull { it.itemId == itemId }
        "podcast_episode" -> episode(itemId)
        else -> null
    }

    private fun episode(itemId: String) = episodes.firstOrNull { it.itemId == itemId } ?: throw DevError(2, "Item $itemId not found in episodes")

    /* As the service lists them, oldest first here; 2.11 sorts them, the newest first. */
    fun podcastEpisodes(itemId: String, provider: String, newestFirst: Boolean): JsonArray =
        JsonArray(podcast(itemId, provider).episodes.let { if (newestFirst) it.reversed() else it }.map { fullJson(it, position = it.position) })

    private fun radio(itemId: String) = find("radios", itemId) as Radio

    private fun generateAlbums(): List<Album> {
        val titles = mutableSetOf<String>()
        return (1..ALBUM_COUNT).map { n ->
            val id = "$n"
            val fixed = fixedAlbums[n]
            val title = fixed?.title
                ?: generateSequence { albumTitle() }.first { it !in titles && fixedAlbums.values.none { f -> f.title == it } }
            titles += title
            val roll = random.nextInt(100)
            val albumType = when {
                fixed != null -> "album"
                roll < 8 -> "compilation"
                roll < 18 -> "single"
                roll < 30 -> "ep"
                else -> "album"
            }
            Album(
                itemId = id,
                name = title,
                artist = artists[fixed?.artistIndex ?: ((n - 1) % artistNames.size)],
                year = random.nextInt(1971, 2027),
                albumType = albumType,
                format = formats[random.nextInt(formats.size)],
                art = if (id in albumsWithoutArt) null else Art("albums/$id.png"),
                spotifyId = if (id == ALBUM_AT_TWO_SOURCES) ALBUM_AT_TWO_SOURCES_ON_SPOTIFY else null,
            )
        }
    }

    private fun generateTracks(
        albums: List<Album>,
        random: Random,
        firstId: Int = 1,
        idOf: (Int) -> String = { "$it" },
    ): List<Track> {
        var next = firstId
        return albums.flatMap { album ->
            val count = when (album.albumType) {
                "single" -> 4
                "ep" -> random.nextInt(4, 7)
                "compilation" -> random.nextInt(10, 13)
                else -> random.nextInt(7, 13)
            }
            (1..count).map { number ->
                val id = idOf(next++)
                val title = when {
                    number == 1 && fixedAlbums.values.any { it.title == album.name } -> album.name
                    else -> trackTitle().let { if (number == 1 && album.name == TITLE_TRACK_RELEASE) album.name else it }
                }
                val artist = when {
                    album.albumType != "compilation" || album.artist.itemId == RELEASES_ARTIST -> album.artist
                    number == GUEST_TRACK_NUMBER -> artists.last()
                    else -> artists[random.nextInt(artistNames.size)]
                }
                val firstDiscSize = if (album.itemId == TWO_DISC_ALBUM) count / 2 else count
                val disc = if (number > firstDiscSize) 2 else 1
                val trackNumber = if (disc == 2) number - firstDiscSize else number
                val duration = random.nextInt(25, 41).let { songLengths[id] ?: it }
                val art = album.art?.let { Art(if (album.inLibrary) "tracks/$id.png" else "${album.provider.removeSuffix("--dev")}/tracks/$id.png") }
                Track(id, title, artist, album, disc, trackNumber, duration, art, spotifyId = if (album.itemId == ALBUM_AT_TWO_SOURCES) "sp-track-$ALBUM_AT_TWO_SOURCES-$number" else null)
                    .also(album.tracks::add)
            }
        }
    }

    private fun albumTitle(): String {
        val adjective = adjectives.random(random)
        val noun = nouns.random(random)
        val place = places.random(random)
        return when (random.nextInt(8)) {
            0 -> "$adjective ${plural(noun)}"
            1 -> "${plural(noun)} of $place"
            2 -> "Songs from $place"
            3 -> "$adjective Hours in $place"
            4 -> "The $noun Sessions"
            5 -> place
            6 -> "Live at the $adjective $noun"
            else -> "$adjective $noun"
        }
    }

    private fun plural(noun: String) = if (noun.endsWith("ry")) noun.dropLast(1) + "ies" else noun + "s"

    private fun trackTitle(): String {
        val adjective = adjectives.random(random)
        val noun = nouns.random(random)
        val place = places.random(random)
        return when (random.nextInt(41)) {
            0 -> longTrackTitles.random(random)
            in 1..12 -> "$adjective $noun"
            in 13..17 -> "The $noun"
            in 18..23 -> "$noun in $place"
            in 24..27 -> "$adjective $noun (Reprise)"
            in 28..31 -> "Waltz for a $adjective $noun"
            in 32..35 -> "$noun Song"
            in 36..38 -> "Leaving $place"
            else -> "Under the $adjective $noun"
        }
    }
}
