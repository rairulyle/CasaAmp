package com.skullpluggery.casaamp.update

import com.skullpluggery.casaamp.BuildConfig
import com.skullpluggery.casaamp.core.update.AppBuild

/** What is installed, as every screen names it. Releases are compared by the version alone. */
val thisBuild = AppBuild(
    version = BuildConfig.VERSION_NAME,
    number = BuildConfig.VERSION_CODE,
    type = BuildConfig.BUILD_TYPE,
    commit = BuildConfig.COMMIT,
    dirty = BuildConfig.DIRTY,
    versionGiven = BuildConfig.VERSION_GIVEN,
)
