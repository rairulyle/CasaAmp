package com.skullpluggery.casaamp.ui.tv.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.ui.phone
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.show
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertTrue

private const val HELP = "This device plays earlier, for a late receiver or soundbar"

class SettingStepRowTest {
    @get:Rule val rule = screenRule()

    private fun shows(width: Dp, fontScale: Float = 1f) = rule.show(phone.copy(fontScale = fontScale)) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                SettingStepRow(AppIcons.Delay, "Speaker delay", HELP, value = "120 ms", less = "Less", more = "More", onStep = {}, modifier = Modifier.width(width))
            }
        }
    }

    private val help get() = rule.onNodeWithText(HELP).getUnclippedBoundsInRoot()
    private val button get() = rule.onNodeWithContentDescription("Less").getUnclippedBoundsInRoot()

    private fun assertUnder(width: Dp) = assertTrue(button.top >= help.bottom && help.width >= width / 2, "words $help, button $button")

    @Test fun onAnUprightPhoneTheButtonsGoUnderTheWords() {
        shows(363.dp)
        assertUnder(363.dp)
    }

    @Test fun onAnUprightPhoneInLargeTextToo() {
        shows(363.dp, fontScale = 2f)
        assertUnder(363.dp)
    }

    @Test fun largeTextNeedsMoreRoomBesideThem() {
        shows(504.dp, fontScale = 2f)
        assertUnder(504.dp)
    }

    @Test fun whereTheWordsKeepTheirRoomTheButtonsStandBesideThem() {
        shows(540.dp)
        assertTrue(button.left >= help.right && button.top < help.bottom, "words $help, button $button")
    }
}
