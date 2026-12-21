package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QualityFitTest {
    @Test fun theFullestFormThatFitsIsChosen() {
        assertEquals(0, fittingForm(listOf(300, 200, 60), room = 400))
        assertEquals(1, fittingForm(listOf(300, 200, 60), room = 250))
        assertEquals(2, fittingForm(listOf(300, 200, 60), room = 100))
        assertNull(fittingForm(listOf(300, 200, 60), room = 40))
    }

    @Test fun aRowGivesUpTheSourceThenTheFormatBeforeCuttingAWord() {
        val hiRes = QualityLine(QualityTier.HI_RES, FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 96000), "Qobuz")
        assertEquals(
            listOf(RowForm(hiRes, withFormat = true), RowForm(hiRes.copy(sourceName = null), withFormat = true), RowForm(hiRes.copy(sourceName = null), withFormat = false)),
            rowForms(hiRes),
        )
        val lossy = QualityLine(null, FormatParts("OGG", lossless = false, bitRate = 320), "Spotify")
        assertEquals(listOf(RowForm(lossy, withFormat = true), RowForm(lossy.copy(sourceName = null), withFormat = true)), rowForms(lossy))
        val unnamed = hiRes.copy(sourceName = null)
        assertEquals(listOf(RowForm(unnamed, withFormat = true), RowForm(unnamed, withFormat = false)), rowForms(unnamed))
    }
}
