package com.skullpluggery.casaamp.core.dev

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

internal const val FILES = "filesystem_local--dev"
internal const val SPOTIFY = "spotify--dev"
internal const val SOUNDCLOUD = "soundcloud--dev"
internal const val TIDAL = "tidal--dev"
internal const val PLAYLISTS = "builtin--dev"
internal const val RADIO = "radiobrowser--dev"

private class DevProvider(
    val instanceId: String,
    val domain: String,
    val name: String,
    val type: String = "music",
    val features: List<String> = emptyList(),
)

private val editsPlaylists = listOf("playlist_create", "playlist_tracks_edit")

private val providers = listOf(
    DevProvider(FILES, "filesystem_local", "Dev Files", features = listOf("browse", "search")),
    DevProvider(SPOTIFY, "spotify", "Spotify", features = listOf("browse", "search", "artist_albums", "artist_toptracks") + editsPlaylists),
    DevProvider(SOUNDCLOUD, "soundcloud", "SoundCloud", features = listOf("search", "artist_albums")),
    DevProvider(TIDAL, "tidal", "TIDAL", features = listOf("artist_albums")),
    DevProvider(PLAYLISTS, "builtin", "Music Assistant", features = editsPlaylists),
    DevProvider(RADIO, "radiobrowser", "RadioBrowser", features = listOf("browse", "search")),
    DevProvider("dev_speakers", "dev_speakers", "Dev Speakers", type = "player"),
    DevProvider("dev_web", "dev_web", "Dev Web Players", type = "player"),
    DevProvider(PARTY, "party", "Party", type = "plugin"),
    DevProvider(MUSICBRAINZ, "musicbrainz", "MusicBrainz", type = "metadata"),
)

internal fun nameOfProvider(instanceId: String): String = providers.first { it.instanceId == instanceId }.name

internal fun playlistMaker(instanceOrDomain: String): String? =
    providers.firstOrNull { instanceOrDomain in listOf(it.instanceId, it.domain) && it.features.containsAll(editsPlaylists) }?.instanceId

internal fun hasProvider(instanceId: String, unloaded: Set<String>): Boolean = instanceId !in unloaded && providers.any { it.instanceId == instanceId }

internal fun providersJson(unloaded: Set<String> = emptySet()): JsonArray = JsonArray(
    providers.filterNot { it.instanceId in unloaded }.map { provider ->
        buildJsonObject {
            put("type", provider.type)
            put("domain", provider.domain)
            put("name", provider.name)
            put("instance_id", provider.instanceId)
            putJsonArray("supported_features") { provider.features.forEach(::add) }
            put("available", true)
            put("is_streaming_provider", provider.type == "music" && provider.instanceId != FILES)
            put("lookup_key", provider.instanceId)
        }
    },
)

/* `providers/manifests`: one manifest per domain, `icon_images` naming the files the provider has (mass.py). */
internal fun manifestsJson(): JsonArray = JsonArray(
    providers.distinctBy { it.domain }.map { provider ->
        buildJsonObject {
            put("type", provider.type)
            put("domain", provider.domain)
            put("name", provider.name)
            put("description", "")
            putJsonArray("codeowners") {}
            put("stage", "stable")
            put("icon", "mdi-music")
            putJsonArray("icon_images") { devIcons[provider.domain].orEmpty().keys.forEach(::add) }
        }
    },
)

/* `providers/icon`: the variant as a data URI, or null when the provider has no file for it. */
internal fun providerIconJson(provider: String, variant: String): JsonElement {
    val domain = providers.firstOrNull { it.instanceId == provider }?.domain ?: provider
    return devIcons[domain]?.get(variant)?.let { JsonPrimitive(it.dataUri) } ?: JsonNull
}

private val HI_RES = Format("flac", 96_000, 24)
internal val SPOTIFY_LISTED = Format("ogg", 44_100, 16, bitRate = 320, codecType = "vorbis")
internal val MP3_128 = Format("mp3", 44_100, 16, bitRate = 128)
private val FLOAT_48 = Format("f32le", 48_000, 32)
private val PCM_48 = Format("s16le", 48_000, 16)
private val OPUS = Format("opus", 48_000, 16, bitRate = 256)

/* Sent Opus, whatever plays, as a player that asked for it is. */
internal val opusSpeakers = setOf(DevWorld.SHOWN_WEB_PLAYER)

