package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.rememberSoundBars

/* Every icon is drawn here, with lines as thick as the window asks for. */
@Composable
fun CasaIcon(icon: AppIcon, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    Icon(imageVector = icon.image, contentDescription = contentDescription, modifier = modifier, tint = tint)

/* The Sound icon where it says that something is heard now. Its layer keeps a frame of it from drawing the row around it again. */
@Composable
fun SoundBars(sounds: Boolean, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, loudness: () -> Float = { 1f }) =
    Icon(painter = rememberSoundBars(sounds, loudness), contentDescription = contentDescription, modifier = modifier.graphicsLayer(), tint = tint)
