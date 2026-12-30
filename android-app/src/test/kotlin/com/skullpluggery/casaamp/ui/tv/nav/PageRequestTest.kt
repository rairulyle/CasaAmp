package com.skullpluggery.casaamp.ui.tv.nav

import android.content.Intent
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PageRequestTest {
    @Test fun eachPageHasAnActionOfItsOwn() {
        assertEquals(Destination.NowPlaying, pageAskedFor(ACTION_OPEN_NOW_PLAYING, fromHistory = false))
        assertEquals(Destination.Library, pageAskedFor(ACTION_OPEN_LIBRARY, fromHistory = false))
        listOf(null, Intent.ACTION_MAIN, Intent.ACTION_SEARCH).forEach { assertNull(pageAskedFor(it, fromHistory = false)) }
    }

    @Test fun theRecentAppsDoNotAskAgain() = listOf(ACTION_OPEN_NOW_PLAYING, ACTION_OPEN_LIBRARY).forEach { assertNull(pageAskedFor(it, fromHistory = true)) }

    @Test fun aClosingActivityLeavesTheRequestToTheOneItIsFor() {
        val requests = PageRequests().apply { pending = Destination.NowPlaying }
        assertNull(requests.take(resumed = false))
        assertEquals(Destination.NowPlaying, requests.take(resumed = true))
        assertNull(requests.take(resumed = true))
    }

    @Test fun theShortcutsOfEachBuildDifferOnlyInTheAppTheyOpen() {
        val (release, dev) = listOf("main", "debug").map { File("src/$it/res/xml/shortcuts.xml").readText() }
        assertEquals(dev, release.replace("targetPackage=\"com.skullpluggery.casaamp\"", "targetPackage=\"com.skullpluggery.casaamp.dev\""))
        assertEquals(listOf(Intent.ACTION_SEARCH, ACTION_OPEN_LIBRARY, ACTION_OPEN_NOW_PLAYING), Regex("action=\"(.*?)\"").findAll(release).map { it.groupValues[1] }.toList())
    }
}
