package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.PlayingLike
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.playback.NORMAL_SPEED
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.core.playback.ownSleepLength
import com.skullpluggery.casaamp.core.playback.sleepTimerChoices
import com.skullpluggery.casaamp.core.playback.speedChoices
import com.skullpluggery.casaamp.core.playback.stepped
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.ChoiceRows
import com.skullpluggery.casaamp.ui.common.LocalLikes
import com.skullpluggery.casaamp.ui.common.MenuContent
import com.skullpluggery.casaamp.ui.common.MenuRow
import com.skullpluggery.casaamp.ui.common.MenuText
import com.skullpluggery.casaamp.ui.common.PlaylistChoice
import com.skullpluggery.casaamp.ui.common.PlaylistMenu
import com.skullpluggery.casaamp.ui.common.markOf
import com.skullpluggery.casaamp.ui.common.Stepper
import com.skullpluggery.casaamp.ui.common.shortNumber
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

class PlaybackModes(val shuffle: Boolean, val repeat: RepeatMode)

/* How an action shows, wherever it stands. `active` is null for one that has no state. */
internal class ActionFace(val icon: ImageVector, val label: String, val active: Boolean? = null)

@Composable
internal fun faceOf(sleepTimer: SleepTimer) = ActionFace(
    icon = Icons.Rounded.Bedtime,
    label = when (sleepTimer) {
        SleepTimer.Off -> stringResource(R.string.sleep_timer_off)
        is SleepTimer.Minutes -> stringResource(R.string.sleep_timer_minutes, sleepTimer.count)
        SleepTimer.EndOfTrack -> stringResource(R.string.sleep_timer_end_of_track)
    },
    active = sleepTimer != SleepTimer.Off,
)

@Composable
internal fun speedFace(speed: Double) = ActionFace(Icons.Rounded.Speed, stringResource(R.string.audio_reason_speed, shortNumber(speed)), active = speed != NORMAL_SPEED)

@Composable
internal fun faceOf(lyrics: LyricsShown) = ActionFace(
    icon = Icons.Rounded.Lyrics,
    label = stringResource(
        when {
            lyrics.on && !lyrics.present -> R.string.lyrics_none
            lyrics.on -> R.string.lyrics_on
            else -> R.string.lyrics_off
        },
    ),
    active = lyrics.on && lyrics.present,
)

@Composable
internal fun shuffleFace(on: Boolean) = ActionFace(Icons.Rounded.Shuffle, stringResource(if (on) R.string.shuffle_on else R.string.shuffle_off), on)

@Composable
internal fun faceOf(repeat: RepeatMode?): ActionFace = when (repeat) {
    RepeatMode.ALL -> ActionFace(Icons.Rounded.Repeat, stringResource(R.string.repeat_all), true)
    RepeatMode.ONE -> ActionFace(Icons.Rounded.RepeatOne, stringResource(R.string.repeat_one), true)
    RepeatMode.OFF, RepeatMode.UNKNOWN, null -> ActionFace(Icons.Rounded.Repeat, stringResource(R.string.repeat_off), false)
}

@Composable
internal fun faceOf(like: PlayingLike): ActionFace {
    val mark = LocalLikes.current.markOf(like.item)
    val label = stringResource(mark.label)
    return ActionFace(mark.icon, like.song?.let { stringResource(R.string.like_of_song, label, it.title) } ?: label, mark.liked)
}

internal fun sleepTimerMenu(current: SleepTimer, endOfTrack: Boolean, set: (SleepTimer) -> Unit): MenuContent = { close ->
    var own by remember { mutableStateOf<SleepTimer.Minutes?>(null) }
    val choose = { timer: SleepTimer ->
        close()
        set(timer)
    }
    if (current != SleepTimer.Off) MenuText(faceOf(current).label)
    val length = own
    if (length == null) SleepTimerChoices(current, endOfTrack, choose) { own = ownSleepLength(current) } else OwnSleepLength(length, onStep = { own = length.stepped(it) }, onSet = { choose(length) })
}

@Composable
private fun SleepTimerChoices(current: SleepTimer, endOfTrack: Boolean, choose: (SleepTimer) -> Unit, chooseOwn: () -> Unit) {
    val firstFocus = remember { FocusRequester() }
    InitialFocusEffect { firstFocus.tryRequestFocus() }
    val choices = remember { sleepTimerChoices(current, endOfTrack) }
    val times = choices.filterIsInstance<SleepTimer.Minutes>()
    choices.forEach { timer ->
        MenuRow(choiceLabel(timer), { choose(timer) }, if (timer == times.first()) Modifier.focusRequester(firstFocus) else Modifier)
        if (timer == times.last()) MenuRow(stringResource(R.string.sleep_timer_own), chooseOwn)
    }
}

@Composable
private fun OwnSleepLength(length: SleepTimer.Minutes, onStep: (longer: Boolean) -> Unit, onSet: () -> Unit) {
    val firstFocus = remember { FocusRequester() }
    InitialFocusEffect { firstFocus.tryRequestFocus() }
    Stepper(
        value = choiceLabel(length),
        less = stringResource(R.string.sleep_timer_shorter),
        more = stringResource(R.string.sleep_timer_longer),
        onStep = onStep,
        modifier = Modifier.padding(CasaSpace.small),
        lessModifier = Modifier.focusRequester(firstFocus),
    )
    MenuRow(stringResource(R.string.sleep_timer_set), onSet)
}

@Composable
private fun choiceLabel(timer: SleepTimer): String = when (timer) {
    SleepTimer.Off -> stringResource(R.string.sleep_timer_turn_off)
    is SleepTimer.Minutes -> stringResource(R.string.sleep_timer_length, timer.count)
    SleepTimer.EndOfTrack -> stringResource(R.string.sleep_timer_after_track)
}

internal fun speedMenu(current: Double, choose: (Double) -> Unit): MenuContent = { close ->
    ChoiceRows(
        options = remember { speedChoices(current) },
        current = current,
        label = { stringResource(R.string.speed_value, shortNumber(it)) },
        onChoose = {
            close()
            choose(it)
        },
    )
}

/* For the track it was opened for, also when the next one starts meanwhile. */
internal fun addToPlaylist(playing: MediaItem, playlists: PlaylistChoice, returnTo: FocusRequester, onDone: () -> Unit): MenuContent = { close ->
    val track = remember { playing }
    PlaylistMenu(track, playlists, returnTo) {
        close()
        onDone()
    }
}

/* Keeps a line of text readable over the artwork. */
@Composable
internal fun Modifier.labelBacking(): Modifier = this
    .background(CasaTheme.colors.overArtCurrent, CasaTheme.shapes.card)
    .padding(horizontal = CasaSpace.control, vertical = CasaSpace.small / 2)
