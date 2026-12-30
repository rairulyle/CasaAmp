/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 079c5e5d62fab52bf21e2bcc5acfa12a40e1fb75, directory app/src/main/kotlin/com/mochyy/mochymusic/car/, files screens/CarNowPlayingScreen.kt and screens/CarLyricsScreen.kt (the way into the lyrics from the car's player, and the words as a list whose sung line has a mark and that a press moves the song to),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026: the words, their timing and which
 * line is sung come from CasaAmp's core, and the line on the player is off until it is chosen.
 */
package com.skullpluggery.casaamp.car

import androidx.car.app.Screen
import androidx.car.app.media.model.MediaPlaybackTemplate
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.car.CarSong
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/* The car draws its own player from the media session. */
internal class CarNowPlayingScreen(private val app: CarApp) : Screen(app.carContext) {
    override fun onGetTemplate(): Template {
        val lyrics = Action.Builder()
            .setIcon(app.icon(R.drawable.ic_car_lyrics))
            .setTitle(carContext.getString(R.string.car_lyrics))
            .setOnClickListener { app.push(CarLyricsScreen(app)) }
            .build()
        return MediaPlaybackTemplate.Builder()
            .setHeader(Header.Builder().setStartHeaderAction(Action.BACK).addEndHeaderAction(lyrics).build())
            .build()
    }
}

internal class CarLyricsScreen(private val app: CarApp) : Screen(app.carContext) {
    private var song: CarSong? = null
    private var known = false
    private var sung: Int? = null

    private val sungIcon: CarIcon by lazy {
        CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_sung)).setTint(CarColor.PRIMARY).build()
    }

    init {
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { app.lyrics.song.collectLatest(::follow) } }
    }

    /* A car counts another list as another step, so the words of the next song come on a screen of their own. */
    private suspend fun follow(next: CarSong?) {
        val before = song
        if (known && before?.track != next?.track) return app.replace(this, CarLyricsScreen(app))
        if (next != null && next.lyrics == null) return
        song = next
        known = true
        if (next == null) return invalidate()
        app.lyrics.sungRow(next).collect {
            sung = it
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val header = Header.Builder()
            .setStartHeaderAction(Action.BACK)
            .setTitle(song?.title?.ifBlank { null } ?: carContext.getString(R.string.car_lyrics))
            .addEndHeaderAction(onPlayer())
            .build()
        val template = ListTemplate.Builder().setHeader(header)
        if (!known) return template.setLoading(true).build()
        val list = ItemList.Builder().setNoItemsMessage(carContext.getString(R.string.lyrics_none))
        song?.let { shown -> shown.rows.take(app.rowLimit).forEachIndexed { row, words -> list.addItem(rowOf(shown, row, words)) } }
        return template.setSingleList(list.build()).build()
    }

    private fun rowOf(shown: CarSong, row: Int, words: String): Row = Row.Builder()
        .setTitle(words)
        .apply { if (row == sung) setImage(sungIcon, Row.IMAGE_TYPE_ICON) }
        .apply { if (shown.isTimed) setOnClickListener { app.playback.change { seekOwn(shown.seekSeconds(row)) } } }
        .build()

    private fun onPlayer(): Action = Action.Builder()
        .setIcon(app.icon(R.drawable.ic_car_lyrics))
        .setTitle(carContext.getString(R.string.car_lyrics_on_player))
        .setOnClickListener {
            val on = !app.preferences.lyricsInCar.value
            app.preferences.setLyricsInCar(on)
            app.toast(if (on) R.string.lyrics_on else R.string.lyrics_off)
        }
        .build()
}
