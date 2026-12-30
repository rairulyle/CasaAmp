package com.skullpluggery.casaamp.core.update

import com.russhwolf.settings.Settings
import kotlinx.serialization.json.Json

private const val CHECKED_KEY = "checked_at"
private const val FOUND_KEY = "found"
private const val DECLINED_KEY = "declined"
private const val DECLINED_AT_KEY = "declined_at"
private const val DAY_MS = 24 * 60 * 60 * 1000L

/* A clock that was set back must not hold anything up. */
internal fun dayPassed(sinceMs: Long, nowMs: Long): Boolean = nowMs - sinceMs !in 0 until DAY_MS

sealed interface ReleaseCheck {
    data class Found(val release: AppRelease) : ReleaseCheck
    data object UpToDate : ReleaseCheck
    data object Failed : ReleaseCheck
}

/** Newer releases of CasaAmp than the `installed` one. Without a `site` nothing is ever asked or offered. */
class AppReleases(
    private val installed: String,
    var site: ReleaseSite?,
    private val settings: Settings,
    private val enabled: () -> Boolean,
    private val online: () -> Boolean,
    private val fetch: suspend (ReleaseSite) -> List<AppRelease>?,
    private val now: () -> Long,
) {
    /* The release to tell of now, unasked. The server is asked once a day, whatever comes of it; what it said is kept, for
       the user may leave before it can be shown. */
    suspend fun due(): AppRelease? {
        val site = site?.takeIf { enabled() } ?: return null
        if (dayPassed(settings.getLong(CHECKED_KEY, 0), now()) && online()) check(site)
        return stored()?.let { newestFor(installed, listOf(it)) }?.takeUnless(::declinedToday)
    }

    suspend fun checkNow(): ReleaseCheck = site?.let { check(it) } ?: ReleaseCheck.Failed

    private suspend fun check(site: ReleaseSite): ReleaseCheck {
        val releases = fetch(site)
        settings.putLong(CHECKED_KEY, now())
        if (releases == null) return ReleaseCheck.Failed
        val found = newestFor(installed, releases)
        if (found == null) settings.remove(FOUND_KEY) else settings.putString(FOUND_KEY, Json.encodeToString(found))
        return found?.let(ReleaseCheck::Found) ?: ReleaseCheck.UpToDate
    }

    /** Not offered unasked for a day, unless a newer one comes out. */
    fun decline(release: AppRelease) {
        settings.putString(DECLINED_KEY, release.version)
        settings.putLong(DECLINED_AT_KEY, now())
    }

    private fun declinedToday(release: AppRelease): Boolean =
        settings.getStringOrNull(DECLINED_KEY) == release.version && !dayPassed(settings.getLong(DECLINED_AT_KEY, 0), now())

    private fun stored(): AppRelease? =
        settings.getStringOrNull(FOUND_KEY)?.let { runCatching { Json.decodeFromString<AppRelease>(it) }.getOrNull() }
}
