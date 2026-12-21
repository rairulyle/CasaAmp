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

class QualityFitTest {
    @Test fun theFormatGoesFirstThenTheSourceAndTheBadgeStaysLongest() {
        assertEquals(
            listOf(
                QualityForm(FormatLevel.FULL, withSource = true),
                QualityForm(FormatLevel.SHORT, withSource = true),
                QualityForm(FormatLevel.NONE, withSource = true),
                QualityForm(FormatLevel.NONE, withSource = false),
            ),
            qualityForms(hiRes, FormatLevel.FULL),
        )
        assertEquals(listOf("FLAC · 24-bit · 96\u00A0kHz · Qobuz", "24-bit · 96\u00A0kHz · Qobuz", "Qobuz", ""), texts(hiRes, FormatLevel.FULL))
        assertEquals(listOf("24-bit · 96\u00A0kHz · Qobuz", "Qobuz", ""), texts(hiRes, FormatLevel.SHORT))
    }

    @Test fun aLossyStreamKeepsItsBitRateAsItsBadge() {
        assertEquals(listOf("OGG · 320\u00A0kbps · Spotify", "320\u00A0kbps · Spotify", "320\u00A0kbps"), texts(lossy, FormatLevel.FULL))
        assertEquals(listOf("320\u00A0kbps · Spotify", "320\u00A0kbps"), texts(lossy, FormatLevel.SHORT))
    }

    @Test fun withoutASourceNameOnlyTheFormatShortens() {
        val unnamed = hiRes.copy(source = null)
        assertEquals(listOf("FLAC · 24-bit · 96\u00A0kHz", "24-bit · 96\u00A0kHz", ""), texts(unnamed, FormatLevel.FULL))
    }

    @Test fun theFullestFormBesideTheTextIsChosenElseTheShortestThatKeepsTheSource() {
        val widths = listOf(400, 300, 180, 120)
        val withSource = listOf(true, true, true, false)
        assertEquals(0, chooseForm(widths, withSource, free = 450, room = 600))
        assertEquals(1, chooseForm(widths, withSource, free = 320, room = 600))
        assertEquals(2, chooseForm(widths, withSource, free = 50, room = 600))
        assertEquals(3, chooseForm(widths, withSource, free = 50, room = 150))
        assertNull(chooseForm(widths, withSource, free = 50, room = 100))
    }

    @Test fun whereNotEvenTheBareBadgeFitsAFittedMarkChoosesNothing() {
        val widths = listOf(400, 300, 180, 120)
        val withSource = listOf(true, true, true, false)
        assertEquals(3, chooseForm(widths, withSource, free = 150, room = 150))
        assertNull(chooseForm(widths, withSource, free = 100, room = 100))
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
