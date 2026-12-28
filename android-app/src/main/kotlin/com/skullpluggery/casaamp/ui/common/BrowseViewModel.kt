package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.library.BrowsePlace
import com.skullpluggery.casaamp.core.library.FolderBrowser
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.prefs.AccountPreferences
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/* Library's tab for the folders of the music providers. */
data class BrowseTab(val offered: Boolean = false, val selected: Boolean = false, val place: BrowsePlace = BrowsePlace())

class BrowseViewModel(
    private val browser: FolderBrowser,
    providerChanges: Flow<*>,
    sessionState: StateFlow<SessionState>,
    storedSelected: Boolean,
    private val storeSelected: () -> Unit,
) : ViewModel() {
    constructor(library: LibraryRepository, providers: ProvidersRepository, preferences: AccountPreferences, session: MaSession, accountId: String = session.accountId) : this(
        browser = FolderBrowser(LIBRARY_PAGE_SIZE, readRoot = { library.browseRoot(providers.names.first { it != ProviderNames.NONE }) }, pagesOf = library::folderPages),
        providerChanges = providers.names.filter { it != ProviderNames.NONE },
        sessionState = session.state,
        storedSelected = preferences.of(accountId).browsesFolders,
        storeSelected = { preferences.update(accountId) { it.withFolders() } },
    )

    private val selected = MutableStateFlow(storedSelected)

    /* The tab that was open last shows at once, before the server has said that any provider has folders. */
    val tab: StateFlow<BrowseTab> = combine(browser.offered, selected, browser.place) { offered, selected, place -> BrowseTab(offered ?: selected, selected && offered != false, place) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, BrowseTab(offered = storedSelected, selected = storedSelected))

    init {
        viewModelScope.launch { browser.offered.collect { if (it == false) leave() } }
        viewModelScope.launch { providerChanges.collectLatest { browser.refresh() } }
        viewModelScope.launch {
            sessionState.newConnections().collectLatest {
                browser.refresh()
                browser.retryFailed()
            }
        }
    }

    fun select() {
        selected.value = true
        storeSelected()
    }

    fun leave() {
        selected.value = false
    }

    fun open(folder: MediaItem) {
        if (browser.open(folder)) loadMore()
    }

    fun up() = browser.up()

    fun loadMore() {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { browser.loadMore() }
    }
}
