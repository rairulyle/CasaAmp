package com.skullpluggery.casaamp.signin

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.skullpluggery.casaamp.MainActivity
import com.skullpluggery.casaamp.R

private const val CHANNEL = "sign_in"
private const val NOTIFICATION = 7201

/*
 * Android freezes an app about a minute after another one covers it, and a frozen app cannot answer the browser that comes
 * back. This holds it off for the three minutes a short service gets. After that the browser's last page waits until CasaAmp is
 * opened again, which then still takes the sign-in.
 */
class BrowserWaitService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channel = NotificationChannel(CHANNEL, getString(R.string.sign_in_channel), NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val app = Intent.makeMainActivity(ComponentName(this, MainActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.sign_in_waiting))
            .setContentIntent(PendingIntent.getActivity(this, 0, app, PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else 0
        /* Refused when the app has left the front before this runs. */
        if (!startsForeground { ServiceCompat.startForeground(this, NOTIFICATION, notification, type) }) stopSelf()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) = stopSelf()
}

/* ForegroundServiceStartNotAllowedException is an IllegalStateException, and has a name of its own only from Android 12. */
internal fun startsForeground(start: () -> Unit): Boolean = try {
    start()
    true
} catch (_: IllegalStateException) {
    false
} catch (_: SecurityException) {
    false
}

/* Without the service the sign-in still works, as long as it does not take long. */
fun Context.waitForBrowser(waits: Boolean) {
    val service = Intent(this, BrowserWaitService::class.java)
    if (waits) runCatching { startService(service) } else stopService(service)
}
