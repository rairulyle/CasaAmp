package com.skullpluggery.casaamp.signin

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.net.toUri
import com.skullpluggery.casaamp.ui.common.isTelevision

/* What androidx.browser's CustomTabsIntent puts in its intent. Without a session of its own the browser still opens its tab over
   this app; one that knows no custom tabs opens the page as any other. */
private const val TAB_SESSION = "android.support.customtabs.extra.SESSION"
private const val TAB_KEEPS_NOTHING = "androidx.browser.customtabs.extra.ENABLE_EPHEMERAL_BROWSING"

/* What its CustomTabsClient looks for: a browser that can open such a tab names the category in its service. */
private const val TABS_SERVICE = "android.support.customtabs.action.CustomTabsService"
private const val CAN_KEEP_NOTHING = "androidx.browser.customtabs.category.EphemeralBrowsing"

private fun viewing(url: String) = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)

/* A television has no browser, only a stand-in that says so, and no way to type into one. */
fun hasBrowser(context: Context): Boolean =
    !isTelevision(context) && viewing("https://www.example.com").resolveActivity(context.packageManager) != null

/** Whether the browser can open a tab that forgets what was done in it, the sign-in the server leaves there included. */
fun browserCanKeepNothing(context: Context): Boolean {
    val browser = viewing("https://www.example.com").resolveActivity(context.packageManager)?.packageName ?: return false
    val service = Intent(TABS_SERVICE).addCategory(CAN_KEEP_NOTHING).setPackage(browser)
    return context.packageManager.resolveService(service, PackageManager.GET_RESOLVED_FILTER) != null
}

/** Always the browser, never a view of this app's own, which could read what is typed there. False if none opened. */
fun Activity.openInBrowser(url: String, keepNothing: Boolean): Boolean = try {
    startActivity(viewing(url).putExtras(Bundle().apply { putBinder(TAB_SESSION, null) }).putExtra(TAB_KEEPS_NOTHING, keepNothing))
    true
} catch (_: ActivityNotFoundException) {
    false
}
