package com.skullpluggery.casaamp.core.dev

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate

internal const val LIBRARY = "library"
internal const val IMAGE_PROVIDER = "dev_library"
private const val STREAM_SERVER = "http://127.0.0.1:8097"

internal fun playerJson(player: Speaker, queue: Queue, groupVolume: Int, canGroupWith: List<String>, is210: Boolean): JsonObject {
    val item = queue.current
    val state = if (player.available) queue.state else State.IDLE
    val active = player.available && item != null && state != State.IDLE
    return buildJsonObject {
        put("player_id", player.playerId)
        put("provider", player.provider)
        put("type", player.type)
        put("name", player.name)
        put("display_name", player.name)
        put("available", player.available)
        putJsonObject("device_info") {
            put("model", "Dev Speaker")
            put("manufacturer", "CasaAmp Dev")
            put("software_version", "1.0.0")
            put("model_id", JsonNull)
            put("manufacturer_id", JsonNull)
            putJsonObject("identifiers") { put("uuid", player.playerId) }
            put("mac_address", JsonNull)
            put("ip_address", "127.0.0.1")
        }
        putJsonArray("supported_features") { player.features.forEach(::add) }
        put("playback_state", state.wire)
        put("state", state.wire)
        put("elapsed_time", if (active) JsonPrimitive(queue.elapsed) else JsonNull)
        put("elapsed_time_last_updated", if (active) JsonPrimitive(queue.lastUpdated) else JsonNull)
        put("powered", true)
        put("volume_level", player.volume)
        put("volume_muted", player.muted)
        putJsonArray("group_members") { player.groupMembers.forEach(::add) }
        putJsonArray("group_childs") { player.groupMembers.forEach(::add) }
        putJsonArray("static_group_members") {}
        putJsonArray("can_group_with") { canGroupWith.forEach(::add) }
        put("synced_to", player.syncedTo)
        put("active_sound_mode", JsonNull)
        putJsonArray("sound_mode_list") {}
        putJsonArray("options") {}
        put("active_source", player.activeSource)
        putJsonArray("source_list") {
            addJsonObject {
                put("id", player.playerId)
                put("name", "Music Assistant Queue")
                put("passive", false)
                put("can_play_pause", true)
                put("can_seek", true)
                put("can_next_previous", true)
                put("can_shuffle", true)
                put("can_repeat", true)
                put("shuffle_enabled", JsonNull)
                put("repeat_mode", JsonNull)
                put("account_id", JsonNull)
            }
        }
        put("active_group", JsonNull)
        put("current_media", if (active) currentMediaJson(queue, item) else JsonNull)
        put("enabled", true)
        put("hide_in_ui", player.hideInUi)
        putJsonArray("hide_player_in_ui") {
            (if (player.hideInUi) listOf("always") else listOf("when_unavailable", "when_synced", "when_group_active"))
                .forEach(::add)
        }
        put("private", player.private)
        put("expose_to_ha", !player.private)
        put("icon", "speaker")
        put("group_volume", groupVolume)
        put("group_volume_muted", JsonNull)
        putJsonObject("extra_attributes") {}
        putJsonObject("extra_data") {}
        put("power_control", "none")
        put("volume_control", "native")
        put("mute_control", "native")
        putJsonArray("output_protocols") {
            player.protocol?.let { name ->
                addJsonObject {
                    put("output_protocol_id", protocolId(player))
                    put("name", name)
                    put("protocol_domain", name.lowercase())
                    put("is_native", false)
                    put("priority", 10)
                    put("available", true)
                    put("derived_from", JsonNull)
                }
            }
        }
        put("active_output_protocol", if (active && player.protocol != null) JsonPrimitive(protocolId(player)) else JsonNull)
        put("needs_setup", false)
        put("setup_reason", JsonNull)
        put("has_setup_flow", false)
        put("sleep_timer_expires_at", sleepExpiry(player, queue))
        if (!is210) put("sleep_timer_mode", if (player.sleepsAtEnd) "end_of_item" else if (player.sleeps) "duration" else null)
        put("active_source_audio", JsonNull)
    }
}

