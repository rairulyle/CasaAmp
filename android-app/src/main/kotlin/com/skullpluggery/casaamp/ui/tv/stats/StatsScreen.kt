package com.skullpluggery.casaamp.ui.tv.stats

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.statistics.ArtistTime
import com.skullpluggery.casaamp.core.statistics.LibraryTotals
import com.skullpluggery.casaamp.core.statistics.ListeningStats
import com.skullpluggery.casaamp.core.statistics.PlayBucket
import com.skullpluggery.casaamp.core.statistics.PlayedItem
import com.skullpluggery.casaamp.core.statistics.StatsPeriod
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MediaShelf
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.ScreenMessage
import com.skullpluggery.casaamp.ui.common.SkeletonLine
import com.skullpluggery.casaamp.ui.common.SkeletonShelf
import com.skullpluggery.casaamp.ui.common.StatsContent
import com.skullpluggery.casaamp.ui.common.StatsUi
import com.skullpluggery.casaamp.ui.common.bleedToEnd
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.entersFirstRow
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.rememberFocusMemory
import com.skullpluggery.casaamp.ui.common.rememberSkeletonPulse
import com.skullpluggery.casaamp.ui.common.remembersFocus
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.shownWhenChosen
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.common.topCut
import java.text.NumberFormat

private const val PERIODS_KEY = "periods"
private const val STATE_KEY = "state"
private const val HEADLINE_KEY = "headline"
private const val CHART_KEY = "chart"
private const val TRACKS_KEY = "tracks"
private const val ARTISTS_KEY = "artists"
private const val ALBUMS_KEY = "albums"
private const val LIBRARY_KEY = "library"
private val skeletonValueWidth = 120.dp
private val skeletonLabelWidth = 80.dp

/* The list runs on to the screen's right edge so a shelf's last card does; everything else stays in the frame. */
private val inFrame: Modifier
    @Composable get() = Modifier.padding(start = CasaSpace.control, end = LocalWindowLayout.current.edges.end + CasaSpace.control)

private val StatsPeriod.label: Int
    @StringRes get() = when (this) {
        StatsPeriod.LAST_7_DAYS -> R.string.stats_last_7_days
        StatsPeriod.LAST_30_DAYS -> R.string.stats_last_30_days
        StatsPeriod.LAST_12_MONTHS -> R.string.stats_last_12_months
        StatsPeriod.ALL_TIME -> R.string.stats_all_time
    }

@Composable
fun StatsScreen(ui: StatsUi, baseUrl: String, onSelect: (StatsPeriod) -> Unit, onItem: (MediaItem) -> Unit, onRetry: () -> Unit) {
    if (ui.content == StatsContent.NeedsNewerServer) {
        ScreenMessage(stringResource(R.string.stats_needs_newer_server))
        return
    }
    val memory = rememberFocusMemory()
    val periodFocus = remember { FocusRequester() }
    val shelves = remember(ui.content) { (ui.content as? StatsContent.Ready)?.let { shelvesOf(it.stats) }.orEmpty() }
    val restoreKey = memory.savedKey { key -> key == PERIODS_KEY || shelves.any { it.key == key } }
    val state = rememberLazyListState()
    ReportScroll(state)
    AlignedScrolling(state, underTopBar = true) { room ->
        LazyColumn(
            state = state,
            modifier = Modifier
                .bleedToEnd(LocalWindowLayout.current.edges.end)
                .fillMaxSize()
                .scrollEdges(CasaSpace.medium, underTopBar = true, topCut = state::topCut, bottomCut = state::bottomCut)
                .remembersFocus(memory, restoreKey.takeUnless { entersFirstRow() }),
            contentPadding = PaddingValues(top = room.top, bottom = room.end(0.dp)),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            item(key = PERIODS_KEY, contentType = PERIODS_KEY) {
                Periods(ui.period, periodFocus, onSelect, memory.child(PERIODS_KEY, restoreKey))
            }
            when (val content = ui.content) {
                StatsContent.Loading -> item(key = STATE_KEY, contentType = "skeleton") { StatsSkeleton(figures = if (ui.period.daily) 3 else 2) }
                StatsContent.Failed, StatsContent.NeedsNewerServer -> item(key = STATE_KEY, contentType = "failed") {
                    ScreenMessage(stringResource(R.string.stats_failed)) {
                        CasaPill(
                            text = stringResource(R.string.action_retry),
                            onClick = {
                                periodFocus.tryRequestFocus()
                                onRetry()
                            },
                        )
                    }
                }
                is StatsContent.Ready -> if (content.stats.totalPlays == 0) {
                    item(key = STATE_KEY, contentType = "empty") {
                        ScreenMessage(stringResource(if (ui.period == StatsPeriod.ALL_TIME) R.string.stats_empty_all_time else R.string.stats_empty))
                    }
                } else {
                    listened(content.stats, ui.since)
                    shelves.forEach { shelf ->
                        item(key = shelf.key, contentType = "shelf") {
                            StatsShelf(
                                shelf = shelf,
                                period = ui.period,
                                baseUrl = baseUrl,
                                onItem = { item ->
                                    memory.opened(shelf.key)
                                    onItem(item)
                                },
                                modifier = memory.child(shelf.key, restoreKey),
                            )
                        }
                    }
                }
            }
            ui.library?.takeIf { ui.content is StatsContent.Ready }?.let { totals ->
                item(key = LIBRARY_KEY, contentType = LIBRARY_KEY) { Library(totals) }
            }
        }
    }
}

