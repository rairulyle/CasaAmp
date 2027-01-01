package com.skullpluggery.casaamp.core.model

private const val SECONDS_PER_HOUR = 3600
private const val SECONDS_PER_MINUTE = 60

private fun <T> timeParts(seconds: Double, parts: (hours: Long, minutes: Long, seconds: Long) -> T): T {
    val total = seconds.coerceAtLeast(0.0).toLong()
    return parts(total / SECONDS_PER_HOUR, total % SECONDS_PER_HOUR / SECONDS_PER_MINUTE, total % SECONDS_PER_MINUTE)
}

fun formatTime(seconds: Double): String = timeParts(seconds) { hours, minutes, left ->
    val secs = left.toString().padStart(2, '0')
    if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$secs" else "$minutes:$secs"
}

/* The same in words, for a screen reader: "1:12" can also be read as a time of day. */
fun spokenTime(seconds: Double, hours: (Int) -> String, minutes: (Int) -> String, secs: (Int) -> String): String = timeParts(seconds) { h, m, s ->
    listOf(h to hours, m to minutes, s to secs).filter { (count) -> count > 0 }.ifEmpty { listOf(0L to secs) }
        .joinToString(" ") { (count, words) -> words(count.toInt()) }
}
