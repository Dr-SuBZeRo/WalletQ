package com.walletq.feature.more

import com.walletq.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class GitHubLatestReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("name") val name: String? = null,
    @SerialName("html_url") val htmlUrl: String = ""
)

sealed interface UpdateCheckResult {
    data class UpToDate(
        val installedVersion: String,
        val latestVersion: String,
        val releaseUrl: String
    ) : UpdateCheckResult

    data class UpdateAvailable(
        val installedVersion: String,
        val latestVersion: String,
        val releaseTitle: String?,
        val releaseUrl: String
    ) : UpdateCheckResult

    data class Error(
        val message: String,
        val releasesUrl: String = RELEASES_PAGE_URL
    ) : UpdateCheckResult

    companion object {
        const val RELEASES_PAGE_URL = "https://github.com/Dr-SuBZeRo/WalletQ/releases"
    }
}

data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val isPreRelease: Boolean = false
) : Comparable<SemanticVersion> {

    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        // A stable release (isPreRelease = false) is newer than a pre-release of the same version
        return when {
            isPreRelease == other.isPreRelease -> 0
            isPreRelease -> -1
            else -> 1
        }
    }

    companion object {
        fun parse(raw: String): SemanticVersion? {
            val trimmed = raw.trim().removePrefix("v").removePrefix("V")
            if (trimmed.isEmpty()) return null
            val withoutBuild = trimmed.substringBefore("+")
            val hasPreRelease = "-" in withoutBuild
            val core = withoutBuild.substringBefore("-")
            val parts = core.split(".")
            if (parts.isEmpty() || parts.size > 3) return null
            val major = parts.getOrNull(0)?.toIntOrNull() ?: return null
            val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
            if (major < 0 || minor < 0 || patch < 0) return null
            return SemanticVersion(major, minor, patch, isPreRelease = hasPreRelease)
        }

        fun isNewerVersion(candidateRaw: String, installedRaw: String): Boolean {
            val candidate = parse(candidateRaw) ?: return false
            val installed = parse(installedRaw) ?: return false
            return candidate > installed
        }
    }
}

@Singleton
class GitHubUpdateChecker @Inject constructor() {

    suspend fun checkLatestRelease(
        installedVersion: String = BuildConfig.VERSION_NAME
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(LATEST_RELEASE_API_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "WalletQ-Android/$installedVersion")
            }

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_FORBIDDEN || code == 429) {
                return@withContext UpdateCheckResult.Error(
                    message = "GitHub rate limit reached. Please try again later or open Releases directly."
                )
            }
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return@withContext UpdateCheckResult.Error(
                    message = "No published GitHub release was found yet."
                )
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Error(
                    message = "Could not check for updates (HTTP $code)."
                )
            }

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parseLatestReleaseJson(body = body, installedVersion = installedVersion)
        } catch (_: IOException) {
            UpdateCheckResult.Error(
                message = "Unable to reach GitHub. Check your internet connection and try again."
            )
        } catch (_: Exception) {
            UpdateCheckResult.Error(
                message = "Unexpected error while checking for updates."
            )
        } finally {
            connection?.disconnect()
        }
    }

    internal fun parseLatestReleaseJson(
        body: String,
        installedVersion: String
    ): UpdateCheckResult {
        val release = JSON.decodeFromString<GitHubLatestReleaseDto>(body)
        val tagName = release.tagName.trim()
        if (tagName.isEmpty()) {
            return UpdateCheckResult.Error("Release metadata did not include a version tag.")
        }
        val normalizedLatest = tagName.removePrefix("v").removePrefix("V")
        if (SemanticVersion.parse(normalizedLatest) == null) {
            return UpdateCheckResult.Error("Unrecognized release version format: $tagName")
        }

        val rawUrl = release.htmlUrl.trim()
        val safeReleaseUrl = if (rawUrl.startsWith(ALLOWED_RELEASE_URL_PREFIX)) {
            rawUrl
        } else {
            UpdateCheckResult.RELEASES_PAGE_URL
        }
        val releaseTitle = release.name?.trim()?.takeIf { it.isNotEmpty() }

        return if (SemanticVersion.isNewerVersion(normalizedLatest, installedVersion)) {
            UpdateCheckResult.UpdateAvailable(
                installedVersion = installedVersion,
                latestVersion = normalizedLatest,
                releaseTitle = releaseTitle,
                releaseUrl = safeReleaseUrl
            )
        } else {
            UpdateCheckResult.UpToDate(
                installedVersion = installedVersion,
                latestVersion = normalizedLatest,
                releaseUrl = safeReleaseUrl
            )
        }
    }

    companion object {
        const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/Dr-SuBZeRo/WalletQ/releases/latest"
        private const val ALLOWED_RELEASE_URL_PREFIX =
            "https://github.com/Dr-SuBZeRo/WalletQ/"
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 8_000
        private val JSON = Json { ignoreUnknownKeys = true }
    }
}
