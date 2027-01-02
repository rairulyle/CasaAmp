package com.skullpluggery.casaamp.ui.tv.item

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.image.heroArt
import com.skullpluggery.casaamp.core.image.placeholder
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.HeroLook
import com.skullpluggery.casaamp.theme.HeroPictures
import com.skullpluggery.casaamp.theme.heroLook
import com.skullpluggery.casaamp.theme.icon
import com.skullpluggery.casaamp.theme.pictureAtHand
import com.skullpluggery.casaamp.theme.pictureFor
import com.skullpluggery.casaamp.theme.preloadArtwork
import com.skullpluggery.casaamp.theme.preloadHeroPicture
import com.skullpluggery.casaamp.theme.softPicture
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.FittedText
import com.skullpluggery.casaamp.ui.common.HeroNameFits
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.TextFit
import com.skullpluggery.casaamp.ui.common.overFlight
import com.skullpluggery.casaamp.ui.common.pageInFront
import com.skullpluggery.casaamp.ui.common.rememberPageHero
import com.skullpluggery.casaamp.ui.tv.frame.HeroBackground
import com.skullpluggery.casaamp.ui.tv.frame.HeroColumn
import com.skullpluggery.casaamp.ui.tv.frame.HeroLine
import com.skullpluggery.casaamp.ui.tv.frame.HeroPlace
import com.skullpluggery.casaamp.ui.tv.frame.LocalFrame
import com.skullpluggery.casaamp.ui.tv.frame.PlayedLineHeight
import com.skullpluggery.casaamp.ui.tv.frame.controlsHeight
import com.skullpluggery.casaamp.ui.tv.frame.fadingUnderTitle
import com.skullpluggery.casaamp.ui.tv.frame.heroTitleStyle
import com.skullpluggery.casaamp.ui.tv.frame.rememberHeroText
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

private val missingIconSize = 96.dp

/* Unlike Home, whose title stands on the picture, the page shows the artist whole. */
private const val SHADED_TOP = false

/* Home has the played part of the track there. */
private val underWords = CasaSpace.small / 2 + PlayedLineHeight

/* The pictures of an artist's page: `card` is the one its card shows, `own` the same as large as the hero and `hero` what the hero is to show. */
internal class ArtistPictures(val card: String?, val own: String?, val hero: String?)

@Stable
internal class ArtistHeroPlace(list: LazyListState) : HeroPlace(list) {
    var words by mutableStateOf(IntSize.Zero)
    var failed by mutableStateOf<String?>(null)
    override val position get() = 0f
    override val wordsSize get() = words
}

/* The picture an item's page shows and has its colors from. The server's lists tell of an artist's own picture alone, so a wide one is
   first known once the artist has been read: it takes the other's place when the page has landed, and its colors are at hand by then,
   for both to change in one go. One that is known as the page opens is there from the start. */
@Composable
internal fun rememberPageArt(header: MediaItem, baseUrl: String): MediaImage? {
    val context = LocalContext.current
    val layout = LocalWindowLayout.current
    val best = header.heroArt(layout.homeHeroAspect)
    val url = artworkUrl(baseUrl, best, ArtSize.S1024)
    val own = artworkUrl(baseUrl, header.art, ArtSize.S1024)
    val colors = artworkUrl(baseUrl, best, ArtSize.S80)
    val box = heroBox()
    val known = remember { url }
    var ready by remember { mutableStateOf(url) }
    val pages = LocalNavAnimatedContentScope.current.transition
    LaunchedEffect(url, own, box) {
        if (url == null || url == own) return@LaunchedEffect
        if (url != known) own?.let { preloadHeroPicture(context, it, box, SHADED_TOP) }
        if (!preloadHeroPicture(context, url, box, SHADED_TOP)) {
            ready = null
            return@LaunchedEffect
        }
        if (url == known) return@LaunchedEffect
        colors?.let { preloadArtwork(context, it) }
        snapshotFlow { pages.currentState == pages.targetState }.first { it }
        ready = url
    }
    return if (url == own || own == null || url == ready) best else header.art
}

@Composable
private fun heroBox(): IntSize {
    val layout = LocalWindowLayout.current
    return with(LocalDensity.current) { IntSize(layout.width.roundToPx(), layout.homeHeroHeight.roundToPx()) }
}

