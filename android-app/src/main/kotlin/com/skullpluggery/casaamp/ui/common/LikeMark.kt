package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.KnownLikes
import com.skullpluggery.casaamp.core.model.MediaItem

val LocalLikes = compositionLocalOf { KnownLikes() }

/* A list can be older than a like made elsewhere, or hold a service's item that does not know the library's, so a heart
   that comes on screen asks, and asks again on a new connection. */
@Composable
fun RefreshLike(item: MediaItem, refresh: suspend (MediaItem) -> Unit) {
    val connection = LocalConnection.current
    LaunchedEffect(item.uri, connection) { refresh(item) }
}

fun likeIcon(liked: Boolean): ImageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder

@StringRes
fun likeLabel(liked: Boolean): Int = if (liked) R.string.action_liked else R.string.action_like
