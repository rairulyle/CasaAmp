package com.skullpluggery.casaamp.core.tls

import com.skullpluggery.casaamp.core.api.ClientCertificateRequiredException
import com.skullpluggery.casaamp.core.api.LocalNetworkDeniedException
import okhttp3.ConnectionPool
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.UnknownHostException
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

class ClientKey(val privateKey: PrivateKey, val chain: List<X509Certificate>)

/** The device's own certificate store. */
fun interface ClientKeyStore {
    /** Null when the store has no such certificate, or the app may not use it. May block. */
    fun load(alias: String): ClientKey?
}

/* What a proxy answers when the handshake went through and the certificate is missing or not accepted: nginx turns
   its own 495 and 496 into 400, others answer 403. */
private val refusals = setOf(400, 403, 495, 496)

/**
 * How every connection to a server is encrypted. Each OkHttp client that may talk to one goes through [installOn], so
 * they all present the certificate [aliasFor] names for a server (see `ServerAddress.tlsEndpoint`), and a server that
 * refuses for want of one fails the call with [ClientCertificateRequiredException].
 *
 * [keys] is read only when a server asks for a certificate, and plain http never comes here.
 */
class ServerTls internal constructor(
    private val keys: ClientKeyStore,
    trust: Lazy<X509TrustManager>,
    private val aliasFor: (endpoint: String) -> String?,
) {
    constructor(keys: ClientKeyStore, aliasFor: (endpoint: String) -> String?) : this(keys, lazy(::platformTrust), aliasFor)

    private val trust by trust
    private val endpoints = ConcurrentHashMap<String, EndpointTls>()
    private val pools = CopyOnWriteArrayList<ConnectionPool>()

    fun installOn(client: OkHttpClient.Builder): OkHttpClient.Builder {
        val pool = ConnectionPool()
        pools += pool
        return client.connectionPool(pool).sslSocketFactory(Sockets(), trust).addInterceptor(::namingRefusals)
    }

    /* A connection or TLS session made with one certificate must not serve once another is chosen or it is removed. */
    private fun tlsOf(endpoint: String): EndpointTls {
        val alias = aliasFor(endpoint)
        val known = endpoints[endpoint]
        if (known != null && known.alias == alias) return known
        val current = checkNotNull(endpoints.compute(endpoint) { _, latest -> latest?.takeIf { it.alias == alias } ?: EndpointTls(alias, keys, trust) })
        if (known != null) pools.forEach { it.evictAll() }
        return current
    }

    private fun namingRefusals(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.isHttps) return chain.proceed(request)
        val tls = tlsOf(request.url.endpoint)
        val response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            throw if (!chain.call().isCanceled() && tls.isRefusal(e)) ClientCertificateRequiredException(e) else e
        }
        if (tls.isRefusal(response.code)) {
            response.close()
            throw ClientCertificateRequiredException()
        }
        tls.answered()
        return response
    }

    private inner class Sockets : SSLSocketFactory() {
        private val platform by lazy { SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }.socketFactory }

        private fun at(host: String, port: Int) = tlsOf("$host:$port").sockets

        override fun getDefaultCipherSuites(): Array<String> = platform.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = platform.supportedCipherSuites
        override fun createSocket(socket: Socket, host: String, port: Int, autoClose: Boolean): Socket = at(host, port).createSocket(socket, host, port, autoClose)
        override fun createSocket(host: String, port: Int): Socket = at(host, port).createSocket(host, port)
        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            at(host, port).createSocket(host, port, localHost, localPort)
        override fun createSocket(host: InetAddress, port: Int): Socket = at(host.hostName, port).createSocket(host, port)
        override fun createSocket(host: InetAddress, port: Int, localHost: InetAddress, localPort: Int): Socket =
            at(host.hostName, port).createSocket(host, port, localHost, localPort)
    }
}

/* What OkHttp trusts on its own: on Android, the authorities the app's network security configuration names. */
private fun platformTrust(): X509TrustManager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    .apply { init(null as KeyStore?) }
    .trustManagers.filterIsInstance<X509TrustManager>().single()

private val HttpUrl.endpoint get() = "$host:$port"

/* The encryption of one server, and what it said about certificates. A server's request for one is the only sure sign
   that it wants one: the failure that follows looks different for every proxy, and some answer a plain 400. */
private class EndpointTls(val alias: String?, private val keys: ClientKeyStore, trust: X509TrustManager) {
    @Volatile private var asked = false
    @Volatile private var accepted = false

    val sockets: SSLSocketFactory by lazy {
        SSLContext.getInstance("TLS").apply { init(arrayOf(Presenting()), arrayOf(trust), null) }.socketFactory
    }

    fun answered() {
        if (asked) accepted = true
    }

    fun isRefusal(status: Int) = asked && !accepted && status in refusals

    /* With several addresses for one host, the attempts after the first are only noted on its failure. */
    fun isRefusal(failure: IOException): Boolean = asked && (listOf(failure) + failure.suppressed).any(::isRefusalItself)

    /* With TLS 1.3 the refusal comes after the handshake, and can show as no more than a closed connection. */
    private fun isRefusalItself(failure: Throwable): Boolean = when (failure) {
        is SSLPeerUnverifiedException -> false
        is SSLException -> generateSequence<Throwable>(failure) { it.cause }.none { it is CertificateException }
        is ConnectException, is NoRouteToHostException, is UnknownHostException, is InterruptedIOException, is LocalNetworkDeniedException -> false
        is IOException -> !accepted
        else -> false
    }

    private inner class Presenting : X509ExtendedKeyManager() {
        @Volatile private var key: ClientKey? = null

        /* Read anew for every handshake: the certificate can be removed from the device, or installed again, meanwhile. */
        private fun choose(): String? {
            asked = true
            key = alias?.let(keys::load)
            return alias.takeIf { key != null }
        }

        override fun chooseClientAlias(keyTypes: Array<String>?, issuers: Array<Principal>?, socket: Socket?) = choose()
        override fun chooseEngineClientAlias(keyTypes: Array<String>?, issuers: Array<Principal>?, engine: SSLEngine?) = choose()
        override fun getCertificateChain(alias: String?): Array<X509Certificate>? = key?.chain?.toTypedArray()
        override fun getPrivateKey(alias: String?): PrivateKey? = key?.privateKey
        override fun getClientAliases(keyType: String?, issuers: Array<Principal>?): Array<String>? = alias?.let { arrayOf(it) }
        override fun getServerAliases(keyType: String?, issuers: Array<Principal>?): Array<String>? = null
        override fun chooseServerAlias(keyType: String?, issuers: Array<Principal>?, socket: Socket?): String? = null
    }
}
