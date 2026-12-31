package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.playback.ControlsRest
import com.skullpluggery.casaamp.core.playback.VolumeHint
import com.skullpluggery.casaamp.playback.ownVolumeChanges
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.volumeKeysReachApps
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import org.koin.compose.koinInject

/* As long as the other message with something to press. */
private val hintDuration = 8.seconds

/* Where the volume of the selected speaker is changed on a device that keeps its volume keys to itself, and how that is said. */
enum class VolumePlace(@StringRes val hint: Int, @StringRes val action: Int, @StringRes val help: Int) {
    PLAYER(R.string.volume_hint_player, R.string.volume_hint_open_player, R.string.settings_volume_in_player_help_player),
    SPEAKERS(R.string.volume_hint_speakers, R.string.volume_hint_open_speakers, R.string.settings_volume_in_player_help_speakers),
}

internal fun volumePlace(showInPlayer: Boolean, layout: WindowLayout, hasTrack: Boolean = true): VolumePlace =
    if (showInPlayer && hasTrack && layout.volumeBar(short = false) != null) VolumePlace.PLAYER else VolumePlace.SPEAKERS

/* Told at the first press of a volume key that does not change the selected speaker, by what the press changes instead.
   `onAdjust` is null over now playing, which has what the hint points to among its own controls. */
@Composable
internal fun VolumeHintPill(listens: Boolean, place: VolumePlace, onAdjust: (() -> Unit)?) {
    val context = LocalContext.current
    if (remember(context) { volumeKeysReachApps(context) }) return
    val hint = koinInject<VolumeHint>()
    val controls = koinInject<ControlsRest>()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(listens, lifecycle) {
        if (!listens) return@LaunchedEffect hint.done()
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            ownVolumeChanges(context).collect {
                controls.used()
                hint.ownVolumeChanged()
            }
        }
    }
    val target by hint.shown.collectAsStateWithLifecycle()
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(target?.playerId, focused) {
        if (target != null && focused) return@LaunchedEffect
        if (target != null) delay(hintDuration)
        hint.done()
    }
    MessagePill(target) { speaker ->
        val name = if (speaker.grouped) stringResource(R.string.volume_hint_group, speaker.name) else speaker.name
        Text(
            text = stringResource(place.hint, name),
            style = pillText,
            color = CasaTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false).padding(vertical = CasaSpace.small / 2),
        )
        if (onAdjust != null) PillLink(
            text = stringResource(place.action),
            onClick = {
                hint.done()
                onAdjust()
            },
            modifier = Modifier.onFocusChanged { focused = it.hasFocus },
        )
    }
}
