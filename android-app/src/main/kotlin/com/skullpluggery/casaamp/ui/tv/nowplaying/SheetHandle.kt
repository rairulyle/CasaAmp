/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, file app/src/main/kotlin/com/mochyy/mochymusic/ui/player/PlayerHandle.kt (the
 * handle: its size, place and opacity, and that a tap closes), licensed under the GNU General Public License, version 3.
 * Changed for CasaAmp, 2026: it neither bends nor fades, and stands on a dark rim instead of turning black over light artwork.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.focusedByKeysOnly
import com.skullpluggery.casaamp.ui.common.theme.focusRing

internal val handleLength = 100.dp
private val handleThickness = 5.dp
private val handleRim = 1.dp
private val handleDown = 10.dp
private const val HANDLE_ALPHA = 0.6f
private const val RIM_ALPHA = 0.3f
private val pill = RoundedCornerShape(percent = 50)

/* What a finger can press of it, below the system's bar. */
internal val handleRoom = TouchTarget - handleDown * 2

internal val handleBottom = handleDown + handleThickness / 2 + handleRim

/* At the top of what a finger pulls down. A press on it closes that; a drag is left to what is around it. */
@Composable
internal fun SheetHandle(@StringRes label: Int, onClose: () -> Unit, modifier: Modifier) {
    val says = stringResource(label)
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .restsWhenUnused()
            .focusRing(pill)
            .size(width = handleLength + TouchTarget, height = handleRoom)
            .semantics { contentDescription = says }
            .focusedByKeysOnly()
            .okOrLooks(onClose)
            .clickable(interactions, indication = null, onClick = onClose),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .padding(top = handleDown - handleThickness / 2 - handleRim)
                .background(Color.Black.copy(alpha = RIM_ALPHA), pill)
                .padding(handleRim)
                .size(handleLength, handleThickness)
                .background(CasaTheme.colors.text.copy(alpha = HANDLE_ALPHA), pill),
        )
    }
}

@Composable
internal fun Modifier.pressed(onPress: () -> Unit): Modifier {
    val press by rememberUpdatedState(onPress)
    return pointerInput(Unit) { detectTapGestures { press() } }.semantics {
        onClick {
            press()
            true
        }
    }
}
