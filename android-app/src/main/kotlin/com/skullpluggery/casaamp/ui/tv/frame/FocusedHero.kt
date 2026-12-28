package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.HERO_CONTENT_TOP
import com.skullpluggery.casaamp.theme.HERO_HEIGHT
import com.skullpluggery.casaamp.theme.HERO_WIDTH
import com.skullpluggery.casaamp.theme.HeroArt
import com.skullpluggery.casaamp.theme.QualityBadgeHeight
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.ui.common.FittedText
import com.skullpluggery.casaamp.ui.common.Hero
import com.skullpluggery.casaamp.ui.common.HeroDetails
import com.skullpluggery.casaamp.ui.common.FittedQualityMark
import com.skullpluggery.casaamp.ui.common.FormatLevel
import com.skullpluggery.casaamp.ui.common.HeroNameFits
import com.skullpluggery.casaamp.ui.common.LocalFocusReporter
import com.skullpluggery.casaamp.ui.common.LocalPlayingItem
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

/* The hero on screen, for the screens that show its name. */
val LocalHero = staticCompositionLocalOf<() -> Hero?> { { null } }

/* The focused item's artwork at the top right of Home and Library, behind the bar and the content. It sits
   above the backdrop, below everything else: one image draw. Kept composed on other screens, undrawn, so
   coming back shows it at once. */
@Composable
fun FocusedHeroImage(target: Hero?, shown: Hero?, visible: Boolean, onLoaded: (url: String) -> Unit, onFailed: (url: String) -> Unit) {
    val layout = LocalWindowLayout.current
    val artBottom = layout.heroBottom ?: return
    Box(modifier = Modifier.fillMaxSize().drawWithContent { if (visible) drawContent() }) {
        HeroArt(
            targetUrl = target?.largeArt,
            shownUrl = shown?.largeArt,
            onLoaded = onLoaded,
            onFailed = onFailed,
            modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(HERO_WIDTH).height(artBottom * (HERO_HEIGHT / HERO_CONTENT_TOP)),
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
    MediaType.GENRE -> R.string.item_kind_genre
    MediaType.AUDIOBOOK -> R.string.item_kind_audiobook
    MediaType.PODCAST -> R.string.item_kind_podcast
    MediaType.PODCAST_EPISODE -> R.string.item_kind_episode
    MediaType.FOLDER, MediaType.UNKNOWN, null -> null
}

@Composable
private fun detailsLine(details: HeroDetails): String =
    (listOfNotNull(kindOf(details.kind)?.let { stringResource(it) }) + details.parts).joinToString(DETAIL_SEPARATOR)

/* The hero's name and details, at the top left where the hero's image has faded out completely, so the text
   sits on the backdrop alone and keeps the backdrop's contrast. `height` is the block's whole height; the text
   sits at its bottom. Under the details, the item's quality and source when it carries them; their row is kept
   either way, so the name stays put from one hero to the next. */
@Composable
fun HeroText(hero: Hero?, height: Dp, modifier: Modifier = Modifier) {
    val layout = LocalWindowLayout.current
    if (layout.heroBottom == null) return
    Column(
        modifier = modifier
            .height(height)
            .padding(start = CasaSpace.control, end = CasaSpace.control, bottom = CasaSpace.medium)
            .widthIn(max = layout.width * (1 - HERO_WIDTH) - layout.edges.start),
        verticalArrangement = Arrangement.Bottom,
    ) {
        if (hero == null) return@Column
        FittedText(text = hero.name, fits = HeroNameFits, color = CasaTheme.colors.text)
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

/* How tall the hero's text block is on a screen whose content starts `top` below the screen's top: it ends where
   Home's first shelf and Library's tabs begin, where the hero has faded out. It gives up the height of a `line` that
   stands between the tabs and their list, so the list begins where it does without one. */
@Composable
fun heroTextHeight(top: Dp, line: Dp = 0.dp): Dp = heroTextHeight(LocalWindowLayout.current.heroBottom, top, line)

internal fun heroTextHeight(heroBottom: Dp?, top: Dp, line: Dp = 0.dp): Dp =
    heroBottom?.let { (it - top - line).coerceAtLeast(CasaSpace.large) } ?: ScrollRoom

/* By touch no card has focus to follow. While nothing plays, whose artwork would show, the first item stands for the
   screen. */
@Composable
fun HeroByTouch(first: MediaItem?) {
    val reporter = LocalFocusReporter.current ?: return
    val item = first.takeIf { byTouch() && LocalPlayingItem.current == null } ?: return
    DisposableEffect(reporter, item) {
        val owner = Any()
        reporter.focused(item, owner)
        onDispose { reporter.unfocused(owner) }
    }
}

private val previewHero = Hero(
    name = "Quiet Hours",
    details = HeroDetails(MediaType.ALBUM, listOf("The Example Band", "1984")),
    largeArt = "preview",
    smallArt = "preview",
)

@Composable
private fun HeroPreview(hero: Hero?) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
                ThemedBackdrop()
                FocusedHeroImage(target = hero, shown = hero, visible = true, onLoaded = {}, onFailed = {})
                HeroText(hero = hero, height = previewTextHeight(), modifier = Modifier.padding(start = CasaSpace.edgeHorizontal))
            }
        }
    }
}

@Composable
private fun previewTextHeight(): Dp = heroTextHeight(Dp(0f))

@Preview(device = "id:tv_1080p")
@Composable
private fun HeroAlbumPreview() = HeroPreview(previewHero)

@Preview(device = "id:tv_1080p")
@Composable
private fun HeroLongNamePreview() =
    HeroPreview(previewHero.copy(name = "The Extraordinarily Patient Lighthouse Keepers of Wenmouth", details = HeroDetails(MediaType.ARTIST, emptyList())))

@Preview(device = "id:tv_1080p")
@Composable
private fun HeroNoArtworkPreview() = HeroPreview(previewHero.copy(largeArt = null, smallArt = null))