internal fun playerConfigJson(player: Speaker, enabled: Boolean) = buildJsonObject {
    putJsonObject("values") { if (enabled) player.channels.forEach { (key, value) -> put(key, channelsEntryJson(key, value)) } }
    put("provider", player.provider)
    put("player_id", player.playerId)
    put("enabled", enabled)
    put("name", player.customName)
    put("default_name", player.name)
    put("player_type", player.type)
}

/* As far as the app reads them: a queue follows the settings of all queues until it has its own. */
internal fun queueConfigJson(queueId: String, normalisation: String) = buildJsonObject {
    putJsonObject("values") {
        put("volume_normalization", choiceEntryJson("volume_normalization", normalisation, default = "global", "enabled", "disabled", "global"))
        put("crossfade_mode", choiceEntryJson("crossfade_mode", "global", default = "global", "standard_crossfade", "smart_crossfade", "global"))
    }
    put("queue_id", queueId)
}

internal fun coreQueuesConfigJson(crossfadeSeconds: Int) = buildJsonObject {
    putJsonObject("values") {
        put("volume_normalization", choiceEntryJson("volume_normalization", "enabled", default = "enabled", "enabled", "disabled"))
        put("crossfade_mode", choiceEntryJson("crossfade_mode", "standard_crossfade", default = "standard_crossfade", "standard_crossfade", "smart_crossfade"))
        putJsonObject("crossfade_duration") {
            put("key", "crossfade_duration")
            put("type", "integer")
            put("default_value", 8)
            putJsonArray("range") {
                add(1)
                add(15)
            }
            put("value", crossfadeSeconds)
        }
    }
    put("domain", "player_queues")
}

private fun choiceEntryJson(key: String, value: String, default: String, vararg options: String) = buildJsonObject {
    put("key", key)
    put("type", "string")
    put("default_value", default)
    putJsonArray("options") { options.forEach { addJsonObject { put("value", it) } } }
    put("value", value)
}

internal const val OUTPUT_CHANNELS = "output_channels"

private val channelOptions = mapOf(
    "stereo" to "Stereo (both channels)",
    "left" to "Left channel only",
    "right" to "Right channel only",
    "mono" to "Mono (both channels)",
)

private fun channelsEntryJson(key: String, value: String) = buildJsonObject {
    put("key", key)
    put("type", "string")
    put("default_value", "stereo")
    put("required", true)
    putJsonArray("options") {
        channelOptions.forEach { (option, title) ->
            addJsonObject {
                put("value", option)
                put("title", title)
                put("disabled", false)
            }
        }
    }
    put("hidden", false)
    put("read_only", false)
    put("category", "protocol_generic")
    put("requires_reload", true)
    put("advanced", true)
    put("label", "Output channel mode")
    put("value", value)
}

internal fun protocolId(playerId: String) = "$playerId-protocol"

private fun protocolId(player: Speaker) = protocolId(player.playerId)

/* A timer for the end of the track has a time only while the track plays. */
internal fun sleepExpiry(player: Speaker, queue: Queue): JsonPrimitive {
    val left = queue.current?.media?.duration?.minus(queue.elapsed)
    val at = if (player.sleepsAtEnd) left?.takeIf { queue.state == State.PLAYING }?.plus(queue.lastUpdated) else player.sleepsAt
    return at?.let(::JsonPrimitive) ?: JsonNull
}

private fun currentMediaJson(queue: Queue, item: Item) = buildJsonObject {
    val media = item.media
    val track = media as? Track
    val song = (media as? Radio)?.song
    val spokenBy = (media as? Audiobook)?.author ?: (media as? Episode)?.podcast?.name
    put("uri", media.uri)
    put("media_type", media.mediaType)
    put("title", song?.title ?: media.name)
    put("artist", song?.artist ?: track?.artist?.name ?: spokenBy)
    put("album", track?.album?.name)
    put("album_artist", track?.album?.artist?.name)
    put("image_url", media.art?.let { "$STREAM_SERVER/imageproxy/${it.proxyId}?size=512&fmt=jpeg" })
    put("duration", wireSeconds(media))
    put("source_id", queue.queueId)
    put("queue_item_id", item.queueItemId)
    put("elapsed_time", queue.elapsed.toInt())
    put("elapsed_time_last_updated", queue.lastUpdated)
}

