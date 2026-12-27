package fr.husi.bg

import fr.husi.ktx.blankAsNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

internal const val RELEASE_LIST_PAGE_SIZE = 10

internal const val PLUGIN_RELEASE_TAG_PREFIX = "plugin-"

/** Qanat republishes every build under this one tag, see `.github/workflows/qanat.yml`. */
internal const val ROLLING_RELEASE_TAG = "qanat-dev"

private val ROLLING_BUILD_NUMBER = Regex("""\bbuild (\d+)\b""")

@Serializable
internal data class GithubRelease(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String = "",
    val body: String = "",
    val draft: Boolean = false,
    @SerialName("html_url")
    val htmlUrl: String = "",
    val assets: List<GithubReleaseAsset> = emptyList(),
)

/**
 * The build number in the title of a rolling release (`Qanat dev build 14`), which is also the
 * APK's version code. Null for any other release.
 */
internal fun GithubRelease.rollingBuildNumber(): Int? {
    if (tagName != ROLLING_RELEASE_TAG) return null
    return ROLLING_BUILD_NUMBER.find(name)?.groupValues?.get(1)?.toIntOrNull()
}

@Serializable
internal data class GithubReleaseAsset(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    val size: Long = 0L,
    val digest: String? = null,
)

private const val SHA256_DIGEST_PREFIX = "sha256:"

internal fun GithubReleaseAsset.sha256Hex(): String? = digest
    ?.takeIf { it.startsWith(SHA256_DIGEST_PREFIX) }
    ?.removePrefix(SHA256_DIGEST_PREFIX)
    ?.lowercase()
    ?.blankAsNull()

internal const val GITHUB_NEW_TOKEN_URL = "https://github.com/settings/tokens/new?description=husi"

internal fun githubApiLatestReleaseUrl(fullName: String): String =
    "https://api.github.com/repos/$fullName/releases/latest"

internal fun githubApiReleasesUrl(fullName: String): String =
    "https://api.github.com/repos/$fullName/releases?per_page=$RELEASE_LIST_PAGE_SIZE"

internal fun githubReleaseDownloadUrl(fullName: String, tag: String, assetName: String): String =
    "${githubRepositoryUrl(fullName)}/releases/download/$tag/$assetName"
