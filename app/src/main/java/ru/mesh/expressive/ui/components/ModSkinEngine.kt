package ru.mesh.expressive.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import org.json.JSONObject
import ru.mesh.expressive.data.local.ReMeshModStore
import ru.mesh.expressive.data.model.InstalledReMeshMod
import ru.mesh.expressive.data.model.ModButtonSkin
import ru.mesh.expressive.data.model.ModCardSkin
import ru.mesh.expressive.data.model.ModDockSkin
import ru.mesh.expressive.data.model.ModPermission
import ru.mesh.expressive.data.model.ModSlot
import ru.mesh.expressive.data.model.ModTopBarSkin
import ru.mesh.expressive.data.model.ModTypographySkin
import ru.mesh.expressive.data.model.ReMeshModPackage
import ru.mesh.expressive.ui.viewmodel.MainTab

internal data class ActiveComponentShader(
    val modId: String,
    val agsl: String,
    val intensity: Float
)

internal data class ResolvedTopBarSkin(
    val containerColor: Color? = null,
    val contentColor: Color? = null,
    val alpha: Float? = null,
    val shape: RoundedCornerShape? = null,
    val border: BorderStroke? = null
)

internal data class ResolvedDockSkin(
    val containerColor: Color? = null,
    val activeColor: Color? = null,
    val inactiveColor: Color? = null,
    val lensColor: Color? = null,
    val alpha: Float? = null,
    val shape: RoundedCornerShape? = null,
    val border: BorderStroke? = null
)

internal data class ResolvedCardSkin(
    val containerColor: Color? = null,
    val featuredContainerColor: Color? = null,
    val contentColor: Color? = null,
    val border: BorderStroke? = null,
    val shape: RoundedCornerShape? = null,
    val alpha: Float? = null,
    val elevationDp: Dp = 0.dp
)

internal data class ResolvedButtonSkin(
    val containerColor: Color? = null,
    val contentColor: Color? = null,
    val border: BorderStroke? = null,
    val shape: RoundedCornerShape? = null
)

private fun parseModBorder(hex: String?, widthDp: Float?): BorderStroke? {
    val c = parseModColorHex(hex) ?: return null
    val w = (widthDp ?: 1f).coerceIn(0f, 8f)
    return if (w > 0f) BorderStroke(w.dp, c) else null
}

internal data class ActiveModSkin(
    val topBar: ModTopBarSkin? = null,
    val dock: ModDockSkin? = null,
    val card: ModCardSkin? = null,
    val button: ModButtonSkin? = null,
    val typography: ModTypographySkin? = null,
    val cardAgsl: ActiveComponentShader? = null,
    val dockAgsl: ActiveComponentShader? = null,
    val topBarAgsl: ActiveComponentShader? = null
) {
    // Pre-parsed once when ActiveModSkin is created so cards/buttons/topBar/dock allocate zero colors/shapes/borders per recomposition.
    val resolvedTopBar: ResolvedTopBarSkin? = topBar?.let { tb ->
        ResolvedTopBarSkin(
            containerColor = parseModColorHex(tb.containerHex),
            contentColor = parseModColorHex(tb.contentHex),
            alpha = tb.alpha?.coerceIn(0f, 1f),
            shape = tb.radiusDp?.let { RoundedCornerShape(bottomStart = it.dp, bottomEnd = it.dp) },
            border = parseModBorder(tb.borderHex, tb.borderWidthDp)
        )
    }

    val resolvedDock: ResolvedDockSkin? = dock?.let { dk ->
        ResolvedDockSkin(
            containerColor = parseModColorHex(dk.containerHex),
            activeColor = parseModColorHex(dk.activeHex),
            inactiveColor = parseModColorHex(dk.inactiveHex),
            lensColor = parseModColorHex(dk.lensHex),
            alpha = dk.alpha?.coerceIn(0f, 1f),
            shape = dk.radiusDp?.let { RoundedCornerShape(it.dp) },
            border = parseModBorder(dk.borderHex, dk.borderWidthDp)
        )
    }

    val resolvedCard: ResolvedCardSkin? = card?.let { cd ->
        ResolvedCardSkin(
            containerColor = parseModColorHex(cd.containerHex),
            featuredContainerColor = parseModColorHex(cd.featuredContainerHex),
            contentColor = parseModColorHex(cd.contentHex),
            border = parseModBorder(cd.borderHex, cd.borderWidthDp),
            shape = cd.radiusDp?.let { RoundedCornerShape(it.dp) },
            alpha = cd.alpha?.coerceIn(0f, 1f),
            elevationDp = (cd.elevationDp ?: 0f).dp
        )
    }

    val resolvedButton: ResolvedButtonSkin? = button?.let { bt ->
        ResolvedButtonSkin(
            containerColor = parseModColorHex(bt.containerHex),
            contentColor = parseModColorHex(bt.contentHex),
            border = parseModBorder(bt.borderHex, bt.borderWidthDp),
            shape = bt.radiusDp?.let { RoundedCornerShape(it.dp) }
        )
    }
}

