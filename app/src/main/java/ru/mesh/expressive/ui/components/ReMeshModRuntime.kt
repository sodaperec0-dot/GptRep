package ru.mesh.expressive.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.view.MotionEvent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray
import org.json.JSONObject
import ru.mesh.expressive.data.local.ReMeshModStore
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.model.MAX_MOD_FILE_BYTES
import ru.mesh.expressive.data.model.ModParseResult
import ru.mesh.expressive.data.model.ModPermission
import ru.mesh.expressive.data.model.ReMeshModPackage
import ru.mesh.expressive.data.model.ReMeshModParser
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.viewmodel.MainTab
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale

/** Read-only, credential-free snapshot of diary state exposed to mods that declare diary.read. */
internal data class ModDiarySnapshot(
    val firstName: String,
    val className: String,
    val gpa: Double,
    val mealsBalanceRub: Double,
    val homeworkActiveCount: Int,
    val homeworkTotalCount: Int,
    val todayLessons: List<LessonScheduleItem>,
    val homeworkItems: List<HomeworkItem>
) {
    fun toJson(): String {
        val root = JSONObject()
        root.put("firstName", firstName)
        root.put("className", className)
        root.put("gpa", gpa)
        root.put("mealsBalanceRub", mealsBalanceRub)
        root.put("homeworkActiveCount", homeworkActiveCount)
        root.put("homeworkTotalCount", homeworkTotalCount)

        val lessonsArr = JSONArray()
        todayLessons.take(16).forEach { l ->
            lessonsArr.put(
                JSONObject()
                    .put("number", l.lessonNumber)
                    .put("subject", l.subject)
                    .put("startTime", l.startTime)
                    .put("endTime", l.endTime)
                    .put("room", l.room)
                    .put("mark", l.rawMark ?: l.mark?.toString() ?: "")
                    .put("canceled", l.isCanceled)
            )
        }
        root.put("todayLessons", lessonsArr)

        val hwArr = JSONArray()
        homeworkItems.take(30).forEach { hw ->
            hwArr.put(
                JSONObject()
                    .put("id", hw.id)
                    .put("subject", hw.subject)
                    .put("description", hw.description.take(240))
                    .put("dueDate", hw.dueDate)
                    .put("isDone", hw.isDone)
            )
        }
        root.put("homework", hwArr)
        return root.toString()
    }
}

internal fun resolveDisplayName(context: Context, uri: Uri): String? {
    if (uri.scheme == "content") {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')
}

internal fun readModFromUri(context: Context, uri: Uri): ModParseResult {
    val fileName = resolveDisplayName(context, uri)
    return try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > MAX_MOD_FILE_BYTES) {
                    return ModParseResult.Error("Файл модификации превышает лимит 2 МБ")
                }
                out.write(buf, 0, read)
            }
            ReMeshModParser.parse(out.toByteArray(), fileName)
        } ?: ModParseResult.Error("Не удалось открыть выбранный файл")
    } catch (e: Exception) {
        ModParseResult.Error("Ошибка чтения файла: ${e.message ?: "неизвестная ошибка"}")
    }
}

internal fun Color.toModCssHex(): String {
    val argb = toArgb()
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    return String.format(Locale.ROOT, "#%02X%02X%02X", r, g, b)
}

internal fun Color.toModCssRgba(alphaOverride: Float = alpha): String {
    val argb = toArgb()
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    return String.format(Locale.ROOT, "rgba(%d,%d,%d,%.3f)", r, g, b, alphaOverride.coerceIn(0f, 1f))
}

