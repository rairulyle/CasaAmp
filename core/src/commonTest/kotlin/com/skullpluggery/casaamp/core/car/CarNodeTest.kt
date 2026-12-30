package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.image.Placeholder
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CarNodeTest {
    private val page = CarNode.Page(MediaType.PLAYLIST, "8", "library", "library://playlist/8", "Late \"Drives\" 🌙", from = 100)

    @Test fun everyPlaceIsFoundAgainByItsId() {
        listOf(
            CarNode.Root, CarNode.Home, CarNode.Library, CarNode.Kind(LibraryKind.ALBUMS, 200), page,
            CarNode.Play("library://track/1", MediaType.TRACK, "Neon Rain", "The Lanterns", page),
        ).forEach { assertEquals(it, CarNode.of(it.id)) }
    }

    @Test fun anotherAppsIdIsNoPlace() {
        listOf("", "/", "library://track/1", "{}", "{\"at\":\"elsewhere\"}").forEach { assertNull(CarNode.of(it), it) }
    }

    @Test fun whatHasNoPictureTellsItsKind() {
        assertEquals(Placeholder.PLAYLIST, CarItem(page).placeholder)
        assertEquals(Placeholder.RADIO, CarItem(CarNode.Play("library://radio/1", MediaType.RADIO, "Quillfield FM")).placeholder)
        assertEquals(Placeholder.MUSIC, CarItem(CarNode.Home).placeholder)
    }

    @Test fun aCarHasRoomForFourTabsThatOnlyOpen() {
        assertTrue(carTabs.size in 1..4)
        carTabs.forEach { assertIs<CarNode.Folder>(it) }
    }
}