internal data class ActiveModHtmlLayer(
    val mod: ReMeshModPackage,
    val html: String
)

internal class ModSlotHost(
    val snapshot: @Composable () -> ModDiarySnapshot,
    val onNavigate: (MainTab) -> Unit
)

internal val LocalModSkin = staticCompositionLocalOf<ActiveModSkin?> { null }
internal val LocalModSlotHost = staticCompositionLocalOf<ModSlotHost?> { null }

internal fun parseModColorHex(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    val clean = hex.trim().removePrefix("#")
    val value = clean.toLongOrNull(16) ?: return null
    return when (clean.length) {
        6 -> Color(0xFF000000L or value)
        8 -> Color(value and 0xFFFFFFFFL)
        else -> null
    }
}

/**
 * Pure JVM-testable resolver merging active mod skins and per-component AGSL shaders.
 * Later enabled mods override individual non-null fields from earlier enabled mods.
 * Returns null when no enabled mod provides skin or component shader overrides.
 */
internal fun resolveActiveModSkin(
    installedMods: List<InstalledReMeshMod>,
    readModStorage: (modId: String, key: String) -> String?
): ActiveModSkin? {
    var topBar: ModTopBarSkin? = null
    var dock: ModDockSkin? = null
    var card: ModCardSkin? = null
    var button: ModButtonSkin? = null
    var typography: ModTypographySkin? = null
    var cardAgsl: ActiveComponentShader? = null
    var dockAgsl: ActiveComponentShader? = null
    var topBarAgsl: ActiveComponentShader? = null

    for (entry in installedMods) {
        if (!entry.enabled) continue
        val pkg = entry.pkg

        if (ModPermission.THEME_OVERRIDE in pkg.permissions) {
            pkg.skin?.let { sk ->
                sk.topBar?.let { tb ->
                    topBar = if (topBar == null) tb else ModTopBarSkin(
                        containerHex = tb.containerHex ?: topBar!!.containerHex,
                        contentHex = tb.contentHex ?: topBar!!.contentHex,
                        alpha = tb.alpha ?: topBar!!.alpha,
                        radiusDp = tb.radiusDp ?: topBar!!.radiusDp,
                        borderHex = tb.borderHex ?: topBar!!.borderHex,
                        borderWidthDp = tb.borderWidthDp ?: topBar!!.borderWidthDp
                    )
                }
                sk.dock?.let { dk ->
                    dock = if (dock == null) dk else ModDockSkin(
                        containerHex = dk.containerHex ?: dock!!.containerHex,
                        activeHex = dk.activeHex ?: dock!!.activeHex,
                        inactiveHex = dk.inactiveHex ?: dock!!.inactiveHex,
                        lensHex = dk.lensHex ?: dock!!.lensHex,
                        alpha = dk.alpha ?: dock!!.alpha,
                        radiusDp = dk.radiusDp ?: dock!!.radiusDp,
                        borderHex = dk.borderHex ?: dock!!.borderHex,
                        borderWidthDp = dk.borderWidthDp ?: dock!!.borderWidthDp
                    )
                }
                sk.card?.let { cd ->
                    card = if (card == null) cd else ModCardSkin(
                        containerHex = cd.containerHex ?: card!!.containerHex,
                        featuredContainerHex = cd.featuredContainerHex ?: card!!.featuredContainerHex,
                        contentHex = cd.contentHex ?: card!!.contentHex,
                        borderHex = cd.borderHex ?: card!!.borderHex,
                        borderWidthDp = cd.borderWidthDp ?: card!!.borderWidthDp,
                        radiusDp = cd.radiusDp ?: card!!.radiusDp,
                        alpha = cd.alpha ?: card!!.alpha,
                        elevationDp = cd.elevationDp ?: card!!.elevationDp
                    )
                }
                sk.button?.let { bt ->
                    button = if (button == null) bt else ModButtonSkin(
                        containerHex = bt.containerHex ?: button!!.containerHex,
                        contentHex = bt.contentHex ?: button!!.contentHex,
                        borderHex = bt.borderHex ?: button!!.borderHex,
                        borderWidthDp = bt.borderWidthDp ?: button!!.borderWidthDp,
                        radiusDp = bt.radiusDp ?: button!!.radiusDp
                    )
                }
                sk.typography?.let { ty ->
                    typography = if (typography == null) ty else ModTypographySkin(
                        fontScaleMultiplier = ty.fontScaleMultiplier ?: typography!!.fontScaleMultiplier,
                        letterSpacingDelta = ty.letterSpacingDelta ?: typography!!.letterSpacingDelta,
                        boldHeadings = ty.boldHeadings ?: typography!!.boldHeadings
                    )
                }
            }
        }

        if (ModPermission.SHADER_EFFECT in pkg.permissions) {
            pkg.shader?.let { sh ->
                val intensity = (sh.intensityKey?.let { readModStorage(pkg.id, it) }?.toFloatOrNull()
                    ?: sh.defaultIntensity).coerceIn(0f, 1f)
                if (intensity > 0.005f) {
                    if (sh.cardAgsl.isNotBlank()) cardAgsl = ActiveComponentShader(pkg.id, sh.cardAgsl, intensity)
                    if (sh.dockAgsl.isNotBlank()) dockAgsl = ActiveComponentShader(pkg.id, sh.dockAgsl, intensity)
                    if (sh.topBarAgsl.isNotBlank()) topBarAgsl = ActiveComponentShader(pkg.id, sh.topBarAgsl, intensity)
                }
            }
        }
    }

    return if (topBar != null || dock != null || card != null || button != null || typography != null ||
        cardAgsl != null || dockAgsl != null || topBarAgsl != null
    ) {
        ActiveModSkin(topBar, dock, card, button, typography, cardAgsl, dockAgsl, topBarAgsl)
    } else null
}

