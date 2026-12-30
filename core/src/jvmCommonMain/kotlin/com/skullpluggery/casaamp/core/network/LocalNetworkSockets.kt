package com.skullpluggery.casaamp.core.network

import com.skullpluggery.casaamp.core.api.LocalNetworkDeniedException
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.net.UnknownHostException
import javax.net.SocketFactory

/**
 * How every connection to a server is made while the system may keep the app off the local network. Each OkHttp client that
 * may talk to one goes through [installOn], so a call that ends there for want of the permission fails with
 * [LocalNetworkDeniedException].
 *
 * [missing] says whether the permission is, and [sameNetwork] whether an address is on the network this device is on, as a
 * public IPv6 address can be. What counts is the address a name leads to, never the name.
 */
class LocalNetworkSockets(
    private val missing: () -> Boolean,
    private val sameNetwork: (InetAddress) -> Boolean,
    private val refuses: (InetSocketAddress) -> Boolean = ::systemRefuses,
    private val dns: Dns = Dns.SYSTEM,
) {
    fun installOn(client: OkHttpClient.Builder): OkHttpClient.Builder =
        client.socketFactory(Sockets()).dns(::lookup).addInterceptor(::namingRefusals)

    /* The system alone knows: the same address is guarded on Wi-Fi and free through a VPN. */
    internal fun admit(endpoint: InetSocketAddress) {
        if (missing() && endpoint.address?.let(::mayBeGuarded) == true && refuses(endpoint)) throw LocalNetworkDeniedException()
    }

    private fun mayBeGuarded(address: InetAddress): Boolean = when (address.hostAddress?.let(::placeOf)) {
        AddressPlace.LOCAL_NETWORK, AddressPlace.OVERLAY -> true
        AddressPlace.THIS_DEVICE, AddressPlace.INTERNET, null -> sameNetwork(address)
    }

    /* Names that end in .local are asked for on the local network itself. */
    private fun lookup(host: String): List<InetAddress> = try {
        dns.lookup(host)
    } catch (e: UnknownHostException) {
        throw if (host.endsWith(".local") && missing()) LocalNetworkDeniedException(e) else e
    }

    /* Of a name with several addresses, OkHttp reports the first failure and puts the others under it. */
    private fun namingRefusals(chain: Interceptor.Chain): Response = try {
        chain.proceed(chain.request())
    } catch (e: IOException) {
        throw e.suppressed.firstOrNull { it is LocalNetworkDeniedException } ?: e
    }

    private inner class Sockets : SocketFactory() {
        override fun createSocket(): Socket = object : Socket() {
            override fun connect(endpoint: SocketAddress?, timeout: Int) {
                (endpoint as? InetSocketAddress)?.let(::admit)
                super.connect(endpoint, timeout)
            }
        }

        override fun createSocket(host: String, port: Int): Socket = createSocket(InetAddress.getByName(host), port)
        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            createSocket(InetAddress.getByName(host), port, localHost, localPort)
        override fun createSocket(host: InetAddress, port: Int): Socket = createSocket().apply { connect(InetSocketAddress(host, port)) }
        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket = createSocket().apply {
            bind(InetSocketAddress(localAddress, localPort))
            connect(InetSocketAddress(address, port))
        }
    }
}

/* A connection the system stops only times out, as one to a server that is off does. An empty datagram on the same way is
   refused at once, and by name. */
private fun systemRefuses(endpoint: InetSocketAddress): Boolean = try {
    DatagramSocket().use { it.send(DatagramPacket(ByteArray(0), 0, endpoint)) }
    false
} catch (e: IOException) {
    generateSequence<Throwable>(e) { it.cause }.any { "EPERM" in it.message.orEmpty() }
}
