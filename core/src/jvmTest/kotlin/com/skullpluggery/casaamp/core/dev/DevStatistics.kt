package com.skullpluggery.casaamp.core.dev

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt
import kotlin.random.Random

private const val MAX_LIMIT = 500
private const val FAVOURITES = 60

private val periodDays = mapOf("week" to 7L, "month" to 30L, "year" to 365L)

/* How long ago the listener's history starts and how many tracks a day they play at most. */
private class Habit(val days: Int, val dailyPlays: Int)

private val habits = mapOf(DEV_USERNAME to Habit(days = 100, dailyPlays = 34), DEV_GUEST_USERNAME to Habit(days = 12, dailyPlays = 9))

private class Play(val track: Track, val at: Instant)

/* The statistics commands of Music Assistant 2.11, over a made-up history that ends now. A user without a habit has
   played nothing. */
internal class DevStatistics(private val library: DevLibrary, private val now: () -> Instant = Instant::now) {
    private val history = habits.mapValues { (user, habit) -> historyOf(user, habit) }

    fun playsOverTime(user: String, period: String, granularity: String, zone: String): JsonArray {
        val zoneId = ZoneId.of(zone)
        val start = startOf(period)
        val local = plays(user, period).map { it.at.atZone(zoneId).toLocalDate() }
        val first = local.minOrNull() ?: return JsonArray(emptyList())
        val from = start?.let { minOf(first, it.atZone(zoneId).toLocalDate()) } ?: first
        val today = now().atZone(zoneId).toLocalDate()
        val key = keyOf(granularity)
        val counts = local.groupingBy(key).eachCount()
        return buildJsonArray {
            generateSequence(from) { it.plusDays(1) }.takeWhile { it <= today }.map(key).distinct().forEach { bucket ->
                addJsonObject {
                    put("timestamp", bucket)
                    put("value", counts[bucket] ?: 0)
                }
            }
        }
    }

    fun topItems(user: String, period: String, mediaType: String, limit: Int): JsonArray {
        val item: (Play) -> LibraryItem = when (mediaType) {
            "track" -> { play -> play.track }
            "artist" -> { play -> play.track.artist }
            "album" -> { play -> play.track.album }
            else -> return JsonArray(emptyList())
        }
        val ranked = plays(user, period).groupingBy(item).eachCount().entries.sortedByDescending { it.value }
        return JsonArray(ranked.take(checked(limit)).map { (played, count) ->
            buildJsonObject {
                put("item", mappingJson(played))
                put("play_count", count)
            }
        })
    }

    fun listeningTime(user: String, period: String, groupBy: String, limit: Int): JsonArray {
        if (groupBy != "artist") throw DevError(3, "The dev server groups by artist only")
        val ranked = plays(user, period).groupBy { it.track.artist }.mapValues { (_, plays) -> plays.sumOf { it.track.duration } }
            .entries.sortedByDescending { it.value }
        return JsonArray(ranked.take(checked(limit)).map { (artist, seconds) ->
            buildJsonObject {
                put("name", artist.name)
                put("minutes", (seconds / 6.0).roundToInt() / 10.0)
                put("item", mappingJson(artist))
            }
        })
    }

    private fun plays(user: String, period: String): List<Play> {
        val start = startOf(period)
        return history[user].orEmpty().filter { start == null || it.at >= start }
    }

    private fun startOf(period: String): Instant? = when (period) {
        "all_time" -> null
        "today" -> now().atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay().toInstant(ZoneOffset.UTC)
        else -> now() - Duration.ofDays(periodDays[period] ?: throw DevError(3, "period must be today, week, month, year, or all_time"))
    }

    private fun keyOf(granularity: String): (LocalDate) -> String = when (granularity) {
        "day" -> LocalDate::toString
        "month" -> { day -> YearMonth.from(day).toString() }
        else -> throw DevError(3, "The dev server counts by day or month only")
    }

    private fun checked(limit: Int): Int = if (limit < 1) throw DevError(3, "Statistics limit must be at least 1") else limit.coerceAtMost(MAX_LIMIT)

    /* Squaring the draw makes the first favourites come up most, so the lists have a clear order. */
    private fun historyOf(user: String, habit: Habit): List<Play> {
        val random = Random(user.hashCode())
        val favourites = library.tracks.shuffled(random).take(FAVOURITES)
        val end = now()
        return (0 until habit.days).flatMap { daysAgo ->
            List(random.nextInt(habit.dailyPlays)) {
                val draw = random.nextDouble()
                val at = end - Duration.ofDays(daysAgo.toLong()) - Duration.ofMinutes(random.nextLong(24 * 60L))
                Play(favourites[(draw * draw * FAVOURITES).toInt()], at)
            }
        }
    }
}
