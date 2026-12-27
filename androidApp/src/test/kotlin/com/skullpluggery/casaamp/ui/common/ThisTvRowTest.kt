package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.SpeakerRow
import com.skullpluggery.casaamp.core.playback.SpeakerStatus
import com.skullpluggery.casaamp.playback.LocalSpeakerStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ThisTvRowTest {
    private fun row(id: String, isOwn: Boolean, available: Boolean = true) = SpeakerRow(
        player = Player(playerId = id, name = id, available = available),
        selected = false,
        followerCount = 0,
        canReceiveQueue = false,
        status = SpeakerStatus.Idle,
        isOwn = isOwn,
    )

    private val others = listOf(row("kitchen", isOwn = false))

    @Test
    fun connectingShowsThisTvConnecting() {
        assertEquals(ThisTvRow("Den TV", R.string.speakers_connecting), thisTvRow(others, LocalSpeakerStatus.Connecting, "Den TV"))
        assertEquals(ThisTvRow("Den TV", R.string.speakers_connecting), thisTvRow(emptyList(), LocalSpeakerStatus.Connecting, "Den TV"))
    }

    @Test
    fun unavailableShowsTheReason() {
        assertEquals(
            ThisTvRow("Den TV", R.string.speaker_not_accepted),
            thisTvRow(others, LocalSpeakerStatus.Unavailable(R.string.speaker_not_accepted), "Den TV"),
        )
    }

    @Test
    fun nothingOnceTheServerListsThisTv() {
        val listed = others + row("own", isOwn = true)
        assertNull(thisTvRow(listed, LocalSpeakerStatus.Connecting, "Den TV"))
        assertNull(thisTvRow(listed, LocalSpeakerStatus.Unavailable(R.string.speaker_audio_failed), "Den TV"))
    }

    @Test
    fun readyButNotListedShowsConnecting() {
        assertEquals(ThisTvRow("Den TV", R.string.speakers_connecting), thisTvRow(others, LocalSpeakerStatus.Ready("own"), "Den TV"))
        assertNull(thisTvRow(others + row("own", isOwn = true), LocalSpeakerStatus.Ready("own"), "Den TV"))
    }

    @Test
    fun listedButUnavailableShowsTheLocalReason() {
        val listed = others + row("own", isOwn = true, available = false)
        assertEquals(
            ThisTvRow("own", R.string.speaker_cannot_connect),
            thisTvRow(listed, LocalSpeakerStatus.Unavailable(R.string.speaker_cannot_connect), "Den TV"),
        )
        assertNull(thisTvRow(listed, LocalSpeakerStatus.Connecting, "Den TV"))
        assertNull(thisTvRow(listed, LocalSpeakerStatus.Off, "Den TV"))
        assertEquals(others, speakersBeside(listed, ThisTvRow("own", R.string.speaker_cannot_connect)))
        assertEquals(listed, speakersBeside(listed, null))
    }

    @Test
    fun nothingWhenDisabledOnTheServer() {
        assertNull(thisTvRow(others, LocalSpeakerStatus.Connecting, "Den TV", disabled = true))
        assertNull(thisTvRow(others, LocalSpeakerStatus.Unavailable(R.string.speaker_not_listed), "Den TV", disabled = true))
    }

    @Test
    fun nothingWhenOff() {
        assertNull(thisTvRow(others, LocalSpeakerStatus.Off, "Den TV"))
    }

    @Test
    fun onlyThisDevicesRowSaysThatItIsSilent() {
        val listed = others + row("own", isOwn = true)
        assertEquals(listOf(SpeakerStatus.Idle, SpeakerStatus.SilentHere), listed.withSilence(true).map { it.status })
        assertEquals(listed, listed.withSilence(false))
    }
}
