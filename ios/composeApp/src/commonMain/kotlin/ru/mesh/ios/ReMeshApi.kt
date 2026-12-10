package ru.mesh.ios

import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.serialization.json.*
import ru.mesh.expressive.shared.ReMeshCredential

/** Native transport is supplied by Ktor Darwin. No redirects or automatic mutation retries. */
internal class ReMeshApi(private val http: HttpClient) {
    suspend fun post(route: String, token: String? = null, body: JsonObject = buildJsonObject {}): JsonObject {
        require(route in setOf("register", "me", "social", "assist", "admin"))
        require(token?.let(ReMeshCredential::isValid) ?: (route == "register"))
        val response = http.post("${ReMeshCredential.ORIGIN}/v1/$route") {
            contentType(ContentType.Application.Json)
            if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
            setBody(body.toString())
        }
        val raw = response.bodyAsText()
        val payload = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        if (!response.status.isSuccess()) {
            val key = payload?.str("error")
            error(when (key) {
                "banned" -> "Аккаунт заблокирован"
                "wallet_disabled", "market_disabled" -> "Функция не включена на сервере"
                "invalid_promo" -> "Промокод недействителен"
                else -> when(response.status.value) {
                    403 -> "Нет доступа. Проверьте ReMesh ID и права."
                    404 -> "Функция недоступна на сервере"
                    429 -> "Лимит запросов исчерпан"
                    else -> "Ошибка сервера (HTTP ${response.status.value})"
                }
            })
        }
        return payload ?: error("Некорректный ответ сервера")
    }
    suspend fun me(token: String) = post("me", token).also { require(it.str("id").matches(Regex("[0-9a-f]{12}"))) { "Некорректный ID сервера" } }
    suspend fun register(): JsonObject = post("register").also { require(ReMeshCredential.isValid(it.str("credential")) && it.str("id").matches(Regex("[0-9a-f]{12}"))) }
    suspend fun social(token: String, action: String, extras: Map<String,String> = emptyMap()) = post("social",token,buildJsonObject {
        extras.forEach { (k,v) -> put(k,v) }; put("action",action)
    })
    suspend fun socialJson(token: String, action: String, extras: JsonObject) = post("social",token,buildJsonObject {
        extras.forEach { (k,v) -> put(k,v) }; put("action",action)
    })
    suspend fun adminOverview(token: String) = post("admin",token,buildJsonObject { put("action","overview") })
    suspend fun ask(token: String, question: String, history: List<Pair<String,String>>, model: String) = post("assist",token,buildJsonObject {
        require(model in setOf("deepseek-v4-pro","deepseek-flash"))
        put("model",model)
        put("question",question)
        putJsonArray("history") { history.takeLast(6).forEach { (q,a) ->
            add(buildJsonObject { put("role","user"); put("content",q) }); add(buildJsonObject { put("role","assistant"); put("content",a) })
        } }
    })
}
internal fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.takeUnless { it == JsonNull }?.contentOrNull.orEmpty()
internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.rows(key: String): List<JsonObject> = (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

internal fun JsonObject.memberModel() = ru.mesh.expressive.data.remote.VipMember(
    id = str("id"), role = str("role"), plan = str("plan"), expires = str("expires").toLongOrNull() ?: 0L,
    dailyLimit = str("daily_limit").toIntOrNull() ?: 0, unit = str("unit").ifBlank { "messages" },
    dailyRemaining = str("daily_remaining").toIntOrNull() ?: 0, periodLimit = str("period_limit").toIntOrNull() ?: 0,
    periodRemaining = str("period_remaining").toIntOrNull() ?: 0, bonusTokens = str("bonus_tokens").toIntOrNull() ?: 0,
    resetAt = str("reset_at").toLongOrNull() ?: 0, banned = str("banned") == "true"
)
