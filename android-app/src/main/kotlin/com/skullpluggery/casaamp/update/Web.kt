package com.skullpluggery.casaamp.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.net.toUri

/* False where this device has no browser. Not to be asked on a television, which may have a stand-in that only says so. */
fun Context.openPage(url: String): Boolean = try {
    startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
    true
} catch (_: ActivityNotFoundException) {
    false
}

fun Context.isOnline(): Boolean = getSystemService(ConnectivityManager::class.java)
    .run { getNetworkCapabilities(activeNetwork) }
    ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
