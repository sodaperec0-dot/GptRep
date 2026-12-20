package ru.mesh.expressive

import ru.mesh.expressive.ui.icons.ReMeshIcons
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import ru.mesh.expressive.ui.screens.ReMeshSocialScreen
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import kotlin.math.roundToInt
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import ru.mesh.expressive.ui.components.reMeshPress
import ru.mesh.expressive.shared.AuroraMotion
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.border
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import ru.mesh.expressive.ui.components.LocalAuroraContentBackdrop
import ru.mesh.expressive.ui.components.LocalFloatingDockClearance
import ru.mesh.expressive.ui.components.RadialAction
import ru.mesh.expressive.ui.components.RadialActionsDialog
import ru.mesh.expressive.ui.components.RadialDestination
import ru.mesh.expressive.ui.components.LocalAuroraBackdrop
import ru.mesh.expressive.ui.components.LocalAuroraLight
import ru.mesh.expressive.ui.components.rememberAuroraLight
import ru.mesh.expressive.ui.components.movingGlass
import ru.mesh.expressive.ui.components.auroraBackdropSource
import ru.mesh.expressive.ui.components.auroraGlass
import ru.mesh.expressive.ui.components.glassSelection
import ru.mesh.expressive.ui.components.GlassTrack
import ru.mesh.expressive.ui.components.rememberGlassTrack
import ru.mesh.expressive.ui.components.reactiveGlass
import ru.mesh.expressive.ui.components.rememberAuroraBackdrop
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.activity.viewModels
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.repository.MeshRepository
import ru.mesh.expressive.ui.components.TokenRefreshOverlay
import ru.mesh.expressive.ui.components.ReAuthDialog

import ru.mesh.expressive.ui.components.applyComponentModAgsl
import androidx.compose.ui.input.nestedscroll.nestedScroll
import ru.mesh.expressive.ui.components.LocalModRenderPolicy
import ru.mesh.expressive.ui.components.LocalModPageActive
import ru.mesh.expressive.ui.components.rememberModRenderPolicy
import ru.mesh.expressive.ui.components.applyModShaderOverlay
import ru.mesh.expressive.ui.components.isNativeCyber
import ru.mesh.expressive.ui.components.reMeshDialogEntrance
import ru.mesh.expressive.ui.components.reMeshMotionEnabled
import ru.mesh.expressive.ui.components.reMeshTween
import ru.mesh.expressive.ui.screens.*
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import androidx.compose.ui.unit.Density
import ru.mesh.expressive.ui.components.meshGlassBackdrop
import ru.mesh.expressive.ui.layout.decodeDockTabs
import ru.mesh.expressive.ui.layout.defaultDockTabs
import ru.mesh.expressive.ui.layout.sizeDock
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.semantics.clearAndSetSemantics
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MainTab
import ru.mesh.expressive.ui.viewmodel.MarksViewMode
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

private val DefaultTopBarShape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)
private val DefaultDockPillShape = RoundedCornerShape(36.dp)

class MainActivity : ComponentActivity() {
    private val sessionManager get() = (application as MeshApplication).sessionManager
    private val mainViewModel by viewModels<MeshMainViewModel> {
        MeshMainViewModel.Factory(MeshRepository(sessionManager), sessionManager)
    }
    private val pendingModInstall = mutableStateOf<ru.mesh.expressive.data.model.ReMeshModPackage?>(null)
    private val pendingModError = mutableStateOf<String?>(null)
    private val pendingKeyPayload = mutableStateOf<ru.mesh.expressive.data.local.SocialKeyPayload?>(null)
    private val pendingKeyError = mutableStateOf<String?>(null)
    private companion object {
        const val NAVIGATION = "remesh.diary.navigation"
        const val HANDLED = "remesh.launch.handled"
    }

    override fun onSaveInstanceState(outState: Bundle) {
        mainViewModel.saveNavigation()?.let { outState.putStringArrayList(NAVIGATION, it) }
        outState.putBoolean(HANDLED, true)
        super.onSaveInstanceState(outState)
    }

