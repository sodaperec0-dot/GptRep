package ru.mesh.expressive.data.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.mesh.expressive.BuildConfig
import java.net.HttpURLConnection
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
        private const val GITHUB_REPO = "sodaperec0-dot/GptRep"
        const val RELEASES_URL = "https://github.com/$GITHUB_REPO/releases"
    }

    suspend fun checkForUpdates(): GitHubReleaseInfo? = latestRelease().takeIf {
        it.apkDownloadUrl != null && isNewerRelease(it.tagName, BuildConfig.VERSION_NAME)
    }

    suspend fun latestRelease(): GitHubReleaseInfo = withContext(Dispatchers.IO) {
        checkNotNull(parseRelease(JSONObject(fetchReleases("/latest")))) { "Invalid latest release" }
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
            check(connection.responseCode in 200..299) { "GitHub HTTP ${connection.responseCode}" }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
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
            val client = okhttp3.OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            val req = okhttp3.Request.Builder()
                .url(downloadUrl)
                .addHeader("User-Agent", "MeshExpressive-Android")
                .build()
            val resp = client.newCall(req).execute()
            if (!resp.isSuccessful) {
                return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
            }
            val body = resp.body ?: return@withContext Result.failure(IllegalStateException("Пустой ответ"))
            val totalBytes = body.contentLength()
            val safeTag = tagName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val outFile = java.io.File(context.cacheDir, "mesh_update_$safeTag.apk")
            if (outFile.exists()) outFile.delete()

            body.byteStream().use { input ->
                outFile.outputStream().use { output: java.io.FileOutputStream ->
                    val buf = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        output.write(buf, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                }
            }
            onProgress(1f)
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
