package com.skullpluggery.casaamp.car

import androidx.media3.common.Player
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.car.CarAct
import com.skullpluggery.casaamp.core.car.CarAsk
import com.skullpluggery.casaamp.core.car.CarItem
import com.skullpluggery.casaamp.core.car.CarNode
import com.skullpluggery.casaamp.core.car.CarTrouble
import com.skullpluggery.casaamp.core.car.carTabs
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val FOCUS = "android.intent.extra.focus"

class CarTreeTest {
    private val list = List(250) { it }

    @Test
    fun aCarGetsAListAsOnePage() = assertEquals(list, list.pageOf(0, Int.MAX_VALUE))

    @Test
    fun aBrowserThatKnowsPagesGetsThem() {
        assertEquals((100..199).toList(), list.pageOf(1, 100))
        assertEquals((200..249).toList(), list.pageOf(2, 100))
        listOf(3 to 100, 1 to Int.MAX_VALUE, Int.MAX_VALUE to Int.MAX_VALUE).forEach { (page, size) -> assertEquals(emptyList(), list.pageOf(page, size)) }
    }

    @Test
    fun wordsWithoutAKindAreAllSearchedFor() =
        assertEquals(CarAsk.Spoken("neon rain by the lanterns"), spokenAsk("neon rain by the lanterns") { null })

    @Test
    fun anAssistantNamesWhatItHeard() {
        val album = mapOf(FOCUS to "vnd.android.cursor.item/album", "android.intent.extra.album" to "Midnight Avenue")
        assertEquals(CarAsk.Spoken("Midnight Avenue", MediaType.ALBUM), spokenAsk("midnight avenue the lanterns", album::get))
        val artist = mapOf(FOCUS to "vnd.android.cursor.item/artist")
        assertEquals(CarAsk.Spoken("the lanterns", MediaType.ARTIST), spokenAsk("the lanterns", artist::get), "without the name every word counts")
        assertEquals(CarAsk.Spoken("something"), spokenAsk("something", mapOf(FOCUS to "vnd.android.cursor.item/*")::get))
    }

    @Test
    fun onlyWhatChangesTheMusicLooksAtTheSpeakers() {
        assertEquals(CarAct.PAUSE, actOf(Player.COMMAND_PLAY_PAUSE, playing = true))
        assertNull(actOf(Player.COMMAND_PLAY_PAUSE, playing = false))
        assertEquals(CarAct.CHANGE, actOf(Player.COMMAND_SEEK_TO_NEXT, playing = true))
        assertNull(actOf(Player.COMMAND_SET_MEDIA_ITEM, playing = true))
    }

    @Test
    fun aHeadingHasTilesOrRowsButNotBoth() {
        val album = CarItem(CarNode.Page(MediaType.ALBUM, "3", "library", "library://album/3", "Hollow Gardens"), "Hollow Gardens")
        val track = CarItem(CarNode.Play("library://track/1", MediaType.TRACK, "Neon Rain"), "Neon Rain")
        val shelves = listOf(track to "Recent", album to "Recent", track to "Tracks", album to null, track to null)
        val names = shelves.map { it.second }.iterator()
        val blocks = blocksOf(shelves.map { it.first }) { names.next() }
        assertEquals(listOf("Recent" to true, "Tracks" to false, null to true, null to false), blocks.map { it.heading to it.tiles })
        assertEquals(listOf(track, album), blocks.first().items)
    }

    @Test
    fun everyTabHasAnIconAndEveryTroubleItsWords() {
        carTabs.forEach { assertNotNull(iconOf(it)) }
        assertEquals(R.drawable.ic_car_more, iconOf(CarNode.Kind(LibraryKind.ALBUMS, from = 100)))
        assertEquals(CarTrouble.entries.size, CarTrouble.entries.map { it.message }.distinct().size)
    }
}
