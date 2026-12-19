package ru.mesh.expressive.data.remote

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.mesh.expressive.data.model.MAX_MOD_FILE_BYTES
import ru.mesh.expressive.data.model.ModParseResult
import ru.mesh.expressive.data.model.ModPermission
import ru.mesh.expressive.data.model.ModPlacement
import ru.mesh.expressive.data.model.ReMeshModPackage
import ru.mesh.expressive.data.model.ReMeshModParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

data class CatalogModEntry(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val category: String,
    val placement: ModPlacement,
    val permissions: Set<ModPermission>,
    val downloadUrl: String?,
    val sha256: String? = null,
    val builtInPackage: ReMeshModPackage? = null
)

data class CatalogFetchResult(
    val entries: List<CatalogModEntry>,
    val fromRemote: Boolean,
    val remoteError: String? = null
)

sealed class ModPublishResult {
    data class Success(val message: String) : ModPublishResult()
    data class Error(val message: String) : ModPublishResult()
}

object GitHubModsCatalog {
    const val DEFAULT_REPO = "sodaperec0-dot/GptRep"
    const val DEFAULT_BRANCH = "mods-catalog"
    private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val BRANCH_REGEX = Regex("^[A-Za-z0-9._/-]{1,80}$")
    private val prettyGson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun resolveIndexUrl(repoOrUrl: String, branch: String = DEFAULT_BRANCH): String {
        val trimmed = repoOrUrl.trim().ifEmpty { DEFAULT_REPO }
        if (trimmed.startsWith("https://", ignoreCase = true)) return trimmed
        val safeBranch = branch.trim().takeIf { BRANCH_REGEX.matches(it) } ?: DEFAULT_BRANCH
        if (REPO_SLUG_REGEX.matches(trimmed)) {
            return "https://raw.githubusercontent.com/$trimmed/$safeBranch/index.json"
        }
        return "https://raw.githubusercontent.com/$DEFAULT_REPO/$safeBranch/index.json"
    }

    fun builtInStarterCatalog(): List<CatalogModEntry> = listOf(
        ReMeshModParser.sampleEcoModeMod().toBuiltInEntry("Производительность"),
        ReMeshModParser.sampleWarmShaderMod().toBuiltInEntry("Шейдеры и визуал"),
        ReMeshModParser.sampleFocusTrackerMod().toBuiltInEntry("Учёба и виджеты")
    )

    private fun ReMeshModPackage.toBuiltInEntry(category: String) = CatalogModEntry(
        id = id,
        name = name,
        version = version,
        author = author,
        description = description,
        category = category,
        placement = placement,
        permissions = permissions,
        downloadUrl = null,
        sha256 = null,
        builtInPackage = this
    )

    fun parseIndexJson(raw: String): List<CatalogModEntry> {
        val root = JsonParser.parseString(raw.trimStart('\uFEFF').trim())
        val array = when {
            root.isJsonArray -> root.asJsonArray
            root.isJsonObject && root.asJsonObject.get("mods")?.isJsonArray == true ->
                root.asJsonObject.getAsJsonArray("mods")
            else -> return emptyList()
        }
        val list = ArrayList<CatalogModEntry>(array.size())
        for (el in array) {
            if (!el.isJsonObject) continue
            val obj = el.asJsonObject
            val id = obj.str("id").trim().lowercase(Locale.ROOT)
            val name = obj.str("name").trim()
            val url = obj.str("downloadUrl").trim().takeIf { it.startsWith("https://", ignoreCase = true) }
            if (id.isEmpty() || name.isEmpty() || url == null) continue
            val perms = LinkedHashSet<ModPermission>()
            obj.get("permissions")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { p ->
                if (p.isJsonPrimitive) ModPermission.fromKey(p.asString)?.let(perms::add)
            }
            list.add(
                CatalogModEntry(
                    id = id,
                    name = name.take(80),
                    version = obj.str("version", "1.0.0").trim().ifEmpty { "1.0.0" }.take(24),
                    author = obj.str("author", "Сообщество").trim().ifEmpty { "Сообщество" }.take(64),
                    description = obj.str("description").trim().take(400),
                    category = obj.str("category", "Сообщество").trim().ifEmpty { "Сообщество" }.take(40),
                    placement = ModPlacement.fromKey(obj.str("placement", "dashboard_card")),
                    permissions = perms,
                    downloadUrl = url,
                    sha256 = obj.str("sha256").trim().lowercase(Locale.ROOT).takeIf { it.length == 64 }
                )
            )
        }
        return list
    }

