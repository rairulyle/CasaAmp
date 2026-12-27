package com.skullpluggery.casaamp.ui.tv.stats

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private const val MINUTES_PER_HOUR = 60

/* The server's bucket names, in the device's own way of writing dates. */
class StatsDates(private val locale: Locale, pattern: (skeleton: String) -> String) {
    private val day = formatter(pattern("dMMM"))
    private val fullDay = formatter(pattern("dMMMyyyy"))
    private val month = formatter(pattern("MMMyyyy"))

    private fun formatter(pattern: String) = DateTimeFormatter.ofPattern(pattern, locale)

    fun day(date: String): String = readable(date) { LocalDate.parse(it).format(day) }

    fun fullDay(date: String): String = readable(date) { LocalDate.parse(it).format(fullDay) }

    fun month(date: String): String = readable(date) { YearMonth.parse(it).format(month) }

    private fun readable(date: String, format: (String) -> String) = runCatching { format(date) }.getOrDefault(date)
}

/* Whole hours and minutes; anything heard at all is at least a minute. */
internal fun hoursAndMinutes(minutes: Double): Pair<Int, Int> {
    val total = minutes.roundToInt().coerceAtLeast(1)
    return total / MINUTES_PER_HOUR to total % MINUTES_PER_HOUR
}
