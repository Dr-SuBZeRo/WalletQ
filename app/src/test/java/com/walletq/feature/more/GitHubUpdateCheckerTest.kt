package com.walletq.feature.more

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdateCheckerTest {

    private val checker = GitHubUpdateChecker()

    @Test
    fun `semantic version comparison detects newer versions accurately`() {
        assertTrue(SemanticVersion.isNewerVersion("1.0.2", "1.0.1"))
        assertTrue(SemanticVersion.isNewerVersion("v1.1.0", "1.0.9"))
        assertTrue(SemanticVersion.isNewerVersion("2.0.0", "1.9.9"))
        assertTrue(SemanticVersion.isNewerVersion("1.0.1", "1.0.1-rc1"))

        assertFalse(SemanticVersion.isNewerVersion("1.0.1", "1.0.1"))
        assertFalse(SemanticVersion.isNewerVersion("v1.0.0", "1.0.1"))
        assertFalse(SemanticVersion.isNewerVersion("1.0.1-beta", "1.0.1"))
    }

    @Test
    fun `invalid version strings return null safely`() {
        assertNull(SemanticVersion.parse(""))
        assertNull(SemanticVersion.parse("invalid"))
        assertNull(SemanticVersion.parse("1.2.3.4"))
        assertFalse(SemanticVersion.isNewerVersion("bad-tag", "1.0.1"))
    }

    @Test
    fun `parseLatestReleaseJson returns UpdateAvailable when remote tag is newer`() {
        val json = """
            {
              "tag_name": "v1.1.0",
              "name": "WalletQ v1.1.0",
              "html_url": "https://github.com/Dr-SuBZeRo/WalletQ/releases/tag/v1.1.0"
            }
        """.trimIndent()

        val result = checker.parseLatestReleaseJson(json, installedVersion = "1.0.1")
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val available = result as UpdateCheckResult.UpdateAvailable
        assertEquals("1.1.0", available.latestVersion)
        assertEquals("WalletQ v1.1.0", available.releaseTitle)
        assertEquals("https://github.com/Dr-SuBZeRo/WalletQ/releases/tag/v1.1.0", available.releaseUrl)
    }

    @Test
    fun `parseLatestReleaseJson returns UpToDate when installed version matches latest`() {
        val json = """
            {
              "tag_name": "v1.0.1",
              "html_url": "https://github.com/Dr-SuBZeRo/WalletQ/releases/tag/v1.0.1"
            }
        """.trimIndent()

        val result = checker.parseLatestReleaseJson(json, installedVersion = "1.0.1")
        assertTrue(result is UpdateCheckResult.UpToDate)
        assertEquals("1.0.1", (result as UpdateCheckResult.UpToDate).latestVersion)
    }

    @Test
    fun `parseLatestReleaseJson sanitizes unexpected release url`() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "html_url": "https://evil.example.com/phish"
            }
        """.trimIndent()

        val result = checker.parseLatestReleaseJson(json, installedVersion = "1.0.1")
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        assertEquals(
            UpdateCheckResult.RELEASES_PAGE_URL,
            (result as UpdateCheckResult.UpdateAvailable).releaseUrl
        )
    }
}