internal fun buildModSettingsJson(context: Context, mod: ReMeshModPackage): String {
    val obj = JSONObject()
    fun putTyped(key: String, raw: String?, typeHint: String? = null) {
        if (key.isBlank() || raw == null) return
        when {
            typeHint == "toggle" || raw.equals("true", true) || raw.equals("false", true) ->
                obj.put(key, raw.equals("true", true) || raw == "1")
            typeHint == "slider" ->
                raw.toDoubleOrNull()?.let { obj.put(key, it) } ?: obj.put(key, raw)
            else -> {
                val asNum = raw.toDoubleOrNull()
                if (asNum != null && raw.trim().matches(Regex("^-?\\d+(\\.\\d+)?$"))) obj.put(key, asNum)
                else obj.put(key, raw)
            }
        }
    }
    mod.settingsItems.forEach { item ->
        val raw = ReMeshModStore.getStorageValue(context, mod.id, item.key) ?: item.defaultValue
        putTyped(item.key, raw, item.type.key)
    }
    mod.shader?.intensityKey?.let { key ->
        if (!obj.has(key)) {
            val raw = ReMeshModStore.getStorageValue(context, mod.id, key) ?: mod.shader.defaultIntensity.toString()
            putTyped(key, raw, "slider")
        }
    }
    mod.decor?.intensityKey?.let { key ->
        if (!obj.has(key)) {
            val raw = ReMeshModStore.getStorageValue(context, mod.id, key) ?: mod.decor.defaultIntensity.toString()
            putTyped(key, raw, "slider")
        }
    }
    mod.decor?.enabledKey?.let { key ->
        if (!obj.has(key)) {
            val raw = ReMeshModStore.getStorageValue(context, mod.id, key) ?: "true"
            putTyped(key, raw, "toggle")
        }
    }
    mod.decor?.backdropKey?.let { key ->
        if (!obj.has(key)) {
            val raw = ReMeshModStore.getStorageValue(context, mod.id, key) ?: "true"
            putTyped(key, raw, "toggle")
        }
    }
    mod.backdropKey?.let { key ->
        if (!obj.has(key)) {
            val raw = ReMeshModStore.getStorageValue(context, mod.id, key) ?: "true"
            putTyped(key, raw, "toggle")
        }
    }
    return obj.toString().replace("</script>", "<\\/script>", ignoreCase = true)
}

internal fun buildModSettingsUpdateJs(settingsJson: String): String =
    "(function(){window.ReMeshSettings=$settingsJson;if(window.remesh&&typeof window.remesh==='object'){try{window.remesh.settings=window.ReMeshSettings;}catch(_){}}try{window.dispatchEvent(new CustomEvent('remesh:settings',{detail:window.ReMeshSettings}));}catch(_){}})();"

@SuppressLint("SetJavaScriptEnabled")
internal fun configureSandboxedModWebView(webView: WebView, allowNetwork: Boolean, holder: ModWebViewHolder) {
    webView.apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        overScrollMode = View.OVER_SCROLL_NEVER
        webChromeClient = WebChromeClient()
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            blockNetworkLoads = !allowNetwork
        }
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                if (holder.destroyed || view !== holder.webView) return
                holder.loading = false
                holder.pendingSettings?.let { view.evaluateJavascript(buildModSettingsUpdateJs(it), null) }
                holder.pendingSettings = null
                holder.syncVisibility(force = true)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                if (allowNetwork) return null
                val scheme = request?.url?.scheme?.lowercase(Locale.ROOT)
                if (scheme == "data" || scheme == "about") return null
                return WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    403,
                    "Blocked by ReMesh Mod Sandbox",
                    emptyMap(),
                    ByteArrayInputStream(ByteArray(0))
                )
            }
        }
    }
}

internal class ModWebViewHolder {
    var webView: WebView? = null
    var destroyed: Boolean = false
    var lastDocHash: Int = 0
    var lastDocLength: Int = 0
    var lastPushedSettingsJson: String? = null
    var pendingSettings: String? = null
    var loading = false
    var playing by mutableStateOf(false)
    var enabled = false
    var resumed = false
    private var lastVisible: Boolean? = null

    fun syncVisibility(force: Boolean = false) {
        val view = webView ?: return
        val visible = resumed && enabled
        if (destroyed || (!force && visible == lastVisible)) return
        if (visible && lastVisible != true) view.onResume()
        if (!loading) {
            view.evaluateJavascript(
                "window.__remeshVisible=$visible;" +
                    "window.dispatchEvent(new CustomEvent('remesh:visibility',{detail:{visible:$visible}}));",
                null
            )
        }
        if (!visible && lastVisible != false) view.onPause()
        lastVisible = visible
    }
}

internal fun destroyModWebViewInstance(webView: WebView, jsInterfaceName: String) {
    runCatching { webView.removeJavascriptInterface(jsInterfaceName) }
    runCatching { webView.onPause() }
    runCatching { webView.stopLoading() }
    runCatching { webView.loadUrl("about:blank") }
    runCatching { webView.clearHistory() }
    runCatching { webView.removeAllViews() }
    runCatching { (webView.parent as? ViewGroup)?.removeView(webView) }
    runCatching { webView.destroy() }
}