@Composable
private fun Periods(selected: StatsPeriod, selectedFocus: FocusRequester, onSelect: (StatsPeriod) -> Unit, modifier: Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (LocalWindowLayout.current.compact) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            .then(inFrame)
            .focusRestorer(selectedFocus)
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        StatsPeriod.entries.forEach { period ->
            CasaPill(
                text = stringResource(period.label),
                selected = period == selected,
                onClick = { onSelect(period) },
                modifier = Modifier.shownWhenChosen(period == selected).then(if (period == selected) Modifier.focusRequester(selectedFocus) else Modifier),
            )
        }
    }
}

private fun LazyListScope.listened(stats: ListeningStats, since: String?) {
    item(key = HEADLINE_KEY, contentType = HEADLINE_KEY) {
        val dates = rememberStatsDates()
        Figures(
            listOfNotNull(
                Figure(numberText(stats.totalPlays), stringResource(R.string.stats_plays)),
                stats.busiestDay?.let { Figure(dates.day(it.date), stringResource(R.string.stats_busiest_day, playsText(it.plays))) },
                since?.let { Figure(dates.fullDay(it), stringResource(R.string.stats_since)) },
            ),
            valueStyle = if (LocalWindowLayout.current.compact) CasaType.rowTitle else CasaType.screenTitle,
        )
    }
    item(key = CHART_KEY, contentType = CHART_KEY) {
        val dates = rememberStatsDates()
        PlaysChart(
            buckets = stats.plays,
            label = if (stats.period.daily) dates::day else dates::month,
            description = stringResource(R.string.stats_chart),
            modifier = inFrame,
        )
    }
}

private class Figure(val value: String, val label: String)