/**
 * Resolves the active HTML/Canvas backdrop layer from enabled mods (latest wins).
 */
internal fun resolveActiveModBackdropLayer(
    installedMods: List<InstalledReMeshMod>,
    hasWallpaper: Boolean,
    readModStorage: (modId: String, key: String) -> String?
): ActiveModHtmlLayer? {
    for (entry in installedMods.asReversed()) {
        if (!entry.enabled) continue
        val pkg = entry.pkg
        if (pkg.backdropHtml.isBlank()) continue
        if (ModPermission.THEME_OVERRIDE !in pkg.permissions && ModPermission.SHADER_EFFECT !in pkg.permissions) {
            continue
        }
        if (pkg.backdropOnlyWhenNoWallpaper && hasWallpaper) continue
        pkg.backdropKey?.let { key ->
            val raw = readModStorage(pkg.id, key)
            if (raw.equals("false", ignoreCase = true) || raw == "0") continue
        }
        return ActiveModHtmlLayer(pkg, pkg.backdropHtml)
    }
    return null
}

/**
 * Resolves the active touch-through HTML/Canvas screen overlay layer from enabled mods (latest wins).
 */
internal fun resolveActiveModOverlayLayer(
    installedMods: List<InstalledReMeshMod>
): ActiveModHtmlLayer? {
    for (entry in installedMods.asReversed()) {
        if (!entry.enabled) continue
        val pkg = entry.pkg
        if (pkg.overlayHtml.isBlank()) continue
        if (ModPermission.THEME_OVERRIDE !in pkg.permissions && ModPermission.SHADER_EFFECT !in pkg.permissions) {
            continue
        }
        return ActiveModHtmlLayer(pkg, pkg.overlayHtml)
    }
    return null
}

