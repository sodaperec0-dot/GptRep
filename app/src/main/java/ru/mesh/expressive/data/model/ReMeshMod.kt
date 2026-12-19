package ru.mesh.expressive.data.model

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipInputStream

const val REMESH_MOD_EXTENSION = ".remeshmod"
const val MAX_MOD_FILE_BYTES = 2 * 1024 * 1024
private const val MAX_MOD_UNPACKED_BYTES = 4 * 1024 * 1024
private val MOD_ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{1,63}$")
private val HEX_COLOR_REGEX = Regex("^#?[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$")

enum class ModPermission(
    val key: String,
    val title: String,
    val description: String,
    val sensitive: Boolean = false
) {
    DIARY_READ(
        key = "diary.read",
        title = "Чтение дневника",
        description = "Оценки, расписание, ДЗ и средний балл (только чтение, без токенов и паролей)"
    ),
    STORAGE(
        key = "storage",
        title = "Локальное хранилище",
        description = "Сохранение собственных настроек и данных модификации на устройстве"
    ),
    THEME_OVERRIDE(
        key = "theme.override",
        title = "Оформление",
        description = "Применение кастомных цветов акцента и стиля поверх темы ReMesh"
    ),
    NETWORK(
        key = "network",
        title = "Доступ в сеть",
        description = "Внешние HTTP-запросы внутри песочницы модификации",
        sensitive = true
    );

    companion object {
        fun fromKey(raw: String): ModPermission? =
            entries.firstOrNull { it.key.equals(raw.trim(), ignoreCase = true) }
    }
}

enum class ModPlacement(val key: String, val title: String) {
    DASHBOARD_CARD("dashboard_card", "Карточка на Главной"),
    FULLSCREEN_APP("fullscreen_app", "Отдельный экран"),
    THEME_OVERRIDE("theme_override", "Тема и стиль");

    companion object {
        fun fromKey(raw: String?): ModPlacement =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: DASHBOARD_CARD
    }
}

data class ReMeshModThemeOverride(
    val accentHex: String? = null,
    val cardRadiusDp: Int? = null
)

data class ReMeshModPackage(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val placement: ModPlacement,
    val permissions: Set<ModPermission>,
    val html: String = "",
    val css: String = "",
    val script: String = "",
    val cardHeightDp: Int = 220,
    val themeOverride: ReMeshModThemeOverride? = null
)

data class InstalledReMeshMod(
    val pkg: ReMeshModPackage,
    val enabled: Boolean,
    val installedAtMillis: Long
)

sealed class ModParseResult {
    data class Success(val mod: ReMeshModPackage) : ModParseResult()
    data class Error(val message: String) : ModParseResult()
}

object ReMeshModParser {

    fun isRemeshModFileName(fileName: String?): Boolean {
        if (fileName.isNullOrBlank()) return false
        return fileName.trim().lowercase(Locale.ROOT).endsWith(REMESH_MOD_EXTENSION)
    }

    fun parse(bytes: ByteArray, fileName: String? = null): ModParseResult {
        if (bytes.isEmpty()) return ModParseResult.Error("Файл модификации пуст")
        if (bytes.size > MAX_MOD_FILE_BYTES) {
            return ModParseResult.Error("Файл слишком большой (максимум 2 МБ)")
        }
        val isZip = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()

        return if (isZip) parseZip(bytes) else parseJson(bytes)
    }