internal fun destroyModWebView(holder: ModWebViewHolder, jsInterfaceName: String) {
    if (holder.destroyed) return
    holder.destroyed = true
    val wv = holder.webView
    holder.webView = null
    holder.lastPushedSettingsJson = null
    holder.lastDocHash = 0
    holder.lastDocLength = 0
    if (wv != null) {
        destroyModWebViewInstance(wv, jsInterfaceName)
    }
}

internal fun syncModWebViewContent(
    holder: ModWebViewHolder,
    webView: WebView,
    documentHtml: String,
    settingsJson: String
) {
    if (holder.destroyed) return
    val newHash = documentHtml.hashCode()
    val newLen = documentHtml.length
    if (holder.lastPushedSettingsJson == null || holder.lastDocHash != newHash || holder.lastDocLength != newLen) {
        holder.lastDocHash = newHash
        holder.lastDocLength = newLen
        holder.lastPushedSettingsJson = settingsJson
        holder.loading = true
        holder.pendingSettings = null
        webView.loadDataWithBaseURL("https://mod.remesh.local/", documentHtml, "text/html", "utf-8", null)
    } else if (holder.lastPushedSettingsJson != settingsJson) {
        holder.lastPushedSettingsJson = settingsJson
        if (holder.loading) holder.pendingSettings = settingsJson
        else webView.evaluateJavascript(buildModSettingsUpdateJs(settingsJson), null)
    }
}

@Composable
internal fun BindModWebViewLifecycle(
    holder: ModWebViewHolder,
    jsInterfaceName: String,
    active: Boolean,
    focused: Boolean = LocalWindowInfo.current.isWindowFocused
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    SideEffect {
        holder.enabled = active && focused
        holder.syncVisibility()
    }
    DisposableEffect(lifecycle, holder) {
        val observer = LifecycleEventObserver { _, _ ->
            holder.resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            holder.syncVisibility()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            holder.resumed = false
            holder.syncVisibility()
        }
    }
    DisposableEffect(holder) {
        onDispose {
            destroyModWebView(holder, jsInterfaceName)
        }
    }
}

internal fun buildModDocumentHtml(
    mod: ReMeshModPackage,
    primary: Color,
    onPrimary: Color,
    surface: Color,
    surfaceHigh: Color,
    onSurface: Color,
    onSurfaceVariant: Color,
    isDark: Boolean,
    settingsJson: String = "{}"
): String {
    val safeScript = mod.script.replace("</script>", "<\\/script>", ignoreCase = true)
    val safeSettings = settingsJson.replace("</script>", "<\\/script>", ignoreCase = true)
    return """
        <!DOCTYPE html>
        <html lang="ru">
        <head>
        <meta charset="utf-8" />
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
        <style>
          :root {
            --remesh-primary: ${primary.toModCssHex()};
            --remesh-on-primary: ${onPrimary.toModCssHex()};
            --remesh-primary-soft: ${primary.toModCssRgba(if (isDark) 0.22f else 0.14f)};
            --remesh-surface: ${surface.toModCssHex()};
            --remesh-surface-high: ${surfaceHigh.toModCssHex()};
            --remesh-on-surface: ${onSurface.toModCssHex()};
            --remesh-on-surface-muted: ${onSurfaceVariant.toModCssHex()};
            --remesh-track: ${onSurface.toModCssRgba(0.14f)};
            --remesh-dark: ${if (isDark) 1 else 0};
            color-scheme: ${if (isDark) "dark" else "light"};
          }
          * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
          html, body {
            margin: 0;
            padding: 0;
            width: 100%;
            height: 100%;
            background: transparent;
            color: var(--remesh-on-surface);
            font-family: system-ui, -apple-system, BlinkMacSystemFont, sans-serif;
            overflow-x: hidden;
          }
          ${mod.css}
        </style>
        </head>
        <body>
        ${mod.html}
        <script>
        (function() {
          window.ReMeshSettings = $safeSettings;
          const bridge = window.__remeshBridge;
          window.remesh = Object.freeze({
            mod: Object.freeze({
              id: ${JSONObject.quote(mod.id)},
              name: ${JSONObject.quote(mod.name)},
              version: ${JSONObject.quote(mod.version)}
            }),
            settings: window.ReMeshSettings,
            diary: Object.freeze({
              getSnapshot: function() {
                try { return JSON.parse((bridge && bridge.getDiarySnapshot()) || '{}'); }
                catch (e) { return {}; }
              }
            }),
            storage: Object.freeze({
              get: function(k) { return bridge ? bridge.storageGet(String(k)) : null; },
              set: function(k, v) { if (bridge) bridge.storageSet(String(k), String(v)); },
              remove: function(k) { if (bridge) bridge.storageRemove(String(k)); }
            }),
            ui: Object.freeze({
              toast: function(msg) { if (bridge) bridge.toast(String(msg)); },
              openTab: function(tab) { if (bridge) bridge.openTab(String(tab)); },
              setPlaying: function(value) { if (bridge) bridge.setPlaying(!!value); },
              setHeight: function(dp) { if (bridge) bridge.setHeight(Math.round(Number(dp) || 220)); }
            })
          });
          window.onerror = function(msg) {
            if (bridge) bridge.reportError(String(msg || 'JS error'));
            return true;
          };
          try {
            $safeScript
          } catch (err) {
            if (bridge) bridge.reportError(String(err && err.message ? err.message : err));
          }
        })();
        </script>
        </body>
        </html>
    """.trimIndent()
}

