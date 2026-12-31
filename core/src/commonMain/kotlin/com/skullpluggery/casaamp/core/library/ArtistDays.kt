package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import kotlin.math.abs

enum class ArtistDayKind { BORN, DIED, FOUNDED, DISBANDED }

data class ArtistDay(val kind: ArtistDayKind, val year: Int, val month: Int, val day: Int)

private val groupTypes = setOf("group", "orchestra", "choir")
private val fullDate = Regex("(\\d{4})-(\\d{2})-(\\d{2})")
private val daysBefore = listOf(0, 31, 60, 91, 121, 152, 182, 213, 244, 274, 305, 335)
private const val DAYS = 366

/* What a timeline has an artist for: of the days the server knows whole, the one whose anniversary is nearest to `month` and
   `day`. The server picks the artists, by a birth or an end within days of today, but does not say which of the two it was. */
fun artistDayOf(artist: MediaItem, month: Int, day: Int): ArtistDay? {
    val life = artist.metadata?.lifeSpan ?: return null
    val isGroup = artist.metadata.artistEntityType in groupTypes
    val days = listOfNotNull(
        dayOf(life.begin, if (isGroup) ArtistDayKind.FOUNDED else ArtistDayKind.BORN),
        dayOf(life.end.takeIf { life.ended }, if (isGroup) ArtistDayKind.DISBANDED else ArtistDayKind.DIED),
    )
    val today = daysBefore[month - 1] + day
    return days.minByOrNull { abs(daysBefore[it.month - 1] + it.day - today).let { apart -> minOf(apart, DAYS - apart) } }
}

private fun dayOf(date: String?, kind: ArtistDayKind): ArtistDay? {
    val (year, month, day) = date?.let(fullDate::matchEntire)?.destructured ?: return null
    return ArtistDay(kind, year.toInt(), month.toInt(), day.toInt()).takeIf { it.month in 1..12 && it.day in 1..31 }
}
