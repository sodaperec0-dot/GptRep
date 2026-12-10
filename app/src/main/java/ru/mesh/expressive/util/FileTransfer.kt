package ru.mesh.expressive.util

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

/** Retry read-only downloads once. Keep the platform DNS and network on both attempts. */
internal class FileTransfer(private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .build()) {
    private val retryClient = client.newBuilder().dns(object : Dns {
        override fun lookup(hostname: String) = client.dns.lookup(hostname).sortedBy { it !is Inet4Address }
    }).build()

    fun download(
        request: Request,
        destination: (Response) -> File,
        maxBytes: Long = Long.MAX_VALUE,
        progress: (Float) -> Unit = {},
    ): File {
        try {
            return fetch(client, request, destination, maxBytes, progress)
        } catch (failure: IOException) {
            if (failure is HttpStatusException || failure is TransferSizeException) throw failure
            return fetch(retryClient, request, destination, maxBytes, progress)
        }
    }

    private fun fetch(
        client: OkHttpClient,
        request: Request,
        destination: (Response) -> File,
        maxBytes: Long,
        progress: (Float) -> Unit,
    ): File {
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw HttpStatusException(response.code)
            val body = response.body ?: throw IOException("Тело ответа пустое")
            val target = destination(response)
            val directory = File(target.parentFile, ".pending")
            directory.mkdirs()
            val temporary = File.createTempFile("download-", ".part", directory)
            try {
                val expected = body.contentLength()
                if (expected > maxBytes) throw TransferSizeException()
                var received = 0L
                body.byteStream().use { input ->
                    temporary.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            received += count
                            if (received > maxBytes) throw TransferSizeException()
                            output.write(buffer, 0, count)
                            if (expected > 0) progress((received.toFloat() / expected).coerceIn(0f, 1f))
                        }
                    }
                }
                if (received == 0L || expected >= 0 && received != expected) throw IOException("Файл получен не полностью")
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                progress(1f)
                target
            } finally {
                temporary.delete()
            }
        }
    }
}

internal class HttpStatusException(val status: Int) : IOException("HTTP $status")

internal class TransferSizeException : IOException("Файл превышает ограничение размера")
