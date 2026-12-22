package com.skullpluggery.casaamp.theme

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val RING = 1000f
private const val GAP = 20f

class RecordLetteringTest {
    private fun RingFit.total() = repeats * (widths.sum() + gap * widths.size)

    @Test
    fun shortNamesRepeatAroundTheRingWithEvenGaps() {
        val fit = fitRing(listOf(100f, 80f), RING, GAP)
        assertEquals(4, fit.repeats)
        assertEquals(listOf(100f, 80f), fit.widths)
        assertEquals(35f, fit.gap, 0.01f)
        assertEquals(RING, fit.total(), 0.01f)
    }

    @Test
    fun namesThatFillTheRingAreShownOnceAndWhole() {
        val fit = fitRing(listOf(700f, 260f), RING, GAP)
        assertEquals(1, fit.repeats)
        assertEquals(listOf(700f, 260f), fit.widths)
        assertEquals(GAP, fit.gap, 0.01f)
    }

    @Test
    fun aLongNameIsShortenedAndTheShortOneKept() {
        val fit = fitRing(listOf(3000f, 160f), RING, GAP)
        assertEquals(1, fit.repeats)
        assertEquals(listOf(800f, 160f), fit.widths)
        assertEquals(RING, fit.total(), 0.01f)
    }

    @Test
    fun twoLongNamesShareTheRing() {
        assertEquals(listOf(480f, 480f), fitRing(listOf(3000f, 900f), RING, GAP).widths)
    }

    @Test
    fun aNameAloneFillsTheRing() {
        assertEquals(5, fitRing(listOf(160f), RING, GAP).repeats)
        assertEquals(listOf(980f), fitRing(listOf(3000f), RING, GAP).widths)
    }

    @Test
    fun onlyLettersThatStandAloneAreSpaced() {
        listOf("PAPER MOONS (2021) · №5", "ÉTÉ", "ВЕСНА", "夜のドライブ", "봄날", "👍").forEach { assertTrue(canSpaceLetters(it), it) }
        listOf("ليلة", "रात", "คืนนี้", "NIGHT ليلة").forEach { assertFalse(canSpaceLetters(it), it) }
    }

    @Test
    fun thePiecesHoldTheRingOnceAndLeaveItsMiddleOut() = listOf(500, 501).forEach { side ->
        val inner = side * 0.45f
        val pieces = ringPieces(side, inner)
        (0 until side).forEach { x ->
            (0 until side).forEach { y ->
                val times = pieces.count { x in it.left until it.right && y in it.top until it.bottom }
                val outsideHole = hypot(x + 0.5f - side / 2f, y + 0.5f - side / 2f) >= inner
                assertTrue(if (outsideHole) times == 1 else times <= 1, "$x, $y of $side is drawn $times times")
            }
        }
        assertTrue(pieces.sumOf { it.width * it.height } < side * side * 0.65f)
    }
}
