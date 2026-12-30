package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.defaultPlayOption
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.awaitWorking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds

/* A car wants its lists within ten seconds, and is to be told by then why there are none. */
private val connectionWait = 7.seconds

/* This device's own player connects only once the car, or something asked for there, wants it. */
private val ownPlayerWait = 10.seconds

enum class CarTrouble { SIGNED_OUT, NOT_CONNECTED, NOT_ON_THIS_DEVICE, PLAYS_WITH_OTHERS, NOTHING_FOUND, FAILED }

class CarTroubleException(val trouble: CarTrouble) : Exception(trouble.name)

sealed interface CarAsk {
    /* `shuffled` is for a page as a whole. */
    data class Item(val node: CarNode, val shuffled: Boolean = false) : CarAsk

    /* `wanted` is the kind of thing the car heard asked for, where it knows. Without words, anything will do. */
    data class Spoken(val query: String, val wanted: MediaType? = null) : CarAsk
}

/* What a car does: list, search and play, on this device alone (see `carMoveOf`). */
class CarPlayback(
    private val session: MaSession,
    private val players: PlayersRepository,
    private val speaker: SelectedSpeaker,
    private val catalog: CarCatalog,
    private val verify: suspend () -> Boolean,
    private val scope: CoroutineScope,
) {
    @Volatile private var starts: Job? = null

    private val _asked = MutableStateFlow(false)

    /* Whether something was asked for that this device's own player is needed for. */
    val asked: StateFlow<Boolean> = _asked.asStateFlow()

    private val _starting = MutableStateFlow<CarNode.Play?>(null)

    /* What was chosen and is not heard yet, where its name is known. */
    val starting: StateFlow<CarNode.Play?> = _starting.asStateFlow()

    private val _troubles = MutableSharedFlow<CarTrouble>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val troubles: SharedFlow<CarTrouble> = _troubles.asSharedFlow()

    /** Throws a [CarTroubleException] where there is no list. */
    suspend fun children(of: CarNode.Folder): List<CarItem> = if (of == CarNode.Root) catalog.children(of) else connected { catalog.children(of) }

    /** Throws a [CarTroubleException] when it could not be searched for. */
    suspend fun search(query: String): List<CarItem> = connected { carResultsOf(catalog.search(query)) }

    /* The last one counts: what was asked for before it is no longer waited for. */
    fun start(ask: CarAsk) = begin((ask as? CarAsk.Item)?.node as? CarNode.Play) { ownId ->
        val node = when {
            ask is CarAsk.Item -> ask.node
            ask is CarAsk.Spoken && ask.query.isNotBlank() -> found(ask)
            else -> null
        }
        if (node == null) goOnOrSuggest(ownId) else play(node, ownId, shuffled = (ask as? CarAsk.Item)?.shuffled == true)
    }

    /** Goes on with what this device played last. */
    fun resume() = begin(null, ::goOnOrSuggest)

    /** Also gives up what was asked for and is not heard yet. */
    fun pause(): Job {
        starts?.cancel()
        return act(CarAct.PAUSE) { speaker.pauseOwn() }
    }

    /** A step, a seek or a change of the order. */
    fun change(command: suspend SelectedSpeaker.() -> Unit) = act(CarAct.CHANGE) { speaker.command() }

    fun moveFor(act: CarAct): CarMove = carMoveOf(act, speaker.ownPlayerId.value, players.players.value)

    private fun act(act: CarAct, go: suspend () -> Unit): Job = scope.launch {
        telling {
            connected {
                when (moveFor(act)) {
                    CarMove.GO -> go()
                    CarMove.LEAVE, CarMove.ALONE -> {
                        leaveOthers()
                        if (speaker.ownNowPlaying.value?.isPlaying == true) go()
                    }
                    CarMove.REFUSE -> throw CarTroubleException(CarTrouble.PLAYS_WITH_OTHERS)
                    CarMove.UNAVAILABLE -> if (act != CarAct.PAUSE) throw CarTroubleException(CarTrouble.NOT_ON_THIS_DEVICE)
                }
            }
        }
    }

    private fun begin(shown: CarNode.Play?, play: suspend (ownId: String) -> Unit): Job {
        starts?.cancel()
        _asked.value = true
        _starting.value = shown
        val job = scope.launch(start = CoroutineStart.LAZY) {
            telling {
                connected {
                    val ownId = ownPlayer()
                    if (moveFor(CarAct.START) == CarMove.ALONE) leaveOthers()
                    play(ownId)
                }
            }
        }
        starts = job
        /* Not in a `finally`: one that is given up before it runs has none. */
        job.invokeOnCompletion {
            if (starts == job) {
                _asked.value = false
                _starting.value = null
            }
        }
        job.start()
        return job
    }

    private suspend fun telling(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CarTroubleException) {
            _troubles.emit(e.trouble)
        }
    }

    private suspend fun <T> connected(block: suspend () -> T): T {
        if (session.state.value is SessionState.SignedOut) throw CarTroubleException(CarTrouble.SIGNED_OUT)
        val state = withTimeoutOrNull(connectionWait) {
            session.state.awaitWorking(verify)
            session.state.first { it !is SessionState.Connecting }
        }
        when (state) {
            null -> throw CarTroubleException(CarTrouble.NOT_CONNECTED)
            is SessionState.SignedOut -> throw CarTroubleException(CarTrouble.SIGNED_OUT)
            else -> Unit
        }
        return try {
            block()
        } catch (_: NotConnectedException) {
            throw CarTroubleException(CarTrouble.NOT_CONNECTED)
        } catch (_: MaException) {
            throw CarTroubleException(CarTrouble.FAILED)
        }
    }

    private suspend fun ownPlayer(): String = withTimeoutOrNull(ownPlayerWait) {
        speaker.live.first { it }
        combine(speaker.ownPlayerId, speaker.ownDisabled, players.players) { ownId, disabled, all ->
            if (disabled) throw CarTroubleException(CarTrouble.NOT_ON_THIS_DEVICE)
            ownId?.takeIf { all.any { player -> player.playerId == it && player.available } }
        }.filterNotNull().first()
    } ?: throw CarTroubleException(CarTrouble.NOT_ON_THIS_DEVICE)

    private suspend fun leaveOthers() {
        if (!speaker.leaveOthers()) throw CarTroubleException(CarTrouble.PLAYS_WITH_OTHERS)
    }

    private suspend fun found(ask: CarAsk.Spoken): CarNode =
        spokenPick(catalog.search(ask.query), ask.query, ask.wanted)?.let(::carItemOf)?.node?.also { _starting.value = it as? CarNode.Play }
            ?: throw CarTroubleException(CarTrouble.NOTHING_FOUND)

    private suspend fun goOnOrSuggest(ownId: String) {
        val own = speaker.tapSpeaker(ownId)
        if (own?.isPlaying == true) return
        if (own?.holdsMusic == true) return speaker.playOwn()
        play(catalog.children(CarNode.Home).firstOrNull()?.node ?: throw CarTroubleException(CarTrouble.NOTHING_FOUND), ownId)
    }

    private suspend fun play(node: CarNode, ownId: String, shuffled: Boolean = false) {
        val started = when (node) {
            is CarNode.Play -> {
                val page = node.page
                if (page == null) playAlone(node.uri, node.type, ownId) else speaker.playOnPage(page.type, page.uri, node.uri, on = ownId) { catalog.listedOn(page) }
            }
            is CarNode.Page -> speaker.playMedia(listOf(node.uri), PlayOption.REPLACE, shuffled = shuffled, on = ownId)
            is CarNode.Kind, CarNode.Home, CarNode.Library, CarNode.Root -> throw CarTroubleException(CarTrouble.NOTHING_FOUND)
        }
        if (!started) throw CarTroubleException(CarTrouble.NOT_ON_THIS_DEVICE)
    }

    private suspend fun playAlone(uri: String, type: MediaType, ownId: String) = speaker.playMedia(listOf(uri), defaultPlayOption(type), on = ownId)
}
