package ru.mesh.expressive.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

import ru.mesh.expressive.shared.SnowConfiguration
import ru.mesh.expressive.shared.SnowProfile
import ru.mesh.expressive.shared.SnowPhysics
import ru.mesh.expressive.shared.SnowParticleShape
import ru.mesh.expressive.shared.SnowAppearance
import ru.mesh.expressive.BuildConfig
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.model.*
import ru.mesh.expressive.util.remoteLessonId
import ru.mesh.expressive.util.LessonPhotoTarget
import ru.mesh.expressive.util.withStagedPhoto
import ru.mesh.expressive.util.resolveHomeworkLesson
import ru.mesh.expressive.data.remote.GitHubReleaseInfo
import ru.mesh.expressive.data.remote.GitHubUpdateManager
import ru.mesh.expressive.data.remote.isNewerRelease
import ru.mesh.expressive.data.repository.AutoCompleteResult
import ru.mesh.expressive.data.repository.MeshRepository

enum class MainTab {
    DASHBOARD, SCHEDULE, HOMEWORK, MARKS, EXAMS, GIFTS, RATING, CLASSMATES, ATTENDANCE, MEALS, PORTFOLIO, DIARY_TOOLS, GLOBAL_SEARCH, NOTES, TOMORROW, MODS, SETTINGS, AUTH
}

enum class DashboardDay {
    TODAY, TOMORROW, NEXT
}

enum class MarksViewMode {
    BY_SUBJECT, BY_DATE
}

enum class RatingPeriodMode(val title: String) {
    YEAR("За год"),
    SEMESTER("За полугодие"),
    MONTH("За месяц")
}

internal data class UpdatePrompt(val release: GitHubReleaseInfo, val downloadImmediately: Boolean = false)

internal data class ReleaseCatalogState(
    val latest: GitHubReleaseInfo? = null,
    val history: List<GitHubReleaseInfo> = emptyList(),
    val checking: Boolean = false,
    val latestFailed: Boolean = false,
    val historyFailed: Boolean = false
)