private class ModJsBridge(
    private val appContext: Context,
    private val mod: ReMeshModPackage,
    private val snapshotProvider: () -> String,
    private val onNavigate: (MainTab) -> Unit,
    private val onHeightChanged: (Int) -> Unit,
    private val onPlaying: (Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun getDiarySnapshot(): String {
        if (ModPermission.DIARY_READ !in mod.permissions) return "{}"
        return snapshotProvider()
    }

    @JavascriptInterface
    fun storageGet(key: String): String? {
        if (ModPermission.STORAGE !in mod.permissions) return null
        return ReMeshModStore.getStorageValue(appContext, mod.id, key)
    }

    @JavascriptInterface
    fun storageSet(key: String, value: String) {
        if (ModPermission.STORAGE !in mod.permissions) return
        ReMeshModStore.setStorageValue(appContext, mod.id, key, value)
    }

    @JavascriptInterface
    fun storageRemove(key: String) {
        if (ModPermission.STORAGE !in mod.permissions) return
        ReMeshModStore.removeStorageValue(appContext, mod.id, key)
    }

    @JavascriptInterface
    fun toast(message: String) {
        val text = message.trim().take(160)
        if (text.isEmpty()) return
        mainHandler.post {
            Toast.makeText(appContext, text, Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun openTab(tabName: String) {
        val target = MainTab.entries.firstOrNull {
            it != MainTab.AUTH && it.name.equals(tabName.trim(), ignoreCase = true)
        } ?: return
        mainHandler.post { onNavigate(target) }
    }

    @JavascriptInterface
    fun setPlaying(value: Boolean) {
        mainHandler.post { onPlaying(value) }
    }

    @JavascriptInterface
    fun setHeight(heightDp: Int) {
        val clamped = heightDp.coerceIn(100, 560)
        mainHandler.post { onHeightChanged(clamped) }
    }

    @JavascriptInterface
    fun reportError(message: String) {
        mainHandler.post { onError(message.take(240)) }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
internal fun ReMeshModWebSandbox(
    mod: ReMeshModPackage,
    diarySnapshot: ModDiarySnapshot,
    onNavigate: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
    fullscreen: Boolean = false,
    expanded: Boolean = false,
    onCollapse: () -> Unit = {},
    onHeightChanged: (Int) -> Unit = {}
) {
    val policy = LocalModRenderPolicy.current
    if (!fullscreen && !expanded && (policy?.fullscreen == true || !LocalModPageActive.current)) {
        Spacer(modifier)
        return
    }
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.4f
    val latestSnapshotJson by rememberUpdatedState(remember(diarySnapshot) { diarySnapshot.toJson() })
    val latestNavigate by rememberUpdatedState(onNavigate)
    val latestHeight by rememberUpdatedState(onHeightChanged)
    var runtimeError by remember(mod.id, mod.version) { mutableStateOf<String?>(null) }

    val storageRevision by ReMeshModStore.storageRevision.collectAsState()
    val settingsJson = remember(mod.id, mod.settingsItems, mod.shader, mod.decor, mod.backdropKey, storageRevision) {
        buildModSettingsJson(context, mod)
    }
    val initialSettingsJson = remember(mod, colors.primary, colors.surface, colors.onSurface, isDark) {
        settingsJson
    }

    val documentHtml = remember(mod, colors.primary, colors.surface, colors.onSurface, isDark) {
        buildModDocumentHtml(
            mod = mod,
            primary = colors.primary,
            onPrimary = colors.onPrimary,
            surface = colors.surfaceContainerLow,
            surfaceHigh = colors.surfaceContainerHigh,
            onSurface = colors.onSurface,
            onSurfaceVariant = colors.onSurfaceVariant,
            isDark = isDark,
            settingsJson = initialSettingsJson
        )
    }
    val allowNetwork = ModPermission.NETWORK in mod.permissions

    Column(modifier = modifier) {
        key(mod.id, mod.version, allowNetwork) {
            val webHolder = remember { ModWebViewHolder() }
            var inViewport by remember { mutableStateOf(false) }
            val active = expanded || (inViewport && (fullscreen || policy?.covered != true))
            val inlineHost = remember(context) { FrameLayout(context) }
            var dialogFocused by remember(expanded) { mutableStateOf(false) }
            BindModWebViewLifecycle(
                webHolder, "__remeshBridge", active,
                if (expanded) dialogFocused else LocalWindowInfo.current.isWindowFocused
            )
            val playing = webHolder.playing && active
            SideEffect { policy?.setPlaying(webHolder, playing) }
            DisposableEffect(webHolder, policy) {
                onDispose { policy?.release(webHolder) }
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = true)
                    .onGloballyPositioned { inViewport = !it.boundsInWindow().isEmpty },
                factory = { ctx ->
                    val browser = WebView(ctx).apply {
                        configureSandboxedModWebView(this, allowNetwork, webHolder)
                        setOnTouchListener { view, event ->
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN -> {
                                    policy?.touch(webHolder, true)
                                    if (webHolder.playing) view.parent?.requestDisallowInterceptTouchEvent(true)
                                }
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                    policy?.touch(webHolder, false)
                                    view.parent?.requestDisallowInterceptTouchEvent(false)
                                }
                            }
                            false
                        }
                        addJavascriptInterface(
                            ModJsBridge(
                                appContext = ctx.applicationContext,
                                mod = mod,
                                snapshotProvider = { latestSnapshotJson },
                                onNavigate = { latestNavigate(it) },
                                onHeightChanged = { latestHeight(it) },
                                onPlaying = { if (!webHolder.destroyed) webHolder.playing = it },
                                onError = { runtimeError = it }
                            ),
                            "__remeshBridge"
                        )
                        webHolder.webView = this
                        webHolder.destroyed = false
                        syncModWebViewContent(webHolder, this, documentHtml, settingsJson)
                    }
                    inlineHost.apply { addView(browser) }
                },
                update = {
                    webHolder.webView?.let { syncModWebViewContent(webHolder, it, documentHtml, settingsJson) }
                },
                onRelease = { destroyModWebView(webHolder, "__remeshBridge") }
            )
            if (expanded) {
                // Move the live page between windows so a round and its JS state survive expansion.
                ModDialogFrame(mod, onCollapse) { viewport ->
                    val focused = LocalWindowInfo.current.isWindowFocused
                    SideEffect { dialogFocused = focused }
                    AndroidView(
                        modifier = viewport,
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                webHolder.webView?.let { browser ->
                                    inlineHost.removeView(browser)
                                    addView(browser)
                                }
                            }
                        },
                        onRelease = { host ->
                            webHolder.webView?.let { browser ->
                                if (browser.parent === host) {
                                    host.removeView(browser)
                                    inlineHost.addView(browser)
                                }
                            }
                        }
                    )
                }
            }
        }
        runtimeError?.let { err ->
            Text(
                text = "Ошибка скрипта мода: $err",
                style = MaterialTheme.typography.labelSmall,
                color = colors.error,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

@Composable
internal fun ReMeshModDashboardCard(
    mod: ReMeshModPackage,
    diarySnapshot: ModDiarySnapshot,
    onNavigate: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val policy = LocalModRenderPolicy.current ?: remember { ModRenderPolicy() }
    val token = remember(mod.id, mod.version) { Any() }
    val expanded = policy.expandedCard === token
    val collapse: () -> Unit = { if (policy.expandedCard === token) policy.expandedCard = null }
    DisposableEffect(policy, token) { onDispose { collapse() } }
    var heightDp by remember(mod.id, mod.cardHeightDp) { mutableIntStateOf(mod.cardHeightDp) }
    MeshCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        ReMeshIcons.Widgets,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = mod.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { policy.expandedCard = token }, modifier = Modifier.size(48.dp)) {
                    Icon(ReMeshIcons.OpenInFull, contentDescription = "На весь экран", modifier = Modifier.size(20.dp))
                }
            }
            ReMeshModWebSandbox(
                mod = mod,
                diarySnapshot = diarySnapshot,
                onNavigate = { tab ->
                    collapse()
                    onNavigate(tab)
                },
                expanded = expanded,
                onCollapse = collapse,
                modifier = Modifier.fillMaxWidth().height(heightDp.dp),
                onHeightChanged = { if (!expanded) heightDp = it }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReMeshModFullscreenDialog(
    mod: ReMeshModPackage,
    diarySnapshot: ModDiarySnapshot,
    onNavigate: (MainTab) -> Unit,
    onDismiss: () -> Unit
) {
    val policy = LocalModRenderPolicy.current
    DisposableEffect(policy) {
        policy?.enterFullscreen()
        onDispose { policy?.exitFullscreen() }
    }
    ModDialogFrame(mod, onDismiss) { viewport ->
        ReMeshModWebSandbox(
            mod = mod,
            diarySnapshot = diarySnapshot,
            onNavigate = { tab ->
                onDismiss()
                onNavigate(tab)
            },
            fullscreen = true,
            modifier = viewport
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModDialogFrame(
    mod: ReMeshModPackage,
    onDismiss: () -> Unit,
    content: @Composable (Modifier) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().reMeshDialogEntrance(mod.id),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                TopAppBar(
                    title = {
                        Column {
                            Text(mod.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "v${mod.version} · ${mod.author}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(ReMeshIcons.ArrowBack, contentDescription = "Закрыть")
                        }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0)
                )
                content(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
    }
}

@Composable
internal fun ReMeshModInstallDialog(
    mod: ReMeshModPackage,
    alreadyInstalled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var showSource by remember(mod.id) { mutableStateOf(false) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 440.dp)
                .reMeshDialogEntrance(mod.id),
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surfaceContainerHigh,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer
                    ) {
                        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                            Icon(ReMeshIcons.Widgets, contentDescription = null)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (alreadyInstalled) "Обновить модификацию?" else "Установить модификацию?",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${mod.name} · v${mod.version}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Автор: ${mod.author} · ${mod.placement.title}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                if (mod.description.isNotBlank()) {
                    Text(
                        text = mod.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface
                    )
                }

                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = colors.surfaceContainer,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Запрашиваемые разрешения",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (mod.permissions.isEmpty()) {
                            Text(
                                text = "Без специальных разрешений (полная изоляция)",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        } else {
                            mod.permissions.forEach { perm ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = if (perm.sensitive) "⚠ ${perm.title}" else "• ${perm.title}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (perm.sensitive) colors.error else colors.onSurface
                                    )
                                    Text(
                                        text = perm.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                MeshTextButton(onClick = { showSource = !showSource }) {
                    Text(if (showSource) "Скрыть исходный код" else "Проверить исходный код")
                }

                if (showSource) {
                    val preview = remember(mod) {
                        buildString {
                            if (mod.script.isNotBlank()) append("// script.js\n").append(mod.script.take(2500)).append("\n\n")
                            if (mod.html.isNotBlank()) append("<!-- ui.html -->\n").append(mod.html.take(1500)).append("\n\n")
                            if (mod.backdropHtml.isNotBlank()) append("<!-- backdrop.html -->\n").append(mod.backdropHtml.take(1500)).append("\n\n")
                            if (mod.overlayHtml.isNotBlank()) append("<!-- overlay.html -->\n").append(mod.overlayHtml.take(1500)).append("\n\n")
                            mod.shader?.let { s ->
                                if (s.cardAgsl.isNotBlank()) append("// card.agsl\n").append(s.cardAgsl.take(800)).append("\n\n")
                                if (s.dockAgsl.isNotBlank()) append("// dock.agsl\n").append(s.dockAgsl.take(800)).append("\n\n")
                                if (s.topBarAgsl.isNotBlank()) append("// topbar.agsl\n").append(s.topBarAgsl.take(800)).append("\n\n")
                            }
                            if (mod.skin != null) append("// skin: ").append(mod.skin).append("\n")
                        }.trim().ifBlank { "// Только параметры темы" }
                    }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = colors.surfaceContainerLowest
                    ) {
                        Text(
                            text = preview,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                ) {
                    MeshTextButton(onClick = onDismiss) { Text("Отмена") }
                    MeshButton(onClick = onConfirm) {
                        Text(if (alreadyInstalled) "Обновить" else "Установить")
                    }
                }
            }
        }
    }
}
