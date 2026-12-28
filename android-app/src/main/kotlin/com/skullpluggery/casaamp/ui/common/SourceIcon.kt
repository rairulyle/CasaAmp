package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import com.skullpluggery.casaamp.core.providers.ProviderIconVariant
import com.skullpluggery.casaamp.core.providers.ProviderSource
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.rememberImageRetry

private const val ICON_TO_FONT = 1.25f
private val backingInset = 2.dp
private val backingShape = RoundedCornerShape(4.dp)

/* As tall as the line's letters with their ascenders and descenders: a little under the quality badge. */
@Composable
fun sourceIconSize(style: TextStyle): Dp = with(LocalDensity.current) { (style.fontSize * ICON_TO_FONT).toDp() }

/*
 * Where an item comes from, as the server's own image for its provider, named for screen readers. A flat shape is
 * tinted with the line's colour; colours made for a dark ground are drawn as they are; plain colours, made for a
 * light ground, sit on a small light backing. With no image, or one that fails, a generic source glyph.
 */
@Composable
fun SourceIcon(source: ProviderSource, size: Dp, color: Color, modifier: Modifier = Modifier) {
    val ref = source.icon
    val retry = rememberImageRetry(ref)
    var loaded by remember(ref) { mutableStateOf(false) }
    if (ref == null || retry.failed) {
        Icon(imageVector = Icons.Rounded.Album, contentDescription = source.name, tint = color, modifier = modifier.size(size))
        return
    }
    val backed = ref.variant == ProviderIconVariant.DEFAULT
    val drawn = if (backed) size - backingInset * 2 else size
    val px = with(LocalDensity.current) { drawn.roundToPx() }
    val context = LocalContext.current
    AsyncImage(
        model = remember(ref, px) { ImageRequest.Builder(context).data(ref).size(px).decoderFactory(ProviderIconDecoderFactory()).build() },
        contentDescription = source.name,
        contentScale = ContentScale.Fit,
        colorFilter = if (ref.tinted) remember(color) { ColorFilter.tint(color) } else null,
        onState = { state ->
            retry.failed = state is AsyncImagePainter.State.Error
            loaded = state is AsyncImagePainter.State.Success
        },
        modifier = modifier
            .size(size)
            .then(if (backed && loaded) Modifier.background(CasaTheme.colors.text, backingShape) else Modifier)
            .then(if (backed) Modifier.padding(backingInset) else Modifier),
    )
}
