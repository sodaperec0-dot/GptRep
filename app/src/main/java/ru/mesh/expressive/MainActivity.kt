package ru.mesh.expressive

import ru.mesh.expressive.ui.icons.ReMeshIcons
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ru.mesh.expressive.ui.screens.StabilizedSocialScreen
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import kotlin.math.roundToInt
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.border
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.repository.MeshRepository
import ru.mesh.expressive.ui.components.TokenRefreshOverlay
import ru.mesh.expressive.ui.components.ReAuthDialog

import ru.mesh.expressive.ui.components.reMeshMotionEnabled
import ru.mesh.expressive.ui.components.reMeshTween
import ru.mesh.expressive.ui.screens.*
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import androidx.compose.ui.unit.Density
import ru.mesh.expressive.ui.components.meshGlassBackdrop
import ru.mesh.expressive.ui.layout.decodeDockTabs
import ru.mesh.expressive.ui.layout.defaultDockTabs
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MainTab
import ru.mesh.expressive.ui.viewmodel.MarksViewMode
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

class MainActivity : ComponentActivity() {
    private var viewModelRef: MeshMainViewModel? = null

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: android.content.Intent?) {
        val vm = viewModelRef ?: return
        if (intent?.getBooleanExtra("mesh_open_study_notes", false) == true) {
            intent.removeExtra("mesh_open_study_notes")
            vm.openDiaryTools(2)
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
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val sessionManager = SessionManager(applicationContext)
        val repository = MeshRepository(sessionManager)

        val imageLoader = coil.ImageLoader.Builder(this)
            .components {
                if (android.os.Build.VERSION.SDK_INT >= 28) {
                    add(coil.decode.ImageDecoderDecoder.Factory())
                } else {
                    add(coil.decode.GifDecoder.Factory())
                }
            }
            .memoryCache {
                coil.memory.MemoryCache.Builder(this)
                    .maxSizePercent(0.35)
                    .build()
            }
            .diskCache {
                coil.disk.DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
        coil.Coil.setImageLoader(imageLoader)

        setContent {
            var isMonetEnabled by remember { mutableStateOf(sessionManager.isMonetEnabled) }
            val mainViewModel: MeshMainViewModel = viewModel(
                factory = MeshMainViewModel.Factory(repository, sessionManager)
            )
            viewModelRef = mainViewModel
            LaunchedEffect(Unit) {
                handleDeepLink(intent)
            }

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

            val customization by mainViewModel.uiCustomization.collectAsState()
            val hasLaunchDestination = remember {
                intent?.getBooleanExtra("mesh_open_tomorrow", false) == true ||
                    intent?.getBooleanExtra("mesh_open_study_notes", false) == true
            }
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalUiCustomization provides customization,
                LocalDensity provides Density(density.density, density.fontScale * customization.fontScale)
            ) {
                MeshExpressiveTheme(
                    darkTheme = useDarkTheme,
                    dynamicColor = isMonetEnabled,
                    amoledDark = isAmoledDark,
                    classicStyle = classicUiEnabled,
                    preferredGlassOpacity = glassOpacity,
                    glassStyle = glassUiEnabled && !(isAmoledDark && useDarkTheme),
                    customCss = meshThemeCss
                ) {
                    CompositionLocalProvider(
                        ru.mesh.expressive.ui.components.LocalSpringPhysicsEnabled provides enableSpringPhysics,
                        ru.mesh.expressive.ui.components.LocalHapticFeedbackEnabled provides hapticFeedbackEnabled
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background
                        ) {
                            MeshMainApp(
                                viewModel = mainViewModel,
                                isMonetEnabled = isMonetEnabled,
                                useSavedStartTab = !hasLaunchDestination,
                                onToggleMonet = {
                                    isMonetEnabled = it
                                    sessionManager.isMonetEnabled = it
                                }
                            )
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
    onToggleMonet: (Boolean) -> Unit,
    useSavedStartTab: Boolean = true
) {
    val currentTab by viewModel.currentTab.collectAsState()
    var socialOpen by remember { mutableStateOf(false) }
    if (socialOpen) StabilizedSocialScreen(viewModel.sessionManager, BuildConfig.DEBUG && !viewModel.isLoggedIn) {
        socialOpen = false
    }
    val marksMode by viewModel.marksViewMode.collectAsState()
    val isGiftSendActive by viewModel.isGiftSendActive.collectAsState()
    val calculatorSubject by viewModel.calculatorSubject.collectAsState()
    val isCalculatorActive = calculatorSubject != null
    val hasModalScreen = isCalculatorActive || isGiftSendActive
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
    var lastBreakOpened by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(updateLifecycleOwner, useSavedStartTab) {
        if (!useSavedStartTab) return@LaunchedEffect
        updateLifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            kotlinx.coroutines.delay(150)
            val startingTab = viewModel.currentTab.value
            if (startingTab == MainTab.AUTH || viewModel.selectedLessonForDetails.value != null ||
                viewModel.selectedHomeworkForDetails.value != null || viewModel.calculatorSubject.value != null) return@repeatOnLifecycle
            val schedule = kotlinx.coroutines.withTimeoutOrNull(2500) {
                viewModel.scheduleToday.first { it.isNotEmpty() }
            }.orEmpty()
            val now = java.time.LocalDateTime.now()
            val today = now.toLocalDate().toString()
            val pause = ru.mesh.expressive.util.currentLessonBreak(
                schedule.filter { it.date.isBlank() || it.date.substringBefore('T') == today },
                now.toLocalTime()
            )
            if (pause != null && viewModel.currentTab.value == startingTab) {
                val key = "$today:${pause.lesson.id}:${pause.lesson.startTime}"
                if (key != lastBreakOpened) {
                    lastBreakOpened = key
                    viewModel.selectTab(MainTab.DASHBOARD)
                }
            }
        }
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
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
    val pagerState = key(dockTabs) {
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
    val profile by viewModel.studentProfile.collectAsState()
    val reminderContext = LocalContext.current.applicationContext
    val widgetSchedule by viewModel.weekSchedule.collectAsState()
    val widgetOptions by viewModel.uiCustomization.collectAsState()
    LaunchedEffect(widgetSchedule, widgetOptions, profile.id, currentTab == MainTab.AUTH) {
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

    LaunchedEffect(Unit) {
        if (!useSavedStartTab) return@LaunchedEffect
        val savedTabStr = viewModel.sessionManager.startTab
        val savedTab = try { MainTab.valueOf(savedTabStr) } catch (_: Exception) { MainTab.DASHBOARD }
        if (savedTab != MainTab.DASHBOARD) {
            viewModel.selectTab(savedTab)
        }
    }

    val appMotion = reMeshMotionEnabled()
    var pagerTab by remember(pagerState) { mutableStateOf(currentTab) }
    LaunchedEffect(currentTab, pagerState) {
        val targetIndex = dockTabs.indexOf(currentTab)
        if (targetIndex >= 0 && pagerState.settledPage != targetIndex) {
            if (appMotion && pagerTab in dockTabs) {
                pagerState.animateScrollToPage(targetIndex, animationSpec = reMeshTween(260))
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
            DrawerEntry(MainTab.CLASSMATES, "Мой класс", ReMeshIcons.Groups)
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
            DrawerEntry(MainTab.SETTINGS, "Настройки", ReMeshIcons.Settings),
            DrawerEntry(MainTab.AUTH, if (viewModel.isLoggedIn) "Сменить аккаунт" else "Вход mos.ru", ReMeshIcons.AccountCircle)
        )
    }

    val allScrubEntries = remember(schoolServices, achievementServices, systemServices) {
        schoolServices + achievementServices + systemServices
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
                            onToggleMonet = onToggleMonet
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
            gesturesEnabled = !isScrubbing,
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
        val isSnowEnabled by viewModel.isSnowEnabled.collectAsState()
        val snowModeKey by viewModel.snowMode.collectAsState()
        val snowOverCards by viewModel.snowOverCards.collectAsState()
        val snowShapeKey by viewModel.snowShape.collectAsState()
        val snowCustomCount by viewModel.snowCustomCount.collectAsState()
        val snowCustomSpeed by viewModel.snowCustomSpeed.collectAsState()
        val snowCustomWind by viewModel.snowCustomWind.collectAsState()
        val snowCustomSize by viewModel.snowCustomSize.collectAsState()
        val snowMode = remember(snowModeKey) { ru.mesh.expressive.ui.components.SnowMode.fromKey(snowModeKey) }
        val snowShape = remember(snowShapeKey) { ru.mesh.expressive.ui.components.SnowShape.fromKey(snowShapeKey) }

        Scaffold(
            topBar = {
                if (currentTab != MainTab.AUTH) {
                    Surface(
                        shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = if (LocalMeshGlass.current) LocalMeshGlassOpacity.current else 1f),
                        shadowElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (isSnowEnabled && (snowMode == ru.mesh.expressive.ui.components.SnowMode.HEADER || !snowOverCards)) {
                                ru.mesh.expressive.ui.components.SnowfallOverlay(
                                    mode = snowMode,
                                    shape = snowShape,
                                    customCount = snowCustomCount,
                                    customSpeed = snowCustomSpeed,
                                    customWind = snowCustomWind,
                                    customSizeScale = snowCustomSize,
                                    modifier = Modifier.matchParentSize()
                                )
                            }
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
                                        MainTab.TOMORROW -> "Завтра"
                                        MainTab.DIARY_TOOLS -> "Инструменты"
                                        MainTab.SETTINGS -> "Настройки"
                                        MainTab.AUTH -> "Авторизация"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleLarge
                                )
                            },
                            navigationIcon = {
                                IconButton(
                                    onClick = { coroutineScope.launch { drawerState.open() } },
                                    modifier = Modifier.onGloballyPositioned { menuTargetRect = it.boundsInRoot() }
                                ) {
                                    Icon(ReMeshIcons.Menu, contentDescription = "Меню")
                                }
                            },
                            actions = {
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

                                if (currentTab != MainTab.DIARY_TOOLS) {
                                    IconButton(onClick = { viewModel.openDiaryTools(0) }) {
                                        Icon(ReMeshIcons.Search, contentDescription = "Поиск и учебные инструменты")
                                    }
                                }
                                IconButton(
                                    onClick = { socialOpen = true },
                                    modifier = Modifier.semantics { contentDescription = "Мой профиль" }
                                        .onGloballyPositioned { profileTargetRect = it.boundsInRoot() }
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
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent
                            )
                        )
                        }
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { paddingValues ->
            val topPad = if (currentTab == MainTab.AUTH) 0.dp else paddingValues.calculateTopPadding()
            val uiOptions = LocalUiCustomization.current
            val glass = LocalMeshGlass.current
            val glassMotion = glass && uiOptions[UiOption.GLASS_MOTION] != 2 && ru.mesh.expressive.ui.components.LocalSpringPhysicsEnabled.current &&
                android.animation.ValueAnimator.areAnimatorsEnabled()
            val glassBackdrop = if (glass && currentTab != MainTab.AUTH) Modifier.meshGlassBackdrop(glassMotion, uiOptions.glassSpeed, uiOptions.glassStrength) else Modifier
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPad)
                    .then(glassBackdrop)
            ) {
                if (isSnowEnabled && !snowOverCards && snowMode != ru.mesh.expressive.ui.components.SnowMode.HEADER && currentTab != MainTab.AUTH) {
                    ru.mesh.expressive.ui.components.SnowfallOverlay(
                        mode = snowMode,
                        shape = snowShape,
                        customCount = snowCustomCount,
                        customSpeed = snowCustomSpeed,
                        customWind = snowCustomWind,
                        customSizeScale = snowCustomSize,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                var dockHeight by remember { mutableIntStateOf(0) }
                AnimatedContent(
                    targetState = currentTab.takeUnless(dockTabs::contains),
                    modifier = Modifier.fillMaxSize().padding(bottom = if (currentTab == MainTab.AUTH) 0.dp else
                        with(density) { dockHeight.toDp() }),
                    transitionSpec = {
                        if (appMotion) {
                            val distance = if (glassMotion) 16.dp else 10.dp
                            val offset = with(density) { distance.roundToPx() }
                            (fadeIn(reMeshTween(230)) + slideInVertically(reMeshTween(270)) { offset }) togetherWith
                                fadeOut(reMeshTween(155))
                        } else {
                            EnterTransition.None togetherWith ExitTransition.None
                        }
                    },
                    label = "ReMeshScreen"
                ) { tab ->
                    if (tab == null) {
                        HorizontalPager(
                            state = pagerState,
                            userScrollEnabled = currentTab == pagerTab && currentTab in dockTabs && uiOptions[UiOption.DOCK_SWIPE] == 0 &&
                                (currentTab != MainTab.MARKS || marksMode != MarksViewMode.BY_DATE),
                            beyondBoundsPageCount = 1,
                            key = { dockTabs[it].name },
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            TabScreenContent(dockTabs[page], viewModel, isMonetEnabled, onToggleMonet)
                        }
                    } else {
                        TabScreenContent(tab, viewModel, isMonetEnabled, onToggleMonet)
                    }
                }

                if (currentTab != MainTab.AUTH) {
                    val isHaptic = ru.mesh.expressive.ui.components.LocalHapticFeedbackEnabled.current
                    val haptic = LocalHapticFeedback.current
                    ExpressiveFloatingDock(
                        currentTab = currentTab,
                        dockTabs = dockTabs,
                        onOpenMenu = { coroutineScope.launch { drawerState.open() } },
                        onTabSelected = { tab ->
                            if (isHaptic) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.selectTab(tab)
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .onSizeChanged { dockHeight = it.height }
                            .onGloballyPositioned { dockTargetRect = it.boundsInRoot() }
                    )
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
                alphaMultiplier = 0.45f,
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

        availableUpdate?.let { release ->
            ru.mesh.expressive.ui.components.UpdateAvailableDialog(
                releaseInfo = release,
                onDismiss = { viewModel.dismissUpdateDialog(skipThisVersion = true) },
                onFallbackOpenBrowser = { targetUrl ->
                    try {
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(targetUrl))
                        context.startActivity(intent)
                    } catch (_: Exception) {}
                    viewModel.dismissUpdateDialog(skipThisVersion = false)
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
    MainTab.TOMORROW -> "Завтра"
    MainTab.DIARY_TOOLS -> "Инструменты"
    MainTab.SETTINGS -> "Настройки"
    MainTab.AUTH -> "Авторизация"
}

@Composable
private fun TabScreenContent(
    tab: MainTab,
    viewModel: MeshMainViewModel,
    isMonetEnabled: Boolean,
    onToggleMonet: (Boolean) -> Unit
) {
    when (tab) {
        MainTab.DASHBOARD -> DashboardScreen(
            viewModel = viewModel,
            onNavigate = { viewModel.selectTab(it) }
        )
        MainTab.SCHEDULE -> ScheduleScreen(viewModel = viewModel)
        MainTab.HOMEWORK -> HomeworkScreen(viewModel = viewModel)
        MainTab.MARKS -> MarksScreen(viewModel = viewModel)
        MainTab.EXAMS -> PortfolioScreen(viewModel = viewModel, initialTabIndex = 3)
        MainTab.PORTFOLIO -> PortfolioScreen(viewModel = viewModel)
        MainTab.GIFTS -> GiftsScreen(viewModel = viewModel)
        MainTab.CLASSMATES -> ClassmatesScreen(viewModel = viewModel)
        MainTab.RATING -> RatingScreen(viewModel = viewModel)
        MainTab.ATTENDANCE -> AttendanceScreen(viewModel = viewModel)
        MainTab.MEALS -> MealsScreen(viewModel = viewModel)
        MainTab.AUTH -> AuthScreen(
            viewModel = viewModel,
            onAuthSuccess = { viewModel.selectTab(MainTab.DASHBOARD) }
        )
        MainTab.TOMORROW -> TomorrowBrief(viewModel)
        MainTab.DIARY_TOOLS -> DiaryToolsScreen(viewModel)
        MainTab.SETTINGS -> SettingsScreen(
            viewModel = viewModel,
            isMonetEnabled = isMonetEnabled,
            onToggleMonet = onToggleMonet,
            onNavigateToAuth = { viewModel.selectTab(MainTab.AUTH) }
        )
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
    MainTab.DIARY_TOOLS -> ReMeshIcons.Search
    MainTab.ATTENDANCE -> ReMeshIcons.CheckCircle
    MainTab.PORTFOLIO -> ReMeshIcons.MilitaryTech
    MainTab.MEALS -> ReMeshIcons.Restaurant
    MainTab.SETTINGS -> ReMeshIcons.Settings
    else -> ReMeshIcons.MoreHoriz
}

@Composable
fun ExpressiveFloatingDock(
    currentTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
    onOpenMenu: (() -> Unit)? = null,
    dockTabs: List<MainTab> = defaultDockTabs
) {
    val tabs = remember(dockTabs) { dockTabs.map { Triple(it, dockIcon(it), dockLabels.getValue(it)) } }
    val uiOptions = LocalUiCustomization.current
    val panelStyle = uiOptions[UiOption.DOCK_APPEARANCE]
    val dockShape = if (panelStyle == 1) MaterialTheme.shapes.medium else MaterialTheme.shapes.extraLarge
    val labels = uiOptions[UiOption.DOCK_LABELS]
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 4.dp),
        shape = dockShape,
        color = colors.surface.copy(alpha = if (LocalMeshGlass.current && panelStyle != 2) LocalMeshGlassOpacity.current else 1f),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 58.dp).selectableGroup().padding(horizontal = 5.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { (tab, image, label) ->
                ReMeshDockItem(currentTab == tab, image, label, labels, Modifier.weight(1f)) { onTabSelected(tab) }
            }
            if (onOpenMenu != null) {
                ReMeshDockItem(tabs.none { it.first == currentTab }, ReMeshIcons.MoreHoriz, "Ещё", labels, Modifier.weight(1f), onOpenMenu)
            }
        }
    }
}

@Composable
private fun ReMeshDockItem(selected: Boolean, image: ImageVector, label: String, labels: Int, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val showLabel = labels == 0 || (labels == 1 && selected)
    val iconScale by animateFloatAsState(if (selected) 1.06f else 1f,
        animationSpec = reMeshTween(205, reMeshMotionEnabled()), label = "dockIconScale")
    val indicator by androidx.compose.animation.animateColorAsState(
        if (selected) colors.primaryContainer else Color.Transparent,
        animationSpec = reMeshTween(205, reMeshMotionEnabled()), label = "dockIndicator"
    )
    Column(
        modifier.heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium).selectable(selected, role = Role.Tab, onClick = onClick),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.widthIn(min = 42.dp).height(29.dp).background(indicator, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
            Icon(image, if (showLabel) null else label, Modifier.size(22.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
        }
        if (showLabel) Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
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
