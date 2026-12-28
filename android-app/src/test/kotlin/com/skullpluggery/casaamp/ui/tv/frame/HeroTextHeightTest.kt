package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import kotlin.test.Test
import kotlin.test.assertEquals

class HeroTextHeightTest {
    @Test
    fun aLineUnderTheTabsIsTakenFromTheTextSoTheListStaysWhereItWas() {
        val plain = heroTextHeight(heroBottom = 270.dp, top = 91.dp)
        assertEquals(179.dp, plain)
        assertEquals(plain, heroTextHeight(heroBottom = 270.dp, top = 91.dp, line = 20.dp) + 20.dp)
    }

    @Test
    fun itNeverGoesBelowItsLeast() {
        assertEquals(CasaSpace.large, heroTextHeight(heroBottom = 100.dp, top = 91.dp, line = 20.dp))
        assertEquals(ScrollRoom, heroTextHeight(heroBottom = null, top = 91.dp, line = 20.dp))
    }
}
