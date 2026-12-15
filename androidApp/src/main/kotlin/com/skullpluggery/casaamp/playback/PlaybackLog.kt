package com.skullpluggery.casaamp.playback

import co.touchlab.kermit.Logger

/* Read in a logcat capture a day later, so each line names one decision. They carry enum names,
   counts, booleans and exception class names only: never the token, the server's address, a config,
   an endpoint or a session, whose toString can hold them. */
internal fun playbackLog(area: String): Logger = Logger.withTag("CasaAmp.$area")