    private fun parseZip(bytes: ByteArray): ModParseResult {
        val entries = LinkedHashMap<String, String>()
        var totalUnpacked = 0
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                val buffer = ByteArray(4096)
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory) {
                        val cleanName = entry.name.substringAfterLast('/').lowercase(Locale.ROOT)
                        if (cleanName in setOf("manifest.json", "ui.html", "index.html", "style.css", "styles.css", "script.js", "main.js")) {
                            val out = ByteArrayOutputStream()
                            while (true) {
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                totalUnpacked += read
                                if (totalUnpacked > MAX_MOD_UNPACKED_BYTES) {
                                    return ModParseResult.Error("Распакованный пакет превышает лимит 4 МБ")
                                }
                                out.write(buffer, 0, read)
                            }
                            entries[cleanName] = out.toString(StandardCharsets.UTF_8.name())
                        }
                    }
                    zis.closeEntry()
                }
            }
        } catch (e: Exception) {
            return ModParseResult.Error("Не удалось распаковать архив .remeshmod: ${e.message ?: "ошибка ZIP"}")
        }

        val manifestRaw = entries["manifest.json"]
            ?: return ModParseResult.Error("В архиве .remeshmod отсутствует manifest.json")
        return parseManifestJson(
            rawJson = manifestRaw,
            externalHtml = entries["ui.html"] ?: entries["index.html"],
            externalCss = entries["style.css"] ?: entries["styles.css"],
            externalScript = entries["script.js"] ?: entries["main.js"]
        )
    }

    private fun parseJson(bytes: ByteArray): ModParseResult {
        val raw = bytes.toString(StandardCharsets.UTF_8).trimStart('\uFEFF').trim()
        if (!raw.startsWith("{")) {
            return ModParseResult.Error("Неверный формат файла .remeshmod (ожидается JSON или ZIP-пакет)")
        }
        return parseManifestJson(rawJson = raw, externalHtml = null, externalCss = null, externalScript = null)
    }

    private val prettyGson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    private fun JsonObject.str(key: String, default: String = ""): String {
        val el = get(key) ?: return default
        return if (el.isJsonPrimitive) el.asString else default
    }

    private fun JsonObject.intVal(key: String, default: Int): Int {
        val el = get(key) ?: return default
        return if (el.isJsonPrimitive) runCatching { el.asInt }.getOrDefault(default) else default
    }

    private fun parseManifestJson(
        rawJson: String,
        externalHtml: String?,
        externalCss: String?,
        externalScript: String?
    ): ModParseResult {
        val json = try {
            val el = JsonParser.parseString(rawJson)
            if (!el.isJsonObject) return ModParseResult.Error("Манифест .remeshmod должен быть JSON-объектом")
            el.asJsonObject
        } catch (e: Exception) {
            return ModParseResult.Error("Ошибка синтаксиса JSON: ${e.message ?: "невалидный JSON"}")
        }

        val rawId = json.str("id").trim().lowercase(Locale.ROOT)
        if (!MOD_ID_REGEX.matches(rawId)) {
            return ModParseResult.Error("Некорректный id модификации (нужно 2–64 символа: a-z, 0-9, ., _, -)")
        }
        val name = json.str("name").trim()
        if (name.isEmpty() || name.length > 80) {
            return ModParseResult.Error("Укажите корректное название модификации (1–80 символов)")
        }
        val version = json.str("version", "1.0.0").trim().ifEmpty { "1.0.0" }.take(24)
        val author = json.str("author", "Пользователь").trim().ifEmpty { "Пользователь" }.take(64)
        val description = json.str("description").trim().take(400)
        val placement = ModPlacement.fromKey(json.str("placement", "dashboard_card"))
        val cardHeightDp = json.intVal("cardHeightDp", 220).coerceIn(110, 560)

        val permissions = LinkedHashSet<ModPermission>()
        val permsEl = json.get("permissions")
        if (permsEl != null && permsEl.isJsonArray) {
            permsEl.asJsonArray.forEach { item ->
                if (item.isJsonPrimitive) ModPermission.fromKey(item.asString)?.let(permissions::add)
            }
        }

        val html = (externalHtml ?: json.str("html")).trim()
        val css = (externalCss ?: json.str("css")).trim()
        val script = (externalScript ?: json.str("script")).trim()

        val themeEl = json.get("theme")
        val themeOverride = if (themeEl != null && themeEl.isJsonObject) {
            val themeObj = themeEl.asJsonObject
            val accent = themeObj.str("accentHex").trim().takeIf { HEX_COLOR_REGEX.matches(it) }
                ?.let { if (it.startsWith("#")) it else "#$it" }
            val radius = if (themeObj.has("cardRadiusDp")) themeObj.intVal("cardRadiusDp", 20).coerceIn(4, 32) else null
            if (accent != null || radius != null) ReMeshModThemeOverride(accent, radius) else null
        } else null

        if (html.isEmpty() && script.isEmpty() && themeOverride == null) {
            return ModParseResult.Error("Модификация не содержит кода (html/script) или параметров темы")
        }

        return ModParseResult.Success(
            ReMeshModPackage(
                id = rawId,
                name = name,
                version = version,
                author = author,
                description = description,
                placement = placement,
                permissions = permissions,
                html = html,
                css = css,
                script = script,
                cardHeightDp = cardHeightDp,
                themeOverride = themeOverride
            )
        )
    }

    fun toJsonString(mod: ReMeshModPackage): String {
        val obj = JsonObject()
        obj.addProperty("format", "remeshmod-v1")
        obj.addProperty("id", mod.id)
        obj.addProperty("name", mod.name)
        obj.addProperty("version", mod.version)
        obj.addProperty("author", mod.author)
        obj.addProperty("description", mod.description)
        obj.addProperty("placement", mod.placement.key)
        obj.addProperty("cardHeightDp", mod.cardHeightDp)
        val perms = JsonArray()
        mod.permissions.forEach { perms.add(it.key) }
        obj.add("permissions", perms)
        if (mod.html.isNotEmpty()) obj.addProperty("html", mod.html)
        if (mod.css.isNotEmpty()) obj.addProperty("css", mod.css)
        if (mod.script.isNotEmpty()) obj.addProperty("script", mod.script)
        mod.themeOverride?.let { theme ->
            val t = JsonObject()
            theme.accentHex?.let { t.addProperty("accentHex", it) }
            theme.cardRadiusDp?.let { t.addProperty("cardRadiusDp", it) }
            obj.add("theme", t)
        }
        return prettyGson.toJson(obj)
    }

    /** Built-in interactive JavaScript example mod demonstrating remesh.diary, remesh.storage, and theme CSS variables. */
    fun sampleFocusTrackerMod(): ReMeshModPackage = ReMeshModPackage(
        id = "remesh.sample.pomodoro",
        name = "Фокус-таймер Помодоро",
        version = "1.0.0",
        author = "ReMesh SDK",
        description = "Интерактивный таймер 25/5 мин на JavaScript с сохранением выполненных сессий и статистикой ДЗ из ReMesh.",
        placement = ModPlacement.DASHBOARD_CARD,
        permissions = setOf(ModPermission.DIARY_READ, ModPermission.STORAGE),
        cardHeightDp = 215,
        html = """
            <div class="wrap">
              <div class="top">
                <div>
                  <div class="kicker">ПОМОДОРО · MOD SDK</div>
                  <div id="clock" class="clock">25:00</div>
                </div>
                <div class="pill" id="sessions">Сессий: 0</div>
              </div>
              <div id="hwInfo" class="sub">Загрузка данных дневника…</div>
              <div class="bar"><div id="fill" class="fill"></div></div>
              <div class="actions">
                <button id="toggle" class="btn primary">Старт</button>
                <button id="reset" class="btn">Сброс</button>
              </div>
            </div>
        """.trimIndent(),
        css = """
            .wrap { display:flex; flex-direction:column; gap:10px; padding:4px 2px; }
            .top { display:flex; justify-content:space-between; align-items:center; gap:8px; }
            .kicker { font-size:11px; font-weight:700; letter-spacing:0.06em; opacity:0.65; }
            .clock { font-size:32px; font-weight:800; font-variant-numeric:tabular-nums; line-height:1.1; }
            .pill { font-size:12px; font-weight:700; padding:6px 10px; border-radius:999px; background:var(--remesh-primary-soft); color:var(--remesh-primary); }
            .sub { font-size:13px; opacity:0.78; }
            .bar { width:100%; height:6px; border-radius:999px; background:var(--remesh-track); overflow:hidden; }
            .fill { height:100%; width:0%; background:var(--remesh-primary); transition:width 0.3s ease; }
            .actions { display:flex; gap:8px; margin-top:2px; }
            .btn { flex:1; border:none; border-radius:12px; padding:10px 12px; font-weight:700; font-size:14px; background:var(--remesh-surface-high); color:var(--remesh-on-surface); cursor:pointer; }
            .btn.primary { background:var(--remesh-primary); color:var(--remesh-on-primary); }
            .btn:active { transform:scale(0.97); }
        """.trimIndent(),
        script = """
            const TOTAL = 25 * 60;
            let left = TOTAL;
            let running = false;
            let timerId = null;
            let doneCount = parseInt(remesh.storage.get('sessions') || '0', 10) || 0;

            const clockEl = document.getElementById('clock');
            const fillEl = document.getElementById('fill');
            const toggleEl = document.getElementById('toggle');
            const sessionsEl = document.getElementById('sessions');
            const hwEl = document.getElementById('hwInfo');

            function render() {
              const m = String(Math.floor(left / 60)).padStart(2, '0');
              const s = String(left % 60).padStart(2, '0');
              clockEl.textContent = m + ':' + s;
              fillEl.style.width = (((TOTAL - left) / TOTAL) * 100).toFixed(1) + '%';
              toggleEl.textContent = running ? 'Пауза' : 'Старт';
              sessionsEl.textContent = 'Сессий: ' + doneCount;
            }

            try {
              const diary = remesh.diary.getSnapshot();
              const activeHw = diary.homeworkActiveCount || 0;
              const gpa = diary.gpa > 0 ? diary.gpa.toFixed(2) : '—';
              hwEl.textContent = 'Активных ДЗ: ' + activeHw + ' · Средний балл: ' + gpa;
            } catch (e) {
              hwEl.textContent = 'Готов к фокус-сессии';
            }

            toggleEl.addEventListener('click', () => {
              running = !running;
              if (running) {
                timerId = setInterval(() => {
                  if (left > 0) {
                    left--;
                    render();
                  } else {
                    clearInterval(timerId);
                    running = false;
                    doneCount++;
                    remesh.storage.set('sessions', String(doneCount));
                    remesh.ui.toast('Фокус-сессия завершена! Всего: ' + doneCount);
                    left = TOTAL;
                    render();
                  }
                }, 1000);
              } else {
                clearInterval(timerId);
              }
              render();
            });

            document.getElementById('reset').addEventListener('click', () => {
              clearInterval(timerId);
              running = false;
              left = TOTAL;
              render();
            });

            render();
        """.trimIndent()
    )
}
