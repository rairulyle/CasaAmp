package com.skullpluggery.casaamp.ui.tv.panels

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.tags.TapOutcome
import com.skullpluggery.casaamp.core.tags.TapResult
import com.skullpluggery.casaamp.ui.common.MessageTone
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.tapMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TagPanelTest {
    @Test fun noVolumeIsOfferedThatATagMayNotSet() = assertEquals(listOf(null, 10, 20, 30, 40, 50, 60), volumeChoices)

    @Test fun onlySpeakersATagCanNameAreOffered() {
        val kitchen = Player(playerId = "kitchen", name = "Kitchen")
        assertEquals(listOf(null, "kitchen"), speakerChoices(listOf(kitchen, Player(playerId = "two words", name = "Odd"))))
    }

    @Test fun aTapSaysWhatItDid() {
        assertNull(tapMessage(null))
        assertEquals(PlaybackMessage(R.string.tag_moved_to, MessageTone.Info, "Kitchen"), tapMessage(TapOutcome(TapResult.MOVED, "Kitchen")))
        assertEquals(PlaybackMessage(R.string.tag_speaker_missing, MessageTone.Error), tapMessage(TapOutcome(TapResult.SPEAKER_MISSING)))
    }
}
