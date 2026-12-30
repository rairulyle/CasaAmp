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
import kotlinx.coroutines.flow.Flow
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

/* How long a speaker may take to fill its buffer once the server says that it plays. */
private val soundWait = 10.seconds

enum class CarTrouble { SIGNED_OUT, NOT_CONNECTED, LOCAL_NETWORK_WANTED, NOT_ON_THIS_DEVICE, PLAYS_WITH_OTHERS, PAUSED_WITH_OTHERS, NOTHING_FOUND, FAILED }

class CarTroubleException(val trouble: CarTrouble) : Exception(trouble.name)

sealed interface CarAsk {
    /* `shuffled` is for a page as a whole. */
    data class Item(val node: CarNode, val shuffled: Boolean = false) : CarAsk

    /* `wanted` is the kind of thing the car heard asked for, where it knows. Without words, anything will do. */
    data class Spoken(val query: String, val wanted: MediaType? = null) : CarAsk
}

/* What is asked for from outside the app: a car lists, searches and plays, on this device alone (see `carMoveOf`), and an
   assistant plays, on this device as it stands. */
class CarPlayback(
    private val session: MaSession,
    private val players: PlayersRepository,
    private val speaker: SelectedSpeaker,
    private val catalog: CarCatalog,
    private val verify: suspend () -> Boolean,
    private val soundsHere: Flow<Boolean>,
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

    /* The last one counts: what was asked for before it is no longer waited for. `alone` is for a car: elsewhere this device
       plays as it stands, with the speakers that play along with it. */
    fun start(ask: CarAsk, alone: Boolean) = begin((ask as? CarAsk.Item)?.node as? CarNode.Play) { ownId ->
        val node = when {
            ask is CarAsk.Item -> ask.node
            ask is CarAsk.Spoken && ask.query.isNotBlank() -> found(ask)
            else -> null
        }
        if (node == null) goOnOrSuggest(ownId, alone) else play(node, ownId, alone, shuffled = (ask as? CarAsk.Item)?.shuffled == true)
    }

    /** Goes on with what this device played last. Changes nothing while it plays, or in a group. */
    fun resume(alone: Boolean) = begin(null) { ownId -> goOnOrSuggest(ownId, alone) }

    /** Also gives up what was asked for and is not heard yet. */
    fun pause(alone: Boolean): Job {
        starts?.cancel()
        return if (alone) act(CarAct.PAUSE) { speaker.pauseOwn() } else scope.launch { telling { connected { speaker.pauseOwn() } } }
    }

    /** A play pressed outside the app, of what was `chosen` before it, if anything. False where it is only for this device to go
     *  on. A car sends one by itself when it connects, also while music plays or is on its way: that changes nothing. */
    fun takesPlay(chosen: CarAsk?, inCar: Boolean): Boolean {
        when {
            chosen != null -> start(chosen, alone = inCar)
            asked.value -> Unit
            inCar && moveFor(CarAct.START) != CarMove.GO -> resume(alone = true)
            else -> return false
        }
        return true
    }

    /** A pause pressed outside the app. False where it is only for this device to pause. */
    fun takesPause(inCar: Boolean): Boolean {
        if (!asked.value && !(inCar && moveFor(CarAct.PAUSE) != CarMove.GO)) return false
        pause(alone = inCar)
        return true
    }

    /** A step, a seek or a change of the order, from a car. */
    fun change(command: suspend SelectedSpeaker.() -> Unit) = act(CarAct.CHANGE) { speaker.command() }

    fun moveFor(act: CarAct): CarMove = carMoveOf(act, speaker.ownPlayerId.value, players.players.value)

    private fun act(act: CarAct, go: suspend () -> Unit): Job = scope.launch {
        telling {
            connected {
                when (moveFor(act)) {
                    CarMove.GO -> go()
                    CarMove.LEAVE, CarMove.ALONE -> if (speaker.ownNowPlaying.value?.run { isPlaying || isStarting } == true) leaveOthers()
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
                connected { play(ownPlayer()) }
                /* The server answers before the sound is here, and without being asked for this device would disconnect. */
                withTimeoutOrNull(soundWait) { soundsHere.first { it } }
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
            null -> {
                val refused = (session.state.value as? SessionState.Connecting)?.localNetworkWanted == true
                throw CarTroubleException(if (refused) CarTrouble.LOCAL_NETWORK_WANTED else CarTrouble.NOT_CONNECTED)
            }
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

    /* Android Auto asks for this by itself when it connects. Getting into a car changes nothing at home, so in a group only
       something chosen plays. */
    private suspend fun goOnOrSuggest(ownId: String, alone: Boolean) {
        if (speaker.ownNowPlaying.value?.run { isPlaying || isStarting } == true) return
        if (alone && moveFor(CarAct.START) != CarMove.GO) throw CarTroubleException(CarTrouble.PAUSED_WITH_OTHERS)
        if (speaker.tapSpeaker(ownId)?.holdsMusic == true) return speaker.playOwn()
        play(catalog.children(CarNode.Home).firstOrNull()?.node ?: throw CarTroubleException(CarTrouble.NOTHING_FOUND), ownId, alone)
    }

    private suspend fun play(node: CarNode, ownId: String, alone: Boolean, shuffled: Boolean = false) {
        if (alone) leaveOthers()
        val started = when (node) {
            is CarNode.Play -> {
                val page = node.page
                if (page == null) playItem(node.uri, node.type, ownId) else speaker.playOnPage(page.type, page.uri, node.uri, on = ownId) { catalog.listedOn(page) }
            }
            is CarNode.Page -> speaker.playMedia(listOf(node.uri), PlayOption.REPLACE, shuffled = shuffled, on = ownId)
            is CarNode.Kind, CarNode.Home, CarNode.Library, CarNode.Root -> throw CarTroubleException(CarTrouble.NOTHING_FOUND)
        }
        if (!started) throw CarTroubleException(CarTrouble.NOT_ON_THIS_DEVICE)
    }

    private suspend fun playItem(uri: String, type: MediaType, ownId: String) = speaker.playMedia(listOf(uri), defaultPlayOption(type), on = ownId)
}
