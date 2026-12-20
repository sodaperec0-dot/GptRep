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
    DASHBOARD_TOP("dashboard_top", "Сверху на Главной"),
    DASHBOARD_CARD("dashboard_card", "Карточка на Главной"),
    SCHEDULE_TOP("schedule_top", "Сверху в Расписании"),
    HOMEWORK_TOP("homework_top", "Сверху в Заданиях"),
    MARKS_TOP("marks_top", "Сверху в Оценках"),
    FULLSCREEN_APP("fullscreen_app", "Отдельный экран"),
    THEME_OVERRIDE("theme_override", "Редизайн / Эффекты");

    companion object {
        fun fromKey(raw: String?): ModPlacement =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: DASHBOARD_CARD
    }
}

enum class ModSlot(val key: String, val title: String) {
    DASHBOARD_TOP("dashboard_top", "Сверху на Главной"),
    DASHBOARD_CARD("dashboard_card", "Карточка на Главной"),
    SCHEDULE_TOP("schedule_top", "Сверху в Расписании"),
    HOMEWORK_TOP("homework_top", "Сверху в Заданиях"),
    MARKS_TOP("marks_top", "Сверху в Оценках"),
    FULLSCREEN_APP("fullscreen_app", "Отдельный экран"),
    THEME_OVERRIDE("theme_override", "Редизайн / Эффекты");

    companion object {
        fun fromKey(raw: String?): ModSlot? =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) }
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
    val defaultIntensity: Float = 0.6f,
    val cardAgsl: String = "",
    val dockAgsl: String = "",
    val topBarAgsl: String = ""
)

data class ModTopBarSkin(
    val containerHex: String? = null,
    val contentHex: String? = null,
    val alpha: Float? = null,
    val radiusDp: Int? = null,
    val borderHex: String? = null,
    val borderWidthDp: Float? = null
)

data class ModDockSkin(
    val containerHex: String? = null,
    val activeHex: String? = null,
    val inactiveHex: String? = null,
    val lensHex: String? = null,
    val alpha: Float? = null,
    val radiusDp: Int? = null,
    val borderHex: String? = null,
    val borderWidthDp: Float? = null
)

data class ModCardSkin(
    val containerHex: String? = null,
    val featuredContainerHex: String? = null,
    val contentHex: String? = null,
    val borderHex: String? = null,
    val borderWidthDp: Float? = null,
    val radiusDp: Int? = null,
    val alpha: Float? = null,
    val elevationDp: Float? = null
)

data class ModButtonSkin(
    val containerHex: String? = null,
    val contentHex: String? = null,
    val borderHex: String? = null,
    val borderWidthDp: Float? = null,
    val radiusDp: Int? = null
)

data class ModTypographySkin(
    val fontScaleMultiplier: Float? = null,
    val letterSpacingDelta: Float? = null,
    val boldHeadings: Boolean? = null
)

