package com.skullpluggery.casaamp.ui.tv.settings

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.ui.common.EnglishStrings
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.tv.frame.VolumePlace
import com.skullpluggery.casaamp.ui.tv.frame.volumePlace
import kotlin.test.Test
import kotlin.test.assertEquals

class VolumeHelpTest {
    private val television = WindowLayout(960.dp, 540.dp, television = true)

    @Test
    fun theHelpNamesTheVolumeButtons() = VolumePlace.entries.forEach { place ->
        assertEquals(
            "Adjust the volume of the selected speaker or group with this device's physical volume buttons.",
            EnglishStrings.get(volumeHelp(byKeys = true, place)),
        )
    }

    @Test
    fun whereTheButtonsDoNotReachTheAppTheHelpSaysWhereTheVolumeIs() {
        assertEquals("This device's volume buttons don't change other speakers, so adjust them in the player.", EnglishStrings.get(volumeHelp(byKeys = false, VolumePlace.PLAYER)))
        assertEquals("This device's volume buttons don't change other speakers, so adjust them in Speakers.", EnglishStrings.get(volumeHelp(byKeys = false, VolumePlace.SPEAKERS)))
    }

    @Test
    fun theVolumeIsInThePlayerWhileItsSliderShowsThere() {
        assertEquals(VolumePlace.PLAYER, volumePlace(showInPlayer = true, television))
        assertEquals(VolumePlace.SPEAKERS, volumePlace(showInPlayer = false, television), "switched off")
        assertEquals(VolumePlace.SPEAKERS, volumePlace(showInPlayer = true, television, hasTrack = false), "nothing plays")
    }

    @Test
    fun theHintNamesTheSpeakerOrTheGroup() {
        assertEquals("This device's volume buttons don't change Bedroom. Adjust it in the player.", EnglishStrings.get(VolumePlace.PLAYER.hint, "Bedroom"))
        assertEquals(
            "This device's volume buttons don't change the Living Room group. Adjust it in Speakers.",
            EnglishStrings.get(VolumePlace.SPEAKERS.hint, EnglishStrings.get(R.string.volume_hint_group, "Living Room")),
        )
    }
}
