package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.model.AudioFormat

private const val SECONDS_PER_HOUR = 3600
private const val SECONDS_PER_MINUTE = 60
private const val HZ_PER_KHZ = 1000

fun formatTime(seconds: Double): String {
    val total = seconds.coerceAtLeast(0.0).toLong()
    val hours = total / SECONDS_PER_HOUR
    val minutes = total % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val secs = (total % SECONDS_PER_MINUTE).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$secs" else "$minutes:$secs"
}

fun qualityLabel(format: AudioFormat?): String? {
    val codec = format?.contentType?.takeUnless { it.isBlank() || it == "?" } ?: return null
    if (format.sampleRate <= 0 || format.bitDepth <= 0) return null
    val kiloHertz = if (format.sampleRate % HZ_PER_KHZ == 0) {
        (format.sampleRate / HZ_PER_KHZ).toString()
    } else {
        (format.sampleRate.toDouble() / HZ_PER_KHZ).toString()
    }
    return "${codec.uppercase()} ${format.bitDepth}/$kiloHertz"
}