class MeshMainViewModel(
    val repository: MeshRepository,
    val sessionManager: SessionManager
) : ViewModel() {

    // Cancel outstanding UI continuations as a group without cancelling appearance or update checks.
    private fun newDiaryScope() = CoroutineScope(
        viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job])
    )
    private var diaryScope = newDiaryScope()
    internal val changingAccount = MutableStateFlow(false)

    private suspend fun drainDiaryScope() {
        val old = diaryScope
        old.coroutineContext[Job]?.cancelAndJoin()
        diaryScope = newDiaryScope()
    }

    private val _currentTab = MutableStateFlow(
        if (sessionManager.isLoggedIn) MainTab.DASHBOARD else MainTab.AUTH
    )
    val currentTab: StateFlow<MainTab> = _currentTab.asStateFlow()

    internal val noteTarget = MutableStateFlow<String?>(null)
    internal val settingTarget = MutableStateFlow<String?>(null)
    internal val diaryToolPage = MutableStateFlow(0)
    internal val studyNotesRevision = MutableStateFlow(0)
    internal val linkedChildren = repository.linkedChildren
    internal val diaryUnavailable = repository.diaryUnavailable
    internal val verifiedOwnDiary = repository.verifiedOwnDiary
    internal val switchingChild = MutableStateFlow(false)
    internal val familySwitchError = MutableStateFlow("")

    internal fun switchFamilyChild(id: Long) {
        if (switchingChild.value || changingAccount.value || id == sessionManager.studentId) return
        if (_isRefreshing.value || _isTokenRefreshing.value || _isDownloadingFile.value || _isAttachmentUploading.value || _isUploadingWorkPhoto.value || _isAutoCompleting.value) {
            familySwitchError.value = "Дождитесь завершения загрузки и повторите переключение."
            return
        }
        val previousStudent = sessionManager.studentId
        switchingChild.value = true
        familySwitchError.value = ""
        viewModelScope.launch {
            try {
                closeDiaryDetails()
                if (!repository.switchFamilyChild(id)) {
                    familySwitchError.value = "Не удалось подтвердить ребёнка или дневник занят. Повторите попытку."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                familySwitchError.value = "Не удалось обновить дневник ребёнка."
            } finally {
                if (sessionManager.studentId != previousStudent) {
                    drainDiaryScope()
                    resetDiaryViews(MainTab.DASHBOARD)
                }
                switchingChild.value = false
            }
        }
    }

    internal val scheduleTarget = MutableStateFlow<ru.mesh.expressive.util.ScheduleTarget?>(null)
    internal val preparationTarget = MutableStateFlow<String?>(null)

    internal fun showDiaryNotification(tabName: String, owner: String?, markKey: String): Boolean {
        if (switchingChild.value || changingAccount.value || owner == null) return false
        val tab = ru.mesh.expressive.util.notificationTab(owner, sessionManager.navigationOwner, tabName) ?: return false
        closeDiaryDetails()
        selectTab(tab)
        if (tab == MainTab.MARKS && markKey.isNotBlank()) {
            val marks = subjectSummaries.value.flatMap { it.marks }
            ru.mesh.expressive.util.findNotificationMark(owner, markKey, marks)?.let { openMarkDetails(it) }
        }
        return true
    }

    internal fun openPreparationOn(date: java.time.LocalDate) {
        if (changingAccount.value || switchingChild.value) return
        preparationTarget.value = date.toString()
        selectTab(MainTab.TOMORROW)
    }

    internal fun openScheduleOn(date: java.time.LocalDate, week: Boolean = false) {
        if (changingAccount.value || switchingChild.value) return
        scheduleTarget.value = ru.mesh.expressive.util.ScheduleTarget(date, week)
        selectTab(MainTab.SCHEDULE)
    }

    internal fun showWidgetSchedule(key: String): Boolean {
        if (!isLoggedIn || changingAccount.value || switchingChild.value) return false
        val lesson = ru.mesh.expressive.service.findWidgetLesson(sessionManager.navigationOwner, key, weekSchedule.value)
        closeDiaryDetails()
        val day = ru.mesh.expressive.util.diaryDateOrNull(lesson?.date?.substringBefore('T')) ?: java.time.LocalDate.now()
        scheduleTarget.value = ru.mesh.expressive.util.ScheduleTarget(day)
        selectTab(MainTab.SCHEDULE)
        if (lesson != null) openLessonDetails(lesson)
        return lesson != null || key.isEmpty()
    }

    private fun closeDiaryDetails() {
        scheduleTarget.value = null
        preparationTarget.value = null
        closeLessonDetails()
        closeHomeworkDetails()
        closeMarkDetails()
        closeMarkCalculator()
        closeGiftSend()
        isGamificationWorkWebView = false
        closeTestExecution()
        clearPrepExamDetail()
        clearPortfolioItemDetail()
        noteTarget.value = null
        settingTarget.value = null
        searchStudioSection.value = null
    }

    private fun resetDiaryViews(destination: MainTab) {
        closeDiaryDetails()
        tabHistory.clear()
        _currentTab.value = destination
        updateCanNavigateBack()
        diaryToolPage.value = 0
        _ratingPeriodMode.value = RatingPeriodMode.YEAR
        _selectedRatingSubjectId.value = null
        _subjectAcademicRanks.value = emptyList()
        _semesterAcademicRanks.value = emptyList()
        _customFeedItems.value = null
        _roundingLimits.value = repository.getCachedRoundingLimits()
        _downloadedFileNames.value = emptySet()
        _currentlyDownloadingUrl.value = null
        _downloadStatusMessage.value = null
        _uploadedWorkPhotos.value = emptyMap()
        _busyWorkId.value = null
        _isDownloadingFile.value = false
        _isAttachmentUploading.value = false
        _isUploadingWorkPhoto.value = false
        _isAutoCompleting.value = false
        _isTokenRefreshing.value = false
        _isTokenRefreshOverlayDismissed.value = false
        _showReAuthDialog.value = false
        studyNotesRevision.value++
    }

    internal val searchStudioSection = MutableStateFlow<ru.mesh.expressive.ui.screens.StudioSection?>(null)

    internal fun openDiaryTools(page: Int) {
        diaryToolPage.value = page
        selectTab(MainTab.DIARY_TOOLS)
    }

    private val _uiCustomization = MutableStateFlow(ru.mesh.expressive.ui.theme.UiCustomization.decode(sessionManager.uiCustomizationSpec))
    internal val uiCustomization = _uiCustomization.asStateFlow()
    internal val quickGlassPreview = MutableStateFlow<ru.mesh.expressive.ui.theme.QuickGlassPreview?>(null)

    internal fun commitQuickGlass(preview: ru.mesh.expressive.ui.theme.QuickGlassPreview) {
        setUiCustomization(preview.options)
        setGlassOpacity(preview.opacity)
        setMeshAppearance(if (preview.enabled) "GLASS" else if (preview.classicWhenDisabled) "CLASSIC" else "EXPRESSIVE")
        quickGlassPreview.value = null
    }


    internal fun setUiCustomization(options: ru.mesh.expressive.ui.theme.UiCustomization) {
        sessionManager.uiCustomizationSpec = options.encode()
        _uiCustomization.value = options
    }

    private val _appearancePresets = MutableStateFlow(sessionManager.appearancePresets)
    internal val appearancePresets = _appearancePresets.asStateFlow()

    internal fun saveAppearancePreset(name: String) {
        val label = name.trim().take(32)
        if (label.isEmpty()) return
        val preset = currentAppearance(label)
        setAppearancePresets(_appearancePresets.value.filterNot { it.name.equals(label, true) } + preset)
    }

    internal fun currentAppearance(name: String = "") =
        ru.mesh.expressive.ui.theme.AppearancePreset(
            name, _uiCustomization.value.encode(), meshThemeCss.value,
            if (glassUiEnabled.value) "GLASS" else if (classicUiEnabled.value) "CLASSIC" else "EXPRESSIVE",
            themeMode.value, isAmoledDark.value, glassOpacity.value
        )

    internal fun applyAppearancePreset(preset: ru.mesh.expressive.ui.theme.AppearancePreset) {
        setUiCustomization(ru.mesh.expressive.ui.theme.UiCustomization.decode(preset.spec))
        setMeshThemeCss(preset.css)
        setMeshAppearance(preset.style)
        setThemeMode(preset.themeMode)
        toggleAmoledDark(preset.amoled)
        setGlassOpacity(preset.glassOpacity)
    }

    internal fun removeAppearancePreset(name: String) =
        setAppearancePresets(_appearancePresets.value.filterNot { it.name == name })

    private fun setAppearancePresets(presets: List<ru.mesh.expressive.ui.theme.AppearancePreset>) {
        sessionManager.appearancePresets = presets
        _appearancePresets.value = presets
    }

    val dockLayoutSpec = MutableStateFlow(sessionManager.dockLayoutSpec)
    val scheduleTimeline = MutableStateFlow(sessionManager.scheduleTimeline)
    val fullScreenDetails = MutableStateFlow(sessionManager.fullScreenDetails)
    val glassOpacity = MutableStateFlow(sessionManager.glassOpacity)

    fun setDockLayout(spec: String) {
        sessionManager.dockLayoutSpec = spec
        dockLayoutSpec.value = spec
    }

    fun setScheduleTimeline(enabled: Boolean) {
        sessionManager.scheduleTimeline = enabled
        scheduleTimeline.value = enabled
        setUiCustomization(_uiCustomization.value.update(ru.mesh.expressive.ui.theme.UiOption.SCHEDULE_VIEW, 0))
    }

    fun setFullScreenDetails(enabled: Boolean) {
        sessionManager.fullScreenDetails = enabled
        fullScreenDetails.value = enabled
    }

    fun setGlassOpacity(opacity: Float) {
        sessionManager.glassOpacity = opacity
        glassOpacity.value = sessionManager.glassOpacity
    }


    private val _isAutoCompleting = MutableStateFlow(false)
    val isAutoCompleting: StateFlow<Boolean> = _isAutoCompleting.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isCompactSchedule = MutableStateFlow(sessionManager.isCompactSchedule)
    val isCompactSchedule: StateFlow<Boolean> = _isCompactSchedule.asStateFlow()

    private val _hideExtraActivities = MutableStateFlow(sessionManager.hideExtraActivities)
    val hideExtraActivities: StateFlow<Boolean> = _hideExtraActivities.asStateFlow()

    private val _showWeightedGpa = MutableStateFlow(sessionManager.showWeightedGpa)
    val showWeightedGpa: StateFlow<Boolean> = _showWeightedGpa.asStateFlow()

    private val _hideCompletedQuests = MutableStateFlow(sessionManager.hideCompletedQuests)
    val hideCompletedQuests: StateFlow<Boolean> = _hideCompletedQuests.asStateFlow()

    private val _enableSpringPhysics = MutableStateFlow(sessionManager.enableSpringPhysics)
    val enableSpringPhysics: StateFlow<Boolean> = _enableSpringPhysics.asStateFlow()

    private val _hideEmptyScheduleDays = MutableStateFlow(sessionManager.hideEmptyScheduleDays)
    val hideEmptyScheduleDays: StateFlow<Boolean> = _hideEmptyScheduleDays.asStateFlow()

    private val _gpaTargetScore = MutableStateFlow(sessionManager.gpaTargetScore)
    val gpaTargetScore: StateFlow<Float> = _gpaTargetScore.asStateFlow()

    private val _autoRefreshMinutes = MutableStateFlow(sessionManager.autoRefreshIntervalMinutes)
    val autoRefreshMinutes: StateFlow<Int> = _autoRefreshMinutes.asStateFlow()

    private val _startTab = MutableStateFlow(sessionManager.startTab)
    val startTab: StateFlow<String> = _startTab.asStateFlow()

    private val _hapticFeedbackEnabled = MutableStateFlow(sessionManager.hapticFeedbackEnabled)
    val hapticFeedbackEnabled: StateFlow<Boolean> = _hapticFeedbackEnabled.asStateFlow()

    private val gitHubUpdateManager = GitHubUpdateManager()
    private var automaticUpdateCheck: Job? = null
    private var postponedUpdateTag: String? = null
    private var postponedUntil = 0L

    private val _isAutoUpdatesAndCounterEnabled = MutableStateFlow(sessionManager.isAutoUpdatesAndCounterEnabled)
    val isAutoUpdatesAndCounterEnabled: StateFlow<Boolean> = _isAutoUpdatesAndCounterEnabled.asStateFlow()

    private val _bypassVpnForNetwork = MutableStateFlow(sessionManager.bypassVpnForNetwork)
    val bypassVpnForNetwork: StateFlow<Boolean> = _bypassVpnForNetwork.asStateFlow()

    private val _availableUpdate = MutableStateFlow<UpdatePrompt?>(null)
    internal val availableUpdate: StateFlow<UpdatePrompt?> = _availableUpdate.asStateFlow()

    private val _releaseCatalog = MutableStateFlow(ReleaseCatalogState())
    internal val releaseCatalog = _releaseCatalog.asStateFlow()

    private val _hasUnseenRelease = MutableStateFlow(sessionManager.seenReleaseVersion != BuildConfig.VERSION_NAME)
    internal val hasUnseenRelease = _hasUnseenRelease.asStateFlow()

    internal fun markReleaseSeen() {
        sessionManager.seenReleaseVersion = BuildConfig.VERSION_NAME
        _hasUnseenRelease.value = false
    }

    private val _hideCompletedHomework = MutableStateFlow(sessionManager.hideCompletedHomework)
    val hideCompletedHomework: StateFlow<Boolean> = _hideCompletedHomework.asStateFlow()

    private val _adaptiveHome = MutableStateFlow(sessionManager.adaptiveHome)
    val adaptiveHome = _adaptiveHome.asStateFlow()
    fun setAdaptiveHome(enabled: Boolean) {
        sessionManager.adaptiveHome = enabled
        _adaptiveHome.value = enabled
    }

    private val _dashboardLayoutSpec = MutableStateFlow(sessionManager.dashboardLayoutSpec)
    val dashboardLayoutSpec: StateFlow<String> = _dashboardLayoutSpec.asStateFlow()
    fun setDashboardLayoutSpec(value: String) {
        val normalized = ru.mesh.expressive.ui.layout.DashboardLayout.decode(value).encode()
        sessionManager.saveManualDashboard(normalized)
        _dashboardLayoutSpec.value = normalized
    }
    private val _autoDownloadUpdates = MutableStateFlow(sessionManager.autoDownloadUpdates)
    val autoDownloadUpdates: StateFlow<Boolean> = _autoDownloadUpdates.asStateFlow()
    fun setAutoDownloadUpdates(enabled: Boolean) {
        sessionManager.autoDownloadUpdates = enabled
        _autoDownloadUpdates.value = enabled
        if (enabled) toggleAutoUpdatesAndCounter(true)
    }

    private val _glassUiEnabled = MutableStateFlow(sessionManager.glassUiEnabled)
    val glassUiEnabled: StateFlow<Boolean> = _glassUiEnabled.asStateFlow()
    private val _meshThemeCss = MutableStateFlow(sessionManager.meshThemeCss)
    val meshThemeCss: StateFlow<String> = _meshThemeCss.asStateFlow()

    fun setMeshAppearance(preset: String) {
        if (preset !in setOf("GLASS", "CLASSIC", "EXPRESSIVE")) return
        val glass = preset == "GLASS"
        val classic = preset != "EXPRESSIVE"
        sessionManager.glassUiEnabled = glass
        _glassUiEnabled.value = glass
        setClassicUiEnabled(classic)
    }

    fun setMeshThemeCss(css: String) {
        if (ru.mesh.expressive.ui.theme.MeshThemeTokens.parse(css).isFailure) return
        sessionManager.meshThemeCss = css
        _meshThemeCss.value = css
    }

    private val _classicUiEnabled = MutableStateFlow(sessionManager.classicUiEnabled)
    val classicUiEnabled: StateFlow<Boolean> = _classicUiEnabled.asStateFlow()

    private val _themeMode = MutableStateFlow(sessionManager.themeMode)
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _isAmoledDark = MutableStateFlow(sessionManager.isAmoledDark)
    val isAmoledDark: StateFlow<Boolean> = _isAmoledDark.asStateFlow()

    private val _studyPeriodMode = MutableStateFlow(sessionManager.studyPeriodMode)
    val studyPeriodMode: StateFlow<String> = _studyPeriodMode.asStateFlow()

    private val _isSnowEnabled = MutableStateFlow(sessionManager.isSnowEnabled)
    val isSnowEnabled: StateFlow<Boolean> = _isSnowEnabled.asStateFlow()

    private val initialSnowConfig = sessionManager.loadSnowConfiguration(SnowProfile.fromKey(sessionManager.snowMode), preserveLegacyShape = true)
    private val _snowMode = MutableStateFlow(SnowProfile.fromKey(sessionManager.snowMode).key)
    val snowMode: StateFlow<String> = _snowMode.asStateFlow()

    private val _snowOverCards = MutableStateFlow(sessionManager.snowOverCards)
    val snowOverCards: StateFlow<Boolean> = _snowOverCards.asStateFlow()

    private val _snowShape = MutableStateFlow(initialSnowConfig.shape.key)
    val snowShape: StateFlow<String> = _snowShape.asStateFlow()

    private val _snowCustomCount = MutableStateFlow(initialSnowConfig.count)
    val snowCustomCount: StateFlow<Int> = _snowCustomCount.asStateFlow()

    private val _snowCustomSpeed = MutableStateFlow(initialSnowConfig.speed)
    val snowCustomSpeed: StateFlow<Float> = _snowCustomSpeed.asStateFlow()

    private val _snowCustomWind = MutableStateFlow(initialSnowConfig.wind)
    val snowCustomWind: StateFlow<Float> = _snowCustomWind.asStateFlow()

    private val _snowCustomSize = MutableStateFlow(initialSnowConfig.scale)
    val snowCustomSize: StateFlow<Float> = _snowCustomSize.asStateFlow()

    data class MarksNotifyConfig(
        val enabled: Boolean,
        val notifyNew: Boolean,
        val notifyChanged: Boolean,
        val notifyPoint: Boolean,
        val notifyPointExpiring: Boolean,
        val notifyFinal: Boolean,
        val notifyBirthdays: Boolean,
        val notifyValues: Set<Int>,
        val showDetails: Boolean,
        val showGpaDelta: Boolean,
        val quietHours: Boolean,
        val intervalMin: Int
    )

    private fun readMarksNotifyConfig() = MarksNotifyConfig(
        enabled = sessionManager.marksNotifyEnabled,
        notifyNew = sessionManager.marksNotifyNew,
        notifyChanged = sessionManager.marksNotifyChanged,
        notifyPoint = sessionManager.marksNotifyPoint,
        notifyPointExpiring = sessionManager.marksNotifyPointExpiring,
        notifyFinal = sessionManager.marksNotifyFinal,
        notifyBirthdays = sessionManager.marksNotifyBirthdays,
        notifyValues = sessionManager.marksNotifyValues,
        showDetails = sessionManager.marksNotifyShowDetails,
        showGpaDelta = sessionManager.marksNotifyShowGpaDelta,
        quietHours = sessionManager.marksNotifyQuietHours,
        intervalMin = sessionManager.marksNotifyIntervalMin
    )

    private val _marksNotifyConfig = MutableStateFlow(readMarksNotifyConfig())
    val marksNotifyConfig: StateFlow<MarksNotifyConfig> = _marksNotifyConfig.asStateFlow()

    fun updateMarksNotifyConfig(
        context: android.content.Context,
        transform: (MarksNotifyConfig) -> MarksNotifyConfig
    ) {
        val next = transform(_marksNotifyConfig.value)
        sessionManager.marksNotifyEnabled = next.enabled
        sessionManager.marksNotifyNew = next.notifyNew
        sessionManager.marksNotifyChanged = next.notifyChanged
        sessionManager.marksNotifyPoint = next.notifyPoint
        sessionManager.marksNotifyPointExpiring = next.notifyPointExpiring
        sessionManager.marksNotifyFinal = next.notifyFinal
        sessionManager.marksNotifyBirthdays = next.notifyBirthdays
        sessionManager.marksNotifyValues = next.notifyValues
        sessionManager.marksNotifyShowDetails = next.showDetails
        sessionManager.marksNotifyShowGpaDelta = next.showGpaDelta
        sessionManager.marksNotifyQuietHours = next.quietHours
        sessionManager.marksNotifyIntervalMin = next.intervalMin
        _marksNotifyConfig.value = next
        if (next.enabled) {
            ru.mesh.expressive.util.MarksNotificationManager.ensureChannels(context)
            ru.mesh.expressive.util.MarksNotificationManager.schedulePeriodicSync(context, sessionManager)
        } else {
            ru.mesh.expressive.util.MarksNotificationManager.cancelPeriodicSync(context)
        }
    }

    fun sendTestMarksNotification(context: android.content.Context) {
        ru.mesh.expressive.util.MarksNotificationManager.sendTestNotification(context, sessionManager)
    }

    private val _ratingPeriodMode = MutableStateFlow(RatingPeriodMode.YEAR)
    val ratingPeriodMode: StateFlow<RatingPeriodMode> = _ratingPeriodMode.asStateFlow()

    private val _semesterAcademicRanks = MutableStateFlow<List<AcademicClassRankItem>>(emptyList())
    val semesterAcademicRanks: StateFlow<List<AcademicClassRankItem>> = _semesterAcademicRanks.asStateFlow()

    val studentProfile: StateFlow<StudentProfile> = repository.studentProfile
    val weekSchedule: StateFlow<Map<String, List<LessonScheduleItem>>> = repository.weekSchedule
    val scheduleToday: StateFlow<List<LessonScheduleItem>> = repository.scheduleToday
    val scheduleTomorrow: StateFlow<List<LessonScheduleItem>> = repository.scheduleTomorrow
    val homeworkList: StateFlow<List<HomeworkItem>> = repository.homeworkList
    val homeworkCoverage = repository.homeworkCoverage
    val subjectSummaries: StateFlow<List<SubjectSummary>> = repository.subjectSummaries
    val gamificationProfile: StateFlow<GamificationProfile> = repository.gamificationProfile
    val starLeaders: StateFlow<List<StarLeaderItem>> = repository.starLeaders
    val classmates: StateFlow<List<ClassmateItem>> = repository.classmates
    val isClassmatesLoading: StateFlow<Boolean> = repository.isClassmatesLoading
    val epguSyncError: StateFlow<String?> = repository.epguSyncError
    val rewards: StateFlow<List<RewardItem>> = repository.rewards
    val profileRewards: StateFlow<List<ProfileRewardItem>> = repository.profileRewards
    val works: StateFlow<List<WorkItem>> = repository.works
    val ratingInfo: StateFlow<RatingInfo> = repository.ratingInfo
    val academicClassRanks: StateFlow<List<AcademicClassRankItem>> = repository.academicClassRanks
    val mealsBalance: StateFlow<MealsBalance> = repository.mealsBalance
    val canteenMenu: StateFlow<CanteenMenuState> = repository.canteenMenu

    fun loadCanteenMenu(dateIso: String, forceRefresh: Boolean = false) {
        viewModelScope.launch {
            repository.loadCanteenMenu(dateIso = dateIso, forceRefresh = forceRefresh)
        }
    }
    val attendance: StateFlow<AttendanceSummary> = repository.attendance
    val periodsSchedules: StateFlow<List<PeriodScheduleItemDTO>> = repository.periodsSchedules
    val corePeriods: StateFlow<List<CorePeriodItemDTO>> = repository.corePeriods
    val vacationPeriods: StateFlow<List<VacationPeriodInfo>> = repository.vacationPeriods
    val upcomingVacation: StateFlow<VacationPeriodInfo?> = repository.upcomingVacation
    val portfolioAchievements: StateFlow<List<PortfolioAchievementItem>> = repository.portfolioAchievements
    val portfolioDiagnostics: StateFlow<List<PortfolioDiagnosticItem>> = repository.portfolioDiagnostics
    val govExams: StateFlow<List<GovExamItem>> = repository.govExams
    val egeOgeExams: StateFlow<List<EgeOgeExamDTO>> = repository.egeOgeExams
    val isOffline: StateFlow<Boolean> = repository.isOffline

    val activeGpa: StateFlow<Double> = combine(
        subjectSummaries,
        studentProfile
    ) { subjects, profile ->
        val avgs = subjects.map { it.averageMark }.filter { it > 0.0 }
        if (avgs.isNotEmpty()) {
            avgs.average()
        } else if (profile.gpa > 0.0) {
            profile.gpa
        } else {
            0.0
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = studentProfile.value.gpa
    )

    private val _selectedRatingSubjectId = MutableStateFlow<Long?>(null)
    val selectedRatingSubjectId: StateFlow<Long?> = _selectedRatingSubjectId.asStateFlow()

    private val _subjectAcademicRanks = MutableStateFlow<List<AcademicClassRankItem>>(emptyList())
    val subjectAcademicRanks: StateFlow<List<AcademicClassRankItem>> = _subjectAcademicRanks.asStateFlow()

    private val _isSubjectRankLoading = MutableStateFlow(false)
    val isSubjectRankLoading: StateFlow<Boolean> = _isSubjectRankLoading.asStateFlow()

    fun selectRatingPeriodMode(mode: RatingPeriodMode) {
        _ratingPeriodMode.value = mode
        if (mode == RatingPeriodMode.SEMESTER) {
            loadSemesterRanks()
        } else if (_selectedRatingSubjectId.value != null) {
            selectRatingSubject(_selectedRatingSubjectId.value)
        }
    }

    private fun resolveSemesterTargetDate(): String {
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
        val startYear = ru.mesh.expressive.util.DateUtils.getAcademicStartYear()
        val firstSemEnd = "$startYear-12-30"
        return if (today <= firstSemEnd) today else today
    }

    private fun loadSemesterRanks() {
        diaryScope.launch {
            _isSubjectRankLoading.value = true
            try {
                val subjId = _selectedRatingSubjectId.value
                val subjName = subjId?.let { id -> subjectSummaries.value.find { it.subjectId == id }?.subject }
                val list = repository.fetchSubjectClassRank(subjId, subjName, resolveSemesterTargetDate())
                if (subjId != null) {
                    _subjectAcademicRanks.value = list
                } else {
                    _semesterAcademicRanks.value = list
                }
            } finally {
                _isSubjectRankLoading.value = false
            }
        }
    }

    fun selectRatingSubject(subjectId: Long?) {
        _selectedRatingSubjectId.value = subjectId
        if (subjectId == null) {
            _subjectAcademicRanks.value = emptyList()
            if (_ratingPeriodMode.value == RatingPeriodMode.SEMESTER && _semesterAcademicRanks.value.isEmpty()) {
                loadSemesterRanks()
            }
            return
        }
        diaryScope.launch {
            _isSubjectRankLoading.value = true
            try {
                val subjName = subjectSummaries.value.find { it.subjectId == subjectId }?.subject
                val targetDate = if (_ratingPeriodMode.value == RatingPeriodMode.SEMESTER) resolveSemesterTargetDate() else null
                val list = repository.fetchSubjectClassRank(subjectId, subjName, targetDate)
                _subjectAcademicRanks.value = list
            } finally {
                _isSubjectRankLoading.value = false
            }
        }
    }

    private val _customFeedItems = MutableStateFlow<List<ProfileRewardItem>?>(null)
    val customFeedItems: StateFlow<List<ProfileRewardItem>?> = _customFeedItems.asStateFlow()

    private val _isFeedLoading = MutableStateFlow(false)
    val isFeedLoading: StateFlow<Boolean> = _isFeedLoading.asStateFlow()

    fun loadPersonalFeed() {
        diaryScope.launch {
            _isFeedLoading.value = true
            try {
                val items = repository.fetchMyPersonalRewards()
                _customFeedItems.value = items
            } finally {
                _isFeedLoading.value = false
            }
        }
    }

    fun loadPersonFeedByPid(pid: Long) {
        diaryScope.launch {
            _isFeedLoading.value = true
            try {
                val received = repository.fetchFeedRewards(targetProfileId = pid, from = "ALL", to = "ME")
                val sent = repository.fetchFeedRewards(targetProfileId = pid, from = "ME", to = "OTHERS")
                val combined = (received + sent).distinctBy { it.profileRewardId.takeIf { id -> id > 0 } ?: it.id }
                    .sortedByDescending { it.purchasedAt.orEmpty() }
                _customFeedItems.value = combined
            } finally {
                _isFeedLoading.value = false
            }
        }
    }

    fun clearCustomFeed() {
        _customFeedItems.value = null
    }

    private val _showOnboardingGuide = MutableStateFlow(!sessionManager.isOnboardingCompleted)
    val showOnboardingGuide: StateFlow<Boolean> = _showOnboardingGuide.asStateFlow()

    private val _marksViewMode = MutableStateFlow(
        if (sessionManager.marksViewMode == "BY_DATE") MarksViewMode.BY_DATE else MarksViewMode.BY_SUBJECT
    )
    val marksViewMode: StateFlow<MarksViewMode> = _marksViewMode.asStateFlow()

    fun setMarksViewMode(mode: MarksViewMode) {
        _marksViewMode.value = mode
        sessionManager.marksViewMode = mode.name
    }

    val oauthManager = ru.mesh.expressive.data.remote.OAuthManager(sessionManager)
    val gosuslugiAuthManager = ru.mesh.expressive.data.remote.GosuslugiAuthManager(sessionManager)

    private val _selectedRegion = MutableStateFlow(sessionManager.getActiveRegion())
    val selectedRegion: StateFlow<ru.mesh.expressive.data.remote.RegionConfig> = _selectedRegion.asStateFlow()

    /** Returns false when the picker must ask before ending the active session. */
    internal fun selectRegion(rgn: Int, customUrl: String?, confirmLogout: Boolean = false): Boolean {
        fun applyRegion() {
            if (customUrl != null) sessionManager.customRegionUrl = customUrl
            sessionManager.selectedRegionId = rgn
            _selectedRegion.value = sessionManager.getActiveRegion()
            resetOAuthState()
        }
        if (sessionManager.needsLogoutForRegion(rgn, customUrl)) {
            if (!confirmLogout) return false
            replaceAccount(null, onReplaced = ::applyRegion)
        } else {
            applyRegion()
        }
        return true
    }

    private val _isOAuthLoading = MutableStateFlow(false)
    val isOAuthLoading: StateFlow<Boolean> = _isOAuthLoading.asStateFlow()

    private val _oAuthError = MutableStateFlow<String?>(null)
    val oAuthError: StateFlow<String?> = _oAuthError.asStateFlow()

    private val _authWebViewUrl = MutableStateFlow<String?>(null)
    val authWebViewUrl: StateFlow<String?> = _authWebViewUrl.asStateFlow()

    fun prepareAuthWebViewUrl(useEsia: Boolean = true) {
        _isOAuthLoading.value = true
        _oAuthError.value = null
        _authWebViewUrl.value = null
        viewModelScope.launch {
            val res = if (selectedRegion.value.isGosuslugiProvider) {
                gosuslugiAuthManager.buildAuthUrl()
            } else {
                oauthManager.buildAuthUrl(useEsia = useEsia)
            }
            _isOAuthLoading.value = false
            res.onSuccess { uri ->
                _authWebViewUrl.value = uri.toString()
            }.onFailure { err ->
                _oAuthError.value = err.localizedMessage ?: "Не удалось подготовить страницу входа"
            }
        }
    }

    fun startOAuthLogin(context: android.content.Context, useEsia: Boolean = true) {
        _isOAuthLoading.value = true
        _oAuthError.value = null
        viewModelScope.launch {
            val res = if (selectedRegion.value.isGosuslugiProvider) {
                gosuslugiAuthManager.startAuthFlow(context)
            } else {
                oauthManager.startAuthFlow(context, useEsia = useEsia)
            }
            if (res.isFailure) {
                _isOAuthLoading.value = false
                _oAuthError.value = res.exceptionOrNull()?.localizedMessage ?: "Не удалось открыть браузер для авторизации"
            }
        }
    }

    fun handleAuthDeepLink(uri: android.net.Uri, onSuccess: () -> Unit = {}) {
        _isOAuthLoading.value = true
        _oAuthError.value = null
        viewModelScope.launch {
            val res = if (selectedRegion.value.isGosuslugiProvider || uri.scheme == "gosuslugi-school") {
                gosuslugiAuthManager.handleAuthRedirect(uri)
            } else {
                oauthManager.handleAuthRedirect(uri)
            }
            _isOAuthLoading.value = false
            res.onSuccess { token ->
                val safeToken = token?.takeIf { it.isNotBlank() }
                if (safeToken != null) {
                    saveAuthToken(safeToken)
                    onSuccess()
                } else {
                    _oAuthError.value = "Сервер не вернул токен МЭШ"
                }
            }.onFailure { err ->
                _oAuthError.value = err.localizedMessage ?: "Ошибка авторизации"
            }
        }
    }

    fun resetOAuthState() {
        _isOAuthLoading.value = false
        _oAuthError.value = null
        _authWebViewUrl.value = null
    }

    private val _isTokenRefreshing = MutableStateFlow(false)
    val isTokenRefreshing: StateFlow<Boolean> = _isTokenRefreshing.asStateFlow()

    private val _isTokenRefreshOverlayDismissed = MutableStateFlow(false)
    val isTokenRefreshOverlayDismissed: StateFlow<Boolean> = _isTokenRefreshOverlayDismissed.asStateFlow()

    private val _showReAuthDialog = MutableStateFlow(false)
    val showReAuthDialog: StateFlow<Boolean> = _showReAuthDialog.asStateFlow()

    fun triggerTokenRefresh() {
        if (changingAccount.value || switchingChild.value || !sessionManager.isLoggedIn || _isTokenRefreshing.value) return
        _isTokenRefreshing.value = true
        _isTokenRefreshOverlayDismissed.value = false
        diaryScope.launch {
            val res = if (selectedRegion.value.isGosuslugiProvider) {
                gosuslugiAuthManager.refreshSession()
            } else {
                oauthManager.refreshTokens()
            }
            res.onSuccess { newToken ->
                val safeToken = newToken?.takeIf { it.isNotBlank() }
                if (safeToken != null) {
                    onTokenRefreshSuccess(safeToken)
                } else {
                    onTokenRefreshFailed()
                }
            }.onFailure {
                onTokenRefreshFailed()
            }
        }
    }

    fun dismissTokenRefreshOverlay() {
        _isTokenRefreshing.value = false
        _isTokenRefreshOverlayDismissed.value = true
        _showReAuthDialog.value = false
        if (_currentTab.value == MainTab.AUTH) {
            _currentTab.value = MainTab.DASHBOARD
        }
        repository.loadCachedData()
    }

    fun onTokenRefreshSuccess(newToken: String) {
        _isTokenRefreshing.value = false
        _isTokenRefreshOverlayDismissed.value = false
        sessionManager.authToken = newToken
        refreshData()
    }

    fun onTokenRefreshFailed() {
        _isTokenRefreshing.value = false
        _isTokenRefreshOverlayDismissed.value = false
        _showReAuthDialog.value = true
        repository.loadCachedData()
    }

    fun dismissReAuthDialog() {
        _showReAuthDialog.value = false
        if (_currentTab.value == MainTab.AUTH) {
            _currentTab.value = MainTab.DASHBOARD
        }
        repository.loadCachedData()
    }

    init {
        viewModelScope.launch {
            repository.unauthorizedEvent.collect {
                triggerTokenRefresh()
            }
        }
        if (sessionManager.isLoggedIn) {
            refreshData()
        }
        if (sessionManager.isAutoUpdatesAndCounterEnabled) {
            triggerBackgroundUpdateAndCounterCheck()
        }
    }

    fun triggerBackgroundUpdateAndCounterCheck() {
        if (!_isAutoUpdatesAndCounterEnabled.value || automaticUpdateCheck?.isActive == true) return
        automaticUpdateCheck = viewModelScope.launch {
            delay(1_800L)
            val release = try {
                gitHubUpdateManager.checkForUpdates()
            } catch (e: java.io.IOException) {
                delay(20_000)
                loadReleaseData { gitHubUpdateManager.checkForUpdates() }
            } ?: return@launch
            val skipped = release.tagName.isNotBlank() && release.tagName == sessionManager.skippedUpdateTag
            val postponed = release.tagName == postponedUpdateTag && android.os.SystemClock.elapsedRealtime() < postponedUntil
            if (!skipped && !postponed && _availableUpdate.value == null && _isAutoUpdatesAndCounterEnabled.value) {
                _availableUpdate.value = UpdatePrompt(release)
            }
        }
    }

    fun toggleAutoUpdatesAndCounter(enabled: Boolean) {
        sessionManager.isAutoUpdatesAndCounterEnabled = enabled
        _isAutoUpdatesAndCounterEnabled.value = enabled
        if (enabled) {
            triggerBackgroundUpdateAndCounterCheck()
        } else {
            automaticUpdateCheck?.cancel()
        }
    }

    fun toggleBypassVpn(context: android.content.Context, enabled: Boolean) {
        sessionManager.bypassVpnForNetwork = enabled
        _bypassVpnForNetwork.value = enabled
        if (enabled) {
            ru.mesh.expressive.MeshApplication.bindPhysicalNetwork(context.applicationContext)
        } else {
            ru.mesh.expressive.MeshApplication.unbindPhysicalNetwork(context.applicationContext)
        }
    }

    internal fun refreshReleaseCatalog() {
        val previous = _releaseCatalog.value
        if (previous.checking) return
        _releaseCatalog.value = previous.copy(checking = true)
        viewModelScope.launch {
            val latestRequest = async { loadReleaseData { gitHubUpdateManager.latestRelease() } }
            val historyRequest = async { loadReleaseData { gitHubUpdateManager.releaseHistory() } }
            val latest = latestRequest.await()
            val history = historyRequest.await()
            _releaseCatalog.value = ReleaseCatalogState(
                latest = latest ?: previous.latest,
                history = history ?: previous.history,
                latestFailed = latest == null,
                historyFailed = history == null
            )
        }
    }

    private suspend fun <T> loadReleaseData(request: suspend () -> T): T? = try {
        request()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    internal fun downloadLatestRelease() {
        val release = _releaseCatalog.value.latest ?: return
        if (release.apkDownloadUrl != null && isNewerRelease(release.tagName, BuildConfig.VERSION_NAME)) {
            _availableUpdate.value = UpdatePrompt(release, downloadImmediately = true)
        }
    }

    fun dismissUpdateDialog() {
        postponedUpdateTag = _availableUpdate.value?.release?.tagName
        postponedUntil = android.os.SystemClock.elapsedRealtime() + 30 * 60 * 1000L
        _availableUpdate.value = null
    }

    fun skipUpdateRelease(tagName: String) {
        if (tagName.isNotBlank()) {
            sessionManager.skippedUpdateTag = tagName
        }
        _availableUpdate.value = null
    }

    fun completeOnboardingGuide() {
        sessionManager.isOnboardingCompleted = true
        _showOnboardingGuide.value = false
        if (sessionManager.isAutoUpdatesAndCounterEnabled) {
            triggerBackgroundUpdateAndCounterCheck()
        }
    }

    val isLoggedIn: Boolean
        get() = sessionManager.isLoggedIn

    val currentAuthToken: String?
        get() = sessionManager.authToken

    fun restartOnboardingGuide() {
        _showOnboardingGuide.value = true
    }

    private var navigationInitialized = false
    private val tabHistory = ArrayDeque<MainTab>()

    internal fun initializeNavigation(saved: List<String>?, explicit: Boolean) {
        if (navigationInitialized) return
        navigationInitialized = true
        val route = diaryStart(isLoggedIn, sessionManager.navigationOwner, sessionManager.startTab, saved, explicit)
        tabHistory.clear()
        tabHistory.addAll(route.history)
        diaryToolPage.value = route.tool
        _currentTab.value = route.tab
        updateCanNavigateBack()
    }

    internal fun saveNavigation(): ArrayList<String>? {
        if (changingAccount.value || switchingChild.value) return null
        return DiaryNavigation(_currentTab.value, tabHistory.toList(), diaryToolPage.value)
            .save(sessionManager.navigationOwner)
    }

    private val _canNavigateBack = MutableStateFlow(false)
    val canNavigateBack: StateFlow<Boolean> = _canNavigateBack.asStateFlow()

    private val _previousTab = MutableStateFlow<MainTab?>(null)
    val previousTab: StateFlow<MainTab?> = _previousTab.asStateFlow()

    private fun updateCanNavigateBack() {
        val cur = _currentTab.value
        val prev = tabHistory.lastOrNull() ?: if (cur != MainTab.DASHBOARD && cur != MainTab.AUTH) MainTab.DASHBOARD else null
        _previousTab.value = prev
        _canNavigateBack.value = prev != null
    }

    fun selectTab(tab: MainTab) {
        if (changingAccount.value || switchingChild.value) return
        val cur = _currentTab.value
        if (tab != cur) {
            if (cur != MainTab.AUTH && tabHistory.lastOrNull() != cur) {
                tabHistory.addLast(cur)
                if (tabHistory.size > 20) tabHistory.removeFirst()
            }
            _currentTab.value = tab
            updateCanNavigateBack()
        }
    }

    fun navigateBack(): Boolean {
        if (tabHistory.isNotEmpty()) {
            _currentTab.value = tabHistory.removeLast()
            updateCanNavigateBack()
            return true
        }
        val cur = _currentTab.value
        if (cur != MainTab.DASHBOARD && cur != MainTab.AUTH) {
            _currentTab.value = MainTab.DASHBOARD
            updateCanNavigateBack()
            return true
        }
        return false
    }


    val completion = repository.completion
    fun toggleHomework(item: HomeworkItem) {
        if (!switchingChild.value) diaryScope.launch { repository.toggleHomework(item) }
    }

    fun claimDailyGift(onResult: (String) -> Unit = {}) {
        diaryScope.launch {
            val resultMessage = repository.claimDailyGift()
            onResult(resultMessage)
        }
    }

    fun toggleInfiniteStars(enabled: Boolean) {
        repository.setInfiniteStars(enabled)
    }

    fun toggleCompactSchedule(enabled: Boolean) {
        sessionManager.isCompactSchedule = enabled
        _isCompactSchedule.value = enabled
    }

    fun toggleHideExtraActivities(enabled: Boolean) {
        sessionManager.hideExtraActivities = enabled
        _hideExtraActivities.value = enabled
    }

    fun toggleShowWeightedGpa(enabled: Boolean) {
        sessionManager.showWeightedGpa = enabled
        _showWeightedGpa.value = enabled
        repository.refreshLiveGpaAndRating()
    }

    fun toggleHideCompletedQuests(enabled: Boolean) {
        sessionManager.hideCompletedQuests = enabled
        _hideCompletedQuests.value = enabled
    }

    fun toggleEnableSpringPhysics(enabled: Boolean) {
        sessionManager.enableSpringPhysics = enabled
        _enableSpringPhysics.value = enabled
    }

    fun toggleHideEmptyScheduleDays(enabled: Boolean) {
        sessionManager.hideEmptyScheduleDays = enabled
        _hideEmptyScheduleDays.value = enabled
    }

    fun setGpaTargetScore(target: Float) {
        sessionManager.gpaTargetScore = target
        _gpaTargetScore.value = target
    }

    fun setAutoRefreshMinutes(minutes: Int) {
        sessionManager.autoRefreshIntervalMinutes = minutes
        _autoRefreshMinutes.value = minutes
    }

    fun setStartTab(tabName: String) {
        sessionManager.startTab = tabName
        _startTab.value = tabName
    }

    fun toggleHapticFeedback(enabled: Boolean) {
        sessionManager.hapticFeedbackEnabled = enabled
        _hapticFeedbackEnabled.value = enabled
    }

    fun toggleHideCompletedHomework(enabled: Boolean) {
        sessionManager.hideCompletedHomework = enabled
        _hideCompletedHomework.value = enabled
    }

    fun setClassicUiEnabled(enabled: Boolean) {
        sessionManager.classicUiEnabled = enabled
        _classicUiEnabled.value = enabled
    }

    fun setThemeMode(mode: String) {
        sessionManager.themeMode = mode
        _themeMode.value = mode
    }

    fun toggleAmoledDark(enabled: Boolean) {
        sessionManager.isAmoledDark = enabled
        _isAmoledDark.value = enabled
    }

    fun setStudyPeriodMode(mode: String) {
        sessionManager.studyPeriodMode = mode
        _studyPeriodMode.value = mode
    }

    private val _snowAppearance = MutableStateFlow(initialSnowConfig.appearance)
    val snowAppearance: StateFlow<SnowAppearance> = _snowAppearance.asStateFlow()

    fun setSnowAppearance(style: SnowAppearance, persist: Boolean = true) {
        _snowAppearance.value = style.normalized()
        if (persist) persistSnowCustomSettings()
    }

    fun toggleSnowEnabled(enabled: Boolean) {
        sessionManager.isSnowEnabled = enabled
        _isSnowEnabled.value = enabled
    }

    private fun applySnowConfiguration(config: SnowConfiguration) {
        _snowCustomCount.value = config.count
        _snowCustomSpeed.value = config.speed
        _snowCustomWind.value = config.wind
        _snowCustomSize.value = config.scale
        _snowShape.value = config.shape.key
        _snowAppearance.value = config.appearance
    }

    fun resetSnowMode() {
        applySnowConfiguration(SnowConfiguration.defaults(SnowProfile.fromKey(_snowMode.value)))
        persistSnowCustomSettings()
    }

    fun setSnowMode(mode: String) {
        val preset = SnowProfile.fromKey(mode)
        if (_snowMode.value == preset.key) return
        persistSnowCustomSettings()
        applySnowConfiguration(sessionManager.loadSnowConfiguration(preset))
        _snowMode.value = preset.key
        persistSnowCustomSettings()
    }

    fun toggleSnowOverCards(enabled: Boolean) {
        sessionManager.snowOverCards = enabled
        _snowOverCards.value = enabled
    }

    fun setSnowShape(shape: String) {
        val normalized = SnowParticleShape.fromKey(shape).key
        _snowShape.value = normalized
        persistSnowCustomSettings()
    }

    fun setSnowCustomCount(count: Int, persist: Boolean = true) {
        _snowCustomCount.value = SnowPhysics.count(count)
        if (persist) persistSnowCustomSettings()
    }

    fun setSnowCustomSpeed(speed: Float, persist: Boolean = true) {
        _snowCustomSpeed.value = SnowPhysics.speed(speed)
        if (persist) persistSnowCustomSettings()
    }

    fun setSnowCustomWind(wind: Float, persist: Boolean = true) {
        _snowCustomWind.value = SnowPhysics.wind(wind)
        if (persist) persistSnowCustomSettings()
    }

    fun setSnowCustomSize(size: Float, persist: Boolean = true) {
        _snowCustomSize.value = SnowPhysics.scale(size)
        if (persist) persistSnowCustomSettings()
    }

    fun persistSnowCustomSettings() {
        sessionManager.saveSnowConfiguration(SnowProfile.fromKey(_snowMode.value), SnowConfiguration(_snowCustomCount.value, _snowCustomSpeed.value, _snowCustomWind.value, _snowCustomSize.value, SnowParticleShape.fromKey(_snowShape.value), _snowAppearance.value))
    }

    fun unlockReward(id: String) {
        repository.unlockReward(id)
    }

    fun sendGift(
        rewardId: String,
        costStars: Int,
        gamificationId: String,
        comment: String,
        isAnonymous: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        diaryScope.launch {
            val (success, message) = repository.sendGift(
                rewardId = rewardId,
                costStars = costStars,
                gamificationId = gamificationId,
                comment = comment,
                isAnonymous = isAnonymous
            )
            onResult(success, message)
        }
    }

    fun saveAuthToken(token: String) {
        if (token.isNotBlank()) replaceAccount(token)
    }

    private var refreshCount = 0

    fun refreshData(force: Boolean = true) {
        if (switchingChild.value || changingAccount.value) return
        diaryScope.launch {
            val wasUnavailable = diaryUnavailable.value
            refreshCount++
            _isRefreshing.value = true
            try {
                repository.fetchRemoteData(forceRefresh = force)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep the last readable diary. Individual sections report their own coverage.
            } finally {
                refreshCount--
                _isRefreshing.value = refreshCount > 0
                if (!wasUnavailable && diaryUnavailable.value && !changingAccount.value && !switchingChild.value) {
                    discardUnavailableDiary()
                }
            }
        }
    }

    private fun discardUnavailableDiary() {
        switchingChild.value = true
        // Run outside the scope being cancelled, so old UI callbacks cannot refill a cleared diary.
        viewModelScope.launch {
            try {
                closeDiaryDetails()
                drainDiaryScope()
                repository.clearUnavailableDiary()
                resetDiaryViews(MainTab.DASHBOARD)
            } finally {
                switchingChild.value = false
            }
        }
    }

    fun resetLocalData() = replaceAccount(null, clearSettings = true)

    fun logout() = replaceAccount(null)

    private fun replaceAccount(token: String?, clearSettings: Boolean = false, onReplaced: () -> Unit = {}) {
        if (changingAccount.value || switchingChild.value) return
        changingAccount.value = true
        viewModelScope.launch {
            try {
                closeDiaryDetails()
                drainDiaryScope()
                if (token == null) {
                    runCatching {
                        android.webkit.CookieManager.getInstance().removeAllCookies(null)
                        android.webkit.CookieManager.getInstance().flush()
                    }
                }
                repository.replaceAccount(token)
                if (clearSettings) {
                    sessionManager.clear()
                    _selectedRegion.value = sessionManager.getActiveRegion()
                }
                onReplaced()
                resetDiaryViews(if (token == null) MainTab.AUTH else MainTab.DASHBOARD)
            } finally {
                changingAccount.value = false
            }
            if (token != null) refreshData()
        }
    }

    fun autoCompleteAllQuests(onCompleted: (AutoCompleteResult) -> Unit) {
        diaryScope.launch {
            _isAutoCompleting.value = true
            val result = repository.autoCompleteAllQuests()
            _isAutoCompleting.value = false
            onCompleted(result)
        }
    }

    fun uploadAvatar(bytes: ByteArray, fileName: String, onResult: (Boolean) -> Unit) {
        diaryScope.launch {
            val success = repository.uploadAvatar(bytes, fileName)
            onResult(success)
        }
    }

    fun deleteAvatar(onResult: (Boolean) -> Unit) {
        diaryScope.launch {
            val success = repository.deleteAvatar()
            onResult(success)
        }
    }

    private val _isGiftSendActive = MutableStateFlow(false)
    val isGiftSendActive: StateFlow<Boolean> = _isGiftSendActive.asStateFlow()

    private val _selectedGiftForSend = MutableStateFlow<RewardItem?>(null)
    val selectedGiftForSend: StateFlow<RewardItem?> = _selectedGiftForSend.asStateFlow()

    private val _targetRecipientGamifId = MutableStateFlow<String?>(null)
    val targetRecipientGamifId: StateFlow<String?> = _targetRecipientGamifId.asStateFlow()

    fun openGiftSend(gift: RewardItem? = null, recipientGamifId: String? = null) {
        _selectedGiftForSend.value = gift
        _targetRecipientGamifId.value = recipientGamifId
        _isGiftSendActive.value = true
    }

    fun closeGiftSend() {
        _isGiftSendActive.value = false
        _selectedGiftForSend.value = null
        _targetRecipientGamifId.value = null
    }

    private val _roundingLimits = MutableStateFlow(repository.getCachedRoundingLimits())
    val roundingLimits: StateFlow<RoundingLimits> = _roundingLimits.asStateFlow()

    private val _calculatorSubject = MutableStateFlow<SubjectSummary?>(null)
    val calculatorSubject: StateFlow<SubjectSummary?> = _calculatorSubject.asStateFlow()

    fun openMarkCalculator(subject: SubjectSummary) {
        _calculatorSubject.value = subject
        diaryScope.launch {
            _roundingLimits.value = repository.fetchRoundingLimits()
        }
    }

    fun closeMarkCalculator() {
        _calculatorSubject.value = null
    }

    fun updateManualRoundingLimits(three: Double, four: Double, five: Double) {
        sessionManager.manualRoundingLimit3 = three.toFloat()
        sessionManager.manualRoundingLimit4 = four.toFloat()
        sessionManager.manualRoundingLimit5 = five.toFloat()
        sessionManager.isManualRoundingOverride = true
        _roundingLimits.value = repository.getCachedRoundingLimits()
    }

    fun resetRoundingLimitsToServer() {
        sessionManager.isManualRoundingOverride = false
        _roundingLimits.value = repository.getCachedRoundingLimits()
        diaryScope.launch {
            _roundingLimits.value = repository.fetchRoundingLimits()
        }
    }

    private val _selectedLessonForDetails = MutableStateFlow<LessonScheduleItem?>(null)
    val selectedLessonForDetails: StateFlow<LessonScheduleItem?> = _selectedLessonForDetails.asStateFlow()

    private val _isLessonDetailsLoading = MutableStateFlow(false)
    val isLessonDetailsLoading: StateFlow<Boolean> = _isLessonDetailsLoading.asStateFlow()

    private val _selectedMarkLesson = MutableStateFlow<LessonScheduleItem?>(null)
    val selectedMarkLesson: StateFlow<LessonScheduleItem?> = _selectedMarkLesson.asStateFlow()

    private val _selectedMarkDetailed = MutableStateFlow<DetailedMarkResponseDTO?>(null)
    val selectedMarkDetailed: StateFlow<DetailedMarkResponseDTO?> = _selectedMarkDetailed.asStateFlow()

    private val _isMarkDetailedLoading = MutableStateFlow(false)
    val isMarkDetailedLoading: StateFlow<Boolean> = _isMarkDetailedLoading.asStateFlow()



    internal var lessonTransitionOrigin: androidx.compose.ui.geometry.Offset? = null
        private set

    private var lessonDetailsJob: kotlinx.coroutines.Job? = null

    fun openLessonDetails(lesson: LessonScheduleItem, origin: androidx.compose.ui.geometry.Offset? = null) {
        pendingPhoto = null
        _workPhotoUploadError.value = null
        lessonDetailsJob?.cancel()
        lessonTransitionOrigin = origin
        _isLessonDetailsLoading.value = false
        _selectedLessonForDetails.value = lesson
        val lessonIdLong = lesson.remoteLessonId()
        if (lessonIdLong != null && isLoggedIn) {
            lessonDetailsJob = diaryScope.launch {
                _isLessonDetailsLoading.value = true
                val detailed = repository.fetchLessonDetails(lessonIdLong)
                coroutineContext.ensureActive()
                if (detailed != null && _selectedLessonForDetails.value === lesson) {
                    val teacher = ru.mesh.expressive.shared.mergeLessonTeacher(
                        ru.mesh.expressive.shared.LessonTeacher(lesson.teacherName, lesson.teacherSpecialty),
                        ru.mesh.expressive.shared.LessonTeacher(detailed.teacherName, detailed.teacherSpecialty)
                    )
                    _selectedLessonForDetails.value = lesson.copy(
                        room = if (detailed.room.isNotBlank()) detailed.room else lesson.room,
                        teacherName = teacher.visibleName.orEmpty(),
                        teacherSpecialty = teacher.visibleSpecialty,
                        homework = detailed.homework ?: lesson.homework,
                        topic = detailed.topic ?: lesson.topic,
                        mark = detailed.mark ?: lesson.mark,
                        rawMark = detailed.rawMark ?: lesson.rawMark,
                        isPoint = detailed.isPoint || lesson.isPoint,
                        pointDate = detailed.pointDate ?: lesson.pointDate,
                        markId = detailed.markId ?: lesson.markId,
                        markWeight = if (detailed.mark != null) detailed.markWeight else lesson.markWeight,
                        markComment = detailed.markComment ?: lesson.markComment,
                        markControlForm = detailed.markControlForm ?: lesson.markControlForm,
                        markCreatedAt = detailed.markCreatedAt ?: lesson.markCreatedAt,
                        testMaterials = detailed.testMaterials,
                        fileMaterials = detailed.fileMaterials,
                        materialsCount = detailed.fileMaterials.size + detailed.testMaterials.size
                    )
                }
                _isLessonDetailsLoading.value = false
            }
        }
    }

    fun closeLessonDetails() {
        pendingPhoto = null
        _workPhotoUploadError.value = null
        lessonDetailsJob?.cancel()
        lessonTransitionOrigin = null
        _isLessonDetailsLoading.value = false
        _selectedLessonForDetails.value = null
    }

    internal var markTransitionOrigin: androidx.compose.ui.geometry.Offset? = null
        private set

    fun openMarkDetails(lesson: LessonScheduleItem, origin: androidx.compose.ui.geometry.Offset? = null) {
        markTransitionOrigin = origin
        _selectedMarkLesson.value = lesson
        _selectedMarkDetailed.value = null
        markDetailsRequest?.cancel()
        val targetMarkId = lesson.markId?.takeIf { it > 0 }
        _isMarkDetailedLoading.value = targetMarkId != null
        if (targetMarkId == null) return
        markDetailsRequest = diaryScope.launch {
            try {
                val details = repository.fetchMarkDetails(targetMarkId)
                if (_selectedMarkLesson.value === lesson) _selectedMarkDetailed.value = details
            } finally {
                if (_selectedMarkLesson.value === lesson) _isMarkDetailedLoading.value = false
            }
        }
    }

    private var markDetailsRequest: kotlinx.coroutines.Job? = null

    fun openMarkDetails(mark: ru.mesh.expressive.data.model.MarkItem, origin: androidx.compose.ui.geometry.Offset? = null) {
        val pseudoLesson = LessonScheduleItem(
            id = mark.id,
            subject = mark.subject,
            subjectId = mark.subjectId,
            date = mark.date,
            topic = mark.topic,
            mark = if (mark.value in 2..5) mark.value else null,
            rawMark = mark.rawValue,
            isPoint = mark.isPoint,
            pointDate = mark.pointDate,
            markId = mark.id.toLongOrNull(),
            markWeight = mark.weight,
            markComment = mark.comment,
            markControlForm = mark.controlFormName,
            markCreatedAt = mark.createdAt,
            isPointCorrected = mark.isPointCorrected,
            hasCorrection = mark.hasCorrection
        )
        openMarkDetails(pseudoLesson, origin)
    }

    fun closeMarkDetails() {
        markDetailsRequest?.cancel()
        markTransitionOrigin = null
        _isMarkDetailedLoading.value = false
        _selectedMarkLesson.value = null
        _selectedMarkDetailed.value = null
    }

    private val _downloadedFileNames = MutableStateFlow<Set<String>>(emptySet())
    val downloadedFileNames: StateFlow<Set<String>> = _downloadedFileNames.asStateFlow()

    private val _currentlyDownloadingUrl = MutableStateFlow<String?>(null)
    val currentlyDownloadingUrl: StateFlow<String?> = _currentlyDownloadingUrl.asStateFlow()

    fun refreshDownloadedFiles(context: android.content.Context) {
        _downloadedFileNames.value = ru.mesh.expressive.util.MeshFileDownloader.getDownloadedFileNames(context)
    }

    private val _selectedHomeworkForDetails = MutableStateFlow<ru.mesh.expressive.data.model.HomeworkItem?>(null)
    val selectedHomeworkForDetails: StateFlow<ru.mesh.expressive.data.model.HomeworkItem?> = _selectedHomeworkForDetails.asStateFlow()

    private val _isLoadingHomeworkMaterials = MutableStateFlow(false)
    val isLoadingHomeworkMaterials: StateFlow<Boolean> = _isLoadingHomeworkMaterials.asStateFlow()

    internal var homeworkTransitionOrigin: androidx.compose.ui.geometry.Offset? = null
        private set

    fun openHomeworkDetails(
        homework: ru.mesh.expressive.data.model.HomeworkItem,
        forceRefresh: Boolean = false,
        origin: androidx.compose.ui.geometry.Offset? = null
    ) {
        homeworkTransitionOrigin = origin
        val (preFiles, preTests) = ru.mesh.expressive.data.repository.partitionTestAndFileMaterials(
            homework.teacherFiles,
            homework.testMaterials
        )
        val hasMisclassifiedTestInFiles = preFiles.size != homework.teacherFiles.size ||
            preTests.size != homework.testMaterials.size
        val normalizedHomework = if (hasMisclassifiedTestInFiles) {
            homework.copy(
                teacherFiles = preFiles,
                testMaterials = preTests,
                hasDigitalTest = homework.hasDigitalTest || preTests.isNotEmpty()
            )
        } else homework

        val owner = sessionManager.vipHistoryScope
        val request = ++homeworkRequest
        fun stillOpen() = request == homeworkRequest && owner == sessionManager.vipHistoryScope && !switchingChild.value
        _selectedHomeworkForDetails.value = normalizedHomework
        val initialLessonId = resolveHomeworkLesson(normalizedHomework, weekSchedule.value)
        val targetDate = normalizedHomework.rawTargetDate.ifBlank { normalizedHomework.rawDueDate }.substringBefore("T")

        val hasUnenrichedTestUrl = normalizedHomework.testMaterials.any { item ->
            val u = item.url.orEmpty()
            u.isBlank() ||
                (u.contains("/launcher/") && !u.contains("context=") && !u.contains("registration=")) ||
                (!u.contains("/launcher/") && u.contains("uchebnik.mos.ru/cms/materials/"))
        }
        val needsMaterialsFetch = forceRefresh ||
            hasMisclassifiedTestInFiles ||
            normalizedHomework.teacherFiles.isEmpty() ||
            normalizedHomework.testMaterials.isEmpty() ||
            hasUnenrichedTestUrl ||
            (normalizedHomework.hasDigitalTest && normalizedHomework.digitalTestUrl.isNullOrBlank())
        val hasMaterialRefs = !normalizedHomework.materialRefs.isNullOrEmpty() || normalizedHomework.hasDigitalTest
        val canLoadDateRange = initialLessonId == null && targetDate.length == 10 &&
            (normalizedHomework.hasDigitalTest || normalizedHomework.materialsCount > 0 || !normalizedHomework.materialRefs.isNullOrEmpty() || hasMisclassifiedTestInFiles)
        if (needsMaterialsFetch && ((initialLessonId != null && initialLessonId > 0) || hasMaterialRefs || canLoadDateRange || hasMisclassifiedTestInFiles)) {
            _isLoadingHomeworkMaterials.value = true
            diaryScope.launch {
                try {
                    var lessonId = initialLessonId
                    if (lessonId == null && targetDate.length == 10) {
                        val loaded = repository.loadScheduleForDateRange(targetDate, targetDate)
                        if (loaded) {
                            lessonId = resolveHomeworkLesson(normalizedHomework, weekSchedule.value)
                        }
                    }

                    if (!stillOpen()) return@launch
                    var resolvedFiles = if (forceRefresh || hasMisclassifiedTestInFiles) emptyList() else normalizedHomework.teacherFiles
                    var resolvedTests = if (forceRefresh || hasUnenrichedTestUrl) emptyList() else normalizedHomework.testMaterials
                    var fetchedFromServer = false

                    if (lessonId != null && lessonId > 0) {
                        val detailed = repository.fetchLessonDetails(lessonId)
                        if (detailed != null) {
                            fetchedFromServer = true
                            resolvedFiles = detailed.fileMaterials
                            if (detailed.testMaterials.isNotEmpty()) resolvedTests = detailed.testMaterials
                        }
                    }

                    if (!stillOpen()) return@launch
                    if (!normalizedHomework.materialRefs.isNullOrEmpty() &&
                        (resolvedTests.isEmpty() || forceRefresh || hasMisclassifiedTestInFiles || hasUnenrichedTestUrl)
                    ) {
                        val (hwFiles, hwTests) = repository.fetchHomeworkMaterials(normalizedHomework)
                        if (hwFiles.isNotEmpty() || hwTests.isNotEmpty()) {
                            fetchedFromServer = true
                        }
                        if (hwFiles.isNotEmpty()) {
                            resolvedFiles = (resolvedFiles + hwFiles).distinctBy { "${it.title}_${it.url}" }
                        }
                        if (hwTests.isNotEmpty()) {
                            resolvedTests = (hwTests + resolvedTests).distinctBy { "${it.title}_${it.url}" }
                        }
                    }

                    val (finalFiles, finalTests) = ru.mesh.expressive.data.repository.partitionTestAndFileMaterials(
                        resolvedFiles,
                        resolvedTests
                    )

                    if (fetchedFromServer || finalFiles.isNotEmpty() || finalTests.isNotEmpty() || hasMisclassifiedTestInFiles) {
                        val firstTestUrl = finalTests.firstOrNull { !it.url.isNullOrBlank() }?.url
                        if (!stillOpen()) return@launch
                        repository.updateHomeworkWithMaterials(
                            task = normalizedHomework,
                            lessonId = lessonId,
                            fileMaterials = finalFiles,
                            testMaterials = finalTests,
                            digitalTestUrl = firstTestUrl,
                            replaceFiles = fetchedFromServer || hasMisclassifiedTestInFiles
                        )
                        val current = _selectedHomeworkForDetails.value
                        if (current?.id == normalizedHomework.id) {
                            val mergedTests = finalTests.ifEmpty { current.testMaterials }
                            val mergedFiles = if (fetchedFromServer || hasMisclassifiedTestInFiles) finalFiles else finalFiles.ifEmpty { current.teacherFiles }
                            val (safeFiles, safeTests) = ru.mesh.expressive.data.repository.partitionTestAndFileMaterials(mergedFiles, mergedTests)
                            _selectedHomeworkForDetails.value = current.copy(
                                lessonId = current.lessonId ?: lessonId,
                                teacherFiles = safeFiles,
                                testMaterials = safeTests,
                                hasDigitalTest = current.hasDigitalTest || safeTests.isNotEmpty(),
                                digitalTestUrl = firstTestUrl ?: safeTests.firstOrNull { !it.url.isNullOrBlank() }?.url ?: current.digitalTestUrl,
                                materialsCount = maxOf(current.materialsCount, safeFiles.size + safeTests.size)
                            )
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    if (stillOpen()) _isLoadingHomeworkMaterials.value = false
                }
            }
        } else {
            _isLoadingHomeworkMaterials.value = false
        }
    }

    private var homeworkRequest = 0L

    fun closeHomeworkDetails() {
        homeworkRequest++
        homeworkTransitionOrigin = null
        _isLoadingHomeworkMaterials.value = false
        _selectedHomeworkForDetails.value = null
    }

    fun openAttachment(context: android.content.Context, url: String, fileName: String) {
        refreshDownloadedFiles(context)
        if (ru.mesh.expressive.util.MeshFileDownloader.isDownloaded(context, fileName)) {
            val file = ru.mesh.expressive.util.MeshFileDownloader.getAttachmentFile(context, fileName)
            val uri = ru.mesh.expressive.util.MeshFileDownloader.getFileUri(context, file)
            val mime = ru.mesh.expressive.util.MeshFileDownloader.getMimeType(fileName)
            ru.mesh.expressive.util.MeshFileDownloader.openFile(context, uri, mime, fileName)
        } else {
            downloadAttachment(context, url, fileName, openAfterDownload = true)
        }
    }

    fun shareAttachment(context: android.content.Context, fileName: String) {
        ru.mesh.expressive.util.MeshFileDownloader.shareFile(context, fileName)
    }

    private val _isAttachmentUploading = MutableStateFlow(false)
    val isAttachmentUploading: StateFlow<Boolean> = _isAttachmentUploading.asStateFlow()

    fun uploadHomeworkAttachment(homeworkEntryStudentId: Long, fileUri: android.net.Uri, context: android.content.Context) {
        diaryScope.launch {
            _isAttachmentUploading.value = true
            repository.uploadHomeworkAttachment(homeworkEntryStudentId, fileUri, context)
            _isAttachmentUploading.value = false
            _selectedHomeworkForDetails.value = homeworkList.value.find { it.homeworkEntryStudentId == homeworkEntryStudentId }
        }
    }

    fun deleteHomeworkAttachment(homeworkEntryStudentId: Long, fileId: Long) {
        diaryScope.launch {
            repository.deleteHomeworkAttachment(homeworkEntryStudentId, fileId)
            _selectedHomeworkForDetails.value = homeworkList.value.find { it.homeworkEntryStudentId == homeworkEntryStudentId }
        }
    }

    private val _activeTestExecutionUrl = MutableStateFlow<String?>(null)
    val activeTestExecutionUrl: StateFlow<String?> = _activeTestExecutionUrl.asStateFlow()

    private val _activeTestExecutionTitle = MutableStateFlow<String?>(null)
    val activeTestExecutionTitle: StateFlow<String?> = _activeTestExecutionTitle.asStateFlow()

    private val _busyWorkId = MutableStateFlow<String?>(null)
    val busyWorkId: StateFlow<String?> = _busyWorkId.asStateFlow()

    private var isGamificationWorkWebView = false

    fun openTestExecution(url: String, title: String = "Тестовое задание") {
        isGamificationWorkWebView = false
        _activeTestExecutionTitle.value = title
        diaryScope.launch {
            val resolvedUrl = repository.resolveTestLaunchUrl(url)
            _activeTestExecutionUrl.value = resolvedUrl
        }
    }

    fun startGamificationWork(work: WorkItem, onError: (String) -> Unit) {
        if (_busyWorkId.value != null) return
        diaryScope.launch {
            _busyWorkId.value = work.id
            val result = repository.launchGamificationWork(work)
            _busyWorkId.value = null
            result.onSuccess { url ->
                isGamificationWorkWebView = true
                _activeTestExecutionTitle.value = work.title.ifBlank { "Задание за звезды" }
                _activeTestExecutionUrl.value = url
            }.onFailure { err ->
                onError(err.message ?: "Не удалось открыть задание. Попробуй позже")
            }
        }
    }

    fun claimGamificationWorkPoints(work: WorkItem, onResult: (Boolean, String) -> Unit) {
        if (_busyWorkId.value != null) return
        diaryScope.launch {
            _busyWorkId.value = work.id
            val result = repository.claimWorkPoints(work)
            _busyWorkId.value = null
            result.onSuccess { stars ->
                onResult(true, "Звезды начислены (+$stars)")
            }.onFailure { err ->
                onResult(false, err.message ?: "Не удалось начислить звезды. Попробуй позже")
            }
        }
    }

    fun closeTestExecution() {
        val shouldRefreshWorks = isGamificationWorkWebView
        isGamificationWorkWebView = false
        _activeTestExecutionUrl.value = null
        _activeTestExecutionTitle.value = null
        if (shouldRefreshWorks) {
            diaryScope.launch {
                repository.refreshGamificationWorks()
            }
        }
    }

    private val _isDownloadingFile = MutableStateFlow(false)
    val isDownloadingFile: StateFlow<Boolean> = _isDownloadingFile.asStateFlow()

    private val _downloadStatusMessage = MutableStateFlow<String?>(null)
    val downloadStatusMessage: StateFlow<String?> = _downloadStatusMessage.asStateFlow()

    fun clearDownloadStatus() {
        _downloadStatusMessage.value = null
    }

    fun downloadAttachment(context: android.content.Context, url: String, fileName: String, openAfterDownload: Boolean = false) {
        diaryScope.launch {
            _isDownloadingFile.value = true
            _currentlyDownloadingUrl.value = url
            val result = ru.mesh.expressive.util.MeshFileDownloader.downloadFile(
                context = context,
                url = url,
                suggestedFileName = fileName,
                sessionManager = repository.sessionManager
            )
            _isDownloadingFile.value = false
            _currentlyDownloadingUrl.value = null
            when (result) {
                is ru.mesh.expressive.util.DownloadResult.Success -> {
                    _downloadedFileNames.value = _downloadedFileNames.value + result.fileName
                    _downloadStatusMessage.value = "Файл сохранен: ${result.fileName}"
                    if (openAfterDownload) {
                        ru.mesh.expressive.util.MeshFileDownloader.openFile(context, result.uri, result.mimeType, result.fileName)
                    } else {
                        android.widget.Toast.makeText(context, "Файл сохранен: ${result.fileName}", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                is ru.mesh.expressive.util.DownloadResult.Error -> {
                    _downloadStatusMessage.value = "Ошибка: ${result.message}"
                    android.widget.Toast.makeText(context, "Ошибка: ${result.message}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private val _isUploadingWorkPhoto = MutableStateFlow(false)
    val isUploadingWorkPhoto: StateFlow<Boolean> = _isUploadingWorkPhoto.asStateFlow()

    private val _uploadedWorkPhotos = MutableStateFlow<Map<Long, List<String>>>(emptyMap())
    val uploadedWorkPhotos: StateFlow<Map<Long, List<String>>> = _uploadedWorkPhotos.asStateFlow()

    private val _workPhotoUploadError = MutableStateFlow<String?>(null)
    val workPhotoUploadError: StateFlow<String?> = _workPhotoUploadError.asStateFlow()

    private var pendingPhoto: LessonPhotoTarget? = null

    internal fun startPhotoPicker(lesson: LessonScheduleItem, launch: () -> Unit) {
        if (_isUploadingWorkPhoto.value || switchingChild.value || !isLoggedIn) return
        val target = LessonPhotoTarget.capture(sessionManager.vipHistoryScope, lesson) ?: return
        if (!target.matches(sessionManager.vipHistoryScope, selectedLessonForDetails.value)) return
        pendingPhoto = target
        _workPhotoUploadError.value = null
        try {
            launch()
        } catch (_: Exception) {
            pendingPhoto = null
            _workPhotoUploadError.value = "Не удалось открыть камеру или галерею."
        }
    }

    internal fun finishPhotoPicker(uri: android.net.Uri?, context: android.content.Context) {
        val target = pendingPhoto ?: return
        pendingPhoto = null
        if (uri != null && target.matches(sessionManager.vipHistoryScope, selectedLessonForDetails.value)) {
            uploadLessonWorkPhoto(target.lessonId, uri, context)
        }
    }

    fun uploadLessonWorkPhoto(lessonId: Long, uri: android.net.Uri, context: android.content.Context) {
        if (_isUploadingWorkPhoto.value || switchingChild.value || !isLoggedIn) return
        val target = LessonPhotoTarget.capture(sessionManager.vipHistoryScope, selectedLessonForDetails.value) ?: return
        if (lessonId != target.lessonId) return
        val app = context.applicationContext
        diaryScope.launch {
            _isUploadingWorkPhoto.value = true
            _workPhotoUploadError.value = null
            try {
                val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val resolver = app.contentResolver
                    val mime = resolver.getType(uri) ?: "image/jpeg"
                    val field = android.provider.OpenableColumns.DISPLAY_NAME
                    val name = resolver.query(uri, arrayOf(field), null, null, null)?.use { cursor ->
                        val column = cursor.getColumnIndex(field)
                        if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
                    }?.takeIf { it.isNotBlank() } ?: "work_${System.currentTimeMillis()}.jpg"
                    withStagedPhoto(app.cacheDir, { resolver.openInputStream(uri) }) { file ->
                        coroutineContext.ensureActive()
                        repository.uploadStudentWorkPhoto(target, name, file, mime)
                    }
                }
                if (target.owner != sessionManager.vipHistoryScope) return@launch
                result.onSuccess { name ->
                    val photos = _uploadedWorkPhotos.value
                    _uploadedWorkPhotos.value = photos + (lessonId to (photos[lessonId].orEmpty() + name))
                }.onFailure {
                    if (target.matches(sessionManager.vipHistoryScope, selectedLessonForDetails.value)) {
                        _workPhotoUploadError.value = "Прикрепление не подтверждено. Проверьте работу перед повтором."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (target.matches(sessionManager.vipHistoryScope, selectedLessonForDetails.value)) {
                    _workPhotoUploadError.value = "Не удалось прочитать фото. Проверьте доступ к файлу и свободное место."
                }
            } finally {
                _isUploadingWorkPhoto.value = false
            }
        }
    }

    private val _scheduleReads = MutableStateFlow<Set<Pair<String, String>>>(emptySet())
    internal val scheduleReads = _scheduleReads.asStateFlow()

    fun loadScheduleForDates(beginDate: String, endDate: String) {
        val range = beginDate to endDate
        if (!isLoggedIn || changingAccount.value || switchingChild.value || range in _scheduleReads.value) return
        diaryScope.launch {
            _scheduleReads.value += range
            try {
                repository.loadScheduleForDateRange(beginDate, endDate)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep the last readable week. Unconfirmed days offer a retry.
            } finally {
                _scheduleReads.value -= range
            }
        }
    }

    private val _isExamsLoading = MutableStateFlow(false)
    val isExamsLoading: StateFlow<Boolean> = _isExamsLoading.asStateFlow()

    private val _selectedPrepExamDetail = MutableStateFlow<EgeOgeSubjectDetailDTO?>(null)
    val selectedPrepExamDetail: StateFlow<EgeOgeSubjectDetailDTO?> = _selectedPrepExamDetail.asStateFlow()

    private val _isPrepDetailLoading = MutableStateFlow(false)
    val isPrepDetailLoading: StateFlow<Boolean> = _isPrepDetailLoading.asStateFlow()

    private val _selectedTaskMaterials = MutableStateFlow<EgeOgeTaskMaterialsDTO?>(null)
    val selectedTaskMaterials: StateFlow<EgeOgeTaskMaterialsDTO?> = _selectedTaskMaterials.asStateFlow()

    private val _isTaskMaterialsLoading = MutableStateFlow(false)
    val isTaskMaterialsLoading: StateFlow<Boolean> = _isTaskMaterialsLoading.asStateFlow()

    fun refreshExams() {
        diaryScope.launch {
            refreshExamsSuspend()
        }
    }

    suspend fun refreshExamsSuspend() {
        _isExamsLoading.value = true
        try {
            repository.refreshExams()
        } finally {
            _isExamsLoading.value = false
        }
    }

    fun loadPrepExamTasks(examId: Long) {
        diaryScope.launch {
            _isPrepDetailLoading.value = true
            _selectedPrepExamDetail.value = null
            try {
                _selectedPrepExamDetail.value = repository.fetchExamTasks(examId)
            } finally {
                _isPrepDetailLoading.value = false
            }
        }
    }

    fun clearPrepExamDetail() {
        _selectedPrepExamDetail.value = null
        _selectedTaskMaterials.value = null
    }

    fun loadPrepTaskMaterials(examId: Long, taskId: Long) {
        diaryScope.launch {
            _isTaskMaterialsLoading.value = true
            _selectedTaskMaterials.value = null
            try {
                _selectedTaskMaterials.value = repository.fetchTaskMaterials(examId, taskId)
            } finally {
                _isTaskMaterialsLoading.value = false
            }
        }
    }

    fun clearPrepTaskMaterials() {
        _selectedTaskMaterials.value = null
    }

    suspend fun resolveExamMaterialUrl(materialType: String, materialId: Long): String? {
        return repository.resolveExamMaterialUrl(materialType, materialId)
    }

    private val _selectedPortfolioDetail = MutableStateFlow<PortfolioItemDetailDTO?>(null)
    val selectedPortfolioDetail: StateFlow<PortfolioItemDetailDTO?> = _selectedPortfolioDetail.asStateFlow()

    private val _isPortfolioDetailLoading = MutableStateFlow(false)
    val isPortfolioDetailLoading: StateFlow<Boolean> = _isPortfolioDetailLoading.asStateFlow()

    suspend fun refreshPortfolioSuspend() {
        repository.refreshPortfolio()
        repository.refreshExams()
    }

    fun loadPortfolioItemDetail(entityType: String, id: Long) {
        diaryScope.launch {
            _isPortfolioDetailLoading.value = true
            _selectedPortfolioDetail.value = null
            try {
                _selectedPortfolioDetail.value = repository.fetchPortfolioItemDetail(entityType, id)
            } finally {
                _isPortfolioDetailLoading.value = false
            }
        }
    }

    fun clearPortfolioItemDetail() {
        _selectedPortfolioDetail.value = null
    }

    class Factory(
        private val repository: MeshRepository,
        private val sessionManager: SessionManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MeshMainViewModel::class.java)) {
                return MeshMainViewModel(repository, sessionManager) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
