package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.providers.ProviderIconRef
import com.skullpluggery.casaamp.core.providers.ProviderIconVariant
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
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

    @Test fun theDeadlineTripsOnTheFirstOperationPastIt() {
        var now = 0L
        val budget = RenderBudget(ICON_RENDER_BUDGET, deadlineNanos = 2_000_000_000L) { now }
        now = 2_000_000_000L
        budget.spend()
        budget.checkDeadline()
        now += 1
        assertFailsWith<RenderDeadlineExceededException> { budget.spend() }
        assertFailsWith<RenderDeadlineExceededException> { budget.checkDeadline() }
    }

    @Test fun anIconPastItsDeadlineIsRememberedAsFailed() {
        var now = 0L
        val failures = IconFailures()
        assertFailsWith<NoProviderIconException> {
            renderOnce(ref, failures, { true }) {
                val budget = RenderBudget(ICON_RENDER_BUDGET, deadlineNanos = 10) { now }
                now = 11
                budget.checkDeadline()
            }
        }
        assertTrue(ref in failures)
    }

    @Test fun aRefusedOrFailedIconIsRememberedAndNotTriedAgain() {
        listOf<() -> Throwable>(
            { RenderBudgetExceededException(ICON_RENDER_BUDGET) },
            { RenderDeadlineExceededException() },
            { StackOverflowError() },
            { IllegalArgumentException() },
        ).forEach { failure ->
            val failures = IconFailures()
            assertFailsWith<NoProviderIconException> { renderOnce(ref, failures, { true }) { throw failure() } }
            assertTrue(ref in failures)
            var tried = false
            assertFailsWith<NoProviderIconException> { renderOnce(ref, failures, { tried = true; true }) { tried = true } }
            assertEquals(false, tried)
        }
        val refused = IconFailures()
        assertFailsWith<NoProviderIconException> { renderOnce(ref, refused, { false }) { "drawn" } }
        assertTrue(ref in refused)
    }

    @Test fun runningOutOfMemoryIsTriedAgainAFewTimesBeforeGivingUp() {
        val failures = IconFailures(memoryAttempts = 3)
        repeat(2) {
            assertFailsWith<NoProviderIconException> { renderOnce(ref, failures, { true }) { throw OutOfMemoryError() } }
            assertFalse(ref in failures)
        }
        assertFailsWith<NoProviderIconException> { renderOnce(ref, failures, { true }) { throw OutOfMemoryError() } }
        assertTrue(ref in failures)
        failures.clear()
        assertEquals("drawn", renderOnce(ref, failures, { true }) { "drawn" })
    }

    @Test fun aDrawnIconOrACancelledOneIsNotRemembered() {
        val failures = IconFailures()
        assertEquals("drawn", renderOnce(ref, failures, { true }) { "drawn" })
        assertFailsWith<CancellationException> { renderOnce(ref, failures, { true }) { throw CancellationException() } }
        assertFalse(ref in failures)
    }

    @Test fun iconsAreDrawnAtTheShownSizeNeverLarger() {
        assertEquals(35, iconRenderPx(35, 40))
        assertEquals(MAX_ICON_RENDER_PX, iconRenderPx(4_000, 4_000))
        assertEquals(64, iconRenderPx(0, 0))
    }
}
