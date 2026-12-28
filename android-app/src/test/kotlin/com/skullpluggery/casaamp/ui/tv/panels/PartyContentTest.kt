package com.skullpluggery.casaamp.ui.tv.panels

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.party.PartyCode
import com.skullpluggery.casaamp.core.party.PartyMark
import com.skullpluggery.casaamp.ui.common.label
import kotlin.test.Test
import kotlin.test.assertEquals

class PartyContentTest {
    @Test fun theLineSaysWhatToDoOnlyWithACode() {
        assertEquals(R.string.party_scan, partyLine(PartyCode.Ready("https://music.example.com/?join=ABC123", speakerName = null)))
        assertEquals(R.string.queue_loading, partyLine(PartyCode.Loading))
        assertEquals(R.string.party_failed, partyLine(PartyCode.Failed))
    }

    @Test fun theMarksHaveTheirOwnWords() {
        assertEquals(R.string.party_guest, PartyMark.GUEST.label)
        assertEquals(R.string.party_boosted, PartyMark.BOOSTED.label)
    }
}
