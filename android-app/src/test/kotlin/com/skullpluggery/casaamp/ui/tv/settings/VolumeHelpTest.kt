package com.skullpluggery.casaamp.ui.tv.settings

import com.skullpluggery.casaamp.ui.common.EnglishStrings
import kotlin.test.Test
import kotlin.test.assertEquals

class VolumeHelpTest {
    @Test
    fun theHelpNamesTheVolumeButtons() = assertEquals(
        "Adjust the volume of the selected speaker or group with this device's physical volume buttons.",
        EnglishStrings.get(volumeHelp(byKeys = true)),
    )

    @Test
    fun theHelpLeavesTheButtonsOutWhereTheyDoNotReachTheApp() = assertEquals(
        "Adjust the volume of the selected speaker or group in the player.",
        EnglishStrings.get(volumeHelp(byKeys = false)),
    )
}
