package com.skullpluggery.casaamp.core.tags

import kotlin.test.Test
import kotlin.test.assertEquals

private const val ALBUM = "library://album/1"

class TapActionTest {
    private val idle = TapSpeaker("kitchen")
    private val paused = idle.copy(holdsMusic = true)
    private val playing = TapSpeaker("living", isPlaying = true, playsQueue = true, holdsMusic = true)
    private val speakerTag = PlayTag(speaker = "kitchen")

    @Test fun anItemPlaysOnTheTagsSpeaker() {
        val tag = PlayTag(ALBUM, "kitchen")
        listOf(null, playing, idle).forEach { assertEquals(TapAction.Play(ALBUM, "kitchen"), tapAction(tag, idle, it)) }
    }

    @Test fun anItemAlonePlaysOnTheSelectedSpeaker() {
        assertEquals(TapAction.Play(ALBUM, "living"), tapAction(PlayTag(ALBUM), null, playing))
        assertEquals(TapAction.NoSpeaker, tapAction(PlayTag(ALBUM), null, null))
    }

    @Test fun aSpeakerThatIsNotHereDoesNothingElsewhere() {
        assertEquals(TapAction.SpeakerMissing, tapAction(PlayTag(ALBUM, "gone"), null, playing))
        assertEquals(TapAction.SpeakerMissing, tapAction(PlayTag(speaker = "gone"), null, playing))
    }

    @Test fun aSpeakerAloneTakesOverWhatPlays() {
        assertEquals(TapAction.Move("kitchen"), tapAction(speakerTag, paused, playing))
        assertEquals(TapAction.Move("kitchen"), tapAction(speakerTag, idle.copy(isPlaying = true, playsQueue = true), playing))
    }

    @Test fun aSpeakerAloneResumesWhenNothingPlaysElsewhere() {
        val pausedElsewhere = playing.copy(isPlaying = false)
        listOf(null, pausedElsewhere, paused).forEach { assertEquals(TapAction.Resume("kitchen"), tapAction(speakerTag, paused, it)) }
        assertEquals(TapAction.NothingToResume("kitchen"), tapAction(speakerTag, idle, null))
    }

    @Test fun musicFromElsewhereCannotBeMoved() =
        assertEquals(TapAction.Resume("kitchen"), tapAction(speakerTag, paused, playing.copy(playsQueue = false)))

    @Test fun aSpeakerThatPlaysAlreadyIsLeftAlone() {
        val along = TapSpeaker("kitchen", leaderId = "living", isPlaying = true, playsQueue = true, holdsMusic = true)
        assertEquals(TapAction.Keep("kitchen"), tapAction(speakerTag, along, playing))
        assertEquals(TapAction.Keep("living"), tapAction(PlayTag(speaker = "living"), playing, playing))
    }
}
