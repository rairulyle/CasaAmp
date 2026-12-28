package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.WindowLayout
import java.io.File
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/*
 * The bar at 1920x1080 is 960 dp wide, less the screen's edges and the bar's own start padding, in every theme
 * (themes change colours and corners, not sizes) and with or without the compact player (its place is kept while
 * it is away). Text widths come from the advances of Roboto Regular, Android's default face, written down here
 * because a font asked of the JVM is a different one on each system. 10% is to spare for a device with its own face.
 */
class TopBarSpeakerLabelTest {
    private val strings: Map<String, String> = Regex("""<string name="([^"]+)">([^<]*)</string>""")
        .findAll(File("src/main/res/values/strings.xml").readText())
        .associate { it.groupValues[1] to it.groupValues[2] }

    private fun textWidth(name: String): Int {
        val units = strings.getValue(name).sumOf { robotoAdvances[it] ?: error("Add Roboto Regular's advance for '$it'") }
        return ceil(units * bodySize * SPARE / UNITS_PER_EM).toInt()
    }

    private fun pill(text: Int) = padding + text + padding

    private fun speakerTextRoom(): Int {
        val centre = listOf("nav_home", "nav_search", "nav_library", "nav_stats").sumOf { pill(textWidth(it)) } + PILL_ICON + spacing + 3 * spacing
        val right = rightRoom(barWidth, MiniPlayerWidth.value.toInt(), centre, barGap)
        val pillRoom = right - BarItemHeight.value.toInt() - barGap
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
        val layout = WindowLayout(960.dp, 540.dp, television = true)
        val barWidth = (layout.width - layout.edges.start - CasaSpace.control - layout.edges.end).value.toInt()
        val barGap = CasaSpace.medium.value.toInt()
        val padding = CasaSpace.medium.value.toInt()
        val spacing = CasaSpace.small.value.toInt()
        val bodySize = CasaType.body.fontSize.value
        const val PILL_ICON = 18
        const val SPARE = 1.1
        const val UNITS_PER_EM = 2048

        val robotoAdvances = mapOf(
            ' ' to 508, '…' to 1370,
            'C' to 1333, 'H' to 1461, 'L' to 1103, 'N' to 1461, 'S' to 1216,
            'a' to 1114, 'b' to 1150, 'c' to 1072, 'e' to 1086, 'g' to 1150, 'h' to 1128, 'i' to 498, 'k' to 1038,
            'l' to 498, 'm' to 1796, 'n' to 1131, 'o' to 1168, 'p' to 1150, 'r' to 694, 's' to 1057, 't' to 670,
            'v' to 992, 'y' to 969,
        )
    }
}
