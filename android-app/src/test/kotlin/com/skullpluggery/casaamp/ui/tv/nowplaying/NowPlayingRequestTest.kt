package com.skullpluggery.casaamp.ui.tv.nowplaying

import android.content.Intent
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NowPlayingRequestTest {
    @Test fun onlyItsOwnActionAsksForIt() {
        assertTrue(asksForNowPlaying(ACTION_OPEN_NOW_PLAYING, fromHistory = false))
        listOf(null, Intent.ACTION_MAIN, Intent.ACTION_SEARCH).forEach { assertFalse(asksForNowPlaying(it, fromHistory = false)) }
    }

    @Test fun theRecentAppsDoNotAskAgain() = assertFalse(asksForNowPlaying(ACTION_OPEN_NOW_PLAYING, fromHistory = true))
}
