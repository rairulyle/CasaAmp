package com.skullpluggery.casaamp.signin

import android.content.Context
import android.content.Intent
import android.security.KeyChain
import android.security.KeyChainException
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.net.toUri
import com.skullpluggery.casaamp.core.tls.ClientKey
import com.skullpluggery.casaamp.core.tls.ClientKeyStore

private const val KEYCHAIN_PACKAGE = "com.android.keychain"
private const val CHOOSER_ACTION = "com.android.keychain.CHOOSER"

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

/** Android's own dialog for choosing one of the installed certificates; `onChosen` is not called when none was. */
fun interface CertificateChooser {
    fun choose(baseUrl: String, onChosen: (alias: String) -> Unit)
}

/* KeyChain starts its chooser by this name and throws where nothing answers to it, as on some television boxes. */
private fun Context.hasCertificateChooser(): Boolean =
    packageManager.resolveActivity(Intent(CHOOSER_ACTION).setPackage(KEYCHAIN_PACKAGE), 0) != null

/** Null on a device that has no such dialog. */
@Composable
fun rememberCertificateChooser(): CertificateChooser? {
    val activity = LocalActivity.current ?: return null
    return remember(activity) {
        if (!activity.hasCertificateChooser()) null else CertificateChooser { baseUrl, onChosen ->
            KeyChain.choosePrivateKeyAlias(activity, { alias -> alias?.let(onChosen) }, null, null, baseUrl.toUri(), null)
        }
    }
}
