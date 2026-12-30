package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.VolumeGlyph
import com.skullpluggery.casaamp.ui.common.rememberKeyThrottle
import com.skullpluggery.casaamp.ui.common.tappable
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.tv.panels.LevelBar
import com.skullpluggery.casaamp.ui.tv.panels.VOLUME_REPEAT_MILLIS
import com.skullpluggery.casaamp.ui.tv.panels.VOLUME_STEP
import com.skullpluggery.casaamp.ui.tv.panels.dragsLevel
import kotlin.math.roundToInt

private val glyphSize = 18.dp

/* The bar is short, and a finger moves the level as finely as on a longer one. */
private val fingersRange = 240.dp
private const val LOUDEST = 100f

/* What a key does while the volume has the focus; null leaves it to the focus. */
internal fun volumeKeyStep(key: Key): Int? = when (key) {
    Key.DirectionLeft -> -VOLUME_STEP
    Key.DirectionRight -> VOLUME_STEP
    else -> null
}

/* The volume of what the volume keys change, beside the speaker's name: the glyph mutes, the bar follows a finger as the one
   in the speakers' panel does. With keys it is one stop, where Left and Right move it and OK mutes. */
@Composable
internal fun VolumeSlider(target: VolumeTarget, bar: Dp, onMove: (by: Int) -> Unit, onMute: () -> Unit, modifier: Modifier = Modifier) {
    val throttle = rememberKeyThrottle(VOLUME_REPEAT_MILLIS)
    val says = stringResource(R.string.speaker_volume)
    CasaSurface(
        onClick = onMute,
        pressable = false,
        modifier = modifier
            .okOrLooks(onMute)
            .onPreviewKeyEvent { event ->
                val step = volumeKeyStep(event.key) ?: return@onPreviewKeyEvent false
                if (throttle.accepts(event)) onMove(step)
                true
            }
            .semantics {
                contentDescription = says
                progressBarRangeInfo = ProgressBarRangeInfo(target.level.toFloat(), 0f..LOUDEST)
                setProgress { wanted ->
                    onMove(wanted.roundToInt() - target.level)
                    true
                }
            },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.pill),
        scale = CasaFocus.scale,
    ) {
        Row(modifier = Modifier.height(TouchTarget).padding(end = CasaSpace.control), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(VolumeGlyph, TouchTarget).tappable(remember { MutableInteractionSource() }, target.canMute, onMute), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (target.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = stringResource(if (target.muted) R.string.speaker_unmute else R.string.speaker_mute),
                    tint = if (target.muted) CasaTheme.colors.error else CasaTheme.colors.textSecondary,
                    modifier = Modifier.size(glyphSize),
                )
            }
            Box(modifier = Modifier.width(bar).height(TouchTarget).neverHeld().dragsLevel(target.level, fingersRange, onMove), contentAlignment = Alignment.Center) {
                LevelBar(target.level, target.muted, Modifier.width(bar))
            }
        }
    }
}