/* Real servers send whatever number a provider gave, so some tracks go out as 30.4 or 30.0, never only 30. */
private fun wireSeconds(media: Playable): JsonPrimitive {
    val seconds = media.duration ?: return JsonNull
    return when ((media as? Track)?.trackNumber?.rem(3)) {
        1 -> JsonPrimitive(seconds + 0.4)
        2 -> JsonPrimitive(seconds.toDouble())
        else -> JsonPrimitive(seconds)
    }
}

internal fun queueJson(queue: Queue, owner: Speaker, processing: Processing, is210: Boolean): JsonObject {
    val current = queue.current
    val nextIndex = queue.currentIndex?.plus(1)
    val next = nextIndex?.let(queue.items::getOrNull)
    return buildJsonObject {
        put("queue_id", queue.queueId)
        put("active", owner.syncedTo == null && current != null)
        put("display_name", owner.name)
        put("available", owner.available)
        put("items", queue.items.size)
        put("shuffle_enabled", queue.shuffle)
        put("repeat_mode", queue.repeat)
        put("crossfade_enabled", queue.crossfade)
        put("autoplay_enabled", queue.autoplays(is210))
        put("dont_stop_the_music_enabled", queue.autoplays(is210))
        put("overlay_enabled", queue.ambientSound)
        put("overlay_source", JsonNull)
        put("overlay_volume", 100)
        put("smart_fades_active", false)
        put("smart_shuffle_active", false)
        put("current_index", queue.currentIndex)
        put("index_in_buffer", if (queue.state == State.PLAYING) queue.currentIndex else null)
        put("ended", queue.ended)
        put("elapsed_time", queue.elapsed)
        put("elapsed_time_last_updated", queue.lastUpdated)
        put("playback_speed", current?.speed ?: 1.0)
        put("state", queue.state.wire)
        put("current_item", current?.let { itemJson(queue.queueId, it, queue.currentIndex!!, outputPlayerIds(owner).takeIf { queue.state != State.IDLE }, processing, is210) } ?: JsonNull)
        put("next_item", next?.let { itemJson(queue.queueId, it, nextIndex, is210 = is210) } ?: JsonNull)
        putJsonArray("sources") { queue.sources.forEach { add(mappingJson(it)) } }
        put("flow_mode", false)
        put("resume_pos", 0)
        put("is_dynamic", queue.dynamic)
        putJsonObject("extra_attributes") { put("play_action_in_progress", queue.soundsAt != null) }
        putJsonArray("radio_source") {}
    }
}

/* As on the real server, only the item that plays carries its processing chain, until its speaker stops, listed under [playerIds]. */
internal fun outputPlayerIds(owner: Speaker): List<String> = (listOf(owner.playerId) + owner.groupMembers).distinct()

internal fun itemJson(
    queueId: String,
    item: Item,
    index: Int,
    playerIds: List<String>? = null,
    processing: Processing = Processing(),
    is210: Boolean = true,
) = buildJsonObject {
    val media = item.media
    put("queue_id", queueId)
    put("queue_item_id", item.queueItemId)
    put("name", if (media is Track) "${media.artist.name} - ${media.name}" else media.name)
    put("duration", wireSeconds(media))
    put("sort_index", item.sortIndex)
    put("streamdetails", streamDetailsJson(media, playerIds, processing))
    put("media_item", fullJson(media))
    put("image", media.art?.let(::artJson) ?: JsonNull)
    put("index", index)
    put("available", true)
    if (!is210) put("added_by_autoplay", item.addedByAutoplay)
    putJsonObject("extra_attributes") {
        if (item.partyGuest) put("party_guest", true)
        if (item.partyBoosted) put("party_boosted", true)
    }
}

