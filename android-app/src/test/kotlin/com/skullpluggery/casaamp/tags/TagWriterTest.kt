package com.skullpluggery.casaamp.tags

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TagWriterTest {
    @Test fun writingIsOfferedOnlyWhereItWorks() {
        assertTrue(offersTagWriting(television = false, hasNfc = true, switchedOn = true))
        assertFalse(offersTagWriting(television = true, hasNfc = true, switchedOn = true))
        assertFalse(offersTagWriting(television = false, hasNfc = false, switchedOn = false))
        assertFalse(offersTagWriting(television = false, hasNfc = true, switchedOn = false))
    }

    @Test fun aTagThatCannotTakeItSaysWhy() {
        assertNull(tagRefusal(writable = true, capacity = 137, size = 137))
        assertEquals(TagWriteResult.TOO_SMALL, tagRefusal(writable = true, capacity = 137, size = 138))
        assertEquals(TagWriteResult.NOT_WRITABLE, tagRefusal(writable = false, capacity = 48, size = 138))
    }
}