    private fun hasLaunchDestination(intent: android.content.Intent?): Boolean {
        if (intent == null) return false
        return ru.mesh.expressive.util.notificationTab(intent.getStringExtra("notification_owner"),
            sessionManager.navigationOwner, intent.getStringExtra("open_tab")) != null ||
            intent.hasExtra("widget_lesson") || intent.getBooleanExtra("mesh_open_tomorrow", false) ||
            intent.getBooleanExtra("mesh_open_study_notes", false) ||
            intent.getBooleanExtra(ru.mesh.expressive.service.SupportNotifications.OPEN_INBOX, false) ||
            intent.data?.let { ru.mesh.expressive.data.remote.authCallback(it) } != null
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: android.content.Intent?) {
        val vm = mainViewModel
        intent?.getStringExtra("open_tab")?.let { name ->
            val owner = intent.getStringExtra("notification_owner")
            val key = intent.getStringExtra("notification_mark").orEmpty()
            intent.removeExtra("open_tab")
            intent.removeExtra("notification_owner")
            intent.removeExtra("notification_mark")
            if (!vm.showDiaryNotification(name, owner, key)) {
                android.widget.Toast.makeText(this, "Уведомление недоступно для текущего профиля",
                    android.widget.Toast.LENGTH_SHORT).show()
            }
            return
        }
        intent?.getStringExtra("widget_lesson")?.let { key ->
            intent.removeExtra("widget_lesson")
            if (!vm.isLoggedIn || vm.switchingChild.value || vm.changingAccount.value) return
            if (!vm.showWidgetSchedule(key)) {
                android.widget.Toast.makeText(this, "Расписание изменилось. Выберите урок заново.",
                    android.widget.Toast.LENGTH_LONG).show()
            }
            return
        }
        if (intent?.getBooleanExtra("mesh_open_study_notes", false) == true) {
            intent.removeExtra("mesh_open_study_notes")
            vm.selectTab(MainTab.NOTES)
        }
        if (intent?.getBooleanExtra("mesh_open_tomorrow", false) == true) {
            intent.removeExtra("mesh_open_tomorrow")
            vm.selectTab(MainTab.TOMORROW)
        }
        val supportInbox = ru.mesh.expressive.service.SupportNotifications.OPEN_INBOX
        if (intent?.getBooleanExtra(supportInbox, false) == true) {
            intent.removeExtra(supportInbox)
            ru.mesh.expressive.service.SupportNotifications.openInbox.value = true
            vm.selectTab(MainTab.SETTINGS)
        }
        val uri = intent?.data ?: return
        if (ru.mesh.expressive.data.remote.authCallback(uri) != null) {
            intent.data = null
            vm.handleAuthDeepLink(uri)
            return
        }
        val scheme = uri.scheme?.lowercase()
        if (intent.action == android.content.Intent.ACTION_VIEW && (scheme == "content" || scheme == "file")) {
            val fileName = ru.mesh.expressive.ui.components.resolveDisplayName(this, uri)
            val looksLikeKey = fileName?.lowercase()?.endsWith(".remeshkey") == true ||
                intent.type == "application/vnd.remesh.key"
            if (looksLikeKey) {
                intent.data = null
                runCatching { ru.mesh.expressive.data.local.SocialKeyFileStore.readFromUri(this, uri) }
                    .onSuccess { pendingKeyPayload.value = it }
                    .onFailure { pendingKeyError.value = it.message ?: "Не удалось прочитать файл-ключ .remeshkey" }
                return
            }
            val looksLikeMod = ru.mesh.expressive.data.model.ReMeshModParser.isRemeshModFileName(fileName) ||
                intent.type == "application/vnd.remesh.mod"
            if (looksLikeMod) {
                intent.data = null
                when (val parsed = ru.mesh.expressive.ui.components.readModFromUri(this, uri)) {
                    is ru.mesh.expressive.data.model.ModParseResult.Success -> pendingModInstall.value = parsed.mod
                    is ru.mesh.expressive.data.model.ModParseResult.Error -> pendingModError.value = parsed.message
                }
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ru.mesh.expressive.data.local.ReMeshModStore.ensureLoaded(applicationContext)
        enableEdgeToEdge()
        val freshLaunch = savedInstanceState?.getBoolean(HANDLED) != true
        mainViewModel.initializeNavigation(savedInstanceState?.getStringArrayList(NAVIGATION),
            explicit = freshLaunch && hasLaunchDestination(intent))
        if (freshLaunch) handleDeepLink(intent)

        setContent {
            var isMonetEnabled by remember { mutableStateOf(sessionManager.isMonetEnabled) }

            val glassOpacity by mainViewModel.glassOpacity.collectAsState()
            val glassUiEnabled by mainViewModel.glassUiEnabled.collectAsState()
            val meshThemeCss by mainViewModel.meshThemeCss.collectAsState()
            val classicUiEnabled by mainViewModel.classicUiEnabled.collectAsState()
            val themeMode by mainViewModel.themeMode.collectAsState()
            val isAmoledDark by mainViewModel.isAmoledDark.collectAsState()
            val isSystemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val useDarkTheme = when (themeMode) {
                "DARK" -> true
                "LIGHT" -> false
                else -> isSystemDark
            }

            val enableSpringPhysics by mainViewModel.enableSpringPhysics.collectAsState()
            val hapticFeedbackEnabled by mainViewModel.hapticFeedbackEnabled.collectAsState()

            val savedCustomization by mainViewModel.uiCustomization.collectAsState()
            val quickPreview by mainViewModel.quickGlassPreview.collectAsState()
            val installedMods by ru.mesh.expressive.data.local.ReMeshModStore.mods.collectAsState()
            val modStorageRev by ru.mesh.expressive.data.local.ReMeshModStore.storageRevision.collectAsState()
            val baseCustomization = quickPreview?.options ?: savedCustomization
            val baseGlassEnabled = (quickPreview?.enabled ?: glassUiEnabled) && !(isAmoledDark && useDarkTheme)
            val baseGlassOpacity = quickPreview?.opacity ?: glassOpacity
            val effectiveAppearance = remember(
                baseCustomization, baseGlassEnabled, baseGlassOpacity, enableSpringPhysics,
                meshThemeCss, installedMods, modStorageRev
            ) {
                ru.mesh.expressive.ui.components.resolveModAppearance(
                    baseCustomization = baseCustomization,
                    baseGlassEnabled = baseGlassEnabled,
                    baseGlassOpacity = baseGlassOpacity,
                    baseSpringPhysics = enableSpringPhysics,
                    baseCss = meshThemeCss,
                    installedMods = installedMods,
                    readModStorage = { modId, key ->
                        ru.mesh.expressive.data.local.ReMeshModStore.getStorageValue(this@MainActivity, modId, key)
                    }
                )
            }
            val customization = effectiveAppearance.customization
            val modHighContrast = customization[UiOption.HIGH_CONTRAST] == 1
            val activeModSkin = remember(installedMods, modStorageRev, modHighContrast) {
                if (modHighContrast) null
                else ru.mesh.expressive.ui.components.resolveActiveModSkin(installedMods) { modId, key ->
                    ru.mesh.expressive.data.local.ReMeshModStore.getStorageValue(this@MainActivity, modId, key)
                }
            }
            val modFontScale = activeModSkin?.typography?.fontScaleMultiplier ?: 1f
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalUiCustomization provides customization,
                LocalDensity provides Density(density.density, density.fontScale * customization.fontScale * modFontScale)
            ) {
                MeshExpressiveTheme(
                    darkTheme = useDarkTheme,
                    dynamicColor = isMonetEnabled,
                    amoledDark = isAmoledDark,
                    classicStyle = quickPreview?.let { it.enabled || it.classicWhenDisabled } ?: classicUiEnabled,
                    preferredGlassOpacity = effectiveAppearance.glassOpacity,
                    glassStyle = effectiveAppearance.glassEnabled,
                    customCss = effectiveAppearance.customCss,
                    modTypography = activeModSkin?.typography
                ) {
                    val lightBars = MaterialTheme.colorScheme.background.luminance() >= .1791288f
                    SideEffect {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = lightBars
                            isAppearanceLightNavigationBars = lightBars
                        }
                    }
                    val focusMode = customization[UiOption.FOCUS_MODE] == 1
                    val fluidAllowed = ru.mesh.expressive.ui.components.glassAnimationAllowed() && !focusMode && effectiveAppearance.springPhysicsEnabled
                    val activeModDecor = remember(installedMods, modStorageRev, modHighContrast) {
                        if (modHighContrast) null
                        else ru.mesh.expressive.ui.components.resolveActiveModDecor(installedMods) { modId, key ->
                            ru.mesh.expressive.data.local.ReMeshModStore.getStorageValue(this@MainActivity, modId, key)
                        }
                    }
                    val activeModOverlay = remember(installedMods, modHighContrast) {
                        if (modHighContrast) null
                        else ru.mesh.expressive.ui.components.resolveActiveModOverlayLayer(installedMods)
                    }
                    val modPolicy = rememberModRenderPolicy()
                    CompositionLocalProvider(
                        LocalModRenderPolicy provides modPolicy,
                        ru.mesh.expressive.ui.components.LocalFluidEffectsAllowed provides fluidAllowed,
                        ru.mesh.expressive.ui.components.LocalSpringPhysicsEnabled provides (effectiveAppearance.springPhysicsEnabled && !focusMode),
                        ru.mesh.expressive.ui.components.LocalHapticFeedbackEnabled provides hapticFeedbackEnabled,
                        ru.mesh.expressive.ui.components.LocalModDecor provides activeModDecor,
                        ru.mesh.expressive.ui.components.LocalModSkin provides activeModSkin
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxSize()
                                .then(if (installedMods.isEmpty()) Modifier else Modifier.nestedScroll(modPolicy))
                                .applyModShaderOverlay(effectiveAppearance.activeShader),
                            color = MaterialTheme.colorScheme.background
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                MeshMainApp(
                                    viewModel = mainViewModel,
                                    isMonetEnabled = isMonetEnabled,
                                    onToggleMonet = {
                                        isMonetEnabled = it
                                        sessionManager.isMonetEnabled = it
                                    }
                                )
                                if (activeModOverlay?.isNativeCyber != true || activeModDecor?.modId != "gaming-cyber-hud") {
                                    ru.mesh.expressive.ui.components.ModScreenDecorOverlay(activeModDecor)
                                }
                                ru.mesh.expressive.ui.components.ModHtmlOverlayLayer(activeModOverlay)
                            }
                            pendingModInstall.value?.let { pkg ->
                                ru.mesh.expressive.ui.components.ReMeshModInstallDialog(
                                    mod = pkg,
                                    alreadyInstalled = installedMods.any { it.pkg.id == pkg.id },
                                    onConfirm = {
                                        ru.mesh.expressive.data.local.ReMeshModStore.install(this@MainActivity, pkg)
                                        pendingModInstall.value = null
                                        android.widget.Toast.makeText(
                                            this@MainActivity,
                                            "Модификация «${pkg.name}» установлена",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onDismiss = { pendingModInstall.value = null }
                                )
                            }
                            pendingModError.value?.let { err ->
                                AlertDialog(
                                    onDismissRequest = { pendingModError.value = null },
                                    modifier = Modifier.reMeshDialogEntrance(),
                                    title = { Text("Не удалось открыть .remeshmod") },
                                    text = { Text(err) },
                                    confirmButton = {
                                        TextButton(onClick = { pendingModError.value = null }) { Text("Понятно") }
                                    }
                                )
                            }
                            pendingKeyPayload.value?.let { payload ->
                                var keyBusy by remember(payload) { mutableStateOf(false) }
                                var keyErr by remember(payload) { mutableStateOf("") }
                                val keyScope = rememberCoroutineScope()
                                AlertDialog(
                                    onDismissRequest = { if (!keyBusy) pendingKeyPayload.value = null },
                                    title = { Text("Вход по файлу-ключу") },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            val titleLabel = payload.label.ifBlank { payload.accountId.ifBlank { "Аккаунт ReMesh Social" } }
                                            Text("Найден сохранённый ключ: $titleLabel.", style = MaterialTheme.typography.titleSmall)
                                            Text("При подтверждении этот аккаунт ReMesh Social станет активным на устройстве, а локальный файл-ключ обновится.")
                                            if (keyErr.isNotBlank()) {
                                                Text(keyErr, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(
                                            enabled = !keyBusy,
                                            onClick = {
                                                keyBusy = true
                                                keyErr = ""
                                                keyScope.launch {
                                                    try {
                                                        val member = ru.mesh.expressive.data.remote.VipAccounts.me(payload.invite)
                                                        require(!member.banned) { "Этот аккаунт ReMesh заблокирован." }
                                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                            sessionManager.vipInvite = payload.invite
                                                            ru.mesh.expressive.data.local.SocialKeyFileStore.syncActiveKey(
                                                                applicationContext,
                                                                payload.invite,
                                                                accountId = member.id,
                                                                label = payload.label.ifBlank { member.id },
                                                            )
                                                        }
                                                        pendingKeyPayload.value = null
                                                        android.widget.Toast.makeText(
                                                            applicationContext,
                                                            "Вход в ReMesh Social (${member.id}) выполнен",
                                                            android.widget.Toast.LENGTH_LONG
                                                        ).show()
                                                    } catch (e: Exception) {
                                                        keyErr = e.message ?: "Не удалось проверить ключ на сервере."
                                                    } finally {
                                                        keyBusy = false
                                                    }
                                                }
                                            }
                                        ) { Text(if (keyBusy) "Проверяем…" else "Войти") }
                                    },
                                    dismissButton = {
                                        TextButton(enabled = !keyBusy, onClick = { pendingKeyPayload.value = null }) { Text("Отмена") }
                                    }
                                )
                            }
                            pendingKeyError.value?.let { err ->
                                AlertDialog(
                                    onDismissRequest = { pendingKeyError.value = null },
                                    title = { Text("Не удалось открыть .remeshkey") },
                                    text = { Text(err) },
                                    confirmButton = {
                                        TextButton(onClick = { pendingKeyError.value = null }) { Text("Понятно") }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MeshMainApp(
    viewModel: MeshMainViewModel,
    isMonetEnabled: Boolean,
    onToggleMonet: (Boolean) -> Unit
) {
    val currentTab by viewModel.currentTab.collectAsState()
    var accountOpen by remember { mutableStateOf(false) }
    var assistantOpen by remember { mutableStateOf(false) }
    var socialOpen by remember { mutableStateOf(false) }
    var familyPicker by remember { mutableStateOf(false) }
    val linkedChildren by viewModel.linkedChildren.collectAsState()
    val switchingChild by viewModel.switchingChild.collectAsState()
    val changingAccount by viewModel.changingAccount.collectAsState()
    val familyError by viewModel.familySwitchError.collectAsState()
    val familyContext = LocalContext.current
    LaunchedEffect(familyError) {
        if (familyError.isNotBlank()) {
            android.widget.Toast.makeText(familyContext, familyError, android.widget.Toast.LENGTH_LONG).show()
            viewModel.familySwitchError.value = ""
        }
    }
    LaunchedEffect(switchingChild, changingAccount) {
        if (switchingChild || changingAccount) {
            socialOpen = false
            assistantOpen = false
            accountOpen = false
            familyPicker = false
        }
    }
    if (switchingChild || changingAccount) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator()
                Text(if (changingAccount) "Меняем аккаунт…" else "Переключаем дневник…")
            }
        }
        return
    }
    val diaryUnavailable by viewModel.diaryUnavailable.collectAsState()
    if (diaryUnavailable) {
        val refreshing by viewModel.isRefreshing.collectAsState()
        LaunchedEffect(Unit) {
            ru.mesh.expressive.util.MarksNotificationManager.dismissOtherDiaries(familyContext.applicationContext, null)
            ru.mesh.expressive.service.NextLessonWidget.refresh(familyContext.applicationContext)
            ru.mesh.expressive.service.StudyReminderJob.schedule(familyContext.applicationContext, viewModel.sessionManager)
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            Text("Дневник недоступен", style = MaterialTheme.typography.headlineMedium)
            Text("Выбранного профиля нет в полученном списке. Личные заметки и отметки сохранены на устройстве.")
            if (linkedChildren.isNotEmpty()) {
                Text("Открыть другой дневник", style = MaterialTheme.typography.titleMedium)
                linkedChildren.forEach { child ->
                    OutlinedButton(onClick = { viewModel.switchFamilyChild(child.id) }, enabled = !refreshing,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(listOf(child.name, child.className).filter(String::isNotBlank).joinToString(" · "))
                    }
                }
            }
            Button(onClick = { viewModel.refreshData() }, enabled = !refreshing, modifier = Modifier.fillMaxWidth()) {
                Text(if (refreshing) "Проверяем доступ…" else "Проверить доступ ещё раз")
            }
            TextButton(onClick = { viewModel.logout() }, modifier = Modifier.fillMaxWidth()) { Text("Выйти из аккаунта") }
        }
        return
    }
    if (familyPicker) AlertDialog(onDismissRequest = { familyPicker = false }, title = { Text("Дети в МЭШ") }, text = {
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
            Text("Только дети, связанные с родительским аккаунтом МЭШ. Новую связь можно добавить в МЭШ.")
            linkedChildren.forEach { child ->
                val selected = child.id == viewModel.sessionManager.studentId
                TextButton(onClick = { familyPicker = false; if (!selected) viewModel.switchFamilyChild(child.id) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) { Text(child.name); if (child.className.isNotBlank()) Text(child.className, style = MaterialTheme.typography.bodySmall) }
                    if (selected) Icon(ReMeshIcons.CheckCircle, "Текущий ребёнок")
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { familyPicker = false }) { Text("Закрыть") } })
    if (assistantOpen) VipAssistant(viewModel.sessionManager, "", viewModel) { assistantOpen = false }
    if (accountOpen) AlertDialog(
        onDismissRequest = { accountOpen = false },
        title = { Text("Мой профиль") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Школьный дневник", style = MaterialTheme.typography.titleSmall)
                if (linkedChildren.isNotEmpty()) TextButton({ accountOpen = false; familyPicker = true }) { Text("Выбрать ребёнка") }
                TextButton({ accountOpen = false; viewModel.selectTab(MainTab.AUTH) }) {
                    Text(if (viewModel.isLoggedIn) "Сменить аккаунт" else "Войти в дневник")
                }
                HorizontalDivider()
                Text("ReMesh ID", style = MaterialTheme.typography.titleSmall)
                TextButton({ accountOpen = false; socialOpen = true }) { Text("Social · профиль, друзья и подарки") }
                TextButton({ accountOpen = false; viewModel.selectTab(MainTab.GIFTS) }) { Text("Звёзды и награды") }
                if (viewModel.sessionManager.vipInvite.isNotBlank())
                    TextButton({ accountOpen = false; assistantOpen = true }) { Text("ReMesh AI") }
                TextButton({ accountOpen = false; viewModel.selectTab(MainTab.SETTINGS) }) { Text("Настройки и подписки") }
            }
        }, confirmButton = { TextButton({ accountOpen = false }) { Text("Готово") } })
    if (socialOpen) ReMeshSocialScreen(viewModel.sessionManager, BuildConfig.DEBUG && !viewModel.isLoggedIn, viewModel = viewModel) {
        socialOpen = false
    }
    val marksMode by viewModel.marksViewMode.collectAsState()
    val isGiftSendActive by viewModel.isGiftSendActive.collectAsState()
    val calculatorSubject by viewModel.calculatorSubject.collectAsState()
    val isCalculatorActive = calculatorSubject != null
    val hasModalScreen = isCalculatorActive || isGiftSendActive
    val lessonDetail by viewModel.selectedLessonForDetails.collectAsState()
    val homeworkDetail by viewModel.selectedHomeworkForDetails.collectAsState()
    val detailOpen = lessonDetail != null || homeworkDetail != null
    val showOnboardingGuide by viewModel.showOnboardingGuide.collectAsState()
    val isTokenRefreshing by viewModel.isTokenRefreshing.collectAsState()
    val isTokenRefreshOverlayDismissed by viewModel.isTokenRefreshOverlayDismissed.collectAsState()
    val showReAuthDialog by viewModel.showReAuthDialog.collectAsState()
    val isAutoUpdatesAndCounterEnabled by viewModel.isAutoUpdatesAndCounterEnabled.collectAsState()
    val availableUpdate by viewModel.availableUpdate.collectAsState()
    val updateLifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(updateLifecycleOwner, isAutoUpdatesAndCounterEnabled) {
        if (isAutoUpdatesAndCounterEnabled) {
            updateLifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                while (true) {
                    viewModel.triggerBackgroundUpdateAndCounterCheck()
                    kotlinx.coroutines.delay(30 * 60 * 1000L)
                }
            }
        }
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val globalOptions = LocalUiCustomization.current
    val menuOptions by viewModel.uiCustomization.collectAsState()
    val menuStyle = menuOptions[UiOption.MENU_APPEARANCE]
    var showAuroraMenu by remember { mutableStateOf(false) }
    var mainMenuSpec by remember { mutableStateOf(viewModel.sessionManager.mainMenuSpec) }
    var quickAppearance by remember { mutableStateOf(false) }
    var showMenuActions by remember { mutableStateOf(false) }
    var showRadial by remember { mutableStateOf(false) }
    var quickNote by remember { mutableStateOf<ru.mesh.expressive.data.model.PersonalNoteTarget?>(null) }
    quickNote?.let { target ->
        ru.mesh.expressive.ui.components.PersonalNoteEditor(viewModel, target, null) { quickNote = null }
    }
    var aboutOpen by remember { mutableStateOf(false) }
    var studioSection by rememberSaveable { mutableStateOf<StudioSection?>(null) }
    val searchStudio by viewModel.searchStudioSection.collectAsState()
    LaunchedEffect(searchStudio) {
        searchStudio?.let { studioSection = it; viewModel.searchStudioSection.value = null }
    }
    fun openMainMenu() {
        if (viewModel.uiCustomization.value[UiOption.MENU_APPEARANCE] == 0) coroutineScope.launch { drawerState.open() }
        else showAuroraMenu = true
    }
    LaunchedEffect(menuStyle) { if (menuStyle != 0) drawerState.close() }
    if (aboutOpen) AuroraAboutPanel { aboutOpen = false }
    if (quickAppearance) AuroraQuickAppearance(viewModel, {
        quickAppearance = false
        studioSection = it
    }) { quickAppearance = false }
    studioSection?.let { section ->
        AuroraUiStudio(viewModel, isMonetEnabled, onToggleMonet, section) { studioSection = null }
    }

    if (showRadial) {
        val actions = RadialDestination.decode(menuOptions.radialOrder).map { destination ->
            val run: () -> Unit = {
                when (destination) {
                    RadialDestination.HOME_STUDIO -> studioSection = StudioSection.Home
                    RadialDestination.GLASS -> quickAppearance = true
                    RadialDestination.NOTES -> viewModel.selectTab(MainTab.NOTES)
                    RadialDestination.MOTION -> studioSection = StudioSection.Motion
                    RadialDestination.NAVIGATION -> studioSection = StudioSection.Navigation
                    RadialDestination.SCHEDULE -> viewModel.selectTab(MainTab.SCHEDULE)
                    RadialDestination.MARKS -> viewModel.selectTab(MainTab.MARKS)
                    RadialDestination.HOMEWORK -> viewModel.selectTab(MainTab.HOMEWORK)
                    RadialDestination.STUDIO -> studioSection = StudioSection.Radial
                    RadialDestination.MODS -> viewModel.selectTab(MainTab.MODS)
                }
            }
            RadialAction(
                destination.title, destination.icon,
                onLongPress = if (destination == RadialDestination.NOTES) {
                    {
                        val today = java.time.LocalDate.now().toString()
                        quickNote = ru.mesh.expressive.data.model.PersonalNoteTarget(
                            "manual:" + java.util.UUID.randomUUID(), "Заметка · $today", 0L, today
                        )
                    }
                } else null,
                run = run
            )
        }
        RadialActionsDialog(actions, close = { showRadial = false }, more = { showMenuActions = true }, configurable = true)
    }

    val canNavigateBack by viewModel.canNavigateBack.collectAsState()
    val previousTab by viewModel.previousTab.collectAsState()
    val predictiveBackAnim = remember { Animatable(0f) }
    val commitBackAnim = remember { Animatable(0f) }
    val predictiveBackProgress = predictiveBackAnim.value
    val commitBackProgress = commitBackAnim.value
    var predictiveBackEdge by remember { mutableIntStateOf(0) }
    var predictiveBackDyPx by remember { mutableFloatStateOf(0f) }
    var isBackCompleting by remember { mutableStateOf(false) }
    var frozenPrevTab by remember { mutableStateOf<MainTab?>(null) }
    val density = LocalDensity.current

    val dockSpec by viewModel.dockLayoutSpec.collectAsState()
    val dockTabs = remember(dockSpec) { decodeDockTabs(dockSpec) }
    val profile by viewModel.studentProfile.collectAsState()
    val owner = remember(profile.id, viewModel.isLoggedIn) { viewModel.sessionManager.navigationOwner }
    val pagerState = key(owner, profile.id, dockTabs) {
        rememberPagerState(
            initialPage = dockTabs.indexOf(currentTab).coerceAtLeast(0),
            pageCount = { dockTabs.size }
        )
    }

    androidx.activity.compose.PredictiveBackHandler(
        enabled = drawerState.isOpen || isGiftSendActive || isCalculatorActive || canNavigateBack
    ) { progressFlow ->
        var startTouchY: Float? = null
        isBackCompleting = false
        commitBackAnim.snapTo(0f)
        try {
            progressFlow.collect { backEvent ->
                if (startTouchY == null) startTouchY = backEvent.touchY
                predictiveBackAnim.snapTo(backEvent.progress)
                predictiveBackEdge = backEvent.swipeEdge
                predictiveBackDyPx = backEvent.touchY - (startTouchY ?: backEvent.touchY)
            }
            if (drawerState.isOpen) {
                isBackCompleting = false
                predictiveBackAnim.snapTo(0f)
                commitBackAnim.snapTo(0f)
                predictiveBackDyPx = 0f
                coroutineScope.launch { drawerState.close() }
            } else {
                isBackCompleting = true
                frozenPrevTab = previousTab
                commitBackAnim.snapTo(0f)
                commitBackAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = ru.mesh.expressive.ui.components.PredictiveBackPhysics.SPRING_DAMPING,
                        stiffness = ru.mesh.expressive.ui.components.PredictiveBackPhysics.SPRING_STIFFNESS
                    )
                )
                val destTab = frozenPrevTab ?: previousTab
                when {
                    isCalculatorActive -> viewModel.closeMarkCalculator()
                    isGiftSendActive -> viewModel.closeGiftSend()
                    else -> {
                        viewModel.navigateBack()
                        val destIdx = destTab?.let { dockTabs.indexOf(it) } ?: -1
                        if (destIdx >= 0 && pagerState.currentPage != destIdx) {
                            pagerState.scrollToPage(destIdx)
                        }
                    }
                }
                repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                isBackCompleting = false
                frozenPrevTab = null
                predictiveBackAnim.snapTo(0f)
                commitBackAnim.snapTo(0f)
                predictiveBackDyPx = 0f
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            isBackCompleting = false
            frozenPrevTab = null
            coroutineScope.launch {
                commitBackAnim.snapTo(0f)
                predictiveBackAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = ru.mesh.expressive.ui.components.PredictiveBackPhysics.SPRING_DAMPING,
                        stiffness = ru.mesh.expressive.ui.components.PredictiveBackPhysics.SPRING_STIFFNESS
                    )
                )
                predictiveBackDyPx = 0f
            }
            throw e
        }
    }
    // Scope pager and secondary screens to one diary, including Android state restoration.
    val dockStateHolder = key(owner, profile.id, currentTab == MainTab.AUTH) { rememberSaveableStateHolder() }
    val reminderContext = LocalContext.current.applicationContext
    val widgetSchedule by viewModel.weekSchedule.collectAsState()
    val widgetOptions by viewModel.uiCustomization.collectAsState()
    LaunchedEffect(owner) {
        ru.mesh.expressive.util.MarksNotificationManager.dismissOtherDiaries(reminderContext, owner)
    }
    val widgetHideExtra by viewModel.hideExtraActivities.collectAsState()
    LaunchedEffect(widgetSchedule, widgetOptions, widgetHideExtra, owner, profile.id, currentTab == MainTab.AUTH) {
        ru.mesh.expressive.service.NextLessonWidget.refresh(reminderContext)
        if (ru.mesh.expressive.service.StudyReminderJob.reconcile(reminderContext, viewModel.sessionManager, widgetSchedule)) {
            viewModel.studyNotesRevision.value++
        }
    }
    LaunchedEffect(profile.id, viewModel.isLoggedIn) {
        ru.mesh.expressive.service.StudyReminderJob.schedule(reminderContext, viewModel.sessionManager)
    }
    val activeGpa by viewModel.activeGpa.collectAsState()
    val view = LocalView.current
    val context = LocalContext.current

    val appMotion = reMeshMotionEnabled()
    val pagerOptions = LocalUiCustomization.current
    val pagerTuning = pagerOptions.motionTuning
    val pagerTransitionStyle = pagerOptions[UiOption.TRANSITION_STYLE]
    val pagerFluid = ru.mesh.expressive.ui.components.LocalFluidEffectsAllowed.current &&
        pagerOptions[UiOption.FOCUS_MODE] == 0
    var pagerTab by remember(pagerState) { mutableStateOf(currentTab) }
    LaunchedEffect(currentTab, pagerState) {
        val targetIndex = dockTabs.indexOf(currentTab)
        if (targetIndex >= 0 && pagerState.settledPage != targetIndex) {
            if (appMotion && pagerTransitionStyle != 3 && pagerTab in dockTabs) {
                val current = pagerState.currentPage
                if (kotlin.math.abs(targetIndex - current) > 1) {
                    // Jump adjacent before animating so distant tab clicks never compose 3-4 intermediate screens.
                    pagerState.scrollToPage(if (targetIndex > current) targetIndex - 1 else targetIndex + 1)
                }
                val speed = pagerTuning.speed / 100f
                val pagerSpec: androidx.compose.animation.core.AnimationSpec<Float> = when {
                    pagerTransitionStyle == 2 -> reMeshTween(pagerTuning.duration(140))
                    pagerTransitionStyle == 0 && pagerTuning.spring > 0 && pagerFluid -> spring(
                        dampingRatio = (.88f - pagerTuning.spring * .0014f).coerceIn(.76f, .92f),
                        stiffness = (430f * speed * speed).coerceIn(190f, 1150f)
                    )
                    else -> reMeshTween(pagerTuning.duration(230))
                }
                pagerState.animateScrollToPage(targetIndex, animationSpec = pagerSpec)
            } else {
                pagerState.scrollToPage(targetIndex)
            }
        }
        pagerTab = currentTab
    }

    LaunchedEffect(pagerState) {
        var previousPage = pagerState.settledPage
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val active = viewModel.currentTab.value
            if (page != previousPage && active == pagerTab && active in dockTabs && page in dockTabs.indices) {
                viewModel.selectTab(dockTabs[page])
            }
            previousPage = page
        }
    }

    data class DrawerEntry(
        val tab: MainTab,
        val label: String,
        val icon: ImageVector
    )

    val schoolServices = remember(dockTabs) {
        val shortcuts = (defaultDockTabs + MainTab.TOMORROW).filterNot(dockTabs::contains).map {
            DrawerEntry(it, dockLabels.getValue(it), dockIcon(it))
        }
        shortcuts + listOf(
            DrawerEntry(MainTab.MEALS, "Питание «Москвёнок»", ReMeshIcons.Restaurant),
            DrawerEntry(MainTab.ATTENDANCE, "Посещаемость и ЕМИАС", ReMeshIcons.CheckCircle),
            DrawerEntry(MainTab.CLASSMATES, "Мой класс", ReMeshIcons.Groups),
            DrawerEntry(MainTab.NOTES, "Заметки", ReMeshIcons.EditNote),
            DrawerEntry(MainTab.GLOBAL_SEARCH, "Глобальный поиск", ReMeshIcons.Search)
        )
    }

    val achievementServices = remember {
        listOf(
            DrawerEntry(MainTab.PORTFOLIO, "Портфолио и Экзамены", ReMeshIcons.MilitaryTech),
            DrawerEntry(MainTab.GIFTS, "Подарки и Звёзды", ReMeshIcons.CardGiftcard),
            DrawerEntry(MainTab.RATING, "Рейтинг успеваемости", ReMeshIcons.EmojiEvents)
        )
    }

    val systemServices = remember(viewModel.isLoggedIn) {
        listOf(
            DrawerEntry(MainTab.MODS, "Модификации", ReMeshIcons.Widgets),
            DrawerEntry(MainTab.SETTINGS, "Настройки", ReMeshIcons.Settings),
            DrawerEntry(MainTab.AUTH, if (viewModel.isLoggedIn) "Сменить аккаунт" else "Вход mos.ru", ReMeshIcons.AccountCircle)
        )
    }

    val allScrubEntries = remember(schoolServices, achievementServices, systemServices) {
        schoolServices + achievementServices + systemServices
    }

    if (showAuroraMenu) {
        val items = remember(allScrubEntries, dockTabs) {
            (dockTabs.map { AuroraMenuEntry(it, dockLabels.getValue(it), dockIcon(it)) } +
                schoolServices.map { AuroraMenuEntry(it.tab, it.label, it.icon, "Образование") } +
                achievementServices.map { AuroraMenuEntry(it.tab, it.label, it.icon, "Достижения") } +
                systemServices.map { AuroraMenuEntry(it.tab, it.label, it.icon, "Система") }).distinctBy { it.tab }
        }
        AuroraNavigationMenu(items, currentTab, menuStyle == 2, mainMenuSpec, {
            mainMenuSpec = it
            viewModel.sessionManager.mainMenuSpec = it
        }, { showAuroraMenu = false }, profileName = listOf(profile.firstName, profile.lastName).filter(String::isNotBlank).joinToString(" "),
            profileDetail = profile.className, onQuickAppearance = { showAuroraMenu = false; quickAppearance = true }) {
            viewModel.selectTab(it)
            showAuroraMenu = false
        }
    }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubY by remember { mutableFloatStateOf(0f) }
    var currentScrubbedTab by remember { mutableStateOf<MainTab?>(null) }
    val itemYMap = remember { mutableStateMapOf<MainTab, Float>() }

    fun findEntryAtY(y: Float): DrawerEntry? {
        if (itemYMap.isEmpty()) return null
        val closestTab = itemYMap.minByOrNull { Math.abs(it.value - y) }?.key ?: return null
        return allScrubEntries.find { it.tab == closestTab }
    }

    var menuTargetRect by remember { mutableStateOf<Rect?>(null) }
    var profileTargetRect by remember { mutableStateOf<Rect?>(null) }
    var dockTargetRect by remember { mutableStateOf<Rect?>(null) }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val g = ru.mesh.expressive.ui.components.PredictiveBackPhysics.interpolateGesture(predictiveBackProgress)
        // Начало жеста: от края пальца (слева -> вправо +1f, справа -> влево -1f).
        // После отпускания (commit): уходит обратно за край, от которого свайпали (справа -> +widthPx, слева -> -widthPx).
        val gestureDir = if (predictiveBackEdge == 0) 1f else -1f
        val commitDir = -gestureDir

        val dp8 = with(density) { 8.dp.toPx() }
        val dp56 = with(density) { 56.dp.toPx() }

        val gestureSlideX = gestureDir * dp56 * g
        val finalClosingOffsetX = if (isBackCompleting) {
            ru.mesh.expressive.ui.components.PredictiveBackPhysics.lerp(gestureSlideX, commitDir * widthPx, commitBackProgress)
        } else {
            gestureSlideX
        }
        val slideFraction = (kotlin.math.abs(finalClosingOffsetX) / widthPx).coerceIn(0f, 1f)

        val finalClosingScale = if (isBackCompleting) {
            ru.mesh.expressive.ui.components.PredictiveBackPhysics.lerp(
                ru.mesh.expressive.ui.components.PredictiveBackPhysics.lerp(1f, 0.90f, g),
                0.85f,
                commitBackProgress
            )
        } else {
            ru.mesh.expressive.ui.components.PredictiveBackPhysics.lerp(1f, 0.90f, g)
        }
        val finalClosingOffsetY = ru.mesh.expressive.ui.components.PredictiveBackPhysics.computeYOffsetPx(
            containerHeightPx = heightPx,
            currentRectHeightPx = heightPx * finalClosingScale,
            dyPx = predictiveBackDyPx,
            dp8Px = dp8
        )
        val finalCornerDp = (32f * (g + commitBackProgress * (1f - g))).dp

        // Параллакс заднего экрана с противоположной от commitDir стороны (-commitDir * 0.35f -> 0f)
        val activeDir = if (isBackCompleting) commitDir else gestureDir
        val finalEnteringOffsetX = -activeDir * (widthPx - kotlin.math.abs(finalClosingOffsetX)) *
            ru.mesh.expressive.ui.components.PredictiveBackPhysics.BACK_PARALLAX_FACTOR

        val activePrevTab = if (isBackCompleting) (frozenPrevTab ?: previousTab) else previousTab
        if (!hasModalScreen && (predictiveBackProgress > 0f || isBackCompleting) && !drawerState.isOpen && activePrevTab != null) {
            val prevTab = activePrevTab
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = finalEnteringOffsetX
                    }
            ) {
                Scaffold(
                    topBar = {
                        if (prevTab != MainTab.AUTH) {
                            Surface(
                                shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shadowElevation = 3.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                CenterAlignedTopAppBar(
                                    title = {
                                        Text(
                                            text = tabTitle(prevTab),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    navigationIcon = {
                                        IconButton(onClick = {}) {
                                            Icon(ReMeshIcons.Menu, contentDescription = null)
                                        }
                                    },
                                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                        containerColor = Color.Transparent
                                    )
                                )
                            }
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surface
                ) { prevPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = if (prevTab == MainTab.AUTH) 0.dp else prevPadding.calculateTopPadding())
                    ) {
                        TabScreenContent(
                            tab = prevTab,
                            viewModel = viewModel,
                            isMonetEnabled = isMonetEnabled,
                            onToggleMonet = onToggleMonet,
                            active = false
                        )
                    }
                }
                val scrimAlpha = (0.28f * (1f - slideFraction)).coerceIn(0f, 0.28f)
                if (scrimAlpha > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = scrimAlpha))
                    )
                }
            }
        }

        val baseLayerModifier = if (hasModalScreen) {
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = finalEnteringOffsetX
                }
        } else if ((predictiveBackProgress > 0f || isBackCompleting) && !drawerState.isOpen) {
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = finalClosingScale
                    scaleY = finalClosingScale
                    translationX = finalClosingOffsetX
                    translationY = finalClosingOffsetY
                    shadowElevation = with(density) { 16.dp.toPx() } * (1f - slideFraction * 0.5f)
                    shape = RoundedCornerShape(finalCornerDp)
                    clip = true
                }
        } else {
            Modifier.fillMaxSize()
        }

        Box(modifier = baseLayerModifier) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = !isScrubbing && menuStyle == 0,
            scrimColor = if (isScrubbing) Color.Transparent else DrawerDefaults.scrimColor,
            drawerContent = {
                ModalDrawerSheet(
                    modifier = Modifier
                        .width(320.dp)
                        .fillMaxHeight(),
                    drawerContainerColor = if (isScrubbing) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(allScrubEntries) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        isScrubbing = true
                                        scrubY = offset.y
                                        val entry = findEntryAtY(offset.y)
                                        currentScrubbedTab = entry?.tab
                                        entry?.let {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            viewModel.selectTab(it.tab)
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        scrubY += dragAmount.y
                                        val entry = findEntryAtY(scrubY)
                                        if (entry != null && entry.tab != currentScrubbedTab) {
                                            currentScrubbedTab = entry.tab
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            viewModel.selectTab(entry.tab)
                                        }
                                    },
                                    onDragEnd = {
                                        isScrubbing = false
                                        currentScrubbedTab = null
                                        coroutineScope.launch { drawerState.close() }
                                    },
                                    onDragCancel = {
                                        isScrubbing = false
                                        currentScrubbedTab = null
                                        coroutineScope.launch { drawerState.close() }
                                    }
                                )
                            }
                    ) {
                        // Standard drawer content (fades to alpha 0 when scrubbing)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = if (isScrubbing) 0f else 1f }
                                .verticalScroll(rememberScrollState())
                        ) {
                            Spacer(modifier = Modifier.height(16.dp))

                            // Profile Header Card
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .clickable {
                                        viewModel.selectTab(MainTab.SETTINGS)
                                        coroutineScope.launch { drawerState.close() }
                                    },
                                shape = ExpressiveCardShape,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!profile.avatarUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = profile.avatarUrl,
                                                contentDescription = "Аватар",
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            val initials = "${profile.firstName.firstOrNull() ?: 'М'}${profile.lastName.firstOrNull() ?: 'Э'}"
                                            Text(
                                                text = initials,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${profile.firstName} ${profile.lastName}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (profile.className.isNotBlank()) "${profile.className} • МЭШ" else "МЭШ",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (activeGpa > 0.0) {
                                        Surface(
                                            shape = PillShape,
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = String.format(java.util.Locale.US, "%.2f", activeGpa),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Category: Школьные сервисы
                            Text(
                                text = "ШКОЛЬНЫЕ СЕРВИСЫ",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 4.dp)
                            )
                            schoolServices.forEach { entry ->
                                DrawerMenuItem(
                                    icon = entry.icon,
                                    label = entry.label,
                                    isSelected = currentTab == entry.tab,
                                    modifier = Modifier.onGloballyPositioned { coords ->
                                        itemYMap[entry.tab] = coords.boundsInRoot().top + coords.size.height / 2f
                                    },
                                    onClick = {
                                        viewModel.selectTab(entry.tab)
                                        coroutineScope.launch { drawerState.close() }
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Category: Активность и награды
                            Text(
                                text = "АКТИВНОСТЬ И НАГРАДЫ",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 4.dp)
                            )
                            achievementServices.forEach { entry ->
                                DrawerMenuItem(
                                    icon = entry.icon,
                                    label = entry.label,
                                    isSelected = currentTab == entry.tab,
                                    modifier = Modifier.onGloballyPositioned { coords ->
                                        itemYMap[entry.tab] = coords.boundsInRoot().top + coords.size.height / 2f
                                    },
                                    onClick = {
                                        viewModel.selectTab(entry.tab)
                                        coroutineScope.launch { drawerState.close() }
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp))
                            Spacer(modifier = Modifier.height(4.dp))

                            // Category: Система
                            Text(
                                text = "СИСТЕМА",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 4.dp)
                            )
                            systemServices.forEach { entry ->
                                DrawerMenuItem(
                                    icon = entry.icon,
                                    label = entry.label,
                                    isSelected = currentTab == entry.tab,
                                    modifier = Modifier.onGloballyPositioned { coords ->
                                        itemYMap[entry.tab] = coords.boundsInRoot().top + coords.size.height / 2f
                                    },
                                    onClick = {
                                        viewModel.selectTab(entry.tab)
                                        coroutineScope.launch { drawerState.close() }
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(20.dp))
                        }

                        // Floating Scrub Peek HUD
                        if (isScrubbing && currentScrubbedTab != null) {
                            val activeEntry = allScrubEntries.find { it.tab == currentScrubbedTab }
                            if (activeEntry != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 24.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .offset {
                                                IntOffset(
                                                    x = 16.dp.roundToPx(),
                                                    y = (scrubY - 24.dp.toPx()).toInt().coerceIn(60, 2000)
                                                )
                                            },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = activeEntry.icon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(36.dp)
                                        )
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Text(
                                            text = activeEntry.label,
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) {
        val snowEnabled by viewModel.isSnowEnabled.collectAsState()
        val isSnowEnabled = snowEnabled
        val snowAppearance by viewModel.snowAppearance.collectAsState()
        val snowModeKey by viewModel.snowMode.collectAsState()
        val snowOverCards by viewModel.snowOverCards.collectAsState()
        val snowShapeKey by viewModel.snowShape.collectAsState()
        val snowCustomCount by viewModel.snowCustomCount.collectAsState()
        val snowCustomSpeed by viewModel.snowCustomSpeed.collectAsState()
        val snowCustomWind by viewModel.snowCustomWind.collectAsState()
        val snowCustomSize by viewModel.snowCustomSize.collectAsState()
        val snowMode = remember(snowModeKey) { ru.mesh.expressive.ui.components.SnowMode.fromKey(snowModeKey) }
        val snowShape = remember(snowShapeKey) { ru.mesh.expressive.ui.components.SnowShape.fromKey(snowShapeKey) }

        val backdropOptions = LocalUiCustomization.current
        val backdropGlass = LocalMeshGlass.current
        val wallpaper = ru.mesh.expressive.ui.screens.AuroraWallpaperStore.read(LocalContext.current, "app")
        val wallpaperVisible = !socialOpen && !drawerState.isOpen && !showAuroraMenu &&
            !aboutOpen && !showRadial && studioSection == null && !hasModalScreen && !detailOpen
        val modPolicy = LocalModRenderPolicy.current
        androidx.compose.runtime.SideEffect {
            modPolicy?.covered = !wallpaperVisible || currentTab == MainTab.AUTH
        }
        val freezeForMod = remember(modPolicy) { { modPolicy?.busy == true } }
        val hasWallpaper = wallpaper.name.isNotBlank() || wallpaper.preset.isNotBlank()
        val light = rememberAuroraLight(
            enabled = wallpaperVisible && currentTab != MainTab.AUTH && backdropGlass && backdropOptions.movingGlass &&
                (!hasWallpaper || backdropOptions[UiOption.GLASS_MOTION] == 1),
            duration = backdropOptions.glassSpeed
        )
        val backdropMotion = light != null && !hasWallpaper
        val opticalBackdrop = rememberAuroraBackdrop(
            backdropGlass && currentTab != MainTab.AUTH && backdropOptions.allowsGlassEffects &&
                ru.mesh.expressive.ui.components.LocalFluidEffectsAllowed.current
        )
        Box(Modifier.fillMaxSize().blur(if (aboutOpen) 12.dp else 0.dp)) {
            Box(Modifier.matchParentSize().auroraBackdropSource(opticalBackdrop, freezeWhile = freezeForMod)) {
                if (backdropGlass && currentTab != MainTab.AUTH) {
                    val globalBlur = if (backdropMotion || opticalBackdrop != null) 0.dp else backdropOptions.glassBlur.dp
                    Box(
                        Modifier.matchParentSize().blur(globalBlur).meshGlassBackdrop(
                            backdropOptions.glassStrength, if (backdropMotion) light else null
                        )
                    )
                }
                if (currentTab != MainTab.AUTH) {
                    ru.mesh.expressive.ui.screens.AuroraWallpaper(
                        wallpaper,
                        Modifier.matchParentSize(),
                        focused = wallpaperVisible,
                        additionalBlur = if (backdropGlass && opticalBackdrop == null) backdropOptions.glassBlur else 0,
                        sampleVideo = opticalBackdrop != null
                    )
                    val palette = MaterialTheme.colorScheme
                    if (backdropGlass && wallpaper.preset.isNotBlank() && palette.background.luminance() >= .4f) {
                        Box(Modifier.matchParentSize().background(palette.background.copy(alpha = .46f)))
                    }
                    ru.mesh.expressive.ui.components.ModBackdropOverlay(
                        decor = ru.mesh.expressive.ui.components.LocalModDecor.current,
                        hasWallpaper = hasWallpaper
                    )
                    val backdropContext = LocalContext.current
                    val backdropMods by ru.mesh.expressive.data.local.ReMeshModStore.mods.collectAsState()
                    val backdropStorageRev by ru.mesh.expressive.data.local.ReMeshModStore.storageRevision.collectAsState()
                    val backdropHighContrast = backdropOptions[UiOption.HIGH_CONTRAST] == 1
                    val activeHtmlBackdrop = remember(backdropMods, backdropStorageRev, hasWallpaper, backdropHighContrast) {
                        if (backdropHighContrast) null
                        else ru.mesh.expressive.ui.components.resolveActiveModBackdropLayer(
                            installedMods = backdropMods,
                            hasWallpaper = hasWallpaper
                        ) { modId, key ->
                            ru.mesh.expressive.data.local.ReMeshModStore.getStorageValue(backdropContext, modId, key)
                        }
                    }
                    ru.mesh.expressive.ui.components.ModHtmlBackdropLayer(activeHtmlBackdrop)
                }
            }
        val modSlotHost = remember(viewModel) {
            ru.mesh.expressive.ui.components.ModSlotHost(
                snapshot = {
                    val modProfile by viewModel.studentProfile.collectAsState()
                    val modGpa by viewModel.activeGpa.collectAsState()
                    val modMeals by viewModel.mealsBalance.collectAsState()
                    val modHomework by viewModel.homeworkList.collectAsState()
                    val modToday by viewModel.scheduleToday.collectAsState()
                    remember(modProfile, modGpa, modMeals, modHomework, modToday) {
                        ru.mesh.expressive.ui.components.ModDiarySnapshot(
                            firstName = modProfile.firstName,
                            className = modProfile.className,
                            gpa = modGpa,
                            mealsBalanceRub = modMeals.clientBalanceRub,
                            homeworkActiveCount = modHomework.count { !it.isDone },
                            homeworkTotalCount = modHomework.size,
                            todayLessons = modToday,
                            homeworkItems = modHomework
                        )
                    }
                },
                onNavigate = { viewModel.selectTab(it) }
            )
        }
        CompositionLocalProvider(
            LocalAuroraBackdrop provides opticalBackdrop,
            LocalAuroraLight provides light,
            LocalHasWallpaper provides (currentTab != MainTab.AUTH && hasWallpaper),
            ru.mesh.expressive.ui.components.LocalModSlotHost provides modSlotHost
        ) {
        Scaffold(
            topBar = {
                if (currentTab != MainTab.AUTH) {
                    Column {
                    val topBarHighContrast = globalOptions[UiOption.HIGH_CONTRAST] == 1
                    val modSkin = if (topBarHighContrast) null else ru.mesh.expressive.ui.components.LocalModSkin.current
                    val resolvedTopBar = modSkin?.resolvedTopBar
                    val glassShape = resolvedTopBar?.shape ?: DefaultTopBarShape
                    val topBarBaseColor = resolvedTopBar?.containerColor ?: MaterialTheme.colorScheme.surface
                    val topBarAlpha = resolvedTopBar?.alpha
                        ?: if (LocalMeshGlass.current) globalOptions.glassAlpha(UiOption.GLASS_TOP, LocalMeshGlassOpacity.current) else 1f
                    val topBarBorder = resolvedTopBar?.border
                    val topBarContentColor = resolvedTopBar?.contentColor
                    Surface(
                        shape = glassShape,
                        color = topBarBaseColor.copy(alpha = topBarAlpha.coerceIn(0f, 1f)),
                        contentColor = topBarContentColor ?: contentColorFor(topBarBaseColor),
                        border = topBarBorder,
                        shadowElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth()
                            .auroraGlass(glassShape, rim = false)
                            .applyComponentModAgsl(modSkin?.topBarAgsl)
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            TopAppBar(
                            title = {
                                Text(
                                    text = when (currentTab) {
                                        MainTab.DASHBOARD -> "ReMesh"
                                        MainTab.SCHEDULE -> "Расписание"
                                        MainTab.HOMEWORK -> "Задания"
                                        MainTab.MARKS -> "Оценки"
                                        MainTab.EXAMS -> "Портфолио и Экзамены"
                                        MainTab.PORTFOLIO -> "Портфолио и Экзамены"
                                        MainTab.GIFTS -> "Подарки и Звезды"
                                        MainTab.CLASSMATES -> "Мой класс"
                                        MainTab.RATING -> "Рейтинг"
                                        MainTab.ATTENDANCE -> "Посещаемость"
                                        MainTab.MEALS -> "Москвёнок"
                                        MainTab.TOMORROW -> "Подготовка"
                                        MainTab.DIARY_TOOLS -> "Инструменты"
                                        MainTab.NOTES -> "Заметки"
                                        MainTab.GLOBAL_SEARCH -> "Глобальный поиск"
                                        MainTab.MODS -> "Модификации"
                                        MainTab.SETTINGS -> "Настройки"
                                        MainTab.AUTH -> "Авторизация"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.pointerInput(menuStyle) {
                                        var drag = 0f
                                        detectVerticalDragGestures(onDragStart = { drag = 0f }, onDragEnd = {
                                            if (AuroraMotion.opensMenu(drag / this.density)) {
                                                if (menuStyle == 0) coroutineScope.launch { drawerState.open() } else showAuroraMenu = true
                                            }
                                        }) { change, amount -> drag += amount; change.consume() }
                                    }
                                )
                            },
                            navigationIcon = {
                                Box {
                                    Box(Modifier.size(48.dp).clip(CircleShape)
                                        .onGloballyPositioned { menuTargetRect = it.boundsInRoot() }
                                        .combinedClickable(role = Role.Button, onClickLabel = "Открыть меню", onLongClickLabel = "Настроить меню",
                                            onClick = ::openMainMenu, onLongClick = { if (menuOptions[UiOption.RADIAL_ACTIONS] == 0) showRadial = true else showMenuActions = true }),
                                        contentAlignment = Alignment.Center) {
                                        Icon(ReMeshIcons.Menu, contentDescription = "Меню")
                                    }
                                    DropdownMenu(expanded = showMenuActions, onDismissRequest = { showMenuActions = false }) {
                                        DropdownMenuItem(text = { Text("Модификации") }, leadingIcon = { Icon(ReMeshIcons.Widgets, null) }, onClick = { showMenuActions = false; viewModel.selectTab(MainTab.MODS) })
                                        DropdownMenuItem(text = { Text("Редактор главной") }, leadingIcon = { Icon(ReMeshIcons.Home, null) }, onClick = { showMenuActions = false; studioSection = StudioSection.Home })
                                        DropdownMenuItem(text = { Text("Стекло и размытие") }, leadingIcon = { Icon(ReMeshIcons.Palette, null) }, onClick = { showMenuActions = false; quickAppearance = true })
                                        DropdownMenuItem(text = { Text("Настройки навигации") }, leadingIcon = { Icon(ReMeshIcons.Menu, null) }, onClick = { showMenuActions = false; studioSection = StudioSection.Navigation })
                                        DropdownMenuItem(text = { Text("О ReMesh") }, leadingIcon = { Icon(ReMeshIcons.Info, null) }, onClick = { showMenuActions = false; aboutOpen = true })
                                        HorizontalDivider()
                                        listOf("Боковое меню", "Меню сверху", "Компактное меню").forEachIndexed { index, label ->
                                            DropdownMenuItem(text = { Text(label) }, trailingIcon = { if (index == menuStyle) Icon(ReMeshIcons.Check, "Выбрано") }, onClick = {
                                                viewModel.setUiCustomization(viewModel.uiCustomization.value.update(UiOption.MENU_APPEARANCE, index)); showMenuActions = false
                                            })
                                        }
                                    }
                                }
                            },
                            actions = {
                                if (currentTab == MainTab.DASHBOARD) {
                                    IconButton({ quickAppearance = true }) { Icon(ReMeshIcons.Palette, "Быстрое оформление") }
                                }
                                val isOffline by viewModel.isOffline.collectAsState()
                                if (isOffline) {
                                    Surface(
                                        shape = PillShape,
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        modifier = Modifier.padding(end = 6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                ReMeshIcons.CloudOff,
                                                contentDescription = null,
                                                modifier = Modifier.size(13.dp),
                                                tint = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                "Офлайн",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                    }
                                }

                                if (currentTab != MainTab.GLOBAL_SEARCH) {
                                    IconButton(onClick = { viewModel.selectTab(MainTab.GLOBAL_SEARCH) }) {
                                        Icon(ReMeshIcons.Search, contentDescription = "Поиск и учебные инструменты")
                                    }
                                }
                                Box(
                                    modifier = Modifier.size(48.dp).onGloballyPositioned { profileTargetRect = it.boundsInRoot() }
                                        .then(if (linkedChildren.size > 1) Modifier.pointerInput(linkedChildren, profile.id) {
                                            var dx = 0f
                                            val threshold = 38.dp.toPx()
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { dx = 0f },
                                                onDragEnd = {
                                                    val direction = if (dx <= -threshold) 1 else if (dx >= threshold) -1 else 0
                                                    val next = ru.mesh.expressive.shared.nextFamilyChild(linkedChildren.map { it.id }, viewModel.sessionManager.studentId, direction)
                                                    if (next != null) viewModel.switchFamilyChild(next) else familyPicker = true
                                                },
                                                onDragCancel = { dx = 0f },
                                                onDrag = { change, amount -> change.consume(); dx += amount.x }
                                            )
                                        } else Modifier)
                                        .clickable(role = Role.Button, onClickLabel = "Мой профиль") { accountOpen = true }
                                        .semantics {
                                            contentDescription = "Мой профиль"
                                            if (linkedChildren.isNotEmpty()) customActions = listOf(androidx.compose.ui.semantics.CustomAccessibilityAction("Выбрать ребёнка") { familyPicker = true; true })
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!profile.avatarUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = profile.avatarUrl,
                                                contentDescription = "Аватар",
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else if (profile.firstName.isNotBlank() && profile.lastName.isNotBlank()) {
                                            val initials = "${profile.firstName.first()}${profile.lastName.first()}"
                                            Text(
                                                text = initials,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                        } else {
                                            Icon(
                                                imageVector = ReMeshIcons.AccountCircle,
                                                contentDescription = "Профиль",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }
                                    }
                                }
                            },
                            colors = if (topBarContentColor != null) {
                                TopAppBarDefaults.topAppBarColors(
                                    containerColor = Color.Transparent,
                                    titleContentColor = topBarContentColor,
                                    navigationIconContentColor = topBarContentColor,
                                    actionIconContentColor = topBarContentColor
                                )
                            } else {
                                TopAppBarDefaults.topAppBarColors(
                                    containerColor = Color.Transparent
                                )
                            }
                        )
                            if (isSnowEnabled && (snowMode == ru.mesh.expressive.ui.components.SnowMode.HEADER || !snowOverCards)) {
                                ru.mesh.expressive.ui.components.SnowfallOverlay(
                                    mode = snowMode,
                                    shape = snowShape,
                                    customCount = snowCustomCount,
                                    customSpeed = snowCustomSpeed,
                                    customWind = snowCustomWind,
                                    customSizeScale = snowCustomSize,
                                    appearance = snowAppearance,
                                    headerLayer = true,
                                    modifier = Modifier.matchParentSize()
                                )
                            }
                        }
                    }
                    if (linkedChildren.isNotEmpty() && currentTab != MainTab.AUTH) {
                        val selected = linkedChildren.firstOrNull { it.id == viewModel.sessionManager.studentId }
                        FilledTonalButton({ familyPicker = true }, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            Text("Дневник · ${selected?.name.orEmpty()}   ${selected?.className.orEmpty()}   ▾", maxLines = 1)
                        }
                    }
                    if (globalOptions[UiOption.AURORA_ISLAND] == 0 && !hasModalScreen && !socialOpen && !showAuroraMenu && !drawerState.isOpen) {
                        ru.mesh.expressive.ui.components.AuroraIsland(viewModel, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), showTimer = currentTab != MainTab.DASHBOARD)
                    }
                    }
                }
            },
            containerColor = if (currentTab != MainTab.AUTH) Color.Transparent else MaterialTheme.colorScheme.background
        ) { paddingValues ->
            val topPad = if (currentTab == MainTab.AUTH) 0.dp else paddingValues.calculateTopPadding()
            val uiOptions = LocalUiCustomization.current
            val glass = LocalMeshGlass.current
            val glassMotion = glass && uiOptions.allowsGlassEffects && uiOptions[UiOption.GLASS_MOTION] != 2 && ru.mesh.expressive.ui.components.LocalSpringPhysicsEnabled.current &&
                android.animation.ValueAnimator.areAnimatorsEnabled()
            Box(
                modifier = Modifier.fillMaxSize().padding(top = topPad)
            ) {
                if (isSnowEnabled && !snowOverCards && snowMode != ru.mesh.expressive.ui.components.SnowMode.HEADER && currentTab != MainTab.AUTH) {
                    ru.mesh.expressive.ui.components.SnowfallOverlay(
                        mode = snowMode,
                        shape = snowShape,
                        customCount = snowCustomCount,
                        customSpeed = snowCustomSpeed,
                        customWind = snowCustomWind,
                        customSizeScale = snowCustomSize,
                        appearance = snowAppearance,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                var dockHeight by remember { mutableIntStateOf(0) }
                val floatingDock = currentTab in dockTabs && opticalBackdrop != null
                val dockBackdrop = rememberAuroraBackdrop(floatingDock)
                val clearance = with(density) { dockHeight.toDp() }
                val pagerMoving = remember(pagerState, modPolicy) {
                    { pagerState.isScrollInProgress || modPolicy?.busy == true }
                }
                val freezeDockBackdrop = remember(pagerMoving, currentTab) {
                    { pagerMoving() || currentTab != MainTab.DASHBOARD }
                }
                CompositionLocalProvider(
                    LocalFloatingDockClearance provides if (floatingDock) clearance else 0.dp,
                    ru.mesh.expressive.ui.components.LocalGlassMotionFreeze provides pagerMoving
                ) {
                val screenFluid = ru.mesh.expressive.ui.components.LocalFluidEffectsAllowed.current && uiOptions[UiOption.FOCUS_MODE] == 0
                val screenHighContrast = uiOptions[UiOption.HIGH_CONTRAST] == 1
                val transitionStyle = uiOptions[UiOption.TRANSITION_STYLE]
                AnimatedContent(
                    targetState = currentTab.takeUnless(dockTabs::contains),
                    modifier = Modifier.fillMaxSize().padding(bottom = if (currentTab == MainTab.AUTH || floatingDock) 0.dp else
                        clearance).auroraBackdropSource(dockBackdrop, freezeWhile = freezeDockBackdrop),
                    transitionSpec = {
                        ru.mesh.expressive.ui.components.reMeshDepthTransition(
                            direction = if (targetState != null) 1 else -1,
                            vertical = true,
                            tuning = uiOptions.motionTuning,
                            enabled = appMotion,
                            fluid = screenFluid,
                            highContrast = screenHighContrast,
                            transitionStyle = transitionStyle
                        )
                    },
                    label = "ReMeshScreen"
                ) { tab ->
                    if (tab == null) {
                        val depthPager = appMotion && transitionStyle == 0 && screenFluid
                        val depthFactor = if (depthPager) (uiOptions.motionTuning.depth / 25f).coerceIn(.35f, 1.25f) else 0f
                        HorizontalPager(
                            state = pagerState,
                            userScrollEnabled = currentTab == pagerTab && currentTab in dockTabs && uiOptions[UiOption.DOCK_SWIPE] == 0 &&
                                (currentTab != MainTab.MARKS || marksMode != MarksViewMode.BY_DATE),
                            beyondBoundsPageCount = (dockTabs.size - 1).coerceIn(1, 3),
                            key = { dockTabs[it].name },
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            val pageTab = dockTabs[page]
                            val pageModifier = if (depthPager && depthFactor > 0f) {
                                Modifier.fillMaxSize().graphicsLayer {
                                    val offset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                                    val dist = kotlin.math.abs(offset)
                                    if (dist > .001f && dist < .999f) {
                                        val transform = ru.mesh.expressive.ui.components.pagerDepthTransform(
                                            pageOffset = offset,
                                            depthFactor = depthFactor,
                                            highContrast = screenHighContrast
                                        )
                                        scaleX = transform.scale
                                        scaleY = transform.scale
                                        translationX = size.width * transform.parallaxFraction
                                    }
                                }
                            } else Modifier.fillMaxSize()
                            // Clip each page strictly to its own slot so adjacent screens can never bleed past screen edges.
                            Box(Modifier.fillMaxSize().clipToBounds()) {
                                Box(pageModifier) {
                                    dockStateHolder.SaveableStateProvider(pageTab.name) {
                                        CompositionLocalProvider(LocalModPageActive provides (pageTab == currentTab)) {
                                            TabScreenContent(pageTab, viewModel, isMonetEnabled, onToggleMonet, active = pageTab == currentTab)
                                        }
                                    }
                                }
                            }
                        }
                    } else if (tab == MainTab.AUTH) {
                        TabScreenContent(tab, viewModel, isMonetEnabled, onToggleMonet)
                    } else {
                        // Separate keys prevent duplicate providers when the user edits the dock.
                        dockStateHolder.SaveableStateProvider("screen.${tab.name}") {
                            CompositionLocalProvider(LocalModPageActive provides (tab == currentTab)) {
                                TabScreenContent(tab, viewModel, isMonetEnabled, onToggleMonet, active = tab == currentTab)
                            }
                        }
                    }
                }

                }
                if (currentTab != MainTab.AUTH) {
                    val isHaptic = ru.mesh.expressive.ui.components.LocalHapticFeedbackEnabled.current
                    val haptic = LocalHapticFeedback.current
                    CompositionLocalProvider(
                        LocalAuroraContentBackdrop provides if (currentTab == MainTab.DASHBOARD) dockBackdrop else null,
                        ru.mesh.expressive.ui.components.LocalGlassMotionFreeze provides pagerMoving
                    ) {
                    ExpressiveFloatingDock(
                        currentTab = currentTab,
                        dockTabs = dockTabs,
                        onOpenMenu = ::openMainMenu,
                        onTabSelected = { tab ->
                            if (isHaptic) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.selectTab(tab)
                        },
                        liveTabPosition = {
                            if (currentTab in dockTabs && pagerState.currentPage in dockTabs.indices) {
                                (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                    .coerceIn(0f, (dockTabs.size - 1).toFloat())
                            } else Float.NaN
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .onSizeChanged { dockHeight = it.height }
                            .onGloballyPositioned { dockTargetRect = it.boundsInRoot() }
                    )
                    }
                }
            }
        }
        }
        }
        if (isSnowEnabled && snowOverCards && snowMode != ru.mesh.expressive.ui.components.SnowMode.HEADER && currentTab != MainTab.AUTH) {
            ru.mesh.expressive.ui.components.SnowfallOverlay(
                mode = snowMode,
                shape = snowShape,
                customCount = snowCustomCount,
                customSpeed = snowCustomSpeed,
                customWind = snowCustomWind,
                customSizeScale = snowCustomSize,
                appearance = snowAppearance,
                alphaMultiplier = 0.85f,
                modifier = Modifier.fillMaxSize()
            )
        }
        }

        if (hasModalScreen) {
            val modalScrimAlpha = (0.28f * (1f - slideFraction)).coerceIn(0f, 0.28f)
            if (modalScrimAlpha > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = modalScrimAlpha))
                )
            }
        }
        }

        val modalPredictiveModifier = if ((predictiveBackProgress > 0f || isBackCompleting) && hasModalScreen) {
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = finalClosingScale
                    scaleY = finalClosingScale
                    translationX = finalClosingOffsetX
                    translationY = finalClosingOffsetY
                    shadowElevation = with(density) { 18.dp.toPx() } * (1f - slideFraction * 0.5f)
                    shape = RoundedCornerShape(finalCornerDp)
                    clip = true
                }
        } else {
            Modifier.fillMaxSize()
        }

        AnimatedVisibility(
            visible = isCalculatorActive && calculatorSubject != null,
            enter = slideInHorizontally(
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f)
            ) { it / 4 } + fadeIn(animationSpec = spring(stiffness = 460f)),
            exit = if (isBackCompleting) {
                ExitTransition.None
            } else {
                fadeOut(animationSpec = spring(stiffness = 500f)) + scaleOut(
                    targetScale = 0.94f,
                    animationSpec = spring(stiffness = 500f)
                )
            }
        ) {
            calculatorSubject?.let { subj ->
                Box(modifier = modalPredictiveModifier) {
                    MarkCalculatorScreen(
                        subject = subj,
                        viewModel = viewModel,
                        onBack = { viewModel.closeMarkCalculator() }
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = !isCalculatorActive && isGiftSendActive,
            enter = slideInHorizontally(
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f)
            ) { it / 4 } + fadeIn(animationSpec = spring(stiffness = 460f)),
            exit = if (isBackCompleting) {
                ExitTransition.None
            } else {
                fadeOut(animationSpec = spring(stiffness = 500f)) + scaleOut(
                    targetScale = 0.94f,
                    animationSpec = spring(stiffness = 500f)
                )
            }
        ) {
            Box(modifier = modalPredictiveModifier) {
                GiftSendScreen(viewModel = viewModel)
            }
        }

        ru.mesh.expressive.ui.components.LessonDetailBottomSheet(viewModel = viewModel)
        ru.mesh.expressive.ui.components.MarkDetailBottomSheet(viewModel = viewModel)
        ru.mesh.expressive.ui.components.HomeworkDetailBottomSheet(viewModel = viewModel)
        ru.mesh.expressive.ui.components.TestExecutionWebViewDialog(viewModel = viewModel)

        if (showOnboardingGuide && currentTab != MainTab.AUTH) {
            ru.mesh.expressive.ui.components.OnboardingGuideOverlay(
                menuRect = menuTargetRect,
                profileRect = profileTargetRect,
                dockRect = dockTargetRect,
                initialUpdatesEnabled = isAutoUpdatesAndCounterEnabled,
                onUpdatesEnabledChange = { viewModel.toggleAutoUpdatesAndCounter(it) },
                onDismiss = { viewModel.completeOnboardingGuide() }
            )
        }

        availableUpdate?.let { update ->
            ru.mesh.expressive.ui.components.UpdateAvailableDialog(
                releaseInfo = update.release,
                downloadImmediately = update.downloadImmediately,
                onDismiss = viewModel::dismissUpdateDialog,
                onSkipRelease = { viewModel.skipUpdateRelease(update.release.tagName) },
                onFallbackOpenBrowser = { targetUrl ->
                    try {
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(targetUrl))
                        context.startActivity(intent)
                    } catch (_: Exception) {}
                    viewModel.dismissUpdateDialog()
                }
            )
        }

        if (isTokenRefreshing && !isTokenRefreshOverlayDismissed) {
            TokenRefreshOverlay(
                onDismiss = { viewModel.dismissTokenRefreshOverlay() }
            )
        }

        if (showReAuthDialog) {
            ReAuthDialog(
                onDismiss = { viewModel.dismissReAuthDialog() },
                onReAuth = {
                    viewModel.dismissReAuthDialog()
                    viewModel.selectTab(MainTab.AUTH)
                }
            )
        }
    }
}

private fun tabTitle(tab: MainTab): String = when (tab) {
    MainTab.DASHBOARD -> "ReMesh"
    MainTab.SCHEDULE -> "Расписание"
    MainTab.HOMEWORK -> "Задания"
    MainTab.MARKS -> "Оценки"
    MainTab.EXAMS -> "Портфолио и Экзамены"
    MainTab.PORTFOLIO -> "Портфолио и Экзамены"
    MainTab.GIFTS -> "Звезды и подарки"
    MainTab.CLASSMATES -> "Мой класс"
    MainTab.RATING -> "Рейтинг класса"
    MainTab.ATTENDANCE -> "Посещаемость и справки"
    MainTab.MEALS -> "Москвёнок и буфет"
    MainTab.TOMORROW -> "Подготовка"
    MainTab.DIARY_TOOLS -> "Инструменты"
                                        MainTab.NOTES -> "Заметки"
                                        MainTab.GLOBAL_SEARCH -> "Глобальный поиск"
    MainTab.MODS -> "Модификации"
    MainTab.SETTINGS -> "Настройки"
    MainTab.AUTH -> "Авторизация"
}

@Composable
private fun TabScreenContent(
    tab: MainTab,
    viewModel: MeshMainViewModel,
    isMonetEnabled: Boolean,
    onToggleMonet: (Boolean) -> Unit,
    active: Boolean = true
) {
    when (tab) {
        MainTab.DASHBOARD -> DashboardScreen(
            viewModel = viewModel,
            active = active,
            onNavigate = { viewModel.selectTab(it) }
        )
        MainTab.SCHEDULE -> ScheduleScreen(viewModel = viewModel, active = active)
        MainTab.HOMEWORK -> HomeworkScreen(viewModel = viewModel)
        MainTab.MARKS -> MarksScreen(viewModel = viewModel)
        MainTab.AUTH -> AuthScreen(
            viewModel = viewModel,
            onAuthSuccess = { viewModel.selectTab(MainTab.DASHBOARD) }
        )
        else -> {
            val dockPad = LocalFloatingDockClearance.current
            Box(Modifier.fillMaxSize().padding(bottom = dockPad)) {
                when (tab) {
                    MainTab.EXAMS -> PortfolioScreen(viewModel = viewModel, initialTabIndex = 3)
                    MainTab.PORTFOLIO -> PortfolioScreen(viewModel = viewModel)
                    MainTab.GIFTS -> GiftsScreen(viewModel = viewModel)
                    MainTab.CLASSMATES -> ClassmatesScreen(viewModel = viewModel)
                    MainTab.RATING -> RatingScreen(viewModel = viewModel)
                    MainTab.ATTENDANCE -> AttendanceScreen(viewModel = viewModel)
                    MainTab.MEALS -> MealsScreen(viewModel = viewModel)
                    MainTab.TOMORROW -> TomorrowBrief(viewModel, acceptTarget = active)
                    MainTab.DIARY_TOOLS -> DiaryToolsScreen(viewModel)
                    MainTab.NOTES -> ru.mesh.expressive.ui.components.PersonalNotesList(viewModel)
                    MainTab.GLOBAL_SEARCH -> DiarySearch(viewModel)
                    MainTab.MODS -> ReMeshModsScreen(viewModel = viewModel, onNavigate = { viewModel.selectTab(it) })
                    MainTab.SETTINGS -> SettingsScreen(
                        viewModel = viewModel,
                        isMonetEnabled = isMonetEnabled,
                        onToggleMonet = onToggleMonet,
                        onNavigateToAuth = { viewModel.selectTab(MainTab.AUTH) }
                    )
                    else -> Unit
                }
            }
        }
    }
}

@Composable
fun DrawerMenuItem(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    NavigationDrawerItem(
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        label = {
            Text(
                text = label,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1
            )
        },
        selected = isSelected,
        onClick = onClick,
        modifier = modifier.padding(horizontal = 12.dp, vertical = 2.dp),
        shape = MaterialTheme.shapes.medium,
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    )
}

private fun dockIcon(tab: MainTab): ImageVector = when (tab) {
    MainTab.DASHBOARD -> ReMeshIcons.Home
    MainTab.SCHEDULE -> ReMeshIcons.CalendarToday
    MainTab.TOMORROW -> ReMeshIcons.EventAvailable
    MainTab.HOMEWORK -> ReMeshIcons.EditNote
    MainTab.MARKS -> ReMeshIcons.Grade
    MainTab.DIARY_TOOLS, MainTab.GLOBAL_SEARCH -> ReMeshIcons.Search
    MainTab.NOTES -> ReMeshIcons.EditNote
    MainTab.ATTENDANCE -> ReMeshIcons.CheckCircle
    MainTab.PORTFOLIO -> ReMeshIcons.MilitaryTech
    MainTab.MEALS -> ReMeshIcons.Restaurant
    MainTab.MODS -> ReMeshIcons.Widgets
    MainTab.SETTINGS -> ReMeshIcons.Settings
    else -> ReMeshIcons.MoreHoriz
}

@Composable
fun ExpressiveFloatingDock(
    currentTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
    onOpenMenu: (() -> Unit)? = null,
    dockTabs: List<MainTab> = defaultDockTabs,
    liveTabPosition: (() -> Float)? = null
) {
    val tabs = remember(dockTabs) { dockTabs.map { Triple(it, dockIcon(it), dockLabels.getValue(it)) } }
    val uiOptions = LocalUiCustomization.current
    val dockHighContrast = uiOptions[UiOption.HIGH_CONTRAST] == 1
    val modSkin = if (dockHighContrast) null else ru.mesh.expressive.ui.components.LocalModSkin.current
    val resolvedDock = modSkin?.resolvedDock
    val panelStyle = uiOptions[UiOption.DOCK_APPEARANCE]
    val dockShape = resolvedDock?.shape ?: when (panelStyle) {
        1 -> androidx.compose.ui.graphics.RectangleShape
        2 -> uiOptions.radius?.let { r -> remember(r) { RoundedCornerShape(r.dp) } } ?: MaterialTheme.shapes.extraLarge
        3 -> DefaultDockPillShape
        else -> MaterialTheme.shapes.extraLarge
    }
    val labels = if (panelStyle == 5) 2 else uiOptions[UiOption.DOCK_LABELS]
    val horizontal = when (panelStyle) { 1 -> 0.dp; 3 -> 28.dp; else -> 10.dp }
    val minHeight = if (panelStyle == 3 || panelStyle == 5) 50.dp else 58.dp
    val colors = MaterialTheme.colorScheme
    val glass = LocalMeshGlass.current || panelStyle == 4
    val baseTrack = if (glass && uiOptions.allowsGlassEffects) rememberGlassTrack() else null
    val modActiveColor = resolvedDock?.activeColor
    val modInactiveColor = resolvedDock?.inactiveColor
    val modLensColor = resolvedDock?.lensColor
    val modContainerColor = resolvedDock?.containerColor
    val track = remember(baseTrack, modContainerColor, modActiveColor, modInactiveColor, modLensColor) {
        baseTrack?.copy(
            base = modContainerColor ?: baseTrack.base,
            ink = modActiveColor ?: baseTrack.ink,
            inactive = modInactiveColor ?: baseTrack.inactive,
            lens = modLensColor ?: baseTrack.lens
        )
    }
    val fill = modContainerColor ?: track?.base ?: if (LocalMeshGlass.current) colors.background else colors.surface
    val passive = modInactiveColor ?: track?.inactive ?: colors.onSurfaceVariant
    val requested = if (glass) uiOptions.glassAlpha(UiOption.GLASS_DOCK, LocalMeshGlassOpacity.current) else 1f
    val wallpaper = LocalHasWallpaper.current
    val behindContent = wallpaper || LocalAuroraContentBackdrop.current != null
    val alpha = resolvedDock?.alpha ?: remember(fill, passive, uiOptions, requested, behindContent) {
        uiOptions.readingAlpha(fill, passive, requested, behindContent)
    }
    val dockModBorder = resolvedDock?.border
    Surface(
        modifier = modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = horizontal, vertical = 4.dp)
            .reactiveGlass(dockShape, enabled = glass, refract = false)
            .auroraGlass(dockShape, enabled = glass, raised = true, rim = dockModBorder == null && uiOptions[UiOption.OUTLINE] != 2)
            .applyComponentModAgsl(modSkin?.dockAgsl),
        shape = dockShape,
        color = fill.copy(alpha = alpha),
        shadowElevation = if (glass) 8.dp else 0.dp,
        border = dockModBorder ?: if (glass && !dockHighContrast) null
            else androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 3.dp)) {
            val names = tabs.map { it.third } + if (onOpenMenu != null) listOf("Ещё") else emptyList()
            val active = tabs.indexOfFirst { it.first == currentTab }.let {
                if (it < 0 && onOpenMenu != null) tabs.size else it
            }
            val density = LocalDensity.current
            val style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            val required = remember(names, measurer, style, density) {
                names.map { measurer.measure(it, style).size.width / density.density }
            }
            val plan = sizeDock(labels, required, active, maxWidth.value, density.fontScale)
            val motion = reMeshMotionEnabled()
            val minWidth = (names.size * 48).dp
            val row = if (maxWidth < minWidth) Modifier.horizontalScroll(rememberScrollState()).width(minWidth)
                else Modifier.fillMaxWidth()
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val lens = glassSelection(track, active, names.size, livePosition = liveTabPosition)
                Row(row.heightIn(min = minHeight).selectableGroup().then(lens?.indicator ?: Modifier),
                    verticalAlignment = Alignment.CenterVertically) {
                    names.forEachIndexed { index, label ->
                        val tab = tabs.getOrNull(index)
                        key(tab?.first) {
                            val width by animateFloatAsState(plan.widths[index],
                                animationSpec = reMeshTween(240, motion && plan.labels == 3), label = "dockWidth")
                            ReMeshDockItem(
                                selected = index == active,
                                image = tab?.second ?: ReMeshIcons.MoreHoriz,
                                label = label,
                                labels = plan.labels,
                                modifier = Modifier.weight(width).then(lens?.slot(index) ?: Modifier),
                                track = track,
                                activeColorOverride = modActiveColor,
                                inactiveColorOverride = modInactiveColor,
                                lensColorOverride = modLensColor
                            ) {
                                if (tab == null) onOpenMenu?.invoke() else onTabSelected(tab.first)
                            }
                        }
                    }
                }
                if (plan.separateCaption && active in names.indices) {
                    Text(
                        names[active],
                        style = style,
                        color = track?.ink ?: colors.onSurface,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp).clearAndSetSemantics {}
                    )
                }
            }
        }
    }
}