private fun streamDetailsJson(media: Playable, playerIds: List<String>?, processing: Processing) = buildJsonObject {
    val stream = streamOf(media)
    put("provider", stream.provider)
    put("item_id", media.itemId)
    put("audio_format", audioFormatJson(stream.source))
    put("media_type", media.mediaType)
    put("stream_type", if (media is Radio) "icy" else "custom")
    put("duration", wireSeconds(media))
    put("size", (media as? Track)?.let { sizeOf(it, stream.source) })
    val song = (media as? Radio)?.song
    put(
        "stream_metadata",
        song?.let {
            buildJsonObject {
                put("title", it.title)
                put("artist", it.artist)
            }
        } ?: JsonNull,
    )
    put("loudness", (media as? Track)?.let { stream.loudness ?: loudnessOf(it.itemId) })
    put("loudness_album", (media as? Track)?.let { loudnessOf(it.album.itemId) })
    put("prefer_album_loudness", false)
    put("target_loudness", JsonNull)
    put("audio_processing", playerIds?.let { stream.chainJson(it, processing) } ?: JsonNull)
    put("stream_title", song?.let { "${it.artist} - ${it.title}" })
}

/* A FLAC file is about six tenths of what it holds. */
private fun sizeOf(track: Track, format: Format): Long =
    if (format.bitRate > 0) track.duration * format.bitRate * 125L else track.duration * format.sampleRate.toLong() * format.bitDepth / 4 * 6 / 10

/* Qobuz listings send their rate as `44.1 * 1000` (providers/qobuz/__init__.py), so 44.1 kHz goes out as 44100.0. */
private fun wireRate(rate: Int): JsonPrimitive = if (rate == 44_100) JsonPrimitive(rate.toDouble()) else JsonPrimitive(rate)

/* Whole numbers a provider passed on as floats: every other year and disc number goes out as 2021.0 or 1.0. */
private fun wireWhole(value: Int?, fractional: Boolean): JsonPrimitive = when {
    value == null -> JsonNull
    fractional -> JsonPrimitive(value.toDouble())
    else -> JsonPrimitive(value)
}

internal fun audioFormatJson(format: Format?) = buildJsonObject {
    put("content_type", format?.contentType ?: "?")
    put("codec_type", format?.codecType ?: "?")
    put("sample_rate", wireRate(format?.sampleRate ?: 44_100))
    put("bit_depth", format?.bitDepth ?: 16)
    put("channels", 2)
    put("output_format_str", format?.contentType ?: "?")
    put("bit_rate", format?.bitRate ?: 0)
}

internal fun artJson(art: Art, type: String = "thumb") = buildJsonObject {
    put("type", type)
    put("path", art.path)
    put("provider", IMAGE_PROVIDER)
    put("remotely_accessible", false)
    put("proxy_id", art.proxyId)
}

private fun imagesJson(item: LibraryItem) = JsonArray(listOfNotNull(item.art?.let { artJson(it) }, (item as? Artist)?.wideArt?.let { artJson(it, "fanart") }))

private fun JsonObjectBuilder.putIdentity(item: LibraryItem) {
    put("item_id", item.itemId)
    put("provider", item.provider)
    put("name", item.name)
    put("version", (item as? Album)?.version ?: (item as? Track)?.version.orEmpty())
    put("sort_name", item.sortName)
    put("uri", item.uri)
    putJsonArray("external_ids") {}
    put("is_playable", true)
    put("media_type", item.mediaType)
}

internal fun mappingJson(item: LibraryItem) = buildJsonObject {
    putIdentity(item)
    put("available", true)
    put("image", item.art?.let(::artJson) ?: JsonNull)
    put("year", (item as? Album)?.year)
}

private fun relatedMappingJson(item: LibraryItem) =
    if (item is Artist) JsonObject(mappingJson(item) + ("image" to JsonNull)) else mappingJson(item)

