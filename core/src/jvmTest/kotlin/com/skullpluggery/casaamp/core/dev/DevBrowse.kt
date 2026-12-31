package com.skullpluggery.casaamp.core.dev

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val PATH_START = "://"
private const val FOLDER_URI = "://folder/"
private const val ARTIST_FOLDERS = 4
private const val EMPTY_FOLDER = "Empty Crate"
private const val LONG_FOLDER = "Loose Takes"
private const val LONG_FOLDER_SIZE = 240

/* What each provider offers as folders: files by artist and album, Spotify's own lists, and stations by popularity. */
internal class DevBrowse(library: DevLibrary) {
    private val files: Map<String, Track> =
        library.artists.take(ARTIST_FOLDERS).flatMap { artist -> library.albums.filter { it.artist === artist } }
            .flatMap { album -> album.tracks.map { "${album.artist.name}/${album.name}/${fileName(it, it.discNumber * 100 + it.trackNumber)}" to it } }.toMap() +
            library.tracks.take(LONG_FOLDER_SIZE).mapIndexed { i, track -> "$LONG_FOLDER/${fileName(track, 1_000 + i)}" to track } +
            ("Untitled Tape.flac" to library.tracks[LONG_FOLDER_SIZE])

    /* The subfolders and files of each folder, as a file browser sorts them. */
    private val fileFolders: Map<String, List<JsonObject>> = buildMap {
        val folders = files.keys.flatMap { path -> path.parents() }.toSet() + EMPTY_FOLDER
        (folders + "").forEach { parent ->
            val subfolders = folders.filter { it.parent() == parent }.sorted().map { folderJson(FILES, it, it.substringAfterLast('/'), playable = true) }
            put(parent, subfolders + files.keys.filter { it.parent() == parent }.sorted().map(::fileJson))
        }
    }

    private val spotify: Map<String, List<JsonObject>> = mapOf(
        "" to listOf(folderJson(SPOTIFY, "albums", "Albums"), folderJson(SPOTIFY, "new-releases", "New Releases", playable = true)),
        "albums" to library.albums.filter { it.spotifyId != null }.map { fullJson(it) },
        "new-releases" to library.spotifyAlbums.map { fullJson(it) },
    )

    private val radio: Map<String, List<JsonObject>> = mapOf(
        "" to listOf(folderJson(RADIO, "popularity", "By popularity"), folderJson(RADIO, "category", "By category")),
        "popularity" to listOf(folderJson(RADIO, "popularity/votes", "By votes", id = "votes")),
        "popularity/votes" to library.radios.map { fullJson(it) },
        "category" to emptyList(),
    )

    private val providers = mapOf(FILES to fileFolders, SPOTIFY to spotify, RADIO to radio)

    fun trackAt(path: String): Track? = files[path]

    fun root(unloaded: Set<String>): JsonArray = JsonArray(
        providers.keys.filter { it !in unloaded }.map { instance ->
            JsonObject(folderJson(instance, "", nameOfProvider(instance), id = "root") + ("provider" to JsonPrimitive(instance.substringBefore("--"))) + ("uri" to JsonPrimitive("$instance://")))
        },
    )

    /* The way back up, then what is in the folder. A provider that is not loaded has only the way back to the start. */
    fun list(path: String, unloaded: Set<String>): JsonArray {
        val (instance, folder) = path.split(PATH_START, limit = 2).takeIf { it.size == 2 } ?: throw DevError(999, "not enough values to unpack")
        if (!hasProvider(instance, unloaded)) return JsonArray(listOf(rootJson()))
        val listed = providers[instance]?.get(folder) ?: throw DevError(999, "Invalid subpath")
        val back = if (folder.isEmpty()) rootJson() else JsonObject(backJson("$instance://${folder.parent()}") + ("provider" to JsonPrimitive(instance)))
        return JsonArray(listOf(back) + listed)
    }

    /* The uris of what plays in the folder of a `<instance>://folder/<folder>`, at any depth. 2.10 plays only tracks. */
    fun playable(uri: String): List<String>? {
        val (instance, folder) = uri.split(FOLDER_URI, limit = 2).takeIf { it.size == 2 } ?: return null
        val listed = providers[instance]?.get(folder) ?: throw DevError(2, "Folder $uri could not be found")
        return listed.filter { (it["is_playable"] as JsonPrimitive).booleanOrNull == true }
            .map { (it.getValue("uri") as JsonPrimitive).contentOrNull.orEmpty() }
            .flatMap { playable(it) ?: listOf(it) }
    }
}

private fun fileName(track: Track, number: Int) = "$number ${track.name.replace("/", "-")}.flac"

private fun String.parent(): String = substringBeforeLast('/', missingDelimiterValue = "")

private fun String.parents(): List<String> = generateSequence(parent()) { it.parent() }.takeWhile { it.isNotEmpty() }.toList()

internal fun folderJson(instance: String, folder: String, name: String, playable: Boolean = false, id: String = folder) = buildJsonObject {
    put("item_id", id)
    put("provider", instance)
    put("name", name)
    put("version", "")
    put("sort_name", name.lowercase())
    put("uri", "$instance$FOLDER_URI$id")
    putJsonArray("external_ids") {}
    put("is_playable", playable)
    put("media_type", "folder")
    put("path", "$instance$PATH_START$folder")
    put("image", JsonNull)
}

/* A file is listed by its name alone. */
private fun fileJson(path: String): JsonObject = buildJsonObject {
    val name = path.substringAfterLast('/')
    put("item_id", path)
    put("provider", FILES)
    put("name", name)
    put("version", "")
    put("sort_name", name.lowercase())
    put("uri", "$FILES://track/$path")
    putJsonArray("external_ids") {}
    put("is_playable", true)
    put("media_type", "track")
    put("available", true)
    put("image", JsonNull)
    put("year", JsonNull)
}
