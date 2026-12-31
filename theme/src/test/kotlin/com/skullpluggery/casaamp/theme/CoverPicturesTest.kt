package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.ImageBitmap
import com.skullpluggery.casaamp.core.image.Placeholder
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal fun picture(): ImageBitmap = Proxy.newProxyInstance(ImageBitmap::class.java.classLoader, arrayOf(ImageBitmap::class.java)) { proxy, method, args ->
    when (method.name) {
        "getWidth", "getHeight" -> 100
        "equals" -> proxy === args[0]
        "hashCode" -> System.identityHashCode(proxy)
        else -> null
    }
} as ImageBitmap

class CoverPicturesTest {
    private val first = picture()
    private val second = picture()
    private val pictures = CoverPictures().apply { has("a", Placeholder.MUSIC, first, first, crossfade = true) }

    private fun shown() = mutableListOf<Pair<String?, Float>>().apply { pictures.shown.forEachShown { picture, strength -> add(picture.url to strength) } }

    @Test
    fun theFirstCoverShowsAtOnce() = assertEquals(listOf<Pair<String?, Float>>("a" to 1f), shown())

    @Test
    fun theNextCoverFadesInOverThePreviousOne() {
        pictures.has("b", Placeholder.MUSIC, second, null, crossfade = true)
        assertEquals(listOf<Pair<String?, Float>>("a" to 1f, "b" to 0f), shown())
    }

    @Test
    fun withoutMotionTheNextCoverTakesItsPlaceAtOnce() {
        pictures.has("b", Placeholder.MUSIC, second, null, crossfade = false)
        assertEquals(listOf<Pair<String?, Float>>("b" to 1f), shown())
    }

    @Test
    fun theLargerPictureOfTheSameCoverIsNoChange() {
        val large = picture()
        pictures.has("a", Placeholder.MUSIC, first, large, crossfade = true)
        assertEquals(listOf<Pair<String?, Float>>("a" to 1f), shown())
        assertSame(first, pictures.shown.above?.of(100f))
        assertSame(large, pictures.shown.above?.of(500f))
    }

    @Test
    fun aCoverThatCannotBeLoadedMakesWayForThePlaceholder() {
        pictures.has("b", Placeholder.MUSIC, null, null, crossfade = true)
        assertTrue(pictures.shown.above!!.bare)
        pictures.has("b", Placeholder.MUSIC, second, null, crossfade = true)
        assertSame(second, pictures.shown.above?.small)
    }

    @Test
    fun aCoverThatCannotBeLoadedAgainStays() {
        pictures.has("a", Placeholder.MUSIC, null, null, crossfade = true)
        assertSame(first, pictures.shown.above?.small)
    }

    @Test
    fun theStagesNextCoverDoesNotTakeThePreviousOnesMeltAway() {
        val (firstMelted, secondMelted) = picture() to picture()
        pictures.melts("a", firstMelted)
        pictures.melts("b", secondMelted)
        assertSame(firstMelted, pictures.shown.above?.melted)
        pictures.has("b", Placeholder.MUSIC, second, null, crossfade = true)
        assertSame(firstMelted, pictures.shown.below?.melted)
        assertSame(secondMelted, pictures.shown.above?.melted)
    }
}
