package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.Player
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val OWN = "own"

class SpeakerVolumeTest {
    private val living = Player(playerId = "living", name = "Living Room", type = "player", volumeLevel = 35, volumeMuted = false, volumeControl = "native", muteControl = "native")
    private val kitchen = living.copy(playerId = "kitchen", name = "Kitchen", volumeLevel = 20)
    private val own = living.copy(playerId = OWN, name = "Pixel", volumeLevel = 100)

    private fun target(selected: Player?, vararg all: Player) = volumeTargetOf(selected, OWN, all.toList())

    private fun led(leader: Player, vararg followers: Player): List<Player> =
        listOf(leader.copy(groupMembers = listOf(leader.playerId) + followers.map { it.playerId })) + followers.map { it.copy(syncedTo = leader.playerId) }

    @Test fun anotherSpeakerTakesTheKeysWithItsOwnVolume() =
        assertEquals(VolumeTarget("living", "Living Room", followers = 0, grouped = false, level = 35, muted = false, canMute = true), target(living, living, kitchen, own))

    @Test fun aGroupWithoutThisDeviceIsItsLeadersWhicheverMemberIsSelected() {
        val all = led(living, kitchen) + own
        val expected = VolumeTarget("living", "Living Room", followers = 1, grouped = true, level = 35, muted = false, canMute = true)
        assertEquals(expected, volumeTargetOf(all[0], OWN, all))
        assertEquals(expected, volumeTargetOf(all[1], OWN, all))
    }

    @Test fun thisDeviceAloneLeavesTheKeysToTheSystem() = assertNull(target(own, own, living))

    @Test fun thisDeviceInAGroupMovesTheGroupWhetherItLeadsOrPlaysAlong() {
        val leading = led(own, kitchen)
        assertEquals(OWN to 100, volumeTargetOf(leading[0], OWN, leading)?.let { it.playerId to it.level })
        val along = led(living, own)
        assertEquals("living" to true, volumeTargetOf(along[1], OWN, along)?.let { it.playerId to it.grouped })
    }

    @Test fun thisDeviceWhoseOnlyCompanyIsGoneCountsAsAlone() {
        val all = led(own, kitchen.copy(available = false))
        assertNull(volumeTargetOf(all[0], OWN, all))
    }

    @Test fun aLeaderWhoseOnlyCompanyIsGoneMovesByItself() {
        val all = led(living, kitchen.copy(available = false))
        assertEquals(false, volumeTargetOf(all[0], OWN, all)?.grouped)
    }

    @Test fun aGroupPlayerMovesItsMembersAndNamesThem() {
        val group = Player(playerId = "down", name = "Downstairs", type = "group", groupMembers = listOf("living", "kitchen"))
        val members = listOf(living, kitchen).map { it.copy(activeGroup = "down") }
        assertEquals(
            VolumeTarget("down", "Downstairs", followers = 2, grouped = true, level = 35, muted = false, canMute = true),
            volumeTargetOf(group, OWN, members + group),
        )
    }

    @Test fun withoutASpeakerThatCanChangeItTheSystemHandlesTheKey() {
        assertNull(target(null, living))
        assertNull(target(living, kitchen), "gone from the list")
        listOf(living.copy(available = false), living.copy(volumeControl = "none"), living.copy(volumeLevel = null), living.copy(powered = false))
            .forEach { assertNull(target(it, it, kitchen), "$it") }
        val mute = led(living.copy(volumeControl = "none"), kitchen.copy(volumeControl = "none"))
        assertNull(volumeTargetOf(mute[0], OWN, mute))
        VolumeKey.entries.forEach { assertNull(volumeChangeOf(it, null)) }
    }

    @Test fun aGroupIsMutedOnceEveryMemberThatCanBeIs() {
        fun group(vararg muted: Boolean?) = led(living.copy(volumeMuted = muted[0]), kitchen.copy(volumeMuted = muted[1])).let { volumeTargetOf(it[0], OWN, it)!! }
        assertEquals(false, group(true, false).muted)
        assertEquals(true, group(true, true).muted)
        val one = led(living, kitchen.copy(volumeMuted = true)).map { if (it.playerId == "living") it.copy(muteControl = "none") else it }
        assertEquals(true, volumeTargetOf(one[0], OWN, one)?.muted)
    }

