package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.providers.ProviderNames
import kotlin.math.floor

private const val DEFAULT_LOSSY_KBPS = 320
private const val KBPS_PER_POINT = 100.0
private const val HZ_PER_KHZ = 1000
private val favouredLossyContainers = setOf("aac", "ogg")
private val fileDomains = setOf("filesystem_local", "filesystem_smb", "filesystem_nfs")

/** A quality badge and the format beside it: [tier] null means no badge; [sourceName] null means the line ends without one. */
data class QualityLine(val tier: QualityTier?, val format: FormatParts, val sourceName: String?)

/**
 * What is really playing on [speakerId] (in a group led by [leaderId]), from the stream itself: never the library's label.
 * The tier is the server's rating of the path to that speaker. On this device ([local] given) it is never
 * hi-res unless the output is, and the depth is left out unless the output is known to keep it.
 */
fun qualityLineOf(
    stream: StreamDetails?,
    speakerId: String,
    leaderId: String,
    local: LocalStage?,
    providers: ProviderNames,
): QualityLine? {
    val format = stream?.audioFormat ?: return null
    val parts = partsOf(format) ?: return null
    val chain = stream.audioProcessing
    val rating = listOfNotNull(outputFor(chain, speakerId, leaderId)?.fidelity?.quality, chain?.inputFidelity?.quality)
        .firstOrNull { it != AudioQuality.UNKNOWN } ?: ratingOf(format)
    val keptDepth = local == null || (local.output?.bitDepth ?: 0) >= (parts.bitDepth ?: 0)
    return QualityLine(
        tier = tierOf(capForThisDevice(rating, local)),
        format = if (keptDepth) parts else parts.copy(bitDepth = null),
        sourceName = providers.nameOf(stream.provider),
    )
}

/** An item as its provider lists it, from the mapping Music Assistant would play first; null without usable data. */
fun listedQualityOf(item: MediaItem, providers: ProviderNames): QualityLine? {
    val mapping = item.providerMappings.filter { it.available }.sortedByDescending(::scoreOf).firstOrNull() ?: return null
    val format = mapping.audioFormat ?: return null
    val parts = partsOf(format) ?: return null
    return QualityLine(
        tier = tierOf(ratingOf(format)),
        format = parts,
        sourceName = providers.nameOf(mapping.providerInstance) ?: providers.nameOf(mapping.providerDomain),
    )
}

/*
 * ProviderMapping.quality in music_assistant_models (media_items/provider_mapping.py and audio_format.py), the
 * key the server sorts mappings by, best first, before streaming (controllers/streams/audio.py,
 * _get_streamdetail_candidates). The server's extra point for its own non-streaming providers is not known here.
 */
private fun scoreOf(mapping: ProviderMapping): Double {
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
    val localFiles = if (mapping.providerDomain in fileDomains) 2 else 0
    return formatScore + inLibrary + localFiles
}
