/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 079c5e5d62fab52bf21e2bcc5acfa12a40e1fb75, directory app/src/main/kotlin/com/mochyy/mochymusic/car/, file CarApp.kt (what the screens of one run share, how the player opens and how deep the screens go),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026: it plays through CasaAmp's core, tells of what goes wrong there, and
 * plays a page as a whole where there is no room left to open it.
 */
package com.skullpluggery.casaamp.car

import android.media.session.MediaSession
import android.support.v4.media.session.MediaSessionCompat
import androidx.annotation.StringRes
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.HostException
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.media.MediaPlaybackManager
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.skullpluggery.casaamp.core.car.CarAsk
import com.skullpluggery.casaamp.core.car.CarLyrics
import com.skullpluggery.casaamp.core.car.CarNode
import com.skullpluggery.casaamp.core.car.CarPlayback
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.playback.PlaybackService
import com.skullpluggery.casaamp.playback.playbackLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/* Android Auto stops at five screens, and the player and its lyrics take two. */
private const val MOST_SCREENS = 5
private const val MOST_BEFORE_PLAYER = 3
private const val ROWS_UNLESS_TOLD = 50
private const val TILES_UNLESS_TOLD = 12
private const val MOST_ITEMS = 100

private val log = playbackLog("Car")

internal class CarApp(
    val carContext: CarContext,
    owner: LifecycleOwner,
    val session: MaSession,
    val playback: CarPlayback,
    val lyrics: CarLyrics,
    val preferences: Preferences,
) {
    val scope = owner.lifecycleScope
    private val screens: ScreenManager get() = carContext.getCarService(ScreenManager::class.java)

    /* The car refuses to show a player before it has the media session. */
    private val playerReady = MutableStateFlow(false)

    val rowLimit: Int by lazy { limit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST, ROWS_UNLESS_TOLD) }
    val tileLimit: Int by lazy { limit(ConstraintManager.CONTENT_LIMIT_TYPE_GRID, TILES_UNLESS_TOLD) }

    fun followSession() {
        scope.launch { PlaybackService.platformToken.filterNotNull().collect(::register) }
        scope.launch { playback.troubles.collect { toast(it.message) } }
    }

    private fun register(token: MediaSession.Token) = try {
        carContext.getCarService(MediaPlaybackManager::class.java).registerMediaPlaybackToken(MediaSessionCompat.Token.fromToken(token))
        playerReady.value = true
    } catch (e: HostException) {
        log.w { "the car did not take the media session: ${e::class.simpleName}" }
    }

    fun play(node: CarNode, shuffled: Boolean = false) {
        playback.start(CarAsk.Item(node, shuffled), alone = true)
        showNowPlaying()
    }

    fun open(node: CarNode.Folder, title: String) {
        if (screens.stackSize < MOST_SCREENS) screens.push(CarListScreen(this, node, title)) else if (node is CarNode.Page) play(node)
    }

    fun push(screen: Screen) {
        if (screens.stackSize < MOST_SCREENS) screens.push(screen)
    }

    /* The car counts another list on the same screen as another step, but not a screen that takes the place of one. */
    fun replace(screen: Screen, next: Screen) {
        if (screens.top !== screen) return
        screens.pop()
        screens.push(next)
    }

    fun showNowPlaying() {
        scope.launch {
            playerReady.first { it }
            val top = screens.top
            if (top is CarNowPlayingScreen || top is CarLyricsScreen) return@launch
            if (screens.stackSize > MOST_BEFORE_PLAYER) screens.popToRoot()
            screens.push(CarNowPlayingScreen(this@CarApp))
        }
    }

    fun toast(@StringRes text: Int) = CarToast.makeText(carContext, text, CarToast.LENGTH_LONG).show()

    private fun limit(type: Int, unlessTold: Int): Int = try {
        carContext.getCarService(ConstraintManager::class.java).getContentLimit(type)
    } catch (_: HostException) {
        unlessTold
    }.coerceIn(1, MOST_ITEMS)
}
