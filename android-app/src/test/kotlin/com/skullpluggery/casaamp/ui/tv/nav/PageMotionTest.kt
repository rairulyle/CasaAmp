package com.skullpluggery.casaamp.ui.tv.nav

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

private val album = Destination.Item(MediaType.ALBUM, "1", "library", "Album", "library://album/1", null)
private val artist = Destination.Item(MediaType.ARTIST, "2", "library", "Artist", "library://artist/2", null)

class PageMotionTest {
    @Test fun deeperPagesComeForwardAndBackReversesThem() {
        assertEquals(PageWay.Forward, pageWay(Destination.Home, Destination.Home, goesBack = false))
        assertEquals(PageWay.Back, pageWay(Destination.Home, Destination.Home, goesBack = true))
    }

    @Test fun sectionsMoveByTheirPlaceInTheBarWhateverTheBackStackDoes() {
        listOf(true, false).forEach { goesBack ->
            assertEquals(PageWay.Forward, pageWay(Destination.Home, Destination.Library, goesBack))
            assertEquals(PageWay.Forward, pageWay(Destination.Search, Destination.Stats, goesBack))
            assertEquals(PageWay.Back, pageWay(Destination.Library, Destination.Home, goesBack))
            assertEquals(PageWay.Back, pageWay(Destination.Library, Destination.Search, goesBack))
        }
    }

    @Test fun aPageBelongsToTheSectionItWasOpenedFrom() {
        val stack = listOf(Destination.Home, Destination.Library, album, artist)
        assertEquals(Destination.Library, stack.sectionOf(artist))
        assertEquals(Destination.Library, stack.sectionOf(Destination.Library))
        assertEquals(Destination.Home, listOf(Destination.Home, album).sectionOf(album))
        assertEquals(Destination.Settings, listOf(Destination.Home, album, Destination.Settings, Destination.Licences).sectionOf(Destination.Licences))
    }

    @Test fun withReducedEffectsPagesOnlyFade() {
        assertEquals(PageChange.Fade, pageChange(motion = false, byFinger = false))
        assertEquals(PageChange.Fade, pageChange(motion = false, byFinger = true))
    }

    @Test fun aPageTheFingerCarriesIsNotSlidUnderIt() {
        assertEquals(PageChange.Carried, pageChange(motion = true, byFinger = true))
        assertEquals(PageChange.Slide, pageChange(motion = true, byFinger = false))
    }

    @Test fun aCarriedPageShrinksLessAndLess() {
        assertEquals(0f, carriedShrink(0f, 1000f))
        assertEquals(0f, carriedShrink(100f, 0f))
        val steps = listOf(0f, 200f, 400f, 600f).map { carriedShrink(it, 1000f) }.zipWithNext { a, b -> b - a }
        assertTrue(steps.all { it > 0f })
        assertTrue(steps.zipWithNext().all { (a, b) -> b < a })
        assertTrue(carriedShrink(100_000f, 1000f) <= 1f)
    }

    @Test fun aPageStaysUnderTheFingerThatTookIt() {
        val page = PageCarry()
        page.take(Offset(10f, 500f))
        page.follow(Offset(110f, 520f))
        assertEquals(Offset(100f, 20f), page.moved)
    }

    @Test fun aPageCaughtOnItsWayHomeGoesOnFromWhereItIs() {
        val page = PageCarry()
        page.take(Offset(10f, 500f))
        page.follow(Offset(110f, 500f))
        page.take(Offset(30f, 300f))
        assertEquals(Offset(100f, 0f), page.moved)
        assertEquals(Offset(10f, 500f), page.anchor)
        page.follow(Offset(80f, 300f))
        assertEquals(Offset(150f, 0f), page.moved)
    }

    @Test fun aPageBackInItsPlaceIsTakenAnewAndStillCoversTheOneBehindUntilThatIsGone() {
        val page = PageCarry()
        page.take(Offset(10f, 500f))
        runTest { withContext(Still) { page.goHome() } }
        assertTrue(page.held && page.home)
        page.take(Offset(30f, 300f))
        assertEquals(Offset(30f, 300f), page.anchor)
        page.land()
        assertFalse(page.held || page.home)
    }
}

private object Still : MonotonicFrameClock {
    private var now = 0L
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        now += 16_000_000L
        return onFrame(now)
    }
}
