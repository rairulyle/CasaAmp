package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.tv.panels.FollowersTag
import com.skullpluggery.casaamp.ui.tv.panels.LevelBar

private val nameMaxWidth = 140.dp
private val barWidth = 96.dp
private val glyphSize = 18.dp

/* Whether the pill of the volume keys sets out for the line in now playing, or comes from it. It says so all the way, also once
   the keys are let go. `landed` is once it has arrived: nothing is left of it to fade. */
@Immutable
internal class VolumePill(val shown: VolumeTarget?, val travels: Boolean, val landed: Boolean)

@Composable
internal fun rememberVolumePill(travel: VolumeTravel, shown: VolumeTarget?, inLine: Boolean): VolumePill {
    val moving = travel.moving
    val before = remember { booleanArrayOf(false) }
    val (travels, landed) = remember(moving) {
        val sets = moving && shown != null
        (sets to (before[0] && !moving && travel.toLine)).also { before[0] = sets }
    }
    val last = lastOf(shown)
    return VolumePill(if (travels) last else shown.takeUnless { inLine }, travels, landed && (inLine || shown == null))
}

/* What the volume keys change, in place of the system's own volume bar, wherever now playing's own line does not show it. The
   connection's pill never shows with it: without a connection the keys are the system's. */
@Composable
internal fun VolumeIndicator(pill: VolumePill, hidden: Boolean, modifier: Modifier = Modifier, travel: VolumeTravel? = LocalVolumeTravel.current) = MessagePill(
    shown = pill.shown.takeUnless { hidden },
    modifier = modifier.graphicsLayer { alpha = if (pill.landed) 0f else travel?.left ?: 1f },
    surface = { VolumeSurface(it, Modifier.pillPart(VolumePart.Surface)) },
) { target ->
    VolumeName(target, Modifier.weight(1f, fill = false).widthIn(max = nameMaxWidth).pillPart(VolumePart.Name))
    VolumeIcon(target.muted, stringResource(if (target.muted) R.string.speaker_muted else R.string.speaker_volume), Modifier.pillPart(VolumePart.Glyph))
    LevelBar(target.level, target.muted, Modifier.pillPart(VolumePart.Level).width(barWidth))
    Row(modifier = Modifier.graphicsLayer { alpha = if (travel?.moving == true) 0f else 1f }, horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) { PillAside(target) }
}

/* What only the pill says. */
@Composable
private fun PillAside(target: VolumeTarget) {
    if (target.followers > 0) FollowersTag(target.followers, available = true)
    Text(text = target.level.toString(), style = CasaType.message, color = if (target.muted) CasaTheme.colors.textTertiary else CasaTheme.colors.textSecondary)
}

@Composable
private fun VolumeName(target: VolumeTarget, modifier: Modifier = Modifier) =
    Text(text = target.name, style = CasaType.message, color = CasaTheme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)

/* The pill around the volume, on its way with what only it says. */
@Composable
private fun VolumeSurface(target: VolumeTarget, modifier: Modifier = Modifier) {
    val travel = LocalVolumeTravel.current
    Box(modifier = modifier.graphicsLayer { alpha = travel?.pillLeft ?: 1f }, propagateMinConstraints = true) {
        PillSurface()
        if (travel?.moving == true) {
            Row(
                modifier = Modifier.padding(horizontal = CasaSpace.medium).graphicsLayer { alpha = travel.wordsLeft }.clearAndSetSemantics {},
                horizontalArrangement = Arrangement.spacedBy(CasaSpace.small, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) { PillAside(target) }
        }
    }
}

/* What travels to the line, as it is in the pill. */
@Composable
internal fun VolumePartOf(target: VolumeTarget, part: VolumePart) = when (part) {
    VolumePart.Surface -> VolumeSurface(target)
    VolumePart.Name -> VolumeName(target)
    VolumePart.Glyph -> VolumeIcon(target.muted, label = null)
    VolumePart.Level -> LevelBar(target.level, target.muted)
}

@Composable
internal fun VolumeIcon(muted: Boolean, label: String?, modifier: Modifier = Modifier) = CasaIcon(
    icon = if (muted) AppIcons.Muted else AppIcons.Volume,
    contentDescription = label,
    tint = if (muted) CasaTheme.colors.error else CasaTheme.colors.textSecondary,
    modifier = modifier.size(glyphSize),
)

@Preview
@Composable
private fun VolumePillPreview() = CasaAmpTheme {
    Box(modifier = Modifier.background(CasaTheme.colors.background).padding(CasaSpace.medium)) {
        VolumeIndicator(VolumePill(VolumeTarget("living", "Living Room", followers = 1, grouped = true, level = 38, muted = false, canMute = true), travels = false, landed = false), hidden = false)
    }
}