    suspend fun fetchCatalog(repoOrUrl: String, branch: String = DEFAULT_BRANCH): CatalogFetchResult = withContext(Dispatchers.IO) {
        val starters = builtInStarterCatalog()
        val indexUrl = resolveIndexUrl(repoOrUrl, branch)
        try {
            val bytes = downloadHttpsBytes(indexUrl, maxBytes = 512 * 1024)
            val remoteEntries = parseIndexJson(bytes.toString(StandardCharsets.UTF_8))
            val remoteIds = remoteEntries.mapTo(HashSet()) { it.id }
            val merged = remoteEntries + starters.filterNot { it.id in remoteIds }
            CatalogFetchResult(entries = merged, fromRemote = true, remoteError = null)
        } catch (e: Exception) {
            CatalogFetchResult(
                entries = starters,
                fromRemote = false,
                remoteError = e.message ?: "Каталог GitHub недоступен"
            )
        }
    }

    /**
     * Publishes a validated .remeshmod file and updates index.json in the target GitHub branch via Contents API.
     */
    suspend fun publishModToBranch(
        repo: String,
        branch: String,
        githubToken: String,
        mod: ReMeshModPackage,
        category: String = "Сообщество"
    ): ModPublishResult = withContext(Dispatchers.IO) {
        val slug = repo.trim()
        val safeBranch = branch.trim().ifEmpty { DEFAULT_BRANCH }
        if (!REPO_SLUG_REGEX.matches(slug)) {
            return@withContext ModPublishResult.Error("Укажите репозиторий в формате owner/repo")
        }
        if (!BRANCH_REGEX.matches(safeBranch)) {
            return@withContext ModPublishResult.Error("Некорректное имя ветки")
        }
        if (githubToken.isBlank()) {
            return@withContext ModPublishResult.Error("Укажите GitHub Token (с правом contents:write) для загрузки мода в ветку $safeBranch")
        }

        try {
            val modJson = ReMeshModParser.toJsonString(mod)
            val modBytes = modJson.toByteArray(StandardCharsets.UTF_8)
            val modSha256 = sha256Hex(modBytes)
            val modPath = "mods/${mod.id}.remeshmod"

            val existingModSha = fetchFileSha(slug, safeBranch, modPath, githubToken)
            putGitHubFile(
                repo = slug,
                branch = safeBranch,
                path = modPath,
                contentBytes = modBytes,
                existingSha = existingModSha,
                commitMessage = "Publish mod ${mod.id} v${mod.version}",
                token = githubToken
            )

            // Update index.json in the same branch
            val (existingIndexBytes, existingIndexSha) = fetchFileBytesAndSha(slug, safeBranch, "index.json", githubToken)
            val existingEntries = existingIndexBytes?.let {
                runCatching { parseIndexJson(it.toString(StandardCharsets.UTF_8)) }.getOrDefault(emptyList())
            } ?: emptyList()

            val newEntry = CatalogModEntry(
                id = mod.id,
                name = mod.name,
                version = mod.version,
                author = mod.author,
                description = mod.description,
                category = category.trim().ifEmpty { "Сообщество" }.take(40),
                placement = mod.placement,
                permissions = mod.permissions,
                downloadUrl = "https://raw.githubusercontent.com/$slug/$safeBranch/$modPath",
                sha256 = modSha256
            )
            val updatedList = existingEntries.filterNot { it.id == mod.id } + newEntry
            val updatedIndexJson = serializeIndexJson(updatedList)
            putGitHubFile(
                repo = slug,
                branch = safeBranch,
                path = "index.json",
                contentBytes = updatedIndexJson.toByteArray(StandardCharsets.UTF_8),
                existingSha = existingIndexSha,
                commitMessage = "Update mods index for ${mod.id} v${mod.version}",
                token = githubToken
            )
            ModPublishResult.Success("Мод «${mod.name}» опубликован в $slug ($safeBranch)")
        } catch (e: Exception) {
            ModPublishResult.Error("Ошибка публикации: ${e.message ?: "проверьте токен и наличие ветки $safeBranch"}")
        }
    }

    fun serializeIndexJson(entries: List<CatalogModEntry>): String {
        val modsArr = JsonArray()
        entries.forEach { entry ->
            val o = JsonObject()
            o.addProperty("id", entry.id)
            o.addProperty("name", entry.name)
            o.addProperty("version", entry.version)
            o.addProperty("author", entry.author)
            o.addProperty("description", entry.description)
            o.addProperty("category", entry.category)
            o.addProperty("placement", entry.placement.key)
            val pa = JsonArray()
            entry.permissions.forEach { pa.add(it.key) }
            o.add("permissions", pa)
            entry.downloadUrl?.let { o.addProperty("downloadUrl", it) }
            entry.sha256?.let { o.addProperty("sha256", it) }
            modsArr.add(o)
        }
        val root = JsonObject()
        root.addProperty("schema", "remesh-mods-index-v1")
        root.add("mods", modsArr)
        return prettyGson.toJson(root)
    }

