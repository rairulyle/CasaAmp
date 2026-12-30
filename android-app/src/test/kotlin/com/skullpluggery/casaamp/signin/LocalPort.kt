package com.skullpluggery.casaamp.signin

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.assertFailsWith

/* As another app would try to take it. */
internal fun assertPortHeld(port: Int) {
    assertFailsWith<IOException> { ServerSocket(port, 1, InetAddress.getByName("127.0.0.1")).close() }
}
