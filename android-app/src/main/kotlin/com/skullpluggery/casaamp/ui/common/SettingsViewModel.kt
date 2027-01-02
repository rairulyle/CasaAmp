package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import com.skullpluggery.casaamp.core.playback.ControlsStay
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.ownSpeakerName
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.server.ServerSource
import com.skullpluggery.casaamp.core.session.ChangeAddressError
import com.skullpluggery.casaamp.core.session.ChangeAddressResult
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.HomeLook
import com.skullpluggery.casaamp.core.theme.LibraryLook
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(
    private val session: MaSession,
    private val preferences: Preferences,
    storedSpeakerName: StateFlow<String>,
    ownNowPlaying: StateFlow<NowPlaying?>,
    speakerNameFixed: Flow<Boolean>,
    private val renameSpeaker: (String) -> Boolean,
    private val replaceHeldName: suspend (String) -> Unit,
    private val switchSpeaker: (Boolean) -> Unit,
    serverSource: ServerSource,
    confirmServer: suspend (DiscoveredServer) -> Boolean,
    localNetwork: LocalNetworkPermission,
) : ViewModel() {
    private val certificateRefusal = AddressCheck.Failed(ChangeAddressError.CLIENT_CERTIFICATE)

    sealed interface AddressCheck {
        data object Idle : AddressCheck
        data object Checking : AddressCheck
        data class Failed(val error: ChangeAddressError) : AddressCheck
    }

    val state: StateFlow<SessionState> = session.state

    val displayName: StateFlow<String?> = session.accounts
        .map { accounts -> accounts.firstOrNull { it.active }?.displayName }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val clientCertificate: StateFlow<String?> = session.accounts
        .map { accounts -> accounts.firstOrNull { it.active }?.clientCertificate }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _signingOut = MutableStateFlow(false)
    val signingOut: StateFlow<Boolean> = _signingOut.asStateFlow()

    private val _addressCheck = MutableStateFlow<AddressCheck>(AddressCheck.Idle)
    val addressCheck: StateFlow<AddressCheck> = _addressCheck.asStateFlow()

    /* A confirmation is for one address, never for another one typed or picked since the question. */
    private var askedAbout: ServerAddress? = null

    /** The server in use, or the address last asked for, refuses the connection for want of a certificate it accepts. */
    val certificateWanted: StateFlow<Boolean> = combine(session.state, _addressCheck) { state, check ->
        check == certificateRefusal || (state is SessionState.Connecting && state.certificateWanted)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val picker = ServerPickerState(serverSource, confirmServer, viewModelScope, localNetwork)

    /* Hides servers that report another id, which cannot accept the stored token. The id is public and any host can
       repeat it, so a listed row is not proven to be this server, and the address change, which compares the same id
       on connecting, does not prove it either. */
    val servers: StateFlow<ServerPickerState.Ui> = combine(picker.ui, session.state) { ui, state -> ui.onlyServer(state.serverId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ServerPickerState.Ui())

    fun findServers() = picker.refresh()

    val colorSource: StateFlow<ColorSource> = preferences.colorSource

    fun setColorSource(source: ColorSource) = preferences.setColorSource(source)

    val homeLook: StateFlow<HomeLook> = preferences.homeLook

    fun setHomeLook(look: HomeLook) = preferences.setHomeLook(look)

    val nowPlayingLook: StateFlow<NowPlayingLook> = preferences.nowPlayingLook

    fun setNowPlayingLook(look: NowPlayingLook) = preferences.setNowPlayingLook(look)

    val lyricsLook: StateFlow<LyricsLook> = preferences.lyricsLook

    fun setLyricsLook(look: LyricsLook) = preferences.setLyricsLook(look)

    val libraryLook: StateFlow<LibraryLook> = preferences.libraryLook

    fun setLibraryLook(look: LibraryLook) = preferences.setLibraryLook(look)

    val useAsSpeaker: StateFlow<Boolean> = preferences.useAsSpeaker

    fun setUseAsSpeaker(on: Boolean) = switchSpeaker(on)

    val matchOutput: StateFlow<Boolean> = preferences.matchOutput

    fun setMatchOutput(on: Boolean) = preferences.setMatchOutput(on)

    val highSampleRates: StateFlow<Boolean> = preferences.highSampleRates

    fun setHighSampleRates(on: Boolean) = preferences.setHighSampleRates(on)

    val streamFormat: StateFlow<StreamFormat> = preferences.streamFormat

    fun setStreamFormat(format: StreamFormat) = preferences.setStreamFormat(format)

    val prefer24Bit: StateFlow<Boolean> = preferences.prefer24Bit

    fun setPrefer24Bit(on: Boolean) = preferences.setPrefer24Bit(on)

    val speakerDelayMs: StateFlow<Int> = preferences.speakerDelayMs

    fun stepSpeakerDelay(up: Boolean) = preferences.stepSpeakerDelay(up)

    val openNowPlayingOnPlay: StateFlow<Boolean> = preferences.openNowPlayingOnPlay

    fun setOpenNowPlayingOnPlay(on: Boolean) = preferences.setOpenNowPlayingOnPlay(on)

    val showNowPlayingWhenIdle: StateFlow<Boolean> = preferences.showNowPlayingWhenIdle
    val showVolumeInPlayer: StateFlow<Boolean> = preferences.showVolumeInPlayer
    val controlsForOtherSpeakers: StateFlow<Boolean> = preferences.controlsForOtherSpeakers
    val controlsStay: StateFlow<ControlsStay> = preferences.controlsStay

    fun setShowNowPlayingWhenIdle(on: Boolean) = preferences.setShowNowPlayingWhenIdle(on)
    fun setShowVolumeInPlayer(on: Boolean) = preferences.setShowVolumeInPlayer(on)
    fun setControlsForOtherSpeakers(on: Boolean) = preferences.setControlsForOtherSpeakers(on)
    fun setControlsStay(choice: ControlsStay) = preferences.setControlsStay(choice)

    val showLyrics: StateFlow<Boolean> = preferences.showLyrics

    fun setShowLyrics(on: Boolean) = preferences.setShowLyrics(on)

    val reduceEffects: StateFlow<Boolean> = preferences.reduceEffects

    fun setReduceEffects(on: Boolean) = preferences.setReduceEffects(on)

    val autoSignIn: StateFlow<Boolean> = preferences.autoSignIn

    fun setAutoSignIn(on: Boolean) = preferences.setAutoSignIn(on)

    val checkForReleases: StateFlow<Boolean> = preferences.checkForReleases

    fun setCheckForReleases(on: Boolean) = preferences.setCheckForReleases(on)

    val speakerName: StateFlow<String> = combine(ownNowPlaying, storedSpeakerName) { now, stored -> ownSpeakerName(now?.speakerName, stored) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ownSpeakerName(ownNowPlaying.value?.speakerName, storedSpeakerName.value))

    /* Music Assistant holds a name for this speaker that this account may not change. */
    val speakerNameFixed: StateFlow<Boolean> = speakerNameFixed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)

    private val _renameFailure = MutableStateFlow<Int?>(null)

    /* Why the name in Music Assistant did not follow the last one saved here; null too where the account may not change it. */
    val renameFailure: StateFlow<Int?> = _renameFailure.asStateFlow()

    fun rename(name: String): Boolean {
        if (!renameSpeaker(name)) return false
        _renameFailure.value = null
        viewModelScope.launch { withContext(NonCancellable) { _renameFailure.value = failureOf { replaceHeldName(name) } } }
        return true
    }

    private suspend fun failureOf(block: suspend () -> Unit): Int? = try {
        block()
        null
    } catch (e: MaException) {
        failureMessage(e).text.takeUnless { e.isPermissionDenied }
    } catch (e: NotConnectedException) {
        failureMessage(e).text
    }

    /* Leaving Settings must not end a change halfway: once the session has moved to the new address, only the rest
       of the change brings it back if it never gets there. The session bounds how long that takes. */
    fun changeAddress(input: String, confirmed: Boolean = false) {
        if (_addressCheck.value == AddressCheck.Checking) return
        val address = ServerAddress.parse(input)
        val accepted = confirmed && address == askedAbout && _addressCheck.value == AddressCheck.Failed(ChangeAddressError.NOT_ENCRYPTED)
        askedAbout = address
        _addressCheck.value = AddressCheck.Checking
        viewModelScope.launch {
            withContext(NonCancellable) {
                _addressCheck.value = when (val result = session.changeAddress(input, acceptUnencrypted = accepted)) {
                    ChangeAddressResult.Success -> AddressCheck.Idle
                    is ChangeAddressResult.Failed -> AddressCheck.Failed(result.error)
                }
            }
        }
    }

    fun forgetAddressFailure() = _addressCheck.update { if (it is AddressCheck.Failed) AddressCheck.Idle else it }

    /** The address a certificate would be chosen for now. */
    val certificateFor: String get() = refusedAddress?.baseUrl ?: session.state.value.baseUrl

    private val refusedAddress get() = askedAbout?.takeIf { _addressCheck.value == certificateRefusal }

    fun certificateChosen(alias: String) {
        viewModelScope.launch {
            val refused = refusedAddress ?: return@launch session.changeCertificate(alias)
            session.chooseCertificate(refused.baseUrl, alias)
            changeAddress(refused.baseUrl)
        }
    }

    fun removeCertificate() {
        viewModelScope.launch { session.changeCertificate(null) }
    }

    private val SessionState.serverId: String?
        get() = when (this) {
            is SessionState.Ready -> server.serverId
            is SessionState.Connecting -> server?.serverId
            is SessionState.SignedOut -> null
        }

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