/** One branch of the audio path each; see docs/dev-server.md for which track shows which. */
internal enum class PathCase {
    NO_CHAIN,
    LOSSY_LOW,
    LISTED_LOSSY_PLAYS_LOSSLESS,
    UNTOUCHED,
    RESAMPLED,
    DSP_AND_NORMALISATION,
    CROSSFADE,
    HI_RES_TWO_MAPPINGS,
    MATCHED_PCM,
    LOSSY_HIGH,
}

internal fun pathCaseOf(media: Playable): PathCase = when {
    media is Radio || media is Spoken -> PathCase.LOSSY_LOW
    media.provider == SOUNDCLOUD -> PathCase.LOSSY_LOW
    !media.inLibrary -> PathCase.LISTED_LOSSY_PLAYS_LOSSLESS
    media is Track && media.album.listsNoFormat -> PathCase.UNTOUCHED
    else -> PathCase.entries[(media.itemId.toInt() - 1) % PathCase.entries.size]
}

internal class Mapping(val instance: String, val format: Format, val itemId: String? = null) {
    val domain: String get() = providers.first { it.instanceId == instance }.domain
}

internal fun mappingsOf(track: Track): List<Mapping> = when (pathCaseOf(track)) {
    PathCase.LISTED_LOSSY_PLAYS_LOSSLESS, PathCase.LOSSY_HIGH -> listOf(Mapping(SPOTIFY, track.album.spotifyFormat))
    PathCase.LOSSY_LOW -> listOf(Mapping(SOUNDCLOUD, MP3_128))
    PathCase.HI_RES_TWO_MAPPINGS -> listOf(Mapping(SPOTIFY, SPOTIFY_LISTED), Mapping(FILES, HI_RES))
    PathCase.RESAMPLED -> listOf(Mapping(FILES, HI_RES))
    else -> listOfNotNull(
        track.spotifyId?.let { Mapping(SPOTIFY, track.album.spotifyFormat, it) },
        Mapping(FILES, if (track.album.tracksListNoFormat) UNKNOWN_FORMAT else track.format),
    )
}

/* The library lists files for it and Spotify streams it, as when the server could not open the file. */
internal const val STREAMED_FROM_SPOTIFY = "sp-track-58-2"

/* What the settings of a queue and its speakers leave of a track's processing, or add to it. */
internal class Processing(
    val normalisation: Boolean = true,
    val crossfade: Boolean = true,
    val speed: Double = 1.0,
    val ambientSound: Boolean = false,
    val dspOff: Set<String> = emptySet(),
)

/* `bitPerfect` is whether it would be without the processing. */
internal class Chain(
    val input: String,
    val pcm: Format,
    val delivered: Format,
    val output: String,
    val bitPerfect: Boolean,
    val normalisedGain: Double? = null,
    val crossfade: String = "disabled",
    val equaliser: Boolean = false,
)

internal class DevStream(val provider: String, val source: Format, private val chain: Chain?) {
    /* In LUFS, as Music Assistant measured the track: what its normalization makes up for. */
    val loudness: Double? get() = chain?.normalisedGain?.let { TARGET_LUFS - it }

    fun chainJson(playerIds: List<String>, processing: Processing): JsonElement = chain?.let { chainJson(it, playerIds, processing) } ?: JsonNull
}

private fun losslessRating(format: Format) = if (format.bitDepth > 16 || format.sampleRate > 48_000) "hi_res" else "lossless"

private fun pcmOf(format: Format) = Format("s${format.bitDepth}le", format.sampleRate, format.bitDepth)

internal fun streamOf(media: Playable): DevStream {
    if ((media as? Track)?.spotifyId == STREAMED_FROM_SPOTIFY) {
        val flac = Format("flac", 44_100, 24)
        return DevStream(SPOTIFY, flac, Chain("hi_res", pcmOf(flac), flac, "hi_res", true))
    }
    val listed = (media as? Track)?.let(::mappingsOf)?.last()
    val own = listed?.format?.takeUnless { it == UNKNOWN_FORMAT } ?: media.format
    val provider = listed?.instance ?: if (media is Spoken) FILES else RADIO
    val rating = losslessRating(own)
    return when (pathCaseOf(media)) {
        PathCase.NO_CHAIN -> DevStream(provider, own, null)
        PathCase.LOSSY_LOW -> DevStream(provider, MP3_128, Chain("low", pcmOf(MP3_128), Format("flac", 44_100, 16), "low", false))
        PathCase.LOSSY_HIGH -> DevStream(provider, SPOTIFY_LISTED, Chain("standard", pcmOf(SPOTIFY_LISTED), Format("flac", 44_100, 16), "standard", false))
        PathCase.LISTED_LOSSY_PLAYS_LOSSLESS -> {
            val flac = Format("flac", 44_100, 16)
            DevStream(SPOTIFY, flac, Chain("lossless", pcmOf(flac), flac, "lossless", true))
        }
        PathCase.UNTOUCHED -> DevStream(provider, own, Chain(rating, pcmOf(own), own, rating, true))
        PathCase.HI_RES_TWO_MAPPINGS -> DevStream(FILES, HI_RES, Chain("hi_res", pcmOf(HI_RES), HI_RES, "hi_res", true))
        PathCase.RESAMPLED -> DevStream(
            FILES, HI_RES, Chain("hi_res", Format("s24le", 48_000, 24), Format("flac", 48_000, 24), "hi_res", false),
        )
        PathCase.DSP_AND_NORMALISATION -> DevStream(
            provider, own, Chain(rating, pcmOf(own), own, rating, true, normalisedGain = -6.2, equaliser = true),
        )
        PathCase.CROSSFADE -> DevStream(
            provider, own, Chain(rating, pcmOf(own), own, rating, true, crossfade = "standard_crossfade"),
        )
        PathCase.MATCHED_PCM -> DevStream(provider, own, Chain(rating, pcmOf(own), PCM_48, "lossless", false))
    }
}

