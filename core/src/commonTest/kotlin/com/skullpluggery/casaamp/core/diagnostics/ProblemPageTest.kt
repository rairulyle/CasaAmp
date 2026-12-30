package com.skullpluggery.casaamp.core.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProblemPageTest {
    private val facts = ProblemFacts("0.1.0 · dev · f39db582", "Box & Co 4K, Android 14 (API 34)", "2.11.1")

    @Test
    fun theFormIsFilledInByTheIdsOfItsFields() = assertEquals(
        "https://github.com/rairulyle/CasaAmp/issues/new?template=bug-report.yml&title=%5BBug%5D%20" +
            "&version=0.1.0%20%C2%B7%20dev%20%C2%B7%20f39db582&device=Box%20%26%20Co%204K%2C%20Android%2014%20%28API%2034%29&server=2.11.1",
        problemPageOf(facts, report = null).url,
    )

    @Test
    fun aShortReportGoesAlong() {
        val page = problemPageOf(facts, "## Build\nCasaAmp: 1 #2")
        assertTrue(page.holdsReport)
        assertTrue(page.url.endsWith("&diagnostics=%23%23%20Build%0ACasaAmp%3A%201%20%232"), page.url)
    }

    @Test
    fun aLongReportIsLeftOut() {
        val page = problemPageOf(facts, "é".repeat(1_000))
        assertFalse(page.holdsReport)
        assertEquals(problemPageOf(facts, report = null).url, page.url)
    }

    @Test
    fun theLongestFactsStayWellUnderTheLimit() {
        val long = "語".repeat(5_000)
        assertTrue(problemPageOf(ProblemFacts(long, long, long), report = null).url.length <= LONGEST_URL)
    }

    @Test
    fun whatIsNotKnownIsLeftOut() = assertFalse("server=" in problemPageOf(facts.copy(server = ""), report = null).url)
}
