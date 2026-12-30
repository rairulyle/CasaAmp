package com.skullpluggery.casaamp.core.session

/**
 * The link with which a page in the browser brings this app back to the front. Any app or page can open such a link, so it
 * carries nothing of the sign-in, only a word of its own that the page was given, and does nothing without it.
 */
class AppReturnLink(scheme: String) {
    private val start = "$scheme://sign-in/"
    private var expected: String? = null

    fun next(): String = newSecret().let { word ->
        expected = word
        start + word
    }

    /** True once for the link last given out. */
    fun accepts(link: String?): Boolean {
        val accepted = expected?.let { sameSecret(link.orEmpty(), start + it) } ?: false
        if (accepted) expected = null
        return accepted
    }
}
