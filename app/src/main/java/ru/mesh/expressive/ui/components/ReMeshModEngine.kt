package ru.mesh.expressive.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.local.ReMeshModStore
import ru.mesh.expressive.data.model.InstalledReMeshMod
import ru.mesh.expressive.data.model.ModPermission
import ru.mesh.expressive.data.model.ModSettingType
import ru.mesh.expressive.data.model.ReMeshModPackage
import ru.mesh.expressive.data.model.ReMeshModShader
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.AppColorRole
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import kotlin.math.roundToInt

internal data class ActiveModShader(
    val modId: String,
    val shader: ReMeshModShader,
    val intensity: Float
)

internal data class EffectiveModAppearance(
    val customization: UiCustomization,
    val glassEnabled: Boolean,
    val glassOpacity: Float,
    val springPhysicsEnabled: Boolean,
    val customCss: String,
    val activeShader: ActiveModShader?
)

/**
 * Pure non-destructive resolver layering active mods over user settings.
 * Disabling or uninstalling a mod immediately restores original user settings.
 */
internal fun resolveModAppearance(
    baseCustomization: UiCustomization,
    baseGlassEnabled: Boolean,
    baseGlassOpacity: Float,
    baseSpringPhysics: Boolean,
    baseCss: String,
    installedMods: List<InstalledReMeshMod>,
    readModStorage: (modId: String, key: String) -> String?
): EffectiveModAppearance {
    var customization = baseCustomization
    var glassEnabled = baseGlassEnabled
    var glassOpacity = baseGlassOpacity
    var springPhysics = baseSpringPhysics
    val cssParts = ArrayList<String>().apply { if (baseCss.isNotBlank()) add(baseCss) }
    var activeShader: ActiveModShader? = null

    for (entry in installedMods) {
        if (!entry.enabled) continue
        val pkg = entry.pkg

        if (ModPermission.THEME_OVERRIDE in pkg.permissions) {
            pkg.themeOverride?.let { theme ->
                theme.accentHex?.let { customization = customization.withColor(AppColorRole.PRIMARY, it) }
                theme.secondaryHex?.let { customization = customization.withColor(AppColorRole.SECONDARY, it) }
                theme.backgroundHex?.let { customization = customization.withColor(AppColorRole.BACKGROUND, it) }
                theme.surfaceHex?.let { customization = customization.withColor(AppColorRole.SURFACE, it) }
                theme.glassOpacity?.let { glassOpacity = it }
                if (theme.disableGlass) glassEnabled = false
                if (theme.disableAnimations) springPhysics = false
                if (theme.appCss.isNotBlank()) cssParts.add(theme.appCss)
                theme.uiOptions.forEach { (optionName, value) ->
                    UiOption.entries.firstOrNull { it.name == optionName }?.let { opt ->
                        customization = customization.update(opt, value)
                    }
                }
            }
        }

        if (ModPermission.SETTINGS_UI in pkg.permissions && pkg.settingsItems.isNotEmpty()) {
            pkg.settingsItems.forEach { item ->
                val targetOptName = item.bindUiOption ?: return@forEach
                val opt = UiOption.entries.firstOrNull { it.name == targetOptName } ?: return@forEach
                val raw = readModStorage(pkg.id, item.key) ?: item.defaultValue
                val choiceIndex = when (item.type) {
                    ModSettingType.TOGGLE -> if (raw.equals("true", true) || raw == "1") 1 else 0
                    ModSettingType.CHOICE -> raw.toIntOrNull() ?: 0
                    else -> raw.toIntOrNull()
                }
                if (choiceIndex != null && choiceIndex in opt.choices.indices) {
                    customization = customization.update(opt, choiceIndex)
                }
            }
        }

        if (activeShader == null && ModPermission.SHADER_EFFECT in pkg.permissions && pkg.shader != null) {
            val s = pkg.shader
            val rawIntensity = s.intensityKey?.let { readModStorage(pkg.id, it) }?.toFloatOrNull()
                ?: s.defaultIntensity
            activeShader = ActiveModShader(pkg.id, s, rawIntensity.coerceIn(0f, 1f))
        }
    }

    return EffectiveModAppearance(
        customization = customization,
        glassEnabled = glassEnabled,
        glassOpacity = glassOpacity,
        springPhysicsEnabled = springPhysics,
        customCss = cssParts.joinToString("\n"),
        activeShader = activeShader
    )
}

private fun parseHexColorOrNull(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    val clean = hex.trim().removePrefix("#")
    val value = clean.toLongOrNull(16) ?: return null
    return when (clean.length) {
        6 -> Color(0xFF000000L or value)
        8 -> Color(value)
        else -> null
    }
}

/**
 * Applies a mod's AGSL RuntimeShader (API 33+) or Canvas color filter fallback (API 26-32) to the root UI.
 * Zero overhead when no shader mod is active; malformed AGSL never crashes the app.
 */
