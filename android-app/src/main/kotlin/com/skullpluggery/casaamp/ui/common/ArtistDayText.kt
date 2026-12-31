package com.skullpluggery.casaamp.ui.common

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.ArtistDay
import com.skullpluggery.casaamp.core.library.ArtistDayKind
import com.skullpluggery.casaamp.core.library.artistDayOf
import com.skullpluggery.casaamp.core.model.MediaItem
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ArtistDayKind.words: Int
    get() = when (this) {
        ArtistDayKind.BORN -> R.string.artist_day_born
        ArtistDayKind.DIED -> R.string.artist_day_died
        ArtistDayKind.FOUNDED -> R.string.artist_day_founded
        ArtistDayKind.DISBANDED -> R.string.artist_day_disbanded
    }

/* A day that its month does not have is the last one it has. */
internal fun dateOf(day: ArtistDay): LocalDate = YearMonth.of(day.year, day.month).let { it.atDay(day.day.coerceAtMost(it.lengthOfMonth())) }

/* What goes under an artist in a row of days to remember: "Born Jan 3, 1950". Empty where the server gives no whole date. */
@Composable
fun rememberArtistDayLine(): (MediaItem) -> String {
    val strings = rememberStrings()
    return remember(strings) {
        val format = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "yMMMd"))
        val today = LocalDate.now();
        { artist -> artistDayOf(artist, today.monthValue, today.dayOfMonth)?.let { strings.get(it.kind.words, dateOf(it).format(format)) }.orEmpty() }
    }
}
