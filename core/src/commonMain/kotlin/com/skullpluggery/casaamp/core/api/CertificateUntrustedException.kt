package com.skullpluggery.casaamp.core.api

import kotlinx.io.IOException

/** The server's certificate is not one this device trusts: of an unknown authority, expired, or for another host. */
class CertificateUntrustedException(cause: Throwable? = null) : IOException("The server's certificate is not trusted", cause)
