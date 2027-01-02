package com.skullpluggery.casaamp.core.audio

/** A stereo format the system can run its mixer at for the output. */
data class MixerFormat(val sampleRate: Int, val bitDepth: Int)

/** What the mixer runs at; [bitDepth] is null where the system does not say. */
data class RunningMixer(val sampleRate: Int, val bitDepth: Int?)

/* Above the two rates that every output is sent, up to the highest an Android track takes. */
private val hiResRates = listOf(88_200, 96_000, 176_400, 192_000)

/* The mixer format that leaves a track as it is: its own rate, in the smallest depth that holds it. An output without
   such a depth gets its deepest, and null stands for an output that cannot run at the rate. */
fun mixerFormatFor(sampleRate: Int, bitDepth: Int, offered: List<MixerFormat>): MixerFormat? {
    val atRate = offered.filter { it.sampleRate == sampleRate }
    return atRate.filter { it.bitDepth >= bitDepth }.minByOrNull { it.bitDepth } ?: atRate.maxByOrNull { it.bitDepth }
}

/* The highest format there can be a stream for, or null where there is none. Without `highRates` nothing above 48 kHz is asked for. */
fun highestOf(offered: List<MixerFormat>, highRates: Boolean): MixerFormat? =
    offered.filter { highRates || it.sampleRate <= MIXER_RATE }.maxByOrNull { it.sampleRate }

internal fun hiResRatesOf(offered: List<MixerFormat>): List<Int> = hiResRates.filter { rate -> offered.any { it.sampleRate == rate } }

/* The mixer that follows the track, where there is one, in place of the one the system tells of. */
fun OutputFormat.runningAt(mixer: RunningMixer?): OutputFormat =
    if (mixer == null || mixerFormats.isEmpty()) this else copy(sampleRate = mixer.sampleRate, bitDepth = mixer.bitDepth)
