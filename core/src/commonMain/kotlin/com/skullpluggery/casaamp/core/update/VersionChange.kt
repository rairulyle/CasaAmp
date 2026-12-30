package com.skullpluggery.casaamp.core.update

enum class VersionChange { FIRST_INSTALL, SAME, UPDATED }

/** [lastSeen] is the version that ran here before, or null if none is known. */
fun versionChange(lastSeen: String?, installed: String): VersionChange = when (lastSeen) {
    null -> VersionChange.FIRST_INSTALL
    installed -> VersionChange.SAME
    else -> VersionChange.UPDATED
}
