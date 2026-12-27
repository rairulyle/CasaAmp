package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.theme.ThemeSpec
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
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

/* The hero on screen, for the screens that show its name. */
val LocalHero = staticCompositionLocalOf<() -> Hero?> { { null } }

/* The focused item's artwork at the top right of Home and Library, behind the bar and the content. It sits
   above the backdrop, below everything else: one image draw. Kept composed on other screens, undrawn, so
   coming back shows it at once. */
@Composable
fun FocusedHeroImage(target: Hero?, shown: Hero?, visible: Boolean, onLoaded: (url: String) -> Unit, onFailed: (url: String) -> Unit) {
    Box(modifier = Modifier.fillMaxSize().drawWithContent { if (visible) drawContent() }) {
        HeroArt(
            targetUrl = target?.largeArt,
            shownUrl = shown?.largeArt,
            onLoaded = onLoaded,
            onFailed = onFailed,
            modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(HERO_WIDTH).fillMaxHeight(HERO_HEIGHT),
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

@Composable
private fun detailsLine(details: HeroDetails): String =
    (listOfNotNull(kindOf(details.kind)?.let { stringResource(it) }) + details.parts).joinToString(DETAIL_SEPARATOR)

/* The hero's name and details, at the top left where the hero's image has faded out completely, so the text
   sits on the backdrop alone and keeps the backdrop's contrast. `height` is the block's whole height; the text
   sits at its bottom. Under the details, the item's quality and source when it carries them; their row is kept
   either way, so the name stays put from one hero to the next. */
@Composable
fun HeroText(hero: Hero?, height: Dp, modifier: Modifier = Modifier) {
    val screenWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    Column(
        modifier = modifier
            .height(height)
            .padding(start = CasaSpace.control, end = CasaSpace.control, bottom = CasaSpace.medium)
            .widthIn(max = screenWidth * (1 - HERO_WIDTH) - CasaSpace.edgeHorizontal),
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
   Home's first shelf and Library's tabs begin, where the hero has faded out. */
@Composable
fun heroTextHeight(top: Dp): Dp {
    val screenHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return (screenHeight * HERO_CONTENT_TOP - top).coerceAtLeast(CasaSpace.large)
}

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
private fun HeroAlbumVinylPreview() = HeroPreview(Themes.vinyl, previewHero)

@Preview(device = "id:tv_1080p")
@Composable
private fun HeroArtistDynamicPreview() =
    HeroPreview(Themes.dynamic, previewHero.copy(name = "The Extraordinarily Patient Lighthouse Keepers of Wenmouth", details = HeroDetails(MediaType.ARTIST, emptyList())))

@Preview(device = "id:tv_1080p")
@Composable
private fun HeroNoArtworkPreview() = HeroPreview(Themes.vinyl, previewHero.copy(largeArt = null, smallArt = null))