/**
 * Applies a per-component AGSL RuntimeShader (API 33+) safely.
 * Zero overhead when [shader] is null; malformed AGSL never crashes the app.
 */
@Composable
internal fun Modifier.applyComponentModAgsl(shader: ActiveComponentShader?): Modifier {
    if (shader == null || shader.agsl.isBlank() || shader.intensity <= 0.005f || Build.VERSION.SDK_INT < 33) {
        return this
    }
    val compiled = remember(shader.modId, shader.agsl) {
        runCatching { RuntimeShader(shader.agsl) }.getOrNull()
    } ?: return this
    val intensity = shader.intensity
    return this.graphicsLayer {
        if (size.width > 1f && size.height > 1f) {
            renderEffect = runCatching {
                runCatching { compiled.setFloatUniform("resolution", size.width, size.height) }
                runCatching { compiled.setFloatUniform("intensity", intensity) }
                RenderEffect.createRuntimeShaderEffect(compiled, "content").asComposeRenderEffect()
            }.getOrNull()
        }
    }
}

private class NonInteractiveModWebView(context: Context) : WebView(context) {
    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false
    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = false
    override fun onTouchEvent(event: MotionEvent?): Boolean = false
}

private class ModLayerJsBridge(
    private val appContext: Context,
    private val mod: ReMeshModPackage
) {
    @JavascriptInterface
    fun storageGet(key: String): String? {
        if (ModPermission.STORAGE !in mod.permissions) return null
        return ReMeshModStore.getStorageValue(appContext, mod.id, key)
    }
}

