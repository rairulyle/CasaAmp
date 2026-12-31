/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.drawHandle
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
internal fun SheetHandle(@StringRes label: Int, onClose: () -> Unit, modifier: Modifier, bend: () -> Float = { 0f }) {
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
        val color = CasaTheme.colors.text.copy(alpha = HANDLE_ALPHA)
        Box(
            modifier = Modifier.size(handleLength + handleRim * 2, handleDown * 2).drawBehind {
                drawHandle(Color.Black.copy(alpha = RIM_ALPHA), handleLength + handleRim * 2, handleThickness + handleRim * 2, bend())
                drawHandle(color, handleLength, handleThickness, bend())
            },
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
