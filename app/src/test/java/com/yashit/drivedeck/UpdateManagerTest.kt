package com.yashit.drivedeck

import com.yashit.drivedeck.core.GitHubReleaseParser
import com.yashit.drivedeck.core.VersionComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManagerTest {

    @Test
    fun comparesNewerEqualOlderAndMultiDigitVersions() {
        assertTrue(VersionComparator.isNewer("v1.1.0", "1.0.0"))
        assertTrue(VersionComparator.isNewer("1.2.0", "1.1.9"))
        assertTrue(VersionComparator.isNewer("v1.10.0", "v1.2.0"))
        assertTrue(VersionComparator.isNewer("v2.0.0", "1.99.99"))

        assertFalse(VersionComparator.isNewer("v1.1.0", "1.1.0"))
        assertFalse(VersionComparator.isNewer("1.1.0", "v1.1.0"))

        assertFalse(VersionComparator.isNewer("v1.0.9", "1.1.0"))
        assertFalse(VersionComparator.isNewer("v1.0.0", "2.0.0"))
    }

    @Test
    fun rejectsMalformedTagsSafely() {
        assertNull(VersionComparator.parse(""))
        assertNull(VersionComparator.parse("abc"))
        assertNull(VersionComparator.parse("v1.x.0"))
        assertNull(VersionComparator.parse("1.2"))
        assertNull(VersionComparator.parse("1.2.3.4"))

        assertFalse(VersionComparator.isNewer("latest", "1.0.0"))
        assertFalse(VersionComparator.isNewer("v1.2", "1.0.0"))
        assertFalse(VersionComparator.isNewer("v1.2.0", "bad"))
        assertFalse(VersionComparator.isNewer("", "1.0.0"))
    }

    @Test
    fun parsesValidGitHubReleaseJson() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "body": "Bug fixes and improvements",
              "assets": [
                {
                  "name": "notes.txt",
                  "browser_download_url": "https://github.com/Yashit07/DriveDeck/releases/download/v1.2.0/notes.txt",
                  "size": 120
                },
                {
                  "name": "app-release.apk",
                  "browser_download_url": "https://github.com/Yashit07/DriveDeck/releases/download/v1.2.0/app-release.apk",
                  "size": 4500000
                }
              ]
            }
        """.trimIndent()
        val result = GitHubReleaseParser.parseLatest(json)
        assertTrue(result.isSuccess)
        val info = result.getOrNull()
        assertNotNull(info)
        assertEquals("v1.2.0", info!!.tag)
        assertEquals("1.2.0", info.versionName)
        assertEquals("app-release.apk", info.apkName)
        assertEquals(4500000L, info.apkSizeBytes)
        assertEquals("Bug fixes and improvements", info.notes)
    }

    @Test
    fun rejectsMalformedJsonMissingApkAndUntrustedUrls() {
        assertTrue(GitHubReleaseParser.parseLatest("{not valid json").isFailure)
        assertTrue(GitHubReleaseParser.parseLatest("""{"tag_name":"bad","assets":[]}""").isFailure)
        assertTrue(GitHubReleaseParser.parseLatest("""{"tag_name":"v1.2.0","assets":[]}""").isFailure)

        val evilUrlJson = """
            {
              "tag_name": "v1.2.0",
              "body": "evil",
              "assets": [
                {
                  "name": "app-release.apk",
                  "browser_download_url": "https://evil.example.com/app-release.apk",
                  "size": 1000
                }
              ]
            }
        """.trimIndent()
        assertTrue(GitHubReleaseParser.parseLatest(evilUrlJson).isFailure)
    }
}
