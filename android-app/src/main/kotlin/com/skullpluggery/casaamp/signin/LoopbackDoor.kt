package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.session.ReturnDoor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val LOOPBACK = "127.0.0.1"

/**
 * Takes this device's own browser back at an address of the device itself. A link to an app can be claimed by any other app,
 * and servers before one-time codes put the token in it; a connection to this port reaches only the app that holds it.
 */
class LoopbackDoor(
    private val portal: SignInPortal,
    private val pageAfter: () -> DeviceSignInPage,
    private val waitForBrowser: (Boolean) -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ReturnDoor {
    override suspend fun open(onReturn: (secret: String, query: String) -> (() -> Unit)?): String? {
        val links = object : BrowserLinks {
            override val afterReturn = pageAfter()

            override suspend fun start(method: Int, returnAddress: String): String? = null

            override fun returned(secret: String, query: String) = onReturn(secret, query)
        }
        val opened = withContext(io) { portal.open(LOOPBACK, page = { null }, links) {} } ?: return null
        waitForBrowser(true)
        return "http://$LOOPBACK:${opened.port}/${opened.code}/return"
    }

    override fun close() {
        portal.close()
        waitForBrowser(false)
    }
}
