package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.SpeakerRow
import com.skullpluggery.casaamp.core.playback.SpeakerStatus
import com.skullpluggery.casaamp.core.players.OutputChannels
import com.skullpluggery.casaamp.ui.common.Hinge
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

    @Test fun inANarrowPanelNoClosedRowShowsItsLevel() {
        val unfolded = WindowLayout(841.dp, 701.dp, television = false)
        val halfOpen = unfolded.copy(hinge = Hinge(upright = true, start = 410.dp, end = 431.dp))
        listOf(phone, unfolded, halfOpen, WindowLayout(914.dp, 411.dp, television = false)).forEach { assertFalse(rowsShowLevel(it, buttons = true), "$it") }
    }

    @Test fun inAWidePanelEveryClosedRowDoes() = assertTrue(rowsShowLevel(tablet, buttons = true))

    @Test fun withoutButtonsInTheRowsEveryLevelShows() {
        listOf(phone, tablet, WindowLayout(960.dp, 540.dp, television = true)).forEach { assertTrue(rowsShowLevel(it, buttons = false), "$it") }
    }

    @Test fun everyChannelChoiceHasItsOwnWords() =
        assertEquals(OutputChannels.entries.size, OutputChannels.entries.map { it.label }.distinct().size)
}
