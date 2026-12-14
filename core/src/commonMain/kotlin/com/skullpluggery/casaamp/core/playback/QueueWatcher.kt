package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val QUEUE_PAGE_SIZE = 500

data class QueueList(val queueId: String, val items: List<QueueItem>, val total: Int, val currentItemId: String?)

private data class LoadedQueue(val queueId: String, val items: List<QueueItem>)

/* Pages in the items of the watched queue: from the start until the current item is covered,
   more on request, and again from the start whenever the server reports its items changed. */
internal class QueueWatcher(
    private val queues: QueuesRepository,
    queueId: Flow<String?>,
    readySeq: Flow<Int>,
    private val scope: CoroutineScope,
) {
    private val watching = MutableStateFlow(false)
    private val loaded = MutableStateFlow<LoadedQueue?>(null)
    private val loading = Mutex()

    val list: StateFlow<QueueList?> = combine(loaded, queues.queues) { page, queueMap ->
        page?.let {
            val queue = queueMap[it.queueId]
            QueueList(it.queueId, it.items, queue?.itemCount ?: it.items.size, queue?.currentItem?.queueItemId)
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch {
            combine(watching, queueId, readySeq) { watch, id, seq -> (if (watch) id else null) to seq }
                .distinctUntilChanged()
                .collectLatest { (id) -> watchItems(id) }
        }
    }

    fun watch(watching: Boolean) {
        this.watching.value = watching
    }

    fun loadMore() {
        if (!watching.value) return
        scope.launch {
            loading.withLock {
                val current = loaded.value ?: return@withLock
                val total = queues.queues.value[current.queueId]?.itemCount ?: return@withLock
                if (current.items.size >= total) return@withLock
                val page = fetchPage(current.queueId, current.items.size) ?: return@withLock
                loaded.compareAndSet(current, current.copy(items = (current.items + page).distinctBy { it.queueItemId }))
            }
        }
    }

    private suspend fun watchItems(queueId: String?) {
        if (queueId == null) {
            loaded.value = null
            return
        }
        if (loaded.value?.queueId != queueId) loaded.value = null
        merge(flowOf(queueId), queues.itemsChanged.filter { it == queueId }).collectLatest { reload(queueId) }
    }

    private suspend fun reload(queueId: String) = loading.withLock {
        val alreadyLoaded = loaded.value?.takeIf { it.queueId == queueId }?.items?.size ?: 0
        val currentIndex = queues.queues.value[queueId]?.currentIndex ?: 0
        val wanted = maxOf(alreadyLoaded, currentIndex + 1)
        val items = mutableListOf<QueueItem>()
        do {
            val page = fetchPage(queueId, items.size) ?: return@withLock
            items += page
        } while (page.size == QUEUE_PAGE_SIZE && items.size < wanted)
        loaded.value = LoadedQueue(queueId, items.distinctBy { it.queueItemId })
    }

    private suspend fun fetchPage(queueId: String, offset: Int): List<QueueItem>? = try {
        queues.items(queueId, offset, QUEUE_PAGE_SIZE)
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }
}
