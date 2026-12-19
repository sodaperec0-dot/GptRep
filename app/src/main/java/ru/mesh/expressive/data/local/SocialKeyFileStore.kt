package ru.mesh.expressive.data.local

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.gson.Gson
import com.google.gson.JsonParser
import ru.mesh.expressive.shared.ReMeshCredential
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal data class SocialKeyPayload(
    val invite: String,
    val accountId: String = "",
    val label: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Pure-JVM AES-256-GCM codec for `.remeshkey` files.
 * Keeps the raw bearer token encrypted at rest so plain credentials are never written to shared storage.
 */
internal object SocialKeyCodec {
    const val SCHEMA = "remesh-key-v1"
    const val MAX_FILE_BYTES = 64 * 1024

    private const val ENVELOPE_PEPPER = "ReMesh::SocialKeyFile::v1::diktan.ru::AES256GCM"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private val gson = Gson()
    private val random = SecureRandom()

    private fun deriveKey(): SecretKeySpec {
        var digest = MessageDigest.getInstance("SHA-256").digest(ENVELOPE_PEPPER.toByteArray(Charsets.UTF_8))
        repeat(64) { round ->
            val md = MessageDigest.getInstance("SHA-256")
            md.update(digest)
            md.update(round.toByte())
            digest = md.digest()
        }
        return SecretKeySpec(digest, "AES")
    }

    fun encode(payload: SocialKeyPayload): String {
        val token = ReMeshCredential.parse(payload.invite)
            ?: throw IllegalArgumentException("Некорректный ключ аккаунта ReMesh.")
        val canonicalInvite = ReMeshCredential.invite(token)
        val inner = mapOf(
            "invite" to canonicalInvite,
            "accountId" to payload.accountId.trim().take(64),
            "label" to payload.label.trim().take(48),
            "updatedAt" to payload.updatedAt,
        )
        val plaintext = gson.toJson(inner).toByteArray(Charsets.UTF_8)
        val iv = ByteArray(GCM_IV_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plaintext)

        val encoder = Base64.getUrlEncoder().withoutPadding()
        val envelope = linkedMapOf(
            "schema" to SCHEMA,
            "accountId" to payload.accountId.trim().take(64),
            "label" to payload.label.trim().take(48),
            "updatedAt" to payload.updatedAt,
            "iv" to encoder.encodeToString(iv),
            "cipher" to encoder.encodeToString(encrypted),
        )
        return gson.toJson(envelope)
    }

    fun decode(raw: String): SocialKeyPayload {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "Файл-ключ пустой." }
        require(trimmed.length <= MAX_FILE_BYTES) { "Файл-ключ слишком большой." }

        val obj = try {
            JsonParser.parseString(trimmed).asJsonObject
        } catch (_: Exception) {
            throw IllegalArgumentException("Повреждённый файл-ключ .remeshkey.")
        }

        val schema = obj.get("schema")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        require(schema == SCHEMA) { "Неподдерживаемый формат файла-ключа." }

        val ivB64 = obj.get("iv")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val cipherB64 = obj.get("cipher")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        require(ivB64.isNotBlank() && cipherB64.isNotBlank()) { "В файле-ключе отсутствуют данные." }

        val decoder = Base64.getUrlDecoder()
        val iv = runCatching { decoder.decode(ivB64) }.getOrNull()
            ?: throw IllegalArgumentException("Некорректный формат файла-ключа.")
        val encrypted = runCatching { decoder.decode(cipherB64) }.getOrNull()
            ?: throw IllegalArgumentException("Некорректный формат файла-ключа.")
        require(iv.size == GCM_IV_BYTES) { "Некорректный формат файла-ключа." }

        val plaintext = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            throw IllegalArgumentException("Не удалось расшифровать файл-ключ.")
        }

        val inner = try {
            JsonParser.parseString(plaintext).asJsonObject
        } catch (_: Exception) {
            throw IllegalArgumentException("Повреждённые данные внутри файла-ключа.")
        }
        val rawInvite = inner.get("invite")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val token = ReMeshCredential.parse(rawInvite)
            ?: throw IllegalArgumentException("В файле-ключе нет корректного ReMesh ID.")

        return SocialKeyPayload(
            invite = ReMeshCredential.invite(token),
            accountId = inner.get("accountId")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
            label = inner.get("label")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
            updatedAt = inner.get("updatedAt")?.takeIf { !it.isJsonNull }?.asLong ?: 0L,
        )
    }
}

/**
 * Manages the persistent `.remeshkey` file in `Documents/ReMesh/` that survives app uninstall.
 * - Created or overwritten on Social registration, login, or account switch.
 * - Deleted immediately on logout from Social or the app.
 */
internal object SocialKeyFileStore {
    const val FILE_NAME = "ReMesh-Social-Key.remeshkey"
    const val DISPLAY_PATH = "Documents/ReMesh/$FILE_NAME"
    private const val META_PREFS = "remesh_social_keyfile_meta"
    private const val KEY_URI = "saved_uri"
    private const val KEY_ACCOUNT_LABEL = "saved_label"

