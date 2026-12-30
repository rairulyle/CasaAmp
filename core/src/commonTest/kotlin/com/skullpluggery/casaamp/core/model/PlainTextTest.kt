package com.skullpluggery.casaamp.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class PlainTextTest {
    @Test fun plainTextStaysAsItIs() = assertEquals("A tale of 3 < 4 kettles.", plainTextOf("A tale of 3 < 4 kettles."))

    @Test fun tagsGoAndLinesStay() =
        assertEquals("First kettle.\nSecond line\nThird", plainTextOf("<p>First <b>kettle</b>.</p>\n\n<p class=\"x\">Second line<br/>Third</p>"))

    @Test fun linksKeepTheirWordsAndScriptsLeaveNothing() =
        assertEquals("Her work. Read more", plainTextOf("<style>p { color: red }</style>Her work.<script type=\"x\">alert('1 < 2')</script><!-- <b>no</b> --> <a href=\"https://music.example.com/x\">Read more</a>"))

    @Test fun entitiesAreRead() =
        assertEquals("Tea & \"toast\" – it's <b>", plainTextOf("Tea &amp; &quot;toast&quot;&nbsp;&#8211; it&#x27;s &lt;b&gt;"))
}