@Composable
private fun ReMeshDockItem(
    selected: Boolean, image: ImageVector, label: String, labels: Int, modifier: Modifier,
    track: GlassTrack?,
    activeColorOverride: Color? = null,
    inactiveColorOverride: Color? = null,
    lensColorOverride: Color? = null,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val tuning = LocalUiCustomization.current.motionTuning
    val showLabel = labels == 0 || (labels == 1 && selected)
    val iconScale by animateFloatAsState(if (selected) 1.10f else 1f,
        animationSpec = ru.mesh.expressive.ui.components.reMeshSpring(tuning, reMeshMotionEnabled(), fallbackDuration = 205), label = "dockIconScale")
    val liquid = track != null
    val selectedInk = activeColorOverride ?: track?.ink ?: colors.onPrimaryContainer
    val inactiveInk = inactiveColorOverride ?: track?.inactive ?: colors.onSurfaceVariant
    val labelInk = when {
        liquid -> if (selected) selectedInk else inactiveInk
        selected -> activeColorOverride ?: colors.onSurface
        else -> inactiveColorOverride ?: colors.onSurfaceVariant
    }
    val activePill = lensColorOverride ?: colors.primaryContainer
    val indicator = if (liquid) Color.Transparent else androidx.compose.animation.animateColorAsState(
        if (selected) activePill else Color.Transparent,
        animationSpec = reMeshTween(205, reMeshMotionEnabled()), label = "dockIndicator"
    ).value
    val press = remember { MutableInteractionSource() }
    val height = if (liquid && labels in 0..1) 56.dp else 48.dp
    val interactive = modifier.heightIn(min = height).clip(MaterialTheme.shapes.medium)
        .selectable(selected = selected, interactionSource = press, indication = androidx.compose.foundation.LocalIndication.current, role = Role.Tab, onClick = onClick)
        .reMeshPress(press, .93f, MaterialTheme.shapes.medium, colors.primary)
    if (labels == 3) {
        Row(interactive.padding(2.dp).background(indicator, CircleShape).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(image, if (selected) null else label, Modifier.size(22.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                tint = if (selected) selectedInk else inactiveInk)
            AnimatedVisibility(visible = selected, enter = if (reMeshMotionEnabled()) fadeIn(reMeshTween(180)) + expandHorizontally(reMeshTween(220)) else EnterTransition.None,
                exit = if (reMeshMotionEnabled()) fadeOut(reMeshTween(100)) + shrinkHorizontally(reMeshTween(180)) else ExitTransition.None) {
                Text(label, Modifier.padding(start = 4.dp).fillMaxWidth(), style = MaterialTheme.typography.labelSmall,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = selectedInk, fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
        return
    }
    Column(
        if (liquid && showLabel) interactive.padding(vertical = 6.dp) else interactive,
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.widthIn(min = 42.dp).height(if (liquid) 26.dp else 29.dp).background(indicator, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
            Icon(image, if (showLabel) null else label, Modifier.size(22.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                tint = if (selected) selectedInk else inactiveInk)
        }
        if (showLabel) Text(label, Modifier.fillMaxWidth().padding(horizontal = 2.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = labelInk,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        else if (liquid && selected) {
            Spacer(Modifier.height(3.dp))
            Box(Modifier.size(width = 14.dp, height = 2.5.dp).clip(CircleShape).background(selectedInk.copy(alpha = 0.85f)))
        }
    }

}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, widthDp = 412, heightDp = 390)
@Composable
fun ExpressiveDockRedesignPreview() {
    val greenMonet = darkColorScheme(
        primary = Color(0xFF8CD6A4),
        onPrimary = Color(0xFF00391D),
        primaryContainer = Color(0xFF0A522D),
        onPrimaryContainer = Color(0xFFA7F3BF),
        secondaryContainer = Color(0xFF284D37),
        onSecondaryContainer = Color(0xFFC6EBD0),
        background = Color(0xFF111411),
        surface = Color(0xFF111411),
        onSurface = Color(0xFFE1E3DF),
        onSurfaceVariant = Color(0xFFC1C9C0),
        surfaceContainer = Color(0xFF1D211D),
        surfaceContainerHigh = Color(0xFF232823),
        surfaceContainerHighest = Color(0xFF2F352F),
        outlineVariant = Color(0xFF414942),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005)
    )
    MaterialTheme(colorScheme = greenMonet) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Вариант 1: M3 Expressive Expanding Pill Dock
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Вариант 1: Капсула с раскрытием активного таба",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(62.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = 6.dp,
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.height(46.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(ReMeshIcons.CalendarToday, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                                    Text("Расписание", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                            IconButton(onClick = {}) {
                                Icon(ReMeshIcons.Home, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Box {
                                IconButton(onClick = {}) {
                                    Icon(ReMeshIcons.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 8.dp, end = 8.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                            IconButton(onClick = {}) {
                                Icon(ReMeshIcons.Grade, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                // Вариант 2: Сбалансированная капсула (все подписи)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Вариант 2: Сбалансированная капсула (все подписи)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(68.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = 6.dp,
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val items = listOf(
                                Triple("Главная", ReMeshIcons.Home, false),
                                Triple("Уроки", ReMeshIcons.CalendarToday, true),
                                Triple("ДЗ", ReMeshIcons.EditNote, false),
                                Triple("Оценки", ReMeshIcons.Grade, false)
                            )
                            items.forEach { (label, icon, active) ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .height(30.dp)
                                            .width(56.dp)
                                            .clip(CircleShape)
                                            .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Вариант 3: M3 Expressive Morphing Connected Dock (без общей оболочки, зазор 4dp, морфинг углов и цвета)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Вариант 3: M3 Connected Morphing Dock (сегменты + бейджи)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Главная (внешний левый край 28dp, внутренний 12dp)
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 12.dp, bottomEnd = 12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(ReMeshIcons.Home, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                            }
                        }
                        // Активный таб — полная пилюля в primary + onPrimary (расширенный)
                        Surface(
                            modifier = Modifier
                                .weight(2.1f)
                                .fillMaxHeight(),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 4.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(ReMeshIcons.CalendarToday, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Уроки", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1)
                            }
                        }
                        // Задания (внутренний 12dp + бейдж)
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(ReMeshIcons.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 8.dp, end = 10.dp)
                                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                        Text("3", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onError)
                                    }
                                }
                            }
                        }
                        // Оценки (внешний правый край 28dp, внутренний 12dp)
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp, topEnd = 28.dp, bottomEnd = 28.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(ReMeshIcons.Grade, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