    fun savedAccountLabel(context: Context): String =
        context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ACCOUNT_LABEL, "").orEmpty()

    fun hasLocalKeyRecord(context: Context): Boolean =
        context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_URI, "").orEmpty().isNotBlank() || legacyFile().exists()

    /**
     * Writes or overwrites `Documents/ReMesh/ReMesh-Social-Key.remeshkey` with the active account's key.
     */
    fun syncActiveKey(
        context: Context,
        invite: String,
        accountId: String = "",
        label: String = "",
    ): Boolean {
        val token = ReMeshCredential.parse(invite) ?: return false
        val encoded = runCatching {
            SocialKeyCodec.encode(
                SocialKeyPayload(
                    invite = ReMeshCredential.invite(token),
                    accountId = accountId,
                    label = label,
                )
            )
        }.getOrNull() ?: return false

        // Remove previous owned copy so switching accounts cleanly overwrites without "(1)" duplicates.
        deleteActiveKey(context)

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, FILE_NAME)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/ReMesh")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val uri = resolver.insert(collection, values) ?: return false
                try {
                    resolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(encoded.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: run {
                        resolver.delete(uri, null, null)
                        return false
                    }
                    val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                    context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE).edit()
                        .putString(KEY_URI, uri.toString())
                        .putString(KEY_ACCOUNT_LABEL, label.ifBlank { accountId })
                        .apply()
                    true
                } catch (_: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    false
                }
            } else {
                val target = legacyFile()
                target.parentFile?.mkdirs()
                target.writeText(encoded, Charsets.UTF_8)
                context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_URI, Uri.fromFile(target).toString())
                    .putString(KEY_ACCOUNT_LABEL, label.ifBlank { accountId })
                    .apply()
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Deletes the persistent `.remeshkey` file on logout.
     */
    fun deleteActiveKey(context: Context): Boolean {
        var deleted = false
        val prefs = context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
        val storedUri = prefs.getString(KEY_URI, null)
        if (!storedUri.isNullOrBlank()) {
            runCatching {
                val uri = Uri.parse(storedUri)
                if (uri.scheme == "content") {
                    if (context.contentResolver.delete(uri, null, null) > 0) deleted = true
                } else if (uri.scheme == "file" && uri.path != null) {
                    if (File(uri.path!!).delete()) deleted = true
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val resolver = context.contentResolver
                val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val projection = arrayOf(MediaStore.MediaColumns._ID)
                val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
                val args = arrayOf(FILE_NAME, "${Environment.DIRECTORY_DOCUMENTS}/ReMesh%")
                resolver.query(collection, projection, selection, args, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    while (cursor.moveToNext()) {
                        val rowUri = ContentUris.withAppendedId(collection, cursor.getLong(idIdx))
                        if (resolver.delete(rowUri, null, null) > 0) deleted = true
                    }
                }
            }
        } else {
            runCatching {
                val f = legacyFile()
                if (f.exists() && f.delete()) deleted = true
            }
        }

        // Also clean any temporary shared key file in cache.
        runCatching {
            File(context.cacheDir, "share/$FILE_NAME").delete()
        }

        prefs.edit().remove(KEY_URI).remove(KEY_ACCOUNT_LABEL).apply()
        return deleted
    }

    /**
     * Best-effort read of the local `.remeshkey` file if readable without user picker
     * (works on API 26–28 or when owned by this installation).
     */
    fun tryReadLocalKey(context: Context): SocialKeyPayload? {
        val prefs = context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
        val storedUri = prefs.getString(KEY_URI, null)
        if (!storedUri.isNullOrBlank()) {
            runCatching {
                val uri = Uri.parse(storedUri)
                if (uri.scheme == "content") return readFromUri(context, uri)
                if (uri.scheme == "file" && uri.path != null) {
                    val text = File(uri.path!!).readText(Charsets.UTF_8)
                    return SocialKeyCodec.decode(text)
                }
            }
        }
        return runCatching {
            val f = legacyFile()
            if (f.exists() && f.canRead()) SocialKeyCodec.decode(f.readText(Charsets.UTF_8)) else null
        }.getOrNull()
    }

    fun readFromUri(context: Context, uri: Uri): SocialKeyPayload {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = input.readBytes()
            require(buf.size <= SocialKeyCodec.MAX_FILE_BYTES) { "Файл-ключ слишком большой." }
            buf
        } ?: throw IllegalArgumentException("Не удалось открыть файл-ключ.")
        return SocialKeyCodec.decode(String(bytes, Charsets.UTF_8))
    }

    fun exportToUri(
        context: Context,
        uri: Uri,
        invite: String,
        accountId: String = "",
        label: String = "",
    ) {
        val encoded = SocialKeyCodec.encode(
            SocialKeyPayload(invite = invite, accountId = accountId, label = label)
        )
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(encoded.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: throw IllegalStateException("Не удалось записать файл-ключ.")
    }

    fun createShareableTempFile(
        context: Context,
        invite: String,
        accountId: String = "",
        label: String = "",
    ): File {
        val encoded = SocialKeyCodec.encode(
            SocialKeyPayload(invite = invite, accountId = accountId, label = label)
        )
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val file = File(dir, FILE_NAME)
        file.writeText(encoded, Charsets.UTF_8)
        return file
    }

    @Suppress("DEPRECATION")
    private fun legacyFile(): File =
        File(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "ReMesh"), FILE_NAME)
}
