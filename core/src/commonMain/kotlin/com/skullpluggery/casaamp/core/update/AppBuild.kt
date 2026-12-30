package com.skullpluggery.casaamp.core.update

import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR

/* What the release workflow names the builds it makes without a tag; their names end in the commit. */
private const val TEST_BUILD_PREFIX = "0.0."

private const val RELEASE = "release"
private const val SHORTEST_COMMIT = 7

/** `commit` is short, and empty where it was built without git. `versionGiven` is false for a version nobody named. */
data class AppBuild(val version: String, val number: Int, val type: String, val commit: String, val dirty: Boolean, val versionGiven: Boolean) {
    val isRelease: Boolean get() = type == RELEASE

    /** A version tag stands for it, with a page of its own. */
    val isTagged: Boolean get() = isRelease && versionGiven && !version.startsWith(TEST_BUILD_PREFIX)

    /** Tells it apart from every other build: `0.1.0-beta.5` for a tagged release, `0.1.0 · dev · f39db582` for another. */
    val identity: String get() = listOfNotNull(version, kind, shownCommit).joinToString(DETAIL_SEPARATOR)

    private val kind get() = if (type == "debug") "dev" else type.takeUnless { isRelease }

    private val shownCommit: String?
        get() = when {
            commit.isEmpty() -> null
            dirty -> "$commit-dirty"
            isTagged || version.contains(commit.take(SHORTEST_COMMIT)) -> null
            else -> commit
        }
}
