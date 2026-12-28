package com.skullpluggery.casaamp.core.party

import com.skullpluggery.casaamp.core.model.QueueItem

enum class PartyMark { GUEST, BOOSTED }

/* The server also marks a boosted song as a guest's, whoever added it. */
fun partyMarkOf(item: QueueItem, partyOn: Boolean): PartyMark? = when {
    !partyOn || !item.extras.partyGuest -> null
    item.extras.partyBoosted -> PartyMark.BOOSTED
    else -> PartyMark.GUEST
}
