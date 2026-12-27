package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.playback.PlayingFrom
import com.skullpluggery.casaamp.theme.CasaType

@Composable
fun PlayingFromLine(from: PlayingFrom, onOpenPage: (MediaItem) -> Unit, modifier: Modifier = Modifier, focusable: Boolean = true) = TextLink(
    text = stringResource(if (from.endless) R.string.playing_from_mix else R.string.playing_from, from.name),
    style = CasaType.caption,
    onClick = from.page?.let { { onOpenPage(it) } },
    modifier = modifier,
    focusable = focusable,
)