/* Summary items are what library_items sends by default: keys whose value would be null are left out
   and metadata keeps only the first thumb. */
internal fun summaryJson(item: LibraryItem): JsonElement = buildJsonObject {
    putIdentity(item)
    put("available", true)
    put("favorite", false)
    putJsonArray("provider_mappings") { mappingsJson(item).forEach(::add) }
    putJsonObject("metadata") {
        item.art?.let { art -> putJsonArray("images") { add(artJson(art)) } }
        if (item is Track && item.isExplicit) put("explicit", true)
    }
    putDetails(item, ::relatedMappingJson)
}.withoutNulls()

internal fun fullJson(item: LibraryItem, deep: Boolean = false, position: Int? = null): JsonObject = buildJsonObject {
    putIdentity(item)
    putJsonArray("provider_mappings") { mappingsJson(item).forEach(::add) }
    put("metadata", metadataJson(item))
    put("favorite", false)
    put("position", position)
    put("date_added", dateAdded(item))
    putDetails(item) { if (deep) fullJson(it) else relatedMappingJson(it) }
}

private fun JsonObjectBuilder.putDetails(item: LibraryItem, related: (LibraryItem) -> JsonElement) {
    when (item) {
        is Artist -> put("artist_type", "singer")
        is Album -> {
            put("year", wireWhole(item.year, item.year?.rem(2) == 1))
            putJsonArray("artists") { add(related(item.artist)) }
            put("album_type", item.albumType)
        }
        is Track -> {
            put("duration", wireSeconds(item))
            putJsonArray("artists") { add(related(item.artist)) }
            put("last_played", 0)
            put("album", related(item.album))
            put("disc_number", wireWhole(item.discNumber, item.trackNumber % 2 == 0))
            put("track_number", item.trackNumber)
        }
        is Playlist -> {
            put("owner", "Demo Listener")
            put("is_editable", item.editable)
            item.owner?.let { owner ->
                putJsonObject("access") {
                    put("owner", owner)
                    put("sharing", "members")
                    putJsonArray("shared_users") {}
                    put("collaborative", false)
                }
            }
            put("is_dynamic", false)
            putJsonArray("supported_mediatypes") { add("track") }
        }
        is Radio -> {
            put("duration", 0)
            put("is_dynamic", false)
        }
        is Audiobook -> {
            putJsonArray("authors") { add(credited(item.author, item.linked, "author")) }
            putJsonArray("narrators") { add(credited(item.narrator, item.linked, "narrator")) }
            put("publisher", JsonNull)
            putSpoken(item)
        }
        is Episode -> {
            put("podcast", relatedMappingJson(item.podcast))
            putSpoken(item)
        }
        is Podcast -> {
            put("publisher", item.publisher)
            put("total_episodes", item.episodes.size)
        }
        is Genre -> Unit
    }
}

private fun JsonObjectBuilder.putSpoken(item: Spoken) {
    put("duration", item.duration)
    put("fully_played", item.fullyPlayed)
    put("resume_position_ms", item.playedSeconds?.times(1_000))
}

private fun credited(name: String, linked: Boolean, type: String): JsonElement = if (!linked) JsonPrimitive(name) else buildJsonObject {
    put("item_id", "${name.hashCode().mod(1_000) + 1_000}")
    put("provider", LIBRARY)
    put("name", name)
    put("media_type", "artist")
    put("artist_type", type)
}

