package com.skullpluggery.casaamp.car

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.skullpluggery.casaamp.MainActivity
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.car.CarAct
import com.skullpluggery.casaamp.core.car.CarButton
import com.skullpluggery.casaamp.core.car.CarItem
import com.skullpluggery.casaamp.core.car.CarMove
import com.skullpluggery.casaamp.core.car.CarNode
import com.skullpluggery.casaamp.core.car.CarPlayback
import com.skullpluggery.casaamp.core.car.CarTrouble
import com.skullpluggery.casaamp.core.car.CarTroubleException
import com.skullpluggery.casaamp.core.car.outdates
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.Outdated
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.playback.skipSeconds
import com.skullpluggery.casaamp.playback.playbackLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val LIKE = "com.skullpluggery.casaamp.LIKE"
private const val SHUFFLE = "com.skullpluggery.casaamp.SHUFFLE"
private const val REPEAT = "com.skullpluggery.casaamp.REPEAT"
private const val SKIP_BACK = "com.skullpluggery.casaamp.SKIP_BACK"
private const val SKIP_FORWARD = "com.skullpluggery.casaamp.SKIP_FORWARD"

private val customCommands by lazy { listOf(LIKE, SHUFFLE, REPEAT, SKIP_BACK, SKIP_FORWARD).map { SessionCommand(it, Bundle.EMPTY) } }

internal const val ANDROID_AUTO = "com.google.android.projection.gearhead"

/* Android Auto, and the assistants that play by voice. */
private val carPackages = setOf(
    ANDROID_AUTO, "com.google.android.googlequicksearchbox", "com.google.android.carassistant",
)

/* A name alone proves nothing: it has to be the caller's own, and that of an app that came with the device. */
internal fun isCarApp(name: String, packagesOfCaller: () -> List<String>, isSystemApp: (String) -> Boolean): Boolean =
    name in carPackages && name in packagesOfCaller() && isSystemApp(name)

private val steps = setOf(
    Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
    Player.COMMAND_SEEK_FORWARD, Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
)

private const val OPENED_KEPT = 20

private val log = playbackLog("Car")

/* What the media session gives to a car: the lists, the search and the plays. Everything else that holds the session, such as
   the notification, the media keys and a watch, goes to the player as before. */
