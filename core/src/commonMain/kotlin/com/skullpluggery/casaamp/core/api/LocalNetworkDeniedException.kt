package com.skullpluggery.casaamp.core.api

import kotlinx.io.IOException

/** The system keeps the app off the local network, where this address is, until the user allows it. */
class LocalNetworkDeniedException(cause: Throwable? = null) : IOException("The app may not use the local network", cause)
