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
        title = "Редизайн и тема",
        description = "Переопределение цветов, CSS, стекла, анимаций и опций оформления ReMesh"
    ),
    SETTINGS_UI(
        key = "settings.ui",
        title = "Пункты в настройках",
        description = "Добавление новых переключателей, ползунков и кнопок в Настройки ReMesh"
    ),
    SHADER_EFFECT(
        key = "shader.effect",
        title = "Шейдер и постобработка",
        description = "Применение пользовательского AGSL-шейдера или цветового фильтра к экрану"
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
    THEME_OVERRIDE("theme_override", "Редизайн / Эффекты");

    companion object {
        fun fromKey(raw: String?): ModPlacement =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: DASHBOARD_CARD
    }
}

enum class ModSettingType(val key: String) {
    TOGGLE("toggle"),
    CHOICE("choice"),
    SLIDER("slider"),
    ACTION("action");

    companion object {
        fun fromKey(raw: String?): ModSettingType =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: TOGGLE
    }
}

data class ReMeshModSettingItem(
    val key: String,
    val title: String,
    val subtitle: String = "",
    val section: String = "APPEARANCE",
    val type: ModSettingType = ModSettingType.TOGGLE,
    val defaultValue: String = "",
    val choices: List<String> = emptyList(),
    val min: Float = 0f,
    val max: Float = 1f,
    val bindUiOption: String? = null
)

data class ReMeshModShader(
    val agsl: String = "",
    val overlayTintHex: String? = null,
    val overlayAlpha: Float = 0f,
    val intensityKey: String? = null,
    val defaultIntensity: Float = 0.6f
)

data class ReMeshModThemeOverride(
    val accentHex: String? = null,
    val secondaryHex: String? = null,
    val backgroundHex: String? = null,
    val surfaceHex: String? = null,
    val cardRadiusDp: Int? = null,
    val glassOpacity: Float? = null,
    val disableGlass: Boolean = false,
    val disableAnimations: Boolean = false,
    val appCss: String = "",
    val uiOptions: Map<String, Int> = emptyMap()
)

