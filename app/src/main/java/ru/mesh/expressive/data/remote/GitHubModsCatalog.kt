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

object GitHubModsCatalog {
    const val DEFAULT_REPO = "sodaperec0-dot/ReMesh-Mods"
    private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val prettyGson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun resolveIndexUrl(repoOrUrl: String): String {
        val trimmed = repoOrUrl.trim().ifEmpty { DEFAULT_REPO }
        if (trimmed.startsWith("https://", ignoreCase = true)) return trimmed
        if (REPO_SLUG_REGEX.matches(trimmed)) {
            return "https://raw.githubusercontent.com/$trimmed/main/index.json"
        }
        return "https://raw.githubusercontent.com/$DEFAULT_REPO/main/index.json"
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

    suspend fun fetchCatalog(repoOrUrl: String): CatalogFetchResult = withContext(Dispatchers.IO) {
        val starters = builtInStarterCatalog()
        val indexUrl = resolveIndexUrl(repoOrUrl)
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

    fun sampleIndexJson(repoOrUrl: String = DEFAULT_REPO): String {
        val base = if (REPO_SLUG_REGEX.matches(repoOrUrl.trim())) {
            "https://raw.githubusercontent.com/${repoOrUrl.trim()}/main/mods"
        } else {
            "https://raw.githubusercontent.com/$DEFAULT_REPO/main/mods"
        }
        val modsArr = JsonArray()
        builtInStarterCatalog().forEach { entry ->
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
            o.addProperty("downloadUrl", "$base/${entry.id}.remeshmod")
            modsArr.add(o)
        }
        val root = JsonObject()
        root.addProperty("schema", "remesh-mods-index-v1")
        root.add("mods", modsArr)
        return prettyGson.toJson(root)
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
