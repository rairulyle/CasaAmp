package com.skullpluggery.casaamp.diagnostics

import com.skullpluggery.casaamp.core.diagnostics.LogRing
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CrashFileTest {
    private val file = File.createTempFile("crash", ".json").also { it.delete() }
    private val system = Thread.getDefaultUncaughtExceptionHandler()
    private val ring = LogRing { 5_000 }

    @AfterTest
    fun restore() {
        Thread.setDefaultUncaughtExceptionHandler(system)
        file.delete()
    }

    @Test
    fun aCrashIsKeptUntilItIsDeletedAndStillReachesTheSystem() {
        var passedOn: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, error -> passedOn = error }
        val crashes = CrashFile(file)
        crashes.keepCrashes(ring, "0.1.0 · dev · f39db582") { 6_500 }
        ring.add("Playing", "speaker#1, playing, item#1")
        val error = IllegalStateException("no answer from music.example.com")
        Thread.getDefaultUncaughtExceptionHandler()?.uncaughtException(Thread.currentThread(), error)
        assertEquals(error, passedOn)
        val kept = assertNotNull(CrashFile(file).read())
        assertEquals("java.lang.IllegalStateException", kept.stack.first())
        assertEquals(listOf("-0:01.5 Playing: speaker#1, playing, item#1"), kept.log)
        assertTrue("music.example.com" !in file.readText())
        crashes.delete()
        assertNull(crashes.read())
    }

    @Test
    fun aFileThatCannotBeReadIsNoCrash() {
        file.writeText("{")
        assertNull(CrashFile(file).read())
    }
}
