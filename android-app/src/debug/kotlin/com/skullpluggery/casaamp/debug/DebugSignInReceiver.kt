package com.skullpluggery.casaamp.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import com.skullpluggery.casaamp.core.session.MaSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/* Signs an emulator in from local.properties without anyone typing or seeing the password: .superpowers/sign-in.sh
   sends the three values base64-encoded, so no character of them meets the shell. */
class DebugSignInReceiver : BroadcastReceiver(), KoinComponent {
    private val session: MaSession by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val (url, username, password) = listOf("url", "username", "password").map { key ->
            intent.getStringExtra(key)?.let { String(Base64.decode(it, Base64.DEFAULT)) } ?: return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                session.leave()
                Log.i("DebugSignIn", session.signIn(url, username, password)::class.simpleName.orEmpty())
            } finally {
                pending.finish()
            }
        }
    }
}