@Composable
private fun Figures(figures: List<Figure>, valueStyle: TextStyle) {
    val perRow = if (LocalWindowLayout.current.compact) 2 else figures.size
    Column(modifier = inFrame.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
        figures.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.large)) {
                row.forEach { figure ->
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = figure.value, style = valueStyle, color = CasaTheme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(text = figure.label, style = CasaType.caption, color = CasaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(perRow - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Library(totals: LibraryTotals) {
    val figures = listOf(
        totals.artists to R.string.library_tab_artists,
        totals.albums to R.string.library_tab_albums,
        totals.tracks to R.string.library_tab_tracks,
        totals.playlists to R.string.library_tab_playlists,
    ).mapNotNull { (total, label) -> total?.let { Figure(numberText(it), stringResource(label)) } }
    if (figures.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        Text(text = stringResource(R.string.stats_library), style = CasaType.body, color = CasaTheme.colors.textSecondary, modifier = inFrame)
        Figures(
            figures,
            valueStyle = CasaType.rowTitle,
        )
    }
}

/* What each shelf's cards say under the name, by item. */
private sealed interface Measure {
    data class Plays(val count: Int) : Measure
    data class Minutes(val minutes: Double) : Measure
}

private class RankedShelf(val key: String, @StringRes val title: Int, val ranked: Map<MediaItem, Measure>)

private fun playedShelf(key: String, @StringRes title: Int, played: List<PlayedItem>) =
    RankedShelf(key, title, played.associate { it.item to Measure.Plays(it.plays) })

private fun shelvesOf(stats: ListeningStats): List<RankedShelf> = listOf(
    playedShelf(TRACKS_KEY, R.string.stats_top_tracks, stats.topTracks),
    RankedShelf(ARTISTS_KEY, R.string.stats_top_artists, stats.topArtists.associate { it.artist to Measure.Minutes(it.minutes) }),
    playedShelf(ALBUMS_KEY, R.string.stats_top_albums, stats.topAlbums),
).filter { it.ranked.isNotEmpty() }

/* The measure comes first, so a long artist name is what a narrow card cuts. */
@Composable
private fun StatsShelf(shelf: RankedShelf, period: StatsPeriod, baseUrl: String, onItem: (MediaItem) -> Unit, modifier: Modifier) {
    val resources = LocalResources.current
    val measured = { measure: Measure ->
        when (measure) {
            is Measure.Plays -> resources.getQuantityString(R.plurals.stats_play_count, measure.count, measure.count)
            is Measure.Minutes -> {
                val (hours, minutes) = hoursAndMinutes(measure.minutes)
                if (hours == 0) resources.getString(R.string.stats_minutes, minutes) else resources.getString(R.string.stats_hours_minutes, hours, minutes)
            }
        }
    }
    MediaShelf(
        title = stringResource(shelf.title),
        items = shelf.ranked.keys.toList(),
        baseUrl = baseUrl,
        onItem = { if (it.available) onItem(it) },
        secondLine = { item ->
            val note = if (item.available) item.artistNames else resources.getString(R.string.stats_unavailable)
            listOfNotNull(shelf.ranked[item]?.let(measured), note.ifEmpty { null }).joinToString(DETAIL_SEPARATOR)
        },
        order = period.key,
        modifier = modifier,
    )
}

/* As tall as what it stands for, so nothing moves when the numbers come. */
@Composable
private fun StatsSkeleton(figures: Int) {
    val pulse by rememberSkeletonPulse()
    Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
        Column(
            modifier = inFrame.graphicsLayer {
                alpha = pulse
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
            verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CasaSpace.large)) {
                repeat(figures) {
                    Column(modifier = Modifier.weight(1f)) {
                        SkeletonLine(CasaType.screenTitle, skeletonValueWidth, CasaSpace.large)
                        SkeletonLine(CasaType.caption, skeletonLabelWidth, CasaSpace.control)
                    }
                }
            }
            Column {
                Box(modifier = Modifier.fillMaxWidth().height(chartHeight).background(CasaTheme.colors.fill, CasaTheme.shapes.card))
                SkeletonLine(CasaType.caption, skeletonLabelWidth, CasaSpace.control)
            }
        }
        SkeletonShelf(title = stringResource(R.string.stats_top_tracks))
    }
}

@Composable
private fun rememberStatsDates(): StatsDates {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) { StatsDates(locale) { DateFormat.getBestDateTimePattern(locale, it) } }
}

@Composable
private fun numberText(number: Int): String = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(number)

@Composable
private fun playsText(count: Int): String = pluralStringResource(R.plurals.stats_play_count, count, count)

private val previewStats = ListeningStats(
    period = StatsPeriod.LAST_30_DAYS,
    plays = (1..31).map { PlayBucket("2026-12-${"$it".padStart(2, '0')}", if (it % 9 == 0) 0 else it * 7 % 31 + 2) },
    topTracks = listOf("Northern Lights", "Paper Boats", "A Very Long Song Title That Keeps Going", "Slow Tide", "Glass Hours")
        .mapIndexed { index, name -> PlayedItem(previewItem(MediaType.TRACK, name, "The Example Band"), 42 - index * 6) },
    topArtists = listOf("The Example Band", "Harbour Choir", "The Extraordinarily Patient Lighthouse Keepers of Wenmouth")
        .mapIndexed { index, name -> ArtistTime(previewItem(MediaType.ARTIST, name), 312.4 / (index * 4 + 1)) },
    topAlbums = listOf(
        PlayedItem(previewItem(MediaType.ALBUM, "Quiet Hours"), 96),
        PlayedItem(previewItem(MediaType.ALBUM, "Untitled Sessions").copy(available = false), 1),
    ),
)

private val previewTotals = LibraryTotals(artists = 324, albums = 1_208, tracks = 14_310, playlists = 27)

@Composable
private fun StatsPreview(ui: StatsUi) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(horizontal = CasaSpace.edgeHorizontal)) {
            StatsScreen(ui = ui, baseUrl = "", onSelect = {}, onItem = {}, onRetry = {})
        }
    }
}

private fun previewUi(content: StatsContent, period: StatsPeriod = StatsPeriod.LAST_30_DAYS) =
    StatsUi(period, content, since = "2026-09-18", library = previewTotals)

@Preview(device = "id:tv_1080p")
@Composable
private fun StatsReadyPreview() = StatsPreview(previewUi(StatsContent.Ready(previewStats)))

@Preview(device = "id:tv_1080p", heightDp = 1200)
@Composable
private fun StatsWholeAllTimePreview() = StatsPreview(
    previewUi(
        StatsContent.Ready(
            previewStats.copy(period = StatsPeriod.ALL_TIME, plays = listOf("2026-09" to 120, "2026-10" to 640, "2026-11" to 512, "2026-12" to 388).map { PlayBucket(it.first, it.second) }),
        ),
        StatsPeriod.ALL_TIME,
    ),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun StatsLoadingPreview() = StatsPreview(StatsUi(StatsPeriod.LAST_7_DAYS))

@Preview(device = "id:tv_1080p")
@Composable
private fun StatsFailedPreview() = StatsPreview(StatsUi(StatsPeriod.LAST_7_DAYS, StatsContent.Failed))

@Preview(device = "id:tv_1080p")
@Composable
private fun StatsEmptyPreview() =
    StatsPreview(previewUi(StatsContent.Ready(ListeningStats(StatsPeriod.LAST_7_DAYS, emptyList(), emptyList(), emptyList(), emptyList())), StatsPeriod.LAST_7_DAYS))

@Preview(device = "id:tv_1080p")
@Composable
private fun StatsNeedsNewerServerPreview() = StatsPreview(StatsUi(StatsPeriod.LAST_7_DAYS, StatsContent.NeedsNewerServer))
