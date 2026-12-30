package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.model.Player
import kotlin.test.Test
import kotlin.test.assertEquals

class CarSpeakerTest {
    private val own = Player(playerId = "own")
    private val kitchen = Player(playerId = "kitchen")
    private val leading = Player(playerId = "living", groupMembers = listOf("living", "own"))

    private fun moves(vararg players: Player, ownId: String? = "own") = CarAct.entries.map { carMoveOf(it, ownId, players.toList()) }

    @Test fun aloneThisDeviceDoesAsItIsTold() = assertEquals(List(3) { CarMove.GO }, moves(own, kitchen))

    @Test fun inAGroupOnlyThisDeviceIsActedOn() {
        val expected = listOf(CarMove.ALONE, CarMove.LEAVE, CarMove.REFUSE)
        assertEquals(expected, moves(own.copy(syncedTo = "living"), leading))
        assertEquals(expected, moves(own.copy(groupMembers = listOf("own", "kitchen")), kitchen.copy(syncedTo = "own")))
        assertEquals(expected, moves(own.copy(activeGroup = "all"), Player(playerId = "all", type = "group", groupMembers = listOf("own", "kitchen"))))
    }

    @Test fun aMemberThatIsAwayStillCounts() =
        assertEquals(CarMove.ALONE, moves(own.copy(groupMembers = listOf("own", "kitchen")), kitchen.copy(available = false)).first())

    @Test fun aLeaderThatThisUserIsNotShownStillLeads() {
        val expected = listOf(CarMove.ALONE, CarMove.LEAVE, CarMove.REFUSE)
        assertEquals(expected, moves(own.copy(syncedTo = "hidden")))
        assertEquals(expected, moves(own.copy(activeGroup = "hidden")))
        assertEquals(List(3) { CarMove.GO }, moves(own.copy(syncedTo = "own", activeGroup = "", groupMembers = listOf("own"))), "itself is no company")
    }

    @Test fun withoutThisDeviceNoOtherSpeakerStandsIn() {
        val expected = List(3) { CarMove.UNAVAILABLE }
        assertEquals(expected, moves(kitchen, leading))
        assertEquals(expected, moves(own, kitchen, ownId = null))
        assertEquals(expected, moves(own.copy(available = false), kitchen))
    }
}
