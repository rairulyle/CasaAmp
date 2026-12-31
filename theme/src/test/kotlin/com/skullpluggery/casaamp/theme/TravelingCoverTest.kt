package com.skullpluggery.casaamp.theme

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.skullpluggery.casaamp.core.image.Placeholder
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals

class TravelingCoverTest {
    @Test
    fun itTurnsTheShortWay() = listOf(0f to 0f, 90f to 90f, 180f to 180f, 270f to -90f, 350f to -10f, -20f to -20f).forEach { (turned, short) -> assertEquals(short, shortTurn(turned)) }

    @Test
    fun itMeltsAndTurnsOnlyNearItsPlace() = assertEquals(listOf(0f, 0f, 0.5f, 1f), listOf(0f, 0.5f, 0.75f, 1f).map(::partThere))

    private val colors = casaColors(artworkPalette(0xFF336699.toInt()))
    private val bar = CoverLook(corner = { 8f })
    private val places = listOf(CoverLook.stage(CoverPlace(1f, 0.6f)), CoverLook.stage(CoverPlace(0.5f, 1f)), CoverLook.label(turned = { 30f }))

    /* What is drawn on the way: the names of the canvas's calls. */
    private fun drawn(pictures: CoverPictures, to: CoverLook, far: Float): List<String> {
        val calls = mutableListOf<String>()
        val canvas = Proxy.newProxyInstance(Canvas::class.java.classLoader, arrayOf(Canvas::class.java)) { _, method, _ ->
            calls += method.name.substringBefore('-')
            null
        } as Canvas
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, canvas, Size(300f, 300f)) { drawTraveling(pictures, bar, to, far, colors, Metals(colors)) }
        return calls
    }

    @Test
    fun aCoverThatIsMissingTravelsAsThePlaceholderOfItsKind() = Placeholder.entries.forEach { missing ->
        val pictures = CoverPictures().apply { has(null, missing, null, null, crossfade = false) }
        places.forEach { place ->
            listOf(0f, 0.5f, 1f).forEach { far -> assertEquals(missing.icon.fills.size, drawn(pictures, place, far).count { it == "drawPath" }, "$missing at $far") }
        }
    }

    @Test
    fun thePlaceholderStaysUntilThePictureIsThere() {
        val pictures = CoverPictures().apply { has(null, Placeholder.RADIO, null, null, crossfade = false) }
        pictures.has("a", Placeholder.MUSIC, picture(), null, crossfade = true)
        val calls = drawn(pictures, places.first(), far = 0.5f)
        assertEquals(Placeholder.RADIO.icon.fills.size, calls.count { it == "drawPath" })
    }

    @Test
    fun aPictureTravelsWithoutAnIcon() {
        val pictures = CoverPictures().apply { has("a", Placeholder.MUSIC, picture(), null, crossfade = false) }
        places.forEach { place -> listOf(0f, 0.5f, 1f).forEach { far -> drawn(pictures, place, far).let { calls -> assertEquals(0 to 1, calls.count { it == "drawPath" } to calls.count { it.startsWith("drawImage") }) } } }
    }
}
