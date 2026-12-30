package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import com.skullpluggery.casaamp.theme.AppIcon

/* Every icon is drawn here, with lines as thick as the window asks for. */
@Composable
fun CasaIcon(icon: AppIcon, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    Icon(imageVector = icon.image, contentDescription = contentDescription, modifier = modifier, tint = tint)
