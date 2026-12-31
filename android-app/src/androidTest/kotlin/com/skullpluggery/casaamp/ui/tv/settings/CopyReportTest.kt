package com.skullpluggery.casaamp.ui.tv.settings

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.skullpluggery.casaamp.ui.common.DiagnosticsViewModel
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.phone
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import kotlinx.coroutines.awaitCancellation
import org.junit.Rule
import kotlin.test.Test

class CopyReportTest {
    @get:Rule val rule = screenRule()

    private fun copyAndGoOn(motion: Boolean) {
        val model = DiagnosticsViewModel(ask = { awaitCancellation() }, take = { _, _ -> error("Nothing was asked") }, reported = {})
        rule.show(phone, motion) { DiagnosticsRoute(model, onReport = {}) }
        rule.onNodeWithText("Copy report").performClick()
        rule.frames(4)
    }

    @Test fun theWordsChangeInTheirPlace() {
        copyAndGoOn(motion = true)
        rule.onNodeWithText("Copy report", substring = true).assertExists()
        rule.onNodeWithText("Copied", substring = true).assertExists()
        rule.settle()
        rule.onNodeWithText("Copy report", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Copied").assertExists()
    }

    @Test fun withReducedEffectsTheyChangeAtOnce() {
        copyAndGoOn(motion = false)
        rule.onNodeWithText("Copy report", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Copied").assertExists()
    }
}
