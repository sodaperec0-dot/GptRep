package ru.mesh.expressive.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import ru.mesh.expressive.BuildConfig
import ru.mesh.expressive.data.local.SessionManager
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class SocialRequestError(val status: Int, key: String) : Exception(when (key) {
    "profile_missing" -> "Открытый профиль не найден."
    "invalid_profile" -> "Укажи имя от 2 до 30 букв, цифр, пробелов или дефисов."
    "invalid_id" -> "Проверь ID или никнейм."
    "banned" -> "Доступ к ReMesh Social закрыт."
    "link_required", "request_unavailable" -> "Действие недоступно. Обнови список друзей."
    "gift_unavailable" -> "Подарок уже обработан или недоступен. Обнови список."
    "insufficient_coins" -> "Недостаточно ReCoins для отправки."
    "market_disabled" -> "Подарки пока недоступны на сервере."
    "price_changed", "edition_closed" -> "Предложение изменилось. Выбери подарок заново."
    else -> when (status) {
        403 -> "Сессия ReMesh недействительна. Проверь аккаунт в настройках."
        404 -> "ReMesh Social недоступен на этом сервере."
        429 -> "Слишком много запросов. Попробуй позже."
        else -> "Сервер ReMesh вернул ошибку ($status)."
    }
})

internal class StableSocial(private val session: SessionManager, localTest: Boolean) {
    private val local = BuildConfig.DEBUG && localTest
    private val origin = if (local) "http://127.0.0.1:18741" else VipAccounts.ORIGIN

    private fun credential(): String? {
        if (local) return session.localSocialCredential.takeIf { it.matches(tokenFormat) }
        val invite = session.vipInvite.toHttpUrlOrNull() ?: return null
        return invite.fragment?.takeIf {
            invite.isHttps && invite.host == "diktan.ru" && invite.port == 443 &&
                invite.encodedPath == "/" && invite.query == null &&
                invite.username.isEmpty() && invite.password.isEmpty() && it.matches(tokenFormat)
        }
    }

    fun hasAccount(): Boolean = credential() != null

    suspend fun register() {
        if (hasAccount()) return
        withContext(Dispatchers.IO) {
            val token = request("register", JSONObject(), null).optString("credential")
            if (!token.matches(tokenFormat)) throw IOException("Malformed server response")
            if (local) session.localSocialCredential = token
            else session.vipInvite = "$origin/#$token"
        }
    }

    suspend fun call(action: String, body: JSONObject = JSONObject()): JSONObject =
        withContext(Dispatchers.IO) {
            val token = credential() ?: throw SocialRequestError(403, "")
            request("social", body.put("action", action), token)
        }

    suspend fun media(body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val token = credential() ?: throw SocialRequestError(403, "")
        val upload = body.optString("action") == "upload_video"
        request("social-media", body, token, if (upload) videoUploadClient else client)
    }

    private fun request(
        path: String,
        data: JSONObject,
        token: String?,
        httpClient: OkHttpClient = client,
    ): JSONObject {
        val builder = Request.Builder().url("$origin/v1/$path").post(data.toString().toRequestBody(json))
        if (local) builder.header("Connection", "close")
        if (token != null) builder.header("Authorization", "Bearer $token")
        httpClient.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val payload = try {
                JSONObject(raw)
            } catch (error: JSONException) {
                if (response.isSuccessful) throw IOException("Malformed server response", error)
                JSONObject()
            }
            if (!response.isSuccessful) throw SocialRequestError(response.code, payload.optString("error"))
            return payload
        }
    }

    private companion object {
        val tokenFormat = Regex("[A-Za-z0-9_-]{43}")
        val json = "application/json".toMediaType()
        val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(8, TimeUnit.SECONDS).build()

        // The server probes and transcodes the clip before acknowledging moderation.
        val videoUploadClient = client.newBuilder()
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .callTimeout(50, TimeUnit.SECONDS)
            .build()
    }
}

