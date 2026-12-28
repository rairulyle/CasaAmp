package com.skullpluggery.casaamp.ui.tv.item

import com.skullpluggery.casaamp.core.library.Contents
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.ui.common.Loadable
import kotlin.test.Test
import kotlin.test.assertEquals

class ContentsShownTest {
    private val some = Loadable.Ready(listOf(MediaItem(itemId = "e")))
    private val none = Loadable.Ready(emptyList<MediaItem>())

    @Test fun thePagesOwnListAnswersWhatIsNotKnown() {
        assertEquals(Contents.SOME, contentsShown(Contents.UNKNOWN, some))
        assertEquals(Contents.NONE, contentsShown(Contents.UNKNOWN, none))
        assertEquals(Contents.UNKNOWN, contentsShown(Contents.UNKNOWN, Loadable.Loading))
        assertEquals(Contents.UNKNOWN, contentsShown(Contents.UNKNOWN, Loadable.Failed))
    }

    /* An artist or a track has no such list and still plays. */
    @Test fun whatIsKnownStands() = assertEquals(Contents.SOME, contentsShown(Contents.SOME, none))
}
