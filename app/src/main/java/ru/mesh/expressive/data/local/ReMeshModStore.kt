package ru.mesh.expressive.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import ru.mesh.expressive.data.model.InstalledReMeshMod
import ru.mesh.expressive.data.model.ModParseResult
import ru.mesh.expressive.data.model.REMESH_MOD_EXTENSION
import ru.mesh.expressive.data.model.ReMeshModPackage
import ru.mesh.expressive.data.model.ReMeshModParser
import java.io.File
import java.nio.charset.StandardCharsets

private const val MAX_STORAGE_VALUE_CHARS = 65_536

/**
 * Local store for installed .remeshmod packages and their isolated key-value storage.
 * Never touches MESH auth tokens, cookies, or account credentials.
 */
object ReMeshModStore {
    private val lock = Any()
    private var initialized = false
    private val _mods = MutableStateFlow<List<InstalledReMeshMod>>(emptyList())
    val mods: StateFlow<List<InstalledReMeshMod>> = _mods.asStateFlow()

    private val _storageRevision = MutableStateFlow(0)
    val storageRevision: StateFlow<Int> = _storageRevision.asStateFlow()

    private fun catalogPrefs(context: Context) =
        context.applicationContext.getSharedPreferences("remesh_mod_catalog", Context.MODE_PRIVATE)

    fun getCatalogRepo(context: Context): String =
        catalogPrefs(context).getString("repo", "sodaperec0-dot/GptRep")?.trim().orEmpty()
            .ifEmpty { "sodaperec0-dot/GptRep" }

    fun setCatalogRepo(context: Context, repo: String) {
        val clean = repo.trim().ifEmpty { "sodaperec0-dot/GptRep" }
        catalogPrefs(context).edit().putString("repo", clean).apply()
    }

    fun getCatalogBranch(context: Context): String =
        catalogPrefs(context).getString("branch", "mods-catalog")?.trim().orEmpty()
            .ifEmpty { "mods-catalog" }

    fun setCatalogBranch(context: Context, branch: String) {
        val clean = branch.trim().ifEmpty { "mods-catalog" }
        catalogPrefs(context).edit().putString("branch", clean).apply()
    }

    fun getPublishToken(context: Context): String =
        catalogPrefs(context).getString("publish_token", "").orEmpty()

    fun setPublishToken(context: Context, token: String) {
        catalogPrefs(context).edit().putString("publish_token", token.trim()).apply()
    }

    /** Anti-spam cooldown: 10 minutes between public mod submissions per device + duplicate SHA-256 guard. */
    fun remainingSubmitCooldownSeconds(context: Context, nowMillis: Long = System.currentTimeMillis()): Long {
        val last = catalogPrefs(context).getLong("last_submit_ms", 0L)
        if (last <= 0L) return 0L
        val elapsed = nowMillis - last
        val cooldownMs = 10L * 60L * 1000L
        return if (elapsed in 0 until cooldownMs) ((cooldownMs - elapsed) + 999L) / 1000L else 0L
    }

    fun wasRecentlySubmittedSha(context: Context, sha256: String): Boolean {
        val saved = catalogPrefs(context).getString("last_submit_sha", "").orEmpty()
        return saved.isNotEmpty() && saved.equals(sha256, ignoreCase = true)
    }

    fun recordModSubmission(context: Context, sha256: String, nowMillis: Long = System.currentTimeMillis()) {
        catalogPrefs(context).edit()
            .putLong("last_submit_ms", nowMillis)
            .putString("last_submit_sha", sha256.lowercase())
            .apply()
    }

    private fun modsDir(context: Context): File =
        File(context.applicationContext.filesDir, "remesh_mods").apply { mkdirs() }

    private fun registryFile(context: Context): File = File(modsDir(context), "registry.json")

    private fun modFile(context: Context, id: String): File = File(modsDir(context), "$id$REMESH_MOD_EXTENSION")

    private fun kvPrefs(context: Context, modId: String) =
        context.applicationContext.getSharedPreferences("remesh_mod_kv_$modId", Context.MODE_PRIVATE)

    fun ensureLoaded(context: Context) {
        synchronized(lock) {
            if (initialized) return
            initialized = true
            _mods.value = readRegistryLocked(context)
        }
    }

    fun install(context: Context, pkg: ReMeshModPackage): InstalledReMeshMod {
        ensureLoaded(context)
        synchronized(lock) {
            val file = modFile(context, pkg.id)
            file.writeText(ReMeshModParser.toJsonString(pkg), StandardCharsets.UTF_8)
            val now = System.currentTimeMillis()
            val installed = InstalledReMeshMod(pkg = pkg, enabled = true, installedAtMillis = now)
            val updated = _mods.value.filterNot { it.pkg.id == pkg.id } + installed
            writeRegistryLocked(context, updated)
            _mods.value = updated
            return installed
        }
    }

    fun setEnabled(context: Context, modId: String, enabled: Boolean) {
        ensureLoaded(context)
        synchronized(lock) {
            val updated = _mods.value.map {
                if (it.pkg.id == modId) it.copy(enabled = enabled) else it
            }
            writeRegistryLocked(context, updated)
            _mods.value = updated
        }
    }

    fun uninstall(context: Context, modId: String) {
        ensureLoaded(context)
        synchronized(lock) {
            runCatching { modFile(context, modId).delete() }
            runCatching { kvPrefs(context, modId).edit().clear().apply() }
            val updated = _mods.value.filterNot { it.pkg.id == modId }
            writeRegistryLocked(context, updated)
            _mods.value = updated
        }
    }

    fun getStorageValue(context: Context, modId: String, key: String): String? {
        if (key.isBlank()) return null
        return kvPrefs(context, modId).getString(key.take(128), null)
    }

    fun setStorageValue(context: Context, modId: String, key: String, value: String) {
        if (key.isBlank()) return
        kvPrefs(context, modId).edit().putString(key.take(128), value.take(MAX_STORAGE_VALUE_CHARS)).apply()
        _storageRevision.value = _storageRevision.value + 1
    }

    fun removeStorageValue(context: Context, modId: String, key: String) {
        if (key.isBlank()) return
        kvPrefs(context, modId).edit().remove(key.take(128)).apply()
        _storageRevision.value = _storageRevision.value + 1
    }

    private fun readRegistryLocked(context: Context): List<InstalledReMeshMod> {
        val reg = registryFile(context)
        if (!reg.exists()) return emptyList()
        return try {
            val arr = JSONArray(reg.readText(StandardCharsets.UTF_8))
            val result = ArrayList<InstalledReMeshMod>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id", "").trim()
                if (id.isEmpty()) continue
                val file = modFile(context, id)
                if (!file.exists()) continue
                val parsed = ReMeshModParser.parse(file.readBytes(), file.name)
                if (parsed is ModParseResult.Success) {
                    result.add(
                        InstalledReMeshMod(
                            pkg = parsed.mod,
                            enabled = item.optBoolean("enabled", true),
                            installedAtMillis = item.optLong("installedAt", file.lastModified())
                        )
                    )
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeRegistryLocked(context: Context, list: List<InstalledReMeshMod>) {
        val arr = JSONArray()
        list.forEach { entry ->
            arr.put(
                JSONObject()
                    .put("id", entry.pkg.id)
                    .put("enabled", entry.enabled)
                    .put("installedAt", entry.installedAtMillis)
            )
        }
        runCatching {
            registryFile(context).writeText(arr.toString(2), StandardCharsets.UTF_8)
        }
    }
}
