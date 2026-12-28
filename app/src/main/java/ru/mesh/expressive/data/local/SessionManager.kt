package ru.mesh.expressive.data.local

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import ru.mesh.expressive.data.model.*
import ru.mesh.expressive.data.remote.RegionConfig
import ru.mesh.expressive.data.remote.RegionRegistry

class SessionManager internal constructor(
    private val prefs: SharedPreferences,
    private val appContext: Context? = null,
) {
    constructor(context: Context) : this(getOrCreateEncryptedPrefs(context.applicationContext), context.applicationContext)
    internal val temporaryStorage get() = prefs is VolatileSessionPreferences
    private val gson = Gson()

    companion object {
        private const val PLAIN_PREFS_NAME = "mesh_expressive_prefs"
        private const val SECURE_PREFS_NAME = "mesh_expressive_secure_prefs"
        private const val MIGRATED_KEY = "_migrated_from_plain_prefs"

        @Volatile
        private var cachedPrefs: SharedPreferences? = null
        private val oauthLock = Any()
        private val familyIdentityLock = Any()

        private fun getOrCreateEncryptedPrefs(appContext: Context): SharedPreferences {
            cachedPrefs?.let { return it }
            return synchronized(this) {
                cachedPrefs?.let { return@synchronized it }
                val created = createEncryptedPrefsWithMigration(appContext)
                cachedPrefs = created
                created
            }
        }

        private fun createEncryptedPrefsWithMigration(appContext: Context): SharedPreferences {
            val securePrefs = try {
                openEncryptedPrefs(appContext)
            } catch (_: Exception) {
                Log.w("SessionManager", "Android Keystore unavailable. Session is in memory for this process.")
                return VolatileSessionPreferences()
            }

            if (!securePrefs.getBoolean(MIGRATED_KEY, false)) {
                migrateFromPlainPrefs(appContext, securePrefs)
            } else {
                // Retry removal if a previous transfer committed but the old file could not be deleted.
                appContext.deleteSharedPreferences(PLAIN_PREFS_NAME)
            }
            return securePrefs
        }

        private fun openEncryptedPrefs(appContext: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                appContext,
                SECURE_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }

        @Suppress("UNCHECKED_CAST")
        private fun migrateFromPlainPrefs(appContext: Context, securePrefs: SharedPreferences) {
            try {
                val plainPrefs = appContext.getSharedPreferences(PLAIN_PREFS_NAME, Context.MODE_PRIVATE)
                val allEntries = plainPrefs.all
                val editor = securePrefs.edit()
                if (allEntries.isNotEmpty()) {
                    for ((key, value) in allEntries) {
                        if (key == MIGRATED_KEY || securePrefs.contains(key)) continue
                        when (value) {
                            is String -> editor.putString(key, value)
                            is Int -> editor.putInt(key, value)
                            is Long -> editor.putLong(key, value)
                            is Float -> editor.putFloat(key, value)
                            is Boolean -> editor.putBoolean(key, value)
                            is Set<*> -> editor.putStringSet(key, value as Set<String>)
                        }
                    }
                }
                editor.putBoolean(MIGRATED_KEY, true)
                if (editor.commit() && allEntries.isNotEmpty()) {
                    appContext.deleteSharedPreferences(PLAIN_PREFS_NAME)
                }
            } catch (_: Exception) {
                Log.w("SessionManager", "Encrypted session migration failed")
            }
        }
    }

    init {
        RegionRegistry.setActiveRegion(selectedRegionId, customRegionUrl)
        RegionRegistry.setCollegeRoleId(collegeRoleId)
    }

    var selectedRegionId: Int
        get() = prefs.getInt("selected_region_id", RegionRegistry.REGION_MOSCOW)
        set(value) {
            prefs.edit().putInt("selected_region_id", value).apply()
            RegionRegistry.setActiveRegion(value, customRegionUrl)
        }

    var bypassVpnForNetwork: Boolean
        get() = prefs.getBoolean("bypass_vpn_for_network", false)
        set(value) = prefs.edit().putBoolean("bypass_vpn_for_network", value).apply()

    var customRegionUrl: String?
        get() = prefs.getString("custom_region_url", null)
        set(value) {
            prefs.edit().putString("custom_region_url", value).apply()
            RegionRegistry.setActiveRegion(selectedRegionId, value)
        }

    fun getActiveRegion(): RegionConfig {
        return RegionRegistry.setActiveRegion(selectedRegionId, customRegionUrl)
    }

    internal fun needsLogoutForRegion(rgn: Int, customUrl: String?): Boolean {
        val destination = RegionRegistry.findById(rgn, customUrl)
        return destination != getActiveRegion() &&
            (isLoggedIn || !authToken.isNullOrBlank() || !epguAccessToken.isNullOrBlank())
    }

    var authToken: String?
        get() = prefs.getString("auth_token", null)
        set(value) = prefs.edit().putString("auth_token", value).apply()

    var jwtToken: String?
        get() = authToken
        set(value) { authToken = value }

    var oauthClientId: String?
        get() = prefs.getString("oauth_client_id", null)
        set(value) = prefs.edit().putString("oauth_client_id", value).apply()

    var oauthClientSecret: String?
        get() = prefs.getString("oauth_client_secret", null)
        set(value) = prefs.edit().putString("oauth_client_secret", value).apply()

    var oauthClientIdPo: String?
        get() = prefs.getString("oauth_client_id_po", null)
        set(value) = prefs.edit().putString("oauth_client_id_po", value).apply()

    var oauthClientSecretPo: String?
        get() = prefs.getString("oauth_client_secret_po", null)
        set(value) = prefs.edit().putString("oauth_client_secret_po", value).apply()

    var oauthCodeVerifier: String?
        get() = prefs.getString("oauth_code_verifier", null)
        set(value) = prefs.edit().putString("oauth_code_verifier", value).apply()

    var oauthState: String?
        get() = prefs.getString("oauth_state", null)
        set(value) = synchronized(oauthLock) {
            prefs.edit().putString("oauth_state", value)
                .putLong("oauth_state_started", if (value == null) 0L else System.currentTimeMillis()).apply()
        }

    internal fun consumeOAuthState(returned: String?): Boolean = synchronized(oauthLock) {
        val expected = oauthState
        val started = prefs.getLong("oauth_state_started", 0L)
        val age = System.currentTimeMillis() - started
        if (expected.isNullOrBlank() || returned != expected || started == 0L || age !in 0..1_800_000L) {
            return@synchronized false
        }
        // Keep the last ESIA state marker available to its established refresh protocol.
        prefs.edit().remove("oauth_state_started").commit()
    }

    /**
     * Региональные серверы МЭШ (Башкортостан, Подмосковье, Татарстан и др.) не возвращают
     * параметр state в deep link authRegionRedirect, но требуют наш исходный state в /v3/auth/token.
     * Проверяем наличие активной непогашенной сессии входа (не старше 30 минут) и возвращаем сохранённый state.
     */
    internal fun consumeRegionalOAuthSession(): String? = synchronized(oauthLock) {
        val expected = oauthState
        val started = prefs.getLong("oauth_state_started", 0L)
        val age = System.currentTimeMillis() - started
        if (expected.isNullOrBlank() || started == 0L || age !in 0..1_800_000L) {
            return@synchronized null
        }
        if (!prefs.edit().remove("oauth_state_started").commit()) {
            return@synchronized null
        }
        expected
    }

    var mosAccessToken: String?
        get() = prefs.getString("mos_access_token", null)
        set(value) = prefs.edit().putString("mos_access_token", value).apply()

    var mosRefreshToken: String?
        get() = prefs.getString("mos_refresh_token", null)
        set(value) = prefs.edit().putString("mos_refresh_token", value).apply()

    var meshRefreshToken: String?
        get() = prefs.getString("mesh_refresh_token", null)
        set(value) = prefs.edit().putString("mesh_refresh_token", value).apply()

    var epguUserId: String?
        get() = prefs.getString("epgu_user_id", null)
        set(value) = prefs.edit().putString("epgu_user_id", value).apply()

    var epguSessionId: String?
        get() = prefs.getString("epgu_session_id", null)
        set(value) = prefs.edit().putString("epgu_session_id", value).apply()

    var epguAccessToken: String?
        get() = prefs.getString("epgu_access_token", null)
        set(value) = prefs.edit().putString("epgu_access_token", value).apply()

    var epguRefreshToken: String?
        get() = prefs.getString("epgu_refresh_token", null)
        set(value) = prefs.edit().putString("epgu_refresh_token", value).apply()

    var epguEntToken: String?
        get() = prefs.getString("epgu_ent_token", null)
        set(value) = prefs.edit().putString("epgu_ent_token", value).apply()

    var epguDeviceId: String?
        get() = prefs.getString("epgu_device_id", null)
        set(value) = prefs.edit().putString("epgu_device_id", value).apply()

    var epguStudentId: String?
        get() = prefs.getString("epgu_student_id", null)
        set(value) = prefs.edit().putString("epgu_student_id", value).apply()

    var epguTimeMarker: String?
        get() = prefs.getString("epgu_time_marker", null)
        set(value) = prefs.edit().putString("epgu_time_marker", value).apply()

    var epguClientSecret: String?
        get() = prefs.getString("epgu_client_secret", null)
        set(value) = prefs.edit().putString("epgu_client_secret", value).apply()

    var epguRole: String?
        get() = prefs.getString("epgu_role", null)
        set(value) = prefs.edit().putString("epgu_role", value).apply()

    var epguMdmId: String?
        get() = prefs.getString("epgu_mdm_id", null)
        set(value) = prefs.edit().putString("epgu_mdm_id", value).apply()

    var epguIsCollege: Boolean
        get() = prefs.getBoolean("epgu_is_college", false)
        set(value) = prefs.edit().putBoolean("epgu_is_college", value).apply()

    var personId: Long
        get() = prefs.getLong("person_id", 0L)
        set(value) = prefs.edit().putLong("person_id", value).apply()

    var profileId: String
        get() = prefs.getString("profile_id", "") ?: ""
        set(value) = prefs.edit().putString("profile_id", value).apply()

    var studentId: Long
        get() = prefs.getLong("student_id", 0L)
        set(value) = prefs.edit().putLong("student_id", value).apply()

    var classUid: String
        get() = prefs.getString("class_uid", "") ?: ""
        set(value) = prefs.edit().putString("class_uid", value).apply()

    var classUnitId: Long
        get() = prefs.getLong("class_unit_id", 0L)
        set(value) = prefs.edit().putLong("class_unit_id", value).apply()

    internal val diaryUnavailable: Boolean
        get() = prefs.getBoolean("diary_selection_required", false)

    /** Hide a revoked diary across process death without deleting personal notes or pending work. */
    internal fun pauseDiary() = synchronized(familyIdentityLock) {
        prefs.edit().removeDiaryCache().putBoolean("diary_selection_required", true).apply()
    }

    internal fun resumeDiary() = synchronized(familyIdentityLock) {
        if (diaryUnavailable) prefs.edit().removeDiaryCache().remove("diary_selection_required").apply()
    }

    internal fun setFamilyIdentity(parent: Long, student: Long, person: Long, classUid: String, classUnit: Long) {
        synchronized(familyIdentityLock) {
            val editor = prefs.edit()
            if (student != studentId || parent.toString() != profileId) editor.removeDiaryCache()
            editor.putString("profile_id", parent.toString()).putLong("student_id", student)
                .putLong("person_id", person).putString("class_uid", classUid).putLong("class_unit_id", classUnit).apply()
        }
    }

    private fun persistPersonal(key: String, value: Any): Boolean = try {
        val json = gson.toJson(value)
        val before = prefs.getString(key, null)
        if (prefs.edit().putString(key, json).commit()) true else {
            // SharedPreferences can change its in-memory value even if the disk write failed.
            prefs.edit().putString(key, before).apply()
            false
        }
    } catch (_: Exception) {
        false
    }

    private fun currentNotes(scope: String): List<PersonalStudyNote>? {
        if (studyNotesKey != scope) return null
        if (!prefs.contains(scope)) return emptyList()
        return getJson<List<PersonalStudyNote>>(scope)
    }

    internal fun editNote(scope: String?, expected: PersonalStudyNote?, next: PersonalStudyNote?): Boolean =
        synchronized(familyIdentityLock) {
            val key = (next ?: expected)?.target?.key ?: return@synchronized false
            if (key.isBlank() || scope == null || (expected != null && expected.target.key != key)) return@synchronized false
            val notes = currentNotes(scope) ?: return@synchronized false
            val found = notes.filter { it.target.key == key }
            if (found.size > 1) return@synchronized false
            val current = found.singleOrNull()
            if (current?.copy(notified = false) != expected?.copy(notified = false)) return@synchronized false
            val updated = next?.copy(notified = current?.notified == true && current.remindAt == next.remindAt)
            val result = when {
                updated == null -> notes.filterNot { it.target.key == key }
                current == null -> notes + updated
                else -> notes.map { if (it.target.key == key) updated else it }
            }
            persistPersonal(scope, result)
        }

    /** A background job may update reminder fields only on unchanged snapshots. */
    internal fun updateReminders(
        scope: String?, changes: Map<PersonalStudyNote, PersonalStudyNote>
    ): Boolean = synchronized(familyIdentityLock) {
        if (scope == null) return@synchronized false
        val current = currentNotes(scope) ?: return@synchronized false
        val merged = current.map { note ->
            changes[note]?.let { note.copy(remindAt = it.remindAt, notified = it.notified) } ?: note
        }
        merged != current && persistPersonal(scope, merged)
    }

    internal fun editSteps(
        scope: String?, task: String, expected: List<HomeworkStep>, next: List<HomeworkStep>
    ): Boolean = synchronized(familyIdentityLock) {
        if (scope == null || scope != studyNotesKey || task.isBlank()) return@synchronized false
        val key = "${scope}_steps"
        val all = if (!prefs.contains(key)) emptyMap()
            else getJson<Map<String, List<HomeworkStep>>>(key) ?: return@synchronized false
        if (all[task].orEmpty() != expected) return@synchronized false
        persistPersonal(key, if (next.isEmpty()) all - task else all + (task to next))
    }

    var collegeRoleId: String
        get() = prefs.getString("college_role_id", "32") ?: "32"
        set(value) {
            val normalized = if (value == "2" || value == "1") value else "32"
            prefs.edit().putString("college_role_id", normalized).apply()
            RegionRegistry.setCollegeRoleId(normalized)
        }

    var oauthClientScopeIsCollege: Boolean
        get() = prefs.getBoolean("oauth_client_is_college", getActiveRegion().isCollege)
        set(value) = prefs.edit().putBoolean("oauth_client_is_college", value).apply()

    fun clearSessionIdentity(clearProfileId: Boolean = true) {
        prefs.edit().apply {
            if (clearProfileId) remove("profile_id")
            remove("diary_selection_required")
            remove("person_id")
            remove("student_id")
            remove("class_uid")
            remove("class_unit_id")
            remove("college_role_id")
        }.apply()
        RegionRegistry.setCollegeRoleId("32")
        appContext?.let { SocialKeyFileStore.deleteActiveKey(it) }
    }

    val isLoggedIn: Boolean
        get() = if (getActiveRegion().isGosuslugiProvider) {
            !epguSessionId.isNullOrBlank() && !epguAccessToken.isNullOrBlank()
        } else {
            !authToken.isNullOrBlank()
        }

    var infiniteStarsOverride: Boolean
        get() = prefs.getBoolean("infinite_stars_override", false)
        set(value) = prefs.edit().putBoolean("infinite_stars_override", value).apply()

    var isMonetEnabled: Boolean
        get() = prefs.getBoolean("is_monet_enabled", true)
        set(value) = prefs.edit().putBoolean("is_monet_enabled", value).apply()

    var isCompactSchedule: Boolean
        get() = prefs.getBoolean("is_compact_schedule", false)
        set(value) = prefs.edit().putBoolean("is_compact_schedule", value).apply()

    var hideExtraActivities: Boolean
        get() = prefs.getBoolean("hide_extra_activities", false)
        set(value) = prefs.edit().putBoolean("hide_extra_activities", value).apply()

    var showWeightedGpa: Boolean
        get() = prefs.getBoolean("show_weighted_gpa", true)
        set(value) = prefs.edit().putBoolean("show_weighted_gpa", value).apply()

    var hideCompletedQuests: Boolean
        get() = prefs.getBoolean("hide_completed_quests", false)
        set(value) = prefs.edit().putBoolean("hide_completed_quests", value).apply()

    var enableSpringPhysics: Boolean
        get() = prefs.getBoolean("enable_spring_physics", true)
        set(value) = prefs.edit().putBoolean("enable_spring_physics", value).apply()


    var hideEmptyScheduleDays: Boolean
        get() = prefs.getBoolean("hide_empty_schedule_days", false)
        set(value) = prefs.edit().putBoolean("hide_empty_schedule_days", value).apply()

    var gpaTargetScore: Float
        get() = prefs.getFloat("gpa_target_score", 4.60f)
        set(value) = prefs.edit().putFloat("gpa_target_score", value).apply()

    var serverRoundingLimit3: Float
        get() = prefs.getFloat("server_rounding_limit_3", 2.60f)
        set(value) = prefs.edit().putFloat("server_rounding_limit_3", value).apply()

    var serverRoundingLimit4: Float
        get() = prefs.getFloat("server_rounding_limit_4", 3.60f)
        set(value) = prefs.edit().putFloat("server_rounding_limit_4", value).apply()

    var serverRoundingLimit5: Float
        get() = prefs.getFloat("server_rounding_limit_5", 4.60f)
        set(value) = prefs.edit().putFloat("server_rounding_limit_5", value).apply()

    var hasServerRoundingLimits: Boolean
        get() = prefs.getBoolean("has_server_rounding_limits", false)
        set(value) = prefs.edit().putBoolean("has_server_rounding_limits", value).apply()

    var isManualRoundingOverride: Boolean
        get() = prefs.getBoolean("is_manual_rounding_override", false)
        set(value) = prefs.edit().putBoolean("is_manual_rounding_override", value).apply()

    var manualRoundingLimit3: Float
        get() = prefs.getFloat("manual_rounding_limit_3", 2.60f)
        set(value) = prefs.edit().putFloat("manual_rounding_limit_3", value).apply()

    var manualRoundingLimit4: Float
        get() = prefs.getFloat("manual_rounding_limit_4", 3.60f)
        set(value) = prefs.edit().putFloat("manual_rounding_limit_4", value).apply()

    var manualRoundingLimit5: Float
        get() = prefs.getFloat("manual_rounding_limit_5", 4.60f)
        set(value) = prefs.edit().putFloat("manual_rounding_limit_5", value).apply()

    var autoRefreshIntervalMinutes: Int
        get() = prefs.getInt("auto_refresh_interval_minutes", 15)
        set(value) = prefs.edit().putInt("auto_refresh_interval_minutes", value).apply()

    var isOnboardingCompleted: Boolean
        get() = prefs.getBoolean("is_onboarding_completed", false)
        set(value) = prefs.edit().putBoolean("is_onboarding_completed", value).apply()

    var isAutoUpdatesAndCounterEnabled: Boolean
        get() = prefs.getBoolean("is_auto_updates_counter_enabled", true)
        set(value) = prefs.edit().putBoolean("is_auto_updates_counter_enabled", value).apply()

    var seenReleaseVersion: String
        get() = prefs.getString("seen_release_version", "").orEmpty()
        set(value) = prefs.edit().putString("seen_release_version", value).apply()

    var skippedUpdateTag: String
        get() = prefs.getString("skipped_update_tag", "").orEmpty()
        set(value) = prefs.edit().putString("skipped_update_tag", value).apply()

    var marksViewMode: String
        get() = prefs.getString("marks_view_mode", "BY_DATE") ?: "BY_DATE"
        set(value) = prefs.edit().putString("marks_view_mode", value).apply()

    var startTab: String
        get() = prefs.getString("start_tab", "DASHBOARD") ?: "DASHBOARD"
        set(value) = prefs.edit().putString("start_tab", value).apply()

    var hapticFeedbackEnabled: Boolean
        get() = prefs.getBoolean("haptic_feedback_enabled", true)
        set(value) = prefs.edit().putBoolean("haptic_feedback_enabled", value).apply()

    var hideCompletedHomework: Boolean
        get() = prefs.getBoolean("hide_completed_homework", false)
        set(value) = prefs.edit().putBoolean("hide_completed_homework", value).apply()

    var uiCustomizationSpec: String
        get() = prefs.getString("ui_customization", "").orEmpty()
        set(value) = prefs.edit().putString("ui_customization", value).apply()

    var appearancePresets: List<ru.mesh.expressive.ui.theme.AppearancePreset>
        get() = runCatching {
            gson.fromJson(
                prefs.getString("appearance_presets", "[]"),
                Array<ru.mesh.expressive.ui.theme.AppearancePreset>::class.java
            ).orEmpty().toList()
        }.getOrDefault(emptyList())
        set(value) = prefs.edit().putString("appearance_presets", gson.toJson(value)).apply()

    var mainMenuSpec: String
        get() = prefs.getString("main_menu_layout", "").orEmpty()
        set(value) = prefs.edit().putString("main_menu_layout", value).apply()

    var dockLayoutSpec: String
        get() = prefs.getString("dock_layout_v1", "").orEmpty()
        set(value) = prefs.edit().putString("dock_layout_v1", value).apply()

    var scheduleTimeline: Boolean
        get() = prefs.getBoolean("schedule_timeline", true)
        set(value) = prefs.edit().putBoolean("schedule_timeline", value).apply()

    var fullScreenDetails: Boolean
        get() = prefs.getBoolean("full_screen_details", false)
        set(value) = prefs.edit().putBoolean("full_screen_details", value).apply()

    var glassOpacity: Float
        get() = ru.mesh.expressive.shared.AuroraGlass.opacity(prefs.getFloat("glass_opacity", ru.mesh.expressive.shared.AuroraGlass.defaultOpacity))
        set(value) = prefs.edit().putFloat("glass_opacity", ru.mesh.expressive.shared.AuroraGlass.opacity(value)).apply()

    var adaptiveHome: Boolean
        get() = prefs.getBoolean("adaptive_home", dashboardLayoutSpec.isBlank())
        set(value) { prefs.edit().putBoolean("adaptive_home", value).apply() }

    var dashboardLayoutSpec: String
        get() = prefs.getString("dashboard_layout_v1", "") ?: ""
        set(value) = prefs.edit().putString("dashboard_layout_v1", value).apply()

    /** A legacy layout implies manual mode only until the user has made a choice.
     * Editing via Studio can happen before the first explicit mode switch. */
    internal fun saveManualDashboard(layout: String) {
        prefs.edit().putBoolean("adaptive_home", adaptiveHome)
            .putString("dashboard_layout_v1", layout).apply()
    }

    var autoDownloadUpdates: Boolean
        get() = prefs.getBoolean("auto_download_updates", false)
        set(value) = prefs.edit().putBoolean("auto_download_updates", value).apply()

    var glassUiEnabled: Boolean
        get() = prefs.getBoolean("glass_ui_enabled", false)
        set(value) = prefs.edit().putBoolean("glass_ui_enabled", value).apply()

    var meshThemeCss: String
        get() = prefs.getString("mesh_theme_css", "") ?: ""
        set(value) = prefs.edit().putString("mesh_theme_css", value).apply()

    var classicUiEnabled: Boolean
        get() = prefs.getBoolean("classic_ui_enabled", false)
        set(value) = prefs.edit().putBoolean("classic_ui_enabled", value).apply()

    var themeMode: String
        get() = prefs.getString("theme_mode", "SYSTEM") ?: "SYSTEM"
        set(value) = prefs.edit().putString("theme_mode", value).apply()

    var isAmoledDark: Boolean
        get() = prefs.getBoolean("is_amoled_dark", false)
        set(value) = prefs.edit().putBoolean("is_amoled_dark", value).apply()

    var studyPeriodMode: String
        get() = prefs.getString("study_period_mode", "AUTO") ?: "AUTO"
        set(value) = prefs.edit().putString("study_period_mode", value).apply()

    var isSnowEnabled: Boolean
        get() = prefs.getBoolean("is_snow_enabled", false)
        set(value) = prefs.edit().putBoolean("is_snow_enabled", value).apply()

    var snowMode: String
        get() = prefs.getString("snow_mode", "HEADER") ?: "HEADER"
        set(value) = prefs.edit().putString("snow_mode", value).apply()

    var snowOverCards: Boolean
        get() = prefs.getBoolean("snow_over_cards", true)
        set(value) = prefs.edit().putBoolean("snow_over_cards", value).apply()

    var snowShape: String
        get() = prefs.getString("snow_shape", "CIRCLE") ?: "CIRCLE"
        set(value) = prefs.edit().putString("snow_shape", value).apply()

    fun loadSnowConfiguration(mode: ru.mesh.expressive.shared.SnowProfile, preserveLegacyShape: Boolean = false): ru.mesh.expressive.shared.SnowConfiguration {
        val config = ru.mesh.expressive.shared.SnowConfiguration
        config.decode(prefs.getString("snow_profile_v2_${mode.key}", "") ?: "")?.let { return it }
        if (mode == ru.mesh.expressive.shared.SnowProfile.CUSTOM) {
            return config.fromLegacy(prefs.getInt("snow_custom_count", 60), prefs.getFloat("snow_custom_speed", 65f), prefs.getFloat("snow_custom_wind", 25f), prefs.getFloat("snow_custom_size", 1f), snowShape)
        }
        return config.defaults(mode).let { if (preserveLegacyShape && prefs.contains("snow_shape")) it.copy(shape = ru.mesh.expressive.shared.SnowParticleShape.fromKey(snowShape)) else it }
    }

    fun saveSnowConfiguration(mode: ru.mesh.expressive.shared.SnowProfile, config: ru.mesh.expressive.shared.SnowConfiguration) {
        prefs.edit().putString("snow_mode", mode.key).putString("snow_profile_v2_${mode.key}", config.encode()).apply()
    }

    // ======================== Cache Storage ========================

    private fun saveJson(key: String, value: Any?) {
        if (value == null) {
            prefs.edit().remove(key).apply()
        } else {
            try {
                val json = gson.toJson(value)
                prefs.edit().putString(key, json).apply()
            } catch (_: Exception) {}
        }
    }

    private inline fun <reified T> getJson(key: String): T? {
        val json = prefs.getString(key, null) ?: return null
        return try {
            val type = object : TypeToken<T>() {}.type
            gson.fromJson<T>(json, type)
        } catch (_: Exception) {
            null
        }
    }

    var cachedProfile: StudentProfile?
        get() = getJson("cached_profile")
        set(value) = saveJson("cached_profile", value)

    var cachedScheduleToday: List<LessonScheduleItem>?
        get() {
            val json = prefs.getString("cached_schedule_today", null) ?: return null
            return try {
                val type = object : TypeToken<List<LessonScheduleItem>>() {}.type
                gson.fromJson(json, type)
            } catch (_: Exception) {
                null
            }
        }
        set(value) = saveJson("cached_schedule_today", value)

    var cachedScheduleTomorrow: List<LessonScheduleItem>?
        get() {
            val json = prefs.getString("cached_schedule_tomorrow", null) ?: return null
            return try {
                val type = object : TypeToken<List<LessonScheduleItem>>() {}.type
                gson.fromJson(json, type)
            } catch (_: Exception) {
                null
            }
        }
        set(value) = saveJson("cached_schedule_tomorrow", value)

    internal data class WidgetSchedule(
        val owner: String? = null,
        val days: Map<String, List<LessonScheduleItem>> = emptyMap(),
        val covered: Set<String> = emptySet(),
        val hideExtra: Boolean = false
    )

    /** Capture the owner, cache and coverage under the same lock used for family switches. */
    internal fun widgetSchedule(): WidgetSchedule = synchronized(familyIdentityLock) {
        val owner = navigationOwner ?: return@synchronized WidgetSchedule()
        val days = cachedWeekSchedule.orEmpty()
        val dates = getJson<Map<String, Long>>("diary_coverage_schedule").orEmpty().keys.intersect(days.keys)
        WidgetSchedule(owner, days, dates, hideExtraActivities)
    }

    internal fun saveSchedule(
        schedule: Map<String, List<LessonScheduleItem>>,
        received: Set<String>,
        today: java.time.LocalDate
    ) = synchronized(familyIdentityLock) {
        if (!isLoggedIn || diaryUnavailable) return@synchronized
        val now = System.currentTimeMillis()
        val coverage = getJson<Map<String, Long>>("diary_coverage_schedule").orEmpty()
            .filterKeys { it in schedule } + received.associateWith { now }
        prefs.edit()
            .putString("cached_week_schedule", gson.toJson(schedule))
            .putString("cached_schedule_today", gson.toJson(schedule[today.toString()].orEmpty()))
            .putString("cached_schedule_tomorrow", gson.toJson(schedule[today.plusDays(1).toString()].orEmpty()))
            .putString("diary_coverage_schedule", gson.toJson(coverage))
            .putLong("diary_schedule_saved_at", now)
            .apply()
    }

    internal val scheduleCoverageDates: Set<String>
        get() = getJson<Map<String, Long>>("diary_coverage_schedule").orEmpty().keys

    internal fun diaryCoverage(kind: String, day: String): Long? =
        getJson<Map<String, Long>>("diary_coverage_$kind")?.get(day)

    val diaryScheduleSavedAt: Long
        get() = prefs.getLong("diary_schedule_saved_at", 0L)

    val diaryHomeworkSavedAt: Long
        get() = prefs.getLong("diary_homework_saved_at", 0L)

    private val studyNotesKey: String?
        get() {
            if (diaryUnavailable) return null
            if (!isLoggedIn) return "study_notes_demo"
            val student = studentId.takeIf { it > 0 }?.toString()
                ?: profileId.takeIf(String::isNotBlank) ?: return null
            return "study_notes_${selectedRegionId}_${customRegionUrl.orEmpty()}_$student"
        }

    internal val navigationOwner: String?
        get() = synchronized(familyIdentityLock) {
            if (!isLoggedIn || diaryUnavailable) return@synchronized null
            val epgu = getActiveRegion().isGosuslugiProvider
            val student = if (epgu) epguStudentId?.takeIf(String::isNotBlank)
                else studentId.takeIf { it > 0 }?.toString()
            val account = if (epgu) epguUserId else profileId
            if (account.isNullOrBlank() || student == null) return@synchronized null
            val parts = listOf(selectedRegionId.toString(), customRegionUrl.orEmpty(), account, student)
            val hash = java.security.MessageDigest.getInstance("SHA-256")
                .digest(parts.joinToString("\u0000").toByteArray())
            java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(hash)
        }

    internal val vipHistoryScope: String?
        get() = studyNotesKey

    internal var localSocialCredential: String
        get() = prefs.getString("local_social_credential", "").orEmpty()
        set(value) {
            if (!prefs.edit().putString("local_social_credential", value).commit()) {
                throw java.io.IOException("Could not save local session")
            }
        }

    @Synchronized
    internal fun socialOperation(actor: String, operationKey: String): String {
        val key = "social_operation_$actor/$operationKey"
        prefs.getString(key, null)?.let { return it }
        val operation = java.util.UUID.randomUUID().toString()
        if (!prefs.edit().putString(key, operation).commit()) throw java.io.IOException("Could not save operation")
        return operation
    }

    @Synchronized
    internal fun finishSocialOperation(actor: String, operationKey: String, operation: String) {
        val key = "social_operation_$actor/$operationKey"
        if (prefs.getString(key, null) == operation) prefs.edit().remove(key).commit()
    }

    internal var teacherIntroSeen: Boolean
        get() = prefs.getBoolean("teacher_preview_intro", false)
        set(value) { prefs.edit().putBoolean("teacher_preview_intro", value).apply() }

    internal var teacherLocalPlans: Map<String, String>
        get() = studyNotesKey?.let { getJson<Map<String, String>>("${it}_teacher_plans") }.orEmpty()
        set(value) { studyNotesKey?.let { saveJson("${it}_teacher_plans", value) } }

    internal var vipInvite: String
        get() = studyNotesKey?.let { prefs.getString("${it}_vip", "") }.orEmpty()
        set(value) {
            studyNotesKey?.let { prefs.edit().putString("${it}_vip", value).apply() }
            val ctx = appContext ?: return
            if (value.isBlank()) {
                SocialKeyFileStore.deleteActiveKey(ctx)
            } else {
                SocialKeyFileStore.syncActiveKey(ctx, value)
            }
        }

    internal fun clearSocialAccount() {
        studyNotesKey?.let { prefs.edit().remove("${it}_vip").apply() }
        appContext?.let { SocialKeyFileStore.deleteActiveKey(it) }
    }

    @Synchronized
    internal fun restoreVipInvite(expectedScope: String?, expectedInvite: String, value: String): Boolean {
        val scope = studyNotesKey ?: return false
        if (scope != expectedScope || vipInvite != expectedInvite) return false
        if (!prefs.edit().putString("${scope}_vip", value).commit()) throw java.io.IOException("Could not save restored account")
        appContext?.let { ctx ->
            if (value.isBlank()) SocialKeyFileStore.deleteActiveKey(ctx)
            else SocialKeyFileStore.syncActiveKey(ctx, value)
        }
        return true
    }

    internal var studyReviews: List<StudyReview>
        get() = studyNotesKey?.let { getJson<List<StudyReview>>("${it}_reviews") }.orEmpty()
        set(value) { studyNotesKey?.let { saveJson("${it}_reviews", value) } }

    internal var homeworkSteps: Map<String, List<HomeworkStep>>
        get() = studyNotesKey?.let { getJson<Map<String, List<HomeworkStep>>>("${it}_steps") }.orEmpty()
        set(value) { studyNotesKey?.let { saveJson("${it}_steps", value) } }

    internal var studyNotes: List<PersonalStudyNote>
        get() = studyNotesKey?.let { getJson<List<PersonalStudyNote>>(it) }.orEmpty()
        set(value) { studyNotesKey?.let { saveJson(it, value) } }

    var cachedWeekSchedule: Map<String, List<LessonScheduleItem>>?
        get() {
            val json = prefs.getString("cached_week_schedule", null) ?: return null
            return try {
                val type = object : TypeToken<Map<String, List<LessonScheduleItem>>>() {}.type
                gson.fromJson(json, type)
            } catch (_: Exception) {
                null
            }
        }
        set(value) {
            saveJson("cached_week_schedule", value)
            prefs.edit().putLong("diary_schedule_saved_at", if (value != null) System.currentTimeMillis() else 0L).apply()
        }

    private val homeworkProgressKey: String?
        get() {
            if (!isLoggedIn) return null
            val student = if (getActiveRegion().isGosuslugiProvider) epguStudentId?.takeIf(String::isNotBlank)
                else studentId.takeIf { it > 0L }?.toString()
            return student?.let { "hw_flags_${selectedRegionId}_${customRegionUrl.orEmpty()}_${profileId}_$it" }
        }

    internal fun withPersonalProgress(tasks: List<HomeworkItem>): List<HomeworkItem> {
        val key = homeworkProgressKey ?: return tasks
        return restoreHomeworkProgress(getJson<Map<String, HomeworkProgress>>(key).orEmpty(), tasks)
    }

    internal val cachedHomeworkList: List<HomeworkItem>?
        get() = getJson("cached_homework_list")

    internal fun saveHomework(
        tasks: List<HomeworkItem>, coverage: HomeworkCoverage? = null
    ) = synchronized(familyIdentityLock) {
        if (!isLoggedIn || diaryUnavailable) return@synchronized
        val editor = prefs.edit().putString("cached_homework_list", gson.toJson(tasks))
        val key = homeworkProgressKey
        if (key != null) {
            val saved = getJson<Map<String, HomeworkProgress>>(key).orEmpty()
            val updated = updateHomeworkProgress(saved, tasks)
            if (saved != updated) {
                if (updated.isEmpty()) editor.remove(key) else editor.putString(key, gson.toJson(updated))
            }
        }
        if (coverage != null && coverage.confirmed.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val previous = if (coverage.complete) emptyMap()
                else getJson<Map<String, Long>>("diary_coverage_homework").orEmpty()
                    .filterValues { it >= now - 90 * 86_400_000L }
            val dates = previous + coverage.confirmed.associateWith { now }
            editor.putString("diary_coverage_homework", gson.toJson(dates))
                .putLong("diary_homework_saved_at", now)
        }
        editor.apply()
    }

    var cachedSubjectSummaries: List<SubjectSummary>?
        get() = getJson("cached_subject_summaries")
        set(value) = saveJson("cached_subject_summaries", value)

    var cachedGamificationProfile: GamificationProfile?
        get() = getJson("cached_gamification_profile")
        set(value) = saveJson("cached_gamification_profile", value)

    var cachedStarLeaders: List<StarLeaderItem>?
        get() = getJson("cached_star_leaders")
        set(value) = saveJson("cached_star_leaders", value)

    var cachedClassmates: List<ClassmateItem>?
        get() = getJson("cached_classmates")
        set(value) = saveJson("cached_classmates", value)

    var cachedWorks: List<WorkItem>?
        get() = getJson("cached_works")
        set(value) = saveJson("cached_works", value)

    var cachedRewards: List<RewardItem>?
        get() = getJson("cached_rewards")
        set(value) = saveJson("cached_rewards", value)

    var cachedProfileRewards: List<ProfileRewardItem>?
        get() = getJson("cached_profile_rewards")
        set(value) = saveJson("cached_profile_rewards", value)

    var cachedMealsBalance: MealsBalance?
        get() = getJson("cached_meals_balance")
        set(value) = saveJson("cached_meals_balance", value)

    var cachedRatingInfo: RatingInfo?
        get() = getJson("cached_rating_info")
        set(value) = saveJson("cached_rating_info", value)

    var cachedAcademicClassRanks: List<AcademicClassRankItem>?
        get() = getJson("cached_academic_ranks")
        set(value) = saveJson("cached_academic_ranks", value)

    var cachedAttendance: AttendanceSummary?
        get() = getJson("cached_attendance")
        set(value) = saveJson("cached_attendance", value)

    var cachedPeriodsSchedules: List<PeriodScheduleItemDTO>?
        get() = getJson("cached_periods_schedules")
        set(value) = saveJson("cached_periods_schedules", value)

    var cachedCorePeriods: List<CorePeriodItemDTO>?
        get() = getJson("cached_core_periods")
        set(value) = saveJson("cached_core_periods", value)

    var cachedPortfolioAchievements: List<PortfolioAchievementItem>?
        get() = getJson("cached_portfolio_achievements")
        set(value) = saveJson("cached_portfolio_achievements", value)

    var cachedPortfolioDiagnostics: List<PortfolioDiagnosticItem>?
        get() = getJson("cached_portfolio_diagnostics")
        set(value) = saveJson("cached_portfolio_diagnostics", value)

    var cachedGovExams: List<GovExamItem>?
        get() = getJson("cached_gov_exams")
        set(value) = saveJson("cached_gov_exams", value)

    var cachedEgeOgeExams: List<EgeOgeExamDTO>?
        get() = getJson("cached_ege_oge_exams")
        set(value) = saveJson("cached_ege_oge_exams", value)

    // --- Настройки уведомлений об оценках ---
    var marksNotifyEnabled: Boolean
        get() = prefs.getBoolean("marks_notify_enabled", false)
        set(value) = prefs.edit().putBoolean("marks_notify_enabled", value).apply()

    var marksNotifyNew: Boolean
        get() = prefs.getBoolean("marks_notify_new", true)
        set(value) = prefs.edit().putBoolean("marks_notify_new", value).apply()

    var marksNotifyChanged: Boolean
        get() = prefs.getBoolean("marks_notify_changed", true)
        set(value) = prefs.edit().putBoolean("marks_notify_changed", value).apply()

    var marksNotifyPoint: Boolean
        get() = prefs.getBoolean("marks_notify_point", true)
        set(value) = prefs.edit().putBoolean("marks_notify_point", value).apply()

    var marksNotifyPointExpiring: Boolean
        get() = prefs.getBoolean("marks_notify_point_expiring", true)
        set(value) = prefs.edit().putBoolean("marks_notify_point_expiring", value).apply()

    var marksNotifyFinal: Boolean
        get() = prefs.getBoolean("marks_notify_final", true)
        set(value) = prefs.edit().putBoolean("marks_notify_final", value).apply()

    var marksNotifyBirthdays: Boolean
        get() = prefs.getBoolean("marks_notify_birthdays", true)
        set(value) = prefs.edit().putBoolean("marks_notify_birthdays", value).apply()

    var marksNotifyValues: Set<Int>
        get() {
            val raw = prefs.getString("marks_notify_values", "2,3,4,5") ?: "2,3,4,5"
            return raw.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        }
        set(value) {
            prefs.edit().putString("marks_notify_values", value.sorted().joinToString(",")).apply()
        }

    var marksNotifyShowDetails: Boolean
        get() = prefs.getBoolean("marks_notify_show_details", true)
        set(value) = prefs.edit().putBoolean("marks_notify_show_details", value).apply()

    var marksNotifyShowGpaDelta: Boolean
        get() = prefs.getBoolean("marks_notify_show_gpa_delta", true)
        set(value) = prefs.edit().putBoolean("marks_notify_show_gpa_delta", value).apply()

    var marksNotifyQuietHours: Boolean
        get() = prefs.getBoolean("marks_notify_quiet_hours", true)
        set(value) = prefs.edit().putBoolean("marks_notify_quiet_hours", value).apply()

    var marksNotifyIntervalMin: Int
        get() = prefs.getInt("marks_notify_interval_min", 5)
        set(value) = prefs.edit().putInt("marks_notify_interval_min", value).apply()

    internal val marksNotifySeenIds: Set<String>
        get() = prefs.getStringSet("marks_notify_seen_ids", emptySet()) ?: emptySet()

    internal val marksNotifyBaselineInitialized: Boolean
        get() = prefs.getBoolean("marks_notify_baseline_init", false)

    /** A poll may outlive the screen or race the periodic job. Never hold this lock over a request. */
    internal fun claimMarkEvents(owner: String, ids: Collection<String>): Set<String> =
        synchronized(familyIdentityLock) {
            if (!marksNotifyEnabled || owner != navigationOwner) return@synchronized emptySet()
            val previous = marksNotifySeenIds
            val baseline = marksNotifyBaselineInitialized
            val current = ids.asSequence().filter(String::isNotBlank).distinct().take(200).toSet()
            val keep = (current + previous).take(200).toSet()
            if (!baseline || keep != previous) {
                prefs.edit().putStringSet("marks_notify_seen_ids", keep)
                    .putBoolean("marks_notify_baseline_init", true).apply()
            }
            if (baseline) current - previous else emptySet()
        }

    internal fun deliverForDiary(owner: String, deliver: () -> Unit): Boolean = synchronized(familyIdentityLock) {
        if (owner != navigationOwner) return@synchronized false
        deliver()
        true
    }

    var marksNotifyLastExpiringDate: String?
        get() = prefs.getString("marks_notify_last_expiring_date", null)
        set(value) = prefs.edit().putString("marks_notify_last_expiring_date", value).apply()

    var marksNotifyLastBirthdayDate: String?
        get() = prefs.getString("marks_notify_last_birthday_date", null)
        set(value) = prefs.edit().putString("marks_notify_last_birthday_date", value).apply()

    fun logout() = synchronized(familyIdentityLock) {
        prefs.edit().removeDiaryCache()
            .remove("diary_selection_required")
            .remove("auth_token")
            .remove("profile_id")
            .remove("person_id")
            .remove("student_id")
            .remove("class_uid")
            .remove("class_unit_id")
            .remove("college_role_id")
            .remove("mos_access_token")
            .remove("mos_refresh_token")
            .remove("mesh_refresh_token")
            .remove("oauth_client_is_college")
            .remove("oauth_code_verifier")
            .remove("oauth_state")
            .remove("epgu_user_id")
            .remove("epgu_session_id")
            .remove("epgu_access_token")
            .remove("epgu_refresh_token")
            .remove("epgu_ent_token")
            .remove("epgu_device_id")
            .remove("epgu_student_id")
            .remove("epgu_time_marker")
            .remove("epgu_client_secret")
            .remove("epgu_role")
            .remove("epgu_mdm_id")
            .remove("epgu_is_college")
            .apply()
        RegionRegistry.setCollegeRoleId("32")
        appContext?.let { SocialKeyFileStore.deleteActiveKey(it) }
    }

    fun clearCache() = prefs.edit().removeDiaryCache().apply()

    private fun SharedPreferences.Editor.removeDiaryCache(): SharedPreferences.Editor =
        remove("cached_profile")
            .remove("cached_schedule_today")
            .remove("cached_schedule_tomorrow")
            .remove("cached_week_schedule")
            .remove("diary_schedule_saved_at")
            .remove("diary_coverage_schedule")
            .remove("diary_coverage_homework")
            .remove("diary_homework_saved_at")
            .remove("cached_homework_list")
            .remove("cached_subject_summaries")
            .remove("cached_gamification_profile")
            .remove("cached_star_leaders")
            .remove("cached_classmates")
            .remove("cached_works")
            .remove("cached_rewards")
            .remove("cached_profile_rewards")
            .remove("cached_meals_balance")
            .remove("cached_rating_info")
            .remove("cached_academic_ranks")
            .remove("cached_attendance")
            .remove("cached_periods_schedules")
            .remove("cached_core_periods")
            .remove("cached_portfolio_achievements")
            .remove("cached_portfolio_diagnostics")
            .remove("cached_gov_exams")
            .remove("cached_ege_oge_exams")
            .remove("marks_notify_seen_ids")
            .remove("marks_notify_baseline_init")
            .remove("marks_notify_last_expiring_date")
            .remove("marks_notify_last_birthday_date")
            .remove("has_server_rounding_limits")
            .remove("server_rounding_limit_3")
            .remove("server_rounding_limit_4")
            .remove("server_rounding_limit_5")

    fun clear() {
        prefs.edit().clear().putBoolean(MIGRATED_KEY, true).apply()
    }
}
