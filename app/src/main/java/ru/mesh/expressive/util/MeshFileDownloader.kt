package ru.mesh.expressive.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import ru.mesh.expressive.data.local.SessionManager
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

sealed class DownloadResult {
    data class Success(val uri: Uri, val fileName: String, val mimeType: String) : DownloadResult()
    data class Error(val message: String) : DownloadResult()
}

object MeshFileDownloader {

    private val transfer = FileTransfer(OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val origin = request.tag(HttpUrl::class.java)
            val destination = request.url
            val forwarded = if (origin != null &&
                (destination.host != origin.host || destination.port != origin.port || destination.scheme != origin.scheme)) {
                request.newBuilder().removeHeader("Authorization").removeHeader("Profile-Id")
                    .removeHeader("x-mes-subsystem").removeHeader("client-type").build()
            } else request
            chain.proceed(forwarded)
        }.build())

    fun getMimeType(fileName: String): String {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "odt" -> "application/vnd.oasis.opendocument.text"
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "doc" -> "application/msword"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "xls" -> "application/vnd.ms-excel"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "ppt" -> "application/vnd.ms-powerpoint"
            "zip" -> "application/zip"
            "rar" -> "application/x-rar-compressed"
            "7z" -> "application/x-7z-compressed"
            "txt" -> "text/plain"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "*/*"
        }
    }

    private fun getStorageDir(context: Context): File = File(context.filesDir, "mesh_attachments").apply { mkdirs() }

    fun getAttachmentFile(context: Context, fileName: String): File {
        val safeName = fileName.replace(Regex("[/\\\\:?*\"<>|]"), "_")
        val target = File(getStorageDir(context), safeName)
        if (!target.exists() && safeName !in setOf(".", "..", ".pending")) {
            val legacy = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?.resolve("mesh_attachments")?.resolve(safeName)
            if (legacy?.isFile == true) {
                runCatching {
                    val temp = File.createTempFile("attachment-", ".part", target.parentFile)
                    try {
                        legacy.copyTo(temp, overwrite = true)
                        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
                        legacy.delete()
                    } finally {
                        temp.delete()
                    }
                }
            }
        }
        return target
    }

    fun isDownloaded(context: Context, fileName: String): Boolean {
        val file = getAttachmentFile(context, fileName)
        return file.exists() && file.length() > 0
    }

    fun getDownloadedFileNames(context: Context): Set<String> {
        val legacy = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.resolve("mesh_attachments")
        return listOfNotNull(getStorageDir(context), legacy).asSequence()
            .flatMap { it.listFiles().orEmpty().asSequence() }
            .filter { it.isFile && it.length() > 0 && !it.name.endsWith(".part") }
            .map { it.name }.toSet()
    }

    fun getFileUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    suspend fun downloadFile(
        context: Context,
        url: String,
        suggestedFileName: String,
        sessionManager: SessionManager? = null
    ): DownloadResult = withContext(Dispatchers.IO) {
        if (url.isBlank()) {
            return@withContext DownloadResult.Error("Ссылка на файл пуста")
        }

        try {
            val baseSchoolUrl = (sessionManager?.getActiveRegion()?.apiSchoolUrl
                ?: ru.mesh.expressive.data.remote.RegionRegistry.currentRegion.apiSchoolUrl).trimEnd('/')
            val fullUrl = when {
                url.startsWith("http://") || url.startsWith("https://") ->
                    ru.mesh.expressive.data.remote.RegionRegistry.rewriteUrl(url)
                url.startsWith("/") -> "$baseSchoolUrl$url"
                else -> "$baseSchoolUrl/$url"
            }

            val target = fullUrl.toHttpUrlOrNull()
            if (target == null || !target.isHttps || target.username.isNotEmpty() || target.password.isNotEmpty()) {
                return@withContext DownloadResult.Error("Для вложения нужна безопасная ссылка HTTPS")
            }
            val requestBuilder = Request.Builder().url(target).tag(HttpUrl::class.java, target)
            if (sessionManager != null && ru.mesh.expressive.data.remote.RegionRegistry
                    .canSendDiaryCredentials(target, sessionManager.getActiveRegion())) {
                val token = sessionManager.authToken
                if (!token.isNullOrBlank()) {
                    val bearer = if (token.startsWith("Bearer ", ignoreCase = true)) token else "Bearer $token"
                    requestBuilder.addHeader("Authorization", bearer)
                }
                val profId = sessionManager.profileId
                if (profId.isNotBlank()) {
                    requestBuilder.addHeader("Profile-Id", profId)
                }
                requestBuilder.addHeader("x-mes-subsystem", "familymp")
                requestBuilder.addHeader("client-type", "diary-mobile")
            }

            val localFile = transfer.download(requestBuilder.build(), destination = { response ->
                // Извлечение имени файла из Content-Disposition или URL
                var resolvedName = suggestedFileName.trim()
                val disposition = response.header("Content-Disposition")
                if (disposition != null) {
                    val utf8Match = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(disposition)
                    if (utf8Match != null) {
                        resolvedName = java.net.URLDecoder.decode(utf8Match.groupValues[1], "UTF-8")
                    } else {
                        val plainMatch = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(disposition)
                        if (plainMatch != null) {
                            resolvedName = plainMatch.groupValues[1]
                        }
                    }
                }

                if (resolvedName.isBlank() || resolvedName == "Файл") {
                    val pathSegment = Uri.parse(fullUrl).lastPathSegment
                    if (!pathSegment.isNullOrBlank()) {
                        resolvedName = pathSegment
                    }
                }
                if (resolvedName.isBlank()) {
                    resolvedName = "mesh_file_${System.currentTimeMillis()}"
                }

                getAttachmentFile(context, resolvedName.takeUnless { it == "." || it == ".." || it == ".pending" } ?: "mesh_file")
            })
            val resolvedName = localFile.name
            val mimeType = getMimeType(resolvedName)

            val savedUri = getFileUri(context, localFile)
            DownloadResult.Success(savedUri, resolvedName, mimeType)
        } catch (e: Exception) {
            DownloadResult.Error(e.localizedMessage ?: "Ошибка скачивания файла")
        }
    }

    fun openFile(context: Context, uri: Uri, mimeType: String, title: String = "Открыть файл") {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, title).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(context, "Не найдено приложение для открытия файла", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFile(context: Context, fileName: String) {
        try {
            val localFile = getAttachmentFile(context, fileName)
            if (!localFile.exists()) return
            val uri = getFileUri(context, localFile)
            val mimeType = getMimeType(fileName)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Поделиться файлом").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(context, "Не удалось поделиться файлом", Toast.LENGTH_SHORT).show()
        }
    }
}
