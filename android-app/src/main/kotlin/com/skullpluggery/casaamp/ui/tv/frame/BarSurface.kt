package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.theme.ArtworkColors
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.barSurface

/* The measures the files of the bars share. They stand in this one, which reads none of the others': two files whose values
   read each other's would find them still zero. */
internal val BarHeight = 64.dp
internal val barInset = CasaSpace.small
val BarItemHeight = 56.dp
internal val besideBar = CasaSpace.medium

/* Between the bar and the content under it: room for a focused item's ring and growth. */
val BarGap = CasaSpace.small

/* The colors of the bars: the music's on every page, the app's own without music. */
@Composable
internal fun BarColors(track: NowPlaying?, content: @Composable () -> Unit) = ArtworkColors(track?.artUrl(ArtSize.S80), content)

/* The one thing a bar stands on, whichever bar it is: nothing on it has a backing of its own. */
@Composable
internal fun Modifier.barSurface(): Modifier = background(CasaTheme.colors.barSurface, CircleShape)
