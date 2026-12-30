package com.skullpluggery.casaamp.car

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.car.CarNode
import com.skullpluggery.casaamp.core.car.carTabs
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.playback.isOwnStart
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val AUTO = "com.google.android.projection.gearhead"
private const val BUTTON = "android.intent.action.MEDIA_BUTTON"
private const val CUSTOM = "androidx.media3.session.CUSTOM_NOTIFICATION_ACTION"

class CarAccessTest {
    @Test
    fun anAppThatOnlyCallsItselfACarIsNone() {
        assertTrue(isCarApp(AUTO, { listOf(AUTO) }, { true }))
        assertFalse(isCarApp(AUTO, { listOf("com.example.other") }, { true }), "the name of another app")
        assertFalse(isCarApp(AUTO, { listOf(AUTO) }, { false }), "installed under that name by anyone")
        assertFalse(isCarApp("com.example.other", { listOf("com.example.other") }, { true }))
    }

    @Test
    fun buttonsStartTheServiceOnlyWithThisSessionsAddress() {
        listOf(BUTTON, CUSTOM).forEach { action ->
            assertTrue(isOwnStart(action, "androidx://media3.session/abc", mark = null, sessionId = "abc"))
            listOf(null, "", "androidx://media3.session/", "androidx://media3.session/abd", "androidx://media3.session/abc/x", "https://media3.session/abc")
                .forEach { assertFalse(isOwnStart(action, it, mark = null, sessionId = "abc"), "$action $it") }
        }
    }

    @Test
    fun aStartWithoutThisAppsMarkIsForeign() {
        listOf(null, "", "guess", "true").forEach { mark -> assertFalse(isOwnStart(null, null, mark, "abc"), mark) }
        assertFalse(isOwnStart("androidx.media3.session.MediaLibraryService", "androidx://media3.session/abc", null, "abc"))
    }

    private val secret = CarNode.Play("builtin://radio/https://user:hunter2@radio.example.com/live", MediaType.RADIO, "Night Radio")

    @Test
    fun anIdTellsNothingAndIsFoundAgain() {
        val settings = MapSettings()
        val ids = CarIds(settings)
        val id = ids.idOf(secret)
        listOf("radio", "example", "hunter2", "Night").forEach { word -> assertFalse(id.contains(word) || String(java.util.Base64.getUrlDecoder().decode(id)).contains(word)) }
        assertEquals(id, ids.idOf(secret), "a car knows a list by its id")
        assertEquals(secret, CarIds(settings).nodeOf(id), "after a new start of the app")
        assertEquals(carTabs, carTabs.map { ids.nodeOf(ids.idOf(it)) })
    }

    @Test
    fun anIdFromElsewhereIsNone() {
        val ids = CarIds(MapSettings())
        val id = ids.idOf(secret)
        assertNull(CarIds(MapSettings()).nodeOf(id))
        listOf("", "x", "/", secret.id, id.dropLast(4), id.replaceRange(20, 21, if (id[20] == 'A') "B" else "A")).forEach { assertNull(ids.nodeOf(it), it) }
        assertNotEquals(id, CarIds(MapSettings()).idOf(secret))
    }
}