internal fun mappingsOf(item: LibraryItem): List<Mapping> {
    if (item.provider == EXTERNAL) return emptyList()
    return when (item) {
        is Track -> mappingsOf(item)
        is Album -> if (item.inLibrary) {
            listOfNotNull(Mapping(FILES, if (item.listsNoFormat) UNKNOWN_FORMAT else item.format), item.spotifyId?.let { Mapping(SPOTIFY, item.spotifyFormat, it) })
        } else {
            listOf(Mapping(item.provider, if (item.provider == SPOTIFY) item.spotifyFormat else MP3_128))
        }
        is Radio -> listOf(Mapping(RADIO, item.format))
        is Playlist -> listOf(Mapping(item.madeAt, Format("?", 44_100, 16)))
        is Artist -> if (item.inLibrary) {
            listOfNotNull(
                Mapping(FILES, UNKNOWN_FORMAT),
                item.spotifyId?.let { Mapping(SPOTIFY, UNKNOWN_FORMAT, it) },
                item.soundcloudId?.let { Mapping(SOUNDCLOUD, UNKNOWN_FORMAT, it) },
                item.tidalId?.let { Mapping(TIDAL, UNKNOWN_FORMAT, it) },
            )
        } else {
            listOf(Mapping(SPOTIFY, UNKNOWN_FORMAT))
        }
        is Genre -> emptyList()
        is Podcast -> listOf(Mapping(FILES, UNKNOWN_FORMAT))
        is Spoken -> listOf(Mapping(FILES, item.format))
    }
}

private fun mappingsJson(item: LibraryItem): List<JsonObject> =
    mappingsOf(item).map { mapping ->
        buildJsonObject {
            put("item_id", mapping.itemId ?: item.itemId)
            put("provider_domain", mapping.domain)
            put("provider_instance", mapping.instance)
            put("available", true)
            put("in_library", item.inLibrary)
            put("is_unique", JsonNull)
            put("audio_format", audioFormatJson(mapping.format))
            put("url", JsonNull)
            put("details", JsonNull)
        }
    }

/* Every ninth track from the fourth on, which Living Room plays, and the album "Hollow Gardens". */
private const val EXPLICIT_EVERY = 9
private const val EXPLICIT_FIRST = 4
private val LibraryItem.isExplicit: Boolean
    get() = this is Track && itemId.toIntOrNull()?.rem(EXPLICIT_EVERY) == EXPLICIT_FIRST || uri == "$LIBRARY://album/3"

/* In HTML and with links, as services send them. */
private val devNotes = mapOf(
    "$LIBRARY://artist/2" to "<p>Hollin Vey grew up above a tram depot in Saltgrave, and has said that every song she wrote before the age of thirty is in the key of the " +
        "number four line. She recorded <i>Northern Attic</i> in 2005 with a borrowed microphone &amp; a kettle that would not stay quiet.</p>" +
        "<p>The records that followed grew larger and then, on purpose, smaller again. <b>Weather for Two</b> was made in nine days with the windows open; the rain on " +
        "it is real. Critics called it her best work, and she called it the wettest.</p><p>She still lives in Saltgrave, where she repairs clocks, teaches a choir of " +
        "eleven and keeps a list of doors that sound good when they close. The list has two hundred entries. Three of them are on every record she has made since, and " +
        "nobody has yet named all three.</p><p>On tour she plays with a band of four, who are paid in equal parts and argue in equal parts. The concerts begin at dusk " +
        "wherever that can be arranged, and end when the last tram does.</p><script>track('vey')</script><a href=\"https://music.example.com/vey\">Read more</a>",
    "$LIBRARY://artist/5" to "A singer from Ostrel.",
    "$LIBRARY://album/3" to "<p>Written over one winter in a greenhouse without glass, <i>Hollow Gardens</i> is a record about places that were meant for something else. " +
        "The harbour in &quot;Harbour Song&quot; is a car park now.</p><p>It was mixed twice: once loud, once properly. This is the second one. The cover shows the only " +
        "visitor the greenhouse had that winter, who came to read the meter and stayed for the chorus.</p><p>The notes that came with the first pressing listed forty " +
        "plants by their Latin names, of which thirty-one exist.</p>",
)

private val emptyMetadataKeys = listOf(
    "artist_entity_type", "chapters", "collections", "copyright", "description", "description_language", "explicit",
    "genres", "grouping", "has_transcript", "label", "languages", "last_refresh", "life_span", "links", "lrc_lyrics",
    "lyrics", "mood", "performers", "popularity", "preview", "release_date", "review", "style", "transcript",
    "transcript_cues",
)

