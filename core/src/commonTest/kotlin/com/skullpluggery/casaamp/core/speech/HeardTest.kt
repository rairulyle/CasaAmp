package com.skullpluggery.casaamp.core.speech

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HeardTest {
    @Test
    fun theLikeliestCandidateIsTakenWithoutTheSpaceAroundIt() {
        assertEquals("quiet quill", bestHeard(listOf(" quiet quill ", "quiet quilt")))
        assertEquals("quill", bestHeard(listOf("  ", "quill")))
    }

    @Test
    fun nothingHeardIsNull() {
        assertNull(bestHeard(emptyList()))
        assertNull(bestHeard(listOf("", " ")))
    }
}