@Composable
internal fun Modifier.applyModShaderOverlay(activeShader: ActiveModShader?): Modifier {
    if (activeShader == null || activeShader.intensity <= 0.005f) return this
    val spec = activeShader.shader
    val intensity = activeShader.intensity

    if (Build.VERSION.SDK_INT >= 33 && spec.agsl.isNotBlank()) {
        val compiled = remember(activeShader.modId, spec.agsl) {
            runCatching { RuntimeShader(spec.agsl) }.getOrNull()
        }
        if (compiled != null) {
            return cachedModEffect(compiled, intensity)
        }
    }

    val tint = parseHexColorOrNull(spec.overlayTintHex)
    val alpha = (spec.overlayAlpha * intensity).coerceIn(0f, 0.45f)
    if (tint == null || alpha <= 0.005f) return this
    return this.drawWithContent {
        drawContent()
        drawRect(tint.copy(alpha = alpha))
    }
}

/**
 * Renders custom settings items contributed by enabled mods for the given Settings tab section.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModSettingsSection(
    section: String,
    onOpenMod: (ReMeshModPackage) -> Unit
) {
    val context = LocalContext.current
    val mods by ReMeshModStore.mods.collectAsState()
    val revision by ReMeshModStore.storageRevision.collectAsState()

    val entries = remember(mods, section) {
        mods.filter {
            it.enabled &&
                ModPermission.SETTINGS_UI in it.pkg.permissions &&
                it.pkg.settingsItems.any { item -> item.section.equals(section, ignoreCase = true) }
        }
    }
    if (entries.isEmpty()) return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        entries.forEach { installed ->
            val pkg = installed.pkg
            val items = pkg.settingsItems.filter { it.section.equals(section, ignoreCase = true) }
            MeshCard(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(ReMeshIcons.Widgets, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(
                            text = "${pkg.name} · настройки мода",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    items.forEach { item ->
                        val currentRaw = remember(pkg.id, item.key, revision) {
                            ReMeshModStore.getStorageValue(context, pkg.id, item.key) ?: item.defaultValue
                        }
                        when (item.type) {
                            ModSettingType.TOGGLE -> {
                                val checked = currentRaw.equals("true", true) || currentRaw == "1"
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        if (item.subtitle.isNotBlank()) {
                                            Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Switch(
                                        checked = checked,
                                        onCheckedChange = { v ->
                                            ReMeshModStore.setStorageValue(context, pkg.id, item.key, if (v) "true" else "false")
                                        }
                                    )
                                }
                            }
                            ModSettingType.CHOICE -> {
                                val selectedIdx = currentRaw.toIntOrNull() ?: 0
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    if (item.subtitle.isNotBlank()) {
                                        Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        item.choices.forEachIndexed { idx, label ->
                                            FilterChip(
                                                selected = selectedIdx == idx,
                                                onClick = {
                                                    ReMeshModStore.setStorageValue(context, pkg.id, item.key, idx.toString())
                                                },
                                                label = { Text(label) }
                                            )
                                        }
                                    }
                                }
                            }
                            ModSettingType.SLIDER -> {
                                val sliderVal = (currentRaw.toFloatOrNull() ?: item.min).coerceIn(item.min, item.max)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${((sliderVal - item.min) / (item.max - item.min) * 100f).roundToInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (item.subtitle.isNotBlank()) {
                                        Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Slider(
                                        value = sliderVal,
                                        onValueChange = { v ->
                                            ReMeshModStore.setStorageValue(context, pkg.id, item.key, String.format(java.util.Locale.ROOT, "%.2f", v))
                                        },
                                        valueRange = item.min..item.max
                                    )
                                }
                            }
                            ModSettingType.ACTION -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        if (item.subtitle.isNotBlank()) {
                                            Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    MeshFilledTonalButton(onClick = { onOpenMod(pkg) }) {
                                        Text("Открыть")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


// Each layer owns its uniforms. Never share a mutable shader between differently sized cards.
@androidx.annotation.RequiresApi(33)
@Composable
internal fun Modifier.cachedModEffect(shader: RuntimeShader, intensity: Float): Modifier {
    val cache = remember(shader, intensity) { ModEffectCache(shader, intensity) }
    return graphicsLayer { renderEffect = cache.forSize(size) }
}

@androidx.annotation.RequiresApi(33)
private class ModEffectCache(private val shader: RuntimeShader, private val intensity: Float) {
    private var previous = androidx.compose.ui.geometry.Size.Unspecified
    private var effect: androidx.compose.ui.graphics.RenderEffect? = null

    fun forSize(size: androidx.compose.ui.geometry.Size): androidx.compose.ui.graphics.RenderEffect? {
        if (size == previous) return effect
        previous = size
        effect = if (size.width <= 1f || size.height <= 1f) null else runCatching {
            // Both uniforms are optional in SDK v4.
            runCatching { shader.setFloatUniform("resolution", size.width, size.height) }
            runCatching { shader.setFloatUniform("intensity", intensity) }
            RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }.getOrNull()
        return effect
    }
}
