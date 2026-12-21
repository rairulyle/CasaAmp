package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.providers.ProviderIconRef
import com.skullpluggery.casaamp.core.providers.ProviderIconVariant
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private val ref = ProviderIconRef("srv", "invented", ProviderIconVariant.MONOCHROME)

/* The counting canvas itself needs android.graphics and is covered by reading: every save, layer, concat,
   translate, clip and draw AndroidSVG 1.4 calls spends one unit of this budget before the canvas runs it. */
class IconRenderingTest {
    @Test(timeout = 2_000)
    fun theBudgetTripsOnTheFirstOperationPastItsLimit() {
        val budget = RenderBudget(ICON_RENDER_BUDGET)
        repeat(ICON_RENDER_BUDGET) { budget.spend() }
        assertFailsWith<RenderBudgetExceededException> { budget.spend() }
        assertEquals(ICON_RENDER_BUDGET + 1, budget.spent)
    }

    @Test(timeout = 2_000)
    fun aLoopThatNeverAdvancesStillTripsTheBudget() {
        val budget = RenderBudget(ICON_RENDER_BUDGET)
        var x = 10f
        assertFailsWith<RenderBudgetExceededException> {
            while (x < 14f) {
                budget.spend()
                x += 1e-7f
            }
        }
    }

    @Test fun aRefusedOrFailedIconIsRememberedAndNotTriedAgain() {
        listOf<() -> Throwable>(
            { RenderBudgetExceededException(ICON_RENDER_BUDGET) },
            { OutOfMemoryError() },
            { StackOverflowError() },
            { IllegalArgumentException() },
        ).forEach { failure ->
            val failed = mutableSetOf<ProviderIconRef>()
            assertFailsWith<NoProviderIconException> { renderOnce(ref, failed, { true }) { throw failure() } }
            assertTrue(ref in failed)
            var tried = false
            assertFailsWith<NoProviderIconException> { renderOnce(ref, failed, { tried = true; true }) { tried = true } }
            assertEquals(false, tried)
        }
        val refused = mutableSetOf<ProviderIconRef>()
        assertFailsWith<NoProviderIconException> { renderOnce(ref, refused, { false }) { "drawn" } }
        assertTrue(ref in refused)
    }

    @Test fun aDrawnIconOrACancelledOneIsNotRemembered() {
        val failed = mutableSetOf<ProviderIconRef>()
        assertEquals("drawn", renderOnce(ref, failed, { true }) { "drawn" })
        assertFailsWith<CancellationException> { renderOnce(ref, failed, { true }) { throw CancellationException() } }
        assertTrue(failed.isEmpty())
    }

    @Test fun iconsAreDrawnAtTheShownSizeNeverLarger() {
        assertEquals(35, iconRenderPx(35, 40))
        assertEquals(MAX_ICON_RENDER_PX, iconRenderPx(4_000, 4_000))
        assertEquals(64, iconRenderPx(0, 0))
    }
}
