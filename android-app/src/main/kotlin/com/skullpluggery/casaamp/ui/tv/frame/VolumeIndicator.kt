package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.tv.panels.CompactVolume
import com.skullpluggery.casaamp.ui.tv.panels.FollowersTag
import com.skullpluggery.casaamp.ui.tv.panels.LevelBar
import org.koin.compose.koinInject

private val nameMaxWidth = 140.dp
private val barWidth = 96.dp

/* What the volume keys change, in place of the system's own volume bar. The connection's pill never shows with it: without a
   connection the keys are the system's. */
@Composable
fun VolumeIndicator(hidden: Boolean, modifier: Modifier = Modifier) {
    val shown by koinInject<VolumeKeys>().shown.collectAsStateWithLifecycle()
    MessagePill(shown.takeUnless { hidden }, modifier) { VolumeFacts(it) }
}

@Composable
private fun RowScope.VolumeFacts(target: VolumeTarget) {
    Text(
        text = target.name,
        style = CasaType.message,
        color = CasaTheme.colors.text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false).widthIn(max = nameMaxWidth),
    )
    if (target.followers > 0) FollowersTag(target.followers, available = true)
    LevelBar(target.level, target.muted, Modifier.width(barWidth))
    CompactVolume(target.level, target.muted, CasaType.message)
}

@Preview
@Composable
private fun VolumePillPreview() = CasaAmpTheme {
    Box(modifier = Modifier.background(CasaTheme.colors.background).padding(CasaSpace.medium)) {
        MessagePill(VolumeTarget("living", "Living Room", followers = 1, grouped = true, level = 38, muted = false, canMute = true)) { VolumeFacts(it) }
    }
}
