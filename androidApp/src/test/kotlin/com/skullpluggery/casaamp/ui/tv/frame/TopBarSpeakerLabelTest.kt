package com.skullpluggery.casaamp.ui.tv.frame

import com.skullpluggery.casaamp.R
import org.junit.Assume.assumeTrue
import java.awt.Font
import java.awt.FontMetrics
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/*
 * The bar at 1920x1080 is 960 dp wide, 864 dp inside its 48 dp edges, in every theme (themes change colours and
 * corners, not sizes) and with or without the compact player (its 240 dp place is kept while it is away). Text
 * widths come from a sans-serif face at the body size, with 10% to spare for the device's own face.
 */
class TopBarSpeakerLabelTest {
    private val strings: Map<String, String> = Regex("""<string name="([^"]+)">([^<]*)</string>""")
        .findAll(File("src/main/res/values/strings.xml").readText())
        .associate { it.groupValues[1] to it.groupValues[2] }

    /* A machine with no fonts at all (a bare CI box) cannot measure text: the measuring tests skip there. */
    private val metrics: FontMetrics? = runCatching {
        BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics().getFontMetrics(Font(Font.SANS_SERIF, Font.PLAIN, BODY_SP))
            .takeIf { it.stringWidth("No speaker") > 0 }
    }.getOrNull()

    private fun textWidth(name: String): Int {
        val measured = metrics
        assumeTrue("no font to measure with", measured != null)
        return ceil(measured!!.stringWidth(strings.getValue(name)) * SPARE).toInt()
    }

    private fun pill(text: Int, icon: Int? = null) = PADDING + (icon?.let { it + SPACING } ?: 0) + text + PADDING

    private fun speakerTextRoom(): Int {
        val centre = listOf("nav_home", "nav_search", "nav_library").sumOf { pill(textWidth(it), PILL_ICON) } + 2 * SPACING
        val right = rightRoom(BAR_WIDTH, MiniPlayerWidth.value.toInt(), centre, BAR_GAP)
        val pillRoom = right - BarItemHeight.value.toInt() - BAR_GAP
        return minOf(pillRoom - pill(0), speakerTextMaxWidth.value.toInt())
    }

    @Test fun bothNoSpeakerStatesShowTheShortLabelAndConnectingKeepsItsOwn() {
        assertEquals(R.string.bar_no_speaker, barSpeakerLabel(R.string.mini_no_speakers))
        assertEquals(R.string.bar_no_speaker, barSpeakerLabel(R.string.mini_no_speaker_available))
        assertEquals(R.string.speakers_connecting, barSpeakerLabel(R.string.speakers_connecting))
    }

    @Test fun theBarLabelsFitInFullAt1080p() {
        val room = speakerTextRoom()
        assertTrue(textWidth("bar_no_speaker") <= room, "\"No speaker\" needs ${textWidth("bar_no_speaker")} dp of $room")
        assertTrue(textWidth("speakers_connecting") <= room)
    }

    @Test fun theLongerReasonsWouldNotHaveFit() {
        assertFalse(textWidth("mini_no_speaker_available") <= speakerTextRoom())
    }

    private companion object {
        const val BAR_WIDTH = 960 - 2 * 48
        const val BAR_GAP = 24
        const val PADDING = 16
        const val SPACING = 8
        const val PILL_ICON = 18
        const val BODY_SP = 16
        const val SPARE = 1.1
    }
}