    @Test fun whatEachKeyAsksFor() {
        val heard = target(living, living)!!
        assertEquals(VolumeChange.Step(up = true), volumeChangeOf(VolumeKey.UP, heard))
        assertEquals(VolumeChange.Step(up = false), volumeChangeOf(VolumeKey.DOWN, heard))
        assertEquals(VolumeChange.Mute(true), volumeChangeOf(VolumeKey.MUTE, heard))
        val muted = heard.copy(muted = true)
        assertEquals(VolumeChange.Mute(false), volumeChangeOf(VolumeKey.UP, muted), "louder makes a muted speaker heard again")
        assertEquals(VolumeChange.Step(up = false), volumeChangeOf(VolumeKey.DOWN, muted))
        assertEquals(VolumeChange.Mute(false), volumeChangeOf(VolumeKey.MUTE, muted))
        val fixed = heard.copy(canMute = false)
        assertNull(volumeChangeOf(VolumeKey.MUTE, fixed))
        assertEquals(VolumeChange.Step(up = true), volumeChangeOf(VolumeKey.UP, fixed.copy(muted = true)))
    }

    private fun after(level: Int, up: Boolean) = levelsAfterStep(listOf(living.copy(volumeLevel = level)), up).values.single()

    @Test fun theStepIsTheServersAndStaysWithinTheRange() {
        assertEquals(listOf(1, 10, 12, 33, 73, 73, 92, 100, 100), listOf(0, 9, 10, 30, 70, 71, 91, 99, 100).map { after(it, up = true) })
        assertEquals(listOf(0, 0, 8, 27, 67, 69, 99), listOf(0, 1, 10, 30, 70, 71, 100).map { after(it, up = false) })
        assertTrue((0..100).all { after(it, up = true) in it..100 && after(it, up = false) in 0..it })
    }

    @Test fun aGroupKeepsItsBalance() {
        val members = listOf(living.copy(volumeLevel = 60), kitchen.copy(volumeLevel = 20))
        assertEquals(mapOf("living" to 63, "kitchen" to 26), levelsAfterStep(members, up = true))
        assertEquals(mapOf("living" to 57, "kitchen" to 19), levelsAfterStep(members, up = false))
        assertEquals(mapOf("living" to 0, "kitchen" to 0), levelsAfterStep(members.map { it.copy(volumeLevel = 0) }, up = false))
        assertEquals(mapOf("living" to 100, "kitchen" to 20), levelsAfterStep(listOf(members[0].copy(volumeLevel = 100), members[1]), up = true))
    }

    @Test fun aGroupMovesByAsManyOfTheServersStepsAsComeClosest() {
        assertEquals(1, stepsFor(level = 40, by = 5), "3, and a second would pass")
        assertEquals(2, stepsFor(level = 40, by = 6))
        assertEquals(2, stepsFor(level = 20, by = 5))
        assertEquals(5, stepsFor(level = 5, by = -5))
        assertEquals(1, stepsFor(level = 40, by = 1), "never none")
        assertEquals(9, stepsFor(level = 10, by = -100), "to nothing and no further")
        assertEquals(1, stepsFor(level = 100, by = 5))
    }

    @Test
    fun theLineShowsTheVolumeOnlyWhereItIsAndCanBeSeen() {
        assertEquals(true, lineShowsVolume(wanted = true, hasTrack = true, hasRoom = true))
        val not = listOf(
            lineShowsVolume(wanted = false, hasTrack = true, hasRoom = true),
            lineShowsVolume(wanted = true, hasTrack = false, hasRoom = true),
            lineShowsVolume(wanted = true, hasTrack = true, hasRoom = false),
            lineShowsVolume(wanted = true, hasTrack = true, hasRoom = true, playerOpen = false),
            lineShowsVolume(wanted = true, hasTrack = true, hasRoom = true, covered = true),
            lineShowsVolume(wanted = true, hasTrack = true, hasRoom = true, controlsShown = false),
        )
        assertEquals(List(6) { false }, not)
    }
}
