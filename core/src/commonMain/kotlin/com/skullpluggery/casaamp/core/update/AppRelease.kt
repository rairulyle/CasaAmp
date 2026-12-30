package com.skullpluggery.casaamp.core.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/* What the release workflow names the builds it makes without a tag. */
private const val TEST_BUILD_PREFIX = "0.0."

/** Where CasaAmp's releases are listed for the app (`api`) and for people (`web`). */
data class ReleaseSite(val api: String, private val web: String) {
    val list: String get() = "$api?per_page=30"

    fun page(tag: String): String = "$web/tag/$tag"

    /** The page of the installed version. A build that no version tag stands for gets the list of releases. */
    fun pageOfInstalled(version: String, isRelease: Boolean): String =
        if (isRelease && !version.startsWith(TEST_BUILD_PREFIX)) page("v$version") else web

    companion object {
        val github = ReleaseSite("https://api.github.com/repos/rairulyle/CasaAmp/releases", "https://github.com/rairulyle/CasaAmp/releases")
    }
}

@Serializable
data class AppRelease(val version: String, val notes: String, val page: String)

@Serializable
private data class ListedRelease(@SerialName("tag_name") val tag: String, val draft: Boolean = false, val body: String? = null)

private val json = Json { ignoreUnknownKeys = true }

/* Without drafts and tags that are no version. */
fun releasesOf(listed: String, site: ReleaseSite): List<AppRelease> = json.decodeFromString<List<ListedRelease>>(listed)
    .filter { !it.draft && ReleaseVersion.parse(it.tag) != null }
    .map { AppRelease(it.tag.removePrefix("v"), it.body.orEmpty(), site.page(it.tag)) }

/* Pre-releases are for those who already run one. */
fun newestFor(installed: String, releases: List<AppRelease>): AppRelease? {
    val current = ReleaseVersion.parse(installed) ?: return null
    return releases
        .mapNotNull { release -> ReleaseVersion.parse(release.version)?.let { it to release } }
        .filter { (version, _) -> version > current && (current.isPreRelease || !version.isPreRelease) }
        .maxByOrNull { (version, _) -> version }
        ?.second
}