data class ReMeshModDecor(
    val topCapStyle: String = "none",           // none | snow | neon_bar | glow_rim
    val topCapColorHex: String? = null,
    val topCapAccentHex: String? = null,
    val cornerPattern: String = "none",         // none | frost | cyber_brackets | sparkles
    val cornerColorHex: String? = null,
    val wipeable: Boolean = false,
    val randomizePerSession: Boolean = true,
    val screenBorderPattern: String = "none",   // none | frost_lace | cyber_hud | vignette_glow
    val screenBorderColorHex: String? = null,
    val topLightsHex: List<String> = emptyList(),
    val garland: Boolean = false,
    val tapBurst: Boolean = false,
    val backdropStyle: String = "none",         // none | winter_aurora | cyber_grid
    val backdropKey: String? = null,
    val buttonAgsl: String = "",
    val intensityKey: String? = null,
    val enabledKey: String? = null,
    val defaultIntensity: Float = 0.72f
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
    val themeOverride: ReMeshModThemeOverride? = null,
    val shader: ReMeshModShader? = null,
    val decor: ReMeshModDecor? = null,
    val settingsItems: List<ReMeshModSettingItem> = emptyList()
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

    private val prettyGson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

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
                        if (cleanName in setOf(
                                "manifest.json", "ui.html", "index.html",
                                "style.css", "styles.css", "app.css",
                                "script.js", "main.js", "shader.agsl"
                            )
                        ) {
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
            externalAppCss = entries["app.css"],
            externalScript = entries["script.js"] ?: entries["main.js"],
            externalShader = entries["shader.agsl"]
        )
    }

    private fun parseJson(bytes: ByteArray): ModParseResult {
        val raw = bytes.toString(StandardCharsets.UTF_8).trimStart('\uFEFF').trim()
        if (!raw.startsWith("{")) {
            return ModParseResult.Error("Неверный формат файла .remeshmod (ожидается JSON или ZIP-пакет)")
        }
        return parseManifestJson(
            rawJson = raw,
            externalHtml = null,
            externalCss = null,
            externalAppCss = null,
            externalScript = null,
            externalShader = null
        )
    }

    private fun JsonObject.str(key: String, default: String = ""): String {
        val el = get(key) ?: return default
        return if (el.isJsonPrimitive) el.asString else default
    }

    private fun JsonObject.intVal(key: String, default: Int): Int {
        val el = get(key) ?: return default
        return if (el.isJsonPrimitive) runCatching { el.asInt }.getOrDefault(default) else default
    }

    private fun JsonObject.floatVal(key: String, default: Float): Float {
        val el = get(key) ?: return default
        return if (el.isJsonPrimitive) runCatching { el.asFloat }.getOrDefault(default) else default
    }

    private fun JsonObject.boolVal(key: String, default: Boolean = false): Boolean {
        val el = get(key) ?: return default
        return if (el.isJsonPrimitive) runCatching { el.asBoolean }.getOrDefault(default) else default
    }

    private fun normalizeColorHex(raw: String): String? {
        val trimmed = raw.trim()
        if (!HEX_COLOR_REGEX.matches(trimmed)) return null
        return if (trimmed.startsWith("#")) trimmed.uppercase(Locale.ROOT) else "#${trimmed.uppercase(Locale.ROOT)}"
    }

    private fun parseManifestJson(
        rawJson: String,
        externalHtml: String?,
        externalCss: String?,
        externalAppCss: String?,
        externalScript: String?,
        externalShader: String?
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

        val themeEl = json.get("theme") ?: json.get("themeOverride")
        val themeOverride = if (themeEl != null && themeEl.isJsonObject) {
            val themeObj = themeEl.asJsonObject
            val accent = normalizeColorHex(themeObj.str("accentHex"))
            val secondary = normalizeColorHex(themeObj.str("secondaryHex"))
            val background = normalizeColorHex(themeObj.str("backgroundHex"))
            val surface = normalizeColorHex(themeObj.str("surfaceHex"))
            val radius = if (themeObj.has("cardRadiusDp")) themeObj.intVal("cardRadiusDp", 20).coerceIn(4, 32) else null
            val glassOpacity = if (themeObj.has("glassOpacity")) themeObj.floatVal("glassOpacity", 0.72f).coerceIn(0.25f, 1f) else null
            val disableGlass = themeObj.boolVal("disableGlass", false)
            val disableAnimations = themeObj.boolVal("disableAnimations", false)
            val appCss = (externalAppCss ?: themeObj.str("appCss")).trim()
            val uiOptions = LinkedHashMap<String, Int>()
            val optEl = themeObj.get("uiOptions")
            if (optEl != null && optEl.isJsonObject) {
                optEl.asJsonObject.entrySet().forEach { (k, v) ->
                    if (v.isJsonPrimitive) {
                        runCatching { v.asInt }.getOrNull()?.let { uiOptions[k.trim().uppercase(Locale.ROOT)] = it }
                    }
                }
            }
            if (accent != null || secondary != null || background != null || surface != null ||
                radius != null || glassOpacity != null || disableGlass || disableAnimations ||
                appCss.isNotEmpty() || uiOptions.isNotEmpty()
            ) {
                ReMeshModThemeOverride(
                    accentHex = accent,
                    secondaryHex = secondary,
                    backgroundHex = background,
                    surfaceHex = surface,
                    cardRadiusDp = radius,
                    glassOpacity = glassOpacity,
                    disableGlass = disableGlass,
                    disableAnimations = disableAnimations,
                    appCss = appCss,
                    uiOptions = uiOptions
                )
            } else null
        } else if (!externalAppCss.isNullOrBlank()) {
            ReMeshModThemeOverride(appCss = externalAppCss.trim())
        } else null

        val shaderEl = json.get("shader")
        val shader = if (shaderEl != null && shaderEl.isJsonObject) {
            val sObj = shaderEl.asJsonObject
            val agsl = (externalShader ?: sObj.str("agsl")).trim()
            val tint = normalizeColorHex(sObj.str("overlayTintHex"))
            val alpha = sObj.floatVal("overlayAlpha", 0f).coerceIn(0f, 0.45f)
            val intensityKey = sObj.str("intensityKey").trim().ifEmpty { null }
            val defaultIntensity = sObj.floatVal("defaultIntensity", 0.6f).coerceIn(0f, 1f)
            if (agsl.isNotEmpty() || (tint != null && alpha > 0f)) {
                ReMeshModShader(agsl, tint, alpha, intensityKey, defaultIntensity)
            } else null
        } else if (!externalShader.isNullOrBlank()) {
            ReMeshModShader(agsl = externalShader.trim())
        } else null

        val settingsItems = ArrayList<ReMeshModSettingItem>()
        val settingsEl = json.get("settingsItems")
        if (settingsEl != null && settingsEl.isJsonArray) {
            settingsEl.asJsonArray.take(16).forEach { el ->
                if (!el.isJsonObject) return@forEach
                val itemObj = el.asJsonObject
                val key = itemObj.str("key").trim().take(64)
                val title = itemObj.str("title").trim().take(80)
                if (key.isEmpty() || title.isEmpty()) return@forEach
                val section = itemObj.str("section", "APPEARANCE").trim().uppercase(Locale.ROOT)
                    .takeIf { it in setOf("APPEARANCE", "GENERAL", "STUDY") } ?: "APPEARANCE"
                val type = ModSettingType.fromKey(itemObj.str("type", "toggle"))
                val choices = ArrayList<String>()
                val chEl = itemObj.get("choices")
                if (chEl != null && chEl.isJsonArray) {
                    chEl.asJsonArray.take(8).forEach { c ->
                        if (c.isJsonPrimitive) {
                            val label = c.asString.trim().take(40)
                            if (label.isNotEmpty()) choices.add(label)
                        }
                    }
                }
                val min = itemObj.floatVal("min", 0f)
                val max = itemObj.floatVal("max", 1f).let { if (it <= min) min + 1f else it }
                val bindUiOption = itemObj.str("bindUiOption").trim().uppercase(Locale.ROOT).ifEmpty { null }
                settingsItems.add(
                    ReMeshModSettingItem(
                        key = key,
                        title = title,
                        subtitle = itemObj.str("subtitle").trim().take(160),
                        section = section,
                        type = type,
                        defaultValue = itemObj.str("defaultValue").trim().take(64),
                        choices = choices,
                        min = min,
                        max = max,
                        bindUiOption = bindUiOption
                    )
                )
            }
        }

        val decorEl = json.get("decor")
        val decor = if (decorEl != null && decorEl.isJsonObject) {
            val dObj = decorEl.asJsonObject
            val topCapStyle = dObj.str("topCapStyle", "none").trim().lowercase(Locale.ROOT)
                .takeIf { it in setOf("none", "snow", "neon_bar", "glow_rim") } ?: "none"
            val cornerPattern = dObj.str("cornerPattern", "none").trim().lowercase(Locale.ROOT)
                .takeIf { it in setOf("none", "frost", "cyber_brackets", "sparkles") } ?: "none"
            val screenBorderPattern = dObj.str("screenBorderPattern", "none").trim().lowercase(Locale.ROOT)
                .takeIf { it in setOf("none", "frost_lace", "cyber_hud", "vignette_glow") } ?: "none"
            val lights = ArrayList<String>()
            val lightsEl = dObj.get("topLightsHex")
            if (lightsEl != null && lightsEl.isJsonArray) {
                lightsEl.asJsonArray.take(10).forEach { c ->
                    if (c.isJsonPrimitive) normalizeColorHex(c.asString)?.let { lights.add(it) }
                }
            }
            val buttonAgsl = dObj.str("buttonAgsl").trim()
            val garland = dObj.boolVal("garland", false)
            val tapBurst = dObj.boolVal("tapBurst", false)
            val backdropStyle = dObj.str("backdropStyle", "none").trim().lowercase(Locale.ROOT)
                .takeIf { it in setOf("none", "winter_aurora", "cyber_grid") } ?: "none"
            if (topCapStyle != "none" || cornerPattern != "none" || screenBorderPattern != "none" ||
                lights.isNotEmpty() || buttonAgsl.isNotEmpty() || garland || tapBurst || backdropStyle != "none"
            ) {
                ReMeshModDecor(
                    topCapStyle = topCapStyle,
                    topCapColorHex = normalizeColorHex(dObj.str("topCapColorHex")),
                    topCapAccentHex = normalizeColorHex(dObj.str("topCapAccentHex")),
                    cornerPattern = cornerPattern,
                    cornerColorHex = normalizeColorHex(dObj.str("cornerColorHex")),
                    wipeable = dObj.boolVal("wipeable", false),
                    randomizePerSession = dObj.boolVal("randomizePerSession", true),
                    screenBorderPattern = screenBorderPattern,
                    screenBorderColorHex = normalizeColorHex(dObj.str("screenBorderColorHex")),
                    topLightsHex = lights,
                    garland = garland,
                    tapBurst = tapBurst,
                    backdropStyle = backdropStyle,
                    backdropKey = dObj.str("backdropKey").trim().ifEmpty { null },
                    buttonAgsl = buttonAgsl,
                    intensityKey = dObj.str("intensityKey").trim().ifEmpty { null },
                    enabledKey = dObj.str("enabledKey").trim().ifEmpty { null },
                    defaultIntensity = dObj.floatVal("defaultIntensity", 0.72f).coerceIn(0f, 1f)
                )
            } else null
        } else null

        if (html.isEmpty() && script.isEmpty() && themeOverride == null && shader == null && decor == null && settingsItems.isEmpty()) {
            return ModParseResult.Error("Модификация не содержит кода, темы, шейдера, декора или пунктов настроек")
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
                themeOverride = themeOverride,
                shader = shader,
                decor = decor,
                settingsItems = settingsItems
            )
        )
    }

    fun toJsonString(mod: ReMeshModPackage): String {
        val obj = JsonObject()
        obj.addProperty("format", "remeshmod-v2")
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
            theme.secondaryHex?.let { t.addProperty("secondaryHex", it) }
            theme.backgroundHex?.let { t.addProperty("backgroundHex", it) }
            theme.surfaceHex?.let { t.addProperty("surfaceHex", it) }
            theme.cardRadiusDp?.let { t.addProperty("cardRadiusDp", it) }
            theme.glassOpacity?.let { t.addProperty("glassOpacity", it) }
            if (theme.disableGlass) t.addProperty("disableGlass", true)
            if (theme.disableAnimations) t.addProperty("disableAnimations", true)
            if (theme.appCss.isNotEmpty()) t.addProperty("appCss", theme.appCss)
            if (theme.uiOptions.isNotEmpty()) {
                val opts = JsonObject()
                theme.uiOptions.forEach { (k, v) -> opts.addProperty(k, v) }
                t.add("uiOptions", opts)
            }
            obj.add("theme", t)
        }
        mod.shader?.let { s ->
            val so = JsonObject()
            if (s.agsl.isNotEmpty()) so.addProperty("agsl", s.agsl)
            s.overlayTintHex?.let { so.addProperty("overlayTintHex", it) }
            if (s.overlayAlpha > 0f) so.addProperty("overlayAlpha", s.overlayAlpha)
            s.intensityKey?.let { so.addProperty("intensityKey", it) }
            so.addProperty("defaultIntensity", s.defaultIntensity)
            obj.add("shader", so)
        }
        mod.decor?.let { d ->
            val doObj = JsonObject()
            if (d.topCapStyle != "none") doObj.addProperty("topCapStyle", d.topCapStyle)
            d.topCapColorHex?.let { doObj.addProperty("topCapColorHex", it) }
            d.topCapAccentHex?.let { doObj.addProperty("topCapAccentHex", it) }
            if (d.cornerPattern != "none") doObj.addProperty("cornerPattern", d.cornerPattern)
            d.cornerColorHex?.let { doObj.addProperty("cornerColorHex", it) }
            if (d.wipeable) doObj.addProperty("wipeable", true)
            if (!d.randomizePerSession) doObj.addProperty("randomizePerSession", false)
            if (d.screenBorderPattern != "none") doObj.addProperty("screenBorderPattern", d.screenBorderPattern)
            d.screenBorderColorHex?.let { doObj.addProperty("screenBorderColorHex", it) }
            if (d.topLightsHex.isNotEmpty()) {
                val la = JsonArray()
                d.topLightsHex.forEach { la.add(it) }
                doObj.add("topLightsHex", la)
            }
            if (d.garland) doObj.addProperty("garland", true)
            if (d.tapBurst) doObj.addProperty("tapBurst", true)
            if (d.backdropStyle != "none") doObj.addProperty("backdropStyle", d.backdropStyle)
            d.backdropKey?.let { doObj.addProperty("backdropKey", it) }
            if (d.buttonAgsl.isNotEmpty()) doObj.addProperty("buttonAgsl", d.buttonAgsl)
            d.intensityKey?.let { doObj.addProperty("intensityKey", it) }
            d.enabledKey?.let { doObj.addProperty("enabledKey", it) }
            doObj.addProperty("defaultIntensity", d.defaultIntensity)
            obj.add("decor", doObj)
        }
        if (mod.settingsItems.isNotEmpty()) {
            val arr = JsonArray()
            mod.settingsItems.forEach { item ->
                val io = JsonObject()
                io.addProperty("key", item.key)
                io.addProperty("title", item.title)
                if (item.subtitle.isNotEmpty()) io.addProperty("subtitle", item.subtitle)
                io.addProperty("section", item.section)
                io.addProperty("type", item.type.key)
                if (item.defaultValue.isNotEmpty()) io.addProperty("defaultValue", item.defaultValue)
                if (item.choices.isNotEmpty()) {
                    val ca = JsonArray()
                    item.choices.forEach { ca.add(it) }
                    io.add("choices", ca)
                }
                if (item.type == ModSettingType.SLIDER) {
                    io.addProperty("min", item.min)
                    io.addProperty("max", item.max)
                }
                item.bindUiOption?.let { io.addProperty("bindUiOption", it) }
                arr.add(io)
            }
            obj.add("settingsItems", arr)
        }
        return prettyGson.toJson(obj)
    }

    /** Official Eco-Mode mod: disables glass blur, ripples, and animations for maximum battery life + adds Settings controls. */
    fun sampleEcoModeMod(): ReMeshModPackage = ReMeshModPackage(
        id = "remesh.official.eco_mode",
        name = "Эко-режим (Батарея MAX)",
        version = "1.0.0",
        author = "ReMesh SDK",
        description = "Полностью отключает размытие стекла, анимации и переходы для максимальной автономности и мгновенного отклика. Добавляет пункты управления в Настройки → Оформление.",
        placement = ModPlacement.THEME_OVERRIDE,
        permissions = setOf(ModPermission.THEME_OVERRIDE, ModPermission.SETTINGS_UI, ModPermission.STORAGE),
        themeOverride = ReMeshModThemeOverride(
            disableGlass = true,
            disableAnimations = true,
            uiOptions = mapOf(
                "GLASS_QUALITY" to 1,
                "GLASS_MOTION" to 2,
                "REACTIVE_GLASS" to 1,
                "TRANSITION_STYLE" to 3,
                "FOCUS_MODE" to 1
            )
        ),
        settingsItems = listOf(
            ReMeshModSettingItem(
                key = "eco_density",
                title = "Плотность списков (Эко)",
                subtitle = "Компактные списки уменьшают прокрутку",
                section = "APPEARANCE",
                type = ModSettingType.CHOICE,
                defaultValue = "1",
                choices = listOf("Обычные", "Компактные", "Свободные"),
                bindUiOption = "DENSITY"
            ),
            ReMeshModSettingItem(
                key = "eco_outline",
                title = "Контуры карточек (Эко)",
                subtitle = "Чёткие границы без теней и размытия",
                section = "APPEARANCE",
                type = ModSettingType.CHOICE,
                defaultValue = "0",
                choices = listOf("Тонкие", "Яркие", "Скрытые"),
                bindUiOption = "OUTLINE"
            )
        )
    )

    /** Official Warm Night Shader mod: custom AGSL RuntimeShader (API 33+) + Canvas fallback + live intensity slider in Settings. */
    fun sampleWarmShaderMod(): ReMeshModPackage = ReMeshModPackage(
        id = "remesh.official.warm_shader",
        name = "Ночной AGSL-шейдер",
        version = "1.0.0",
        author = "ReMesh SDK",
        description = "Мягкий тёплый фильтр защиты глаз и деликатная виньетка через пользовательский AGSL-шейдер (API 33+) или Canvas-фильтр (API 26–32). Добавляет ползунок интенсивности в Настройки → Оформление.",
        placement = ModPlacement.THEME_OVERRIDE,
        permissions = setOf(ModPermission.SHADER_EFFECT, ModPermission.SETTINGS_UI, ModPermission.STORAGE),
        shader = ReMeshModShader(
            agsl = """
                uniform shader content;
                uniform float2 resolution;
                uniform float intensity;
                half4 main(float2 p) {
                    half4 c = content.eval(p);
                    float2 uv = p / max(resolution, float2(1.0, 1.0));
                    float2 d = uv - 0.5;
                    float vig = clamp(1.0 - dot(d, d) * 0.45 * intensity, 0.72, 1.0);
                    float3 warm = float3(
                        min(c.r * (1.0 + 0.06 * intensity), c.a),
                        c.g * (1.0 - 0.03 * intensity),
                        c.b * (1.0 - 0.22 * intensity)
                    );
                    return half4(clamp(warm * vig, 0.0, c.a), c.a);
                }
            """.trimIndent(),
            overlayTintHex = "#FF9E3D",
            overlayAlpha = 0.14f,
            intensityKey = "warm_intensity",
            defaultIntensity = 0.55f
        ),
        settingsItems = listOf(
            ReMeshModSettingItem(
                key = "warm_intensity",
                title = "Интенсивность ночного шейдера",
                subtitle = "Регулирует теплоту и виньетку в реальном времени",
                section = "APPEARANCE",
                type = ModSettingType.SLIDER,
                defaultValue = "0.55",
                min = 0f,
                max = 1f
            )
        )
    )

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