    suspend fun downloadMod(entry: CatalogModEntry): ModParseResult = withContext(Dispatchers.IO) {
        entry.builtInPackage?.let { return@withContext ModParseResult.Success(it) }
        val url = entry.downloadUrl ?: return@withContext ModParseResult.Error("У модификации не указана ссылка на загрузку")
        if (!url.startsWith("https://", ignoreCase = true)) {
            return@withContext ModParseResult.Error("Разрешена загрузка модов только по HTTPS")
        }
        try {
            val bytes = downloadHttpsBytes(url, maxBytes = MAX_MOD_FILE_BYTES)
            if (entry.sha256 != null) {
                val actual = sha256Hex(bytes)
                if (!actual.equals(entry.sha256, ignoreCase = true)) {
                    return@withContext ModParseResult.Error("Контрольная сумма SHA-256 файла не совпадает с каталогом")
                }
            }
            ReMeshModParser.parse(bytes, "${entry.id}.remeshmod")
        } catch (e: Exception) {
            ModParseResult.Error("Ошибка загрузки мода: ${e.message ?: "сетевая ошибка"}")
        }
    }

    fun sampleIndexJson(repoOrUrl: String = DEFAULT_REPO, branch: String = DEFAULT_BRANCH): String {
        val safeBranch = branch.trim().takeIf { BRANCH_REGEX.matches(it) } ?: DEFAULT_BRANCH
        val base = if (REPO_SLUG_REGEX.matches(repoOrUrl.trim())) {
            "https://raw.githubusercontent.com/${repoOrUrl.trim()}/$safeBranch/mods"
        } else {
            "https://raw.githubusercontent.com/$DEFAULT_REPO/$safeBranch/mods"
        }
        val entries = builtInStarterCatalog().map { entry ->
            val modBytes = entry.builtInPackage?.let {
                ReMeshModParser.toJsonString(it).toByteArray(StandardCharsets.UTF_8)
            }
            entry.copy(
                downloadUrl = "$base/${entry.id}.remeshmod",
                sha256 = modBytes?.let(::sha256Hex)
            )
        }
        return serializeIndexJson(entries)
    }

    private fun fetchFileSha(repo: String, branch: String, path: String, token: String): String? =
        fetchFileBytesAndSha(repo, branch, path, token).second

    private fun fetchFileBytesAndSha(repo: String, branch: String, path: String, token: String): Pair<ByteArray?, String?> {
        val conn = (URL("https://api.github.com/repos/$repo/contents/$path?ref=$branch").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 10000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "ReMesh-Mods/2.0")
        }
        return try {
            if (conn.responseCode == 404) return null to null
            if (conn.responseCode !in 200..299) return null to null
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val obj = JsonParser.parseString(body).asJsonObject
            val sha = obj.str("sha").ifEmpty { null }
            val contentB64 = obj.str("content").replace("\n", "").replace("\r", "")
            val decoded = if (contentB64.isNotEmpty()) java.util.Base64.getDecoder().decode(contentB64) else null
            decoded to sha
        } finally {
            conn.disconnect()
        }
    }

    private fun putGitHubFile(
        repo: String,
        branch: String,
        path: String,
        contentBytes: ByteArray,
        existingSha: String?,
        commitMessage: String,
        token: String
    ) {
        val conn = (URL("https://api.github.com/repos/$repo/contents/$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            connectTimeout = 10000
            readTimeout = 15000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("User-Agent", "ReMesh-Mods/2.0")
        }
        try {
            val payload = JsonObject().apply {
                addProperty("message", commitMessage)
                addProperty("content", java.util.Base64.getEncoder().encodeToString(contentBytes))
                addProperty("branch", branch)
                if (existingSha != null) addProperty("sha", existingSha)
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                throw IOException("GitHub API HTTP $code ${errBody.take(140)}")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadHttpsBytes(urlStr: String, maxBytes: Int): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 10000
            setRequestProperty("User-Agent", "ReMesh-Mods/1.0")
            setRequestProperty("Accept", "application/json, application/octet-stream, */*")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) throw IOException("Файл превышает лимит ${maxBytes / 1024} КБ")
                    out.write(buf, 0, read)
                }
                return out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    private fun JsonObject.str(key: String, default: String = ""): String {
        val el = get(key) ?: return default
        return if (el.isJsonPrimitive) el.asString else default
    }
}
