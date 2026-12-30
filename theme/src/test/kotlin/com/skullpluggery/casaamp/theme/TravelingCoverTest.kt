package com.skullpluggery.casaamp.theme

import kotlin.test.Test
import kotlin.test.assertEquals

class TravelingCoverTest {
    @Test
    fun itTurnsTheShortWay() = listOf(0f to 0f, 90f to 90f, 180f to 180f, 270f to -90f, 350f to -10f, -20f to -20f).forEach { (turned, short) -> assertEquals(short, shortTurn(turned)) }

    @Test
    fun itMeltsAndTurnsOnlyNearItsPlace() = assertEquals(listOf(0f, 0f, 0.5f, 1f), listOf(0f, 0.5f, 0.75f, 1f).map(::partThere))
}
