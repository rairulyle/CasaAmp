package com.skullpluggery.casaamp.ui.common

import android.view.MotionEvent
import com.skullpluggery.casaamp.ui.common.BesideUse.Closes
import com.skullpluggery.casaamp.ui.common.BesideUse.Held
import com.skullpluggery.casaamp.ui.common.BesideUse.NotOurs
import kotlin.test.Test
import kotlin.test.assertEquals

class TouchBesideTest {
    private fun uses(inside: Boolean, vararg actions: Int) = TouchBeside().run { actions.map { use(it, inside) } }

    @Test fun aTapBesideClosesOnceTheFingerIsLifted() =
        assertEquals(listOf(Held, Held, Closes), uses(inside = false, MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP))

    @Test fun aSwipeBackLeavesTheMenuOpenToTakeIt() =
        assertEquals(listOf(Held, Held, Held), uses(inside = false, MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL))

    @Test fun aTouchInTheMenuIsTheMenusWhereverItEnds() {
        assertEquals(listOf(NotOurs, NotOurs), uses(inside = true, MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP))
        val touch = TouchBeside()
        assertEquals(NotOurs, touch.use(MotionEvent.ACTION_DOWN, inside = true))
        assertEquals(NotOurs, touch.use(MotionEvent.ACTION_UP, inside = false))
    }

    @Test fun aTouchOfAnotherWindowIsNotHeld() = assertEquals(listOf(NotOurs), uses(inside = false, MotionEvent.ACTION_OUTSIDE))
}
