package com.skullpluggery.casaamp.ui.tv.settings

import com.skullpluggery.casaamp.core.theme.HomeLook
import com.skullpluggery.casaamp.core.theme.LibraryLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.EnglishStrings
import kotlin.test.Test
import kotlin.test.assertEquals

class LookWordsTest {
    private fun LookWords.english() = EnglishStrings.get(name) to description?.let { EnglishStrings.get(it) }

    @Test
    fun aLookSaysHowItDiffersWhereThereIsAChoice() {
        assertEquals(listOf("Dynamic" to "A large cover", "Vinyl" to "A spinning record"), NowPlayingLook.entries.map { it.words.english() })
        assertEquals(listOf("Dynamic" to null), HomeLook.entries.map { it.words.english() })
        assertEquals(listOf("Dynamic" to null), LibraryLook.entries.map { it.words.english() })
    }
}
