package com.skullpluggery.casaamp.core.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CrashTest {
    private fun fail(): Nothing = throw IllegalStateException("no answer from music.example.com for listener", java.io.IOException("token abc"))

    @Test
    fun aCrashIsToldWithoutItsWords() {
        val stack = crashStackOf(runCatching { fail() }.exceptionOrNull()!!)
        assertEquals("java.lang.IllegalStateException", stack.first())
        assertTrue(stack[1].startsWith("  at com.skullpluggery.casaamp.core.diagnostics.CrashTest.fail:"), stack[1])
        assertTrue("caused by java.io.IOException" in stack)
        assertTrue(stack.none { line -> listOf("music.example", "listener", "token").any { it in line } })
    }
}