internal fun wrapModLayerHtml(
    rawHtml: String,
    mod: ReMeshModPackage,
    primary: Color,
    onPrimary: Color,
    surface: Color,
    onSurface: Color,
    isDark: Boolean,
    settingsJson: String,
    pointerEventsNone: Boolean
): String {
    val safeSettings = settingsJson.replace("</script>", "<\\/script>", ignoreCase = true)
    val peRule = if (pointerEventsNone) "pointer-events: none;" else ""
    val styleBlock = """
        <style data-remesh-sdk="4">
          :root {
            --remesh-primary: ${primary.toModCssHex()};
            --remesh-on-primary: ${onPrimary.toModCssHex()};
            --remesh-surface: ${surface.toModCssHex()};
            --remesh-on-surface: ${onSurface.toModCssHex()};
            --remesh-dark: ${if (isDark) 1 else 0};
            color-scheme: ${if (isDark) "dark" else "light"};
          }
          html, body {
            margin: 0;
            padding: 0;
            width: 100%;
            height: 100%;
            overflow: hidden;
            background: transparent;
            $peRule
          }
        </style>
    """.trimIndent()
    val bootstrapScript = """
        <script data-remesh-sdk="4">
        (function() {
          window.ReMeshSettings = $safeSettings;
          const bridge = window.__remeshLayerBridge;
          window.remesh = Object.freeze({
            mod: Object.freeze({
              id: ${JSONObject.quote(mod.id)},
              name: ${JSONObject.quote(mod.name)},
              version: ${JSONObject.quote(mod.version)}
            }),
            settings: window.ReMeshSettings,
            storage: Object.freeze({
              get: function(k) { return bridge ? bridge.storageGet(String(k)) : null; }
            })
          });
        })();
        </script>
    """.trimIndent()
    val trimmed = rawHtml.trim()
    val isFullDoc = trimmed.startsWith("<!doctype", ignoreCase = true) ||
        trimmed.contains("<html", ignoreCase = true)
    return if (isFullDoc) {
        val headCloseIdx = trimmed.indexOf("</head>", ignoreCase = true)
        if (headCloseIdx >= 0) {
            trimmed.substring(0, headCloseIdx) + styleBlock + bootstrapScript + trimmed.substring(headCloseIdx)
        } else {
            styleBlock + bootstrapScript + trimmed
        }
    } else {
        """
            <!DOCTYPE html>
            <html lang="ru">
            <head>
            <meta charset="utf-8" />
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
            $styleBlock
            $bootstrapScript
            </head>
            <body>
            $trimmed
            </body>
            </html>
        """.trimIndent()
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun ModNonInteractiveHtmlLayer(
    layer: ActiveModHtmlLayer,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.4f
    val storageRevision by ReMeshModStore.storageRevision.collectAsState()
    val mod = layer.mod
    val settingsJson = remember(mod.id, mod.settingsItems, mod.shader, mod.decor, mod.backdropKey, storageRevision) {
        buildModSettingsJson(context, mod)
    }
    val initialSettingsJson = remember(layer, colors.primary, colors.surface, colors.onSurface, isDark) {
        settingsJson
    }
    val documentHtml = remember(layer, colors.primary, colors.surface, colors.onSurface, isDark) {
        wrapModLayerHtml(
            rawHtml = layer.html,
            mod = mod,
            primary = colors.primary,
            onPrimary = colors.onPrimary,
            surface = colors.surfaceContainerLow,
            onSurface = colors.onSurface,
            isDark = isDark,
            settingsJson = initialSettingsJson,
            pointerEventsNone = true
        )
    }
    val allowNetwork = ModPermission.NETWORK in mod.permissions
    val lifecycleOwner = LocalLifecycleOwner.current

    androidx.compose.runtime.key(mod.id, mod.version, allowNetwork) {
        val webHolder = remember { ModWebViewHolder() }
        BindModWebViewLifecycle(webHolder, "__remeshLayerBridge")
        AndroidView(
            modifier = modifier.fillMaxSize(),
            factory = { ctx ->
                NonInteractiveModWebView(ctx).apply {
                    isClickable = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    isLongClickable = false
                    setOnTouchListener { _, _ -> false }
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    configureSandboxedModWebView(this, allowNetwork)
                    addJavascriptInterface(ModLayerJsBridge(ctx.applicationContext, mod), "__remeshLayerBridge")
                    webHolder.webView = this
                    webHolder.destroyed = false
                    syncModWebViewContent(webHolder, this, documentHtml, settingsJson)
                    if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        runCatching { onPause() }
                    }
                }
            },
            update = { webView ->
                syncModWebViewContent(webHolder, webView, documentHtml, settingsJson)
            },
            onRelease = { webView ->
                if (!webHolder.destroyed) {
                    webHolder.webView = webView
                    destroyModWebView(webHolder, "__remeshLayerBridge")
                }
            }
        )
    }
}

@Composable
internal fun ModHtmlBackdropLayer(
    layer: ActiveModHtmlLayer?,
    modifier: Modifier = Modifier
) {
    if (layer == null) return
    ModNonInteractiveHtmlLayer(layer = layer, modifier = modifier)
}

@Composable
internal fun ModHtmlOverlayLayer(
    layer: ActiveModHtmlLayer?,
    modifier: Modifier = Modifier
) {
    if (layer == null) return
    ModNonInteractiveHtmlLayer(layer = layer, modifier = modifier)
}

/**
 * Renders enabled mod HTML/JS cards targeting [slot]. Zero cost when no active mods match [slot].
 */
@Composable
internal fun ModSlotCards(
    slot: ModSlot,
    modifier: Modifier = Modifier
) {
    val mods by ReMeshModStore.mods.collectAsState()
    val slotMods = remember(mods, slot) {
        mods.filter {
            it.enabled &&
                it.pkg.targetsSlot(slot) &&
                (it.pkg.html.isNotEmpty() || it.pkg.script.isNotEmpty())
        }
    }
    if (slotMods.isEmpty()) return
    val host = LocalModSlotHost.current ?: return
    val snapshot = host.snapshot()
    var fullscreenMod by remember(slot) { mutableStateOf<ReMeshModPackage?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        slotMods.forEach { installed ->
            ReMeshModDashboardCard(
                mod = installed.pkg,
                diarySnapshot = snapshot,
                onNavigate = host.onNavigate,
                onOpenFullscreen = { fullscreenMod = installed.pkg }
            )
        }
    }

    fullscreenMod?.let { pkg ->
        ReMeshModFullscreenDialog(
            mod = pkg,
            diarySnapshot = snapshot,
            onNavigate = { tab ->
                fullscreenMod = null
                host.onNavigate(tab)
            },
            onDismiss = { fullscreenMod = null }
        )
    }
}
