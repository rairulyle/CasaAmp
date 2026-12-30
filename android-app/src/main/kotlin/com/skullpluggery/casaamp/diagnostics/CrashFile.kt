package com.skullpluggery.casaamp.diagnostics

import com.skullpluggery.casaamp.core.diagnostics.CrashRecord
import com.skullpluggery.casaamp.core.diagnostics.LogRing
import com.skullpluggery.casaamp.core.diagnostics.crashStackOf
import java.io.File
import kotlinx.serialization.json.Json

private const val LINES_BEFORE = 40

/** The last crash, in the app's own storage until it was reported. */
class CrashFile(private val file: File) {
    fun read(): CrashRecord? = runCatching { Json.decodeFromString<CrashRecord>(file.readText()) }.getOrNull()

    fun write(record: CrashRecord) {
        file.writeText(Json.encodeToString(record))
    }

    fun delete() {
        file.delete()
    }
}

/* The system's own handler then ends the app as it always does, whatever becomes of the file. */
internal fun CrashFile.keepCrashes(ring: LogRing, build: String, now: () -> Long) {
    val next = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        runCatching { write(crashRecordOf(error, ring, build, now())) }
        next?.uncaughtException(thread, error)
    }
}

internal fun crashRecordOf(error: Throwable, ring: LogRing, build: String, at: Long) =
    CrashRecord(at, build, crashStackOf(error), ring.linesBefore(at).takeLast(LINES_BEFORE))
