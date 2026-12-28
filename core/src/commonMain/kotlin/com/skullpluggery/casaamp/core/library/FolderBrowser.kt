package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.MediaItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/* Where browsing stands. `names` lead there, the provider's first; none where the providers are listed. `visit` is another
   each time a folder is opened. */
data class BrowsePlace(
    val visit: Int = 0,
    val names: List<String> = emptyList(),
    val page: PagedList.State<MediaItem> = PagedList.State(loading = true),
) {
    val inFolder: Boolean get() = names.isNotEmpty()
}

private class OpenFolder(val visit: Int, val name: String, val pages: PagedList<MediaItem>)

/* The way down through the folders of the music providers. Each folder on it keeps what it has loaded. */
class FolderBrowser(
    private val pageSize: Int,
    private val readRoot: suspend () -> List<MediaItem>,
    private val pagesOf: (path: String) -> suspend (offset: Int, limit: Int) -> Page<MediaItem>,
) {
    private val root = MutableStateFlow(PagedList.State<MediaItem>(loading = true))
    private val folders = MutableStateFlow(emptyList<OpenFolder>())
    private var visits = 0

    /* Whether any provider has folders; null until the server has told. */
    val offered: Flow<Boolean?> = root.map { page -> page.items.isNotEmpty().takeIf { page.endReached } }

    @OptIn(ExperimentalCoroutinesApi::class)
    val place: Flow<BrowsePlace> = combine(root, folders, ::Pair).flatMapLatest { (root, folders) ->
        val open = folders.lastOrNull() ?: return@flatMapLatest flowOf(BrowsePlace(page = root))
        open.pages.state.map { BrowsePlace(open.visit, folders.map(OpenFolder::name), it) }
    }

    /* The providers known already stay when they cannot be read again. */
    suspend fun refresh() {
        root.update { if (it.endReached) it else PagedList.State(loading = true) }
        val providers = attempt { readRoot() }
        root.update { if (providers != null) PagedList.State(providers, endReached = true) else if (it.endReached) it else PagedList.State(failed = true) }
    }

    /* Only from the list that shows: a second press can still reach a row of the one before. */
    fun open(folder: MediaItem): Boolean {
        val path = folder.path ?: return false
        val listed = folders.value.lastOrNull()?.pages?.state?.value?.items ?: root.value.items
        if (folder !in listed) return false
        folders.update { it + OpenFolder(++visits, folder.name, PagedList(pageSize, MediaItem::uri, fetch = pagesOf(path))) }
        return true
    }

    fun up() = folders.update { it.dropLast(1) }

    suspend fun loadMore() {
        val open = folders.value.lastOrNull()
        if (open != null) open.pages.loadShown() else if (root.value.failed) refresh()
    }

    suspend fun retryFailed() = folders.value.map { it.pages }.filter { it.state.value.failed }.forEach { it.loadShown() }
}

/* A page can hold only what the app does not list, such as sound effects: the first that shows something ends it. */
private tailrec suspend fun PagedList<MediaItem>.loadShown() {
    loadMore()
    val page = state.value
    if (page.items.isEmpty() && !page.endReached && !page.failed && !page.loading) loadShown()
}
