package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.HERO_COLLAPSED_CONTENT_TOP
import com.skullpluggery.casaamp.theme.HERO_COLLAPSED_LEFT
import com.skullpluggery.casaamp.theme.HERO_CONTENT_TOP
import com.skullpluggery.casaamp.theme.HERO_HEIGHT
import com.skullpluggery.casaamp.theme.HERO_WIDTH
import com.skullpluggery.casaamp.theme.HeroArt
import com.skullpluggery.casaamp.theme.QualityBadgeHeight
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.ui.common.Hero
import com.skullpluggery.casaamp.ui.common.HeroDetails
import com.skullpluggery.casaamp.ui.common.drawnWithAlpha
import com.skullpluggery.casaamp.ui.common.FittedQualityMark
import com.skullpluggery.casaamp.ui.common.FormatLevel
import com.skullpluggery.casaamp.ui.common.LocalContentScroll
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

/* The hero on screen, for the screens that show its name. */
val LocalHero = staticCompositionLocalOf<() -> Hero?> { { null } }

/* The focused item's artwork at the top right of Home and Library, behind the bar and the content. It sits
   above the backdrop, below everything else: one image draw. It collapses toward the top right as the screen's
   first row scrolls away, so no row ever sits on it; reading the collapse only when drawing redraws it without
   recomposing. Kept composed on other screens, undrawn, so coming back shows it at once. */
@Composable
fun FocusedHeroImage(target: Hero?, shown: Hero?, visible: Boolean, onLoaded: (url: String) -> Unit) {
    val frame = LocalFrame.current
    Box(
        modifier = Modifier.fillMaxSize().drawnWithAlpha { if (visible) 1f else 0f },
    ) {
        HeroArt(
            targetUrl = target?.largeArt,
            shownUrl = shown?.largeArt,
            onLoaded = onLoaded,
            modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(HERO_WIDTH).fillMaxHeight(HERO_HEIGHT),
            collapsed = { frame.contentScroll?.heroCollapsed ?: 0f },
        )
    }
}

@StringRes
private fun kindOf(type: MediaType?): Int? = when (type) {
    MediaType.ALBUM -> R.string.item_kind_album
    MediaType.ARTIST -> R.string.item_kind_artist
    MediaType.PLAYLIST -> R.string.item_kind_playlist
    MediaType.TRACK -> R.string.item_kind_track
    MediaType.RADIO -> R.string.card_radio
    MediaType.FOLDER, MediaType.UNKNOWN, null -> null
}

private const val DETAILS_SEPARATOR = " · "

@Composable
private fun detailsLine(details: HeroDetails): String =
    (listOfNotNull(kindOf(details.kind)?.let { stringResource(it) }) + details.parts).joinToString(DETAILS_SEPARATOR)

/* The hero's name and details, at the top left where the hero's image has faded out completely, so the text
   sits on the backdrop alone and keeps the backdrop's contrast. `height` is the block's whole height; the text
   sits at its bottom. Under the details, the item's quality and source when it carries them; their row is kept
   either way, so the name stays put from one hero to the next. */
@Composable
fun HeroText(hero: Hero?, height: Dp, modifier: Modifier = Modifier, nameLines: Int = 2) {
    Column(
        modifier = modifier
            .height(height)
            .padding(start = CasaSpace.control, end = CasaSpace.control, bottom = CasaSpace.medium)
            .widthIn(max = screenWidth() * (1 - HERO_WIDTH) - CasaSpace.edgeHorizontal),
        verticalArrangement = Arrangement.Bottom,
    ) {
        if (hero == null) return@Column
        Text(text = hero.name, style = CasaType.hero, color = CasaTheme.colors.text, maxLines = nameLines, overflow = TextOverflow.Ellipsis)
        val line = detailsLine(hero.details)
        if (line.isNotEmpty()) {
            Text(
                text = line,
                style = CasaType.body,
                color = CasaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = CasaSpace.small),
            )
        }
        Box(modifier = Modifier.padding(top = CasaSpace.small).height(QualityBadgeHeight), contentAlignment = Alignment.CenterStart) {
            hero.quality?.let { FittedQualityMark(it, style = CasaType.body, from = FormatLevel.SHORT) }
        }
    }
}

/* The hero's text on a screen whose list scrolls: HeroText while the list is at its top, leaving upward with the
   first row, then the compact text in its place under the bar. The two never show together. `scrolled` is how far
   the list has moved, in pixels. `singleLine` is Library's compact text: name and details on one line, to leave room
   for the tabs, and without the kind, which the selected tab says. */
