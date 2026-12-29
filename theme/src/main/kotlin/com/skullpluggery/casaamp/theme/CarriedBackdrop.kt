package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize

/* The same backdrop again, opaque, for a page that moves over another and takes its ground along. What melts into the
   backdrop inside `content` melts into this one. */
@Composable
fun CarriedBackdrop(content: @Composable () -> Unit) {
    val shared = LocalBackdrop.current
    val own = remember(shared) { BackdropState(shared.tones) }
    val colors = CasaTheme.colors
    CompositionLocalProvider(LocalBackdrop provides own) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned {
                    own.origin = it.positionInRoot()
                    own.size = it.size.toSize()
                }
                .drawBehind { if (!paintBackdrop(own, Offset.Zero)) drawRect(colors.background) },
        ) { content() }
    }
}
