package ru.mesh.expressive.ui.components

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.*
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshButton as Button
import ru.mesh.expressive.ui.components.MeshOutlinedButton as OutlinedButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray
import org.json.JSONObject
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestExecutionWebViewDialog(viewModel: MeshMainViewModel) {
    val activeUrl by viewModel.activeTestExecutionUrl.collectAsState()
    val activeTitle by viewModel.activeTestExecutionTitle.collectAsState()
    val profile by viewModel.studentProfile.collectAsState()
    val context = LocalContext.current

    if (activeUrl != null) {
        val targetUrl = activeUrl!!
        var progress by remember { mutableIntStateOf(0) }
        var isPageLoading by remember { mutableStateOf(true) }
        var webViewRef by remember { mutableStateOf<WebView?>(null) }
        var loadErrorText by remember(targetUrl) { mutableStateOf<String?>(null) }

        Dialog(
            onDismissRequest = { viewModel.closeTestExecution() },
            properties = DialogProperties(
                usePlatformDefaultWidth = false
            )
        ) {
            androidx.activity.compose.BackHandler {
                viewModel.closeTestExecution()
            }
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = activeTitle ?: "Выполнение задания",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        navigationIcon = {
                            ExpressiveIconButton(tooltipText = "Закрыть", onClick = { viewModel.closeTestExecution() }) {
                                Icon(Icons.Default.Close, contentDescription = "Закрыть")
                            }
                        },
                        actions = {
                            ExpressiveIconButton(tooltipText = "Копировать задания в JSON для ИИ", onClick = {
                                val wv = webViewRef ?: return@ExpressiveIconButton
                                val js = """
                                    (function() {
                                        function stripHtml(raw) {
                                            if (raw === null || raw === undefined) return '';
                                            var str = String(raw);
                                            if (!str) return '';
                                            var div = document.createElement('div');
                                            div.innerHTML = str;
                                            var imgs = div.querySelectorAll('img');
                                            for (var i = 0; i < imgs.length; i++) {
                                                var alt = imgs[i].getAttribute('alt') || imgs[i].getAttribute('data-tex') || imgs[i].getAttribute('data-latex') || '';
                                                if (alt) {
                                                    imgs[i].replaceWith(document.createTextNode(' ' + alt + ' '));
                                                }
                                            }
                                            var text = (div.innerText || div.textContent || '').replace(/\s+/g, ' ').trim();
                                            return text;
                                        }

                                        function extractQuestionText(task) {
                                            var parts = [];
                                            if (Array.isArray(task.question_elements)) {
                                                for (var i = 0; i < task.question_elements.length; i++) {
                                                    var el = task.question_elements[i];
                                                    if (!el) continue;
                                                    var candidate = el.text || el.html || el.content || el.value || '';
                                                    var cleaned = stripHtml(candidate);
                                                    if (cleaned) parts.push(cleaned);
                                                    var formula = el.tex || el.latex || el.formula || el.alt || '';
                                                    if (formula) {
                                                        var cleanedFormula = stripHtml(formula);
                                                        if (cleanedFormula && parts.indexOf(cleanedFormula) === -1) {
                                                            parts.push(cleanedFormula);
                                                        }
                                                    }
                                                }
                                            }
                                            if (parts.length === 0) {
                                                var fallbackText = stripHtml(task.text || task.question || task.description || '');
                                                if (fallbackText) parts.push(fallbackText);
                                            }
                                            return parts.join('\n').trim();
                                        }

                                        function extractOptions(answer) {
                                            if (!answer || typeof answer !== 'object') return null;
                                            var rawOpts = answer.options || answer.variants || answer.answers || answer.items;
                                            if (!Array.isArray(rawOpts) || rawOpts.length === 0) return null;
                                            var result = [];
                                            for (var i = 0; i < rawOpts.length; i++) {
                                                var opt = rawOpts[i];
                                                if (opt === null || opt === undefined) continue;
                                                if (typeof opt === 'string' || typeof opt === 'number') {
                                                    var txt = stripHtml(opt);
                                                    if (txt) result.push(txt);
                                                } else if (typeof opt === 'object') {
                                                    var optText = stripHtml(opt.text || opt.label || opt.title || opt.value || opt.content || opt.name || '');
                                                    if (opt.id !== undefined && opt.id !== null) {
                                                        result.push({ id: opt.id, text: optText });
                                                    } else if (optText) {
                                                        result.push(optText);
                                                    }
                                                }
                                            }
                                            return result.length > 0 ? result : null;
                                        }

                                        function findReduxStore() {
                                            var root = document.getElementById('app') || document.getElementById('root');
                                            if (!root) return null;
                                            var keys = Object.keys(root);
                                            var startFiber = null;
                                            for (var i = 0; i < keys.length; i++) {
                                                if (keys[i].indexOf('__reactContainer$') === 0 || keys[i].indexOf('__reactFiber$') === 0 || keys[i].indexOf('__reactInternalInstance$') === 0) {
                                                    startFiber = root[keys[i]];
                                                    break;
                                                }
                                            }
                                            if (!startFiber) return null;
                                            if (startFiber.current && !startFiber.child) {
                                                startFiber = startFiber.current;
                                            }
                                            var queue = [startFiber];
                                            var visited = 0;
                                            while (queue.length > 0 && visited < 5000) {
                                                var node = queue.shift();
                                                visited++;
                                                if (!node) continue;
                                                var mp = node.memoizedProps;
                                                if (mp) {
                                                    if (mp.store && typeof mp.store.getState === 'function') return mp.store;
                                                    if (mp.value && mp.value.store && typeof mp.value.store.getState === 'function') return mp.value.store;
                                                }
                                                var sn = node.stateNode;
                                                if (sn && sn.store && typeof sn.store.getState === 'function') return sn.store;
                                                if (node.child) queue.push(node.child);
                                                if (node.sibling) queue.push(node.sibling);
                                            }
                                            return null;
                                        }

                                        var tasks = [];
                                        var source = 'none';
                                        var store = findReduxStore();
                                        if (store) {
                                            try {
                                                var state = store.getState();
                                                var groups = state && state.PLAYER && state.PLAYER.challengeCurrentAttempt && state.PLAYER.challengeCurrentAttempt.groups;
                                                if (Array.isArray(groups) && groups.length > 0) {
                                                    var allTasks = [];
                                                    for (var gIdx = 0; gIdx < groups.length; gIdx++) {
                                                        var g = groups[gIdx];
                                                        if (g && Array.isArray(g.tasks)) {
                                                            for (var tIdx = 0; tIdx < g.tasks.length; tIdx++) {
                                                                allTasks.push(g.tasks[tIdx]);
                                                            }
                                                        }
                                                    }
                                                    if (allTasks.length > 0) {
                                                        source = 'redux';
                                                        for (var idx = 0; idx < allTasks.length; idx++) {
                                                            var t = allTasks[idx];
                                                            if (!t) continue;
                                                            var num = (t.taskNum !== undefined && t.taskNum !== null && String(t.taskNum).length > 0) ? t.taskNum : (idx + 1);
                                                            var item = {
                                                                number: num,
                                                                id: t.id !== undefined ? t.id : null,
                                                                answerType: (t.answer && t.answer.type) ? t.answer.type : (t.answerType || ''),
                                                                text: extractQuestionText(t)
                                                            };
                                                            var opts = extractOptions(t.answer);
                                                            if (opts) item.options = opts;
                                                            if (t.user_answer !== undefined && t.user_answer !== null) {
                                                                item.user_answer = t.user_answer;
                                                            }
                                                            tasks.push(item);
                                                        }
                                                    }
                                                }
                                            } catch (e) {}
                                        }

                                        if (tasks.length === 0) {
                                            var selectors = [
                                                '[data-testid*="question"]',
                                                '[class*="question"]',
                                                '[class*="Question"]',
                                                '[class*="task-item"]',
                                                '[class*="TaskItem"]'
                                            ];
                                            var nodes = [];
                                            for (var i = 0; i < selectors.length; i++) {
                                                var found = document.querySelectorAll(selectors[i]);
                                                if (found && found.length > 0) {
                                                    nodes = Array.from(found);
                                                    break;
                                                }
                                            }
                                            if (nodes.length > 0) {
                                                source = 'dom';
                                                nodes.forEach(function(el, idx) {
                                                    var text = (el.innerText || el.textContent || '').trim();
                                                    if (text.length > 0) {
                                                        tasks.push({ number: idx + 1, text: text });
                                                    }
                                                });
                                            }
                                        }

                                        return JSON.stringify({
                                            title: document.title || '',
                                            url: window.location.href || '',
                                            source: source,
                                            tasks: tasks,
                                            rawText: tasks.length === 0 ? ((document.body && document.body.innerText) ? document.body.innerText.trim() : '') : ''
                                        });
                                    })();
                                """.trimIndent()
                                wv.evaluateJavascript(js) { rawResult ->
                                    val currentTitle = wv.title.orEmpty()
                                    val currentUrl = wv.url.orEmpty()
                                    val parsedObj = try {
                                        val unquoted = org.json.JSONTokener(rawResult ?: "").nextValue()?.toString()
                                        if (!unquoted.isNullOrBlank() && unquoted != "null") {
                                            JSONObject(unquoted)
                                        } else {
                                            null
                                        }
                                    } catch (_: Exception) {
                                        null
                                    }
                                    if (parsedObj == null) {
                                        Toast.makeText(context, "Не удалось извлечь задания со страницы", Toast.LENGTH_SHORT).show()
                                        return@evaluateJavascript
                                    }
                                    val tasksArr = parsedObj.optJSONArray("tasks")
                                    val rawText = parsedObj.optString("rawText", "")
                                    if ((tasksArr == null || tasksArr.length() == 0) && rawText.isBlank()) {
                                        Toast.makeText(context, "На текущей странице задания не найдены", Toast.LENGTH_SHORT).show()
                                        return@evaluateJavascript
                                    }
                                    if (parsedObj.optString("title").isBlank() && currentTitle.isNotBlank()) {
                                        parsedObj.put("title", currentTitle)
                                    }
                                    if (parsedObj.optString("url").isBlank() && currentUrl.isNotBlank()) {
                                        parsedObj.put("url", currentUrl)
                                    }
                                    val jsonText = parsedObj.toString(2)
                                    val prompt = "\n\nРеши все задания из JSON выше. Укажи номер каждого задания и правильный ответ строго в формате:\n1) a"
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("ЦДЗ JSON", jsonText + prompt))
                                    Toast.makeText(context, "Задания в JSON и промпт скопированы", Toast.LENGTH_SHORT).show()
                                }
                            }) {
                                AiCopyTasksIcon()
                            }
                            ExpressiveIconButton(tooltipText = "Обновить", onClick = { webViewRef?.reload() }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                            }
                            ExpressiveIconButton(tooltipText = "В браузере", onClick = {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                                    context.startActivity(intent)
                                } catch (_: Exception) {}
                            }) {
                                Icon(Icons.Default.OpenInBrowser, contentDescription = "В браузере")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                }
            ) { paddingValues ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                webViewRef = this
                                layoutParams = android.view.ViewGroup.LayoutParams(
                                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                                )

                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    loadWithOverviewMode = true
                                    useWideViewPort = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    setSupportMultipleWindows(true)
                                    javaScriptCanOpenWindowsAutomatically = true
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    userAgentString = settings.userAgentString
                                        .replace("; wv", "")
                                        .replace("wv)", ")")
                                }

                                // Setup cookies strictly matching official LessonMaterial WebView
                                val cookieManager = CookieManager.getInstance()
                                cookieManager.setAcceptCookie(true)
                                cookieManager.setAcceptThirdPartyCookies(this, true)

                                val token = viewModel.sessionManager.authToken?.replace("Bearer ", "")?.trim() ?: ""
                                val contingentGuid = profile.contingentGuid.trim()

                                val activeRegion = viewModel.sessionManager.getActiveRegion()
                                val cookieOps = mutableListOf<Pair<String, String>>()
                                if (token.isNotBlank()) {
                                    val rolePair = if (activeRegion.isCollege) "2:32" else "2:1"
                                    val cookieTargets = listOf(
                                        activeRegion.apiSchoolUrl,
                                        activeRegion.apiBaseUrl,
                                        "https://school.mos.ru",
                                        "https://uchebnik.mos.ru"
                                    ).distinct()
                                    val cookieList = buildList {
                                        add("aupd_token=$token")
                                        add("aupd_current_role=$rolePair")
                                        if (contingentGuid.isNotBlank()) {
                                            add("student_person_id=$contingentGuid")
                                        }
                                    }
                                    cookieTargets.forEach { targetUrlStr ->
                                        val targetHost = Uri.parse(targetUrlStr).host.orEmpty().lowercase()
                                        val cookieDomain = listOf(
                                            "mos.ru",
                                            "mosreg.ru",
                                            "tatar.ru",
                                            "admoblkaluga.ru",
                                            "05edu.ru",
                                            "72to.ru",
                                            "yanao.ru",
                                            "edu35.ru",
                                            "mso51.ru",
                                            "tvobr.ru",
                                            "edurb.ru"
                                        ).firstOrNull { root ->
                                            targetHost == root || targetHost.endsWith(".$root")
                                        }?.let { ".$it" }
                                        val domainAttr = if (cookieDomain != null) "Domain=$cookieDomain; " else ""
                                        // Очищаем auth_token и token (и с Domain, и host-only), чтобы test_player.js не уводил на /catalogue?waitingForLogin
                                        cookieOps.add(targetUrlStr to "auth_token=; Path=/; Max-Age=0")
                                        cookieOps.add(targetUrlStr to "token=; Path=/; Max-Age=0")
                                        if (domainAttr.isNotEmpty()) {
                                            cookieOps.add(targetUrlStr to "auth_token=; ${domainAttr}Path=/; Max-Age=0")
                                            cookieOps.add(targetUrlStr to "token=; ${domainAttr}Path=/; Max-Age=0")
                                        }
                                        cookieList.forEach { cookie ->
                                            cookieOps.add(targetUrlStr to "$cookie; ${domainAttr}Path=/; Secure")
                                        }
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                        val reqUri = request?.url ?: return false
                                        val scheme = reqUri.scheme.orEmpty().lowercase()
                                        if (scheme != "http" && scheme != "https") {
                                            return try {
                                                val intent = Intent(Intent.ACTION_VIEW, reqUri).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                                ctx.startActivity(intent)
                                                true
                                            } catch (_: Exception) {
                                                true
                                            }
                                        }
                                        return false
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        isPageLoading = true
                                        loadErrorText = null
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isPageLoading = false
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: WebResourceResponse?
                                    ) {
                                        val status = errorResponse?.statusCode ?: 0
                                        if (status >= 400) {
                                            ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                                                "CDZ_WEBVIEW",
                                                "HTTP $status on ${request?.url?.host.orEmpty()}${request?.url?.encodedPath.orEmpty()}"
                                            )
                                            if (request?.isForMainFrame == true) {
                                                isPageLoading = false
                                                loadErrorText = "Сервер МЭШ вернул HTTP $status для ${request.url.host ?: "страницы"}"
                                            }
                                        }
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            isPageLoading = false
                                            val desc = error?.description?.toString().orEmpty()
                                            loadErrorText = when {
                                                desc.contains("ERR_ACCESS_DENIED", ignoreCase = true) ||
                                                    desc.contains("ERR_TIMED_OUT", ignoreCase = true) ||
                                                    desc.contains("ERR_CONNECTION", ignoreCase = true) ->
                                                    "Нет доступа к ${request.url.host ?: "серверу МЭШ"} ($desc). Если включён VPN или блокировщик сети, добавьте приложение в исключения и повторите попытку."
                                                desc.isNotBlank() ->
                                                    "Не удалось открыть страницу: $desc"
                                                else ->
                                                    "Не удалось открыть страницу (код ${error?.errorCode ?: -1})"
                                            }
                                        }
                                    }
                                }

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        progress = newProgress
                                        if (newProgress >= 100) isPageLoading = false
                                    }

                                    override fun onCreateWindow(
                                        view: WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: android.os.Message?
                                    ): Boolean {
                                        val mainView = view ?: return false
                                        val hitExtra = mainView.hitTestResult.extra
                                        if (!hitExtra.isNullOrBlank() &&
                                            (hitExtra.startsWith("http://") || hitExtra.startsWith("https://"))
                                        ) {
                                            mainView.loadUrl(hitExtra)
                                            return false
                                        }
                                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                        val tempWebView = WebView(mainView.context)
                                        var handled = false
                                        val forwardToMain: (String?) -> Unit = { newUrl ->
                                            if (!handled && !newUrl.isNullOrBlank() && newUrl != "about:blank") {
                                                handled = true
                                                mainView.post { mainView.loadUrl(newUrl) }
                                                tempWebView.post { tempWebView.destroy() }
                                            }
                                        }
                                        tempWebView.webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                wv: WebView?,
                                                request: WebResourceRequest?
                                            ): Boolean {
                                                val reqUrl = request?.url?.toString()
                                                forwardToMain(reqUrl)
                                                return true
                                            }

                                            override fun onPageStarted(
                                                wv: WebView?,
                                                url: String?,
                                                favicon: Bitmap?
                                            ) {
                                                forwardToMain(url)
                                            }
                                        }
                                        transport.webView = tempWebView
                                        resultMsg.sendToTarget()
                                        return true
                                    }
                                }

                                if (cookieOps.isEmpty()) {
                                    loadUrl(targetUrl)
                                } else {
                                    var remaining = cookieOps.size
                                    var started = false
                                    val triggerLoad = {
                                        if (!started) {
                                            started = true
                                            cookieManager.flush()
                                            loadUrl(targetUrl)
                                        }
                                    }
                                    cookieOps.forEach { (u, c) ->
                                        cookieManager.setCookie(u, c) {
                                            remaining -= 1
                                            if (remaining <= 0) {
                                                triggerLoad()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    )

                    if (loadErrorText != null) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Страница не загрузилась",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = loadErrorText!!,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Button(onClick = {
                                        loadErrorText = null
                                        webViewRef?.reload()
                                    }) {
                                        Text("Повторить")
                                    }
                                    OutlinedButton(onClick = {
                                        try {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                                            context.startActivity(intent)
                                        } catch (_: Exception) {}
                                    }) {
                                        Text("В браузере")
                                    }
                                }
                            }
                        }
                    }

                    if (isPageLoading && progress < 100) {
                        LinearProgressIndicator(
                            progress = { progress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AiCopyTasksIcon(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(26.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.SmartToy,
            contentDescription = "Копировать задания в JSON для ИИ",
            modifier = Modifier
                .size(21.dp)
                .align(Alignment.TopStart)
        )
        Box(
            modifier = Modifier
                .size(13.dp)
                .align(Alignment.BottomEnd)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(9.dp)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun AiCopyTasksIconPreview() {
    MaterialTheme {
        Surface(modifier = Modifier.padding(16.dp)) {
            AiCopyTasksIcon()
        }
    }
}