data class ReMeshModSkin(
    val topBar: ModTopBarSkin? = null,
    val dock: ModDockSkin? = null,
    val card: ModCardSkin? = null,
    val button: ModButtonSkin? = null,
    val typography: ModTypographySkin? = null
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
    val settingsItems: List<ReMeshModSettingItem> = emptyList(),
    val skin: ReMeshModSkin? = null,
    val backdropHtml: String = "",
    val backdropOnlyWhenNoWallpaper: Boolean = true,
    val backdropKey: String? = null,
    val overlayHtml: String = "",
    val slots: Set<ModSlot> = emptySet()
) {
    /** Returns true when this mod targets [slot] via explicit [slots] or legacy [placement]. */
    fun targetsSlot(slot: ModSlot): Boolean =
        if (slots.isNotEmpty()) slot in slots
        else placement.key == slot.key
}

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
                                "backdrop.html", "overlay.html",
                                "style.css", "styles.css", "app.css",
                                "script.js", "main.js",
                                "shader.agsl", "card.agsl", "dock.agsl", "topbar.agsl", "top_bar.agsl"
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
            externalBackdropHtml = entries["backdrop.html"],
            externalOverlayHtml = entries["overlay.html"],
            externalCss = entries["style.css"] ?: entries["styles.css"],
            externalAppCss = entries["app.css"],
            externalScript = entries["script.js"] ?: entries["main.js"],
            externalShader = entries["shader.agsl"],
            externalCardAgsl = entries["card.agsl"],
            externalDockAgsl = entries["dock.agsl"],
            externalTopBarAgsl = entries["topbar.agsl"] ?: entries["top_bar.agsl"]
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
            externalBackdropHtml = null,
            externalOverlayHtml = null,
            externalCss = null,
            externalAppCss = null,
            externalScript = null,
            externalShader = null,
            externalCardAgsl = null,
            externalDockAgsl = null,
            externalTopBarAgsl = null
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
        externalBackdropHtml: String?,
        externalOverlayHtml: String?,
        externalCss: String?,
        externalAppCss: String?,
        externalScript: String?,
        externalShader: String?,
        externalCardAgsl: String?,
        externalDockAgsl: String?,
        externalTopBarAgsl: String?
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
        val backdropHtml = (externalBackdropHtml ?: json.str("backdropHtml")).trim()
        val backdropOnlyWhenNoWallpaper = json.boolVal("backdropOnlyWhenNoWallpaper", true)
        val backdropKey = json.str("backdropKey").trim().ifEmpty { null }
        val overlayHtml = (externalOverlayHtml ?: json.str("overlayHtml")).trim()

        val slots = LinkedHashSet<ModSlot>()
        val slotsEl = json.get("slots")
        if (slotsEl != null && slotsEl.isJsonArray) {
            slotsEl.asJsonArray.take(12).forEach { item ->
                if (item.isJsonPrimitive) ModSlot.fromKey(item.asString)?.let(slots::add)
            }
        }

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
            val cardAgsl = (externalCardAgsl ?: sObj.str("cardAgsl")).trim()
            val dockAgsl = (externalDockAgsl ?: sObj.str("dockAgsl")).trim()
            val topBarAgsl = (externalTopBarAgsl ?: sObj.str("topBarAgsl")).trim()
            val tint = normalizeColorHex(sObj.str("overlayTintHex"))
            val alpha = sObj.floatVal("overlayAlpha", 0f).coerceIn(0f, 0.45f)
            val intensityKey = sObj.str("intensityKey").trim().ifEmpty { null }
            val defaultIntensity = sObj.floatVal("defaultIntensity", 0.6f).coerceIn(0f, 1f)
            if (agsl.isNotEmpty() || cardAgsl.isNotEmpty() || dockAgsl.isNotEmpty() || topBarAgsl.isNotEmpty() ||
                (tint != null && alpha > 0f)
            ) {
                ReMeshModShader(
                    agsl = agsl,
                    overlayTintHex = tint,
                    overlayAlpha = alpha,
                    intensityKey = intensityKey,
                    defaultIntensity = defaultIntensity,
                    cardAgsl = cardAgsl,
                    dockAgsl = dockAgsl,
                    topBarAgsl = topBarAgsl
                )
            } else null
        } else if (!externalShader.isNullOrBlank() || !externalCardAgsl.isNullOrBlank() ||
            !externalDockAgsl.isNullOrBlank() || !externalTopBarAgsl.isNullOrBlank()
        ) {
            ReMeshModShader(
                agsl = externalShader.orEmpty().trim(),
                cardAgsl = externalCardAgsl.orEmpty().trim(),
                dockAgsl = externalDockAgsl.orEmpty().trim(),
                topBarAgsl = externalTopBarAgsl.orEmpty().trim()
            )
        } else null

        val skin = parseSkin(json.get("skin"))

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

        if (html.isEmpty() && script.isEmpty() && backdropHtml.isEmpty() && overlayHtml.isEmpty() &&
            themeOverride == null && skin == null && shader == null && decor == null && settingsItems.isEmpty()
        ) {
            return ModParseResult.Error("Модификация не содержит кода, темы, скина, слоя, шейдера, декора или пунктов настроек")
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
                settingsItems = settingsItems,
                skin = skin,
                backdropHtml = backdropHtml,
                backdropOnlyWhenNoWallpaper = backdropOnlyWhenNoWallpaper,
                backdropKey = backdropKey,
                overlayHtml = overlayHtml,
                slots = slots
            )
        )
    }

    private fun parseSkin(el: com.google.gson.JsonElement?): ReMeshModSkin? {
        if (el == null || !el.isJsonObject) return null
        val root = el.asJsonObject

        val topBar = root.get("topBar")?.takeIf { it.isJsonObject }?.asJsonObject?.let { o ->
            val spec = ModTopBarSkin(
                containerHex = normalizeColorHex(o.str("containerHex")),
                contentHex = normalizeColorHex(o.str("contentHex")),
                alpha = if (o.has("alpha")) o.floatVal("alpha", 1f).coerceIn(0f, 1f) else null,
                radiusDp = if (o.has("radiusDp")) o.intVal("radiusDp", 20).coerceIn(0, 48) else null,
                borderHex = normalizeColorHex(o.str("borderHex")),
                borderWidthDp = if (o.has("borderWidthDp")) o.floatVal("borderWidthDp", 1f).coerceIn(0f, 8f) else null
            )
            if (spec.containerHex != null || spec.contentHex != null || spec.alpha != null ||
                spec.radiusDp != null || spec.borderHex != null || spec.borderWidthDp != null
            ) spec else null
        }

        val dock = root.get("dock")?.takeIf { it.isJsonObject }?.asJsonObject?.let { o ->
            val spec = ModDockSkin(
                containerHex = normalizeColorHex(o.str("containerHex")),
                activeHex = normalizeColorHex(o.str("activeHex")),
                inactiveHex = normalizeColorHex(o.str("inactiveHex")),
                lensHex = normalizeColorHex(o.str("lensHex")),
                alpha = if (o.has("alpha")) o.floatVal("alpha", 1f).coerceIn(0f, 1f) else null,
                radiusDp = if (o.has("radiusDp")) o.intVal("radiusDp", 24).coerceIn(0, 48) else null,
                borderHex = normalizeColorHex(o.str("borderHex")),
                borderWidthDp = if (o.has("borderWidthDp")) o.floatVal("borderWidthDp", 1f).coerceIn(0f, 8f) else null
            )
            if (spec.containerHex != null || spec.activeHex != null || spec.inactiveHex != null ||
                spec.lensHex != null || spec.alpha != null || spec.radiusDp != null ||
                spec.borderHex != null || spec.borderWidthDp != null
            ) spec else null
        }

        val card = root.get("card")?.takeIf { it.isJsonObject }?.asJsonObject?.let { o ->
            val spec = ModCardSkin(
                containerHex = normalizeColorHex(o.str("containerHex")),
                featuredContainerHex = normalizeColorHex(o.str("featuredContainerHex")),
                contentHex = normalizeColorHex(o.str("contentHex")),
                borderHex = normalizeColorHex(o.str("borderHex")),
                borderWidthDp = if (o.has("borderWidthDp")) o.floatVal("borderWidthDp", 1f).coerceIn(0f, 8f) else null,
                radiusDp = if (o.has("radiusDp")) o.intVal("radiusDp", 20).coerceIn(0, 48) else null,
                alpha = if (o.has("alpha")) o.floatVal("alpha", 1f).coerceIn(0f, 1f) else null,
                elevationDp = if (o.has("elevationDp")) o.floatVal("elevationDp", 0f).coerceIn(0f, 24f) else null
            )
            if (spec.containerHex != null || spec.featuredContainerHex != null || spec.contentHex != null ||
                spec.borderHex != null || spec.borderWidthDp != null || spec.radiusDp != null ||
                spec.alpha != null || spec.elevationDp != null
            ) spec else null
        }

        val button = root.get("button")?.takeIf { it.isJsonObject }?.asJsonObject?.let { o ->
            val spec = ModButtonSkin(
                containerHex = normalizeColorHex(o.str("containerHex")),
                contentHex = normalizeColorHex(o.str("contentHex")),
                borderHex = normalizeColorHex(o.str("borderHex")),
                borderWidthDp = if (o.has("borderWidthDp")) o.floatVal("borderWidthDp", 1f).coerceIn(0f, 8f) else null,
                radiusDp = if (o.has("radiusDp")) o.intVal("radiusDp", 16).coerceIn(0, 48) else null
            )
            if (spec.containerHex != null || spec.contentHex != null || spec.borderHex != null ||
                spec.borderWidthDp != null || spec.radiusDp != null
            ) spec else null
        }

        val typography = root.get("typography")?.takeIf { it.isJsonObject }?.asJsonObject?.let { o ->
            val spec = ModTypographySkin(
                fontScaleMultiplier = if (o.has("fontScaleMultiplier")) {
                    o.floatVal("fontScaleMultiplier", 1f).coerceIn(0.85f, 1.25f)
                } else null,
                letterSpacingDelta = if (o.has("letterSpacingDelta")) {
                    o.floatVal("letterSpacingDelta", 0f).coerceIn(-2f, 6f)
                } else null,
                boldHeadings = if (o.has("boldHeadings")) o.boolVal("boldHeadings", false) else null
            )
            if (spec.fontScaleMultiplier != null || spec.letterSpacingDelta != null || spec.boldHeadings != null) {
                spec
            } else null
        }

        return if (topBar != null || dock != null || card != null || button != null || typography != null) {
            ReMeshModSkin(topBar, dock, card, button, typography)
        } else null
    }

    fun toJsonString(mod: ReMeshModPackage): String {
        val usesV4 = mod.skin != null ||
            mod.backdropHtml.isNotEmpty() ||
            mod.overlayHtml.isNotEmpty() ||
            !mod.backdropOnlyWhenNoWallpaper ||
            mod.backdropKey != null ||
            mod.slots.isNotEmpty() ||
            mod.shader?.let { it.cardAgsl.isNotEmpty() || it.dockAgsl.isNotEmpty() || it.topBarAgsl.isNotEmpty() } == true ||
            mod.placement in setOf(
                ModPlacement.DASHBOARD_TOP, ModPlacement.SCHEDULE_TOP,
                ModPlacement.HOMEWORK_TOP, ModPlacement.MARKS_TOP
            )
        val obj = JsonObject()
        obj.addProperty("format", if (usesV4) "remeshmod-v4" else "remeshmod-v2")
        obj.addProperty("id", mod.id)
        obj.addProperty("name", mod.name)
        obj.addProperty("version", mod.version)
        obj.addProperty("author", mod.author)
        obj.addProperty("description", mod.description)
        obj.addProperty("placement", mod.placement.key)
        if (mod.slots.isNotEmpty()) {
            val sa = JsonArray()
            mod.slots.forEach { sa.add(it.key) }
            obj.add("slots", sa)
        }
        obj.addProperty("cardHeightDp", mod.cardHeightDp)
        val perms = JsonArray()
        mod.permissions.forEach { perms.add(it.key) }
        obj.add("permissions", perms)
        if (mod.html.isNotEmpty()) obj.addProperty("html", mod.html)
        if (mod.css.isNotEmpty()) obj.addProperty("css", mod.css)
        if (mod.script.isNotEmpty()) obj.addProperty("script", mod.script)
        if (mod.backdropHtml.isNotEmpty()) obj.addProperty("backdropHtml", mod.backdropHtml)
        if (!mod.backdropOnlyWhenNoWallpaper) obj.addProperty("backdropOnlyWhenNoWallpaper", false)
        mod.backdropKey?.let { obj.addProperty("backdropKey", it) }
        if (mod.overlayHtml.isNotEmpty()) obj.addProperty("overlayHtml", mod.overlayHtml)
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
            if (s.cardAgsl.isNotEmpty()) so.addProperty("cardAgsl", s.cardAgsl)
            if (s.dockAgsl.isNotEmpty()) so.addProperty("dockAgsl", s.dockAgsl)
            if (s.topBarAgsl.isNotEmpty()) so.addProperty("topBarAgsl", s.topBarAgsl)
            s.overlayTintHex?.let { so.addProperty("overlayTintHex", it) }
            if (s.overlayAlpha > 0f) so.addProperty("overlayAlpha", s.overlayAlpha)
            s.intensityKey?.let { so.addProperty("intensityKey", it) }
            so.addProperty("defaultIntensity", s.defaultIntensity)
            obj.add("shader", so)
        }
        mod.skin?.let { skin ->
            val sk = JsonObject()
            skin.topBar?.let { tb ->
                val o = JsonObject()
                tb.containerHex?.let { o.addProperty("containerHex", it) }
                tb.contentHex?.let { o.addProperty("contentHex", it) }
                tb.alpha?.let { o.addProperty("alpha", it) }
                tb.radiusDp?.let { o.addProperty("radiusDp", it) }
                tb.borderHex?.let { o.addProperty("borderHex", it) }
                tb.borderWidthDp?.let { o.addProperty("borderWidthDp", it) }
                sk.add("topBar", o)
            }
            skin.dock?.let { dk ->
                val o = JsonObject()
                dk.containerHex?.let { o.addProperty("containerHex", it) }
                dk.activeHex?.let { o.addProperty("activeHex", it) }
                dk.inactiveHex?.let { o.addProperty("inactiveHex", it) }
                dk.lensHex?.let { o.addProperty("lensHex", it) }
                dk.alpha?.let { o.addProperty("alpha", it) }
                dk.radiusDp?.let { o.addProperty("radiusDp", it) }
                dk.borderHex?.let { o.addProperty("borderHex", it) }
                dk.borderWidthDp?.let { o.addProperty("borderWidthDp", it) }
                sk.add("dock", o)
            }
            skin.card?.let { cd ->
                val o = JsonObject()
                cd.containerHex?.let { o.addProperty("containerHex", it) }
                cd.featuredContainerHex?.let { o.addProperty("featuredContainerHex", it) }
                cd.contentHex?.let { o.addProperty("contentHex", it) }
                cd.borderHex?.let { o.addProperty("borderHex", it) }
                cd.borderWidthDp?.let { o.addProperty("borderWidthDp", it) }
                cd.radiusDp?.let { o.addProperty("radiusDp", it) }
                cd.alpha?.let { o.addProperty("alpha", it) }
                cd.elevationDp?.let { o.addProperty("elevationDp", it) }
                sk.add("card", o)
            }
            skin.button?.let { bt ->
                val o = JsonObject()
                bt.containerHex?.let { o.addProperty("containerHex", it) }
                bt.contentHex?.let { o.addProperty("contentHex", it) }
                bt.borderHex?.let { o.addProperty("borderHex", it) }
                bt.borderWidthDp?.let { o.addProperty("borderWidthDp", it) }
                bt.radiusDp?.let { o.addProperty("radiusDp", it) }
                sk.add("button", o)
            }
            skin.typography?.let { ty ->
                val o = JsonObject()
                ty.fontScaleMultiplier?.let { o.addProperty("fontScaleMultiplier", it) }
                ty.letterSpacingDelta?.let { o.addProperty("letterSpacingDelta", it) }
                ty.boldHeadings?.let { o.addProperty("boldHeadings", it) }
                sk.add("typography", o)
            }
            obj.add("skin", sk)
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
