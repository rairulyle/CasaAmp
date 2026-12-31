/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.car

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.annotation.OptIn
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.media.MediaConstants
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.skullpluggery.casaamp.playback.PlaybackService
import com.skullpluggery.casaamp.core.library.LibraryMembers
import org.koin.android.ext.android.get

/* CasaAmp's own screens in a car whose Android Auto knows the media templates; any other lists the browse tree of the media
   session instead. */
class CasaCarAppService : CarAppService() {
    @SuppressLint("PrivateResource") // Google's own list of hosts, for apps to use as it is.
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()
        }

    override fun onCreateSession(sessionInfo: SessionInfo): Session = CarSession { session ->
        CarApp(session.carContext, session, get(), get(), get(), get(), get<LibraryMembers>().changes)
    }
}

private class CarSession(private val appOf: (Session) -> CarApp) : Session() {
    private var app: CarApp? = null

    override fun onCreateScreen(intent: Intent): Screen {
        val car = appOf(this).also { app = it }
        lifecycle.addObserver(PlaybackHold(car))
        if (wantsPlayer(intent)) car.showNowPlaying()
        return CarTabsScreen(car)
    }

    override fun onNewIntent(intent: Intent) {
        if (wantsPlayer(intent)) app?.showNowPlaying()
    }

    private fun wantsPlayer(intent: Intent) = intent.action == MediaConstants.ACTION_SHOW_MEDIA_PLAYBACK
}

/* Without the service there is no media session, whose player the car shows. */
@OptIn(UnstableApi::class)
private class PlaybackHold(private val app: CarApp) : DefaultLifecycleObserver {
    private var controller: ListenableFuture<MediaController>? = null

    override fun onCreate(owner: LifecycleOwner) {
        val context = app.carContext.applicationContext
        controller = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        app.followSession()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        controller?.let(MediaController::releaseFuture)
        controller = null
    }
}