/* The card's picture flies here and back. It stays until the hero's own is ready behind it, and then fades off that. */
@Composable
internal fun ArtistHeroBackground(pictures: ArtistPictures, place: ArtistHeroPlace) {
    val context = LocalContext.current
    val layout = LocalWindowLayout.current
    val barHeight = LocalFrame.current.barHeight
    val text = rememberHeroText(place)
    val card = remember(pictures.card) { pictureAtHand(context, pictures.card) }
    val box = heroBox()
    val heroPictures = remember { HeroPictures() }
    val sharp by produceState<ImageBitmap?>(null, pictures.own, box) { value = pictures.own?.let { pictureFor(context, it, box) } }
    val soft by produceState<ImageBitmap?>(null, card, box) { value = card?.let { softPicture(it, box.width.toFloat() / box.height) } }
    var loaded by remember { mutableStateOf<String?>(null) }
    var flew by remember { mutableStateOf(false) }
    var landed by remember { mutableStateOf(false) }
    val shown by rememberUpdatedState(pictures)
    val look = remember(text, layout) {
        HeroLook(
            barHasBacking = !layout.sectionsBelow,
            shadedTop = SHADED_TOP,
            textTop = { text.top / text.height },
            textEnd = text.end,
            sharp = { sharp },
            soft = { soft },
            instead = { heroPictures.takeIf { shown.hero != shown.own } },
        )
    }
    val flight = rememberPageHero(look, box.width)
    LaunchedEffect(flight) {
        snapshotFlow { flight?.inFlight == true }.first { it }
        flew = true
        snapshotFlow { flight?.inFlight == false && (loaded == shown.hero || place.failed == shown.hero) }.first { it }
        landed = true
    }
    val statusBar = WindowInsets.statusBars.getTop(LocalDensity.current)
    val inFront = pageInFront()
    var top by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val staying by animateFloatAsState(if (landed) 0f else 1f, CasaMotion.pictureOnlyFades, label = "artistPicture")
    HeroBackground(
        listOf(pictures.hero),
        settled = 0,
        place,
        target = pictures.hero,
        onLoaded = {
            loaded = it
            place.failed = null
        },
        onFailed = { place.failed = it },
        covered = { flight?.inFlight == true || flew && !landed && pictures.hero == pictures.own },
        hidden = { flight?.inFlight == true },
        shown = heroPictures,
        shadedTop = SHADED_TOP,
        there = { if (flight?.inFlight == true) top < statusBar / 2 else inFront() },
        card = card,
    )
    if (flight != null && !place.gone) {
        Spacer(
            Modifier
                .layout { measurable, _ ->
                    val height = if (place.height == 0) box.height else text.height.roundToInt()
                    val placeable = measurable.measure(Constraints.fixed(box.width, height))
                    layout(0, 0) { placeable.place(-layout.edges.start.roundToPx(), -barHeight.roundToPx() - place.scrolled) }
                }
                .then(flight.modifier)
                .onGloballyPositioned { top = it.positionInRoot().y }
                .graphicsLayer { alpha = if (flight.inFlight) 1f else staying }
                .heroLook(card, look) { width -> flight.strengthAt(width) ?: 1f.takeIf { flew && staying > 0f } },
        )
    }
}

/* The artist's words as Home's hero has them, at the same height, with the page's `buttons` under them. */
@Composable
internal fun ArtistHero(header: MediaItem, metaLine: String, artUrl: String?, place: ArtistHeroPlace, buttons: @Composable () -> Unit) {
    val layout = LocalWindowLayout.current
    val above = LocalFrame.current.barHeight + ScrollRoom
    val title = layout.heroTitleStyle
    Box(modifier = Modifier.fillMaxWidth().onSizeChanged { place.height = it.height }.fadingUnderTitle(place).focusGroup()) {
        Column(modifier = Modifier.overFlight()) {
            Box(modifier = Modifier.fillMaxWidth().heightIn(min = (layout.homeHeroItemHeight(above) - controlsHeight).coerceAtLeast(0.dp)), contentAlignment = Alignment.BottomStart) {
                if (artUrl == null || place.failed == artUrl) {
                    val words = with(LocalDensity.current) { place.words.height.toDp() }
                    Box(modifier = Modifier.matchParentSize().padding(bottom = if (layout.compact) words else 0.dp, start = if (layout.compact) 0.dp else layout.width / 2), contentAlignment = Alignment.Center) {
                        CasaIcon(icon = header.placeholder.icon, contentDescription = null, tint = CasaTheme.colors.textTertiary, modifier = Modifier.size(missingIconSize))
                    }
                }
                HeroColumn(onSize = { place.words = it }) {
                    HeroLine(stringResource(R.string.item_kind_artist))
                    FittedText(text = header.name, fits = listOf(TextFit(title, lines = 2), HeroNameFits.last()), color = CasaTheme.colors.text, explicit = header.isExplicit)
                    HeroLine(metaLine)
                    Spacer(Modifier.height(underWords))
                }
            }
            Column(modifier = Modifier.onSizeChanged { place.controls = it.height }.padding(top = CasaSpace.large - underWords, start = CasaSpace.control, end = CasaSpace.control + layout.edges.end)) { buttons() }
        }
    }
}
