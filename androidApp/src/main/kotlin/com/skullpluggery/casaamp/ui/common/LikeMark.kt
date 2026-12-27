package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.KnownLikes

val LocalLikes = compositionLocalOf { KnownLikes() }

fun likeIcon(liked: Boolean): ImageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder

@StringRes
fun likeLabel(liked: Boolean): Int = if (liked) R.string.action_liked else R.string.action_like
