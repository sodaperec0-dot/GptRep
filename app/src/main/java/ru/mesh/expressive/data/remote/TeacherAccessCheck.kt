package ru.mesh.expressive.data.remote

import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import ru.mesh.expressive.BuildConfig
import ru.mesh.expressive.data.local.SessionManager
import java.util.concurrent.TimeUnit

private val teacherProfileApi by lazy {
    val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(15, TimeUnit.SECONDS).build()
    Retrofit.Builder().baseUrl("https://school.mos.ru/").client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(MeshProfileInfoApi::class.java)
}

internal data class TeacherAccessCheck(
    val result: String,
    val students: Int = 0,
    val parents: Int = 0,
    val other: Int = 0
) {
    fun report(): String = "ReMesh Teacher · проверка доступа\n" +
        "Результат: $result\nУченические: $students · Родительские: $parents · Другие: $other"
}

internal fun summarizeTeacherAccess(profiles: List<ProfileInfoItemDTO>): TeacherAccessCheck {
    val types = profiles.filter { it.id > 0 }.distinctBy { it.id to it.type?.lowercase() }
    val students = types.count { it.type.equals("StudentProfile", ignoreCase = true) }
    val parents = types.count { it.type.equals("ParentProfile", ignoreCase = true) }
    return TeacherAccessCheck(if (types.isEmpty()) "Профили не получены" else "Список профилей получен",
        students, parents, types.size - students - parents)
}

internal suspend fun checkTeacherAccess(session: SessionManager): TeacherAccessCheck {
    check(BuildConfig.TEACHER_DIAGNOSTICS)
    val region = RegionRegistry.currentRegion
    if (region != RegionRegistry.MOSCOW) return TeacherAccessCheck("Проверка доступна для московской МЭШ")
    val token = session.authToken?.trim()?.let {
        if (it.startsWith("Bearer ", ignoreCase = true)) it.substring(7).trim() else it
    }?.takeIf(String::isNotEmpty) ?: return TeacherAccessCheck("Сначала войдите через mos.ru")
    return try {
        val response = teacherProfileApi.getProfileInfo("Bearer $token", token)
        val active = session.authToken?.trim()?.let {
            if (it.startsWith("Bearer ", ignoreCase = true)) it.substring(7).trim() else it
        }
        if (active != token || RegionRegistry.currentRegion != region) TeacherAccessCheck("Сессия изменилась")
        else if (response.isSuccessful) summarizeTeacherAccess(response.body().orEmpty())
        else TeacherAccessCheck("МЭШ вернула HTTP ${response.code()}")
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        TeacherAccessCheck("Не удалось получить ответ МЭШ")
    }
}
