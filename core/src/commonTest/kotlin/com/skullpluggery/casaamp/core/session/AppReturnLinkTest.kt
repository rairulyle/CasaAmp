package com.skullpluggery.casaamp.core.session

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppReturnLinkTest {
    private val links = AppReturnLink("com.example.app")

    @Test fun aMadeUpLinkIsRefused() {
        assertFalse(links.accepts("com.example.app://sign-in/"))
        val link = links.next()
        listOf(null, "", "com.example.app://sign-in/", "com.example.app://sign-in/${newSecret()}", "$link/", "$link?code=x", link.replace("sign-in", "tag")).forEach {
            assertFalse(links.accepts(it), it)
        }
        assertTrue(links.accepts(link))
    }

    @Test fun aLinkCountsOnceAndOnlyTheLatest() {
        val first = links.next()
        val second = links.next()
        assertFalse(links.accepts(first))
        assertTrue(links.accepts(second))
        assertFalse(links.accepts(second))
    }
}
