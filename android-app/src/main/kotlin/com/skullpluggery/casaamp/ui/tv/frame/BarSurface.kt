package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceColors
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.theme.ArtworkColors
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.barOutline
import com.skullpluggery.casaamp.theme.barSurface
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

/* The measures the files of the bars share. They stand in this one, which reads none of the others': two files whose values
   read each other's would find them still zero. */
internal val BarHeight = 64.dp
val BarItemHeight = 56.dp
internal val besideBar = CasaSpace.medium

/* Between the bar and the content under it: room for a focused item's ring and growth. */
val BarGap = CasaSpace.small

/* The colors of the bars: the music's on every page, the app's own without music. `asPage` is for what stands in a row with
   parts of the page, and has its colors. */
@Composable
internal fun BarColors(track: NowPlaying?, asPage: Boolean = false, content: @Composable () -> Unit) = ArtworkColors(track?.artUrl(ArtSize.S80), asPage, content)

/* The one thing a bar stands on, whichever bar it is: nothing on it has a backing of its own. */
@Composable
internal fun Modifier.barSurface(): Modifier = background(CasaTheme.colors.barSurface, CasaTheme.shapes.bar).barOutline()

@Composable
private fun Modifier.barOutline(): Modifier = CasaTheme.colors.barOutline?.let { border(CasaSpace.hairline, it, CasaTheme.shapes.bar) } ?: this

/* What the speaker and the account stand on: the same as the bar beside them, or `asPage` the same as the Back button of the page
   they share a row with. */
@Composable
internal fun besideBarColors(asPage: Boolean): ClickableSurfaceColors = if (asPage) CasaFocus.colors() else CasaFocus.overArt(CasaTheme.colors.barSurface)

@Composable
internal fun besideBarEdge(shape: Shape, asPage: Boolean): Border = if (asPage) Border.None else barEdge(shape)

@Composable
private fun barEdge(shape: Shape): Border = CasaTheme.colors.barOutline?.let { Border(BorderStroke(CasaSpace.hairline, it), shape = shape) } ?: Border.None
