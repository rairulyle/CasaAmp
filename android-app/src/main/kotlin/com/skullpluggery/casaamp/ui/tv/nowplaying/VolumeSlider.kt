package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ComingBeside
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.VolumeGlyph
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.rememberKeyThrottle
import com.skullpluggery.casaamp.ui.common.tappable
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.tv.frame.VolumeIcon
import com.skullpluggery.casaamp.ui.tv.frame.VolumePart
import com.skullpluggery.casaamp.ui.tv.frame.pillHeight
import com.skullpluggery.casaamp.ui.tv.frame.linePart
import com.skullpluggery.casaamp.ui.tv.panels.LevelBar
import com.skullpluggery.casaamp.ui.tv.panels.VOLUME_REPEAT_MILLIS
import com.skullpluggery.casaamp.ui.tv.panels.VOLUME_STEP
import com.skullpluggery.casaamp.ui.tv.panels.dragsLevel
import kotlin.math.roundToInt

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
                VolumeIcon(target.muted, stringResource(if (target.muted) R.string.speaker_unmute else R.string.speaker_mute), Modifier.linePart(VolumePart.Glyph))
            }
            Box(modifier = Modifier.width(bar).height(TouchTarget).neverHeld().dragsLevel(target.level, fingersRange, onMove), contentAlignment = Alignment.Center) {
                LevelBar(target.level, target.muted, Modifier.linePart(VolumePart.Level).width(bar))
            }
        }
    }
}

/* What gives its room to the other in the line of the speaker: with reduced effects in the same frame, not one after it. */
@Composable
internal fun InTheLine(visible: Boolean, content: @Composable () -> Unit) {
    if (visible || LocalEffects.current.motion) ComingBeside(visible = visible, content = content)
}

/* The speaker's name, with its volume beside it where there is one to change and room for it. */
@Composable
internal fun SpeakerAndVolume(
    volume: VolumeTarget?,
    bar: Dp?,
    onMove: (VolumeTarget, by: Int) -> Unit,
    onMute: (VolumeTarget) -> Unit,
    modifier: Modifier = Modifier,
    speaker: @Composable (glyph: Boolean, name: Modifier) -> Unit,
) {
    val shown = volume != null && bar != null
    val target = lastOf(volume)
    val length = lastOf(bar)
    Box {
        if (shown) Box(modifier = Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
            Spacer(modifier = Modifier.fillMaxWidth().height(pillHeight(LocalWindowLayout.current)).linePart(VolumePart.Surface))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f, fill = false)) { speaker(!shown, if (shown) Modifier.linePart(VolumePart.Name) else Modifier) }
            InTheLine(visible = shown) {
                if (target != null && length != null) VolumeSlider(target, length, onMove = { by -> volume?.let { onMove(it, by) } }, onMute = { volume?.let(onMute) }, modifier = modifier)
            }
        }
    }
}
