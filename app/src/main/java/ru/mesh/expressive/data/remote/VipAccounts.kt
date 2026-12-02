package ru.mesh.expressive.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class VipMember(val id: String, val role: String, val plan: String, val expires: Long, val dailyLimit: Int, val unit: String = "messages", val dailyRemaining: Int = 0, val periodLimit: Int = 0, val periodRemaining: Int = 0, val bonusTokens: Int = 0, val resetAt: Long = 0, val banned: Boolean = false) {
    val canAdminister get() = !banned && (role == "owner" || role == "admin")
    val displayRole get() = when (role) { "owner" -> "Владелец"; "admin" -> "Администратор"; else -> "Участник" }
    val displayPlan get() = when (plan) { "pro" -> "Про"; "ultra" -> "Ультра"; "beta" -> "Бета"; else -> "Без подписки" }
}

internal data class VipUsageDay(val date: String, val tokens: Long?)
internal data class VipOverview(val accounts: Int, val subscriptions: Int, val pending: Int, val days: List<VipUsageDay>)
internal data class VipTicket(val id: Long, val memberId: String, val message: String, val created: Long, val reply: String?)
internal data class VipAudit(val actor: String, val target: String, val action: String, val at: Long)

internal object VipAccounts {
    const val ORIGIN = "https://diktan.ru"
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(15, TimeUnit.SECONDS).build()

    private fun token(invite: String): String {
        val url = invite.toHttpUrlOrNull()
        require(url != null && url.isHttps && url.host == "diktan.ru" && url.port == 443 &&
            url.encodedPath == "/" && url.query == null && url.username.isEmpty() && url.password.isEmpty() &&
            url.fragment.orEmpty().matches(Regex("[A-Za-z0-9_-]{43}"))) { "Нужно приглашение ReMesh с diktan.ru" }
        return url.fragment!!
    }

    private suspend fun call(path: String, invite: String? = null, data: JSONObject = JSONObject()): JSONObject = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url("$ORIGIN/v1/$path")
            .post(data.toString().toRequestBody("application/json".toMediaType()))
        if (invite != null) builder.header("Authorization", "Bearer ${token(invite)}")
        client.newCall(builder.build()).execute().use {
            check(it.isSuccessful) { when (it.code) {
                403 -> if (runCatching { JSONObject(it.body?.string().orEmpty()).optString("error") }.getOrNull() == "banned")
                    "Аккаунт ReMesh заблокирован." else "Нет доступа. Проверьте приглашение и права."
                409 -> "На обращение уже ответили. Обновите список."
                404 -> "Пользователь с таким ID не найден."
                400 -> "Проверьте ID, срок и лимит."
                429 -> "Слишком много запросов. Попробуйте позднее."
                else -> "Сервис недоступен (HTTP ${it.code})."
            } }
            JSONObject(it.body!!.string())
        }
    }

    private fun member(json: JSONObject) = VipMember(json.getString("id"), json.getString("role"),
        json.getString("plan"), json.getLong("expires"), json.getInt("daily_limit"), json.optString("unit", "messages"), json.optInt("daily_remaining"), json.optInt("period_limit"), json.optInt("period_remaining"),json.optInt("bonus_tokens"),json.optLong("reset_at"),json.optBoolean("banned"))

    private fun action(name: String) = JSONObject().put("action", name)

    private fun <T> JSONObject.items(key: String, parse: (JSONObject) -> T): List<T> {
        val array = getJSONArray(key)
        return List(array.length()) { parse(array.getJSONObject(it)) }
    }

    suspend fun overview(invite: String): VipOverview {
        val result = call("admin", invite, action("overview"))
        return VipOverview(result.getInt("accounts"), result.getInt("subscriptions"), result.getInt("pending"),
            result.items("days") { VipUsageDay(it.getString("date"), if (it.isNull("tokens")) null else it.getLong("tokens")) })
    }

    suspend fun tickets(invite: String, admin: Boolean) =
        call(if (admin) "admin" else "me", invite, action("support_list")).items("tickets") {
            VipTicket(it.getLong("id"), it.getString("member_id"), it.getString("message"), it.getLong("created"),
                if (it.isNull("reply")) null else it.getString("reply"))
        }

    suspend fun sendSupport(invite: String, message: String) =
        call("me", invite, action("support_send").put("message", message))

    suspend fun replySupport(invite: String, ticket: Long, message: String) =
        call("admin", invite, action("support_reply").put("ticket", ticket).put("message", message))

    suspend fun latestSupport(invite: String) = call("admin", invite, action("support_status")).getLong("latest")

    suspend fun audit(invite: String) = call("admin", invite, action("audit")).items("events") {
        VipAudit(it.getString("actor"), it.getString("target"), JSONObject(it.getString("change")).getString("action"), it.getLong("at"))
    }

    suspend fun me(invite: String) = member(call("me", invite))
    suspend fun register(): String = "$ORIGIN/#" + call("register").getString("credential")
    suspend fun manage(invite: String, id: String, action: String, plan: String = "pro", days: Int = 30, limit: Int = 20, tokens: Int = 0): VipMember =
        member(call("admin", invite, JSONObject().put("id", id).put("action", action)
            .put("plan", plan).put("days", days).put("daily_limit", limit).put("tokens",tokens)))
}
