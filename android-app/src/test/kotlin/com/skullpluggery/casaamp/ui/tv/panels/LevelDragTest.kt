package com.skullpluggery.casaamp.ui.tv.panels

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LevelDragTest {
    /* The level a drag across `part` of the bar in `millis` leaves, told of every 10 ms. */
    private fun levelAfter(from: Int, part: Float, millis: Long, drag: LevelDrag = LevelDrag(from), startAt: Long = 5_000): Int {
        val steps = (millis / 10).toInt()
        val changes = (1..steps).mapNotNull { drag.move(part / steps, startAt + it * 10) }
        return from + changes.sum() + (drag.end() ?: 0)
    }

    @Test fun aTapGoesToItsPlaceAndIsNeverMuchLouder() {
        assertEquals(-30, levelTap(from = 50, place = 0.2f))
        assertEquals(10, levelTap(from = 50, place = 0.6f))
        assertEquals(MOST_PER_DRAG, levelTap(from = 10, place = 1f))
        assertEquals(-50, levelTap(from = 50, place = -0.1f))
        assertEquals(null, levelTap(from = 50, place = 0.5f))
    }

    @Test fun aSwipeAcrossTheWholeBarDoesNotMakeASpeakerLoud() {
        listOf(60L, 100L, 200L, 300L).forEach { millis ->
            assertTrue(levelAfter(from = 15, part = 1f, millis) <= 30, "$millis ms")
        }
        assertTrue(levelAfter(from = 15, part = 1f, millis = 140) <= 20)
    }

    @Test fun oneDragRaisesByNoMoreThanItsShareHoweverLongItTakes() {
        assertEquals(15 + MOST_PER_DRAG, levelAfter(from = 15, part = 1f, millis = 5_000))
        val drag = LevelDrag(15)
        val levels = (1..500).runningFold(15) { level, step -> level + (drag.move(if (step % 100 < 50) 0.05f else -0.04f, at = step * LEVEL_CHANGE_MILLIS) ?: 0) }
        assertEquals(15 + MOST_PER_DRAG, levels.max())
    }

    @Test fun itRisesNoFasterThanWithAHeldKey() {
        val drag = LevelDrag(from = 20)
        val changes = (0..60L).mapNotNull { step -> drag.move(0.05f, at = 1_000 + step * 10)?.let { step * 10 to it } }
        assertTrue(changes.all { (_, by) -> by <= 5 }, "$changes")
        assertTrue(changes.zipWithNext().all { (first, second) -> second.first - first.first >= LEVEL_CHANGE_MILLIS }, "$changes")
    }

    @Test fun itFallsAsFarAsTheFingerGoes() {
        assertEquals(20, levelAfter(from = 80, part = -0.6f, millis = 100))
        assertEquals(0, levelAfter(from = 30, part = -1f, millis = 100))
    }

    @Test fun aSlowDragFollowsTheFinger() {
        assertEquals(25, levelAfter(from = 15, part = 0.1f, millis = 1_500))
    }

    @Test fun turningBackLowersAtOnce() {
        val drag = LevelDrag(from = 15)
        (1..10).forEach { drag.move(0.1f, at = it * LEVEL_CHANGE_MILLIS) }
        assertEquals(-5, drag.move(-0.05f, at = 20 * LEVEL_CHANGE_MILLIS))
    }

    @Test fun withoutADragNothingChanges() {
        assertNull(LevelDrag(from = 15).end())
        assertNull(LevelDrag(from = 100).move(0.5f, at = 1_000))
    }
}
