package com.skullpluggery.casaamp.core.statistics

import com.skullpluggery.casaamp.core.model.MediaItem

/* The server's periods are rolling: its "month" is the last 30 days, not this month. */
enum class StatsPeriod(val key: String, val daily: Boolean) {
    LAST_7_DAYS("week", daily = true),
    LAST_30_DAYS("month", daily = true),
    LAST_12_MONTHS("year", daily = false),
    ALL_TIME("all_time", daily = false);

    companion object {
        val default = LAST_30_DAYS

        fun fromKey(key: String?): StatsPeriod = entries.firstOrNull { it.key == key } ?: default
    }
}

/* `date` is a day (2026-12-27) in a daily period and a month (2026-12) in the others. */
data class PlayBucket(val date: String, val plays: Int)

data class PlayedItem(val item: MediaItem, val plays: Int)

data class ArtistTime(val artist: MediaItem, val minutes: Double)

data class ListeningStats(
    val period: StatsPeriod,
    val plays: List<PlayBucket>,
    val topTracks: List<PlayedItem>,
    val topArtists: List<ArtistTime>,
    val topAlbums: List<PlayedItem>,
) {
    val totalPlays: Int get() = plays.sumOf { it.plays }
    val busiestDay: PlayBucket? get() = plays.maxByOrNull { it.plays }?.takeIf { period.daily && it.plays > 0 }
}

/* A total that could not be read is null. */
data class LibraryTotals(val artists: Int?, val albums: Int?, val tracks: Int?, val playlists: Int?) {
    val isComplete: Boolean get() = artists != null && albums != null && tracks != null && playlists != null

    fun filledFrom(earlier: LibraryTotals?): LibraryTotals =
        LibraryTotals(artists ?: earlier?.artists, albums ?: earlier?.albums, tracks ?: earlier?.tracks, playlists ?: earlier?.playlists)
}
