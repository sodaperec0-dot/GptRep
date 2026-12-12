package ru.mesh.expressive.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONException
import ru.mesh.expressive.BuildConfig
import java.net.HttpURLConnection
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
    val publishedOn: LocalDate? = null,
    val apkSha256: String? = null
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
        try {
            val latest = parseRelease(JSONObject(fetchReleases("/latest"))) ?: throw IOException("Некорректный релиз")
            if (latest.apkDownloadUrl != null) latest else {
                val history = try {
                    releaseHistory()
                } catch (_: IOException) {
                    emptyList()
                } catch (_: JSONException) {
                    emptyList()
                }
                latestAndroidRelease(latest, history)
            }
        } catch (_: JSONException) {
            latestFromWebsite()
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
        val apk = officialUpdateApkUrls(tag).firstOrNull(::isApkAvailable)
        return GitHubReleaseInfo(tag, "ReMesh ${tag.removePrefix("v")}", "", "$RELEASES_URL/tag/$tag", apk)
    }

    private fun isApkAvailable(apk: String): Boolean {
        val probe = (URL(apk).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            connectTimeout = 8000
            readTimeout = 8000
        }
        return try {
            when (val code = probe.responseCode) {
                in 200..299 -> true
                404 -> false
                else -> throw HttpStatusException(code)
            }
        } finally {
            probe.disconnect()
        }
    }

    private fun parseRelease(json: JSONObject): GitHubReleaseInfo? {
        if (json.optBoolean("draft") || json.optBoolean("prerelease")) return null
        val tag = json.optString("tag_name")
        if (tag != tag.trim() || releaseVersionParts(tag) == null) return null
        val assets = json.optJSONArray("assets")
        val byUrl = assets?.let { list ->
            (0 until list.length()).mapNotNull(list::optJSONObject)
                .associateBy { it.optString("browser_download_url") }
        }.orEmpty()
        val apkUrl = officialUpdateApkUrls(tag).firstOrNull(byUrl::containsKey)
        val asset = apkUrl?.let(byUrl::get)
        return GitHubReleaseInfo(
            tagName = tag,
            name = json.optString("name").takeIf { !json.isNull("name") && it.isNotBlank() } ?: "ReMesh $tag",
            body = json.optString("body").takeUnless { json.isNull("body") }.orEmpty(),
            htmlUrl = "$RELEASES_URL/tag/$tag",
            apkDownloadUrl = apkUrl,
            publishedOn = runCatching { LocalDate.parse(json.optString("published_at").take(10)) }.getOrNull(),
            apkSha256 = asset?.optString("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
        )
    }
}

internal fun officialReleaseTag(location: String?): String? {
    val prefix = "${GitHubUpdateManager.RELEASES_URL}/tag/"
    return location?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.takeIf { releaseVersionParts(it) != null && it == it.trim() }
}


internal fun officialUpdateApkUrls(tag: String): List<String> {
    if (tag != tag.trim() || releaseVersionParts(tag) == null) return emptyList()
    val base = "${GitHubUpdateManager.RELEASES_URL}/download/$tag"
    return listOf("$base/ReMesh.apk", "$base/mesh-expressive.apk")
}

/** Keep the newest release carrying a known Android asset when GitHub's Latest is for another platform. */
internal fun latestAndroidRelease(latest: GitHubReleaseInfo, history: List<GitHubReleaseInfo>): GitHubReleaseInfo {
    if (latest.apkDownloadUrl != null) return latest
    return history.filter { release -> release.apkDownloadUrl?.let { it in officialUpdateApkUrls(release.tagName) } == true }
        .reduceOrNull { best, candidate -> if (isNewerRelease(candidate.tagName, best.tagName)) candidate else best }
        ?: latest
}
