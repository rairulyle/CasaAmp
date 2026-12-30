package com.skullpluggery.casaamp.playback

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged

private val log = playbackLog("Service")

/* Any app can stop a service that is open to all, but not one that is bound: so this app binds its own for as long as it is
   wanted, and no longer. The connection itself carries nothing. */
class ServiceHold(private val bind: () -> Unit, private val unbind: () -> Unit) {
    suspend fun follow(wanted: Flow<Boolean>) {
        var held = false
        wanted.distinctUntilChanged().collect { hold ->
            if (hold) bind() else if (held) unbind()
            held = hold
        }
    }

    companion object {
        fun of(context: Context): ServiceHold {
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder) = Unit
                override fun onServiceDisconnected(name: ComponentName) = Unit
                override fun onNullBinding(name: ComponentName) = Unit
            }
            return ServiceHold(
                bind = {
                    val bound = context.bindService(Intent(context, PlaybackService::class.java), connection, Context.BIND_AUTO_CREATE)
                    log.i { "holding the service: $bound" }
                },
                unbind = {
                    context.unbindService(connection)
                    log.i { "letting the service go" }
                },
            )
        }
    }
}
