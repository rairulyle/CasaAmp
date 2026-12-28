package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.SpeakerRow
import com.skullpluggery.casaamp.core.playback.SpeakerStatus
import com.skullpluggery.casaamp.core.players.OutputChannels
import com.skullpluggery.casaamp.ui.common.OpenSpeakerSettings
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpeakersPanelTest {
    private val phone = WindowLayout(369.dp, 905.dp, television = false)
    private val tablet = WindowLayout(1280.dp, 800.dp, television = false)
    private val rows = listOf("living", "kitchen").map {
        SpeakerRow(Player(playerId = it, name = it), selected = false, followerCount = 0, canReceiveQueue = false, status = SpeakerStatus.Idle, isOwn = false)
    }

    @Test fun theOpenSpeakersSettingsShow() =
        assertEquals("kitchen", settingsShownFor(rows, offered = true, OpenSpeakerSettings("kitchen"))?.player?.playerId)

    @Test fun theListShowsWithoutOpenSettings() = assertNull(settingsShownFor(rows, offered = true, open = null))

    @Test fun theListComesBackWhenTheSpeakerIsGoneOrTheServerRefused() {
        assertNull(settingsShownFor(rows, offered = true, OpenSpeakerSettings("attic")))
        assertNull(settingsShownFor(rows, offered = false, OpenSpeakerSettings("kitchen")))
    }

    @Test fun onlyACompactRowGivesTheLevelsRoomToTheButton() {
        assertFalse(showsLevelInRow(phone, button = true))
        assertTrue(showsLevelInRow(phone, button = false))
        assertTrue(showsLevelInRow(tablet, button = true))
    }

    @Test fun everyChannelChoiceHasItsOwnWords() =
        assertEquals(OutputChannels.entries.size, OutputChannels.entries.map { it.label }.distinct().size)
}
