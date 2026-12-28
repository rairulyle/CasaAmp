package com.skullpluggery.casaamp.playback

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import com.skullpluggery.casaamp.core.diagnostics.LogRing

private const val APP_TAG = "CasaAmp."

/* Read a day later, in a logcat capture or in a report from the Diagnostics page, so each line names one
   decision. They carry enum names, counts, booleans and exception class names only: never the token, the
   server's address, a config, an endpoint or a session, whose toString can hold them, nor anyone's name. */
internal fun playbackLog(area: String): Logger = Logger.withTag(APP_TAG + area)

/* The audio module's lines stay out: they can name the server's host. */
internal class RingLogWriter(private val ring: LogRing) : LogWriter() {
    override fun isLoggable(tag: String, severity: Severity): Boolean = tag.startsWith(APP_TAG)

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) = ring.add(tag.removePrefix(APP_TAG), message)
}
