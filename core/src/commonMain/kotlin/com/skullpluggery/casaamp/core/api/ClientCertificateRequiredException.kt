package com.skullpluggery.casaamp.core.api

import kotlinx.io.IOException

/** The server demands a client certificate, and none was offered or the one offered was not accepted. */
class ClientCertificateRequiredException(cause: Throwable? = null) : IOException("The server demands a client certificate", cause)
