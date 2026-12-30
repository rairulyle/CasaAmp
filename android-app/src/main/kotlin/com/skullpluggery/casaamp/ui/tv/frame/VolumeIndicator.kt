package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.playback.VolumeKeys
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.tv.panels.CompactVolume
import com.skullpluggery.casaamp.ui.tv.panels.FollowersTag
import com.skullpluggery.casaamp.ui.tv.panels.LevelBar
import org.koin.compose.koinInject

private val nameMaxWidth = 140.dp
private val barWidth = 96.dp

/* What the volume keys change, in place of the system's own volume bar. It lies over the screen where the reconnect pill
   does, which never shows with it: without a connection the keys are the system's. */
@Composable
fun VolumeIndicator(hidden: Boolean, modifier: Modifier = Modifier) {
    val shown by koinInject<VolumeKeys>().shown.collectAsStateWithLifecycle()
    VolumeIndicator(shown.takeUnless { hidden }, modifier)
}

@Composable
private fun VolumeIndicator(shown: VolumeTarget?, modifier: Modifier) {
    var last by remember { mutableStateOf(shown) }
    if (shown != null) last = shown
    AnimatedVisibility(visible = shown != null, enter = fadeIn(), exit = fadeOut(), modifier = modifier.padding(top = LocalWindowLayout.current.insets.top + CasaSpace.small / 2)) {
        last?.let { VolumePill(it) }
    }
}

@Composable
private fun VolumePill(target: VolumeTarget) {
    Row(
        modifier = Modifier
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .background(CasaTheme.colors.overArtCurrent, CasaTheme.shapes.pill)
            .padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = target.name,
            style = CasaType.caption,
            color = CasaTheme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = nameMaxWidth),
        )
        if (target.followers > 0) FollowersTag(target.followers, available = true)
        LevelBar(target.level, target.muted, Modifier.width(barWidth))
        CompactVolume(target.level, target.muted)
    }
}

@Preview
@Composable
private fun VolumePillPreview() = CasaAmpTheme {
    Box(modifier = Modifier.background(CasaTheme.colors.background).padding(CasaSpace.medium)) {
        VolumePill(VolumeTarget("living", "Living Room", followers = 1, grouped = true, level = 38, muted = false, canMute = true))
    }
}