@Composable
fun CollapsingHeroText(hero: Hero?, heights: HeroHeights, scrolled: () -> Float, nameLines: Int, singleLine: Boolean) {
    val scroll = LocalContentScroll.current
    HeroText(
        hero = hero,
        height = heights.expanded,
        nameLines = nameLines,
        modifier = Modifier.clipToBounds().graphicsLayer {
            translationY = -scrolled()
            alpha = expandedTextAlpha(scroll?.target?.leadShown ?: 1f, scroll?.heroCollapsed ?: 0f)
            compositingStrategy = CompositingStrategy.ModulateAlpha
        },
    )
    if (hero != null) CompactHeroText(hero, singleLine, Modifier.drawnWithAlpha { compactTextAlpha(scroll?.heroCollapsed ?: 0f) })
}

internal fun expandedTextAlpha(leadShown: Float, collapsed: Float): Float = leadShown * (1 - 2 * collapsed).coerceAtLeast(0f)

internal fun compactTextAlpha(collapsed: Float): Float = (2 * collapsed - 1).coerceAtLeast(0f)

/* It ends where the collapsed artwork begins. */
@Composable
private fun CompactHeroText(hero: Hero, singleLine: Boolean, modifier: Modifier) {
    val width = screenWidth() * HERO_COLLAPSED_LEFT - CasaSpace.edgeHorizontal - CasaSpace.control
    val block = modifier.padding(horizontal = CasaSpace.control).widthIn(max = width - CasaSpace.control)
    if (singleLine) {
        val details = hero.details.parts.joinToString(DETAILS_SEPARATOR)
        val nameWidth = if (details.isEmpty() && hero.quality == null) width else width / 2
        Row(modifier = block, horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
            CompactName(hero.name, CasaType.rowTitle, Modifier.alignByBaseline().widthIn(max = nameWidth))
            CompactDetails(hero, details, Modifier.weight(1f, fill = false).alignByBaseline(), FormatLevel.NONE, Modifier.align(Alignment.CenterVertically))
        }
    } else {
        Column(modifier = block) {
            CompactName(hero.name, CasaType.screenTitle)
            Row(modifier = Modifier.height(QualityBadgeHeight), horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium), verticalAlignment = Alignment.CenterVertically) {
                CompactDetails(hero, detailsLine(hero.details), Modifier.weight(1f, fill = false), FormatLevel.SHORT)
            }
        }
    }
}

@Composable
private fun CompactName(name: String, style: TextStyle, modifier: Modifier = Modifier) {
    Text(text = name, style = style, color = CasaTheme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
private fun CompactDetails(hero: Hero, line: String, modifier: Modifier, format: FormatLevel, markModifier: Modifier = Modifier) {
    if (line.isNotEmpty()) {
        Text(text = line, style = CasaType.body, color = CasaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
    }
    hero.quality?.let {
        // Without a badge the bit rate is the whole mark, so it stays.
        Box(modifier = markModifier) { FittedQualityMark(it, style = CasaType.body, from = if (it.tier == null) FormatLevel.SHORT else format) }
    }
}

@Composable
private fun screenWidth(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

/* The hero's text block on a screen whose content starts under the bar, in its two states: expanded it ends where
   Home's first shelf and Library's tabs begin, compact where their rows begin once scrolled. In both the artwork has
   faded out by its end. */
data class HeroHeights(val expanded: Dp, val compact: Dp)

/* The compact text and Library's tabs need this much, however tall the bar is (it grows while reconnecting). */
private val compactMinimum = 66.dp

internal fun heroHeights(screenHeight: Dp, barHeight: Dp): HeroHeights {
    val compact = (screenHeight * HERO_COLLAPSED_CONTENT_TOP - barHeight).coerceAtLeast(compactMinimum)
    return HeroHeights(expanded = (screenHeight * HERO_CONTENT_TOP - barHeight).coerceAtLeast(compact + ScrollRoom), compact = compact)
}

@Composable
fun heroHeights(): HeroHeights =
    heroHeights(with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }, LocalFrame.current.barHeight)

private val previewHero = Hero(
    name = "Quiet Hours",
    details = HeroDetails(MediaType.ALBUM, listOf("The Example Band", "1984")),
    largeArt = "preview",
    smallArt = "preview",
)

@Composable
private fun HeroPreview(spec: ThemeSpec, hero: Hero?) {
    CasaThemePreview(spec) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
                ThemedBackdrop(browsing = true)
                FocusedHeroImage(target = hero, shown = hero, visible = true, onLoaded = {})
                HeroText(hero = hero, height = heroHeights().expanded, modifier = Modifier.padding(start = CasaSpace.edgeHorizontal))
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun HeroAlbumVinylPreview() = HeroPreview(Themes.vinyl, previewHero)

@Preview(device = "id:tv_1080p")
@Composable
private fun HeroArtistDynamicPreview() =
    HeroPreview(Themes.dynamic, previewHero.copy(name = "The Extraordinarily Patient Lighthouse Keepers of Wenmouth", details = HeroDetails(MediaType.ARTIST, emptyList())))

@Preview(device = "id:tv_1080p")
@Composable
private fun HeroNoArtworkPreview() = HeroPreview(Themes.vinyl, null)
