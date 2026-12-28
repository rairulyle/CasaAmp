package com.skullpluggery.casaamp.signin

import android.content.Context
import android.security.KeyChain
import android.security.KeyChainException
import com.skullpluggery.casaamp.core.tls.ClientKey
import com.skullpluggery.casaamp.core.tls.ClientKeyStore

/* Android's certificate store. It gives a key only for a certificate the user chose for this app. */
class AndroidClientKeys(private val context: Context) : ClientKeyStore {
    override fun load(alias: String): ClientKey? = try {
        KeyChain.getPrivateKey(context, alias)?.let { key ->
            KeyChain.getCertificateChain(context, alias)?.let { ClientKey(key, it.toList()) }
        }
    } catch (_: KeyChainException) {
        null
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        null
    }
}
