package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.QueueList
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.SpeakerRow
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.model.Player
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

private val messageDuration = 4.seconds

class PlaybackViewModel(private val speaker: SelectedSpeaker) : ViewModel() {
    val nowPlaying: StateFlow<NowPlaying?> = speaker.nowPlaying
    val selected: StateFlow<Player?> = speaker.selected
    val speakerRows: StateFlow<List<SpeakerRow>> = speaker.speakerRows
    val speakersLoaded: StateFlow<Boolean> = speaker.speakersLoaded
    val queueList: StateFlow<QueueList?> = speaker.queueList

    val noSpeakerMessage: StateFlow<Int> = combine(speaker.speakersLoaded, speaker.speakers) { loaded, listed ->
        when {
            !loaded -> R.string.speakers_connecting
            listed.isEmpty() -> R.string.mini_no_speakers
            else -> R.string.mini_no_speaker_available
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, R.string.speakers_connecting)

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()
    private var messageTimer: Job? = null

    fun position(): Double = speaker.position()

    fun watchQueue(watching: Boolean) = speaker.watchQueue(watching)

    fun loadMoreQueue() = speaker.loadMoreQueue()

    fun retryQueue() = speaker.retryQueue()

    fun select(playerId: String) = speaker.select(playerId)

    fun act(block: suspend SelectedSpeaker.() -> Unit) {
        viewModelScope.launch {
            try {
                speaker.block()
            } catch (_: MaException) {
                show(R.string.playback_failed)
            } catch (_: NotConnectedException) {
                show(R.string.playback_not_connected)
            }
        }
    }

    fun playMedia(uris: List<String>, option: PlayOption, startItem: String? = null) = act {
        if (!this.playMedia(uris, option, startItem)) show(R.string.playback_pick_speaker)
    }

    private fun show(@StringRes text: Int) {
        messageTimer?.cancel()
        _message.value = text
        messageTimer = viewModelScope.launch {
            delay(messageDuration)
            _message.value = null
        }
    }
}
