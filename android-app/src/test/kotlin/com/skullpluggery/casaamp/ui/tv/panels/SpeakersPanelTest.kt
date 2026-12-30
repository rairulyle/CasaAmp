package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.party.PartyCode
import com.skullpluggery.casaamp.core.playback.SpeakerRow
import com.skullpluggery.casaamp.core.playback.SpeakerStatus
import com.skullpluggery.casaamp.core.players.OutputChannels
import com.skullpluggery.casaamp.core.players.SettingsOffer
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

    private val all = SettingsOffer(all = true)

    @Test fun whoMayOnlySwitchTheCrossfadeGetsTheSettingsOfASpeakerThatHasOne() {
        val offer = SettingsOffer(all = false, crossfading = setOf("kitchen"))
        assertEquals("kitchen", settingsShownFor(rows, offer, OpenSpeakerSettings("kitchen"))?.player?.playerId)
        assertNull(settingsShownFor(rows, offer, OpenSpeakerSettings("living")))
    }

    @Test fun theOpenSpeakersSettingsShow() =
        assertEquals("kitchen", settingsShownFor(rows, all, OpenSpeakerSettings("kitchen"))?.player?.playerId)

    @Test fun theListShowsWithoutOpenSettings() = assertNull(settingsShownFor(rows, all, open = null))

    @Test fun theListComesBackWhenTheSpeakerIsGoneOrTheServerRefused() {
        assertNull(settingsShownFor(rows, all, OpenSpeakerSettings("attic")))
        assertNull(settingsShownFor(rows, SettingsOffer(all = false), OpenSpeakerSettings("kitchen")))
    }

    @Test fun thePartyIsBeforeTheSettingsAndTheListIsTheFirstPage() {
        assertEquals(SpeakersPage.List, speakersPage(party = null, configured = null))
        assertEquals(SpeakersPage.Settings("living"), speakersPage(party = null, configured = rows.first()))
        assertEquals(SpeakersPage.Party, speakersPage(PartyCode.Loading, configured = rows.first()))
    }

    @Test fun aChangeOfTheOpenSpeakerIsNoOtherPage() =
        assertEquals(speakersPage(null, rows.first()), speakersPage(null, rows.first().copy(followerCount = 1)))

    @Test fun thePanelsWidthAndNotTheDeviceDecidesWhetherClosedRowsShowTheirLevel() {
        val unfolded = WindowLayout(841.dp, 701.dp, television = false)
        val halfOpen = unfolded.copy(hinge = Hinge(upright = true, start = 410.dp, end = 431.dp))
        val tv = WindowLayout(960.dp, 540.dp, television = true)
        listOf(phone, unfolded, halfOpen, WindowLayout(914.dp, 411.dp, television = false), tv).forEach { assertFalse(rowsShowLevel(it), "$it") }
        listOf(tablet, tv.copy(width = 1280.dp)).forEach { assertTrue(rowsShowLevel(it), "$it") }
    }

    @Test fun everyChannelChoiceHasItsOwnWords() =
        assertEquals(OutputChannels.entries.size, OutputChannels.entries.map { it.label }.distinct().size)
}