private fun chainJson(chain: Chain, playerIds: List<String>, processing: Processing) = buildJsonObject {
    val gain = chain.normalisedGain?.takeIf { processing.normalisation }
    val crossfade = if (processing.crossfade) chain.crossfade else "disabled"
    val equalised = playerIds.filter { chain.equaliser && it !in processing.dspOff }
    val queueProcesses = gain != null || crossfade != "disabled" || processing.speed != 1.0 || processing.ambientSound
    putJsonObject("input_fidelity") {
        put("quality", chain.input)
        put("bit_perfect", JsonNull)
    }
    putJsonObject("queue_processing") {
        put("pcm_format", audioFormatJson(if (queueProcesses || equalised.isNotEmpty()) FLOAT_48.copy(sampleRate = chain.pcm.sampleRate) else chain.pcm))
        put("normalization", gain?.let(::normalisationJson) ?: JsonNull)
        put("playback_speed", processing.speed)
        put("crossfade_mode", crossfade)
        put("overlay_active", processing.ambientSound)
    }
    putJsonArray("outputs") {
        playerIds.groupBy { (it in equalised) to (it in opusSpeakers) }.forEach { (kind, ids) ->
            val (withDsp, asOpus) = kind
            addJsonObject {
                putJsonArray("player_ids") { ids.forEach(::add) }
                putJsonObject("dsp") {
                    put("state", if (withDsp) "enabled" else "disabled")
                    put("input_gain", 0.0)
                    putJsonArray("filters") { if (withDsp) add(equaliserJson) }
                    put("output_gain", if (withDsp) EQUALISER_GAIN else 0.0)
                    put("preset_id", JsonNull)
                }
                put("source_channel", JsonNull)
                put("output_format", audioFormatJson(if (asOpus) OPUS else chain.delivered))
                putJsonObject("fidelity") {
                    put("quality", if (asOpus && chain.input != "low") "standard" else chain.output)
                    put("bit_perfect", chain.bitPerfect && !queueProcesses && !withDsp && !asOpus)
                }
            }
        }
    }
}

private const val EQUALISER_GAIN = -2.0
private const val TARGET_LUFS = -17.0

/* Made up from its id. */
internal fun loudnessOf(itemId: String): Double = TARGET_LUFS + itemId.hashCode().mod(80) / 10.0

/* `config/players/dsp/get` as a speaker starts out: switched on, though only some tracks show it. */
internal val dspConfigJson: JsonObject
    get() = buildJsonObject {
        put("enabled", true)
        putJsonArray("filters") { add(equaliserJson) }
        put("input_gain", 0.0)
        put("output_gain", EQUALISER_GAIN)
        put("preset_id", JsonNull)
    }

private fun normalisationJson(gain: Double): JsonObject = buildJsonObject {
    put("mode", "measurement_only")
    put("measurement_source", "track")
    put("target_lufs", TARGET_LUFS)
    put("measured_lufs", TARGET_LUFS - gain)
    put("applied_gain_db", gain)
}

private val equaliserJson = buildJsonObject {
    put("type", "parametric_eq")
    put("enabled", true)
    put("preamp", -2.0)
    putJsonObject("per_channel_preamp") {}
    putJsonArray("bands") {
        addJsonObject {
            put("frequency", 100.0)
            put("q", 0.7)
            put("gain", 3.0)
            put("type", "low_shelf")
            put("enabled", true)
            put("channel", "ALL")
        }
    }
}
