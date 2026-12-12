package ru.mesh.expressive.data.remote

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.mesh.expressive.BuildConfig
import ru.mesh.expressive.util.FileTransfer
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

private const val MaxApkBytes = 64L * 1024 * 1024

internal class ReleaseApkDownload(private val context: Context) {
    suspend fun download(release: GitHubReleaseInfo, onProgress: (Int) -> Unit): String =
        runInterruptible(Dispatchers.IO) {
            val url = officialUpdateApk(release, BuildConfig.VERSION_NAME)
                ?: throw InvalidReleaseApk("Ссылка на APK не соответствует официальному релизу.")
            val name = "ReMesh-${release.tagName.removePrefix("v")}.apk"
            val temporary = File.createTempFile("remesh-update-", ".apk", context.cacheDir)
            try {
                val request = Request.Builder().url(url).header("User-Agent", "ReMesh-Android").build()
                transfer.download(request, { temporary }, maxBytes = MaxApkBytes,
                    progress = { onProgress((it * 100).toInt()) })
                verify(release, temporary)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    publishToDownloads(temporary, name)
                } else {
                    publishToAppDownloads(temporary, name)
                }
            } finally {
                temporary.delete()
            }
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun publishToDownloads(file: File, name: String): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val destination = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Не удалось создать файл в загрузках.")
        try {
            val output = resolver.openOutputStream(destination) ?: throw IOException("Не удалось открыть файл в загрузках.")
            output.use { file.inputStream().use { input -> input.copyTo(it) } }
            val completed = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            if (resolver.update(destination, completed, null, null) != 1) {
                throw IOException("Не удалось завершить сохранение APK.")
            }
        } catch (failure: Exception) {
            runCatching { resolver.delete(destination, null, null) }
            throw failure
        }
        // The system resolves file-name collisions only when the pending entry is published.
        return runCatching {
            resolver.query(destination, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull().orEmpty()
    }

    private fun publishToAppDownloads(file: File, name: String): String {
        val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: throw IOException("Хранилище загрузок недоступно.")
        val destination = File(directory, name)
        val pending = File.createTempFile(".remesh-update-", ".part", directory)
        try {
            file.copyTo(pending, overwrite = true)
            Files.move(pending.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            return name
        } finally {
            pending.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun verify(release: GitHubReleaseInfo, file: File) {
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
    if (!isNewerRelease(release.tagName, installed)) return null
    return release.apkDownloadUrl?.takeIf { it in officialUpdateApkUrls(release.tagName) }
}
