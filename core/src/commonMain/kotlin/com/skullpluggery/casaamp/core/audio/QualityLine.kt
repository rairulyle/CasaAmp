package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.OutputDetails
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProviderSource
import kotlin.math.floor

private const val DEFAULT_LOSSY_KBPS = 320
private const val KBPS_PER_POINT = 100.0
private const val HZ_PER_KHZ = 1000
private val favouredLossyContainers = setOf("aac", "ogg")
private val fileDomains = setOf("filesystem_local", "filesystem_smb", "filesystem_nfs")

val MediaItem.hasFormat: Boolean get() = mediaType == MediaType.ALBUM || mediaType == MediaType.TRACK

data class QualityLine(val tier: QualityTier?, val format: FormatParts, val source: ProviderSource?)

/* The line says what reaches the speaker: a lossless source as it is sent (its rate and the depth the delivery
   carries), a lossy delivery as itself, and on this device what reaches its output: the output's rate (the delivered
   one while the output is not seen), and the depth both the delivery and the output keep; a depth nothing reports
   is left out. While nothing describes what is sent, that is `lastSent`, what was sent last of the same track to the same
   speaker, and before that what this device asks for. The tier is the server's rating of this speaker's path; while the
   server has not rated it, the rating of the format the line shows; and none once what comes out is lossy. */
fun qualityLineOf(
    stream: StreamDetails?,
    speakerId: String,
    leaderId: String,
    local: LocalStage?,
    providers: ProviderNames,
    lastSent: OutputDetails? = null,
): QualityLine? {
    val format = stream?.audioFormat ?: return null
    val parts = linePartsOf(format) ?: return null
    val output = outputFor(stream.audioProcessing, speakerId, leaderId, local) ?: lastSent
    val delivered = deliveredOf(output, format, local)
    val sourceQuality = sourceQualityOf(format, stream.audioProcessing?.inputFidelity?.quality ?: AudioQuality.UNKNOWN)
    val played = { rated: AudioQuality -> playedQualityOf(rated, lossyStepOf(format, sourceQuality, delivered, local)) }
    return QualityLine(
        tier = tierOf(capForThisDevice(played(sentQualityOf(output, format)), local, format, delivered)),
        format = when {
            delivered != null && parts.lossless && delivered.family == CodecFamily.LOSSY -> linePartsOf(delivered) ?: parts
            local != null -> reachingOutput(parts, local, format, delivered)
            delivered != null && parts.lossless && delivered.family == CodecFamily.LOSSLESS ->
                parts.copy(bitDepth = carriedDepth(format, delivered)?.takeIf { it > 0 }, sampleRate = delivered.sampleRate.takeIf { it > 0 } ?: parts.sampleRate)
            else -> parts
        },
        source = providers.sourceOf(stream.provider),
    )
}

/* The stream as its source gives it, whatever the way to a speaker makes of it. */
internal fun originalQualityOf(stream: StreamDetails?, providers: ProviderNames): QualityLine? =
    qualityLineOf(stream?.copy(audioProcessing = null), speakerId = "", leaderId = "", local = null, providers)

private fun reachingOutput(parts: FormatParts, local: LocalStage, source: AudioFormat, delivered: AudioFormat?): FormatParts {
    if (!parts.lossless) return parts
    val output = local.output
    val carried = delivered?.let { carriedDepth(source, it) } ?: parts.bitDepth.takeIf { delivered == null }
    val depth = output?.let { listOfNotNull(carried, it.bitDepth?.takeIf { carried != null }).minOrNull() }?.takeIf { it > 0 }
    val rate = output?.sampleRate ?: delivered?.sampleRate?.takeIf { it > 0 } ?: parts.sampleRate
    return parts.copy(bitDepth = depth, sampleRate = rate)
}

fun listedQualityOf(item: MediaItem, providers: ProviderNames): QualityLine? {
    val playedFirst = compareBy<ProviderMapping> { providers.canPlay(it) }.thenBy { scoreOf(it, providers) }
    val mapping = item.providerMappings.filter { it.available }.maxWithOrNull(playedFirst) ?: return null
    val format = mapping.audioFormat ?: return null
    val parts = linePartsOf(format) ?: return null
    return QualityLine(
        tier = tierOf(ratingOf(format)),
        format = parts,
        source = providers.sourceOf(mapping.providerInstance) ?: providers.sourceOf(mapping.providerDomain),
    )
}

private val lowestQualityFirst = compareByDescending<QualityLine> { it.tier?.ordinal ?: QualityTier.entries.size }
    .thenBy { it.format.sampleRate }
    .thenBy { it.format.bitDepth }
    .thenBy { it.format.bitRate }

internal val MediaItem.listsEveryFormat: Boolean
    get() = providerMappings.filter { it.available }.let { usable -> usable.isNotEmpty() && usable.all { it.audioFormat?.let(::partsOf) != null } }

/* The server often lists no format for an album at a source whose tracks have one. The lowest of the tracks speaks for
   them, so it never promises more than every track with a known format gives, and wins over the album's own format
   when better. On a tie the tracks name the source, as they know every source's format. */
internal fun albumQualityOf(album: MediaItem, tracks: List<MediaItem>, providers: ProviderNames): QualityLine? {
    val listed = listedQualityOf(album, providers)
    if (album.listsEveryFormat) return listed
    val fromTracks = tracks.mapNotNull { listedQualityOf(it, providers) }.minWithOrNull(lowestQualityFirst)
    return listOfNotNull(fromTracks, listed).maxWithOrNull(lowestQualityFirst)
}

/* The server plays a track's library item instead, if it has one: from that item's mappings alone. */
internal fun trackQualityOf(track: MediaItem, inLibrary: MediaItem?, providers: ProviderNames): QualityLine? =
    inLibrary?.let { listedQualityOf(it, providers) } ?: listedQualityOf(track, providers)

private fun linePartsOf(format: AudioFormat): FormatParts? =
    partsOf(format)?.let { if (it.lossless) it else it.copy(sampleRate = null) }

/*
 * ProviderMapping.quality in music_assistant_models (media_items/provider_mapping.py and audio_format.py), the
 * key the server sorts mappings by, best first, before streaming (controllers/streams/audio.py,
 * _get_streamdetail_candidates).
 */
private fun scoreOf(mapping: ProviderMapping, providers: ProviderNames): Double {
    val format = mapping.audioFormat ?: AudioFormat()
    val contentType = format.contentType.lowercase()
    val formatScore = if (AudioFormat(contentType = contentType).family == CodecFamily.LOSSLESS) {
        (format.sampleRate / HZ_PER_KHZ + format.bitDepth).toDouble()
    } else {
        val perChannel = (format.bitRate.takeIf { it > 0 } ?: DEFAULT_LOSSY_KBPS).toDouble() / format.channels.coerceAtLeast(1)
        val favoured = if (contentType in favouredLossyContainers) 1.0 else 0.0
        floor(perChannel / KBPS_PER_POINT + favoured)
    }
    val inLibrary = if (mapping.inLibrary == true) 1 else 0
    val local = when {
        mapping.providerDomain in fileDomains -> 2
        providers.isNonStreaming(mapping.providerInstance) -> 1
        else -> 0
    }
    return formatScore + inLibrary + local
}
