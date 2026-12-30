package com.skullpluggery.casaamp.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import com.skullpluggery.casaamp.core.diagnostics.ReportRow
import com.skullpluggery.casaamp.core.network.AddressPlace
import com.skullpluggery.casaamp.core.network.placeOf
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

private const val HOUR_MILLIS = 3_600_000L
private const val EXITS = 3

private val stores = mapOf(
    "com.android.vending" to "Google Play",
    "com.android.packageinstaller" to "a downloaded file",
    "com.google.android.packageinstaller" to "a downloaded file",
    "com.android.shell" to "adb",
    "org.fdroid.fdroid" to "F-Droid",
    "dev.imranr.obtainium" to "Obtainium",
)

internal fun installerText(installer: String?): String = if (installer == null) "not known, as with adb" else stores[installer] ?: "another app"

internal fun Context.installedBy(): String = installerText(
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            packageManager.getInstallSourceInfo(packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstallerPackageName(packageName)
        }
    }.getOrNull(),
)

internal fun yesOrNo(yes: Boolean) = if (yes) "yes" else "no"

/* What decides whether the app can go on in the background and reach the server. */
internal fun Context.systemRows(now: Long): List<ReportRow> {
    val power = getSystemService(PowerManager::class.java)
    val activities = getSystemService(ActivityManager::class.java)
    return listOf(
        ReportRow("Battery saver", if (power.isPowerSaveMode) "on" else "off"),
        ReportRow("Exempt from battery optimization", yesOrNo(power.isIgnoringBatteryOptimizations(packageName))),
        ReportRow("Restricted in the background", yesOrNo(activities.isBackgroundRestricted)),
        ReportRow("Notifications", if (getSystemService(NotificationManager::class.java).areNotificationsEnabled()) "allowed" else "not allowed"),
        ReportRow("Network", networkText()),
        ReportRow("Last ends of the app", activities.exitText(packageName, now)),
    )
}

private val transports = listOf(
    NetworkCapabilities.TRANSPORT_WIFI to "Wi-Fi",
    NetworkCapabilities.TRANSPORT_ETHERNET to "Ethernet",
    NetworkCapabilities.TRANSPORT_CELLULAR to "mobile data",
)

private fun Context.network(): NetworkCapabilities? = getSystemService(ConnectivityManager::class.java).run { getNetworkCapabilities(activeNetwork) }

/** Whether what the app sends goes through a VPN. */
internal fun Context.vpnActive(): Boolean = network()?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

private fun Context.networkText(): String {
    val network = network() ?: return "none"
    return networkText(
        kinds = transports.filter { (transport, _) -> network.hasTransport(transport) }.map { it.second },
        vpn = vpnActive(),
        metered = getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered,
        online = network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
    )
}

/* A VPN does not always tell what it goes over. */
internal fun networkText(kinds: List<String>, vpn: Boolean, metered: Boolean, online: Boolean): String = (
    kinds.ifEmpty { listOf("of another kind") } +
        listOfNotNull(if (vpn) "VPN active" else "no VPN", "metered".takeIf { metered }, "without internet".takeIf { !online })
    ).joinToString(", ")

private fun ActivityManager.exitText(packageName: String, now: Long): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return "not told by this version"
    return runCatching { getHistoricalProcessExitReasons(packageName, 0, EXITS) }.getOrDefault(emptyList())
        .joinToString(", ") { "${exitReason(it.reason)} ${hoursAgo(now - it.timestamp)}" }
        .ifEmpty { "none known" }
}

private fun hoursAgo(passed: Long) = if (passed < HOUR_MILLIS) "less than an hour ago" else "${passed / HOUR_MILLIS} h ago"

internal fun exitReason(reason: Int): String = when (reason) {
    ApplicationExitInfo.REASON_ANR -> "did not respond"
    ApplicationExitInfo.REASON_CRASH -> "crash"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "too much used"
    ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> "stopped by the user"
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "a permission changed"
    ApplicationExitInfo.REASON_SIGNALED -> "ended by the system"
    ApplicationExitInfo.REASON_EXIT_SELF -> "ended itself"
    ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE, ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "the app was updated"
    else -> "reason $reason"
}

internal fun Context.isFoldable(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)

/** Where the name of a server leads from here. Only the kind of place is kept. */
internal suspend fun placeOfName(host: String): AddressPlace? =
    runInterruptible(Dispatchers.IO) { runCatching { InetAddress.getByName(host).hostAddress }.getOrNull() }?.let(::placeOf)
