package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.session.ConnectionNotice
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.SystemText
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.tv.nowplaying.handleBottom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/* Both bars, the one across the top and the corner over a bar at the bottom, show the speaker with `speakerFace`. */
class ConnectionIndicatorTest {
    private val room = Player(playerId = "living", name = "Living Room")
    private val television = WindowLayout(960.dp, 540.dp, television = true)
    private val phone = WindowLayout(360.dp, 840.dp, television = false, insets = Edges(top = 40.dp, bottom = 24.dp))
    private val layouts = listOf(
        television,
        phone,
        WindowLayout(840.dp, 360.dp, television = false, insets = Edges(start = 40.dp, top = 24.dp)),
        WindowLayout(1280.dp, 800.dp, television = false, insets = Edges(top = 24.dp)),
        WindowLayout(673.dp, 841.dp, television = false, insets = Edges(top = 32.dp)),
        WindowLayout(1280.dp, 800.dp, television = false),
    ).flatMap { layout -> listOf(1f, 1.3f, 2f).map { layout.copy(fontScale = it, textScale = SystemText(it)) } }

    private fun barBottom(layout: WindowLayout): Dp = layout.edges.top + BarItemHeight

    @Test fun whileTheNoticeShowsTheSpeakerControlSaysNothingOfItsOwn() =
        ConnectionNotice.entries.forEach { notice ->
            listOf(room, null).forEach { speaker ->
                listOf(null, R.string.mini_no_speakers).forEach { reason ->
                    assertEquals(SpeakerFace.Awaited, speakerFace(notice, speaker, reason), "$notice $speaker $reason")
                }
            }
        }

    @Test fun withoutANoticeTheSpeakerShowsAsSoonAsItIsKnown() {
        assertEquals(SpeakerFace.Awaited, speakerFace(notice = null, speaker = null, noSpeaker = null))
        assertEquals(SpeakerFace.Chosen(room), speakerFace(notice = null, speaker = room, noSpeaker = null))
        assertEquals(SpeakerFace.Missing(R.string.mini_no_speakers), speakerFace(notice = null, speaker = null, noSpeaker = R.string.mini_no_speakers))
    }

    @Test fun everyNoticeHasItsOwnWords() {
        assertEquals(R.string.speakers_connecting, wordsOf(ConnectionNotice.CONNECTING))
        assertEquals(R.string.frame_reconnecting, wordsOf(ConnectionNotice.RECONNECTING))
        assertEquals(R.string.error_client_certificate, wordsOf(ConnectionNotice.CERTIFICATE_WANTED))
    }

    @Test fun thePillNeverLiesOverTheBarOrTheSystemsBar() = layouts.forEach { layout ->
        val top = topPillTop(layout, barBottom(layout))
        val bottom = top + topPillHeight(layout)
        assertTrue(top >= layout.insets.top, "$top in $layout")
        assertTrue(bottom <= layout.edges.top || top >= barBottom(layout), "$top to $bottom in $layout")
    }

    @Test fun onATelevisionThePillStandsInTheMarginAboveTheBar() {
        assertTrue(topPillTop(television, barBottom(television)) + topPillHeight(television) <= CasaSpace.edgeVertical)
    }

    @Test fun withoutABarThePillStaysClearOfTheSheetsHandle() {
        assertTrue(topPillTop(phone, barBottom = null) >= phone.insets.top + handleBottom)
    }
}
