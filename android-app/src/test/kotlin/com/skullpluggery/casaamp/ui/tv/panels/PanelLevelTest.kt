package com.skullpluggery.casaamp.ui.tv.panels

import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.SpeakerGroup
import com.skullpluggery.casaamp.core.playback.SpeakerRow
import com.skullpluggery.casaamp.core.playback.SpeakerStatus
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PanelLevelTest {
    private fun row(id: String, selected: Boolean) =
        SpeakerRow(Player(playerId = id, name = id), selected, followerCount = 0, canReceiveQueue = false, SpeakerStatus.Idle, isOwn = false)

    private val rows = listOf(row("living", selected = true), row("kitchen", selected = false))

    @Test fun rowsWithTheirLevelsShowIt() = assertTrue(showsSelectedLevel(rowsShowIt = true, expandedId = null, rows, group = null))

    @Test fun otherwiseOnlyTheOpenRowOfTheSelectedSpeakerDoes() {
        assertFalse(showsSelectedLevel(rowsShowIt = false, expandedId = null, rows, group = null))
        assertFalse(showsSelectedLevel(rowsShowIt = false, expandedId = "kitchen", rows, group = null))
        assertTrue(showsSelectedLevel(rowsShowIt = false, expandedId = "living", rows, group = null))
    }

    @Test fun aGroupsVolumeShowsUnderTheRows() {
        val group = SpeakerGroup(rows.first().player, choices = emptyList())
        assertFalse(showsSelectedLevel(rowsShowIt = false, expandedId = null, rows, group))
        assertTrue(showsSelectedLevel(rowsShowIt = false, expandedId = null, rows, group.copy(volume = 40)))
    }
}