@OptIn(UnstableApi::class)
internal class CarSessionCallback(
    private val context: Context,
    private val car: CarPlayback,
    private val tree: CarTree,
    private val ids: CarIds,
    private val fromCar: (ControllerInfo) -> Boolean,
    private val toggleLike: suspend () -> Unit,
    private val scope: CoroutineScope,
) : MediaLibrarySession.Callback {
    /* What cars have open or came through, the last of it at the end. */
    private val opened = LinkedHashSet<CarNode.Folder>()

    /** By the ids of the lists. */
    fun outdatedBy(change: LibraryChange): Map<String, Outdated> = opened.associate { ids.idOf(it) to change.outdates(it) }.filterValues { it != Outdated.NO }

    private var lastSearch: Pair<String, List<CarItem>>? = null

    /* Only since a car can bind the service can any app: one that may not control media gets nothing, as before. */
    override fun onConnectAsync(session: MediaSession, controller: ControllerInfo): ListenableFuture<ConnectionResult> {
        if (!controller.isTrusted && !isCar(controller)) {
            log.i { "refused an app that may not control media" }
            return Futures.immediateFuture(ConnectionResult.reject())
        }
        return Futures.immediateFuture(
            ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().addSessionCommands(customCommands).build())
                .setAvailablePlayerCommands(ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                .build(),
        )
    }

    private fun isCar(controller: ControllerInfo): Boolean = isCarApp(
        controller.packageName,
        packagesOfCaller = { context.packageManager.getPackagesForUid(controller.uid).orEmpty().toList() },
        isSystemApp = { name ->
            try {
                context.packageManager.getApplicationInfo(name, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        },
    )

    /* A play and a pause are one command here, so the player looks after those, which knows which one it is. */
    override fun onPlayerCommandRequest(session: MediaSession, controller: ControllerInfo, playerCommand: Int): Int {
        if (playerCommand !in steps || !fromCar(controller) || car.moveFor(CarAct.CHANGE) == CarMove.GO) return SessionResult.RESULT_SUCCESS
        car.change {}
        return SessionResult.RESULT_INFO_SKIPPED
    }

    override fun onCustomCommand(session: MediaSession, controller: ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
        when (customCommand.customAction) {
            LIKE -> scope.launch { toggleLike() }
            SHUFFLE -> car.change { toggleShuffleOwn() }
            REPEAT -> car.change { cycleRepeatOwn() }
            SKIP_BACK -> car.change { skipOwn(-ownNowPlaying.value.skipSeconds) }
            SKIP_FORWARD -> car.change { skipOwn(ownNowPlaying.value.skipSeconds) }
            else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val chosen = mediaItems.getOrNull(startIndex.coerceAtLeast(0))?.takeIf { askOf(it, ids) != null }
            ?: return Futures.immediateFailedFuture(UnsupportedOperationException())
        return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(listOf(chosen), 0, 0))
    }

    override fun onGetLibraryRoot(session: MediaLibrarySession, browser: ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(tree.root(), LibraryParams.Builder().setExtras(tree.styles()).build()))

    override fun onGetItem(session: MediaLibrarySession, browser: ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(ids.nodeOf(mediaId)?.let { LibraryResult.ofItem(tree.itemOf(it), null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val node = ids.nodeOf(parentId) as? CarNode.Folder ?: return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
        opened -= node
        opened += node
        if (opened.size > OPENED_KEPT) opened -= opened.first()
        return scope.listed(node, params) { tree.itemsOf(car.children(node)).pageOf(page, pageSize) }
    }

    override fun onSearch(session: MediaLibrarySession, browser: ControllerInfo, query: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> {
        scope.launch {
            val found = try {
                car.search(query)
            } catch (e: CarTroubleException) {
                tell(session, e.trouble)
                emptyList()
            }
            lastSearch = query to found
            session.notifySearchResultChanged(browser, query, found.size, params)
        }
        return Futures.immediateFuture(LibraryResult.ofVoid(params))
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.listed(CarNode.Library, params) {
        val found = lastSearch?.takeIf { it.first == query }?.second ?: car.search(query).also { lastSearch = query to it }
        tree.itemsOf(found).pageOf(page, pageSize)
    }

    private fun CoroutineScope.listed(node: CarNode, params: LibraryParams?, list: suspend () -> List<MediaItem>): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        val job = launch {
            val result = try {
                LibraryResult.ofItemList(list(), params)
            } catch (e: CarTroubleException) {
                log.i { "a list failed: ${e.trouble}" }
                if (e.trouble == CarTrouble.SIGNED_OUT) LibraryResult.ofError(errorOf(e.trouble)) else LibraryResult.ofItemList(listOf(tree.retryItem(node, e.trouble)), params)
            } catch (e: CancellationException) {
                future.cancel(false)
                throw e
            }
            future.set(result)
        }
        future.addListener({ if (future.isCancelled) job.cancel() }, Runnable::run)
        return future
    }

    fun tell(session: MediaSession, trouble: CarTrouble) {
        log.i { "told the car: $trouble" }
        val error = errorOf(trouble)
        session.connectedControllers.forEach { session.sendError(it, error) }
    }

    private fun errorOf(trouble: CarTrouble) = SessionError(
        if (trouble == CarTrouble.SIGNED_OUT) SessionError.ERROR_SESSION_AUTHENTICATION_EXPIRED else SessionError.ERROR_INVALID_STATE,
        context.getString(trouble.message),
        Bundle().apply {
            putString(MediaConstants.EXTRAS_KEY_ERROR_RESOLUTION_ACTION_LABEL_COMPAT, context.getString(R.string.car_open_app))
            putParcelable(
                MediaConstants.EXTRAS_KEY_ERROR_RESOLUTION_ACTION_INTENT_COMPAT,
                PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
        },
    )
}

@OptIn(UnstableApi::class)
internal fun buttonOf(context: Context, button: CarButton): CommandButton {
    val (icon, command, label) = when (button) {
        CarButton.SkipBack -> Triple(CommandButton.ICON_SKIP_BACK_30, SKIP_BACK, R.string.action_skip_back)
        CarButton.SkipForward -> Triple(CommandButton.ICON_SKIP_FORWARD_30, SKIP_FORWARD, R.string.action_skip_forward)
        is CarButton.Like ->
            if (button.liked) Triple(CommandButton.ICON_HEART_FILLED, LIKE, R.string.action_liked) else Triple(CommandButton.ICON_HEART_UNFILLED, LIKE, R.string.action_like)
        is CarButton.Shuffle ->
            if (button.on) Triple(CommandButton.ICON_SHUFFLE_ON, SHUFFLE, R.string.shuffle_on) else Triple(CommandButton.ICON_SHUFFLE_OFF, SHUFFLE, R.string.shuffle_off)
        is CarButton.Repeat -> when (button.mode) {
            RepeatMode.ONE -> Triple(CommandButton.ICON_REPEAT_ONE, REPEAT, R.string.repeat_one)
            RepeatMode.ALL -> Triple(CommandButton.ICON_REPEAT_ALL, REPEAT, R.string.repeat_all)
            RepeatMode.OFF, RepeatMode.UNKNOWN -> Triple(CommandButton.ICON_REPEAT_OFF, REPEAT, R.string.repeat_off)
        }
    }
    return CommandButton.Builder(icon).setSessionCommand(SessionCommand(command, Bundle.EMPTY)).setDisplayName(context.getString(label)).setSlots(CommandButton.SLOT_OVERFLOW).build()
}
