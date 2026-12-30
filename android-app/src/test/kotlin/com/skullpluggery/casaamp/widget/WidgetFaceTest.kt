package com.skullpluggery.casaamp.widget

import com.skullpluggery.casaamp.core.image.Placeholder
import com.skullpluggery.casaamp.core.playback.Glance
import com.skullpluggery.casaamp.core.playback.GlanceCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val track = Glance.Track(
    title = "Northern Lights",
    subtitle = "Aurora",
    speakerName = "Den",
    isPlaying = true,
    canSkip = true,
    artUrl = null,
    placeholder = Placeholder.MUSIC,
)

class WidgetFaceTest {
    @Test fun aRowShowsTheTrackWithPauseAndNext() = assertEquals(
        WidgetFace("Northern Lights", "Aurora", speaker = null, listOf(WidgetButton.PAUSE, WidgetButton.NEXT)),
        widgetFaceOf(track, WidgetSize.ROW),
    )

    @Test fun aCardAddsTheSpeakerAndPrevious() = assertEquals(
        WidgetFace("Northern Lights", "Aurora", "Den", listOf(WidgetButton.PREVIOUS, WidgetButton.PAUSE, WidgetButton.NEXT)),
        widgetFaceOf(track, WidgetSize.CARD),
    )

    @Test fun pausedMusicOffersPlay() {
        val buttons = widgetFaceOf(track.copy(isPlaying = false), WidgetSize.ROW).buttons
        assertEquals(listOf(WidgetButton.PLAY, WidgetButton.NEXT), buttons)
    }

    @Test fun musicThatIsNotHeardYetOffersNoPause() = listOf(true, false).forEach { isPlaying ->
        assertEquals(WidgetButton.STARTING, widgetFaceOf(track.copy(isPlaying = isPlaying, showsStarting = true), WidgetSize.ROW).buttons.first())
    }

    @Test fun aLoneStationOffersNoSkips() = WidgetSize.entries.forEach { size ->
        assertEquals(listOf(WidgetButton.PAUSE), widgetFaceOf(track.copy(canSkip = false), size).buttons)
    }

    @Test fun anEmptyLineTakesNoRoom() = assertNull(widgetFaceOf(track.copy(subtitle = ""), WidgetSize.ROW).subtitle)

    @Test fun theCardShowsOnceItFits() = assertEquals(
        listOf(WidgetSize.ROW, WidgetSize.ROW, WidgetSize.ROW, WidgetSize.CARD, WidgetSize.CARD),
        listOf(0, 40, 139, 140, 300).map(::widgetSizeFor),
    )

    @Test fun everyButtonSendsItsOwnCommand() {
        assertEquals(
            listOf(GlanceCommand.PREVIOUS, GlanceCommand.PLAY, GlanceCommand.PLAY, GlanceCommand.PAUSE, GlanceCommand.NEXT),
            WidgetButton.entries.map { widgetCommandOf(widgetActionOf(it.command)) },
        )
    }

    @Test fun otherBroadcastsAreNoCommands() =
        listOf(null, "android.appwidget.action.APPWIDGET_UPDATE", "PLAY").forEach { assertNull(widgetCommandOf(it)) }
}
