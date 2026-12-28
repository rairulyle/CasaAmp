package com.skullpluggery.casaamp.ui.tv.connect

import com.skullpluggery.casaamp.signin.DeviceSignIn
import kotlin.test.Test
import kotlin.test.assertEquals

class OtherDeviceSignInTest {
    @Test fun focusMovesOnlyWhenTheFocusedNewCodeButtonGoesAway() {
        val waiting = DeviceSignIn.State.Waiting("http://192.0.2.20:40001/CODE0001", "CODE0001")
        assertEquals(true, focusedNewCodeLeaves(focused = true, next = DeviceSignIn.State.Off))
        assertEquals(true, focusedNewCodeLeaves(focused = true, next = waiting))
        assertEquals(false, focusedNewCodeLeaves(focused = true, next = DeviceSignIn.State.Expired))
        assertEquals(false, focusedNewCodeLeaves(focused = false, next = waiting))
    }
}
