package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val session: MaSession,
    private val preferences: Preferences,
    val speakerName: StateFlow<String>,
    private val renameSpeaker: (String) -> Boolean,
) : ViewModel() {
    val state: StateFlow<SessionState> = session.state

    private val _signingOut = MutableStateFlow(false)
    val signingOut: StateFlow<Boolean> = _signingOut.asStateFlow()

    val themes: List<ThemeSpec> = Themes.all

    val theme: StateFlow<String> = preferences.theme
        .map { Themes.byId(it).id }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Themes.byId(preferences.theme.value).id)

    fun chooseTheme(id: String) = preferences.setTheme(id)

    val matchOutput: StateFlow<Boolean> = preferences.matchOutput

    fun setMatchOutput(on: Boolean) = preferences.setMatchOutput(on)

    val openNowPlayingOnPlay: StateFlow<Boolean> = preferences.openNowPlayingOnPlay

    fun setOpenNowPlayingOnPlay(on: Boolean) = preferences.setOpenNowPlayingOnPlay(on)

    val showNowPlayingWhenIdle: StateFlow<Boolean> = preferences.showNowPlayingWhenIdle

    fun setShowNowPlayingWhenIdle(on: Boolean) = preferences.setShowNowPlayingWhenIdle(on)

    val showLyrics: StateFlow<Boolean> = preferences.showLyrics

    fun setShowLyrics(on: Boolean) = preferences.setShowLyrics(on)

    val reduceEffects: StateFlow<Boolean> = preferences.reduceEffects

    fun setReduceEffects(on: Boolean) = preferences.setReduceEffects(on)

    fun rename(name: String): Boolean = renameSpeaker(name)

    fun signOut() {
        if (_signingOut.value) return
        _signingOut.value = true
        viewModelScope.launch {
            try {
                session.signOut()
            } finally {
                _signingOut.value = false
            }
        }
    }
}
