package ru.mesh.expressive

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.mesh.expressive.data.remote.GitHubReleaseInfo
import ru.mesh.expressive.data.remote.officialUpdateApk
import ru.mesh.expressive.data.remote.officialUpdateApkUrls
import ru.mesh.expressive.data.remote.officialReleaseTag
import ru.mesh.expressive.util.FileTransfer
import ru.mesh.expressive.util.TransferSizeException
import java.io.IOException

class NetworkDownloadTest {
    @get:Rule val folder = TemporaryFolder()
    private val request = Request.Builder().url("https://example.test/file").build()
    private fun response(request: Request, content: String, status: Int = 200) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(status).message("Test")
        .body(content.toResponseBody()).build()

    @Test fun interruptedGetRetriesOnce() {
        var attempts = 0
        val client = OkHttpClient.Builder().addInterceptor {
            if (++attempts == 1) throw IOException("Connection reset")
            response(it.request(), "complete")
        }.build()
        val destination = folder.newFile("download")
        FileTransfer(client).download(request, { destination })
        assertEquals(2, attempts)
        assertEquals("complete", destination.readText())
    }

    @Test fun incompleteBodyDoesNotReplacePreviouslyDownloadedFile() {
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), "") }.build()
        val destination = folder.newFile("download").apply { writeText("previous") }
        assertThrows(IOException::class.java) { FileTransfer(client).download(request, { destination }) }
        assertEquals("previous", destination.readText())
        assertTrue(folder.root.resolve(".pending").listFiles().orEmpty().isEmpty())
    }

    @Test fun forbiddenFilesAreNotRetried() {
        var attempts = 0
        val client = OkHttpClient.Builder().addInterceptor {
            attempts++
            response(it.request(), "", 403)
        }.build()
        assertThrows(IOException::class.java) { FileTransfer(client).download(request, { folder.newFile() }) }
        assertEquals(1, attempts)
    }

    @Test fun websiteFallbackRequiresOfficialVersionLink() {
        val prefix = "https://github.com/sodaperec0-dot/GptRep/releases/tag/"
        assertEquals("v3.0.1", officialReleaseTag(prefix + "v3.0.1"))
        assertNull(officialReleaseTag(prefix + "v3.0.1?next=x"))
        assertNull(officialReleaseTag("https://example.test/releases/tag/v3.0.1"))
    }

    @Test fun updateDownloadRequiresAStableNewerVersionAndOfficialAsset() {
        val url = "https://github.com/sodaperec0-dot/GptRep/releases/download/v4.0.2/ReMesh.apk"
        val legacy = url.replace("ReMesh.apk", "mesh-expressive.apk")
        assertEquals(listOf(url, legacy), officialUpdateApkUrls("v4.0.2"))
        val release = GitHubReleaseInfo("v4.0.2", "ReMesh", "", "", url)
        assertEquals(url, officialUpdateApk(release, "4.0.1"))
        assertEquals(legacy, officialUpdateApk(release.copy(apkDownloadUrl = legacy), "4.0.1"))
        assertNull(officialUpdateApk(release, "4.0.2"))
        assertNull(officialUpdateApk(release.copy(apkDownloadUrl = "$url?other"), "4.0.1"))
        assertNull(officialUpdateApk(release.copy(tagName = "v4.0.2-beta"), "4.0.1"))
    }

    @Test fun oversizedDownloadDoesNotOverwriteOrRetry() {
        var attempts = 0
        val client = OkHttpClient.Builder().addInterceptor {
            attempts++
            response(it.request(), "too large")
        }.build()
        val destination = folder.newFile("previous.apk").apply { writeText("previous") }
        assertThrows(TransferSizeException::class.java) {
            FileTransfer(client).download(request, { destination }, maxBytes = 5)
        }
        assertEquals(1, attempts)
        assertEquals("previous", destination.readText())
    }

    @Test fun verifiedWifiWinsRegardlessOfArrivalOrder() {
        assertTrue(directNetworkRank(true, true) > directNetworkRank(true, false))
        assertTrue(directNetworkRank(true, false) > directNetworkRank(false, true))
    }
}