private fun metadataJson(item: LibraryItem) = buildJsonObject {
    emptyMetadataKeys.forEach { put(it, JsonNull) }
    ((item as? Spoken)?.description ?: (item as? Podcast)?.description ?: devNotes[item.uri])?.let { put("description", it) }
    if (item.isExplicit) put("explicit", true)
    (item as? Album)?.run {
        popularity?.let { put("popularity", it) }
        released?.let { put("release_date", it) }
    }
    (item as? Spoken)?.chapters?.takeIf { it.isNotEmpty() }?.let { chapters ->
        putJsonArray("chapters") {
            chapters.forEachIndexed { i, chapter ->
                addJsonObject {
                    put("position", i + 1)
                    put("name", chapter.name)
                    put("start", chapter.start)
                    put("end", chapters.getOrNull(i + 1)?.start ?: item.duration.toDouble())
                }
            }
        }
    }
    put("images", imagesJson(item))
    storedLyrics[item.itemId]?.takeIf { item is Track }?.let { lyrics ->
        put("lyrics", lyrics.plain)
        put("lrc_lyrics", lyrics.lrc)
    }
}

internal fun dateAdded(item: LibraryItem): String {
    val day = LocalDate.of(2025, 1, 1).plusDays((item.itemId.toLongOrNull() ?: item.itemId.hashCode().toLong()) * 3 % 700)
    return "${day}T09:30:00+00:00"
}

internal fun rowUri(itemId: String) = "library://folder/$itemId"

internal fun backJson(path: String) = buildJsonObject {
    put("item_id", "back")
    put("provider", "discover")
    put("name", "..")
    put("media_type", "folder")
    put("path", path)
}

/* All that 2.10 has under a path of no provider: the way back. */
internal fun rootJson() = buildJsonObject {
    put("item_id", "root")
    put("provider", LIBRARY)
    put("name", "..")
    put("media_type", "folder")
    put("path", "root")
}

/* As MusicBrainz knows them: a birthday today, a group that ended, a founding, and one whose day it does not know. */
internal fun timelineJson(artist: Artist): JsonObject {
    val today = LocalDate.now()
    val (kind, begin, end) = when (artist.itemId) {
        "1" -> Triple("orchestra", today.withYear(1968).toString(), null)
        "2" -> Triple("person", today.plusDays(2).withYear(1979).toString(), null)
        "3" -> Triple("group", "1951", today.minusDays(1).withYear(1987).toString())
        else -> Triple("person", "1980", null)
    }
    val full = fullJson(artist)
    val lifeSpan = buildJsonObject {
        put("begin", begin)
        put("end", end)
        put("ended", end != null)
    }
    return JsonObject(full + ("metadata" to JsonObject(full.getValue("metadata") as JsonObject + mapOf("life_span" to lifeSpan, "artist_entity_type" to JsonPrimitive(kind)))))
}

internal fun rowJson(row: Row) = buildJsonObject {
    put("item_id", row.itemId)
    put("provider", row.provider)
    put("name", row.name)
    put("version", "")
    put("sort_name", row.name.lowercase())
    put("uri", if (row.provider == RECOMMENDATIONS) rowUri(row.itemId) else "${row.provider}://folder/${row.itemId}")
    putJsonArray("external_ids") {}
    put("is_playable", false)
    put("media_type", "folder")
    put("path", "${row.provider}://${row.itemId}")
    put("image", JsonNull)
    put("icon", row.icon)
    putJsonArray("items") {}
    put("subtitle", JsonNull)
    put("type", row.type)
    put("enabled_by_default", row.enabledByDefault)
    put("supports_provider_filter", false)
}

private fun JsonElement.withoutNulls(): JsonElement = when (this) {
    is JsonObject -> JsonObject(filterValues { it !is JsonNull }.mapValues { (_, value) -> value.withoutNulls() })
    is JsonArray -> JsonArray(map { it.withoutNulls() })
    else -> this
}
