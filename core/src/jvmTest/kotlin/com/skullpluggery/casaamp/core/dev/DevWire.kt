package com.skullpluggery.casaamp.core.dev

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

internal const val LIBRARY = "library"
internal const val IMAGE_PROVIDER = "dev_library"
private const val STREAM_SERVER = "http://127.0.0.1:8097"

internal fun playerJson(player: Speaker, queue: Queue, groupVolume: Int): JsonObject {
    val item = queue.current
    val state = if (player.available) queue.state else State.IDLE
    val active = player.available && item != null && state != State.IDLE
    return buildJsonObject {
        put("player_id", player.playerId)
        put("provider", player.provider)
        put("type", "player")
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
        putJsonArray("can_group_with") { player.canGroupWith.forEach(::add) }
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
        putJsonArray("output_protocols") {}
        put("active_output_protocol", JsonNull)
        put("needs_setup", false)
        put("setup_reason", JsonNull)
        put("has_setup_flow", false)
        put("sleep_timer_expires_at", JsonNull)
        put("active_source_audio", JsonNull)
    }
}

private fun currentMediaJson(queue: Queue, item: Item) = buildJsonObject {
    val track = item.track
    put("uri", "$LIBRARY://track/${track.itemId}")
    put("media_type", "track")
    put("title", track.title)
    put("artist", track.artist.name)
    put("album", track.album.name)
    put("album_artist", track.artist.name)
    put("image_url", "$STREAM_SERVER/imageproxy/${track.proxyId}?size=512&fmt=jpeg")
    put("duration", track.duration)
    put("source_id", queue.queueId)
    put("queue_item_id", item.queueItemId)
    put("elapsed_time", queue.elapsed.toInt())
    put("elapsed_time_last_updated", queue.lastUpdated)
}

internal fun queueJson(queue: Queue, owner: Speaker): JsonObject {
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
        put("crossfade_enabled", false)
        put("autoplay_enabled", false)
        put("dont_stop_the_music_enabled", false)
        put("overlay_enabled", false)
        put("overlay_source", JsonNull)
        put("overlay_volume", 100)
        put("smart_fades_active", false)
        put("smart_shuffle_active", false)
        put("current_index", queue.currentIndex)
        put("index_in_buffer", if (queue.state == State.PLAYING) queue.currentIndex else null)
        put("ended", false)
        put("elapsed_time", queue.elapsed)
        put("elapsed_time_last_updated", queue.lastUpdated)
        put("playback_speed", 1.0)
        put("state", queue.state.wire)
        put("current_item", current?.let { itemJson(queue.queueId, it, queue.currentIndex!!) } ?: JsonNull)
        put("next_item", next?.let { itemJson(queue.queueId, it, nextIndex) } ?: JsonNull)
        putJsonArray("sources") {}
        put("flow_mode", false)
        put("resume_pos", 0)
        put("is_dynamic", false)
        putJsonObject("extra_attributes") {}
        putJsonArray("radio_source") {}
    }
}

internal fun itemJson(queueId: String, item: Item, index: Int) = buildJsonObject {
    val track = item.track
    put("queue_id", queueId)
    put("queue_item_id", item.queueItemId)
    put("name", "${track.artist.name} - ${track.title}")
    put("duration", track.duration)
    put("sort_index", index)
    put("streamdetails", streamDetailsJson(track))
    put("media_item", trackJson(track))
    put("image", imageJson(track))
    put("index", index)
    put("available", true)
    putJsonObject("extra_attributes") {}
}

private fun streamDetailsJson(track: Track) = buildJsonObject {
    put("provider", LIBRARY)
    put("item_id", track.itemId)
    putJsonObject("audio_format") {
        put("content_type", track.format.contentType)
        put("codec_type", track.format.contentType)
        put("sample_rate", track.format.sampleRate)
        put("bit_depth", track.format.bitDepth)
        put("channels", 2)
        put("output_format_str", track.format.contentType)
        put("bit_rate", 0)
    }
    put("media_type", "track")
    put("stream_type", "custom")
    put("duration", track.duration)
    put("size", JsonNull)
    put("stream_metadata", JsonNull)
    put("loudness", JsonNull)
    put("loudness_album", JsonNull)
    put("prefer_album_loudness", false)
    put("target_loudness", JsonNull)
    put("stream_title", JsonNull)
}

private fun trackJson(track: Track) = buildJsonObject {
    put("item_id", track.itemId)
    put("provider", LIBRARY)
    put("name", track.title)
    put("version", "")
    put("sort_name", track.title.lowercase())
    put("uri", "$LIBRARY://track/${track.itemId}")
    putJsonArray("external_ids") {}
    put("is_playable", true)
    put("media_type", "track")
    putJsonArray("provider_mappings") {
        addJsonObject {
            put("item_id", track.itemId)
            put("provider_domain", "filesystem_local")
            put("provider_instance", "filesystem_local--dev")
            put("available", true)
            put("in_library", true)
            putJsonObject("audio_format") {
                put("content_type", track.format.contentType)
                put("sample_rate", track.format.sampleRate)
                put("bit_depth", track.format.bitDepth)
                put("channels", 2)
                put("bit_rate", 0)
            }
        }
    }
    putJsonObject("metadata") { putJsonArray("images") { add(imageJson(track)) } }
    put("favorite", false)
    put("position", JsonNull)
    put("date_added", JsonNull)
    put("duration", track.duration)
    putJsonArray("artists") { add(mappingJson("artist", track.artist, null)) }
    put("last_played", 0)
    put("album", mappingJson("album", track.album, imageJson(track)))
    put("disc_number", 1)
    put("track_number", track.trackNumber)
}

private fun mappingJson(mediaType: String, named: Named, image: JsonObject?) = buildJsonObject {
    put("item_id", named.id)
    put("provider", LIBRARY)
    put("name", named.name)
    put("version", "")
    put("sort_name", named.name.lowercase())
    put("uri", "$LIBRARY://$mediaType/${named.id}")
    putJsonArray("external_ids") {}
    put("is_playable", true)
    put("media_type", mediaType)
    put("available", true)
    put("image", image ?: JsonNull)
    put("year", JsonNull)
}

private fun imageJson(track: Track) = buildJsonObject {
    put("type", "thumb")
    put("path", track.imagePath)
    put("provider", IMAGE_PROVIDER)
    put("remotely_accessible", false)
    put("proxy_id", track.proxyId)
}
