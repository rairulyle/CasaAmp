package com.skullpluggery.casaamp.ui.tv.panels

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.party.PartyCode
import kotlin.test.Test
import kotlin.test.assertEquals

class PartyContentTest {
    @Test fun theLineSaysWhatToDoOnlyWithACode() {
        assertEquals(R.string.party_scan, partyLine(PartyCode.Ready("https://music.example.com/?join=ABC123", speakerName = null)))
        assertEquals(R.string.queue_loading, partyLine(PartyCode.Loading))
        assertEquals(R.string.party_failed, partyLine(PartyCode.Failed))
    }
}
