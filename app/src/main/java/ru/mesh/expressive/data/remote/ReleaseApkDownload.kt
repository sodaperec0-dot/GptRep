package ru.mesh.expressive.data.remote

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.mesh.expressive.BuildConfig
import ru.mesh.expressive.util.FileTransfer
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private const val MaxApkBytes = 64L * 1024 * 1024

internal class ReleaseApkDownload(private val context: Context) {
    private val file = File(context.cacheDir, "verified-remesh-update.apk")

    suspend fun download(release: GitHubReleaseInfo, onProgress: (Int) -> Unit) = runInterruptible(Dispatchers.IO) {
        val apk = officialUpdateApk(release, BuildConfig.VERSION_NAME)
            ?: throw InvalidReleaseApk("Ссылка на APK не соответствует официальному релизу.")
        try {
            val request = Request.Builder().url(apk).header("User-Agent", "ReMesh-Android").build()
            transfer.download(request, { file }, maxBytes = MaxApkBytes, progress = { onProgress((it * 100).toInt()) })
            verify(release)
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    suspend fun save(release: GitHubReleaseInfo, destination: Uri) = withContext(Dispatchers.IO) {
        require(destination.scheme == "content")
        verify(release)
        val output = context.contentResolver.openOutputStream(destination)
            ?: throw IOException("Не удалось открыть файл для записи.")
        output.use { file.inputStream().use { input -> input.copyTo(it) } }
        file.delete()
        Unit
    }

    @Suppress("DEPRECATION")
    private fun verify(release: GitHubReleaseInfo) {
        if (!file.isFile) throw InvalidReleaseApk("APK не найден. Скачайте его заново.")
        release.apkSha256?.let { expected ->
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { stream ->
                val bytes = ByteArray(32 * 1024)
                var count = stream.read(bytes)
                while (count > 0) {
                    digest.update(bytes, 0, count)
                    count = stream.read(bytes)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!expected.equals(actual, ignoreCase = true)) {
                throw InvalidReleaseApk("Контрольная сумма APK не совпадает с данными GitHub.")
            }
        }
        val packages = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
            else PackageManager.GET_SIGNATURES
        val installed = packages.getPackageInfo(context.packageName, flags)
        val candidate = packages.getPackageArchiveInfo(file.path, flags)
            ?: throw InvalidReleaseApk("Android не смог прочитать скачанный APK. Скачайте его заново.")
        if (candidate.packageName != context.packageName ||
            releaseVersionParts(candidate.versionName.orEmpty()) != releaseVersionParts(release.tagName) ||
            candidate.code() <= installed.code()
        ) throw InvalidReleaseApk("Скачанный APK не соответствует новой версии ReMesh.")
        val currentSigners = installed.signers()
        if (currentSigners.isEmpty() || currentSigners != candidate.signers()) {
            throw InvalidReleaseApk("Подпись APK отличается от подписи установленного ReMesh.")
        }
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.code() = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun PackageInfo.signers() =
        (if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures).orEmpty().toSet()

    private companion object {
        val transfer = FileTransfer(OkHttpClient.Builder()
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .build())
    }
}

internal class InvalidReleaseApk(message: String) : IOException(message)

internal fun officialUpdateApk(release: GitHubReleaseInfo, installed: String): String? {
    val tag = release.tagName
    if (tag != tag.trim() || !isNewerRelease(tag, installed)) return null
    val expected = "${GitHubUpdateManager.RELEASES_URL}/download/$tag/mesh-expressive.apk"
    return release.apkDownloadUrl?.takeIf { it == expected }
}
