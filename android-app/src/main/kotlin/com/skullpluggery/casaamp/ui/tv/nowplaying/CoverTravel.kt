package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.toSize
import com.skullpluggery.casaamp.core.image.Placeholder
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CoverLook
import com.skullpluggery.casaamp.theme.CoverPictures
import com.skullpluggery.casaamp.theme.TravelingCover
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.Scrubbed
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.rememberScrubbed
import com.skullpluggery.casaamp.ui.common.scrubbedBounds
import com.skullpluggery.casaamp.ui.tv.frame.CoverLanding
import com.skullpluggery.casaamp.ui.tv.frame.LocalPlayerGrowth
import com.skullpluggery.casaamp.ui.tv.frame.PlayerGrowth
import com.skullpluggery.casaamp.ui.tv.frame.TravelingPlayerCover
import kotlin.math.roundToInt

/* Whether the cover is on its way to one of its places in now playing, or from one: they are all empty then. */
@Stable
internal class CoverTravel(private val growth: PlayerGrowth?, val lyrics: Scrubbed?) {
    val pictures: CoverPictures? get() = growth?.pictures
    val travels: Boolean get() = growth?.moving == true || lyrics?.moving == true
}

internal val LocalCoverTravel = staticCompositionLocalOf { CoverTravel(growth = null, lyrics = null) }

/* Where now playing has its cover: from edge to edge at its place, or as the record's label. Null where it has none. */
internal fun artLanding(look: NowPlayingLook, layout: WindowLayout, deck: VinylDeck, rest: Float, window: Size, turned: () -> Float, density: Density): CoverLanding? = when (look) {
    NowPlayingLook.COVER -> coverPlace(layout)?.let { CoverLanding(Rect(Offset.Zero, Size(window.width * it.width, window.height * it.height)), CoverLook.stage(it)) }
    NowPlayingLook.VINYL -> CoverLanding(deck.turntable(rest, density).label, CoverLook.label(turned))
}?.takeUnless { it.place.isEmpty }

private val pageLook = CoverLook(corner = { headerCoverCorner.toPx() })

/* Now playing and its lyrics' page, and over them the cover, which is one: between the compact player and the player, and
   between the player and the page. Its places are here and not in the player, which is not laid out under the open page. */
@Composable
internal fun WithTravelingCover(stage: LyricsStage, look: NowPlayingLook, layout: WindowLayout, deck: VinylDeck, url: String?, missing: Placeholder, content: @Composable () -> Unit) {
    val growth = LocalPlayerGrowth.current.takeUnless { LocalStillPlayer.current }
    val lyrics = rememberScrubbed(stage::setsOut) { stage.progress }
    val travel = remember(growth, lyrics) { CoverTravel(growth, lyrics) }
    var window by remember { mutableStateOf(Size.Zero) }
    /* Of its own: in the one around the pages, whatever is shared there would be drawn over this while the lyrics move. */
    SharedTransitionLayout(modifier = Modifier.fillMaxSize().onSizeChanged { window = it.toSize() }) {
        val shared = this
        CompositionLocalProvider(LocalCoverTravel provides travel, content = content)
        val density = LocalDensity.current
        val turned = remember(stage) { { stage.turned.floatValue } }
        val controls = LocalPlayerControls.current
        val landing by remember(look, layout, deck, density, controls, stage) {
            derivedStateOf { if (stage.art?.first == look) artLanding(look, layout, deck, controls?.rests ?: 0f, window, turned, density) else null }
        }
        val art = landing
        val page = stage.cover?.takeIf { stage.shown }?.let { CoverLanding(it, pageLook) }
        if (growth != null) {
            val lands = if (stage.open) page ?: art else art
            SideEffect { growth.landing = lands }
            if (lands != null && growth.involves(player = true)) Box(modifier = with(growth) { Modifier.at(lands.place).cover(player = true) }) { if (growth.moving) TravelingPlayerCover(growth) }
            if (art != null && url != null && lyrics.involves(there = false)) Box(modifier = Modifier.at(art.place).lyricsCover(shared, lyrics, page = false)) { if (lyrics.moving) TravelingCover(growth.pictures, art.look, pageLook, far = lyrics::far) }
        }
        if (page != null) {
            val atRest = Modifier.at(page.place).graphicsLayer { alpha = if (travel.travels || lyrics.far < 1f) 0f else 1f }
            if (growth != null) TravelingCover(growth.pictures, pageLook, modifier = atRest) else Artwork(url = url, missing = missing, modifier = atRest, shape = RoundedCornerShape(headerCoverCorner))
            if (growth != null && lyrics.involves(there = true)) Box(modifier = Modifier.at(page.place).lyricsCover(shared, lyrics, page = true)) { if (lyrics.moving) TravelingCover(growth.pictures, art?.look ?: pageLook, pageLook, far = lyrics::far) }
        }
    }
}

private const val LYRICS_COVER = "lyricsCover"

@Composable
private fun Modifier.lyricsCover(shared: SharedTransitionScope, lyrics: Scrubbed, page: Boolean): Modifier =
    with(shared) { sharedElement(rememberSharedContentState(LYRICS_COVER), lyrics.side(there = page), boundsTransform = scrubbedBounds, zIndexInOverlay = 2f) }

private fun Modifier.at(place: Rect) = layout { measurable, _ ->
    val cover = measurable.measure(Constraints.fixed(place.width.roundToInt(), place.height.roundToInt()))
    layout(cover.width, cover.height) { cover.place(place.left.roundToInt(), place.top.roundToInt()) }
}
