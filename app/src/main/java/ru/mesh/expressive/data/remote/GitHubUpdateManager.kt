package ru.mesh.expressive.data.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.mesh.expressive.BuildConfig
import java.net.HttpURLConnection
import ru.mesh.expressive.util.FileTransfer
import ru.mesh.expressive.util.HttpStatusException
import java.io.IOException
import java.net.URL
import java.time.LocalDate

data class GitHubReleaseInfo(
    val tagName: String,
    val name: String,
    val body: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val publishedOn: LocalDate? = null
)

class GitHubUpdateManager {

    companion object {
        private val transfer = FileTransfer()
        private const val GITHUB_REPO = "sodaperec0-dot/GptRep"
        const val RELEASES_URL = "https://github.com/$GITHUB_REPO/releases"
    }

    suspend fun checkForUpdates(): GitHubReleaseInfo? = latestRelease().takeIf {
        it.apkDownloadUrl != null && isNewerRelease(it.tagName, BuildConfig.VERSION_NAME)
    }

    suspend fun latestRelease(): GitHubReleaseInfo = withContext(Dispatchers.IO) {
        try {
            checkNotNull(parseRelease(JSONObject(fetchReleases("/latest")))) { "Invalid latest release" }
        } catch (failure: IOException) {
            // The unauthenticated API quota is shared by everyone behind the same public IP.
            if (failure is HttpStatusException && failure.status !in setOf(403, 429) && failure.status < 500) throw failure
            latestFromWebsite()
        }
    }

    suspend fun releaseHistory(): List<GitHubReleaseInfo> = withContext(Dispatchers.IO) {
        val releases = JSONArray(fetchReleases("?per_page=30"))
        (0 until releases.length()).mapNotNull { releases.optJSONObject(it)?.let(::parseRelease) }
    }

    private fun fetchReleases(suffix: String): String {
        val connection = (URL("https://api.github.com/repos/$GITHUB_REPO/releases$suffix")
            .openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "ReMesh-Android")
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            if (connection.responseCode !in 200..299) throw HttpStatusException(connection.responseCode)
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun latestFromWebsite(): GitHubReleaseInfo {
        val connection = (URL("$RELEASES_URL/latest").openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = "HEAD"
            connectTimeout = 8000
            readTimeout = 8000
        }
        val tag = try {
            if (connection.responseCode !in 300..399) throw IOException("GitHub: нет ссылки на релиз")
            officialReleaseTag(connection.getHeaderField("Location")) ?: throw IOException("Некорректный адрес релиза")
        } finally {
            connection.disconnect()
        }
        val apk = "$RELEASES_URL/download/$tag/mesh-expressive.apk"
        val probe = (URL(apk).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            connectTimeout = 8000
            readTimeout = 8000
        }
        val hasApk = try {
            when (val code = probe.responseCode) {
                in 200..299 -> true
                404 -> false
                else -> throw HttpStatusException(code)
            }
        } finally {
            probe.disconnect()
        }
        return GitHubReleaseInfo(tag, "ReMesh ${tag.removePrefix("v")}", "", "$RELEASES_URL/tag/$tag", apk.takeIf { hasApk })
    }

    private fun parseRelease(json: JSONObject): GitHubReleaseInfo? {
        if (json.optBoolean("draft") || json.optBoolean("prerelease")) return null
        val tag = json.optString("tag_name")
        if (tag != tag.trim() || releaseVersionParts(tag) == null) return null
        val apkUrl = "$RELEASES_URL/download/$tag/mesh-expressive.apk"
        val assets = json.optJSONArray("assets")
        val hasApk = assets != null && (0 until assets.length()).any { index ->
            assets.optJSONObject(index)?.optString("browser_download_url") == apkUrl
        }
        return GitHubReleaseInfo(
            tagName = tag,
            name = json.optString("name").takeIf { !json.isNull("name") && it.isNotBlank() } ?: "ReMesh $tag",
            body = json.optString("body").takeUnless { json.isNull("body") }.orEmpty(),
            htmlUrl = "$RELEASES_URL/tag/$tag",
            apkDownloadUrl = apkUrl.takeIf { hasApk },
            publishedOn = runCatching { LocalDate.parse(json.optString("published_at").take(10)) }.getOrNull()
        )
    }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        tagName: String,
        onProgress: (Float) -> Unit
    ): Result<java.io.File> = withContext(Dispatchers.IO) {
        try {
            require(releaseVersionParts(tagName) != null && downloadUrl == "$RELEASES_URL/download/$tagName/mesh-expressive.apk")
            val request = okhttp3.Request.Builder().url(downloadUrl).header("User-Agent", "ReMesh-Android").build()
            val outFile = transfer.download(request, { java.io.File(context.cacheDir, "mesh_update_$tagName.apk") }, onProgress)
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

internal fun officialReleaseTag(location: String?): String? {
    val prefix = "${GitHubUpdateManager.RELEASES_URL}/tag/"
    return location?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.takeIf { releaseVersionParts(it) != null && it == it.trim() }
}
