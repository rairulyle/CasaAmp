package com.skullpluggery.casaamp.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class PlainTextTest {
    @Test fun plainTextStaysAsItIs() = assertEquals("A tale of 3 < 4 kettles.", plainTextOf("A tale of 3 < 4 kettles."))

    @Test fun tagsGoAndLinesStay() =
        assertEquals("First kettle.\nSecond line\nThird", plainTextOf("<p>First <b>kettle</b>.</p>\n\n<p class=\"x\">Second line<br/>Third</p>"))

    @Test fun entitiesAreRead() =
        assertEquals("Tea & \"toast\" – it's <b>", plainTextOf("Tea &amp; &quot;toast&quot;&nbsp;&#8211; it&#x27;s &lt;b&gt;"))
}
