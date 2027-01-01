package com.skullpluggery.casaamp.ui.tv.item

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.hasFormat
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.image.heroArt
import com.skullpluggery.casaamp.core.image.placeholder
import com.skullpluggery.casaamp.core.library.AlbumRows
import com.skullpluggery.casaamp.core.library.ArtistTracksKind
import com.skullpluggery.casaamp.core.library.Contents
import com.skullpluggery.casaamp.core.library.GenreShelf
import com.skullpluggery.casaamp.core.library.Listened
import com.skullpluggery.casaamp.core.library.ReleaseKind
import com.skullpluggery.casaamp.core.library.ReleaseSection
import com.skullpluggery.casaamp.core.library.SortChoice
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SortSection
import com.skullpluggery.casaamp.core.library.SourceChoice
import com.skullpluggery.casaamp.core.library.TrackRows
import com.skullpluggery.casaamp.core.library.about
import com.skullpluggery.casaamp.core.library.albumPage
import com.skullpluggery.casaamp.core.library.artistPage
import com.skullpluggery.casaamp.core.library.canBeLiked
import com.skullpluggery.casaamp.core.library.releaseSourceOf
import com.skullpluggery.casaamp.core.library.trackVersionLine
import com.skullpluggery.casaamp.core.model.Chapter
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.Metadata
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.playback.hasEndlessMix
import com.skullpluggery.casaamp.core.playback.isOn
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.qualityBadgeHeight
import com.skullpluggery.casaamp.ui.common.ActionMenu
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.BesideOrUnder
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.FittedQualityMark
import com.skullpluggery.casaamp.ui.common.FittedText
import com.skullpluggery.casaamp.ui.common.FormatLevel
import com.skullpluggery.casaamp.ui.common.HeroNameFits
import com.skullpluggery.casaamp.ui.common.ItemStanding
import com.skullpluggery.casaamp.ui.common.LinkSeparator
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.LocalEmptyItems
import com.skullpluggery.casaamp.ui.common.LocalLikes
import com.skullpluggery.casaamp.ui.common.LocalProviderNames
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MediaActions
import com.skullpluggery.casaamp.ui.common.MediaShelf
import com.skullpluggery.casaamp.ui.common.MenuAnchor
import com.skullpluggery.casaamp.ui.common.PlayBlock
import com.skullpluggery.casaamp.ui.common.QualitiesInView
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.RowAction
import com.skullpluggery.casaamp.ui.common.SkeletonShelf
import com.skullpluggery.casaamp.ui.common.SkeletonTrackRows
import com.skullpluggery.casaamp.ui.common.SortControl
import com.skullpluggery.casaamp.ui.common.SourceControl
import com.skullpluggery.casaamp.ui.common.TextLink
import com.skullpluggery.casaamp.ui.common.TextLinkRoom
import com.skullpluggery.casaamp.ui.common.TrackRow
import com.skullpluggery.casaamp.ui.common.albumMetaLine
import com.skullpluggery.casaamp.ui.common.bleedToEnd
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.countMetaLine
import com.skullpluggery.casaamp.ui.common.discStarts
import com.skullpluggery.casaamp.ui.common.entersFirstRow
import com.skullpluggery.casaamp.ui.common.itemKindOf
import com.skullpluggery.casaamp.ui.common.markOf
import com.skullpluggery.casaamp.ui.common.mixAction
import com.skullpluggery.casaamp.ui.common.playActions
import com.skullpluggery.casaamp.ui.common.pageCover
import com.skullpluggery.casaamp.ui.common.playlistArtOf
import com.skullpluggery.casaamp.ui.common.playlistMetaLine
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.previewMediaActions
import com.skullpluggery.casaamp.ui.common.previewShelfItems
import com.skullpluggery.casaamp.ui.common.previewTracks
import com.skullpluggery.casaamp.ui.common.qualityOf
import com.skullpluggery.casaamp.ui.common.releaseCardLine
import com.skullpluggery.casaamp.ui.common.rememberFocusMemory
import com.skullpluggery.casaamp.ui.common.rememberOffer
import com.skullpluggery.casaamp.ui.common.remembersFocus
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.standingActions
import com.skullpluggery.casaamp.ui.common.standingOf
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.common.topCut
import com.skullpluggery.casaamp.ui.common.trackMetaLine
import com.skullpluggery.casaamp.ui.common.versionCardLine
import com.skullpluggery.casaamp.ui.tv.frame.topCutUnderHero
import com.skullpluggery.casaamp.ui.tv.panels.AboutText
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.launch

private val iconButtonSize = 40.dp
private val iconButtonIconSize = 20.dp

/* The list runs on to the screen's right edge so a shelf's last card does; everything else stays in the frame. */
private val inFrame: Modifier
    @Composable get() = Modifier.padding(end = LocalWindowLayout.current.edges.end)

