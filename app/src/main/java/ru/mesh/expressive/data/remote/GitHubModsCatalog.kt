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

    /** Empty by default until curated community/official mods are approved in the mods-catalog branch. */
    fun builtInStarterCatalog(): List<CatalogModEntry> = emptyList()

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
     * Moderated submission flow (anti-spam):
     * Never pushes directly to mods-catalog. Instead creates an isolated branch mod-submission/<id>-<ts>,
     * uploads the .remeshmod + updated index.json, and opens a GitHub Pull Request for manual & CI moderation.
     */
    suspend fun submitModForModeration(
        repo: String,
        targetBranch: String,
        githubToken: String,
        mod: ReMeshModPackage,
        category: String = "Сообщество"
    ): ModPublishResult = withContext(Dispatchers.IO) {
        val slug = repo.trim()
        val safeBranch = targetBranch.trim().ifEmpty { DEFAULT_BRANCH }
        if (!REPO_SLUG_REGEX.matches(slug)) {
            return@withContext ModPublishResult.Error("Укажите репозиторий в формате owner/repo")
        }
        if (!BRANCH_REGEX.matches(safeBranch)) {
            return@withContext ModPublishResult.Error("Некорректное имя ветки каталога")
        }
        if (githubToken.isBlank()) {
            return@withContext ModPublishResult.Error("Укажите GitHub Token (с правом contents:write и pull_requests:write) для отправки мода на модерацию")
        }

        try {
            val modJson = ReMeshModParser.toJsonString(mod)
            val modBytes = modJson.toByteArray(StandardCharsets.UTF_8)
            val modSha256 = sha256Hex(modBytes)
            val modPath = "mods/${mod.id}.remeshmod"

            // 1. Resolve current HEAD of target catalog branch
            val baseSha = fetchBranchHeadSha(slug, safeBranch, githubToken)
                ?: return@withContext ModPublishResult.Error("Ветка $safeBranch не найдена в $slug")

            // 2. Create isolated submission branch for moderation PR
            val cleanId = mod.id.replace(Regex("[^a-z0-9._-]"), "-")
            val submissionBranch = "mod-submission/$cleanId-${System.currentTimeMillis() / 1000L}"
            createGitBranch(slug, submissionBranch, baseSha, githubToken)

            // 3. Upload .remeshmod into the submission branch
            val existingModSha = fetchFileSha(slug, submissionBranch, modPath, githubToken)
            putGitHubFile(
                repo = slug,
                branch = submissionBranch,
                path = modPath,
                contentBytes = modBytes,
                existingSha = existingModSha,
                commitMessage = "Mod submission: ${mod.id} v${mod.version}",
                token = githubToken
            )

            // 4. Update index.json in the submission branch
            val (existingIndexBytes, existingIndexSha) = fetchFileBytesAndSha(slug, submissionBranch, "index.json", githubToken)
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
                branch = submissionBranch,
                path = "index.json",
                contentBytes = updatedIndexJson.toByteArray(StandardCharsets.UTF_8),
                existingSha = existingIndexSha,
                commitMessage = "Add ${mod.id} v${mod.version} to index.json",
                token = githubToken
            )

            // 5. Open Pull Request into mods-catalog for moderation
            val permsList = if (mod.permissions.isEmpty()) "нет" else mod.permissions.joinToString(", ") {
                if (it.sensitive) "⚠️ `${it.key}`" else "`${it.key}`"
            }
            val prBody = buildString {
                appendLine("### Заявка на публикацию модификации ReMesh")
                appendLine()
                appendLine("- **ID:** `${mod.id}`")
                appendLine("- **Название:** ${mod.name}")
                appendLine("- **Версия:** `${mod.version}`")
                appendLine("- **Автор:** ${mod.author}")
                appendLine("- **Категория:** $category")
                appendLine("- **Тип:** ${mod.placement.title}")
                appendLine("- **Разрешения:** $permsList")
                appendLine("- **Размер:** ${modBytes.size} байт")
                appendLine("- **SHA-256:** `$modSha256`")
                appendLine()
                appendLine("#### Чек-лист модератора")
                appendLine("- [ ] Автопроверка GitHub Actions пройдена")
                appendLine("- [ ] Проверен исходный код (нет вредоносных действий / спама)")
                appendLine("- [ ] Мод соответствует правилам ReMesh")
            }
            val prNumber = openPullRequest(
                repo = slug,
                title = "[Mod] ${mod.name} (${mod.id} v${mod.version})",
                headBranch = submissionBranch,
                baseBranch = safeBranch,
                body = prBody,
                token = githubToken
            )
            ModPublishResult.Success("Заявка PR #$prNumber отправлена на модерацию в $slug ($safeBranch)")
        } catch (e: Exception) {
            ModPublishResult.Error("Ошибка отправки на модерацию: ${e.message ?: "проверьте токен и права"}")
        }
    }

    fun computeModSha256(mod: ReMeshModPackage): String =
        sha256Hex(ReMeshModParser.toJsonString(mod).toByteArray(StandardCharsets.UTF_8))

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

    private fun fetchBranchHeadSha(repo: String, branch: String, token: String): String? {
        val conn = (URL("https://api.github.com/repos/$repo/git/ref/heads/$branch").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 10000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "ReMesh-Mods/2.0")
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val obj = JsonParser.parseString(body).asJsonObject
            obj.getAsJsonObject("object")?.str("sha")?.ifEmpty { null }
        } finally {
            conn.disconnect()
        }
    }

    private fun createGitBranch(repo: String, newBranch: String, baseSha: String, token: String) {
        val conn = (URL("https://api.github.com/repos/$repo/git/refs").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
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
                addProperty("ref", "refs/heads/$newBranch")
                addProperty("sha", baseSha)
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                throw IOException("Не удалось создать ветку модерации HTTP $code ${errBody.take(120)}")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openPullRequest(
        repo: String,
        title: String,
        headBranch: String,
        baseBranch: String,
        body: String,
        token: String
    ): Int {
        val conn = (URL("https://api.github.com/repos/$repo/pulls").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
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
                addProperty("title", title)
                addProperty("head", headBranch)
                addProperty("base", baseBranch)
                addProperty("body", body)
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                throw IOException("Не удалось создать PR модерации HTTP $code ${errBody.take(120)}")
            }
            val resp = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            return JsonParser.parseString(resp).asJsonObject.get("number")?.asInt ?: 0
        } finally {
            conn.disconnect()
        }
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
