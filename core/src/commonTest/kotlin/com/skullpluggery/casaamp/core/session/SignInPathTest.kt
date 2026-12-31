package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.session.SignInStep.OTHER_DEVICE
import com.skullpluggery.casaamp.core.session.SignInStep.PASSWORD
import com.skullpluggery.casaamp.core.session.SignInStep.SERVER
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SignInPathTest {
    private val both = listOf(PASSWORD, OTHER_DEVICE)

    @Test fun aTelevisionOffersAnotherDeviceFirstAndEveryOtherDeviceThePassword() {
        assertEquals(listOf(OTHER_DEVICE, PASSWORD), signInWays(television = true, here = SignInOffer(), otherDevice = true))
        assertEquals(listOf(PASSWORD, OTHER_DEVICE), signInWays(television = false, here = SignInOffer(), otherDevice = true))
    }

    @Test fun onlyWaysThatWorkAreOffered() {
        listOf(true, false).forEach { television ->
            assertEquals(listOf(PASSWORD), signInWays(television, here = SignInOffer(), otherDevice = false))
            assertEquals(listOf(OTHER_DEVICE), signInWays(television, here = SignInOffer(password = false), otherDevice = true))
            assertEquals(listOf(PASSWORD), signInWays(television, here = SignInOffer(password = false), otherDevice = false))
        }
    }

    @Test fun backGoesFromTheSecondWayToTheFirstAndThenToTheServer() {
        val second = SignInPath().at(both).to(OTHER_DEVICE)
        assertEquals(OTHER_DEVICE, second.step)
        assertEquals(PASSWORD, second.back()?.step)
        assertEquals(SERVER, second.back()?.back()?.step)
        assertNull(second.back()?.back()?.back())
    }

    @Test fun theButtonBackToTheFirstWayLeavesNoSecondOneBehind() {
        val path = SignInPath().at(both).to(OTHER_DEVICE).to(PASSWORD)
        assertEquals(SERVER, path.back()?.step)
    }

    @Test fun aWayThatStopsWorkingGivesWayToOneThatDoesAndDoesNotComeBackByItself() {
        val moved = SignInPath().at(listOf(OTHER_DEVICE, PASSWORD)).within(listOf(PASSWORD))
        assertEquals(PASSWORD, moved.step)
        assertEquals(PASSWORD, moved.within(listOf(OTHER_DEVICE, PASSWORD)).step)
        assertEquals(SERVER, SignInPath().at(both).to(OTHER_DEVICE).within(listOf(PASSWORD)).back()?.step)
    }

    @Test fun theServersScreenStaysWhateverWaysThereAre() {
        assertEquals(SERVER, SignInPath().within(listOf(PASSWORD)).step)
    }

    @Test fun aStepThatWasLeftLiesAheadOfTheOnesThatAreStillThere() {
        val path = SignInPath().at(both)
        assertEquals(listOf(0, 1, 2), listOf(SERVER, PASSWORD, OTHER_DEVICE).map(path::depthOf))
        assertEquals(1, SignInPath().depthOf(PASSWORD))
    }
}
