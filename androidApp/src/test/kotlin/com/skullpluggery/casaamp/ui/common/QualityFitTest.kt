package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.providers.ProviderSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val hiRes = QualityLine(QualityTier.HI_RES, FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 96000), ProviderSource("Qobuz", null))
private val lossy = QualityLine(null, FormatParts("OGG", lossless = false, bitRate = 320), ProviderSource("Spotify", null))

private fun texts(line: QualityLine, from: FormatLevel) = qualityForms(line, from).map { qualityFormText(line, it, EnglishStrings) }

/* A mark laid out as QualityMark's row lays it out, in px at 1080p: badge, format, source icon, 8 dp apart. */
private const val GAP = 16
private const val BADGE = 210
private const val ICON = 35
private fun markWidth(textWidth: Int, badge: Int = BADGE, icon: Int = ICON) =
    listOf(badge, textWidth, icon).filter { it > 0 }.let { parts -> parts.sum() + GAP * (parts.size - 1) }

class QualityFitTest {
    @Test fun onlyTheFormatShortensTheBadgeAndTheSourceAlwaysStay() {
        assertEquals(listOf(FormatLevel.FULL, FormatLevel.SHORT, FormatLevel.NONE), qualityForms(hiRes, FormatLevel.FULL))
        assertEquals(listOf("FLAC · 24-bit · 96\u00A0kHz", "24-bit · 96\u00A0kHz", ""), texts(hiRes, FormatLevel.FULL))
        assertEquals(listOf("24-bit · 96\u00A0kHz", ""), texts(hiRes, FormatLevel.SHORT))
        assertEquals(texts(hiRes, FormatLevel.FULL), texts(hiRes.copy(source = null), FormatLevel.FULL))
    }

    @Test fun aLossyStreamKeepsItsBitRateAsItsBadge() {
        assertEquals(listOf("OGG · 320\u00A0kbps", "320\u00A0kbps"), texts(lossy, FormatLevel.FULL))
        assertEquals(listOf("320\u00A0kbps"), texts(lossy, FormatLevel.SHORT))
    }

    @Test fun theFullestFormBesideTheTextIsChosenElseTheShortest() {
        val widths = listOf(markWidth(330), markWidth(210), markWidth(0))
        assertEquals(listOf(607, 487, 261), widths)
        assertEquals(0, chooseForm(widths, free = 650, room = 900))
        assertEquals(1, chooseForm(widths, free = 500, room = 900))
        assertEquals(2, chooseForm(widths, free = 100, room = 900))
        assertEquals(2, chooseForm(widths, free = 100, room = 261))
    }

    @Test fun whereNotEvenTheShortestFitsAFittedMarkChoosesNothing() {
        val widths = listOf(markWidth(330), markWidth(210), markWidth(0))
        assertEquals(2, chooseForm(widths, free = 261, room = 261))
        assertNull(chooseForm(widths, free = 260, room = 260))
        assertNull(chooseForm(emptyList(), free = 900, room = 900))
    }

    @Test fun theDetailsLineFadesUnderTheMarkOnlyWhereItReachesIt() {
        assertEquals(RowFade(details = 284), rowFade(titleWidth = 500, detailsWidth = 400, markStart = 300, markWidth = 120, gap = 16))
        assertEquals(RowFade(), rowFade(titleWidth = 500, detailsWidth = 200, markStart = 300, markWidth = 120, gap = 16))
        assertEquals(RowFade(), rowFade(titleWidth = 500, detailsWidth = 400, markStart = null, markWidth = 0, gap = 16))
    }

    @Test fun aRowWithoutDetailsFadesItsTitleUnderTheMark() {
        assertEquals(RowFade(title = 284), rowFade(titleWidth = 500, detailsWidth = null, markStart = 300, markWidth = 120, gap = 16))
        assertEquals(RowFade(), rowFade(titleWidth = 200, detailsWidth = null, markStart = 300, markWidth = 120, gap = 16))
    }

    @Test fun aMarkWithNothingToShowFadesNothing() {
        assertEquals(RowFade(), rowFade(titleWidth = 500, detailsWidth = 400, markStart = 500, markWidth = 0, gap = 16))
        assertEquals(RowFade(), rowFade(titleWidth = 500, detailsWidth = null, markStart = 500, markWidth = 0, gap = 16))
    }

    @Test fun onlyTheFocusedRowShowsItsQuality() {
        assertEquals(true, rowQualityShown(hiRes, focused = true))
        assertEquals(false, rowQualityShown(hiRes, focused = false))
        assertEquals(false, rowQualityShown(null, focused = true))
    }
}
