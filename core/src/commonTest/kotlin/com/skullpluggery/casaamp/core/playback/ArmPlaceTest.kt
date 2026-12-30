package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.RepeatMode
import kotlin.test.Test
import kotlin.test.assertEquals

class ArmPlaceTest {
    private val heard = track(isPlaying = true)
    private val paused = track(isPlaying = false)
    private val skipping = heard.copy(isStarting = true)
    private val waitingLong = skipping.copy(showsStarting = true)

    private fun track(isPlaying: Boolean) = NowPlaying(
        speakerId = "living", speakerName = "Living Room", speakerAvailable = true, queueId = "living",
        shuffle = false, repeat = RepeatMode.OFF, queueItemCount = 1,
        title = "Northern Lights", artist = "The Example Band", album = "Quiet Hours",
        baseUrl = "https://music.example.com", image = null, imageUrl = null, duration = 212,
        isPlaying = isPlaying, canSeek = true, hasQueue = true, trackRef = null, artistPage = null, albumPage = null,
    )

    /* Where the arm is after each of these in turn, starting at its rest. */
    private fun follow(vararg states: NowPlaying) = states.runningFold(false) { before, state -> state.armPlace.onRecord(before) }.drop(1)

    @Test fun itIsOnTheRecordOnlyForMusic() {
        assertEquals(ArmPlace.ON_RECORD, heard.armPlace)
        assertEquals(ArmPlace.AT_REST, paused.armPlace)
        assertEquals(ArmPlace.AT_REST, paused.copy(title = "").armPlace)
    }

    @Test fun aSkipNeverLiftsIt() = assertEquals(listOf(true, true, true), follow(heard, skipping.copy(title = "Next"), heard.copy(title = "Next")))

    @Test fun manySkipsInARowDoNotLiftIt() =
        assertEquals(listOf(true, true, true, true), follow(heard, skipping.copy(title = "Next"), skipping.copy(title = "After"), heard.copy(title = "After")))

    @Test fun aTrackThatRunsIntoTheNextKeepsIt() = assertEquals(listOf(true, true), follow(heard, heard.copy(title = "Next")))

    @Test fun aLongWaitSendsItToItsRestUntilTheMusicIsHeard() =
        assertEquals(listOf(true, true, false, true), follow(heard, skipping, waitingLong, heard))

    @Test fun aStartFromAPauseLeavesItAtItsRestUntilTheMusicIsHeard() =
        assertEquals(listOf(true, false, false, false, true), follow(heard, paused, paused.copy(isStarting = true), skipping, heard))

    @Test fun aStartFromNothingShowsAtOnceAndLeavesItAtItsRest() =
        assertEquals(listOf(false, false, true), follow(paused, paused.copy(isStarting = true, showsStarting = true), heard))
}
