package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val QUEUE_PAGE_SIZE = 500

data class QueueList(
    val queueId: String?,
    val items: List<QueueItem>,
    val total: Int,
    val currentItemId: String?,
    val failed: Boolean = false,
    val autoplay: Autoplay? = null,
) {
    /* Where the tracks begin that Autoplay added and that are still to play. */
    val autoplayedFrom: Int? get() = autoplay?.at?.takeIf { it < items.size }
}

/* `toEnd`: the server had no more than these when they were read. */
private data class LoadedQueue(val queueId: String?, val items: List<QueueItem>, val failed: Boolean = false, val toEnd: Boolean = false)

internal class QueueWatcher(
    private val queues: QueuesRepository,
    queueId: Flow<String?>,
    readySeq: Flow<Int>,
    private val scope: CoroutineScope,
) {
    private val watching = MutableStateFlow(false)
    private val loaded = MutableStateFlow<LoadedQueue?>(null)
    private val loading = Mutex()
    private val loadingMore = Mutex()
    private val reloads = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val list: StateFlow<QueueList?> = combine(loaded, queues.queues) { page, queueMap ->
        page?.let {
            val queue = it.queueId?.let(queueMap::get)
            val total = queue?.itemCount ?: it.items.size
            val autoplay = autoplayOf(queue, it.items, toEnd = it.toEnd || it.items.size >= total)
            QueueList(it.queueId, it.items, total, queue?.currentItem?.queueItemId, it.failed, autoplay)
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch {
            combine(watching, queueId, readySeq) { watch, id, seq -> Triple(watch, id, seq) }
                .distinctUntilChanged()
                .collectLatest { (watch, id) -> if (watch) watchItems(id) else loaded.value = null }
        }
    }

    fun watch(watching: Boolean) {
        this.watching.value = watching
    }

    fun loadMore() {
        if (!watching.value || !loadingMore.tryLock()) return
        scope.launch {
            try {
                loading.withLock { loadNextPage() }
            } finally {
                loadingMore.unlock()
            }
        }
    }

    private suspend fun loadNextPage() {
        val current = loaded.value ?: return
        val queueId = current.queueId ?: return
        val total = queues.queues.value[queueId]?.itemCount ?: return
        if (current.items.size >= total) return
        val page = fetchPage(queueId, current.items.size)
        val next = if (page == null) {
            current.copy(failed = true)
        } else {
            LoadedQueue(queueId, (current.items + page).distinctBy { it.queueItemId }, toEnd = page.size < QUEUE_PAGE_SIZE)
        }
        loaded.compareAndSet(current, next)
    }

    fun retry() {
        val current = loaded.value?.takeIf { it.failed } ?: return
        if (current.items.isEmpty()) reloads.tryEmit(Unit) else loadMore()
    }

    private suspend fun watchItems(queueId: String?) {
        if (queueId == null) {
            loaded.value = LoadedQueue(null, emptyList())
            return
        }
        if (loaded.value?.queueId != queueId) loaded.value = null
        merge(flowOf(Unit), queues.itemsChanged.filter { it == queueId }.map {}, reloads).collectLatest { reload(queueId) }
    }

    private suspend fun reload(queueId: String) = loading.withLock {
        val previous = loaded.value?.takeIf { it.queueId == queueId }
        val currentIndex = queues.queues.value[queueId]?.currentIndex ?: 0
        val wanted = maxOf(previous?.items?.size ?: 0, currentIndex + 1)
        val items = mutableListOf<QueueItem>()
        var toEnd: Boolean
        do {
            val page = fetchPage(queueId, items.size)
            if (page == null) {
                loaded.value = (previous ?: LoadedQueue(queueId, emptyList())).copy(failed = true)
                return@withLock
            }
            items += page
            toEnd = page.size < QUEUE_PAGE_SIZE
        } while (!toEnd && items.size < wanted)
        loaded.value = LoadedQueue(queueId, items.distinctBy { it.queueItemId }, toEnd = toEnd)
    }

    private suspend fun fetchPage(queueId: String, offset: Int): List<QueueItem>? = try {
        queues.items(queueId, offset, QUEUE_PAGE_SIZE)
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }
}
