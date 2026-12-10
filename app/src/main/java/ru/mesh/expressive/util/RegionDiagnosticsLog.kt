package ru.mesh.expressive.util

import android.os.Build
import ru.mesh.expressive.BuildConfig
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.remote.RegionRegistry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RegionDiagnosticsLog {
    private const val MAX_ENTRIES = 120
    private val entries = ArrayDeque<String>(MAX_ENTRIES)
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun log(tag: String, message: String) {
        val ts = synchronized(timeFmt) { timeFmt.format(Date()) }
        val line = "[$ts][$tag] $message"
        if (entries.size >= MAX_ENTRIES) {
            entries.removeFirst()
        }
        entries.addLast(line)
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    @Synchronized
    fun dump(sessionManager: SessionManager): String {
        val region = RegionRegistry.currentRegion
        val sb = StringBuilder()
        sb.appendLine("=== MESH Expressive Diagnostics ===")
        sb.appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        val regionLabel = if (region.shortName.isNotBlank() && region.shortName != region.name) {
            "${region.name} (${region.shortName})"
        } else {
            region.name
        }
        sb.appendLine("Region: rgn=${region.rgn}, name=$regionLabel")
        sb.appendLine("Endpoints: school=${region.apiSchoolUrl}, base=${region.apiBaseUrl}, epgu=${region.isGosuslugiProvider}")
        sb.appendLine("Session: isLoggedIn=${sessionManager.isLoggedIn}")
        sb.appendLine("--- Logs (${entries.size}) ---")
        if (entries.isEmpty()) {
            sb.appendLine("(no errors recorded yet)")
        } else {
            entries.forEach { sb.appendLine(it) }
        }
        return redactFio(sb.toString(), sessionManager)
    }

    private fun redactFio(text: String, sessionManager: SessionManager): String {
        var result = text
        val profile = sessionManager.cachedProfile
        if (profile != null) {
            listOf(profile.lastName, profile.firstName, profile.middleName)
                .map { it.trim() }
                .filter { it.length >= 2 }
                .distinct()
                .forEach { part ->
                    result = result.replace(part, "[ФИО скрыто]", ignoreCase = true)
                }
        }
        result = result.replace(
            Regex("""("(?:student_)?(?:first|last|middle)_?[Nn]ame"\s*:\s*")[^"]*(")"""),
            "$1[ФИО скрыто]$2"
        )
        return result
    }
}