private const val HEADER_KEY = "header"
private const val ARTIST_KEY = "artist"
private const val ALBUM_KEY = "album"
private const val RELEASES_STATE_KEY = "releases-state"
private const val TRACKS_TITLE_KEY = "tracks-title"
private const val TRACKS_STATE_KEY = "tracks-state"
private const val VERSIONS_KEY = "versions"
private const val MORE_FROM_ARTIST_KEY = "more-from-artist"
private const val APPEARS_ON_KEY = "appears-on"
private const val SIMILAR_KEY = "similar"
private const val GENRE_STATE_KEY = "genre-state"

private const val DESCRIPTION_KEY = "description"
private const val CHAPTERS_TITLE_KEY = "chapters-title"

private fun trackKey(index: Int) = "track:$index"

private fun chapterKey(index: Int) = "chapter:$index"

private fun releasesKey(kind: ReleaseKind) = "releases:$kind"

@StringRes
private fun titleOf(kind: ReleaseKind): Int = when (kind) {
    ReleaseKind.ALBUM -> R.string.item_albums
    ReleaseKind.EP -> R.string.item_eps
    ReleaseKind.SINGLE -> R.string.item_singles
}

@StringRes
private fun titleOf(type: MediaType): Int = when (type) {
    MediaType.ARTIST -> R.string.library_tab_artists
    MediaType.ALBUM -> R.string.library_tab_albums
    MediaType.PLAYLIST -> R.string.library_tab_playlists
    MediaType.RADIO -> R.string.library_tab_radio
    MediaType.AUDIOBOOK -> R.string.library_tab_audiobooks
    MediaType.PODCAST -> R.string.library_tab_podcasts
    else -> R.string.library_tab_tracks
}

@StringRes
internal fun artistTracksTitleOf(kind: ArtistTracksKind?, tracks: Loadable<List<MediaItem>>): Int? {
    if (tracks !is Loadable.Ready || tracks.value.isEmpty()) return null
    return when (kind) {
        ArtistTracksKind.POPULAR -> R.string.item_popular
        ArtistTracksKind.ARTIST -> R.string.item_tracks
        null -> null
    }
}

data class ItemActions(
    val play: () -> Unit,
    val shuffle: () -> Unit,
    val playNext: () -> Unit,
    val addToQueue: () -> Unit,
    val startMix: () -> Unit,
    val playTrack: (MediaItem) -> Unit,
    val playChapter: (Chapter) -> Unit,
    val openPage: (MediaItem) -> Unit,
    val toggleLike: () -> Unit,
    val sort: (SortSection, SortOrder) -> Unit,
    val showSource: (String?) -> Unit,
    val retry: () -> Unit,
    val track: MediaActions,
    val openAbout: (AboutText) -> Unit = {},
)

internal fun ItemActions.heldBy(block: PlayBlock): ItemActions = copy(
    play = { block.unlessBlocked(play) },
    shuffle = { block.unlessBlocked(shuffle) },
    playNext = { block.unlessBlocked(playNext) },
    addToQueue = { block.unlessBlocked(addToQueue) },
    startMix = { block.unlessBlocked(startMix) },
)

