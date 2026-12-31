package com.skullpluggery.casaamp.ui.tv.settings

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.ui.common.EnglishStrings
import kotlin.test.Test
import kotlin.test.assertEquals

class VolumeHelpTest {
    @Test
    fun theVolumeButtonsAreNamedFirstAndTheSliderAsAnExtra() = assertEquals(
        "Adjust the volume of the selected speaker or group with this device's physical volume buttons. " +
            "Turn this on to also show a slider on now playing for other speakers and groups.",
        EnglishStrings.get(R.string.settings_volume_in_player_help),
    )
}
