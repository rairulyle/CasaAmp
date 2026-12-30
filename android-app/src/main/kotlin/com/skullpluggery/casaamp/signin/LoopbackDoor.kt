package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.session.OpenDoor
import com.skullpluggery.casaamp.core.session.ReturnDoor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket

private const val LOOPBACK = "127.0.0.1"
private const val PATH = "/return"
private const val BACKLOG = 50
const val MAX_LOOPBACK_CONNECTIONS = 32
const val LOOPBACK_CONNECTION_MILLIS = 2_000

/**
 * Takes this device's own browser back at an address of the device itself. A link to an app can be claimed by any other app,
 * and servers before one-time codes put the token in it; a connection to this port reaches only the app that holds it.
 *
 * So the port is never let go, whatever is sent to it and however a sign-in ends: any app may connect to it, and one that got it
 * closed could bind it and be handed the token. There is one door for as long as the app runs, and every sign-in uses its port.
 * Nothing is counted against anyone: the way in is a secret of 244 bits, not a code that could be guessed.
 */
class LoopbackDoor(
    private val pageAfter: () -> DeviceSignInPage,
    private val pageForOthers: () -> DeviceSignInPage,
    private val waitForBrowser: (Boolean) -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val listen: () -> ServerSocket = { ServerSocket(0, BACKLOG, InetAddress.getByName(LOOPBACK)) },
) : ReturnDoor {
    private val lock = Any()
    private var server: SmallServer? = null
    private var latest: Visit? = null

    override suspend fun open(onReturn: (secret: String, query: String) -> (() -> Unit)?, onLost: () -> Unit): OpenDoor? = withContext(io) {
        val visit = Visit(pageAfter(), pageForOthers(), onReturn, onLost)
        val port = synchronized(lock) {
            val held = server?.takeUnless { it.isClosed }?.also { it.host = visit } ?: try {
                SmallServer(listen(), visit, now)
            } catch (_: IOException) {
                return@withContext null
            }
            server = held
            latest = visit
            held.port
        }
        waitForBrowser(true)
        visit.apply { address = "http://$LOOPBACK:$port$PATH" }
    }

    private inner class Visit(
        private val page: DeviceSignInPage,
        private val otherPage: DeviceSignInPage,
        private val onReturn: (secret: String, query: String) -> (() -> Unit)?,
        private val onLost: () -> Unit,
    ) : Host, OpenDoor {
        override lateinit var address: String
        override val maxConnections = MAX_LOOPBACK_CONNECTIONS
        override val connectionMillis = LOOPBACK_CONNECTION_MILLIS
        override val replacesUnfinished = true

        /* A page also for what is nobody's return: it may be a browser from an earlier sign-in, whose address may hold a token,
           and the page takes that out of the tab. */
        override fun answer(connection: Connection, request: Request?) {
            val act = request?.takeIf { it.isGet && it.path.startsWith("$PATH/") }?.let { onReturn(it.path.removePrefix("$PATH/"), it.query) }
            try {
                synchronized(lock) { server }?.respond(connection, 404, if (act != null) page else otherPage)
            } finally {
                act?.invoke()
            }
        }

        override fun lost() = onLost()

        override fun close() {
            if (synchronized(lock) { latest === this }) waitForBrowser(false)
        }
    }
}