@Composable
private fun metaLineOf(header: MediaItem, tracks: Loadable<List<MediaItem>>, releases: Loadable<List<ReleaseSection>>): String {
    val resources = LocalResources.current
    val trackCount = { n: Int -> resources.getQuantityString(R.plurals.item_track_count, n, n) }
    val readyTracks = (tracks as? Loadable.Ready)?.value
    return when (header.mediaType) {
        MediaType.ALBUM -> albumMetaLine(header, readyTracks, trackCount)
        MediaType.TRACK, MediaType.AUDIOBOOK -> trackMetaLine(header)
        MediaType.PLAYLIST -> playlistMetaLine(readyTracks, trackCount)
        MediaType.PODCAST -> countMetaLine(readyTracks) { n -> resources.getQuantityString(R.plurals.item_episode_count, n, n) }
        MediaType.ARTIST -> countMetaLine((releases as? Loadable.Ready)?.value?.flatMap { it.items }) { n ->
            resources.getQuantityString(R.plurals.item_release_count, n, n)
        }
        else -> ""
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemScreen(
    header: MediaItem,
    tracks: Loadable<List<MediaItem>>,
    releases: Loadable<List<ReleaseSection>>,
    baseUrl: String,
    actions: ItemActions,
    source: SourceChoice = SourceChoice(),
    tracksKind: ArtistTracksKind? = null,
    tracksSort: SortChoice? = null,
    guestOn: List<MediaItem> = emptyList(),
    similar: List<MediaItem> = emptyList(),
    albumRows: AlbumRows = AlbumRows(),
    trackRows: TrackRows = TrackRows(),
    genre: Loadable<List<GenreShelf>>? = null,
    playing: Playing = Playing(),
    starting: Boolean = false,
) {
    val memory = rememberFocusMemory()
    val playFocus = remember { FocusRequester() }
    val playBlock = remember { PlayBlock().apply { start() } }
    val headerActions = remember(actions) { actions.heldBy(playBlock) }
    val state = rememberLazyListState()
    val withoutPage = listOf(ARTIST_KEY to header.artistPage, ALBUM_KEY to header.albumPage).filter { (_, page) -> page == null }.map { (key) -> key }
    val restoreKey = memory.savedKey { it != HEADER_KEY && it !in withoutPage }
    val remembered = { key: String -> memory.child(key, restoreKey) }
    val isArtist = header.mediaType == MediaType.ARTIST
    /* Its focus group spans the rest of the title row: focus search weighs a candidate's distance from the middle, and
       a narrow chip lost to the full-width cards below it on Down from a track row. */
    val sortControl: @Composable (SortChoice, Modifier, @Composable (Modifier) -> Unit) -> Unit = { sort, modifier, before ->
        Row(modifier = modifier.fillMaxWidth().focusGroup(), horizontalArrangement = Arrangement.spacedBy(CasaSpace.small, Alignment.End)) {
            before(Modifier.weight(1f, fill = false))
            SortControl(sort = sort, onChoose = { actions.sort(sort.section, it) }, modifier = Modifier.weight(1f, fill = false))
        }
    }
    val scope = rememberCoroutineScope()
    val retry = {
        playBlock.start()
        if (!playFocus.tryRequestFocus()) {
            scope.launch {
                state.scrollToItem(0)
                playFocus.tryRequestFocus()
            }
        }
        actions.retry()
    }

    /* The same artwork the hero shows for such a playlist. */
    val art = header.art ?: (tracks as? Loadable.Ready)?.value?.takeIf { header.mediaType == MediaType.PLAYLIST }?.let(::playlistArtOf)

    val resources = LocalResources.current
    val providers = LocalProviderNames.current
    val plainShelf: LazyListScope.(String, String, List<MediaItem>, ((MediaItem) -> String)?) -> Unit = { key, title, items, releaseLine ->
        item(key = key, contentType = "shelf") {
            MediaShelf(
                title = title,
                items = items,
                baseUrl = baseUrl,
                secondLine = releaseLine,
                source = releaseLine?.let { { release -> releaseSourceOf(release, providers) } },
                onItem = {
                    memory.opened(key)
                    actions.openPage(it)
                },
                modifier = Modifier.padding(top = CasaSpace.medium),
                rowModifier = remembered(key),
            )
        }
    }

    (tracks as? Loadable.Ready)?.let { ready ->
        QualitiesInView(ready.value, ::trackKey, visibleKeys = { state.layoutInfo.visibleItemsInfo.map { it.key } })
    }

    val about = remember(header) { header.about }
    val heroAspect = LocalWindowLayout.current.homeHeroAspect
    val pictures = remember(baseUrl, header, heroAspect) {
        val of = { image: MediaImage?, size: ArtSize -> artworkUrl(baseUrl, image, size) }
        ArtistPictures(card = of(header.art, ArtSize.S256), own = of(header.art, ArtSize.S1024), hero = of(header.heroArt(heroAspect), ArtSize.S1024))
    }
    val heroPlace = remember(state) { ArtistHeroPlace(state) }
    ReportScroll(state)
    if (isArtist) ArtistHeroBackground(pictures, heroPlace)
    AlignedScrolling(state, underTopBar = true) { room ->
        LazyColumn(
            state = state,
            modifier = Modifier
                .bleedToEnd(LocalWindowLayout.current.edges.end)
                .fillMaxSize()
                .scrollEdges(CasaSpace.small, underTopBar = true, topCut = if (isArtist) state::topCutUnderHero else state::topCut, bottomCut = state::bottomCut)
                .remembersFocus(memory, restoreKey.takeUnless { entersFirstRow() }, fallback = playFocus),
            contentPadding = PaddingValues(top = room.top, bottom = room.end(ExpandableRowHeight)),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
        ) {
            item(key = HEADER_KEY, contentType = HEADER_KEY) {
                Header(
                    header = header,
                    tracks = tracks,
                    playing = playing,
                    starting = starting,
                    metaLine = metaLineOf(header, tracks, releases),
                    artUrl = remember(baseUrl, art) { artworkUrl(baseUrl, art, ArtSize.S512) },
                    cardArtUrl = remember(baseUrl, art) { artworkUrl(baseUrl, art, ArtSize.S256) },
                    heroUrl = pictures.hero,
                    heroPlace = heroPlace,
                    actions = headerActions,
                    playFocus = playFocus,
                    artistModifier = remembered(ARTIST_KEY),
                    albumModifier = remembered(ALBUM_KEY),
                    buttonsModifier = remembered(HEADER_KEY),
                )
            }
            about?.let { text ->
                item(key = DESCRIPTION_KEY, contentType = DESCRIPTION_KEY) {
                    Description(text, onOpen = { actions.openAbout(AboutText(header.name, text)) }, modifier = remembered(DESCRIPTION_KEY).then(inFrame).padding(start = CasaSpace.control, end = CasaSpace.control, top = if (isArtist) CasaSpace.control else 0.dp))
                }
            }
            if (header.mediaType == MediaType.AUDIOBOOK && header.chapters.isNotEmpty()) {
                item(key = CHAPTERS_TITLE_KEY, contentType = CHAPTERS_TITLE_KEY) { SectionTitle(stringResource(R.string.item_chapters)) }
                header.chapters.forEachIndexed { index, chapter ->
                    item(key = chapterKey(index), contentType = "chapter") {
                        ChapterRow(
                            chapter = chapter,
                            number = index + 1,
                            playing = chapter == playing.now?.takeIf { it.isOn(header) }?.chapter,
                            onClick = {
                                memory.opened(chapterKey(index))
                                actions.playChapter(chapter)
                            },
                            modifier = remembered(chapterKey(index)).then(inFrame).padding(horizontal = CasaSpace.control),
                        )
                    }
                }
            }
            artistTracksTitleOf(tracksKind, tracks)?.takeIf { isArtist }?.let { title ->
                item(key = TRACKS_TITLE_KEY, contentType = TRACKS_TITLE_KEY) {
                    SectionTitle(stringResource(title), action = tracksSort?.let { { sortControl(it, Modifier) {} } })
                }
            }
            tracksSection(
                header = header,
                tracks = tracks,
                baseUrl = baseUrl,
                onTrack = { index, track ->
                    memory.opened(trackKey(index))
                    actions.playTrack(track)
                },
                actions = actions,
                playing = playing,
                onRetry = retry,
                rowModifier = remembered,
            )
            if (isArtist) {
                releasesSections(
                    releases = releases,
                    baseUrl = baseUrl,
                    onAlbum = { kind, album ->
                        memory.opened(releasesKey(kind))
                        actions.openPage(album)
                    },
                    sortControl = sortControl,
                    source = source,
                    onSource = actions.showSource,
                    onRetry = retry,
                    sectionModifier = remembered,
                )
                listOf(Triple(APPEARS_ON_KEY, R.string.item_appears_on, guestOn), Triple(SIMILAR_KEY, R.string.item_similar_artists, similar))
                    .filter { (_, _, items) -> items.isNotEmpty() }
                    .forEach { (key, title, items) ->
                        plainShelf(key, resources.getString(title), items, null)
                    }
            }
            if (albumRows.versions.isNotEmpty()) {
                plainShelf(VERSIONS_KEY, resources.getString(R.string.item_other_versions), albumRows.versions) { versionCardLine(it, resources::getString) }
            }
            if (albumRows.moreFromArtist.isNotEmpty()) {
                val title = resources.getString(R.string.item_more_from, header.artists.firstOrNull()?.name.orEmpty())
                plainShelf(MORE_FROM_ARTIST_KEY, title, albumRows.moreFromArtist) { releaseCardLine(it, resources::getString) }
            }
            if (trackRows.similar.isNotEmpty()) {
                plainShelf(SIMILAR_KEY, resources.getString(R.string.item_similar_tracks), trackRows.similar, null)
            }
            if (trackRows.versions.isNotEmpty()) {
                plainShelf(VERSIONS_KEY, resources.getString(R.string.item_other_versions), trackRows.versions, ::trackVersionLine)
            }
            if (trackRows.albums.isNotEmpty()) {
                plainShelf(APPEARS_ON_KEY, resources.getString(R.string.item_appears_on), trackRows.albums) { versionCardLine(it, resources::getString) }
            }
            when (genre) {
                null -> Unit
                Loadable.Loading -> item(key = GENRE_STATE_KEY, contentType = "skeleton-shelf") { SkeletonShelf(title = null) }
                Loadable.Failed -> item(key = GENRE_STATE_KEY, contentType = "failed") {
                    SectionMessage(stringResource(R.string.item_failed), onRetry = retry, modifier = remembered(GENRE_STATE_KEY).then(inFrame))
                }
                is Loadable.Ready -> {
                    if (genre.value.isEmpty()) {
                        item(key = GENRE_STATE_KEY, contentType = "empty") { SectionMessage(stringResource(R.string.item_genre_empty), modifier = inFrame) }
                    }
                    genre.value.forEach { shelf -> plainShelf("genre:${shelf.type}", resources.getString(titleOf(shelf.type)), shelf.items, null) }
                }
            }
        }
    }
}

private fun LazyListScope.releasesSections(
    releases: Loadable<List<ReleaseSection>>,
    baseUrl: String,
    onAlbum: (ReleaseKind, MediaItem) -> Unit,
    sortControl: @Composable (SortChoice, Modifier, before: @Composable (Modifier) -> Unit) -> Unit,
    source: SourceChoice,
    onSource: (String?) -> Unit,
    onRetry: () -> Unit,
    sectionModifier: (String) -> Modifier,
) {
    when (releases) {
        Loadable.Loading -> item(key = RELEASES_STATE_KEY, contentType = "skeleton-shelf") {
            SkeletonShelf(title = stringResource(R.string.item_albums), modifier = Modifier.padding(top = CasaSpace.medium))
        }
        Loadable.Failed -> item(key = RELEASES_STATE_KEY, contentType = "failed") {
            Column(modifier = sectionModifier(RELEASES_STATE_KEY)) {
                SectionTitle(stringResource(R.string.item_albums))
                SectionMessage(stringResource(R.string.item_albums_failed), modifier = inFrame, onRetry = onRetry)
            }
        }
        is Loadable.Ready -> releases.value.forEachIndexed { index, section ->
            val key = releasesKey(section.kind)
            /* By place, not kind: another source can lack the first kind, and the control there must keep its focus. */
            item(key = "releases:$index", contentType = "shelf") {
                val resources = LocalResources.current
                val providers = LocalProviderNames.current
                MediaShelf(
                    title = stringResource(titleOf(section.kind)),
                    items = section.items,
                    baseUrl = baseUrl,
                    onItem = { onAlbum(section.kind, it) },
                    secondLine = { release -> releaseCardLine(release, resources::getString) },
                    source = { release -> releaseSourceOf(release, providers) },
                    order = listOfNotNull(section.kind.name, section.sort.order.key, source.current?.key).joinToString("/"),
                    titleAction = {
                        sortControl(section.sort, inFrame.padding(end = CasaSpace.control)) { modifier ->
                            if (index == 0 && source.options.isNotEmpty()) SourceControl(source = source, onChoose = onSource, modifier = modifier)
                        }
                    },
                    modifier = Modifier.padding(top = CasaSpace.medium),
                    /* The page's memory restores into the cards, never the sort control above them. */
                    rowModifier = sectionModifier(key),
                )
            }
        }
    }
}

private fun LazyListScope.tracksSection(
    header: MediaItem,
    tracks: Loadable<List<MediaItem>>,
    baseUrl: String,
    onTrack: (Int, MediaItem) -> Unit,
    actions: ItemActions,
    playing: Playing,
    onRetry: () -> Unit,
    rowModifier: (String) -> Modifier,
) {
    when (tracks) {
        Loadable.Loading -> item(key = TRACKS_STATE_KEY, contentType = "skeleton") {
            Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
                /* The heading's room: which one an artist's tracks get is known only with them. */
                if (header.mediaType == MediaType.ARTIST) SectionTitle("")
                SkeletonTrackRows(modifier = inFrame.padding(horizontal = CasaSpace.control), numbered = header.mediaType == MediaType.ALBUM)
            }
        }
        Loadable.Failed -> item(key = TRACKS_STATE_KEY, contentType = "failed") {
            val failed = if (header.mediaType == MediaType.PODCAST) R.string.item_episodes_failed else R.string.item_failed
            SectionMessage(stringResource(failed), onRetry = onRetry, modifier = rowModifier(TRACKS_STATE_KEY).then(inFrame))
        }
        is Loadable.Ready -> {
            val empty = when (header.mediaType) {
                MediaType.ALBUM, MediaType.PLAYLIST -> R.string.item_no_tracks
                MediaType.PODCAST -> R.string.item_no_episodes
                else -> null
            }
            if (tracks.value.isEmpty() && empty != null) {
                item(key = TRACKS_STATE_KEY, contentType = "empty") { SectionMessage(stringResource(empty), modifier = inFrame) }
            }
            val numbered = header.mediaType == MediaType.ALBUM
            val discs = if (numbered) discStarts(tracks.value) else emptyMap()
            tracks.value.forEachIndexed { index, track ->
                discs[index]?.let { disc ->
                    item(key = "disc:$index", contentType = "disc") { DiscTitle(disc) }
                }
                item(key = trackKey(index), contentType = "track") {
                    TrackRow(
                        track = track,
                        artUrl = if (numbered) null else remember(baseUrl, track) { artworkUrl(baseUrl, track.art, ArtSize.S160) },
                        number = if (numbered) track.trackNumber.takeIf { it > 0 } ?: (index + 1) else null,
                        onClick = { onTrack(index, track) },
                        actions = actions.track,
                        modifier = rowModifier(trackKey(index)).then(inFrame).padding(horizontal = CasaSpace.control),
                        secondLine = when (header.mediaType) {
                            MediaType.ARTIST -> track.album?.name.orEmpty()
                            MediaType.PODCAST -> listenedLineOf(listenedOf(track, playing).value, new = stringResource(R.string.listened_new))
                            else -> track.artistNames.takeUnless { numbered && it == header.artistNames }.orEmpty()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(
    header: MediaItem,
    tracks: Loadable<List<MediaItem>>,
    playing: Playing,
    starting: Boolean,
    metaLine: String,
    artUrl: String?,
    cardArtUrl: String?,
    heroUrl: String?,
    heroPlace: ArtistHeroPlace,
    actions: ItemActions,
    playFocus: FocusRequester,
    artistModifier: Modifier,
    albumModifier: Modifier,
    buttonsModifier: Modifier,
) {
    val listened = listenedOf(header, playing)
    val resumes by remember(listened) { derivedStateOf { listened.value is Listened.Partly || listened.value is Listened.Playing } }
    val offer = rememberOffer(Unit, contentsShown(LocalEmptyItems.current.contentsOf(header), tracks))
    val playable = offer.plays
    val waiting = offer.contents == Contents.UNKNOWN && tracks !is Loadable.Failed
    /* What waits in the place of Play can go with focus on it, read before it does. The like that then gets the focus
       ignores a press meant for Play. */
    val hasLead = playable || waiting
    val buttonsFocused = remember { AtomicBoolean() }
    val leadHadFocus = remember(hasLead) { buttonsFocused.get() }
    val likeBlock = remember { PlayBlock() }
    LaunchedEffect(hasLead) {
        if (hasLead) return@LaunchedEffect
        likeBlock.start()
        if (leadHadFocus) playFocus.tryRequestFocus()
    }
    val toggleLike = { likeBlock.unlessBlocked(actions.toggleLike) }
    val buttons = @Composable {
        FlowRow(
            modifier = buttonsModifier.onFocusChanged { buttonsFocused.set(it.hasFocus) },
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.control),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            /* One pill, so the focus on it stays when Play takes over. */
            if (hasLead) {
                /* As tall as the row with the like in it, so nothing moves when that comes. */
                Box(modifier = if (waiting) Modifier.heightIn(min = iconButtonSize) else Modifier, contentAlignment = Alignment.CenterStart) {
                    CasaPill(
                        text = stringResource(
                            when {
                                waiting -> R.string.library_loading
                                starting -> R.string.playback_starting
                                header.mediaType == MediaType.AUDIOBOOK && resumes -> R.string.action_resume
                                else -> R.string.action_play
                            },
                        ),
                        onClick = { if (!waiting) actions.play() },
                        icon = AppIcons.Play.takeUnless { waiting || starting },
                        modifier = Modifier.focusRequester(playFocus),
                    )
                }
            }
            if (waiting) return@FlowRow
            val likeFocus = if (hasLead) Modifier else Modifier.focusRequester(playFocus)
            val offered = headerActions(header, playable, actions, standingOf(header))
            offered.inRow.forEach { CasaPill(text = stringResource(it.label), onClick = it.onClick, icon = it.icon) }
            LikeButton(header, toggleLike, likeFocus)
            if (offered.inMenu.isNotEmpty()) {
                MenuAnchor(menu = { close -> ActionMenu(offered.inMenu, close) }) { open ->
                    CasaIconButton(AppIcons.More, stringResource(R.string.action_more), open, iconButtonSize, iconButtonIconSize)
                }
            }
        }
    }
    if (header.mediaType == MediaType.ARTIST) return ArtistHero(header, metaLine, heroUrl, heroPlace, buttons)
    val artSize = LocalWindowLayout.current.itemArtSize
    ArtAndDetails(
        modifier = inFrame
            .padding(horizontal = CasaSpace.control)
            .padding(bottom = CasaSpace.medium)
            .focusGroup(),
    ) { detailsModifier ->
        /* Few genres have a picture. */
        if (header.mediaType != MediaType.GENRE || artUrl != null) {
            Artwork(
                url = artUrl,
                missing = header.placeholder,
                modifier = Modifier.size(artSize).pageCover(),
                shape = CasaTheme.shapes.art,
                smaller = cardArtUrl,
            )
        }
        Column(modifier = detailsModifier) {
            /* The line keeps its height without a word, so the title does not move when the full album brings one. */
            Text(
                text = itemKindOf(header)?.let { stringResource(it) }.orEmpty().uppercase(),
                style = CasaType.badge,
                color = CasaTheme.colors.textTertiary,
                modifier = Modifier.heightIn(min = with(LocalDensity.current) { CasaType.badge.lineHeight.toDp() }),
            )
            Spacer(modifier = Modifier.height(CasaSpace.small))
            FittedText(text = header.name, fits = HeroNameFits, color = CasaTheme.colors.text, explicit = header.isExplicit)
            /* As tall as the artist's name with its ring, so the title does not move when the line comes. */
            val lineHeight = with(LocalDensity.current) { CasaType.body.lineHeight.toDp() } + CasaSpace.focusRingWidth * 2
            Row(modifier = Modifier.padding(top = CasaSpace.small).heightIn(min = lineHeight), verticalAlignment = Alignment.CenterVertically) {
                val links = listOf(
                    Triple(header.byline, header.artistPage, artistModifier),
                    Triple(header.album?.name.orEmpty(), header.albumPage, albumModifier),
                ).filter { (name) -> name.isNotEmpty() }
                links.forEachIndexed { index, (name, page, modifier) ->
                    TextLink(
                        text = name,
                        style = CasaType.body,
                        onClick = page?.let { { actions.openPage(it) } },
                        modifier = modifier.offset(x = -TextLinkRoom).weight(1f, fill = false),
                    )
                    if (index < links.lastIndex || metaLine.isNotEmpty()) Box(modifier = Modifier.offset(x = -TextLinkRoom)) { LinkSeparator(CasaType.body) }
                }
                Text(
                    text = metaLine,
                    style = CasaType.body,
                    color = CasaTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (header.mediaType == MediaType.AUDIOBOOK) {
                val narrators = header.narrators.joinToString(", ").takeIf { it.isNotEmpty() }?.let { stringResource(R.string.item_read_by, it) }
                ListenedText(listened) { detailsLine(narrators, it) }
            }
            if (header.hasFormat) {
                val quality = qualityOf(header)
                /* Its room is kept, so the buttons do not move when a quality is found. */
                Box(modifier = Modifier.padding(top = CasaSpace.small).height(qualityBadgeHeight()), contentAlignment = Alignment.CenterStart) {
                    quality?.let { FittedQualityMark(it, style = CasaType.body, from = FormatLevel.SHORT) }
                }
            }
            Spacer(modifier = Modifier.height(CasaSpace.large))
            buttons()
        }
    }
}

internal class HeaderActions(val inRow: List<RowAction>, val inMenu: List<RowAction>)

/* Beside Play and the like a page has room for Shuffle; everything else is in its menu. */
internal fun headerActions(item: MediaItem, playable: Boolean, actions: ItemActions, standing: ItemStanding = ItemStanding()): HeaderActions {
    val offered = playActions(item, playable, actions.playNext, actions.addToQueue, actions.shuffle) +
        listOfNotNull(mixAction(actions.startMix).takeIf { playable && hasEndlessMix(item.mediaType) }) +
        standingActions(item, standing, actions.track)
    val (inRow, inMenu) = offered.partition { it.label == R.string.action_shuffle }
    return HeaderActions(inRow, inMenu)
}

/* The contents the page itself has read are an answer too. */
internal fun contentsShown(known: Contents, tracks: Loadable<List<MediaItem>>): Contents = when {
    known != Contents.UNKNOWN || tracks !is Loadable.Ready -> known
    tracks.value.isEmpty() -> Contents.NONE
    else -> Contents.SOME
}

@Composable
private fun ListenedText(listened: State<Listened?>, line: (String) -> String) =
    Text(text = line(listenedLineOf(listened.value)), style = CasaType.body, color = CasaTheme.colors.textSecondary)

@Composable
private fun LikeButton(item: MediaItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (!item.canBeLiked) return
    val mark = LocalLikes.current.markOf(item)
    CasaIconButton(
        icon = mark.icon,
        contentDescription = stringResource(mark.label),
        onClick = onClick,
        size = iconButtonSize,
        iconSize = iconButtonIconSize,
        modifier = modifier,
        tint = if (mark.liked) CasaTheme.colors.accent else null,
    )
}

@Composable
private fun ArtAndDetails(modifier: Modifier, content: @Composable (detailsModifier: Modifier) -> Unit) {
    val layout = LocalWindowLayout.current
    if (layout.compact) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CasaSpace.large)) { content(Modifier.fillMaxWidth()) }
    } else {
        Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(CasaSpace.large), verticalAlignment = Alignment.Bottom) { content(Modifier.weight(1f)) }
    }
}

@Composable
private fun SectionTitle(text: String, action: (@Composable () -> Unit)? = null) {
    BesideOrUnder(
        gap = CasaSpace.large,
        title = { Text(text = text, style = CasaType.rowTitle, color = CasaTheme.colors.text) },
        action = { action?.invoke() },
        modifier = inFrame.padding(start = CasaSpace.control, end = CasaSpace.control, top = CasaSpace.medium),
    )
}

@Composable
private fun DiscTitle(disc: Int) {
    Text(
        text = stringResource(R.string.item_disc, disc),
        style = CasaType.caption,
        color = CasaTheme.colors.textSecondary,
        modifier = inFrame.padding(start = CasaSpace.control + CasaSpace.small, top = CasaSpace.medium),
    )
}

@Composable
private fun SectionMessage(text: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Column(
        modifier = modifier.padding(horizontal = CasaSpace.control, vertical = CasaSpace.medium),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
    ) {
        Text(text = text, style = CasaType.body, color = CasaTheme.colors.textSecondary)
        onRetry?.let { CasaPill(text = stringResource(R.string.action_retry), onClick = it) }
    }
}

private val previewActions = ItemActions({}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, previewMediaActions)

private val previewAlbum = previewItem(MediaType.ALBUM, "Quiet Hours", "The Example Band", year = 1983)

@Composable
private fun ItemPreview(
    header: MediaItem,
    tracks: Loadable<List<MediaItem>>,
    releases: Loadable<List<ReleaseSection>> = Loadable.Ready(emptyList()),
    tracksKind: ArtistTracksKind? = null,
    guestOn: List<MediaItem> = emptyList(),
    similar: List<MediaItem> = emptyList(),
    trackRows: TrackRows = TrackRows(),
    genre: Loadable<List<GenreShelf>>? = null,
) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            ItemScreen(header = header, tracks = tracks, releases = releases, baseUrl = "", actions = previewActions, tracksKind = tracksKind, tracksSort = tracksKind?.sorts?.let { SortChoice(it, it.default) }, guestOn = guestOn, similar = similar, trackRows = trackRows, genre = genre)
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemAlbumPreview() = ItemPreview(previewAlbum, Loadable.Ready(previewTracks))

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemTrackPreview() = ItemPreview(
    previewItem(MediaType.TRACK, "Northern Lights", "The Example Band").copy(album = previewAlbum, duration = 212),
    Loadable.Ready(emptyList()),
    trackRows = TrackRows(similar = previewShelfItems.filter { it.mediaType == MediaType.TRACK }, albums = previewShelfItems.filter { it.mediaType == MediaType.ALBUM }),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemPlaylistPreview() =
    ItemPreview(previewItem(MediaType.PLAYLIST, "The Very Long Drive North Through the Night and Into the Morning"), Loadable.Ready(previewTracks))

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemArtistPreview() = ItemPreview(
    previewItem(MediaType.ARTIST, "The Example Band"),
    Loadable.Ready(previewTracks),
    Loadable.Ready(
        listOf(
            ReleaseSection(ReleaseKind.ALBUM, previewShelfItems.filter { it.mediaType == MediaType.ALBUM }),
            ReleaseSection(ReleaseKind.EP, listOf(previewItem(MediaType.ALBUM, "Short Weather", "The Example Band", year = 1985))),
            ReleaseSection(ReleaseKind.SINGLE, listOf(previewItem(MediaType.ALBUM, "One Bright Thing", "The Example Band", year = 1986))),
        ),
    ),
    ArtistTracksKind.POPULAR,
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemArtistShelvesPreview() = ItemPreview(
    previewItem(MediaType.ARTIST, "The Example Band"),
    Loadable.Ready(emptyList()),
    guestOn = previewShelfItems.filter { it.mediaType == MediaType.ALBUM },
    similar = listOf("The Lanterns", "Harbour Choir", "The Extraordinarily Patient Lighthouse Keepers of Wenmouth").map { previewItem(MediaType.ARTIST, it) },
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemGenrePreview() = ItemPreview(
    previewItem(MediaType.GENRE, "Harbour jazz"),
    Loadable.Ready(emptyList()),
    genre = Loadable.Ready(previewShelfItems.groupBy { it.mediaType }.map { (type, items) -> GenreShelf(type, items) }),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemAudiobookPreview() = ItemPreview(
    previewItem(MediaType.AUDIOBOOK, "The Lighthouse That Kept Its Own Hours").copy(
        authors = listOf("Petra Saltmarsh"),
        narrators = listOf("Osric Thimblewood"),
        duration = 34_200,
        resumePositionMs = 7_384_000,
        metadata = Metadata(
            description = "A keeper, a lamp and a clock that will not agree. ".repeat(8),
            chapters = listOf("The Lamp Room", "A Visitor by the Low Road", "").mapIndexed { i, name -> Chapter(i + 1, name, i * 2_850.0) },
        ),
    ),
    Loadable.Ready(emptyList()),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemPodcastPreview() = ItemPreview(
    previewItem(MediaType.PODCAST, "The Kettle Hour").copy(publisher = "Kettle Hour Productions"),
    Loadable.Ready(
        listOf("Whistle Notes" to null, "Live from the Harbour" to 3_905_000, "Limescale" to 0).map { (name, at) ->
            previewItem(MediaType.PODCAST_EPISODE, name).copy(duration = 5_640, resumePositionMs = at, fullyPlayed = at == 0)
        },
    ),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemLoadingPreview() = ItemPreview(previewItem(MediaType.ARTIST, "The Example Band"), Loadable.Loading, Loadable.Loading)

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemFailedPreview() = ItemPreview(previewAlbum, Loadable.Failed)
