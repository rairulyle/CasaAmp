package com.skullpluggery.casaamp.core.party

import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.decodeList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PartyMarkTest {
    private fun item(extras: String) =
        decodeList<QueueItem>(maJson.parseToJsonElement("""[{"queue_item_id":"i","queue_id":"q","extra_attributes":$extras}]""")).single()

    @Test fun aSongAGuestAddedIsMarked() = assertEquals(PartyMark.GUEST, partyMarkOf(item("""{"party_guest":true}"""), partyOn = true))

    @Test fun aBoostedSongIsMarkedAsThatAlone() =
        assertEquals(PartyMark.BOOSTED, partyMarkOf(item("""{"party_guest":true,"party_boosted":true}"""), partyOn = true))

    @Test fun anyOtherSongIsNotMarked() {
        assertNull(partyMarkOf(item("{}"), partyOn = true))
        assertNull(partyMarkOf(item("null"), partyOn = true))
        assertNull(partyMarkOf(item("""{"playback_speed":1.25,"party_guest":false}"""), partyOn = true))
    }

    @Test fun nothingIsMarkedWithoutAParty() = assertNull(partyMarkOf(item("""{"party_guest":true}"""), partyOn = false))
}
