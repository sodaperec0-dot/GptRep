package ru.mesh.expressive.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesTest {
    @Test
    fun semanticVersionKeepsItsPublishedTagOnLaterInstalls() {
        val release = bundledReleaseNotes("## 3.0.1\n- Виджеты", "3.1.0").single()
        assertEquals("v3.0.1", release.tagName)
        assertEquals("${GitHubUpdateManager.RELEASES_URL}/tag/v3.0.1", release.htmlUrl)
    }

    @Test
    fun comparisonsUseNumericPartsAndRejectInvalidTags() {
        assertTrue(isNewerRelease("v2.9.6.10", "2.9.6.9"))
        assertTrue(isNewerRelease("v2.9.6.8", "2.9.5.99"))
        assertFalse(isNewerRelease("v2.9.6.0", "2.9.6"))
        assertFalse(isNewerRelease("v2.9.6.8", "2.9.6.8"))
        assertFalse(isNewerRelease("v2.9.7-rc.1", "2.9.6.8"))
        assertNull(releaseVersionParts("2.999999999999.1"))
    }

    @Test
    fun nonAndroidLatestDoesNotHideTheNewestOfficialApk() {
        fun release(tag: String, apk: String? = null) =
            GitHubReleaseInfo(tag, "ReMesh", "", "", apk)

        val latest = release("v4.1.0")
        val v402 = release("v4.0.2", officialUpdateApkUrls("v4.0.2").last())
        val v404 = release("v4.0.4", officialUpdateApkUrls("v4.0.4").first())
        val invalid = release("v4.0.5", "https://example.com/ReMesh.apk")
        assertEquals(v404, latestAndroidRelease(latest, listOf(v402, invalid, v404)))
        assertEquals(latest, latestAndroidRelease(latest, listOf(invalid)))
        assertEquals(v404, latestAndroidRelease(v404, listOf(v402)))
    }

    @Test
    fun bundledBaseNotesBelongToInstalledBuildAndYieldToExactNotes() {
        val markdown = "## 2.9.6\n- Base\n\n## 2.9.6.8\n- First\n\n## 2.9.5.7\n- Older"
        val installed = bundledReleaseNotes(markdown, "2.9.6.8")
        assertEquals(listOf("v2.9.6.8", "v2.9.5.7"), installed.map { it.tagName })
        assertEquals("- First", installed.first().body)
        assertEquals("- Base", bundledReleaseNotes(markdown, "2.9.6.9").first().body)
        assertEquals("", bundledReleaseNotes(markdown, "2.9.6").first().htmlUrl)
        assertEquals(listOf("v2.9.6.8", "v2.9.5.7"), bundledReleaseNotes(markdown, "2.9.7.9").map { it.tagName })
    }

    @Test
    fun historyKeepsPublishedMetadataAndFillsMissingNotesFromTheApp() {
        val bundled = bundledReleaseNotes("## 2.9.6\n- Обновления\n\n## 2.9.5.7\n- Иконки", "2.9.6.8")
        val generatedChangelog = "**Full Changelog**: https://github.com/sodaperec0-dot/GptRep/compare/v2.9.5.7...v2.9.6.8"
        val published = bundled.first().copy(body = generatedChangelog, name = "Published", apkDownloadUrl = "asset")
        val merged = mergeReleaseNotes(listOf(published), bundled)
        assertEquals(2, merged.size)
        assertEquals(published.copy(body = "- Обновления"), merged.first())
        assertEquals(listOf("Исправления", "• Версия 2.9.6"), visibleReleaseNotes("## Исправления\n- Версия `2.9.6`"))
        assertEquals("- Remote", mergeReleaseNotes(listOf(published.copy(body = "- Remote")), bundled).first().body)
    }
}
