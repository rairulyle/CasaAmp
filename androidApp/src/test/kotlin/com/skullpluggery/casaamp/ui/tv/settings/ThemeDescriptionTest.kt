package com.skullpluggery.casaamp.ui.tv.settings

import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ThemeDescriptionTest {
    @Test
    fun theShippedThemesHaveDescriptions() {
        listOf(Themes.glass, Themes.vinyl, Themes.materialYou).forEach { assertNotNull(themeDescription(it.id), it.id) }
    }

    @Test
    fun aThemeWithoutAKnownDescriptionHasNone() {
        assertNull(themeDescription("sepia"))
    }
}
